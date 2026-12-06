# JanNet AI - AI Service (`ai-service/`)

Phase 7 deliverable. Python FastAPI microservice implementing the **AI
Analysis Module** (SRS 15.4). Locked-stack component per
`ARCHITECTURE.md` / `PROJECT_PROGRESS.md`.

## What this is (and isn't)

This service implements `POST /api/v1/ai/classify` (SRS 20.3): image
pre-processing (OpenCV) -> YOLOv11 classification -> Gemini contextual
cross-validation -> OCR extraction -> confidence scoring -> a routing
decision (auto-approve vs. Verification Team).

It is **not** wired up to the Spring Boot backend yet - that's Phase 8
(`PROJECT_INTEGRATION.md` Section 1). It does **not** implement duplicate
detection (Phase 9) or severity/priority/budget prediction (Phase 10),
even though those endpoints appear in the same SRS 20.3 table - see
`ARCHITECTURE.md` Section 8's Phase -> Component map.

It ships with **no trained YOLOv11 model** (`ARCHITECTURE.md` Section 5).
Every `/classify` call runs honestly and reports `model_available: false`
until a real model is placed - see `models/README.md`.

## Running locally (NOT VERIFIED in the authoring workspace)

This workspace had no outbound network access and no local Python package
manager reach, so none of this has ever actually been `pip install`-ed,
started, or hit with a real request - same constraint, same discipline, as
every other phase's Maven/Flutter code (see `PROJECT_PROGRESS.md` TESTS
section for what verification *was* possible: syntax/import review, not a
real run).

```bash
cd ai-service
python -m venv .venv && source .venv/bin/activate
pip install -r requirements.txt
cp .env.example .env
# edit .env: set AI_SERVICE_API_KEY at minimum
uvicorn app.main:app --host 0.0.0.0 --port 8001 --reload
```

Then, e.g.:

```bash
curl -X POST http://localhost:8001/api/v1/ai/classify \
  -H "X-Internal-Api-Key: <value from .env>" \
  -H "Content-Type: application/json" \
  -d '{"image_base64": "<base64 JPEG/PNG/WEBP bytes>"}'
```

(`image_base64` is a Phase-7-only testing convenience since no real,
backend-issued `image_url` exists yet - see
`app/core/image_fetch.py`.)

## Project layout

```
app/
  main.py               FastAPI app, startup checks
  config.py              env-var-driven Settings (see .env.example)
  api/
    deps.py               internal API-key auth dependency
    routes/
      classify.py          POST /api/v1/ai/classify
      assistant.py         POST /api/v1/ai/assistant/compose (JanNet Sahayak v1)
      society.py           POST /api/v1/ai/society/categorize (JanNet Society helpdesk)
                           POST /api/v1/ai/society/plate (JanNet Society gate)
                           POST /api/v1/ai/society/moderate (community board)
      health.py             GET /health (addition, not SRS-named)
  schemas/
    classify.py            ClassifyRequest/ClassifyResponse
    assistant.py           ComposeRequest/ComposeResponse (assistant)
    society.py             SocietyCategorizeRequest/Response (helpdesk category),
                           PlateReadRequest/Response (gate number plate),
                           ModerationRequest/Response (community board)
    common.py               ErrorResponse (SRS 20.6 envelope)
  services/
    preprocessing.py        OpenCV quality gate + normalization (SRS 21.3)
    yolo_service.py          YOLOv11 model-loading + inference wrapper (SRS 21.1)
    gemini_service.py        Gemini cross-validation + fallback (SRS 21.2)
    assistant_service.py     Assistant wording: grounded answers with citations,
                             guided-filing drafts, PII scrub, per-minute limit
    ocr_service.py            OCR extraction + fallback (SRS 21.4)
    society_category_service.py  Helpdesk category: Gemini (text, photo optional)
                             with a keyword fallback (English, Hindi, Hinglish)
    society_plate_service.py   Gate number plate: OCR + Indian plate rules,
                             Gemini only if SOCIETY_PLATE_GEMINI_FALLBACK=true
    society_moderation_service.py  Community board check: fixed rules, Gemini
                             second opinion only if SOCIETY_MODERATION_USE_GEMINI=true
    pipeline.py                Orchestration + confidence scoring/routing (SRS 15.4)
  core/
    exceptions.py             Custom errors -> SRS 20.6 error envelope
    image_fetch.py             image_url / image_base64 acquisition
    logging_config.py           Audit logging (SRS 15.4 Business Rules)
models/
  README.md                   Weights placement/versioning convention
  (no .pt files committed - see .gitignore)
tests/
  test_preprocessing.py, test_pipeline_routing.py
requirements.txt
.env.example
```

## Testing

`tests/` contains `pytest` unit tests for the parts of the pipeline that
don't require network access or a real trained model (image quality
gating, confidence-scoring/routing logic against synthetic detections).
They have never been executed in the authoring workspace (no `pytest`
install available) - see `PROJECT_PROGRESS.md` for the manual
verification that was performed instead (syntax compile via
`python -m py_compile`, import-path review).

## JanNet Society helpdesk category

`POST /api/v1/ai/society/categorize` (internal API key) takes
`{"description", "location_type": "FLAT"|"COMMON", "image_base64"?}` and
returns `{"category", "confidence", "needs_review", "summary", "source",
"fallback_reason"}`. Categories match the society database's
`helpdesk_categories` codes: PLUMBING, ELECTRICAL, LIFT, CLEANING, SECURITY,
PARKING, WATER, OTHER.

- Gemini reads the resident's words in any language. The photo is sent only
  when `SOCIETY_SEND_PHOTOS_TO_GEMINI=true` (home photos; default off).
- Without a key, on a timeout or an unusable reply, a keyword list answers
  (`source: KEYWORDS`).
- Below `SOCIETY_CATEGORY_MIN_CONFIDENCE` (default 0.6) `needs_review` is
  true and the maintenance team picks the category by hand.
- Tests: `tests/test_society_category.py` (Gemini is replaced by a stub).

## JanNet Society gate: number plates

`POST /api/v1/ai/society/plate` (internal API key) takes `{"image_base64"}`
(a photo of the number plate taken by the guard) and returns `{"status":
"FOUND"|"NO_PLATE"|"OCR_UNAVAILABLE"|"NOT_AN_IMAGE", "plate", "display",
"confidence", "source": "OCR"|"GEMINI"|"NONE", "raw_text"}`.

- Tesseract (already used for civic OCR) reads a few cleaned-up versions of
  the photo with only capital letters and digits allowed.
- The reading must be a real Indian plate: standard (`UP32AB1234`, with a
  known state code) or Bharat series (`22BH1234AB`). Common OCR mix-ups are
  fixed by position (O/0, I/1, S/5, B/8, Z/2); a fixed reading gets
  confidence 0.7, an exact one 0.9.
- Gemini is asked only when OCR finds nothing and
  `SOCIETY_PLATE_GEMINI_FALLBACK=true` (default off: the photo may show the
  driver).
- The photo is not stored. The guard always sees the number and can correct
  it before saving.
- Tests: `tests/test_society_plate.py` (the real-OCR test is skipped when
  `tesseract` is not installed).

## JanNet Society community board: post check

`POST /api/v1/ai/society/moderate` (internal API key) takes `{"text"}` (a
post's title and body, or a comment, at most 2600 characters) and returns
`{"verdict": "ALLOW"|"HOLD", "reasons": [...], "note", "source":
"RULES"|"GEMINI", "fallback_reason"}`.

- Fixed rules always run first: abusive words (English, Hindi, Hinglish),
  threats, spam (many links, link shorteners, money offers, shouting,
  repeated letters) and ID numbers (Aadhaar, card, PAN). A 10-digit mobile
  number is fine. Everyday words that are also insults in some contexts
  (`kutta`, `sala`) are not on the list.
- When the rules find nothing and `SOCIETY_MODERATION_USE_GEMINI=true`
  (default off), Gemini reads the text as a second opinion. Any Gemini error
  keeps the rules' answer, so a post is never lost.
- HOLD does not delete anything: the backend keeps the post for the Society
  Admin to approve or hide.
- Tests: `tests/test_society_moderation.py`.
