package com.jannetai.backend.society.helpdesk;

import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.helpdesk.dto.ComplaintActions;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Set;

/** Pure helpdesk rules (no database), shared by the service and its tests. */
public final class HelpdeskRules {

    public static final int MIN_DESCRIPTION = 5;
    public static final int MAX_DESCRIPTION = 2000;
    private static final int TITLE_LENGTH = 80;

    private HelpdeskRules() {
    }

    /** Number shown to people: HD-0042. */
    public static String number(long complaintId) {
        return "HD-" + String.format("%04d", complaintId);
    }

    /** First line of the description, at most 80 characters, for lists. */
    public static String title(String description) {
        if (description == null) {
            return "";
        }
        String firstLine = description.strip().split("\\R", 2)[0].strip();
        return firstLine.length() <= TITLE_LENGTH ? firstLine : firstLine.substring(0, TITLE_LENGTH - 3).strip() + "...";
    }

    /** The resident's description, trimmed and checked (400 when too short or too long). */
    public static String cleanDescription(String description) {
        String text = description == null ? "" : description.strip();
        if (text.length() < MIN_DESCRIPTION) {
            throw new IllegalArgumentException("Please describe the problem (at least " + MIN_DESCRIPTION + " characters)");
        }
        if (text.length() > MAX_DESCRIPTION) {
            throw new IllegalArgumentException("Description is too long (at most " + MAX_DESCRIPTION + " characters)");
        }
        return text;
    }

    /** FLAT or COMMON (400 otherwise). */
    public static String cleanLocation(String locationType) {
        String value = locationType == null ? "" : locationType.strip().toUpperCase();
        if (!value.equals("FLAT") && !value.equals("COMMON")) {
            throw new IllegalArgumentException("Location must be FLAT (inside my flat) or COMMON (common area)");
        }
        return value;
    }

    /** 409 when the complaint is not in one of the allowed statuses for this action. */
    public static void requireStatus(HelpdeskStatus current, Set<HelpdeskStatus> allowed, String action) {
        if (!allowed.contains(current)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Cannot " + action + " a complaint that is " + current.name().toLowerCase().replace('_', ' '));
        }
    }

    public static boolean isStaff(Set<SocietyRole> roles) {
        return roles.contains(SocietyRole.SOCIETY_ADMIN) || roles.contains(SocietyRole.MAINTENANCE);
    }

    /** What the viewer may do with this complaint now (the server checks again on every action). */
    public static ComplaintActions actionsFor(HelpdeskStatus status, boolean filedByViewer, boolean viewerIsWorker,
                                              Set<SocietyRole> roles) {
        boolean staff = isStaff(roles);
        boolean worker = viewerIsWorker && roles.contains(SocietyRole.WORKER);
        return new ComplaintActions(
                filedByViewer && (status == HelpdeskStatus.NEEDS_CATEGORY || status == HelpdeskStatus.OPEN),
                filedByViewer && status == HelpdeskStatus.RESOLVED,
                filedByViewer && status == HelpdeskStatus.RESOLVED,
                staff && (status == HelpdeskStatus.NEEDS_CATEGORY || status == HelpdeskStatus.OPEN
                        || status == HelpdeskStatus.ASSIGNED),
                staff && (status == HelpdeskStatus.OPEN || HelpdeskStatus.WITH_WORKER.contains(status)),
                worker && status == HelpdeskStatus.ASSIGNED,
                worker && HelpdeskStatus.WITH_WORKER.contains(status));
    }
}
