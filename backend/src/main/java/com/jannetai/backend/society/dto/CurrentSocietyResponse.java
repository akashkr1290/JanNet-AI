package com.jannetai.backend.society.dto;

import com.jannetai.backend.society.entity.SocietyRole;

import java.util.Set;

/** The society the current request runs in (GET /api/v1/societies/current). */
public record CurrentSocietyResponse(String societyId, String societyName, Set<SocietyRole> roles) {
}
