from collect import DAY, midnight, summarize, latest

today = midnight(1893456000000)
now = today + DAY // 2
reset = today + 4 * DAY

def report(used, end=reset):
    return summarize([[today - 60000, 52, end], [today + 60000, 52, end],
                      [now, used, end]], now, end, True)

normal = report(61)
assert (normal["spent"], normal["budget"], normal["available"]) == (9, 11.75, 2.7)
over = report(66)
assert (over["level"], over["futurePace"]) == ("over", 11)
assert report(61, today + DAY // 2 + 60000)["budget"] == 47
partial = summarize([[now, 61, reset]], now, reset, True)
assert "available" not in partial and partial["days"][-1]["partial"]
assert "available" not in summarize([[now, 61, reset]], now, reset, False)
assert latest({"providers": [{"id": "codex", "source": "local"}]}, now) is None
assert latest({"providers": [{"id": "codex", "source": "codex-app-server", "updatedAt": now,
                              "limits": [{"windowSec": 604800, "percent": 0, "resetsAt": None}]}]}, now) is None

corrected = summarize([
    [today - DAY - 60000, 20, reset], [today - DAY + 60000, 20, reset],
    [today - 60000, 35, reset], [today + 60000, 35, reset],
    [now - 120000, 38, reset], [now - 60000, 36, reset], [now, 37, reset],
], now, reset, True)
assert corrected["days"][-2]["used"] == 15 and not corrected["days"][-2]["partial"]
assert corrected["days"][-1]["partial"] and "available" not in corrected

renewal = today + DAY // 4
end = renewal + 7 * DAY
new_points = [[renewal + 60000, 1, end], [now, 5, end]]
renewed = summarize([[renewal - 60000, 95, renewal], *new_points], now, end, True)
assert renewed["days"][-1]["used"] == 5 and not renewed["days"][-1]["partial"]
assert renewed["spent"] == 5 and renewed["available"] == 5.6
assert "available" not in summarize(new_points, now, end, True)
assert renewed["dayEndsAt"] == today + DAY
from collect import enrich_chart

recovered = summarize([[now, 61, reset]], now, reset, True)
live_values = {key: val for key, val in recovered.items() if key != "days"}
enrich_chart(recovered, [[today - DAY + 1000, 42, reset], [today - 1000, 52, reset],
                         [today + 1000, 52, reset], [now - 1000, 60, reset]],
             [[now, 61, reset]], now)
assert recovered["days"][-2]["used"] == 10 and recovered["days"][-2]["estimated"]
assert recovered["days"][-1]["used"] == 9 and recovered["days"][-1]["estimated"]
assert {key: val for key, val in recovered.items() if key != "days"} == live_values
print("Testes de orçamento, lacunas, renovação e recuperação do histórico passaram.")
