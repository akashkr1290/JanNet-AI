"""POST /api/v1/ai/society/categorize (JanNet Society helpdesk, Section 3)."""
from __future__ import annotations

from fastapi import APIRouter, Depends

from app.api.deps import require_internal_api_key
from app.core.image_fetch import fetch_image_bytes
from app.schemas.common import ErrorResponse
from app.schemas.society import SocietyCategorizeRequest, SocietyCategorizeResponse
from app.services.society_category_service import categorize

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
    return await categorize(request.description, request.location_type, image_bytes)
