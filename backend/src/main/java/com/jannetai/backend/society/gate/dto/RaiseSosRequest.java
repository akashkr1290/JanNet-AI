package com.jannetai.backend.society.gate.dto;

/** Optional short words ("Fire on 3rd floor"); the alert works without them. */
public record RaiseSosRequest(String message) {
}
