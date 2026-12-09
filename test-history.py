import json
import os
import runpy
from datetime import datetime, timezone
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest.mock import patch

import collect


day = collect.midnight(1893456000000)
reset = day + 4 * collect.DAY
points = [[day + offset * 60000, used, reset]
          for offset, used in enumerate((20, 30, 29, 29), start=1)]
report = collect.summarize(points, day + collect.DAY // 2, reset, False)
assert report["days"][-1]["used"] == 10 and report["days"][-1]["partial"]

cycle_start = day - collect.DAY // 2
cycle_reset = cycle_start + 7 * collect.DAY
live = [[day + 420000, 27, cycle_reset]]
imported = [[at, used, cycle_reset] for at, used in (
    (cycle_start + 1000, 0), (day - 240000, 14), (day - 180000, 13),
    (day - 1000, 16), (day + 1000, 17), (day + 2000, 16),
)]
now = day + collect.DAY // 2
report = collect.summarize(live, now, cycle_reset, True)
collect.enrich_chart(report, imported, live, now)
assert [item["used"] for item in report["days"]] == [16, 11]
assert all(item["estimated"] and not item["partial"] for item in report["days"])
assert report["cycleUsed"] == 27 and "available" not in report
report = collect.summarize(live, now, cycle_reset, True)
collect.enrich_chart(report, imported[:-2], live, now)
assert report["days"][-2]["partial"] and report["cycleUsed"] == 27

tomorrow = day + collect.DAY
for samples, remaining in ((live, 0), (live + [[tomorrow + 3600000, 30, cycle_reset]], 3)):
    report = collect.summarize(samples, tomorrow + 3600001, cycle_reset, True)
    collect.enrich_chart(report, imported, samples, tomorrow + 3600001)
    assert [item["used"] for item in report["days"]] == [16, 11, None]
    assert not report["days"][0]["partial"] and report["days"][1]["partial"]
    assert report["cycleUsed"] - sum(item["used"] or 0 for item in report["days"]) == remaining

for unrelated_import in ([], [[cycle_start - 60000, 90, cycle_start]]):
    live_only = imported + live
    report = collect.summarize(live_only, now, cycle_reset, True)
    collect.enrich_chart(report, unrelated_import, live_only, now)
    assert [item["used"] for item in report["days"]] == [16, 11]
    assert report["cycleUsed"] == 27 and "available" not in report

import_points = runpy.run_path(str(Path(__file__).with_name("import-history.py")))["import_points"]
with TemporaryDirectory() as temp:
    root = Path(temp)
    old_session = root / "2026" / "11" / "01"
    old_session.mkdir(parents=True)
    stamp = datetime.fromtimestamp(points[0][0] / 1000, timezone.utc)
    event = {"timestamp": stamp.isoformat(), "payload": {"type": "token_count", "rate_limits": {
        "limit_id": "codex", "secondary": {"window_minutes": 10080,
                                            "resets_at": reset // 1000, "used_percent": 20}}}}
    foreign = json.loads(json.dumps(event))
    foreign["payload"]["rate_limits"]["secondary"]["resets_at"] += 1
    lines = [{"payload": ["token_count", "rate_limits"]}, foreign, event, event]
    (old_session / "session.jsonl").write_text(
        "\n".join(json.dumps(line) for line in lines), encoding="utf-8"
    )
    assert import_points(root, reset, day + collect.DAY) == [points[0]]
    assert import_points(root, reset, points[0][0]) == []

    history_dir = root / "PhoneBox" / collect.KEY
    history_dir.mkdir(parents=True)
    imported = history_dir / "imported-history.json"
    now = int(datetime.now(timezone.utc).timestamp() * 1000)
    live_reset = now + collect.DAY
    source = {"providers": [{"id": "codex", "source": "codex-app-server", "updatedAt": now,
                             "limits": [{"windowSec": 604800, "percent": 27, "resetsAt": live_reset}]}]}
    for invalid in ("{", "{}", "[[1, 2]]", "[[2, 1, 3], [1, 1, 3]]"):
        imported.write_text(invalid, encoding="utf-8")
        with patch.dict(os.environ, {"APPDATA": temp}), patch.object(
            collect, "request", side_effect=[source, None]
        ) as request:
            collect.main()
        path, payload = request.call_args.args
        assert path == "/api/push/" + collect.KEY and payload["live"] and payload["remaining"] == 73
print("Histórico: trecho parcial preservado, sessão antiga importada e cache inválido isolado.")
