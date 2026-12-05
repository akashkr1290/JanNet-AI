package com.jannetai.backend.society.dto;

import com.jannetai.backend.society.entity.MembershipStatus;

/** A Society Admin membership created by the Super Admin. */
public record SocietyAdminResponse(String membershipId, String societyId, Long userId, String fullName,
                                   MembershipStatus status) {
}
