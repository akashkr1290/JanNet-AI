package com.jannetai.backend.society.helpdesk.dto;

import jakarta.validation.constraints.NotBlank;

/** The maintenance team gives a complaint to a worker (membership id of an approved WORKER). */
public record AssignRequest(@NotBlank String workerMembershipId) {
}
