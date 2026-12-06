package com.jannetai.backend.society.helpdesk.dto;

/** A helpdesk category and its time limit in hours. */
public record HelpdeskCategoryResponse(String code, String name, int slaHours) {
}
