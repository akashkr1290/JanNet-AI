package com.jannetai.backend.society.admin.dto;

import com.jannetai.backend.society.entity.HouseSide;
import com.jannetai.backend.society.entity.SocietyRole;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** What the Society Admin's home and the list of people and flats show. */
public final class AdminDtos {

    private AdminDtos() {
    }

    /** The newest month whose bills were sent; amounts in rupees, stillDue without penalties. */
    public record BillsNow(String period, int sent, int paid, long received, long stillDue, int stillDueCount) {
    }

    /** Numbers of what waits for the Society Admin and who is in the society; bills is null before the first bill. */
    public record TodayResponse(int flats, int openSos, int joinRequests, int joinRequestsWithProof, int paymentsToCheck,
                                int lateRepairs, int repairsWithoutCategory, int bookingsToApprove, int movesToDecide,
                                int gateReports, int postsToReview, int adminRemovals, BillsNow bills, int visitorsInside,
                                int dailyHelpInside, int guardsOnDuty, int workersOnDuty,
                                int expensesToApprove, int machinesLate) {
    }

    /** A person of a flat. phone and membershipId are filled on the page of one flat only. */
    public record FlatPerson(String membershipId, String name, SocietyRole role, HouseSide familyOf, LocalDate stayUntil,
                             String phone) {
    }

    /** rentedOut: the tenants run the flat. due: sent bills not paid, without penalties. */
    public record FlatRow(String unitId, String label, String blockName, String unitType, boolean rentedOut,
                          LocalDate rentedUntil, List<FlatPerson> people, List<String> vehicles, long due, int lateBills) {
    }

    public record OpenRepair(String complaintId, String text, String status, LocalDateTime createdAt) {
    }

    public record FlatPage(FlatRow flat, List<OpenRepair> repairs, int waitingRequests) {
    }
}
