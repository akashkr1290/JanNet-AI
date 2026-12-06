package com.jannetai.backend.society.gate;

import java.util.EnumSet;
import java.util.Set;

/**
 * Status of a gate register row (gate_entries.status, society migration
 * V3__gate.sql).
 */
public enum GateStatus {
    /** The guard asked the flat; nobody has answered yet. */
    WAITING,
    /** Let in (by the flat, a code, a resident vehicle, or the guard after a call). */
    INSIDE,
    /** The guard marked the exit. */
    LEFT,
    /** The flat or the guard said no. */
    DENIED,
    /** Nobody answered for 30 minutes (set by the gate sweep). */
    NO_ANSWER,
    /** A delivery left with the guard. */
    PARCEL_AT_GATE,
    /** The resident collected the parcel from the gate. */
    PARCEL_COLLECTED;

    /** Rows the guard still has to act on. */
    public static final Set<GateStatus> OPEN = EnumSet.of(WAITING, INSIDE, PARCEL_AT_GATE);
}
