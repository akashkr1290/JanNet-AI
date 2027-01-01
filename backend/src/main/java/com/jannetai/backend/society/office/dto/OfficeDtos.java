package com.jannetai.backend.society.office.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** Machines, documents, meetings and the month report of the society office. */
public final class OfficeDtos {

    private OfficeDtos() {
    }

    // ----- machines -----

    /** everyMonths: the next service is set by itself when one is done. blockId: whose flats are told when it stops. */
    public record MachineRequest(String name, String kind, String blockId, LocalDate nextOn, Integer everyMonths,
                                 String company, String phone, LocalDate contractEndsOn, Integer contractCost, String note) {
    }

    public record ServiceDone(LocalDate doneOn, String note, Integer cost) {
    }

    /** state: LATE, SOON (within 7 days; contracts within 30), FINE, NONE (no day) or STOPPED. */
    public record MachineResponse(String machineId, String name, String kind, String blockId, String blockName,
                                  LocalDate nextOn, Integer everyMonths, String company, String phone,
                                  LocalDate contractEndsOn, Integer contractCost, String note, String state,
                                  LocalDateTime stoppedAt, String stoppedWhy, List<ServiceDone> services) {
    }

    /** canChange: the Society Admin. */
    public record MachinesResponse(boolean canChange, List<MachineResponse> machines) {
    }

    /** nextOn: when missing, worked out from everyMonths. addExpense: write the cost into the expenses too. */
    public record ServiceRequest(LocalDate doneOn, String note, Integer cost, LocalDate nextOn, boolean addExpense) {
    }

    public record StopRequest(boolean stopped, String reason) {
    }

    // ----- documents -----

    /** readBy: how many people opened it, for the admin team. */
    public record DocumentResponse(String documentId, String title, boolean forCommittee, boolean pdf,
                                   LocalDateTime addedAt, int readBy) {
    }

    // ----- meetings -----

    public record MeetingRequest(String title, LocalDateTime meetsAt, String place, String details, List<String> items) {
    }

    public record VotingRequest(LocalDateTime until) {
    }

    /** choice: YES, NO or ABSTAIN, for one of my flats. */
    public record VoteRequest(String unitId, String choice) {
    }

    public record ComingRequest(String unitId, boolean coming) {
    }

    public record MinutesRequest(String minutes) {
    }

    /** Numbers are null until the voting is over; votes: how many flats voted so far. mine: my flats and their choice. */
    public record ItemResponse(long itemId, String text, int votes, Integer yes, Integer no, Integer abstain,
                               Map<String, String> mine) {
    }

    /** mayVote: I own the flat. */
    public record MyFlat(String unitId, String unitLabel, boolean mayVote, boolean coming) {
    }

    /** voting: NONE, OPEN or OVER. */
    public record MeetingResponse(String meetingId, String title, LocalDateTime meetsAt, String place, String details,
                                  List<ItemResponse> items, String voting, LocalDateTime votingUntil, String minutes,
                                  boolean cancelled, int flatsComing, int flats, List<MyFlat> mine, boolean canChange) {
    }

    // ----- month report -----

    public record Named(String name, int count) {
    }

    /** averageHours: from filed to fixed, null when nothing was fixed. leftBefore: of the month before. */
    public record MonthReport(String period, long moneyIn, long moneyOut, long left, long leftBefore, int billsPaid,
                              int billsSent, int repairsFixed, int repairsOpen, Integer averageHours, List<Named> repairKinds,
                              int visitors, int deliveries, int rounds, int roundsComplete, boolean money, boolean admin) {
    }

    public record LinkResponse(String url) {
    }
}
