package com.jannetai.backend.society.helpdesk.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/** Society Admin sets which categories a worker handles (empty list = none). */
public record WorkerTradesRequest(@NotNull @Size(max = 20) List<String> categoryCodes) {
}
