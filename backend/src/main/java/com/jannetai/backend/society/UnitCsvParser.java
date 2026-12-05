package com.jannetai.backend.society;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Reads the Society Admin's unit list: one unit per line,
 * {@code label,block,type,floor}. Only label is required; type is FLAT, VILLA,
 * SHOP or OTHER (default FLAT); floor is a whole number from -5 to 200. A first
 * line starting with "label" is a header and skipped. Values cannot contain
 * commas (plain CSV, no quoting); surrounding quotes and spaces are removed.
 * At most {@link #MAX_ROWS} units. Every problem is reported with its line
 * number; the caller saves nothing if there is any problem.
 */
public final class UnitCsvParser {

    public static final int MAX_ROWS = 5000;
    private static final Set<String> TYPES = Set.of("FLAT", "VILLA", "SHOP", "OTHER");

    public record Row(int line, String label, String block, String type, Integer floor) {
    }

    public record Result(List<Row> rows, List<String> errors) {
        public boolean ok() {
            return errors.isEmpty();
        }
    }

    private UnitCsvParser() {
    }

    public static Result parse(String csv) {
        List<Row> rows = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        String[] lines = (csv == null ? "" : csv).split("\\r?\\n");
        boolean first = true;
        for (int i = 0; i < lines.length; i++) {
            int lineNo = i + 1;
            String line = lines[i].strip();
            if (line.isEmpty()) {
                continue;
            }
            if (first) {
                first = false;
                if (line.toLowerCase(Locale.ROOT).startsWith("label")) {
                    continue;
                }
            }
            String[] cells = line.split(",", -1);
            if (cells.length > 4) {
                errors.add("Line " + lineNo + ": more than 4 columns");
                continue;
            }
            String label = cell(cells, 0);
            String block = cell(cells, 1);
            String type = cell(cells, 2).toUpperCase(Locale.ROOT);
            String floorText = cell(cells, 3);
            if (label.isEmpty() || label.length() > 40) {
                errors.add("Line " + lineNo + ": flat number is missing or longer than 40 characters");
                continue;
            }
            if (block.length() > 60) {
                errors.add("Line " + lineNo + ": block name longer than 60 characters");
                continue;
            }
            if (type.isEmpty()) {
                type = "FLAT";
            } else if (!TYPES.contains(type)) {
                errors.add("Line " + lineNo + ": type must be FLAT, VILLA, SHOP or OTHER");
                continue;
            }
            Integer floor = null;
            if (!floorText.isEmpty()) {
                try {
                    floor = Integer.valueOf(floorText);
                } catch (NumberFormatException ex) {
                    errors.add("Line " + lineNo + ": floor must be a whole number");
                    continue;
                }
                if (floor < -5 || floor > 200) {
                    errors.add("Line " + lineNo + ": floor must be between -5 and 200");
                    continue;
                }
            }
            if (!seen.add(label.toUpperCase(Locale.ROOT))) {
                errors.add("Line " + lineNo + ": " + label + " appears twice");
                continue;
            }
            rows.add(new Row(lineNo, label, block, type, floor));
            if (rows.size() > MAX_ROWS) {
                errors.add("At most " + MAX_ROWS + " units at a time");
                break;
            }
        }
        if (rows.isEmpty() && errors.isEmpty()) {
            errors.add("The list is empty");
        }
        return new Result(rows, errors);
    }

    private static String cell(String[] cells, int index) {
        if (index >= cells.length) {
            return "";
        }
        String value = cells[index].strip();
        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
            value = value.substring(1, value.length() - 1).strip();
        }
        return value;
    }
}
