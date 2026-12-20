"""POST /api/v1/ai/relevance - does the photo show a civic problem at all?"""
from __future__ import annotations

from enum import Enum

from pydantic import BaseModel, Field, model_validator

from app.schemas.classify import IssueCategory


class RelevanceDecidedBy(str, Enum):
    YOLO = "YOLO"          # YOLOv11 found a trained problem class - always accepted
    GEMINI = "GEMINI"      # Gemini answered yes or no
    FALLBACK = "FALLBACK"  # Gemini could not answer - accepted, normal AI review follows


class RelevanceRequest(BaseModel):
    image_url: str | None = Field(default=None)
    image_base64: str | None = Field(default=None)
    description: str | None = Field(default=None, max_length=2000)

    @model_validator(mode="after")
    def _exactly_one_image_source(self) -> "RelevanceRequest":
        if bool(self.image_url) == bool(self.image_base64):
            raise ValueError("Provide exactly one of image_url or image_base64.")
        return self


class RelevanceResponse(BaseModel):
    relevant: bool
    decided_by: RelevanceDecidedBy
    category: IssueCategory | None = Field(default=None, description="Best guess, only a hint.")
    yolo_class: str | None = None
    yolo_confidence: float | None = None
    gemini_used: bool
    gemini_is_civic_issue: bool | None = None
    reason: str | None = Field(default=None, description="Gemini's short reason, when it answered.")
    fallback_reason: str | None = None
    message: str | None = Field(default=None, description="Citizen-facing text when not relevant.")
    elapsed_ms: float
