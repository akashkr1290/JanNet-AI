package com.jannetai.backend.society.gate;

import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.dto.GateActions;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Small rules of the gate, kept free of the database so they are easy to test. */
public final class GateRules {

    /** Societies are in India: days of the register and visitor codes use Indian time. */
    public static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    /** After this long without an answer the app tells the guard to phone the flat. */
    public static final int CALL_FLAT_AFTER_SECONDS = 120;
    /** Visitor kinds the guard can log (RESIDENT is only for residents' own vehicles). */
    public static final Set<String> VISITOR_KINDS = Set.of("GUEST", "DELIVERY", "CAB", "SERVICE");
    public static final Set<String> VEHICLE_TYPES = Set.of("CAR", "BIKE", "OTHER");
    /** Who works the gate desk. */
    public static final Set<SocietyRole> DESK = Set.of(SocietyRole.GUARD, SocietyRole.SOCIETY_ADMIN);

    private static final Pattern PLATE = Pattern.compile("^[A-Z0-9]{4,12}$");
    private static final SecureRandom RANDOM = new SecureRandom();

    private GateRules() {
    }

    /** Number shown to people: GE-0042. */
    public static String number(long entryId) {
        return String.format("GE-%04d", entryId);
    }

    public static boolean isDesk(Set<SocietyRole> roles) {
        return roles.stream().anyMatch(DESK::contains);
    }

    /** Capitals and digits only (UP 32-ab 1234 -> UP32AB1234); null when empty; 400 when not a plate. */
    public static String cleanPlate(String plate) {
        if (plate == null || plate.isBlank()) {
            return null;
        }
        String clean = plate.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        if (!PLATE.matcher(clean).matches()) {
            throw new IllegalArgumentException("Enter the vehicle number, for example UP32AB1234");
        }
        return clean;
    }

    /** "UP32AB1234" -> "UP 32 AB 1234" when it has the usual shape; otherwise unchanged. */
    public static String displayPlate(String plate) {
        if (plate == null) {
            return null;
        }
        var standard = Pattern.compile("^([A-Z]{2})([0-9]{1,2})([A-Z]{0,3})([0-9]{1,4})$").matcher(plate);
        if (standard.matches()) {
            StringBuilder out = new StringBuilder();
            for (int i = 1; i <= 4; i++) {
                if (!standard.group(i).isEmpty()) {
                    out.append(out.isEmpty() ? "" : " ").append(standard.group(i));
                }
            }
            return out.toString();
        }
        var bharat = Pattern.compile("^([0-9]{2})(BH)([0-9]{4})([A-Z]{1,2})$").matcher(plate);
        if (bharat.matches()) {
            return bharat.group(1) + " " + bharat.group(2) + " " + bharat.group(3) + " " + bharat.group(4);
        }
        return plate;
    }

    /** An Indian mobile number as 10 digits (+91 and a leading 0 are removed); null when empty. */
    public static String cleanPhone(String phone) {
        if (phone == null || phone.isBlank()) {
            return null;
        }
        String digits = phone.replaceAll("[^0-9]", "");
        if (digits.length() == 12 && digits.startsWith("91")) {
            digits = digits.substring(2);
        } else if (digits.length() == 11 && digits.startsWith("0")) {
            digits = digits.substring(1);
        }
        if (!digits.matches("^[6-9][0-9]{9}$")) {
            throw new IllegalArgumentException("Enter a 10-digit mobile number");
        }
        return digits;
    }

    public static String cleanName(String name, String what) {
        String clean = name == null ? "" : name.strip().replaceAll("\\s+", " ");
        if (clean.length() < 2 || clean.length() > 80) {
            throw new IllegalArgumentException(what + ": 2 to 80 characters");
        }
        return clean;
    }

    public static String cleanKind(String kind) {
        String clean = kind == null ? "" : kind.strip().toUpperCase(Locale.ROOT);
        if (!VISITOR_KINDS.contains(clean)) {
            throw new IllegalArgumentException("Visitor type must be GUEST, DELIVERY, CAB or SERVICE");
        }
        return clean;
    }

    public static String cleanVehicleType(String type, boolean required) {
        if (type == null || type.isBlank()) {
            if (required) {
                throw new IllegalArgumentException("Vehicle type must be CAR, BIKE or OTHER");
            }
            return null;
        }
        String clean = type.strip().toUpperCase(Locale.ROOT);
        if (!VEHICLE_TYPES.contains(clean)) {
            throw new IllegalArgumentException("Vehicle type must be CAR, BIKE or OTHER");
        }
        return clean;
    }

    public static int cleanCount(Integer count) {
        int value = count == null ? 1 : count;
        if (value < 1 || value > 20) {
            throw new IllegalArgumentException("Number of people: 1 to 20");
        }
        return value;
    }

    /** Optional short text: stripped, null when empty, 400 when longer than max. */
    public static String optional(String text, int max, String what) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String clean = text.strip();
        if (clean.length() > max) {
            throw new IllegalArgumentException(what + " is too long (at most " + max + " characters)");
        }
        return clean;
    }

    public static String truncate(String text, int max) {
        return text == null || text.length() <= max ? text : text.substring(0, max);
    }

    /** A 6-digit visitor code (may start with 0). */
    public static String newCode() {
        return String.format("%06d", RANDOM.nextInt(1_000_000));
    }

    /** The UTC start (inclusive) and end (exclusive) of one Indian calendar day, as the JVM stores times. */
    public static LocalDateTime[] dayInUtc(LocalDate day) {
        LocalDateTime start = day.atStartOfDay(ZONE).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
        return new LocalDateTime[]{start, start.plusDays(1)};
    }

    /** Today in India for a UTC time. */
    public static LocalDate indianDate(LocalDateTime utc) {
        return utc.atOffset(ZoneOffset.UTC).atZoneSameInstant(ZONE).toLocalDate();
    }

    public static void requireStatus(GateStatus actual, Set<GateStatus> allowed, String action) {
        if (!allowed.contains(actual)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Cannot " + action + " this entry now (it is " + actual.name().toLowerCase(Locale.ROOT).replace('_', ' ') + ")");
        }
    }

    /**
     * Buttons for one register row. {@code ofMyFlat}: the viewer lives in the
     * flat the visitor came for; {@code desk}: guard or Society Admin.
     */
    public static GateActions actionsFor(GateStatus status, String kind, boolean ofMyFlat, boolean desk,
                                         long waitingSeconds) {
        boolean waiting = status == GateStatus.WAITING;
        boolean delivery = "DELIVERY".equals(kind);
        return new GateActions(
                waiting && ofMyFlat,
                waiting && ofMyFlat,
                waiting && ofMyFlat && delivery,
                waiting && desk,
                waiting && desk,
                waiting && desk && delivery,
                waiting && desk && waitingSeconds >= CALL_FLAT_AFTER_SECONDS,
                status == GateStatus.INSIDE && desk,
                status == GateStatus.PARCEL_AT_GATE && desk);
    }
}
