package com.jannetai.backend.society.workforce.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Requests and responses for worker duty, the live map and daily help (Section 5). */
public final class WorkforceDtos {

    private WorkforceDtos() {
    }

    /** A phone location. accuracyM is the GPS accuracy in metres, optional. */
    public record LocationRequest(Double latitude, Double longitude, Double accuracyM) {
    }

    public record GeofenceRequest(Double latitude, Double longitude, Integer radiusM) {
    }

    /** The society boundary; configured=false when neither the Society Admin nor the society record set a centre. */
    public record GeofenceResponse(boolean configured, Double latitude, Double longitude, int radiusM, boolean setByAdmin) {
    }

    public record DutyStatusResponse(boolean onDuty, String dutyId, LocalDateTime startedAt, String startedVia,
                                     String startedByName, int minutesToday, int daysThisMonth, int openJobs,
                                     boolean locationSharing, GeofenceResponse geofence) {
    }

    /** stored = the point was kept; inside = it is inside the society boundary. */
    public record LocationAck(boolean stored, boolean inside, String message) {
    }

    public record StaffAtGateResponse(String membershipId, String name, String role, List<String> trades,
                                      List<String> tradeNames, boolean onDuty, LocalDateTime since, String startedVia) {
    }

    public record WorkerLiveResponse(String membershipId, String name, String role, List<String> trades,
                                     List<String> tradeNames, int openJobs, boolean onDuty, LocalDateTime dutySince, Double latitude, Double longitude,
                                     Integer accuracyM, LocalDateTime lastSeenAt, boolean live) {
    }

    public record WorkersLiveResponse(GeofenceResponse geofence, int onDuty, List<WorkerLiveResponse> workers) {
    }

    // ----- daily help -----

    public record AddHelperRequest(String unitId, String name, String phone, String kind) {
    }

    public record NotifyRequest(@JsonProperty("notify") Boolean alertsOn) {
    }

    /** dayRate: rupees this flat pays for one day, null when not set. */
    public record HelperFlat(String unitId, String unitLabel, @JsonProperty("notify") boolean alertsOn, Integer dayRate) {
    }

    public record DayRateRequest(Integer dayRate) {
    }

    public record StarsRequest(Integer stars) {
    }

    public record GatePassRequest(String items, LocalDate validOn) {
    }

    /** Things a daily help may take out on one day. */
    public record GatePassResponse(String passId, String unitId, String unitLabel, String items, LocalDate validOn,
                                   String createdByName) {
    }

    /**
     * For residents: their own flats only, the gate code and this month's days. rating is the average of
     * every resident who rated (null without one), myStars mine; passes are the open ones of my flats.
     */
    public record HelperResponse(String helperId, String name, String phone, String kind, String gateCode,
                                 List<HelperFlat> flats, boolean inside, LocalDateTime insideSince,
                                 LocalDateTime lastOutAt, int daysThisMonth, Double rating, int ratingCount,
                                 Integer myStars, List<GatePassResponse> passes) {
    }

    /** For guards: every flat the person works in, whether they are inside, a block reason, and today's passes. */
    public record GateHelperResponse(String helperId, String name, String kind, List<String> flats, boolean inside,
                                     LocalDateTime insideSince, String blockedReason, List<GatePassResponse> passes) {
    }

    public record VisitResponse(LocalDateTime inAt, String inByName, LocalDateTime outAt, String outByName) {
    }

    public record AttendanceResponse(String helperId, String name, String kind, String month, int daysPresent,
                                     List<LocalDate> presentDates, List<VisitResponse> visits) {
    }
}
