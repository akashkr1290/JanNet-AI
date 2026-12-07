package com.jannetai.backend.society.workforce;

import com.jannetai.backend.society.entity.SocietyRole;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Set;

import static com.jannetai.backend.society.gate.GateRules.ZONE;

/** Fixed rules for worker duty, location and daily help (Section 5). */
public final class WorkforceRules {

    /** Roles that go on duty (attendance register). */
    public static final Set<SocietyRole> DUTY_ROLES = Set.of(SocietyRole.WORKER, SocietyRole.MAINTENANCE, SocietyRole.GUARD);
    /** Roles shown on the maintenance team's live map and the guard's staff list. */
    public static final Set<SocietyRole> FIELD_ROLES = Set.of(SocietyRole.WORKER, SocietyRole.MAINTENANCE);
    /** Who may see the live map. */
    public static final Set<SocietyRole> MAP_VIEWERS = Set.of(SocietyRole.MAINTENANCE, SocietyRole.SOCIETY_ADMIN);
    public static final Set<String> HELPER_KINDS = Set.of("MAID", "COOK", "DRIVER", "NANNY", "CLEANER", "OTHER");

    public static final int DEFAULT_RADIUS_M = 300;
    public static final int MIN_RADIUS_M = 50;
    public static final int MAX_RADIUS_M = 2000;
    /** GPS on phones is often 20 to 50 m off: a point this close outside the boundary still counts as inside. */
    public static final int EDGE_MARGIN_M = 50;
    /** At most one stored point per worker per minute. */
    public static final int MIN_LOCATION_SECONDS = 60;
    /** A point older than this is not drawn on the map ("seen 20 min ago" instead). */
    public static final int LIVE_MINUTES = 15;
    public static final int LOCATION_KEEP_HOURS = 24;
    public static final int AUTO_END_DUTY_HOURS = 16;
    public static final int AUTO_OUT_HELP_HOURS = 14;
    public static final int MAX_HELPERS_PER_FLAT = 10;

    static final String KEY_LAT = "geofence.lat";
    static final String KEY_LNG = "geofence.lng";
    static final String KEY_RADIUS = "geofence.radius_m";

    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);

    private WorkforceRules() {
    }

    /** The society boundary: a circle. */
    public record Geofence(double latitude, double longitude, int radiusM) {

        public boolean contains(double lat, double lng) {
            return distanceMeters(latitude, longitude, lat, lng) <= radiusM + EDGE_MARGIN_M;
        }
    }

    /** Great-circle distance in metres. */
    public static double distanceMeters(double lat1, double lng1, double lat2, double lng2) {
        double r = 6_371_000d;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return 2 * r * Math.asin(Math.min(1d, Math.sqrt(a)));
    }

    public static double latitude(Double value) {
        if (value == null || value.isNaN() || value < -90 || value > 90) {
            throw new IllegalArgumentException("Latitude must be between -90 and 90");
        }
        return value;
    }

    public static double longitude(Double value) {
        if (value == null || value.isNaN() || value < -180 || value > 180) {
            throw new IllegalArgumentException("Longitude must be between -180 and 180");
        }
        return value;
    }

    public static int radius(Integer value) {
        int r = value == null ? DEFAULT_RADIUS_M : value;
        if (r < MIN_RADIUS_M || r > MAX_RADIUS_M) {
            throw new IllegalArgumentException("Boundary radius: " + MIN_RADIUS_M + " to " + MAX_RADIUS_M + " metres");
        }
        return r;
    }

    /** GPS accuracy in metres, kept only when sensible (0 to 5000). */
    public static Integer accuracy(Double value) {
        if (value == null || value.isNaN() || value < 0 || value > 5000) {
            return null;
        }
        return (int) Math.round(value);
    }

    public static String helperKind(String kind) {
        String clean = kind == null ? "" : kind.strip().toUpperCase(Locale.ROOT);
        if (!HELPER_KINDS.contains(clean)) {
            throw new IllegalArgumentException("Type must be MAID, COOK, DRIVER, NANNY, CLEANER or OTHER");
        }
        return clean;
    }

    public static String helperKindLabel(String kind) {
        return switch (kind) {
            case "MAID" -> "Maid";
            case "COOK" -> "Cook";
            case "DRIVER" -> "Driver";
            case "NANNY" -> "Nanny";
            case "CLEANER" -> "Cleaner";
            default -> "Daily help";
        };
    }

    /** "8:10 AM" in Indian time for a UTC time. */
    public static String clock(LocalDateTime utc) {
        return utc.atOffset(java.time.ZoneOffset.UTC).atZoneSameInstant(ZONE).format(CLOCK);
    }

    static Double toDouble(BigDecimal value) {
        return value == null ? null : value.doubleValue();
    }
}
