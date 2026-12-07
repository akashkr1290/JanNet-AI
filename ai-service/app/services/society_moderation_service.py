"""
JanNet Society community board: should a post or comment be shown at once,
or held for the Society Admin?

The board replaces the society WhatsApp group, so most posts are ordinary
("water tank cleaning on Sunday"). The check only looks for a few clear
problems:

- ABUSE: common abusive words in English, Hindi and Hinglish
- THREAT: "I will kill you" style threats
- SPAM: many links, link shorteners, money-making offers, shouting
- PERSONAL_DATA: something that looks like an Aadhaar, card or PAN number

Rules run first and always. When they find nothing and
settings.society_moderation_use_gemini is true (default false: free-tier
inputs may be used by Google), Gemini reads the text as a second opinion.
Any Gemini problem simply keeps the rules' answer, so a post is never lost.

HOLD never deletes anything: the post waits for the Society Admin, who can
approve or hide it.
"""
from __future__ import annotations

import asyncio
import json
import logging
import re

from app.config import get_settings
from app.schemas.society import (
    ModerationReason,
    ModerationResponse,
    ModerationSource,
    ModerationVerdict,
)
from app.services.gemini_service import http_timeout_ms, is_transient, redact_secret

logger = logging.getLogger(__name__)

# Whole-word matches (Latin) or plain substring matches (Devanagari).
# Words that are also everyday words ("kutta" = dog, "sala" = brother-in-law)
# are left out on purpose to avoid holding normal posts.
ABUSE_WORDS = (
    "idiot", "stupid", "moron", "bastard", "bitch", "asshole", "fuck", "fucking", "shit", "dickhead",
    "chutiya", "chutia", "madarchod", "maderchod", "behenchod", "bhenchod", "bhosdike", "bhosdi",
    "gandu", "harami", "haramzada", "kamina", "kamine", "randi", "bc", "mc",
)
ABUSE_DEVANAGARI = ("चूतिया", "मादरचोद", "बहनचोद", "भोसड़ी", "गांडू", "हरामी", "हरामजादा", "कमीना", "रंडी")
THREAT_PATTERNS = (
    r"\bkill (you|u|him|her|them)\b", r"\bi will (hurt|beat|kill)\b", r"\bmaar (dunga|denge|daalunga|dalunga)\b",
    r"\bjaan se maar\b", r"\bdekh lunga\b",
)
THREAT_DEVANAGARI = ("मार दूंगा", "मार डालूंगा", "जान से मार", "देख लूंगा")
SPAM_PHRASES = (
    "earn money", "earn rs", "work from home", "lottery", "you have won", "loan approved", "instant loan",
    "crypto", "bitcoin", "double your money", "click here", "investment plan", "paisa kamao", "ghar baithe",
)
SHORTENERS = ("bit.ly", "tinyurl", "t.ly", "goo.gl", "cutt.ly", "rb.gy", "is.gd", "shorturl")

URL_RE = re.compile(r"(https?://|www\.)\S+", re.IGNORECASE)
AADHAAR_RE = re.compile(r"(?<!\d)\d{4}[ -]?\d{4}[ -]?\d{4}(?!\d)")
CARD_RE = re.compile(r"(?<!\d)(?:\d{4}[ -]?){3}\d{4}(?!\d)")
PAN_RE = re.compile(r"\b[A-Z]{5}[0-9]{4}[A-Z]\b")
REPEAT_RE = re.compile(r"(.)\1{9,}")

GEMINI_REASONS = {r.value for r in ModerationReason}


def _has_word(text: str, word: str) -> bool:
    return re.search(r"(?<![a-z0-9])" + re.escape(word) + r"(?![a-z0-9])", text) is not None


def rules_check(text: str) -> tuple[list[ModerationReason], str | None]:
    """The reasons found by the fixed rules, most serious first, plus a note."""
    lower = text.lower()
    reasons: list[ModerationReason] = []
    notes: list[str] = []

    if any(re.search(p, lower) for p in THREAT_PATTERNS) or any(w in text for w in THREAT_DEVANAGARI):
        reasons.append(ModerationReason.THREAT)
        notes.append("looks like a threat")
    if any(_has_word(lower, w) for w in ABUSE_WORDS) or any(w in text for w in ABUSE_DEVANAGARI):
        reasons.append(ModerationReason.ABUSE)
        notes.append("abusive words")

    # Remove links before looking for long digit runs, so ids inside URLs do not count.
    no_links = URL_RE.sub(" ", text)
    if CARD_RE.search(no_links) or AADHAAR_RE.search(no_links) or PAN_RE.search(no_links):
        reasons.append(ModerationReason.PERSONAL_DATA)
        notes.append("looks like an Aadhaar, card or PAN number")

    links = URL_RE.findall(text)
    letters = [c for c in text if c.isalpha() and c.isascii()]
    shouting = len(letters) >= 20 and sum(c.isupper() for c in letters) / len(letters) > 0.7
    if (len(links) >= 3 or any(s in lower for s in SHORTENERS) or any(p in lower for p in SPAM_PHRASES)
            or REPEAT_RE.search(text) or shouting):
        reasons.append(ModerationReason.SPAM)
        notes.append("looks like spam")

    return reasons, ("Held: " + ", ".join(notes)) if notes else None


def build_prompt(text: str) -> str:
    return (
        "You check posts on a private residential society notice board in India. Posts may be in "
        "English, Hindi or Hinglish. Ordinary complaints, notices, requests, sales of household items "
        "and polite disagreement are fine. Hold a post only if it contains abuse or insults, threats, "
        "hate against a group, sexual content, spam or money-making offers, or someone's ID or card "
        "number.\n"
        'Reply with JSON only: {"verdict": "ALLOW" or "HOLD", "reasons": [zero or more of '
        '"ABUSE", "THREAT", "HATE", "SEXUAL", "SPAM", "PERSONAL_DATA"], "note": "at most 15 words"}\n'
        "Post:\n<<<\n" + text + "\n>>>"
    )


def parse_reply(raw: str) -> tuple[ModerationVerdict | None, list[ModerationReason], str | None]:
    try:
        match = re.search(r"\{.*\}", raw, re.DOTALL)
        data = json.loads(match.group(0) if match else raw)
    except (ValueError, AttributeError):
        return None, [], None
    if not isinstance(data, dict):
        return None, [], None
    verdict = str(data.get("verdict", "")).strip().upper()
    if verdict not in ("ALLOW", "HOLD"):
        return None, [], None
    words = [str(r).strip().upper() for r in data.get("reasons") or [] if isinstance(r, str)]
    reasons = [ModerationReason(w) for w in words if w in GEMINI_REASONS]
    note = data.get("note")
    note = str(note).strip()[:200] if note else None
    if verdict == "HOLD" and not reasons:
        reasons = [ModerationReason.ABUSE]
    return ModerationVerdict(verdict), reasons, note


async def moderate(text: str) -> ModerationResponse:
    settings = get_settings()
    reasons, note = rules_check(text)
    if reasons:
        return ModerationResponse(verdict=ModerationVerdict.HOLD, reasons=reasons, note=note,
                                  source=ModerationSource.RULES)

    if not settings.society_moderation_use_gemini:
        return ModerationResponse(verdict=ModerationVerdict.ALLOW, source=ModerationSource.RULES)
    if not settings.gemini_api_key:
        return ModerationResponse(verdict=ModerationVerdict.ALLOW, source=ModerationSource.RULES,
                                  fallback_reason="GEMINI_API_KEY not configured")
    try:
        verdict, g_reasons, g_note = await asyncio.wait_for(_call_with_retry(text),
                                                            timeout=settings.gemini_timeout_seconds)
        if verdict is None:
            fallback = "unusable_reply"
        else:
            return ModerationResponse(
                verdict=verdict,
                reasons=g_reasons if verdict == ModerationVerdict.HOLD else [],
                note=(("Held: " + g_note) if g_note else "Held by the AI check")[:200]
                if verdict == ModerationVerdict.HOLD else None,
                source=ModerationSource.GEMINI,
            )
    except asyncio.TimeoutError:
        fallback = "timeout"
    except Exception as exc:  # any API error: keep the rules' answer
        logger.warning("Society moderation: Gemini failed, rules answer kept: %s: %s",
                       type(exc).__name__, redact_secret(str(exc), settings.gemini_api_key))
        fallback = f"api_error: {type(exc).__name__}"
    return ModerationResponse(verdict=ModerationVerdict.ALLOW, source=ModerationSource.RULES,
                              fallback_reason=fallback)


async def _call_with_retry(text: str):
    settings = get_settings()
    attempts = max(0, settings.gemini_max_retries) + 1
    for attempt in range(1, attempts + 1):
        try:
            return await _call_gemini(text)
        except Exception as exc:
            if attempt >= attempts or not is_transient(exc):
                raise
            await asyncio.sleep(0.5 * attempt)
    raise RuntimeError("unreachable")


async def _call_gemini(text: str):
    """Real Gemini call (text only). Tests replace this function."""
    settings = get_settings()
    from google import genai
    from google.genai import types

    client = genai.Client(
        api_key=settings.gemini_api_key,
        http_options=types.HttpOptions(timeout=http_timeout_ms(settings.gemini_timeout_seconds)),
    )
    response = await client.aio.models.generate_content(
        model=settings.gemini_model_name,
        contents=[build_prompt(text)],
        config=types.GenerateContentConfig(
            response_mime_type="application/json",
            automatic_function_calling=types.AutomaticFunctionCallingConfig(disable=True),
        ),
    )
    return parse_reply((getattr(response, "text", None) or "").strip())
