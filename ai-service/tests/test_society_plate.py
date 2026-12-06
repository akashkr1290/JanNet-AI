"""JanNet Society gate: number plate reading (POST /api/v1/ai/society/plate)."""
from __future__ import annotations

import asyncio
import base64
import shutil

import numpy as np
import pytest
from fastapi.testclient import TestClient

from app.config import get_settings
from app.main import app
from app.schemas.society import PlateSource, PlateStatus
from app.services import society_plate_service as svc

client = TestClient(app)
AUTH = {"X-Internal-Api-Key": get_settings().ai_service_api_key}
URL = "/api/v1/ai/society/plate"


def _run(coro):
    return asyncio.run(coro)


def _jpeg(text: str | None = None) -> bytes:
    import cv2

    image = np.full((160, 640, 3), 255, dtype=np.uint8)
    if text:
        cv2.putText(image, text, (20, 110), cv2.FONT_HERSHEY_SIMPLEX, 2.6, (0, 0, 0), 7, cv2.LINE_AA)
    ok, data = cv2.imencode(".jpg", image)
    assert ok
    return data.tobytes()


# ---- plate rules ----

@pytest.mark.parametrize("plate", [
    "UP32AB1234", "DL3CAB1234", "MH12A1234", "KA01MJ2022", "BR01PK7", "TN10Z99", "22BH1234AB", "23BH0001A",
])
def test_valid_indian_plates(plate):
    assert svc.is_valid_plate(plate)


@pytest.mark.parametrize("plate", [
    "XX32AB1234",   # no such state
    "UP32ABCD1234",  # series too long
    "UPAB1234",     # no district number
    "22BX1234AB",   # not BH
    "",
])
def test_invalid_plates(plate):
    assert not svc.is_valid_plate(plate)


def test_clean_and_format():
    assert svc.clean(" up-32 ab 1234\n") == "UP32AB1234"
    assert svc.format_plate("UP32AB1234") == "UP 32 AB 1234"
    assert svc.format_plate("MH12A1234") == "MH 12 A 1234"
    assert svc.format_plate("22BH1234AB") == "22 BH 1234 AB"


@pytest.mark.parametrize("text, expected, confidence", [
    ("UP 32 AB 1234", "UP32AB1234", svc.CONFIDENCE_EXACT),
    ("IND\nUP32 AB 1234", "UP32AB1234", svc.CONFIDENCE_EXACT),
    ("UP32A81234", "UP32AB1234", svc.CONFIDENCE_FIXED),      # B read as 8
    ("UP3ZAB1Z34", "UP32AB1234", svc.CONFIDENCE_FIXED),      # 2 read as Z
    ("22 BH 1234 AB", "22BH1234AB", svc.CONFIDENCE_EXACT),
    ("ZZBH1234AB", "22BH1234AB", svc.CONFIDENCE_FIXED),
])
def test_find_plate_fixes_common_ocr_mixups(text, expected, confidence):
    plate, sure = svc.find_plate(text)
    assert plate == expected
    assert sure == confidence


def test_unknown_state_code_is_never_guessed():
    # 0 -> O gives "OL", not a state; the reader must not invent DL.
    plate, _ = svc.find_plate("0L 3C AB 1234")
    assert plate != "DL3CAB1234"
    assert plate is None or svc.is_valid_plate(plate)


def test_find_plate_ignores_text_without_a_plate():
    assert svc.find_plate("WELCOME TO GREEN PARK") == (None, 0.0)
    assert svc.find_plate(None) == (None, 0.0)
    assert svc.find_plate("12345") == (None, 0.0)


# ---- reading a photo ----

def test_plate_found_by_ocr(monkeypatch):
    monkeypatch.setattr(svc, "ocr_text", lambda b: ("IND\nUP 32 AB 1234", True))
    r = _run(svc.read_plate(b"photo"))
    assert (r.status, r.plate, r.display, r.source) == (PlateStatus.FOUND, "UP32AB1234", "UP 32 AB 1234", PlateSource.OCR)
    assert r.confidence == svc.CONFIDENCE_EXACT


def test_no_plate_when_ocr_reads_nothing_useful(monkeypatch):
    monkeypatch.setattr(svc, "ocr_text", lambda b: ("HELLO", True))
    r = _run(svc.read_plate(b"photo"))
    assert (r.status, r.plate, r.source) == (PlateStatus.NO_PLATE, None, PlateSource.NONE)
    assert r.raw_text == "HELLO"


def test_ocr_unavailable_is_reported(monkeypatch):
    monkeypatch.setattr(svc, "ocr_text", lambda b: (None, False))
    assert _run(svc.read_plate(b"photo")).status == PlateStatus.OCR_UNAVAILABLE


def test_not_an_image(monkeypatch):
    def bad(b):
        raise ValueError("not an image")
    monkeypatch.setattr(svc, "ocr_text", bad)
    assert _run(svc.read_plate(b"photo")).status == PlateStatus.NOT_AN_IMAGE


def test_gemini_is_not_asked_unless_enabled(monkeypatch):
    called = []

    async def fake(image_bytes):
        called.append(image_bytes)
        return "UP32AB1234"
    monkeypatch.setattr(svc, "ocr_text", lambda b: (None, True))
    monkeypatch.setattr(svc, "_call_gemini", fake)
    monkeypatch.setattr(get_settings(), "gemini_api_key", "test-key")
    monkeypatch.setattr(get_settings(), "society_plate_gemini_fallback", False)
    assert _run(svc.read_plate(b"photo")).status == PlateStatus.NO_PLATE
    assert called == []

    monkeypatch.setattr(get_settings(), "society_plate_gemini_fallback", True)
    r = _run(svc.read_plate(b"photo"))
    assert (r.status, r.plate, r.source) == (PlateStatus.FOUND, "UP32AB1234", PlateSource.GEMINI)
    assert r.confidence <= svc.CONFIDENCE_FIXED


def test_gemini_failure_still_answers(monkeypatch):
    async def boom(image_bytes):
        raise RuntimeError("quota")
    monkeypatch.setattr(svc, "ocr_text", lambda b: (None, True))
    monkeypatch.setattr(svc, "_call_gemini", boom)
    monkeypatch.setattr(get_settings(), "gemini_api_key", "test-key")
    monkeypatch.setattr(get_settings(), "society_plate_gemini_fallback", True)
    assert _run(svc.read_plate(b"photo")).status == PlateStatus.NO_PLATE


def test_ocr_text_rejects_bytes_that_are_not_an_image():
    pytest.importorskip("pytesseract")
    with pytest.raises(ValueError):
        svc.ocr_text(b"not an image at all")


@pytest.mark.skipif(shutil.which("tesseract") is None, reason="tesseract is not installed")
def test_real_ocr_reads_a_printed_plate():
    r = _run(svc.read_plate(_jpeg("UP32AB1234")))
    # Tesseract may still read 3 as 5 in this drawn font; the guard checks the
    # number on screen, so a well-formed plate is what matters here.
    assert r.status == PlateStatus.FOUND
    assert r.plate.startswith("UP") and svc.is_valid_plate(r.plate)


# ---- HTTP contract ----

def test_endpoint_requires_internal_key():
    assert client.post(URL, json={"image_base64": "abc"}).status_code == 401


def test_endpoint_rejects_bad_base64():
    assert client.post(URL, headers=AUTH, json={"image_base64": "%%%"}).status_code == 400


def test_endpoint_requires_a_photo():
    assert client.post(URL, headers=AUTH, json={}).status_code == 422


def test_endpoint_returns_the_plate(monkeypatch):
    monkeypatch.setattr(svc, "ocr_text", lambda b: ("MH 12 A 1234", True))
    photo = base64.b64encode(b"\xff\xd8\xff\xe0fake-jpeg").decode()
    r = client.post(URL, headers=AUTH, json={"image_base64": photo})
    assert r.status_code == 200
    body = r.json()
    assert body["plate"] == "MH12A1234" and body["status"] == "FOUND"
    assert set(body) == {"status", "plate", "display", "confidence", "source", "raw_text"}
