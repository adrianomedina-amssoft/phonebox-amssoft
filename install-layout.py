import json
import os
from pathlib import Path
from urllib.request import Request, urlopen

base = "http://127.0.0.1:8765/api/settings"
with urlopen(base, timeout=8) as response:
    version = response.headers["X-Config-Version"]
    config = json.load(response)

page = next(p for p in config["pages"] if p["id"] == "ai")
key = "codex-daily-budget"
widget = next((w for w in page["widgets"] if w["id"] == key), None)
if widget is None:
    if len(page["widgets"]) != 1 or page["widgets"][0]["id"] != "quotas":
        raise SystemExit("A página ganhou outros widgets. Revisar posições antes de alterar.")
    directory = Path(os.environ["APPDATA"]) / "PhoneBox" / key
    directory.mkdir(parents=True, exist_ok=True)
    backup = directory / "layout-before.json"
    if not backup.exists():
        with backup.open("x", encoding="utf-8") as file:
            json.dump({"page": page, "codexLiveQuota": config["codexBar"]["codexLiveQuota"]}, file)

    config["codexBar"]["codexLiveQuota"] = True
    page["upright"] = True
    page["widgets"][0].update(x=0, y=0, w=12, h=3, upright={"x": 0, "y": 0, "w": 6, "h": 5})
    widget = {"id": key, "type": "html", "x": 0, "y": 3, "w": 12, "h": 3,
              "upright": {"x": 0, "y": 5, "w": 6, "h": 7}, "options": {}}
    page["widgets"].append(widget)
if widget["type"] != "html":
    raise SystemExit("O widget instalado não é Custom HTML.")
widget["options"]["html"] = Path(__file__).with_name("widget.html").read_text(encoding="utf-8")
request = Request(base, method="PUT", data=json.dumps(config).encode("utf-8"),
                  headers={"Content-Type": "application/json", "X-Config-Version": version})
with urlopen(request, timeout=15) as response:
    print("Settings HTTP", response.status)
