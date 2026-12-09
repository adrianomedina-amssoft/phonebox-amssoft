from datetime import datetime, timedelta, timezone
from pathlib import Path

from playwright.sync_api import sync_playwright


midnight = datetime(2026, 12, 10, 4, tzinfo=timezone.utc)
day_end = int(midnight.timestamp() * 1000)
report = {
    "live": True,
    "publishedAt": day_end - 60000,
    "observedAt": day_end - 120000,
    "dayEndsAt": day_end,
    "resetAt": day_end + 86400000,
    "days": [{"today": False, "date": "08/12", "used": 16, "estimated": True},
             {"today": True, "date": "09/12", "used": 11, "estimated": True}],
    "remaining": 40,
    "cycleUsed": 60,
    "available": 4.2,
    "budget": 12.2,
    "spent": 8,
    "level": "ok",
}
html = Path(__file__).with_name("widget.html").read_text(encoding="utf-8")
with sync_playwright() as playwright:
    browser = playwright.chromium.launch(channel="chrome")
    page = browser.new_page()
    before = midnight - timedelta(seconds=1)
    page.clock.install(time=before)
    page.clock.pause_at(before + timedelta(milliseconds=500))
    page.evaluate("""
        report => {
            window.phonebox = {
                on: (type, callback) => {
                    window.updateReport = data => callback({'codex-daily-budget': {data}});
                    window.updateReport(report);
                }
            };
        }
    """, report)
    page.set_content(html)
    assert page.locator("#headline").inner_text() == "4,2% hoje pelo ritmo do ciclo"
    assert page.locator("#cycle-usage").inner_text() == "Ciclo: 60% · 33% sem dia confirmado"
    assert page.locator("#goal-label").inner_text() == "Meta de hoje: 14%* · usado: 11%*"
    assert page.locator("#goal-status").inner_text() == "Restam 3 pontos percentuais"
    assert page.locator("#goal-progress").evaluate("(bar) => [bar.value, bar.max]") == [11, 14]
    page.evaluate("data => window.updateReport(data)", {**report, "available": 2})
    assert page.locator("#goal-status").inner_text() == "Restam 2 pontos percentuais pelo ritmo do ciclo"
    assert page.locator("#goal-progress").evaluate("(bar) => [bar.value, bar.max]") == [11, 14]
    page.evaluate("data => window.updateReport(data)", {**report, "available": 0, "level": "over"})
    assert page.locator("#goal-status").inner_text() == "Sem folga pelo ritmo do ciclo"
    partial_yesterday = [{**report["days"][0], "partial": True}, report["days"][1]]
    page.evaluate("data => window.updateReport(data)", {
        **report, "available": None, "pace": 12.2, "days": partial_yesterday,
    })
    assert page.locator("#goal-label").inner_text() == "Meta de hoje: até 14%* · usado: 11%*"
    assert page.locator("#goal-status").inner_text() == "Até 3 pontos percentuais"
    page.evaluate("data => window.updateReport(data)", {
        **report, "available": 2, "days": partial_yesterday,
    })
    assert page.locator("#goal-status").inner_text() == "Até 2 pontos percentuais pelo ritmo do ciclo"
    page.evaluate("data => window.updateReport(data)", {
        **report, "days": [report["days"][0], {**report["days"][1], "used": 15}],
    })
    assert page.locator("#goal-status").inner_text() == "1 ponto percentual acima da meta"
    page.evaluate("data => window.updateReport(data)", {
        **report, "days": [{**report["days"][0], "used": 12}, {**report["days"][1], "partial": True}],
    })
    assert page.locator("#goal-label").inner_text() == "Meta de hoje: 15%"
    assert page.locator("#goal-status").inner_text() == "Folga de hoje ainda indisponível"
    assert page.locator("#goal-progress").is_hidden()
    page.evaluate("data => window.updateReport(data)", report)
    page.clock.run_for(500)
    assert page.locator("#headline").inner_text() == "Aguardando cota ao vivo"
    assert page.locator("#daily-goal").is_hidden()
    assert page.locator("#days li").last.inner_text() == "09/12 11%*"

print("Meta visual: teto do ciclo, histórico parcial e vencimento à meia-noite verificados.")
