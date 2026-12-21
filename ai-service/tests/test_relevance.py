"""
Intake relevance check (POST /api/v1/ai/relevance): a photo that shows no
public civic problem is turned away BEFORE a complaint is stored.

Pinned decisions:
- a YOLOv11 detection of a trained class is always accepted (Gemini cannot
  overrule it);
- otherwise Gemini decides yes/no; a civic problem outside the six specific
  categories is accepted as GENERAL;
- when Gemini cannot answer (no key, timeout, error, unreadable reply) the
  photo is accepted (FALLBACK) - an outage must not stop citizens.
"""
from __future__ import annotations

import asyncio
import base64

import cv2
import numpy as np
import pytest
from fastapi.testclient import TestClient

from app.config import get_settings
from app.main import app
from app.schemas.classify import IssueCategory
from app.schemas.relevance import RelevanceDecidedBy
from app.services import gemini_service as gs
from app.services import relevance_service
from app.services.gemini_service import RelevanceVerdict
from app.services.yolo_service import DetectionResult

client = TestClient(app)
AUTH = {"X-Internal-Api-Key": get_settings().ai_service_api_key}


def _photo_bytes(width: int = 900, height: int = 600) -> bytes:
    rng = np.random.default_rng(7)
    img = rng.integers(60, 200, (height, width, 3)).astype(np.uint8)
    for x in range(0, width, 30):
        cv2.line(img, (x, 0), (x, height), (235, 235, 235), 2)
    return cv2.imencode(".jpg", img)[1].tobytes()


class _FakeYolo:
    def __init__(self, available: bool = True):
        self._available = available

    def is_available(self):
        return self._available


def _use_yolo(monkeypatch, detections, available: bool = True):
    monkeypatch.setattr(relevance_service, "get_yolo_service", lambda: _FakeYolo(available))
    monkeypatch.setattr(relevance_service, "_classify_serialised", lambda _y, _img: (detections, None))


def _use_gemini(monkeypatch, verdict: RelevanceVerdict):
    async def fake(_bytes, _desc=None):
        return verdict
    monkeypatch.setattr(gs, "check_relevance", fake)


def _run(coro):
    return asyncio.run(coro)


# ------------------------------------------------------------- reply parsing

class TestParseRelevanceReply:
    def test_reads_a_plain_json_yes(self):
        assert gs.parse_relevance_reply(
            '{"is_civic_issue": true, "category": "pothole", "reason": "Road has a deep hole"}'
        ) == (True, "POTHOLE", "Road has a deep hole")

    def test_reads_a_fenced_json_no(self):
        text = '```json\n{"is_civic_issue": false, "category": null, "reason": "A selfie"}\n```'
        assert gs.parse_relevance_reply(text) == (False, None, "A selfie")

    def test_unknown_category_is_dropped_not_guessed(self):
        assert gs.parse_relevance_reply('{"is_civic_issue": true, "category": "TREE"}') == (True, None, None)

    @pytest.mark.parametrize("text", ["", "yes it is a pothole", '{"is_civic_issue": "yes"}', "[1, 2]"])
    def test_anything_unclear_stays_unknown(self, text):
        assert gs.parse_relevance_reply(text)[0] is None

    def test_prompt_tells_gemini_to_say_true_when_unsure_and_lists_categories(self):
        prompt = gs.build_relevance_prompt("big hole near school")
        assert "If you are not sure, answer true" in prompt
        assert "GENERAL" in prompt and "POTHOLE" in prompt
        assert "big hole near school" in prompt


# ------------------------------------------------------- Gemini availability

class TestGeminiCheckRelevance:
    def test_no_key_returns_unused_with_reason(self, monkeypatch):
        monkeypatch.setattr(get_settings(), "gemini_api_key", "")
        verdict = _run(gs.check_relevance(b"x"))
        assert verdict.used is False and verdict.is_civic_issue is None
        assert verdict.fallback_reason == "GEMINI_API_KEY not configured"

    def test_api_error_returns_unused_and_never_raises(self, monkeypatch):
        monkeypatch.setattr(get_settings(), "gemini_api_key", "secret-key")

        async def boom(*_a):
            raise ValueError("bad request key=secret-key")
        monkeypatch.setattr(gs, "_relevance_with_retry", boom)
        verdict = _run(gs.check_relevance(b"x"))
        assert verdict.used is False and verdict.fallback_reason == "api_error: ValueError"

    def test_timeout_returns_unused(self, monkeypatch):
        monkeypatch.setattr(get_settings(), "gemini_api_key", "secret-key")
        monkeypatch.setattr(get_settings(), "gemini_timeout_seconds", 0.05)

        async def slow(*_a):
            await asyncio.sleep(1)
        monkeypatch.setattr(gs, "_relevance_with_retry", slow)
        assert _run(gs.check_relevance(b"x")).fallback_reason == "timeout"


# ------------------------------------------------------------------ decision

class TestDecision:
    def test_yolo_detection_is_accepted_even_when_gemini_says_no(self, monkeypatch):
        _use_yolo(monkeypatch, [DetectionResult("pothole", 81.0, {})])
        _use_gemini(monkeypatch, RelevanceVerdict(True, False, None, "Looks like a wall", None))
        result = _run(relevance_service.check(_photo_bytes()))
        assert result.relevant is True
        assert result.decided_by is RelevanceDecidedBy.YOLO
        assert result.category is IssueCategory.POTHOLE
        assert result.message is None

    def test_gemini_no_and_no_yolo_detection_is_rejected_with_a_message(self, monkeypatch):
        _use_yolo(monkeypatch, [])
        _use_gemini(monkeypatch, RelevanceVerdict(True, False, None, "A selfie of a person", None))
        result = _run(relevance_service.check(_photo_bytes()))
        assert result.relevant is False
        assert result.decided_by is RelevanceDecidedBy.GEMINI
        assert result.category is None
        assert result.reason == "A selfie of a person"
        assert "pothole" in result.message

    def test_gemini_yes_without_a_category_is_general(self, monkeypatch):
        _use_yolo(monkeypatch, [])
        _use_gemini(monkeypatch, RelevanceVerdict(True, True, None, "Fallen tree on road", None))
        result = _run(relevance_service.check(_photo_bytes()))
        assert result.relevant is True and result.category is IssueCategory.GENERAL

    def test_gemini_yes_keeps_its_category(self, monkeypatch):
        _use_yolo(monkeypatch, [])
        _use_gemini(monkeypatch, RelevanceVerdict(True, True, "WATER_LEAKAGE", "Pipe leaking", None))
        result = _run(relevance_service.check(_photo_bytes()))
        assert result.relevant is True and result.category is IssueCategory.WATER_LEAKAGE

    def test_gemini_down_accepts_the_photo(self, monkeypatch):
        _use_yolo(monkeypatch, [])
        _use_gemini(monkeypatch, RelevanceVerdict(False, None, None, None, "timeout"))
        result = _run(relevance_service.check(_photo_bytes()))
        assert result.relevant is True
        assert result.decided_by is RelevanceDecidedBy.FALLBACK
        assert result.fallback_reason == "timeout"

    def test_unreadable_gemini_reply_accepts_the_photo(self, monkeypatch):
        _use_yolo(monkeypatch, [])
        _use_gemini(monkeypatch, RelevanceVerdict(True, None, None, None, None))
        result = _run(relevance_service.check(_photo_bytes()))
        assert result.relevant is True
        assert result.decided_by is RelevanceDecidedBy.FALLBACK
        assert result.fallback_reason == "unreadable_reply"

    def test_no_yolo_model_still_lets_gemini_decide(self, monkeypatch):
        _use_yolo(monkeypatch, [], available=False)
        _use_gemini(monkeypatch, RelevanceVerdict(True, False, None, "A plate of food", None))
        assert _run(relevance_service.check(_photo_bytes())).relevant is False

    def test_weak_yolo_detection_below_threshold_does_not_override(self, monkeypatch):
        monkeypatch.setattr(get_settings(), "min_detection_threshold", 50.0)
        _use_yolo(monkeypatch, [DetectionResult("pothole", 30.0, {})])
        _use_gemini(monkeypatch, RelevanceVerdict(True, False, None, "Indoor room", None))
        assert _run(relevance_service.check(_photo_bytes())).relevant is False


# ---------------------------------------------------------------------- HTTP

class TestRelevanceEndpoint:
    def test_requires_the_internal_api_key(self):
        assert client.post("/api/v1/ai/relevance", json={"image_base64": "x"}).status_code == 401

    def test_needs_the_photo_as_base64(self):
        assert client.post("/api/v1/ai/relevance", json={}, headers=AUTH).status_code == 422
        assert client.post("/api/v1/ai/relevance", json={"image_base64": ""}, headers=AUTH).status_code == 422

    def test_image_url_is_not_accepted_so_no_url_is_ever_fetched(self, monkeypatch):
        async def must_not_fetch(*_a, **_k):
            raise AssertionError("a URL was fetched")
        monkeypatch.setattr("app.core.image_fetch._fetch_from_url", must_not_fetch)
        resp = client.post("/api/v1/ai/relevance",
                           json={"image_url": "http://169.254.169.254/latest"}, headers=AUTH)
        assert resp.status_code == 422

    def test_round_trip(self, monkeypatch):
        _use_yolo(monkeypatch, [])
        _use_gemini(monkeypatch, RelevanceVerdict(True, False, None, "A screenshot", None))
        body = {"image_base64": base64.b64encode(_photo_bytes()).decode(), "description": "test"}
        resp = client.post("/api/v1/ai/relevance", json=body, headers=AUTH)
        assert resp.status_code == 200
        data = resp.json()
        assert data["relevant"] is False
        assert data["decided_by"] == "GEMINI"
        assert data["gemini_used"] is True
        assert data["message"]

    def test_undecodable_bytes_are_422(self, monkeypatch):
        _use_yolo(monkeypatch, [])
        _use_gemini(monkeypatch, RelevanceVerdict(False, None, None, None, "GEMINI_API_KEY not configured"))
        body = {"image_base64": base64.b64encode(b"not an image at all").decode()}
        resp = client.post("/api/v1/ai/relevance", json=body, headers=AUTH)
        assert resp.status_code == 422
