package com.jannetai.backend.society.dto;

/**
 * A unit (flat, villa or shop) of the current society. residents (approved
 * people living there) and waiting (open join requests) are filled for the
 * Society Admin only and are null for everyone else.
 */
public record UnitResponse(String unitId, String label, String blockId, String blockName, String unitType,
                           Integer floor, boolean active, Integer residents, Integer waiting) {
}
