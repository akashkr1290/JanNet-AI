"""
JanNet Society helpdesk: which team should handle a resident's complaint.

The civic YOLOv11 model only knows road and drain issues, so society
categories come from Gemini, which reads the resident's own words (any
language) and the first photo. When Gemini is not configured, times out or
returns something unusable, a small keyword list (English, Hindi and common
Hinglish) gives a best guess instead.

Routing rule: a category is used automatically only when its confidence
reaches settings.society_category_min_confidence. Below that the complaint
waits for the maintenance team to pick the category by hand (needs_review),
the same safety net the Verification Team gives civic JanNet.

Privacy: photos from inside homes are sent to Gemini only when
settings.society_send_photos_to_gemini is true (default false, open team
decision); otherwise only the text is sent.
"""
from __future__ import annotations

import asyncio
import json
import logging
import re
from collections.abc import Collection

from app.config import get_settings
from app.schemas.society import CategorySource, SocietyCategory, SocietyCategorizeResponse
from app.services.gemini_service import _sniff_mime_type, http_timeout_ms, is_transient, redact_secret

logger = logging.getLogger(__name__)

CATEGORY_CODES = tuple(c.value for c in SocietyCategory)
OTHER = SocietyCategory.OTHER.value

# Names of the built-in categories. A society can rename them, and add its own.
DEFAULT_NAMES: dict[str, str] = {
    "PLUMBING": "Plumbing", "ELECTRICAL": "Electrical", "LIFT": "Lift", "CLEANING": "Cleaning",
    "SECURITY": "Security", "PARKING": "Parking", "WATER": "Water supply", "OTHER": "Other",
}

# What the built-in categories cover, for Gemini.
HINTS: dict[str, str] = {
    "PLUMBING": "taps, pipes, drains, toilets, leaks",
    "ELECTRICAL": "lights, switches, wiring, power",
    "LIFT": "lifts",
    "CLEANING": "garbage, dirt, smell, pests",
    "SECURITY": "guards, theft, strangers, gates",
    "PARKING": "vehicles and parking",
    "WATER": "no water, low pressure, tank or motor",
    "OTHER": "anything else",
}

# Lower-case keywords per category. Hindi words are in Devanagari; Hinglish in
# Latin letters. Kept short on purpose: this is only the fallback.
KEYWORDS: dict[str, tuple[str, ...]] = {
    "PLUMBING": (
        "tap", "leak", "leaking", "pipe", "drain", "drainage", "flush", "toilet", "sink", "basin",
        "geyser", "blocked", "clog", "plumber", "nal", "nali", "tapak",
        "नल", "पाइप", "लीक", "टपक", "नाली", "फ्लश", "शौचालय", "प्लंबर",
    ),
    "ELECTRICAL": (
        "light", "bulb", "switch", "socket", "wire", "wiring", "fan", "power", "electric",
        "electrician", "mcb", "short circuit", "spark", "bijli", "batti",
        "बिजली", "बत्ती", "लाइट", "पंखा", "स्विच", "तार", "करंट",
    ),
    "LIFT": ("lift", "elevator", "लिफ्ट"),
    "CLEANING": (
        "garbage", "dirty", "clean", "cleaning", "smell", "dust", "trash", "waste", "sweep",
        "kachra", "safai", "badbu", "rat", "cockroach",
        "कचरा", "गंदगी", "सफाई", "बदबू", "चूहा",
    ),
    "SECURITY": (
        "security", "guard", "theft", "stolen", "stranger", "cctv", "gate open", "suspicious",
        "chori", "चोरी", "गार्ड", "सुरक्षा", "अजनबी",
    ),
    "PARKING": ("parking", "parked", "car", "bike", "scooter", "vehicle", "पार्किंग", "गाड़ी"),
    "WATER": (
        "no water", "water supply", "tank", "motor", "low pressure", "dirty water", "pani nahi",
        "पानी नहीं", "पानी की सप्लाई", "टंकी", "मोटर",
    ),
}

# Keyword confidence: never sure enough to beat a careful human unless two or
# more different words point to the same single category.
KEYWORD_STRONG = 0.70
KEYWORD_WEAK = 0.45


def _is_built_in(code: str, name: str) -> bool:
    """A built-in category that still means what it says (not renamed)."""
    return DEFAULT_NAMES.get(code) == name


def _name_words(name: str) -> tuple[str, ...]:
    """Words of a society's own category name to look for ("Pest control" -> pest, control)."""
    words = [w for w in re.split(r"[\s&/,.\-]+", name.lower()) if w]
    return tuple(words) if len(words) == 1 else tuple(w for w in words if len(w) > 3)


def keyword_guess(description: str, names: dict[str, str] | None = None) -> tuple[str, float]:
    """Best guess from keywords: (category, confidence). OTHER/0.0 when nothing matches
    or two categories tie."""
    text = (description or "").lower()
    names = names or DEFAULT_NAMES
    hits: dict[str, int] = {}
    for code, name in names.items():
        if code == OTHER:
            continue
        words = KEYWORDS.get(code, ()) if _is_built_in(code, name) else _name_words(name)
        count = 0
        for w in words:
            if _contains_word(text, w):
                count += 1
        if count:
            hits[code] = count
    if not hits:
        return "OTHER", 0.0
    best = max(hits.values())
    leaders = [c for c, n in hits.items() if n == best]
    if len(leaders) > 1:
        # "no water from the tap": WATER beats PLUMBING when both match equally.
        if set(leaders) == {"WATER", "PLUMBING"}:
            return "WATER", KEYWORD_WEAK
        return "OTHER", 0.0
    code = leaders[0]
    return code, KEYWORD_STRONG if best >= 2 else KEYWORD_WEAK


def _contains_word(text: str, word: str) -> bool:
    if not word.isascii():
        return word in text  # Devanagari: plain substring
    return re.search(r"(?<![a-z])" + re.escape(word) + r"(?![a-z])", text) is not None


def build_prompt(
    description: str, location_type: str | None, with_photo: bool, names: dict[str, str] | None = None
) -> str:
    names = names or DEFAULT_NAMES
    meanings = [
        f"{code} = {HINTS[code] if _is_built_in(code, name) else ' '.join(name.split())}."
        for code, name in names.items()
    ]
    where = {"FLAT": "inside the resident's own flat", "COMMON": "in a common area of the society"}.get(
        location_type or "", "somewhere in the society")
    return "\n".join([
        "You sort helpdesk complaints for a residential housing society in India.",
        f"The problem is {where}.",
        "The resident wrote (any language, keep their meaning):",
        f"\"\"\"{description}\"\"\"",
        "A photo is attached." if with_photo else "No photo was sent.",
        "Pick the ONE team that should fix it. Allowed categories: " + ", ".join(names) + ".",
        " ".join(meanings),
        "Use OTHER only when no other category fits.",
        "Give your confidence from 0 to 1. Use a low number when the text is unclear.",
        "Write a short English summary (at most 15 words) for the maintenance team. "
        "Do not include names, phone numbers or flat numbers.",
        'Reply with ONLY JSON: {"category": "...", "confidence": 0.0, "summary": "..."}',
    ])


def parse_reply(
    text: str, codes: Collection[str] = CATEGORY_CODES
) -> tuple[str | None, float | None, str | None]:
    """(category, confidence, summary) from Gemini's JSON reply; Nones when unusable.
    Only an exact allowed category is accepted; confidence is clamped to 0..1."""
    if not text:
        return None, None, None
    candidate = text.strip()
    fenced = re.search(r"```(?:json)?\s*(\{.*?\})\s*```", candidate, re.S)
    if fenced:
        candidate = fenced.group(1)
    elif not candidate.startswith("{"):
        brace = re.search(r"\{.*\}", candidate, re.S)
        if not brace:
            return None, None, None
        candidate = brace.group(0)
    try:
        data = json.loads(candidate)
    except (ValueError, TypeError):
        return None, None, None
    if not isinstance(data, dict):
        return None, None, None
    category = data.get("category")
    category = category.strip().upper() if isinstance(category, str) else None
    if category not in codes:
        category = None
    confidence = data.get("confidence")
    if isinstance(confidence, bool) or not isinstance(confidence, (int, float)):
        confidence = None
    else:
        confidence = min(1.0, max(0.0, float(confidence)))
    summary = data.get("summary")
    summary = summary.strip()[:300] if isinstance(summary, str) and summary.strip() else None
    return category, confidence, summary


async def categorize(
    description: str, location_type: str | None, image_bytes: bytes | None, names: dict[str, str] | None = None
) -> SocietyCategorizeResponse:
    """[names]: this society's categories, code to name; the built-in ones when missing."""
    settings = get_settings()
    names = {**names, OTHER: names.get(OTHER, DEFAULT_NAMES[OTHER])} if names else DEFAULT_NAMES
    threshold = settings.society_category_min_confidence
    fallback_reason: str | None = None

    if not settings.gemini_api_key:
        fallback_reason = "GEMINI_API_KEY not configured"
    else:
        photo = image_bytes if settings.society_send_photos_to_gemini else None
        try:
            category, confidence, summary = await asyncio.wait_for(
                _call_with_retry(description, location_type, photo, names),
                timeout=settings.gemini_timeout_seconds,
            )
            if category is not None and confidence is not None:
                return SocietyCategorizeResponse(
                    category=category,
                    confidence=round(confidence, 3),
                    needs_review=confidence < threshold,
                    summary=summary,
                    source=CategorySource.GEMINI,
                )
            fallback_reason = "unusable_reply"
        except asyncio.TimeoutError:
            fallback_reason = "timeout"
        except Exception as exc:  # rate limit or any API error: fall back the same way
            logger.warning("Society category: Gemini failed, using keywords: %s: %s",
                           type(exc).__name__, redact_secret(str(exc), settings.gemini_api_key))
            fallback_reason = f"api_error: {type(exc).__name__}"

    code, confidence = keyword_guess(description, names)
    return SocietyCategorizeResponse(
        category=code,
        confidence=confidence,
        needs_review=confidence < threshold,
        summary=None,
        source=CategorySource.KEYWORDS,
        fallback_reason=fallback_reason,
    )


async def _call_with_retry(
    description: str, location_type: str | None, photo: bytes | None, names: dict[str, str]
):
    settings = get_settings()
    attempts = max(0, settings.gemini_max_retries) + 1
    for attempt in range(1, attempts + 1):
        try:
            return await _call_gemini(description, location_type, photo, names)
        except Exception as exc:
            if attempt >= attempts or not is_transient(exc):
                raise
            await asyncio.sleep(0.5 * attempt)
    raise RuntimeError("unreachable")


async def _call_gemini(
    description: str, location_type: str | None, photo: bytes | None, names: dict[str, str]
):
    """Real Gemini call (google-genai SDK, same model and deadline settings as
    the civic photo check). Tests replace this function."""
    settings = get_settings()
    from google import genai
    from google.genai import types

    client = genai.Client(
        api_key=settings.gemini_api_key,
        http_options=types.HttpOptions(timeout=http_timeout_ms(settings.gemini_timeout_seconds)),
    )
    contents = []
    if photo:
        contents.append(types.Part.from_bytes(data=photo, mime_type=_sniff_mime_type(photo)))
    contents.append(build_prompt(description, location_type, photo is not None, names))
    response = await client.aio.models.generate_content(
        model=settings.gemini_model_name,
        contents=contents,
        config=types.GenerateContentConfig(
            response_mime_type="application/json",
            automatic_function_calling=types.AutomaticFunctionCallingConfig(disable=True),
        ),
    )
    return parse_reply((getattr(response, "text", None) or "").strip(), names)
