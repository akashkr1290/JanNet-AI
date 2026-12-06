package com.jannetai.backend.society.helpdesk.dto;

/** A complaint photo: BEFORE (resident) or AFTER (worker), with a short-lived URL. */
public record MediaItem(String kind, String url) {
}
