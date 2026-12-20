"""POST /api/v1/ai/relevance - intake check: does the photo show a civic problem?

The backend calls this BEFORE it stores a complaint (after /quality), so photos
that show no public problem are turned away and never reach the database.
"""
from __future__ import annotations

from fastapi import APIRouter, Depends

from app.api.deps import require_internal_api_key
from app.core.image_fetch import fetch_image_bytes
from app.schemas.common import ErrorResponse
from app.schemas.relevance import RelevanceRequest, RelevanceResponse
from app.services import relevance_service

router = APIRouter(prefix="/api/v1/ai", tags=["ai"])


@router.post(
    "/relevance",
    response_model=RelevanceResponse,
    status_code=200,
    dependencies=[Depends(require_internal_api_key)],
    responses={
        401: {"model": ErrorResponse, "description": "Missing/invalid internal API key"},
        422: {"model": ErrorResponse, "description": "Bytes are not a usable image"},
    },
    summary="Check that the photo shows a public civic problem before a complaint is created",
)
async def check_relevance(request: RelevanceRequest) -> RelevanceResponse:
    image_bytes = await fetch_image_bytes(request.image_url, request.image_base64)
    return await relevance_service.check(image_bytes, request.description)
