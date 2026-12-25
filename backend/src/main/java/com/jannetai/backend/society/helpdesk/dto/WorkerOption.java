package com.jannetai.backend.society.helpdesk.dto;

import java.util.List;

/**
 * A worker the maintenance team can give a job to. {@code suggested} marks the
 * worker of the complaint's trade with the fewest open jobs. {@code tradeNames}
 * are the names of {@code trades}, in the same order.
 */
public record WorkerOption(
        String membershipId,
        String name,
        List<String> trades,
        List<String> tradeNames,
        int openJobs,
        boolean matchesCategory,
        boolean suggested
) {
}
