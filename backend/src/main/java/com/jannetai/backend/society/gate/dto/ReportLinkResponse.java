package com.jannetai.backend.society.gate.dto;

import java.time.Instant;

/**
 * A short-lived link to the gate register of one day: a web page with a
 * Download button. {@code path} is on this server (e.g.
 * /api/v1/public/society-reports/abc...); it works until {@code expiresAt}.
 * {@code fileName} is the name of the PDF behind the button.
 */
public record ReportLinkResponse(String path, String fileName, Instant expiresAt) {
}
