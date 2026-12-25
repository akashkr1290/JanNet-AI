"""JanNet Society helpdesk category (POST /api/v1/ai/society/categorize)."""
from __future__ import annotations

import asyncio
import base64

import pytest
from fastapi.testclient import TestClient

from app.config import get_settings
from app.main import app
from app.schemas.society import CategorySource
from app.services import society_category_service as svc

client = TestClient(app)
AUTH = {"X-Internal-Api-Key": get_settings().ai_service_api_key}
URL = "/api/v1/ai/society/categorize"


@pytest.fixture
def gemini_key(monkeypatch):
    monkeypatch.setattr(get_settings(), "gemini_api_key", "test-key")
    yield


@pytest.fixture
def no_gemini_key(monkeypatch):
    monkeypatch.setattr(get_settings(), "gemini_api_key", "")
    yield


# ---- keyword fallback ----

@pytest.mark.parametrize("text, expected", [
    ("Kitchen tap leaking since morning, pipe below sink is wet", "PLUMBING"),
    ("रसोई का नल टपक रहा है", "PLUMBING"),
    ("Corridor light and switch not working", "ELECTRICAL"),
    ("Lift stops at 7th floor", "LIFT"),
    ("Garbage not picked, bad smell near stairs", "CLEANING"),
    ("सीढ़ियों के पास कचरा और बदबू", "CLEANING"),
    ("Someone parked a car in my parking slot", "PARKING"),
    ("Stranger roaming, guard not at gate, chori ho gayi", "SECURITY"),
    ("No water since morning, tank empty", "WATER"),
])
def test_keyword_guess_finds_the_team(text, expected):
    code, confidence = svc.keyword_guess(text)
    assert code == expected
    assert confidence > 0


def test_one_keyword_is_weak_two_are_strong():
    assert svc.keyword_guess("the fan") == ("ELECTRICAL", svc.KEYWORD_WEAK)
    assert svc.keyword_guess("fan and light") == ("ELECTRICAL", svc.KEYWORD_STRONG)


def test_no_match_or_tie_gives_other_with_zero_confidence():
    assert svc.keyword_guess("please help") == ("OTHER", 0.0)
    assert svc.keyword_guess("lift and parking") == ("OTHER", 0.0)


def test_words_inside_other_words_do_not_count():
    # "tap" inside "laptop", "car" inside "carpet"
    assert svc.keyword_guess("my laptop carpet") == ("OTHER", 0.0)


# ---- Gemini reply parsing ----

def test_parse_reply_reads_json_and_clamps_confidence():
    assert svc.parse_reply('{"category": "lift", "confidence": 1.7, "summary": " Lift stuck "}') == ("LIFT", 1.0, "Lift stuck")
    assert svc.parse_reply('```json\n{"category":"WATER","confidence":0.4}\n```') == ("WATER", 0.4, None)


@pytest.mark.parametrize("reply", ["", "not json", '{"category": "ROADS", "confidence": 0.9}', "[1, 2]"])
def test_parse_reply_rejects_unusable_answers(reply):
    category, _confidence, _summary = svc.parse_reply(reply)
    assert category is None


def test_parse_reply_ignores_boolean_confidence():
    assert svc.parse_reply('{"category": "LIFT", "confidence": true}') == ("LIFT", None, None)


def test_prompt_keeps_resident_words_and_lists_every_category():
    p = svc.build_prompt("नल टपक रहा है", "FLAT", with_photo=False)
    assert "नल टपक रहा है" in p
    assert "inside the resident's own flat" in p
    for code in svc.CATEGORY_CODES:
        assert code in p


# ---- categorize() routing ----

def _run(coro):
    return asyncio.run(coro)


def test_without_key_uses_keywords(no_gemini_key):
    r = _run(svc.categorize("Kitchen tap leaking, pipe wet", "FLAT", None))
    assert r.source == CategorySource.KEYWORDS
    assert r.category == "PLUMBING"
    assert r.needs_review is False  # two keywords -> 0.7 >= 0.6
    assert r.fallback_reason == "GEMINI_API_KEY not configured"


def test_weak_keyword_guess_needs_review(no_gemini_key):
    r = _run(svc.categorize("the fan", None, None))
    assert r.category == "ELECTRICAL"
    assert r.needs_review is True


def test_confident_gemini_answer_is_used(gemini_key, monkeypatch):
    async def fake(description, location_type, photo, names):
        return "LIFT", 0.92, "Lift stops between floors"
    monkeypatch.setattr(svc, "_call_gemini", fake)
    r = _run(svc.categorize("lift ruk jata hai", "COMMON", None))
    assert (r.category, r.confidence, r.needs_review, r.source) == ("LIFT", 0.92, False, CategorySource.GEMINI)
    assert r.summary == "Lift stops between floors"


def test_unsure_gemini_answer_needs_review(gemini_key, monkeypatch):
    async def fake(description, location_type, photo, names):
        return "CLEANING", 0.48, None
    monkeypatch.setattr(svc, "_call_gemini", fake)
    r = _run(svc.categorize("something smells", "COMMON", None))
    assert r.category == "CLEANING" and r.needs_review is True


def test_gemini_error_falls_back_to_keywords(gemini_key, monkeypatch):
    async def boom(description, location_type, photo, names):
        raise RuntimeError("quota")
    monkeypatch.setattr(svc, "_call_gemini", boom)
    r = _run(svc.categorize("No water, tank empty, motor off", None, None))
    assert r.source == CategorySource.KEYWORDS
    assert r.category == "WATER"
    assert r.fallback_reason == "api_error: RuntimeError"


def test_unusable_gemini_reply_falls_back(gemini_key, monkeypatch):
    async def junk(description, location_type, photo, names):
        return None, None, None
    monkeypatch.setattr(svc, "_call_gemini", junk)
    r = _run(svc.categorize("please help", None, None))
    assert r.fallback_reason == "unusable_reply"
    assert r.category == "OTHER" and r.needs_review is True


def test_photo_is_not_sent_unless_enabled(gemini_key, monkeypatch):
    seen = {}

    async def fake(description, location_type, photo, names):
        seen["photo"] = photo
        return "PLUMBING", 0.9, None
    monkeypatch.setattr(svc, "_call_gemini", fake)
    _run(svc.categorize("tap", "FLAT", b"\xff\xd8\xff photo"))
    assert seen["photo"] is None
    monkeypatch.setattr(get_settings(), "society_send_photos_to_gemini", True)
    _run(svc.categorize("tap", "FLAT", b"\xff\xd8\xff photo"))
    assert seen["photo"] == b"\xff\xd8\xff photo"


# ---- the society's own categories ----

OWN = {"PLUMBING": "Plumbing", "LIFT": "Garden", "C_1": "Pest control", "C_2": "कीट नियंत्रण", "OTHER": "Other"}


def test_own_categories_are_found_by_their_name():
    assert svc.keyword_guess("Need pest control in kitchen", OWN) == ("C_1", svc.KEYWORD_STRONG)
    assert svc.keyword_guess("रसोई में कीट हैं", {"C_2": "कीट", "OTHER": "Other"}) == ("C_2", svc.KEYWORD_WEAK)
    assert svc.keyword_guess("kitchen tap", OWN) == ("PLUMBING", svc.KEYWORD_WEAK)


def test_renamed_and_removed_built_in_categories_lose_their_old_words():
    assert svc.keyword_guess("lift is stuck", OWN) == ("OTHER", 0.0)
    assert svc.keyword_guess("garden is dry", OWN) == ("LIFT", svc.KEYWORD_WEAK)
    assert svc.keyword_guess("car in my parking", OWN) == ("OTHER", 0.0)


def test_prompt_and_reply_use_the_own_list():
    p = svc.build_prompt("cockroaches", "FLAT", False, OWN)
    assert "Allowed categories: PLUMBING, LIFT, C_1, C_2, OTHER." in p
    assert "C_1 = Pest control." in p and "LIFT = Garden." in p and "PARKING" not in p
    assert svc.parse_reply('{"category": "C_1", "confidence": 0.9}', OWN)[0] == "C_1"
    assert svc.parse_reply('{"category": "PARKING", "confidence": 0.9}', OWN)[0] is None


def test_gemini_gets_the_own_list(gemini_key, monkeypatch):
    async def fake(description, location_type, photo, names):
        assert names == OWN
        return "C_1", 0.9, None
    monkeypatch.setattr(svc, "_call_gemini", fake)
    assert _run(svc.categorize("cockroaches", "FLAT", None, OWN)).category == "C_1"


def test_endpoint_takes_the_own_list(no_gemini_key):
    own = [{"code": "C_1", "name": "Pest control"}]
    r = client.post(URL, headers=AUTH, json={"description": "pest control please", "categories": own})
    assert r.status_code == 200 and r.json()["category"] == "C_1"
    r = client.post(URL, headers=AUTH, json={"description": "please help", "categories": own})
    assert r.json()["category"] == "OTHER" and r.json()["needs_review"] is True
    bad = [{"code": "c 1", "name": "Pest"}]
    assert client.post(URL, headers=AUTH, json={"description": "tap", "categories": bad}).status_code == 422


# ---- HTTP contract ----

def test_endpoint_requires_internal_key():
    assert client.post(URL, json={"description": "tap leaking"}).status_code == 401


def test_endpoint_returns_category(no_gemini_key):
    r = client.post(URL, headers=AUTH, json={"description": "Corridor light and switch broken", "location_type": "COMMON"})
    assert r.status_code == 200
    body = r.json()
    assert body["category"] == "ELECTRICAL"
    assert body["source"] == "KEYWORDS"
    assert set(body) == {"category", "confidence", "needs_review", "summary", "source", "fallback_reason"}


@pytest.mark.parametrize("payload", [
    {"description": ""},
    {"description": "x" * 2001},
    {"description": "tap", "location_type": "ROOF"},
])
def test_endpoint_validates_input(payload):
    assert client.post(URL, headers=AUTH, json=payload).status_code == 422


def test_endpoint_rejects_bad_base64(no_gemini_key):
    r = client.post(URL, headers=AUTH, json={"description": "tap", "image_base64": "%%%"})
    assert r.status_code == 400


def test_endpoint_accepts_a_photo(no_gemini_key):
    photo = base64.b64encode(b"\xff\xd8\xff\xe0fake-jpeg").decode()
    r = client.post(URL, headers=AUTH, json={"description": "tap leaking pipe", "image_base64": photo})
    assert r.status_code == 200 and r.json()["category"] == "PLUMBING"
