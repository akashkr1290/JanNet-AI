package com.jannetai.backend.society.gate.dto;

import java.time.Instant;

/**
 * A one-time link to the gate register PDF of one day. {@code path} is on
 * this server (e.g. /api/v1/public/society-reports/abc...); it works once,
 * until {@code expiresAt}.
 */
public record ReportLinkResponse(String path, String fileName, Instant expiresAt) {
}
