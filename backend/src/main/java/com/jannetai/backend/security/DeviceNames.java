package com.jannetai.backend.security;

/**
 * V41: a short, readable name for a device from its User-Agent, for "your
 * account is open on another device". Never the raw User-Agent: it is long and
 * means nothing to most people.
 */
public final class DeviceNames {

    private DeviceNames() {
    }

    public static String of(String userAgent) {
        if (userAgent == null || userAgent.isBlank() || "unknown-device".equals(userAgent)) {
            return "Another device";
        }
        if (userAgent.startsWith("Dart/")) {
            return "Phone app"; // the Flutter Android app
        }
        String browser = userAgent.contains("Edg") ? "Edge"
                : userAgent.contains("OPR/") ? "Opera"
                : userAgent.contains("Firefox/") || userAgent.contains("FxiOS") ? "Firefox"
                : userAgent.contains("Chrome/") || userAgent.contains("CriOS") ? "Chrome"
                : userAgent.contains("Safari/") ? "Safari"
                : null;
        String system = userAgent.contains("Android") ? "Android"
                : userAgent.contains("iPhone") ? "iPhone"
                : userAgent.contains("iPad") ? "iPad"
                : userAgent.contains("Windows") ? "Windows"
                : userAgent.contains("Mac OS X") ? "Mac"
                : userAgent.contains("Linux") ? "Linux"
                : null;
        if (browser != null && system != null) {
            return browser + " on " + system;
        }
        return browser != null ? browser : system != null ? system : "Another device";
    }
}
