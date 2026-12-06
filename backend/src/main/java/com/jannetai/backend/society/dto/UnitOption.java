package com.jannetai.backend.society.dto;

/** A flat or villa a person can ask to join (GET /api/v1/societies/{societyId}/units). */
public record UnitOption(String unitId, String label, String blockName, String unitType, Integer floor) {
}
