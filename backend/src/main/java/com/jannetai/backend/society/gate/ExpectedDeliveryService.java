package com.jannetai.backend.society.gate;

import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.audit.SocietyRateLimiter;
import com.jannetai.backend.society.entity.HomeRight;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.gate.GateStore.ExpectedRow;
import com.jannetai.backend.society.living.dto.LivingDtos.ExpectRequest;
import com.jannetai.backend.society.living.dto.LivingDtos.ExpectedResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * "Swiggy comes today, let in": the flat answers before the delivery comes, so
 * the guard does not wait. One entry is for one delivery; GateService uses it
 * when the guard logs a delivery of that company for the flat on that day.
 */
@Service
public class ExpectedDeliveryService {

    static final int MAX_OPEN_PER_FLAT = 10;
    static final int MAX_DAYS_AHEAD = 7;

    private final SocietyJdbc societyJdbc;
    private final GateStore store;
    private final GateAccess access;
    private final SocietyRateLimiter rateLimiter;

    public ExpectedDeliveryService(SocietyJdbc societyJdbc, GateStore store, GateAccess access,
                                   SocietyRateLimiter rateLimiter) {
        this.societyJdbc = societyJdbc;
        this.store = store;
        this.access = access;
        this.rateLimiter = rateLimiter;
    }

    public List<ExpectedResponse> add(ExpectRequest request) {
        CurrentSociety society = SocietyContext.require();
        SocietyMembership flat = access.requireMyHome(society, request.unitId(), HomeRight.MAKE_CODES);
        String company = GateRules.optional(request.company(), 60, "Company");
        if (company == null || company.length() < 2) {
            throw new IllegalArgumentException("Write the company, for example Swiggy");
        }
        String decision = request.decision() == null ? "" : request.decision().strip().toUpperCase(Locale.ROOT);
        if (!decision.equals("LET_IN") && !decision.equals("LEAVE_AT_GATE")) {
            throw new IllegalArgumentException("Choose let in or leave at gate");
        }
        LocalDate today = GateRules.indianDate(LocalDateTime.now());
        LocalDate day = request.expectedOn() == null ? today : request.expectedOn();
        if (day.isBefore(today) || day.isAfter(today.plusDays(MAX_DAYS_AHEAD))) {
            throw new IllegalArgumentException("Pick a day within the next " + MAX_DAYS_AHEAD + " days");
        }
        var db = societyJdbc.current();
        if (store.openExpected(db, List.of(flat.getUnitPublicId()), today).size() >= MAX_OPEN_PER_FLAT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "10 deliveries are waiting already. Remove one first");
        }
        rateLimiter.check(SocietyRateLimiter.Action.EXPECTED_DELIVERY);
        store.insertExpected(db, new ExpectedRow(0, UUID.randomUUID().toString(), flat.getUnitPublicId(),
                flat.getUnitLabel(), company, day, decision, society.userId(), access.personName(society.userId())));
        return mine();
    }

    /** Still expected for the flats my household runs. */
    public List<ExpectedResponse> mine() {
        CurrentSociety society = SocietyContext.require();
        return store.openExpected(societyJdbc.current(), access.myHomes(society).keySet(),
                        GateRules.indianDate(LocalDateTime.now())).stream()
                .map(e -> new ExpectedResponse(e.publicId(), e.unitPublicId(), e.unitLabel(), e.company(), e.expectedOn(),
                        e.decision(), e.createdByName())).toList();
    }

    public List<ExpectedResponse> cancel(String deliveryId) {
        CurrentSociety society = SocietyContext.require();
        if (!store.cancelExpected(societyJdbc.current(), deliveryId, access.myHomeIds(society, HomeRight.MAKE_CODES))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Delivery not found");
        }
        return mine();
    }

    /** Letters and digits only, so "Blink-it" and "blinkit" are the same company. */
    static boolean sameCompany(String said, String logged) {
        String a = plain(said);
        String b = plain(logged);
        return !b.isEmpty() && (a.equals(b) || a.length() >= 4 && b.contains(a) || b.length() >= 4 && a.contains(b));
    }

    private static String plain(String company) {
        return company == null ? "" : company.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{M}\\p{N}]", "");
    }
}
