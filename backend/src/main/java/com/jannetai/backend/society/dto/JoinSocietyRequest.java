package com.jannetai.backend.society.dto;

import com.jannetai.backend.society.entity.SocietyRole;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Ask to join a society's unit as OWNER, TENANT or FAMILY
 * (POST /api/v1/societies/{societyId}/join). Staff roles are added by the
 * Society Admin, never requested.
 */
public record JoinSocietyRequest(@NotBlank @Size(max = 36) String unitId, @NotNull SocietyRole role) {
}
