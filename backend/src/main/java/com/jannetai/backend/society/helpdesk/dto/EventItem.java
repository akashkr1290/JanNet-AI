package com.jannetai.backend.society.helpdesk.dto;

import java.time.LocalDateTime;

/** One step in a complaint's history. actorRole SYSTEM = automatic job. Time is UTC. */
public record EventItem(String type, String fromStatus, String toStatus, String actorRole, String note,
                        LocalDateTime at) {
}
