package com.jannetai.backend.society.dto;

import java.util.List;

/**
 * Result of the generator or a CSV import. With any error nothing is saved
 * (created = 0) and errors lists each problem with its line number.
 */
public record BulkUnitsResult(int created, int skipped, int blocksCreated, List<String> errors) {
}
