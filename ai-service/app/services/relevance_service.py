"""
Intake relevance check (before a complaint is stored).

Decision, in order:
  1. YOLOv11 detects a trained problem class at or above min_detection_threshold
     -> relevant (decided_by=YOLO). A trained detection is never overruled.
  2. Gemini answers is_civic_issue=true  -> relevant (GEMINI).
     Gemini answers is_civic_issue=false -> NOT relevant (GEMINI).
  3. Gemini could not answer (no key, timeout, quota, unreadable reply)
     -> relevant (FALLBACK): the team decided an outage must not stop citizens;
     the normal AI pipeline and Verification Team still review the complaint.
"""
from __future__ import annotations

import asyncio
import time

from app.config import get_settings
from app.core.logging_config import get_audit_logger
from app.schemas.classify import IssueCategory
from app.schemas.relevance import RelevanceDecidedBy, RelevanceResponse
from app.services import gemini_service, preprocessing
from app.services.pipeline import _classify_serialised, _map_category
from app.services.yolo_service import get_yolo_service

NOT_RELEVANT_MESSAGE = (
    "This photo does not seem to show a public problem such as a pothole, garbage, "
    "water leakage, a broken street light, an open manhole or illegal construction. "
    "Please take a clear photo of the problem itself."
)


async def _yolo_top(preprocessed):
    """Best detection at/above the threshold, or None (also None when no model)."""
    yolo = get_yolo_service()
    if not yolo.is_available():
        return None
    detections, _below = await asyncio.to_thread(_classify_serialised, yolo, preprocessed.model_image)
    return detections[0] if detections else None


async def check(image_bytes: bytes, description: str | None = None) -> RelevanceResponse:
    started = time.monotonic()
    settings = get_settings()
    # Decode first: bytes that are not a usable image are a 422 here, before
    # any Gemini call is spent on them.
    preprocessed = await asyncio.to_thread(preprocessing.preprocess_image, image_bytes)
    top, verdict = await asyncio.gather(
        _yolo_top(preprocessed),
        gemini_service.check_relevance(image_bytes, description),
    )

    gemini_category = IssueCategory[verdict.category] if verdict.category else None
    if top is not None and top.confidence >= settings.min_detection_threshold:
        relevant, decided_by, category = True, RelevanceDecidedBy.YOLO, _map_category(top.class_name)
    elif verdict.used and verdict.is_civic_issue is not None:
        relevant, decided_by = verdict.is_civic_issue, RelevanceDecidedBy.GEMINI
        category = (gemini_category or IssueCategory.GENERAL) if relevant else None
    else:
        relevant, decided_by, category = True, RelevanceDecidedBy.FALLBACK, gemini_category

    fallback_reason = verdict.fallback_reason
    if verdict.used and verdict.is_civic_issue is None and decided_by is RelevanceDecidedBy.FALLBACK:
        fallback_reason = "unreadable_reply"

    response = RelevanceResponse(
        relevant=relevant,
        decided_by=decided_by,
        category=category,
        yolo_class=top.class_name if top else None,
        yolo_confidence=round(top.confidence, 2) if top else None,
        gemini_used=verdict.used,
        gemini_is_civic_issue=verdict.is_civic_issue,
        reason=verdict.reason,
        fallback_reason=fallback_reason,
        message=None if relevant else NOT_RELEVANT_MESSAGE,
        elapsed_ms=round((time.monotonic() - started) * 1000, 1),
    )
    get_audit_logger().info(
        "ai_relevance relevant=%s decided_by=%s category=%s yolo_class=%s gemini_used=%s "
        "fallback_reason=%s elapsed_ms=%s",
        response.relevant, response.decided_by.value,
        response.category.value if response.category else None,
        response.yolo_class, response.gemini_used, response.fallback_reason, response.elapsed_ms,
    )
    return response
