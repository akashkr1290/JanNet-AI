package com.jannetai.backend.society.guard.dto;

import com.jannetai.backend.society.gate.dto.GateEntryResponse;
import com.jannetai.backend.society.gate.dto.VehicleResponse;

import java.time.LocalDateTime;
import java.util.List;

/** Requests and responses of the guard's tools: search, handover, reports and rounds. */
public final class GuardDtos {

    private GuardDtos() {
    }

    /** Somebody with this mobile number came before (last 90 days), or found = false. */
    public record KnownVisitor(boolean found, String visitorName, String company, String kind, String unitId,
                               String unitLabel, LocalDateTime lastCameAt, int visits, String blockedReason) {
    }

    public record SearchResponse(List<GateEntryResponse> entries, List<VehicleResponse> vehicles) {
    }

    /** Numbers of today and the note of the guard before, while nobody has read it. */
    public record ShiftResponse(int inToday, int outToday, int insideNow, HandoverResponse handover) {
    }

    public record HandoverRequest(String note) {
    }

    public record HandoverResponse(String handoverId, String note, int waiting, int inside, int parcels,
                                   String createdByName, LocalDateTime createdAt, String seenByName,
                                   LocalDateTime seenAt) {
    }

    /** status: OPEN or DONE. photoUrl works for 15 minutes. */
    public record ReportResponse(String reportId, String place, String words, String photoUrl, String status,
                                 String createdByName, LocalDateTime createdAt, String closedByName, String closedNote,
                                 LocalDateTime closedAt, boolean canClose) {
    }

    public record CloseReportRequest(String note) {
    }

    public record PointRequest(String name) {
    }

    public record PointResponse(String pointId, String name) {
    }

    /** The text of the QR code a guard scanned. */
    public record ScanRequest(String code) {
    }

    /** scannedAt null: not passed yet. */
    public record RoundPoint(String name, LocalDateTime scannedAt) {
    }

    /** roundId null: no round is going on; points then lists what a round has. */
    public record RoundResponse(String roundId, String guardName, LocalDateTime startedAt, LocalDateTime endedAt,
                                int done, int total, List<RoundPoint> points) {
    }
}
