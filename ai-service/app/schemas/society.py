"""
Request/response schemas for POST /api/v1/ai/society/categorize
(JanNet Society, Section 3: helpdesk complaints).

`SocietyCategory` mirrors the `helpdesk_categories.code` values seeded by
database/society-migrations/V2__helpdesk.sql, value for value, so the
backend can store the answer without a translation table.
"""
from __future__ import annotations

from enum import Enum

from pydantic import BaseModel, Field


class SocietyCategory(str, Enum):
    PLUMBING = "PLUMBING"
    ELECTRICAL = "ELECTRICAL"
    LIFT = "LIFT"
    CLEANING = "CLEANING"
    SECURITY = "SECURITY"
    PARKING = "PARKING"
    WATER = "WATER"
    OTHER = "OTHER"


class CategorySource(str, Enum):
    GEMINI = "GEMINI"
    KEYWORDS = "KEYWORDS"


class SocietyCategorizeRequest(BaseModel):
    description: str = Field(
        ..., min_length=1, max_length=2000,
        description="The resident's own words, in any language.",
    )
    location_type: str | None = Field(
        default=None, pattern="^(FLAT|COMMON)$",
        description="Inside the resident's flat or a common area.",
    )
    image_base64: str | None = Field(
        default=None,
        description="Optional first photo (JPEG/PNG/WebP), base64; a data: prefix is accepted.",
    )


class SocietyCategorizeResponse(BaseModel):
    category: SocietyCategory
    confidence: float = Field(..., ge=0.0, le=1.0)
    needs_review: bool = Field(
        ..., description="True when the maintenance team must pick the category by hand.",
    )
    summary: str | None = Field(
        default=None, description="One short English line for the maintenance team, or null.",
    )
    source: CategorySource
    fallback_reason: str | None = None


# ---- Gate (Section 4): POST /api/v1/ai/society/plate ----

class PlateStatus(str, Enum):
    FOUND = "FOUND"
    NO_PLATE = "NO_PLATE"
    OCR_UNAVAILABLE = "OCR_UNAVAILABLE"
    NOT_AN_IMAGE = "NOT_AN_IMAGE"


class PlateSource(str, Enum):
    OCR = "OCR"
    GEMINI = "GEMINI"
    NONE = "NONE"


class PlateReadRequest(BaseModel):
    image_base64: str = Field(
        ..., min_length=1,
        description="Photo of the vehicle's number plate (JPEG/PNG/WebP), base64; a data: prefix is accepted.",
    )


class PlateReadResponse(BaseModel):
    status: PlateStatus
    plate: str | None = Field(
        default=None, description="Capitals and digits only, e.g. UP32AB1234 (null when not found).",
    )
    display: str | None = Field(default=None, description="The plate with spaces, e.g. UP 32 AB 1234.")
    confidence: float = Field(default=0.0, ge=0.0, le=1.0)
    source: PlateSource
    raw_text: str | None = Field(default=None, description="What OCR read (at most 200 characters), for checks.")
