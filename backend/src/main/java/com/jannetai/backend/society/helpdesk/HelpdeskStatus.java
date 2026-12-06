package com.jannetai.backend.society.helpdesk;

import java.util.EnumSet;
import java.util.Set;

/**
 * Status of a society helpdesk complaint (complaints.status in the society
 * database, V2__helpdesk.sql).
 *
 * <pre>
 * NEEDS_CATEGORY -> OPEN -> ASSIGNED -> IN_PROGRESS -> RESOLVED -> CLOSED
 * RESOLVED -> ASSIGNED (resident reopens), NEEDS_CATEGORY/OPEN -> CANCELLED
 * </pre>
 */
public enum HelpdeskStatus {
    NEEDS_CATEGORY,
    OPEN,
    ASSIGNED,
    IN_PROGRESS,
    RESOLVED,
    CLOSED,
    CANCELLED;

    /** Not finished yet: still with the maintenance team or a worker. */
    public static final Set<HelpdeskStatus> ACTIVE = EnumSet.of(NEEDS_CATEGORY, OPEN, ASSIGNED, IN_PROGRESS);

    /** A worker holds the job. */
    public static final Set<HelpdeskStatus> WITH_WORKER = EnumSet.of(ASSIGNED, IN_PROGRESS);

    /** The time limit applies (escalation to the Society Admin when passed). */
    public static final Set<HelpdeskStatus> TIMED = EnumSet.of(OPEN, ASSIGNED, IN_PROGRESS);
}
