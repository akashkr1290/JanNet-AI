package com.jannetai.backend.society.living.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Requests and responses for contacts, expected deliveries, moving and amenities. */
public final class LivingDtos {

    private LivingDtos() {
    }

    // ----- contacts -----

    public record ContactRequest(String name, String phone, String note) {
    }

    public record ContactResponse(String contactId, String name, String phone, String note) {
    }

    // ----- expected deliveries -----

    /** decision: LET_IN or LEAVE_AT_GATE; expectedOn: an Indian date, default today. */
    public record ExpectRequest(String unitId, String company, LocalDate expectedOn, String decision) {
    }

    public record ExpectedResponse(String deliveryId, String unitId, String unitLabel, String company,
                                   LocalDate expectedOn, String decision, String createdByName) {
    }

    // ----- moving in or out -----

    /** direction: IN or OUT; dayPart: MORNING, AFTERNOON or EVENING. */
    public record MoveRequest(String unitId, String direction, LocalDate moveOn, String dayPart, String vehiclePlate,
                              String note) {
    }

    public record MoveDecision(Boolean approve, String note) {
    }

    /** canCancel: I asked and it is not over; canDecide: I am the Society Admin and it waits. */
    public record MoveResponse(String moveId, String unitLabel, String direction, LocalDate moveOn, String dayPart,
                               String vehiclePlate, String note, String status, String decisionNote,
                               String decidedByName, String createdByName, LocalDateTime createdAt,
                               boolean canCancel, boolean canDecide) {
    }

    // ----- amenities -----

    public record AmenityRequest(String name, String details, Integer openHour, Integer closeHour, Integer slotHours,
                                 Integer price, Integer daysAhead) {
    }

    public record AmenityResponse(String amenityId, String name, String details, int openHour, int closeHour,
                                  int slotHours, int price, int daysAhead) {
    }

    /** state: FREE, TAKEN, MINE or OVER. bookedBy is only for the Society Admin. */
    public record SlotResponse(int startHour, int endHour, String state, String bookedBy) {
    }

    public record AmenityDayResponse(AmenityResponse amenity, LocalDate day, List<SlotResponse> slots) {
    }

    public record BookRequest(String unitId, LocalDate day, Integer startHour) {
    }

    public record BookingResponse(String bookingId, String amenityName, LocalDate day, int startHour, int endHour,
                                  int price, String unitLabel, String createdByName, boolean canCancel) {
    }
}
