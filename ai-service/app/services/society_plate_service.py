"""
JanNet Society gate (Section 4): read an Indian vehicle number plate from a
photo the guard takes.

1. OCR (pytesseract, the same engine as the civic OCR step) runs on a few
   cleaned-up versions of the photo, with only capital letters and digits
   allowed.
2. ``find_plate`` looks for a real Indian plate in what OCR read, fixing the
   usual OCR mix-ups by position (O/0, I/1, S/5, B/8 ...) and checking the
   state code.
3. Only when OCR finds nothing and ``SOCIETY_PLATE_GEMINI_FALLBACK=true``,
   Gemini is asked (off by default: the photo may show the driver).

The guard always sees the number and can correct it, so a wrong or missing
reading never lets a vehicle in by itself. The photo is not stored here.
"""
from __future__ import annotations

import asyncio
import logging
import re

import numpy as np

from app.config import get_settings
from app.schemas.society import PlateReadResponse, PlateSource, PlateStatus
from app.services.gemini_service import _sniff_mime_type, http_timeout_ms, is_transient, redact_secret

logger = logging.getLogger(__name__)

# State and union territory codes on Indian plates (old and new codes).
STATE_CODES = frozenset({
    "AN", "AP", "AR", "AS", "BR", "CG", "CH", "DD", "DL", "DN", "GA", "GJ", "HP", "HR", "JH", "JK",
    "KA", "KL", "LA", "LD", "MH", "ML", "MN", "MP", "MZ", "NL", "OD", "OR", "PB", "PY", "RJ", "SK",
    "TG", "TN", "TR", "TS", "UK", "UP", "WB",
})

# Standard plate: state (2 letters), district (1-2 digits), series (0-3 letters), number (1-4 digits).
STANDARD = re.compile(r"^([A-Z]{2})([0-9]{1,2})([A-Z]{0,3})([0-9]{1,4})$")
# Bharat (BH) series: year (2 digits), BH, number (4 digits), letters (1-2).
BHARAT = re.compile(r"^([0-9]{2})(BH)([0-9]{4})([A-Z]{1,2})$")

# OCR mix-ups: where a letter must be, a digit is turned into the letter it
# looks like, and the other way round.
TO_LETTER = {"0": "O", "1": "I", "2": "Z", "4": "A", "5": "S", "6": "G", "7": "T", "8": "B"}
TO_DIGIT = {"O": "0", "Q": "0", "D": "0", "U": "0", "I": "1", "L": "1", "Z": "2", "A": "4",
            "S": "5", "G": "6", "T": "7", "B": "8"}

CONFIDENCE_EXACT = 0.9
CONFIDENCE_FIXED = 0.7
OCR_CONFIG = "--oem 3 --psm {psm} -c tessedit_char_whitelist=ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"


def clean(text: str | None) -> str:
    """Capitals and digits only: 'up 32 ab-1234' -> 'UP32AB1234'."""
    return re.sub(r"[^A-Z0-9]", "", (text or "").upper())


def is_valid_plate(plate: str) -> bool:
    """True for a well-formed Indian plate (cleaned), with a known state code."""
    m = STANDARD.match(plate)
    if m:
        return m.group(1) in STATE_CODES
    return BHARAT.match(plate) is not None


def format_plate(plate: str) -> str:
    """'UP32AB1234' -> 'UP 32 AB 1234' (for people to read)."""
    m = STANDARD.match(plate)
    if m:
        return " ".join(part for part in m.groups() if part)
    m = BHARAT.match(plate)
    if m:
        return " ".join(m.groups())
    return plate


def _as_letters(s: str) -> str | None:
    out = "".join(TO_LETTER.get(c, c) for c in s)
    return out if out.isalpha() else None


def _as_digits(s: str) -> str | None:
    out = "".join(TO_DIGIT.get(c, c) for c in s)
    return out if out.isdigit() else None


def _fix_standard(candidate: str) -> str | None:
    """Tries every split state/district/series/number and fixes mix-ups by position."""
    n = len(candidate)
    for district_len in (2, 1):
        for number_len in (4, 3, 2, 1):
            series_len = n - 2 - district_len - number_len
            if series_len < 0 or series_len > 3:
                continue
            state = _as_letters(candidate[:2])
            district = _as_digits(candidate[2:2 + district_len])
            series = _as_letters(candidate[2 + district_len:2 + district_len + series_len]) if series_len else ""
            number = _as_digits(candidate[n - number_len:])
            if state is None or district is None or series is None or number is None:
                continue
            plate = state + district + series + number
            if is_valid_plate(plate):
                return plate
    return None


def _fix_bharat(candidate: str) -> str | None:
    if len(candidate) not in (9, 10):
        return None
    year = _as_digits(candidate[:2])
    bh = _as_letters(candidate[2:4])
    number = _as_digits(candidate[4:8])
    letters = _as_letters(candidate[8:])
    if None in (year, bh, number, letters) or bh != "BH":
        return None
    plate = year + bh + number + letters
    return plate if BHARAT.match(plate) else None


def find_plate(text: str | None) -> tuple[str | None, float]:
    """The first Indian plate in OCR text and how sure we are (0 when none).

    Longer readings are tried before shorter pieces of them (so "UP32A81234"
    is fixed to UP32AB1234 rather than cut to UP32A8123), line by line and
    then across the whole text.
    """
    if not text:
        return None, 0.0
    chunks = [clean(line) for line in text.splitlines()] + [clean(text)]
    chunks = [c for c in chunks if len(c) >= 6]
    candidates: list[str] = []
    for chunk in chunks:
        for size in range(min(len(chunk), 11), 5, -1):
            for start in range(0, len(chunk) - size + 1):
                candidates.append(chunk[start:start + size])
    # Longest first; at the same length an exact reading beats a fixed one.
    for candidate in candidates:
        if is_valid_plate(candidate):
            return candidate, CONFIDENCE_EXACT
        fixed = _fix_bharat(candidate) or _fix_standard(candidate)
        if fixed:
            return fixed, CONFIDENCE_FIXED
    return None, 0.0


def _variants(image: np.ndarray) -> list[np.ndarray]:
    """Grey, contrast-stretched and black-and-white versions, about 1000 px wide."""
    import cv2

    grey = cv2.cvtColor(image, cv2.COLOR_BGR2GRAY) if image.ndim == 3 else image
    h, w = grey.shape[:2]
    if w and w != 1000:
        scale = 1000.0 / w
        grey = cv2.resize(grey, (1000, max(1, int(h * scale))),
                          interpolation=cv2.INTER_CUBIC if scale > 1 else cv2.INTER_AREA)
    smooth = cv2.bilateralFilter(grey, 9, 75, 75)
    stretched = cv2.equalizeHist(smooth)
    _, bw = cv2.threshold(smooth, 0, 255, cv2.THRESH_BINARY + cv2.THRESH_OTSU)
    return [grey, stretched, bw, cv2.bitwise_not(bw)]


def ocr_text(image_bytes: bytes) -> tuple[str | None, bool]:
    """All text OCR read from the photo, and whether the OCR engine ran at all."""
    settings = get_settings()
    if not settings.ocr_enabled:
        return None, False
    try:
        import cv2
        import pytesseract
    except ImportError as exc:
        logger.info("Plate OCR skipped - not installed: %s", exc)
        return None, False
    image = cv2.imdecode(np.frombuffer(image_bytes, dtype=np.uint8), cv2.IMREAD_COLOR)
    if image is None:
        raise ValueError("not an image")
    if settings.tesseract_cmd_path:
        pytesseract.pytesseract.tesseract_cmd = settings.tesseract_cmd_path
    texts: list[str] = []
    try:
        for variant in _variants(image):
            for psm in (7, 6, 11):
                text = pytesseract.image_to_string(variant, config=OCR_CONFIG.format(psm=psm)).strip()
                if text:
                    texts.append(text)
                    plate, _ = find_plate(text)
                    if plate:
                        return "\n".join(texts), True
    except Exception as exc:  # TesseractNotFoundError and other engine failures
        logger.info("Plate OCR skipped - engine unavailable: %s", exc)
        return ("\n".join(texts) or None), bool(texts)
    return ("\n".join(texts) or None), True


async def read_plate(image_bytes: bytes) -> PlateReadResponse:
    settings = get_settings()
    try:
        raw, engine_ran = await asyncio.to_thread(ocr_text, image_bytes)
    except ValueError:
        return PlateReadResponse(status=PlateStatus.NOT_AN_IMAGE, source=PlateSource.NONE)

    plate, confidence = find_plate(raw)
    if plate:
        return _found(plate, confidence, PlateSource.OCR, raw)

    if settings.society_plate_gemini_fallback and settings.gemini_api_key:
        try:
            reply = await asyncio.wait_for(_call_with_retry(image_bytes), timeout=settings.gemini_timeout_seconds)
            plate, confidence = find_plate(reply)
            if plate:
                return _found(plate, min(confidence, CONFIDENCE_FIXED), PlateSource.GEMINI, raw)
        except asyncio.TimeoutError:
            logger.info("Plate: Gemini timed out")
        except Exception as exc:
            logger.warning("Plate: Gemini failed: %s: %s", type(exc).__name__,
                           redact_secret(str(exc), settings.gemini_api_key))

    status = PlateStatus.NO_PLATE if engine_ran else PlateStatus.OCR_UNAVAILABLE
    return PlateReadResponse(status=status, source=PlateSource.NONE, raw_text=_short(raw))


def _found(plate: str, confidence: float, source: PlateSource, raw: str | None) -> PlateReadResponse:
    return PlateReadResponse(
        status=PlateStatus.FOUND, plate=plate, display=format_plate(plate),
        confidence=round(confidence, 3), source=source, raw_text=_short(raw),
    )


def _short(raw: str | None) -> str | None:
    return raw[:200] if raw else None


async def _call_with_retry(image_bytes: bytes) -> str | None:
    settings = get_settings()
    attempts = max(0, settings.gemini_max_retries) + 1
    for attempt in range(1, attempts + 1):
        try:
            return await _call_gemini(image_bytes)
        except Exception as exc:
            if attempt >= attempts or not is_transient(exc):
                raise
            await asyncio.sleep(0.5 * attempt)
    raise RuntimeError("unreachable")


async def _call_gemini(image_bytes: bytes) -> str | None:
    """Asks Gemini for the plate text only. Tests replace this function."""
    settings = get_settings()
    from google import genai
    from google.genai import types

    client = genai.Client(
        api_key=settings.gemini_api_key,
        http_options=types.HttpOptions(timeout=http_timeout_ms(settings.gemini_timeout_seconds)),
    )
    response = await client.aio.models.generate_content(
        model=settings.gemini_model_name,
        contents=[
            types.Part.from_bytes(data=image_bytes, mime_type=_sniff_mime_type(image_bytes)),
            "Read the Indian vehicle number plate in this photo. Reply with the plate letters and "
            "digits only, for example UP32AB1234, or NONE if no plate is readable. Describe nothing else.",
        ],
        config=types.GenerateContentConfig(
            automatic_function_calling=types.AutomaticFunctionCallingConfig(disable=True),
        ),
    )
    return (getattr(response, "text", None) or "").strip() or None
