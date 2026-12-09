import json
import math
import os
from datetime import datetime, timedelta, timezone
from pathlib import Path
from urllib.request import Request, urlopen

BASE = "http://127.0.0.1:8765"
KEY = "codex-daily-budget"
ZONE = timezone(timedelta(hours=-4))
DAY = 86400000
GAP = 360000
TARGET = 99


def date_at(ms):
    return datetime.fromtimestamp(ms / 1000, ZONE)


def midnight(ms):
    return int(date_at(ms).replace(hour=0, minute=0, second=0, microsecond=0).timestamp() * 1000)


def boundary(points, instant):
    before = next((p for p in reversed(points) if instant - GAP <= p[0] <= instant), None)
    after = next((p for p in points if instant <= p[0] <= instant + GAP), None)
    if before and after:
        return before[1], before[1] != after[1]
    return None, False


def summarize(points, now, reset, live):
    today = midnight(now)
    result = {"publishedAt": now, "dayEndsAt": today + DAY,
              "resetAt": reset, "live": live, "days": []}
    current = [point for point in points if point[2] == reset]
    if not current or not reset:
        return result
    observed, used, _ = current[-1]
    result.update(observedAt=observed, remaining=100 - used, cycleUsed=used)
    cycle_start = reset - 7 * DAY
    first = midnight(cycle_start)
    reset_observed = (
        cycle_start <= current[0][0] <= cycle_start + GAP
        and any(previous_reset == cycle_start and cycle_start - GAP <= at < cycle_start
                for at, _, previous_reset in points)
    )
    segments = [[]]
    for point in current:
        if segments[-1] and point[1] < segments[-1][-1][1]:
            segments.append([])
        segments[-1].append(point)

    start, estimated = None, False
    for day in range(first, min(today, midnight(reset - 1)) + 1, DAY):
        value, partial, approximate = None, True, False
        for segment in reversed(segments):
            opening, opening_estimated = boundary(segment, day)
            if day == first and reset_observed and segment is segments[0]:
                opening, opening_estimated = 0, False
            closing, closing_estimated = boundary(segment, day + DAY)
            if day == today and live and segment is segments[-1] and observed >= day:
                start, estimated = opening, opening_estimated
                closing = used
            if opening is not None and closing is not None:
                value = closing - opening
                partial, approximate = False, opening_estimated or closing_estimated
                break
            within = [p for p in segment if day <= p[0] < day + DAY]
            if len(within) > 1:
                delta = within[-1][1] - within[0][1]
                value = delta if value is None else max(value, delta)
        result["days"].append({"date": date_at(day).strftime("%d/%m"), "today": day == today,
                               "used": round(value, 4) if value is not None else None,
                               "partial": partial, "estimated": approximate})
    if not live or reset <= now:
        return result
    end_today = min(today + DAY, reset)
    planned = max(0, TARGET - used)
    result["pace"] = planned * DAY / (reset - now)
    if start is None:
        return result
    day_start = max(today, cycle_start)
    budget = max(0, TARGET - start) * (end_today - day_start) / (reset - day_start)
    spent = max(0, used - start)
    result.update(budget=budget, spent=spent, estimated=estimated,
                  available=math.floor(max(0, budget - spent) * 10 + 1e-9) / 10,
                  level="over" if spent > budget else "near" if spent >= budget * .8 else "ok")
    if reset > end_today:
        future = max(0, planned - max(0, budget - spent))
        result["futurePace"] = future * DAY / (reset - end_today)
    return result


def latest(payload, now):
    provider = next((p for p in payload["providers"] if p["id"] == "codex"), {})
    if provider.get("source") != "codex-app-server" or provider.get("error"):
        return None
    limit = next((x for x in provider["limits"] if x["windowSec"] == 604800), {})
    at, used, reset = provider.get("updatedAt"), limit.get("percent"), limit.get("resetsAt")
    if (type(at) is int and type(reset) is int and type(used) in (float, int)
            and 0 <= used <= 100 and now - GAP <= at <= now < reset <= at + 7 * DAY):
        return [at, used, reset]
    return None


def enrich_chart(report, imported, points, now):
    if not report["days"]:
        return
    imported = [point for point in imported if point[2] == report["resetAt"]]
    cycle = imported + [point for point in points if point[2] == report["resetAt"]]
    if imported:
        historical = summarize(cycle, now, report["resetAt"], report["live"])["days"]
        for current, recovered in zip(report["days"], historical):
            if recovered["used"] is not None and (
                current["used"] is None or (current["partial"] and (
                    not recovered["partial"] or recovered["used"] > current["used"]
                ))
            ):
                current.update(used=recovered["used"], partial=recovered["partial"], estimated=True)
    reconcile_chart(report, cycle)


def reconcile_chart(report, points):
    cycle_start = report["resetAt"] - 7 * DAY
    first_at, first_used, _ = points[0]
    first_day = midnight(cycle_start)
    last_by_day = {midnight(at): used for at, used, _ in points}
    opening = 0 if first_used == 0 and cycle_start <= first_at <= cycle_start + GAP else None
    for index, entry in enumerate(report["days"]):
        day = first_day + index * DAY
        closing, _ = boundary(points, day + DAY)
        # A day without a closing boundary keeps the last reading from that day.
        provisional = closing is None and not entry["today"]
        end = closing if closing is not None else last_by_day.get(day)
        if opening is not None and end is not None and opening <= end <= report["cycleUsed"]:
            used = round(end - opening, 4)
            if entry["used"] != used or entry["partial"] != provisional:
                entry.update(used=used, partial=provisional, estimated=True)
        opening = closing


def read_imported_history(path):
    try:
        points = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return []
    if not isinstance(points, list) or not all(
        isinstance(point, list) and len(point) == 3 and type(point[0]) is int
        and type(point[1]) in (float, int) and 0 <= point[1] <= 100
        and type(point[2]) is int
        for point in points
    ):
        return []
    if any(first[0] >= second[0] for first, second in zip(points, points[1:])):
        return []
    return points


def request(path, payload=None):
    data = None if payload is None else json.dumps(payload).encode("utf-8")
    req = Request(BASE + path, data=data, headers={"Content-Type": "application/json"})
    with urlopen(req, timeout=8) as response:
        body = response.read()
        return json.loads(body) if body else None


def main():
    payload = request("/api/quotas")
    now = int(datetime.now(timezone.utc).timestamp() * 1000)
    directory = Path(os.environ["APPDATA"]) / "PhoneBox" / KEY
    directory.mkdir(parents=True, exist_ok=True)
    history = directory / "history.json"
    points = json.loads(history.read_text(encoding="utf-8")) if history.exists() else []
    sample = latest(payload, now)
    if sample and (not points or sample[0] > points[-1][0]):
        points = [p for p in points if p[0] >= now - 15 * DAY] + [sample]
        temp = history.with_suffix(".tmp")
        temp.write_text(json.dumps(points, separators=(",", ":")), encoding="utf-8")
        temp.replace(history)
    reset = points[-1][2] if points else None
    report = summarize(points, now, reset, bool(sample and points and sample == points[-1]))
    imported = read_imported_history(directory / "imported-history.json")
    enrich_chart(report, imported, points, now)
    request("/api/push/" + KEY, report)


if __name__ == "__main__":
    main()
