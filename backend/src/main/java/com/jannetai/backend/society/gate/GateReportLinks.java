package com.jannetai.backend.society.gate;

import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Short-lived links to the gate register, so the app can open it in the
 * phone's browser without sending the login token. A link names one society
 * database and one day, works for 15 minutes (the page, its PDF and a reload),
 * and lives only in this server's memory (lost on restart, which only means
 * asking for a new link).
 */
@Component
public class GateReportLinks {

    /** Long enough to read the page and then press Download. */
    static final Duration TTL = Duration.ofMinutes(15);
    static final int MAX_OPEN_LINKS = 500;
    private static final SecureRandom RANDOM = new SecureRandom();

    /** What a link opens. */
    public record Ticket(String dbName, String societyName, String societySlug, LocalDate day, Instant expiresAt) {
    }

    private final Map<String, Ticket> tickets = new ConcurrentHashMap<>();

    public String issue(String dbName, String societyName, String societySlug, LocalDate day, Instant now) {
        tickets.values().removeIf(t -> !t.expiresAt().isAfter(now));
        if (tickets.size() >= MAX_OPEN_LINKS) {
            throw new IllegalStateException("Too many open download links; try again in a few minutes");
        }
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        tickets.put(token, new Ticket(dbName, societyName, societySlug, day, now.plus(TTL)));
        return token;
    }

    /** The ticket for a token until it expires (the page and its PDF use the same link); empty when unknown or expired. */
    public Optional<Ticket> find(String token, Instant now) {
        if (token == null) {
            return Optional.empty();
        }
        Ticket ticket = tickets.get(token);
        if (ticket == null) {
            return Optional.empty();
        }
        if (!ticket.expiresAt().isAfter(now)) {
            tickets.remove(token);
            return Optional.empty();
        }
        return Optional.of(ticket);
    }
}
