"""JanNet Society community board check (POST /api/v1/ai/society/moderate)."""
from __future__ import annotations

import asyncio

import pytest
from fastapi.testclient import TestClient

from app.config import get_settings
from app.main import app
from app.schemas.society import ModerationReason, ModerationSource, ModerationVerdict
from app.services import society_moderation_service as svc

client = TestClient(app)
AUTH = {"X-Internal-Api-Key": get_settings().ai_service_api_key}
URL = "/api/v1/ai/society/moderate"


@pytest.fixture
def gemini_on(monkeypatch):
    monkeypatch.setattr(get_settings(), "gemini_api_key", "test-key")
    monkeypatch.setattr(get_settings(), "society_moderation_use_gemini", True)
    yield


@pytest.fixture
def gemini_off(monkeypatch):
    monkeypatch.setattr(get_settings(), "society_moderation_use_gemini", False)
    yield


def run(text):
    return asyncio.run(svc.moderate(text))


@pytest.mark.parametrize("text", [
    "Water tank cleaning on Sunday from 10 AM to 2 PM.",
    "Found a set of keys near the Tower C lift. Kept with the guard.",
    "Kal society meeting hai, sab log aaiye.",
    "कल पानी नहीं आएगा, कृपया पानी भर लें।",
    "Selling a used study table, Rs 1500, call me on 98765 43210.",
    "A stray kutta near gate 2 is scaring kids, please call the municipality.",
    "Meeting at the club house: https://example.com/agenda",
])
def test_ordinary_posts_are_allowed(gemini_off, text):
    r = run(text)
    assert r.verdict == ModerationVerdict.ALLOW and r.reasons == [] and r.source == ModerationSource.RULES


@pytest.mark.parametrize("text", [
    "The secretary is an idiot.",
    "Tu chutiya hai kya",
    "ये आदमी हरामी है",
    "BC kaun gaadi yaha park karta hai",
])
def test_abuse_is_held(gemini_off, text):
    r = run(text)
    assert r.verdict == ModerationVerdict.HOLD and ModerationReason.ABUSE in r.reasons
    assert r.note.startswith("Held:")


@pytest.mark.parametrize("text", ["I will kill you if you park there again", "Kal se dekh lunga tujhe", "तुझे मार दूंगा"])
def test_threats_are_held(gemini_off, text):
    r = run(text)
    assert r.verdict == ModerationVerdict.HOLD and r.reasons[0] == ModerationReason.THREAT


@pytest.mark.parametrize("text", [
    "Earn money from home! Click here bit.ly/abc",
    "Visit https://a.com https://b.com https://c.com now",
    "BUY THE BEST WATER PURIFIER TODAY ONLY CALL NOW",
    "Hiiiiiiiiiiiiiiii everyone",
])
def test_spam_is_held(gemini_off, text):
    r = run(text)
    assert r.verdict == ModerationVerdict.HOLD and ModerationReason.SPAM in r.reasons


@pytest.mark.parametrize("text", [
    "My Aadhaar is 1234 5678 9012, please verify",
    "Pay to card 4111 1111 1111 1111",
    "PAN ABCDE1234F for the receipt",
])
def test_id_numbers_are_held(gemini_off, text):
    r = run(text)
    assert r.verdict == ModerationVerdict.HOLD and ModerationReason.PERSONAL_DATA in r.reasons


def test_ten_digit_phone_is_not_personal_data(gemini_off):
    assert run("Plumber number 9876543210").verdict == ModerationVerdict.ALLOW


def test_rules_hold_before_gemini_is_asked(gemini_on, monkeypatch):
    async def boom(_):
        raise AssertionError("Gemini must not be called")
    monkeypatch.setattr(svc, "_call_gemini", boom)
    assert run("you idiot").source == ModerationSource.RULES


def test_gemini_second_opinion_can_hold(gemini_on, monkeypatch):
    async def fake(_):
        return ModerationVerdict.HOLD, [ModerationReason.HATE], "insults a community"
    monkeypatch.setattr(svc, "_call_gemini", fake)
    r = run("A long post that the rules do not catch")
    assert r.verdict == ModerationVerdict.HOLD and r.reasons == [ModerationReason.HATE]
    assert r.source == ModerationSource.GEMINI and r.note == "Held: insults a community"


def test_gemini_allow(gemini_on, monkeypatch):
    async def fake(_):
        return ModerationVerdict.ALLOW, [], None
    monkeypatch.setattr(svc, "_call_gemini", fake)
    r = run("Lift in Tower B is fixed now")
    assert r.verdict == ModerationVerdict.ALLOW and r.source == ModerationSource.GEMINI and r.note is None


def test_gemini_error_keeps_rules_answer(gemini_on, monkeypatch):
    async def boom(_):
        raise RuntimeError("quota test-key")
    monkeypatch.setattr(svc, "_call_gemini", boom)
    r = run("Lift in Tower B is fixed now")
    assert r.verdict == ModerationVerdict.ALLOW and r.source == ModerationSource.RULES
    assert r.fallback_reason == "api_error: RuntimeError"


def test_gemini_unusable_reply(gemini_on, monkeypatch):
    async def fake(_):
        return None, [], None
    monkeypatch.setattr(svc, "_call_gemini", fake)
    assert run("hello all").fallback_reason == "unusable_reply"


def test_no_key_falls_back(monkeypatch):
    monkeypatch.setattr(get_settings(), "society_moderation_use_gemini", True)
    monkeypatch.setattr(get_settings(), "gemini_api_key", "")
    r = run("hello all")
    assert r.verdict == ModerationVerdict.ALLOW and r.fallback_reason == "GEMINI_API_KEY not configured"


@pytest.mark.parametrize("raw,verdict,reasons", [
    ('{"verdict": "HOLD", "reasons": ["spam", "NOPE"], "note": "ad"}', ModerationVerdict.HOLD, [ModerationReason.SPAM]),
    ('```json\n{"verdict": "ALLOW", "reasons": []}\n```', ModerationVerdict.ALLOW, []),
    ('{"verdict": "HOLD"}', ModerationVerdict.HOLD, [ModerationReason.ABUSE]),
    ('{"verdict": "MAYBE"}', None, []),
    ("not json", None, []),
])
def test_parse_reply(raw, verdict, reasons):
    v, r, _ = svc.parse_reply(raw)
    assert v == verdict and r == reasons


def test_prompt_wraps_the_post():
    p = svc.build_prompt("hello")
    assert "<<<\nhello\n>>>" in p and '"verdict"' in p


def test_endpoint(gemini_off):
    r = client.post(URL, json={"text": "you idiot"}, headers=AUTH)
    assert r.status_code == 200
    body = r.json()
    assert body["verdict"] == "HOLD" and body["reasons"] == ["ABUSE"] and body["source"] == "RULES"


def test_endpoint_needs_key():
    assert client.post(URL, json={"text": "hi"}).status_code == 401


def test_endpoint_rejects_empty_and_long():
    assert client.post(URL, json={"text": ""}, headers=AUTH).status_code in (400, 422)
    assert client.post(URL, json={"text": "a" * 2601}, headers=AUTH).status_code in (400, 422)
