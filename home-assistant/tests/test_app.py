import itertools

import pytest
from fastapi.testclient import TestClient

from backend import ai, app as web, guard, knowledge as kb

client = TestClient(web.app)
PHOTO = "data:image/png;base64,iVBORw0KGgo="


class FakeModel:
    """Stands in for Gemini/Ollama: gives the prepared answers in order."""

    name = "fake"
    kind = "gemini"

    def __init__(self, *answers):
        self.answers = list(answers)

    async def ask_json(self, prompt, schema, image=None):
        answer = self.answers.pop(0)
        if isinstance(answer, Exception):
            raise answer
        return answer


def use(monkeypatch, model):
    async def pick(key=""):
        return model

    monkeypatch.setattr(web, "pick_model", pick)


def guide(**body):
    r = client.post("/api/guide", json=body)
    assert r.status_code == 200, r.text
    return r.json()


def value(result, key):
    return next(s for s in result["settings"] if s["key"] == key)


@pytest.mark.parametrize("appliance", kb.APPLIANCES)
def test_every_choice_stays_inside_its_own_limits(appliance):
    fields = kb.APPLIANCES[appliance]["fields"]
    choices = [[(k, v) for v in f.get("options", (f.get("min"), f.get("max")))] for k, f in fields.items()]
    for combo in itertools.product(*choices):
        for eco, sensitive in itertools.product((True, False), repeat=2):
            for lang in kb.LANGS:
                result = kb.recommend(appliance, dict(combo), {"eco": eco, "sensitive": sensitive}, "", lang)
                assert guard.steps_are_safe(result["settings"], result["steps"])
                for s in result["settings"]:
                    if "number" in s:
                        assert s.get("min", -99) <= s["number"] <= s["max"], (combo, s)
                        assert guard.within(s, s["value"]), (combo, s)


@pytest.mark.parametrize(
    "text, appliance, expected",
    [
        ("Beyaz pamuklu gömlekte kahve lekesi var", "washer", {"fabric": "cotton", "colour": "white", "soil": "heavy"}),
        ("KIRMIZI YÜN KAZAK yıkanacak", "washer", {"fabric": "wool", "colour": "coloured"}),
        ("1,5 kg donmuş kıyma çözdür", "microwave", {"task": "defrost", "food": "meat", "grams": 1500}),
        ("reheat 400 g rice", "microwave", {"task": "reheat", "food": "meal", "grams": 400}),
        ("yazın buzdolabı çok dolu, soğutmuyor", "fridge", {"goal": "warm", "fill": "full", "room": "hot"}),
        ("fanlı fırında kek", "oven", {"food": "cake", "fan": "yes"}),
        ("bulaşıkta kurumuş tencere", "dishwasher", {"dishes": "pots", "soil": "heavy"}),
    ],
)
def test_reads_plain_requests(text, appliance, expected):
    assert kb.guess_appliance(text) == appliance
    assert kb.read_needs(appliance, text) == expected


def test_known_advice(monkeypatch):
    use(monkeypatch, None)
    wool = guide(appliance="washer", text="çok kirli yün kazak")
    assert value(wool, "temp")["value"] == "30°C" and value(wool, "spin")["number"] <= 800
    blood = guide(appliance="washer", text="blood on a white shirt", lang="en")
    assert "cold" in " ".join(blood["tips"])
    bleach = guide(appliance="washer", text="çamaşır suyu ile yıkayacağım")
    assert "zehirli gaz" in " ".join(bleach["warnings"])
    foil = guide(appliance="microwave", text="reheat pizza in foil", lang="en")
    assert "fire" in " ".join(foil["warnings"])
    weak, strong = (guide(appliance="microwave", profile={"watts": w}) for w in (600, 1000))
    assert value(weak, "time")["number"] > value(strong, "time")["number"]


def test_choice_by_hand_beats_ai_and_text(monkeypatch):
    seen = {"appliance": "washer", "needs": [{"field": "fabric", "value": "cotton"}, {"field": "nonsense", "value": "x"}]}
    use(monkeypatch, FakeModel(seen, {"mapping": [], "steps": [], "tips": []}))
    result = guide(text="pamuklu", needs={"fabric": "wool"})
    assert result["needs"]["fabric"] == "wool" and value(result, "temp")["number"] == 30


def test_ai_maps_settings_to_the_panel(monkeypatch):
    seen = {"appliance": "washer", "brand": "Arçelik", "controls": [{"name": "Yünlü 30°", "meaning": "Yün programı"}], "needs": [{"field": "fabric", "value": "wool"}]}
    answer = {"mapping": [{"key": "temp", "control": "Program düğmesi", "set_to": "Yünlü 30°"}], "steps": ["Düğmeyi **Yünlü 30°** yapın."], "tips": []}
    use(monkeypatch, FakeModel(seen, answer))
    result = guide(text="kazak", image=PHOTO)
    assert value(result, "temp")["set_to"] == "Yünlü 30°"
    assert result["steps"] == answer["steps"] and result["notices"] == []


@pytest.mark.parametrize(
    "answer",
    [
        {"mapping": [{"key": "temp", "control": "Program", "set_to": "Pamuklu 90°"}], "steps": ["Programı seçin."], "tips": []},
        {"mapping": [], "steps": ["Kazağı **90°C** ile yıkayın."], "tips": []},
        {"mapping": [], "steps": ["Başlatın."], "tips": ["95 °C daha temiz yıkar."]},
    ],
)
def test_unsafe_ai_answer_is_rejected(monkeypatch, answer):
    seen = {"appliance": "washer", "controls": [{"name": "Pamuklu 90°", "meaning": ""}], "needs": [{"field": "fabric", "value": "wool"}]}
    use(monkeypatch, FakeModel(seen, answer))
    result = guide(text="yün kazak", image=PHOTO)
    assert "90" not in str(result["settings"]) and "95" not in str(result["tips"])
    assert "30°C" in " ".join(result["steps"])
    assert result["notices"] == [web.MESSAGES["rejected"]["tr"]]


@pytest.mark.parametrize(
    "setting, text, ok",
    [
        ({"kind": "power", "max": 50, "watts": 800}, "240 W", True),
        ({"kind": "power", "max": 50, "watts": 800}, "800 W", False),
        ({"kind": "power", "max": 50, "watts": 800}, "%100", False),
        ({"kind": "time", "max": 900}, "14:30", True),
        ({"kind": "time", "max": 900}, "45 dk", False),
        ({"kind": "celsius", "min": 1, "max": 5}, "3 / 7", True),  # dial position, not degrees
        ({"kind": "celsius", "min": 1, "max": 5}, "9°C", False),
        ({"kind": "celsius", "min": -26, "max": -18}, "-18°C", True),
        ({"kind": "celsius", "min": -26, "max": -18}, "−12 °C", False),
        ({"kind": "spin", "max": 800}, "1400 devir", False),
        ({"kind": "temp", "max": 40}, "Pamuklu 90", False),
    ],
)
def test_guard(setting, text, ok):
    assert guard.within(setting, text) is ok


def test_ai_failure_still_gives_a_guide(monkeypatch):
    use(monkeypatch, FakeModel(ai.AIError("busy")))
    result = guide(text="beyaz havlu yıkanacak", image=PHOTO)
    assert result["appliance"] == "washer" and result["steps"] and result["source"] is None
    assert ai.ERRORS["busy"]["tr"] in result["notices"][0]


def test_garbage_from_the_model_does_not_crash(monkeypatch):
    seen = {"appliance": "washer", "brand": None, "controls": [None, "x", {"name": "Spin"}], "needs": ["a", {"field": ["b"]}, {"field": "fabric", "value": {}}]}
    use(monkeypatch, FakeModel(seen, {"mapping": "no", "steps": [1, None], "tips": None}))
    assert guide(text="wash", image=PHOTO, lang="en")["steps"]


def test_photo_of_something_else(monkeypatch):
    use(monkeypatch, FakeModel({"appliance": "none"}))
    r = client.post("/api/guide", json={"text": "", "image": PHOTO, "lang": "en"})
    assert r.status_code == 422 and "cannot see" in r.json()["detail"]


def test_photo_without_ai_says_so(monkeypatch):
    use(monkeypatch, None)
    result = guide(appliance="oven", image=PHOTO)
    assert result["notices"] == [web.MESSAGES["photo_needs_ai"]["tr"]]
    assert client.post("/api/chat", json={"guide": {}, "messages": [{"role": "user", "content": "?"}]}).status_code == 503


@pytest.mark.parametrize("bad", [{"image": "http://x/y.png"}, {"appliance": "toaster"}, {"lang": "de"}, {"text": "x" * 1001}])
def test_bad_input(monkeypatch, bad):
    use(monkeypatch, None)
    assert client.post("/api/guide", json={"appliance": "oven", **bad}).status_code in (400, 422)
