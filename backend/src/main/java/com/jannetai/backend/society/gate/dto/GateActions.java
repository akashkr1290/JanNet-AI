package com.jannetai.backend.society.gate.dto;

/**
 * Buttons the viewer may use for one gate register row (the server checks
 * again). Resident: approve, deny, leave at gate (deliveries). Guard desk:
 * let in or turn away after a phone call, keep a parcel, call the flat (after
 * 2 minutes without an answer), mark the exit, mark a parcel collected.
 */
public record GateActions(
        boolean canApprove,
        boolean canDeny,
        boolean canLeaveAtGate,
        boolean canLetIn,
        boolean canTurnAway,
        boolean canKeepParcel,
        boolean canCallFlat,
        boolean canMarkExit,
        boolean canMarkCollected
) {
}
