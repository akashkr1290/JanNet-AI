package com.jannetai.backend.society.dto;

/** A unit (flat, villa or shop) of the current society. */
public record UnitResponse(String unitId, String label, String blockId, String blockName, String unitType,
                           Integer floor, boolean active) {
}
