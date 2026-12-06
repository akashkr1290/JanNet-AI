package com.jannetai.backend.society.dto;

/** A block (tower, phase or lane) of the current society, with how many units it has. */
public record BlockResponse(String blockId, String name, String kind, int unitCount) {
}
