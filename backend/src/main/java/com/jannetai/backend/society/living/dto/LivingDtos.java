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

    /**
     * What the Society Admin fills in. Left out: kind OTHER, bookable yes, 1 place, no price, no deposit,
     * 30 days ahead, no approval, no limit.
     */
    public record AmenityRequest(String name, String kind, String details, Boolean bookable, Integer openHour,
                                 Integer closeHour, Integer slotHours, Integer places, Integer maxPeople, Integer price,
                                 Integer deposit, Integer daysAhead, Boolean needsApproval, Integer monthLimit,
                                 Boolean noDues) {
    }

    public record ClosureRequest(LocalDate fromDay, LocalDate toDay, String reason) {
    }

    public record ClosureResponse(String closureId, LocalDate fromDay, LocalDate toDay, String reason) {
    }

    /** closures: running and coming ones. photoUrl works for a short time. */
    public record AmenityResponse(String amenityId, String name, String kind, String details, boolean bookable,
                                  int openHour, int closeHour, int slotHours, int places, Integer maxPeople, int price,
                                  int deposit, int daysAhead, boolean needsApproval, Integer monthLimit, boolean noDues,
                                  String photoUrl, boolean closedToday, List<ClosureResponse> closures) {
    }

    /** state: FREE, TAKEN, MINE, CLOSED or OVER; free: places left. bookedBy is only for the Society Admin. */
    public record SlotResponse(int startHour, int endHour, String state, int free, String bookedBy) {
    }

    /** closedWhy: the reason when the facility is closed on this day. */
    public record AmenityDayResponse(AmenityResponse amenity, LocalDate day, String closedWhy, List<SlotResponse> slots) {
    }

    public record BookRequest(String unitId, LocalDate day, Integer startHour, Integer guests, String note) {
    }

    public record BookingDecision(boolean approve, String note) {
    }

    /** status: WAITING or BOOKED. lateBills: only for the Society Admin. */
    public record BookingResponse(String bookingId, String amenityName, LocalDate day, int startHour, int endHour,
                                  int price, int deposit, Integer guests, String note, String status, String decisionNote,
                                  String unitLabel, String createdByName, Boolean lateBills, boolean canCancel,
                                  boolean canDecide, boolean paid) {
    }

    /** state: UNPAID, PAID (the day is not over) or GIVE_BACK; giveBack: rupees to give back at the most. */
    public record BookingMoneyResponse(String bookingId, String amenityName, LocalDate day, int startHour, int endHour,
                                       String unitLabel, int price, int deposit, String state, boolean cancelled,
                                       LocalDate paidOn, String paidMethod, int giveBack) {
    }

    /** method: UPI, CASH, CHEQUE or BANK. paidOn: today when missing. */
    public record BookingPaidRequest(String method, LocalDate paidOn) {
    }

    /** kept: rupees the society keeps, with the reason. */
    public record BookingSettleRequest(Integer kept, String reason) {
    }
}
