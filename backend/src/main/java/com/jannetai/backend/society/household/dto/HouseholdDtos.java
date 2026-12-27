package com.jannetai.backend.society.household.dto;

import com.jannetai.backend.society.entity.HouseSide;
import com.jannetai.backend.society.entity.SocietyRole;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Requests and responses for "My flat". */
public final class HouseholdDtos {

    private HouseholdDtos() {
    }

    public record Rights(boolean admit, boolean makeCodes, boolean manageHelp, boolean pay) {
    }

    /**
     * One of my flats.
     *
     * @param rentedOut  the flat has a tenant and the gate asks only the tenant's household
     * @param askedAtGate the gate asks me about visitors of this flat
     * @param mayRentOut I may change rentedOut
     * @param mayInvite  roles I may invite
     */
    public record HomeResponse(String unitId, String unitLabel, SocietyRole role, HouseSide familyOf, boolean hasTenant,
                               boolean rentedOut, boolean askedAtGate, Rights rights, LocalDate stayUntil,
                               boolean mayRentOut, List<SocietyRole> mayInvite, List<PersonResponse> people,
                               List<HomeInvitation> invitations) {
    }

    /**
     * Someone living in the flat.
     *
     * @param mayChange I may change this person's rights and remove them
     */
    public record PersonResponse(String membershipId, String fullName, String mobileLast4, SocietyRole role,
                                 HouseSide familyOf, boolean me, LocalDate stayUntil, Rights rights, boolean mayChange) {
    }

    public record HomeInvitation(String invitationId, SocietyRole role, String mobileLast4, LocalDateTime expiresAt) {
    }

    public record InviteHomeRequest(
            @NotBlank String unitId,
            @NotNull SocietyRole role,
            @NotNull @Pattern(regexp = "^[6-9]\\d{9}$", message = "must be a valid 10-digit mobile number")
            String mobileNumber,
            LocalDate stayUntil) {
    }

    public record RentedOutRequest(@NotNull Boolean rentedOut) {
    }

    public record StayRequest(LocalDate stayUntil) {
    }
}
