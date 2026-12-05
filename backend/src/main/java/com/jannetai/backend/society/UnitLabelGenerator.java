package com.jannetai.backend.society;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Builds unit labels for the Society Admin's generator.
 *
 * <ul>
 *   <li>FLOORS: prefix + floor + two-digit flat number, e.g. "A-" floors 1-12,
 *       4 per floor gives A-101 ... A-1204. Floor 0 is written G (A-G01).</li>
 *   <li>SERIES: prefix + number, e.g. "V-" 1-40 gives V-1 ... V-40.</li>
 * </ul>
 * At most {@link #MAX_UNITS} labels per call.
 */
public final class UnitLabelGenerator {

    public static final int MAX_UNITS = 2000;
    private static final Pattern PREFIX = Pattern.compile("^[A-Za-z0-9 /-]{0,20}$");

    public enum Mode { FLOORS, SERIES }

    /** One generated unit: its label and, in FLOORS mode, its floor. */
    public record Unit(String label, Integer floor) {
    }

    private UnitLabelGenerator() {
    }

    public static List<Unit> floors(String prefix, int fromFloor, int toFloor, int unitsPerFloor) {
        String p = requirePrefix(prefix);
        if (fromFloor < 0 || toFloor > 200 || fromFloor > toFloor) {
            throw new IllegalArgumentException("Floors must be between 0 and 200, from not after to");
        }
        if (unitsPerFloor < 1 || unitsPerFloor > 99) {
            throw new IllegalArgumentException("Flats per floor must be between 1 and 99");
        }
        requireCount((long) (toFloor - fromFloor + 1) * unitsPerFloor);
        List<Unit> units = new ArrayList<>();
        for (int floor = fromFloor; floor <= toFloor; floor++) {
            String floorText = floor == 0 ? "G" : Integer.toString(floor);
            for (int n = 1; n <= unitsPerFloor; n++) {
                units.add(new Unit(p + floorText + String.format("%02d", n), floor));
            }
        }
        return units;
    }

    public static List<Unit> series(String prefix, int startNumber, int endNumber) {
        String p = requirePrefix(prefix);
        if (startNumber < 1 || endNumber > 100_000 || startNumber > endNumber) {
            throw new IllegalArgumentException("Numbers must be between 1 and 100000, start not after end");
        }
        requireCount((long) endNumber - startNumber + 1);
        List<Unit> units = new ArrayList<>();
        for (int n = startNumber; n <= endNumber; n++) {
            units.add(new Unit(p + n, null));
        }
        return units;
    }

    private static String requirePrefix(String prefix) {
        String p = prefix == null ? "" : prefix;
        if (!PREFIX.matcher(p).matches()) {
            throw new IllegalArgumentException("Prefix: up to 20 letters, digits, spaces, / or -");
        }
        return p;
    }

    private static void requireCount(long count) {
        if (count > MAX_UNITS) {
            throw new IllegalArgumentException("At most " + MAX_UNITS + " units at a time");
        }
    }
}
