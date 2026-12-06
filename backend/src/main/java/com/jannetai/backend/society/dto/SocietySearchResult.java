package com.jannetai.backend.society.dto;

import com.jannetai.backend.society.entity.Society;

/** An ACTIVE society shown in "find my society" (GET /api/v1/societies/search). */
public record SocietySearchResult(String societyId, String name, String city, String state, String pincode) {

    public static SocietySearchResult of(Society society) {
        return new SocietySearchResult(society.getPublicId(), society.getName(), society.getCity(),
                society.getState(), society.getPincode());
    }
}
