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
     * @param rentedOut  the tenant's household runs the flat; the owner can only look at the activity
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

    /**
     * What happened in a rented flat, for its owner: to look at, not to change. Without photos and
     * phone numbers of the visitors.
     */
    public record ActivityResponse(String unitId, String unitLabel, List<VisitorActivity> visitors,
                                   List<HelperActivity> helpers, List<VehicleActivity> vehicles) {
    }

    public record VisitorActivity(String entryId, String kind, String visitorName, int guestCount, String company,
                                  String vehicle, String status, String decidedByName, LocalDateTime createdAt,
                                  LocalDateTime enteredAt, LocalDateTime exitedAt) {
    }

    public record HelperActivity(String name, String kind, boolean inside, LocalDateTime lastInAt,
                                 LocalDateTime lastOutAt) {
    }

    public record VehicleActivity(String display, String vehicleType, String note, LocalDateTime createdAt) {
    }

    public record RentedOutRequest(@NotNull Boolean rentedOut) {
    }

    public record StayRequest(LocalDate stayUntil) {
    }
}
