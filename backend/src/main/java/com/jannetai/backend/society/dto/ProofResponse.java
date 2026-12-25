package com.jannetai.backend.society.dto;

import com.jannetai.backend.society.entity.ProofType;

import java.time.LocalDateTime;

/** The proof of one join request for the Society Admin; url works for 5 minutes. */
public record ProofResponse(ProofType proofType, String url, LocalDateTime addedAt) {
}
