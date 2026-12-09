import json
import os
from datetime import datetime, timezone
from pathlib import Path

from collect import DAY, KEY, date_at, latest, request


def import_points(root, reset, cutoff):
    start = reset - 7 * DAY
    points = {}
    conflicts = set()
    # A session's creation date does not constrain its event dates.
    for path in root.rglob("*.jsonl"):
        with path.open("rb") as lines:
            for line in lines:
                if b'"token_count"' not in line or b'"rate_limits"' not in line:
                    continue
                try:
                    event = json.loads(line)
                    payload = event.get("payload") if isinstance(event, dict) else None
                    if not isinstance(payload, dict) or payload.get("type") != "token_count":
                        continue
                    limits = payload.get("rate_limits")
                    if not isinstance(limits, dict) or limits.get("limit_id") not in (None, "codex"):
                        continue
                    stamp = datetime.fromisoformat(event["timestamp"])
                    if stamp.tzinfo is None:
                        continue
                    at = int(stamp.timestamp() * 1000)
                except (ValueError, TypeError, KeyError):
                    continue
                if not start <= at < cutoff:
                    continue
                for key in ("primary", "secondary"):
                    window = limits.get(key)
                    if not isinstance(window, dict):
                        continue
                    used = window.get("used_percent")
                    if (window.get("window_minutes") == 10080
                            and window.get("resets_at") == reset // 1000
                            and type(used) in (float, int) and 0 <= used <= 100
                            and points.setdefault(at, used) != used):
                        conflicts.add(at)
    return [[at, points[at], reset] for at in sorted(points.keys() - conflicts)]


def main():
    payload = request("/api/quotas")
    sample = latest(payload, int(datetime.now(timezone.utc).timestamp() * 1000))
    if sample is None:
        raise SystemExit("Cota semanal ao vivo indisponível.")
    reset = sample[2]
    directory = Path(os.environ["APPDATA"]) / "PhoneBox" / KEY
    points = json.loads((directory / "history.json").read_text(encoding="utf-8"))
    cutoff = min(point[0] for point in points if point[2] == reset)
    root = Path(os.environ.get("CODEX_HOME") or Path.home() / ".codex") / "sessions"
    imported = import_points(root, reset, cutoff)
    if not imported:
        raise SystemExit("Nenhuma leitura anterior corresponde ao ciclo atual.")
    temp = directory / "imported-history.tmp"
    temp.write_text(json.dumps(imported, separators=(",", ":")), encoding="utf-8")
    temp.replace(directory / "imported-history.json")
    print(f"{len(imported)} leituras, de {date_at(imported[0][0]).date()} "
          f"a {date_at(imported[-1][0]).date()}.")


if __name__ == "__main__":
    main()
