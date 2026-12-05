package com.jannetai.backend.society.dto;

import com.jannetai.backend.society.entity.Society;
import com.jannetai.backend.society.entity.SocietyStatus;

import java.time.LocalDateTime;

/** A society as shown to the Super Admin. The database name is never exposed. */
public record SocietyResponse(
        String societyId,
        String name,
        String slug,
        SocietyStatus status,
        String addressLine,
        String city,
        String state,
        String pincode,
        LocalDateTime createdAt) {

    public static SocietyResponse of(Society society) {
        return new SocietyResponse(society.getPublicId(), society.getName(), society.getSlug(), society.getStatus(),
                society.getAddressLine(), society.getCity(), society.getState(), society.getPincode(),
                society.getCreatedAt());
    }
}
