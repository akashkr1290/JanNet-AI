"""JanNet Society: POST /api/v1/ai/society/categorize (helpdesk, Section 3) and
POST /api/v1/ai/society/plate (gate number plates, Section 4) and
POST /api/v1/ai/society/moderate (community board check, Section 5)."""
from __future__ import annotations

from fastapi import APIRouter, Depends

from app.api.deps import require_internal_api_key
from app.core.image_fetch import fetch_image_bytes
from app.schemas.common import ErrorResponse
from app.schemas.society import (
    ModerationRequest,
    ModerationResponse,
    PlateReadRequest,
    PlateReadResponse,
    SocietyCategorizeRequest,
    SocietyCategorizeResponse,
)
from app.services.society_category_service import categorize
from app.services.society_moderation_service import moderate
from app.services.society_plate_service import read_plate

router = APIRouter(prefix="/api/v1/ai/society", tags=["society"])


@router.post(
    "/categorize",
    response_model=SocietyCategorizeResponse,
    status_code=200,
    dependencies=[Depends(require_internal_api_key)],
    responses={
        400: {"model": ErrorResponse, "description": "Invalid image_base64"},
        401: {"model": ErrorResponse, "description": "Missing/invalid internal API key"},
    },
    summary="Pick the helpdesk category for a society complaint",
)
async def categorize_complaint(request: SocietyCategorizeRequest) -> SocietyCategorizeResponse:
    image_bytes = await fetch_image_bytes(None, request.image_base64) if request.image_base64 else None
    names = {c.code: c.name for c in request.categories} if request.categories else None
    return await categorize(request.description, request.location_type, image_bytes, names)


@router.post(
    "/plate",
    response_model=PlateReadResponse,
    status_code=200,
    dependencies=[Depends(require_internal_api_key)],
    responses={
        400: {"model": ErrorResponse, "description": "Invalid image_base64"},
        401: {"model": ErrorResponse, "description": "Missing/invalid internal API key"},
    },
    summary="Read an Indian vehicle number plate from a gate photo",
)
async def read_number_plate(request: PlateReadRequest) -> PlateReadResponse:
    image_bytes = await fetch_image_bytes(None, request.image_base64)
    return await read_plate(image_bytes)


@router.post(
    "/moderate",
    response_model=ModerationResponse,
    status_code=200,
    dependencies=[Depends(require_internal_api_key)],
    responses={401: {"model": ErrorResponse, "description": "Missing/invalid internal API key"}},
    summary="Check a community post or comment for abuse, threats, spam or ID numbers",
)
async def moderate_text(request: ModerationRequest) -> ModerationResponse:
    return await moderate(request.text)
