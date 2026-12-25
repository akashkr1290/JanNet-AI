"""
Request/response schemas for POST /api/v1/ai/society/categorize
(JanNet Society, Section 3: helpdesk complaints).

`SocietyCategory` mirrors the `helpdesk_categories.code` values seeded by
database/society-migrations/V2__helpdesk.sql, value for value, so the
backend can store the answer without a translation table. A society can add,
rename and remove categories, so the backend sends its own list with every
request and the answer is one of those codes.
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


class SocietyCategoryOption(BaseModel):
    code: str = Field(..., pattern="^[A-Z][A-Z0-9_]{0,29}$")
    name: str = Field(..., min_length=1, max_length=60)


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
    categories: list[SocietyCategoryOption] | None = Field(
        default=None, max_length=50,
        description="The categories of this society; the built-in ones when missing.",
    )


class SocietyCategorizeResponse(BaseModel):
    category: str = Field(..., description="One of the codes that were sent, or OTHER.")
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


# --- Community board check (Section 5) ---------------------------------------


class ModerationVerdict(str, Enum):
    ALLOW = "ALLOW"
    HOLD = "HOLD"


class ModerationReason(str, Enum):
    ABUSE = "ABUSE"
    THREAT = "THREAT"
    SPAM = "SPAM"
    PERSONAL_DATA = "PERSONAL_DATA"
    SEXUAL = "SEXUAL"
    HATE = "HATE"


class ModerationSource(str, Enum):
    RULES = "RULES"
    GEMINI = "GEMINI"


class ModerationRequest(BaseModel):
    text: str = Field(..., min_length=1, max_length=2600,
                      description="Title and body of a post, or a comment, in any language.")


class ModerationResponse(BaseModel):
    verdict: ModerationVerdict = Field(
        ..., description="ALLOW = show it now. HOLD = keep it for the Society Admin to review.")
    reasons: list[ModerationReason] = Field(default_factory=list)
    note: str | None = Field(default=None, description="Short reason for the Society Admin (at most 200 characters).")
    source: ModerationSource
    fallback_reason: str | None = None
