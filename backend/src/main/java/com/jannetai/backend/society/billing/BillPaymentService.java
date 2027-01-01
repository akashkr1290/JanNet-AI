package com.jannetai.backend.society.billing;

import com.jannetai.backend.society.SocietyAlerts;
import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.SocietyPermissions;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.audit.SocietyRateLimiter;
import com.jannetai.backend.society.billing.BillingStore.BillRow;
import com.jannetai.backend.society.billing.BillingStore.PaymentRow;
import com.jannetai.backend.society.billing.dto.BillingDtos.BillResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.LinkResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.MyBillResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.PaymentResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.PendingPaymentResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.RecordPaymentRequest;
import com.jannetai.backend.society.entity.HomeRight;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.GateAccess;
import com.jannetai.backend.society.gate.GateRules;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Paying a bill. Money goes straight from the resident to the society's own UPI ID; JanNet never holds it and cannot
 * see it. So the resident enters the UTR number of the payment and the Society Admin looks into the society's bank
 * account and confirms it, or enters cash, cheques and transfers directly.
 *
 * <p>A payment covers everything that is due with the penalty of the day it was paid. Only the Society Admin can enter
 * a part of it; the rest stays due.
 */
@Service
public class BillPaymentService {

    private final SocietyJdbc societyJdbc;
    private final BillingStore store;
    private final BillViews views;
    private final BillingService billing;
    private final GateAccess access;
    private final SocietyAlerts alerts;
    private final SocietyAudit audit;
    private final SocietyRateLimiter rateLimiter;
    private final BillingPdf pdf;
    private final BillingFiles files;

    public BillPaymentService(SocietyJdbc societyJdbc, BillingStore store, BillViews views, BillingService billing,
                              GateAccess access, SocietyAlerts alerts, SocietyAudit audit,
                              SocietyRateLimiter rateLimiter, BillingPdf pdf, BillingFiles files) {
        this.societyJdbc = societyJdbc;
        this.store = store;
        this.views = views;
        this.billing = billing;
        this.access = access;
        this.alerts = alerts;
        this.audit = audit;
        this.rateLimiter = rateLimiter;
        this.pdf = pdf;
        this.files = files;
    }

    // ----- residents -----

    /** The bills of my own units, newest month first. */
    public List<MyBillResponse> mine() {
        CurrentSociety society = SocietyContext.require();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        List<BillRow> rows = store.billsOfUnits(db, access.myUnitIds(society));
        String upiId = store.settings(db, false).upiId();
        Set<String> payable = access.myUnitIds(society, HomeRight.PAY);
        Set<String> payableBills = new HashSet<>();
        rows.stream().filter(r -> payable.contains(r.unitPublicId())).forEach(r -> payableBills.add(r.publicId()));
        return views.of(society, db, rows).stream()
                .map(b -> withUpi(society, b, upiId, payableBills.contains(b.billId()))).toList();
    }

    private static MyBillResponse withUpi(CurrentSociety society, BillResponse bill, String upiId, boolean mayPay) {
        boolean payable = mayPay && upiId != null && "DUE".equals(bill.status());
        return new MyBillResponse(bill, mayPay, payable ? upiId : null, payable
                ? BillingRules.upiLink(upiId, society.name(), bill.total(),
                        bill.unitLabel() + " " + BillingRules.what(bill.title(), bill.period())) : null);
    }

    /** "I have paid": the UTR number waits for the Society Admin. */
    public MyBillResponse pay(String billId, String utr, LocalDate paidOn) {
        CurrentSociety society = SocietyContext.require();
        String reference = BillingRules.cleanUtr(utr);
        LocalDate day = BillingRules.paidOn(paidOn, BillingRules.today());
        Set<String> units = access.myUnitIds(society, HomeRight.PAY);
        rateLimiter.check(SocietyRateLimiter.Action.BILL_PAYMENT);
        BillRow bill = enter(society, billId, "UPI", reference, day, "PENDING", units, null);
        alerts.alertRoles(society.societyId(), SocietyRole.MONEY, society.userId(),
                society.name() + ": payment to check", bill.unitLabel() + " paid the "
                        + BillingRules.what(bill) + " bill. Check the UTR number and confirm it.");
        return withUpi(society, views.one(society, societyJdbc.current(), bill), null, true);
    }

    // ----- Society Admin -----

    /** Payments whose UTR number the Society Admin has to check, oldest first. */
    public List<PendingPaymentResponse> pending() {
        CurrentSociety society = SocietyPermissions.requireMoney();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        List<PendingPaymentResponse> out = new ArrayList<>();
        for (PaymentRow p : store.pending(db)) {
            store.bill(db, p.billId(), false).ifPresent(b -> out.add(new PendingPaymentResponse(
                    BillViews.of(society, b, p, BillingRules.today()), access.personName(p.enteredByUserId()),
                    p.enteredAt())));
        }
        return out;
    }

    /** Money that reached the society another way, or that a resident told the admin about. */
    public BillResponse record(String billId, RecordPaymentRequest request) {
        CurrentSociety society = SocietyPermissions.requireMoney();
        String reference = "UPI".equals(request.method()) ? BillingRules.cleanUtr(request.reference())
                : GateRules.optional(request.reference(), 40, "Reference");
        LocalDate day = BillingRules.paidOn(request.paidOn(), BillingRules.today());
        BillRow bill = enter(society, billId, request.method(), reference, day, "CONFIRMED", null,
                request.amount());
        return "PAID".equals(bill.status()) ? confirmed(society, bill, "PAYMENT_ENTERED") : part(society, bill, request.amount());
    }

    public BillResponse confirm(String paymentId) {
        CurrentSociety society = SocietyPermissions.requireMoney();
        BillRow bill = decide(society, paymentId, Set.of("PENDING"), "CONFIRMED", null, "PAID");
        return confirmed(society, bill, "PAYMENT_CONFIRMED");
    }

    /** The money did not arrive, or it was confirmed by mistake: the bill is open again. */
    public BillResponse refuse(String paymentId, String reason) {
        CurrentSociety society = SocietyPermissions.requireMoney();
        String why = BillingRules.reason(reason);
        BillRow bill = decide(society, paymentId, Set.of("PENDING", "CONFIRMED"), "REFUSED", why, "DUE");
        audit.record("PAYMENT_REFUSED", "BILL", bill.publicId(), bill.unitLabel() + ", "
                + BillingRules.what(bill) + ": " + why);
        billing.tell(society, List.of(bill), b -> "The payment for " + b.unitLabel() + ", "
                + BillingRules.what(b) + ", was not confirmed: " + why + ". The bill is open again.");
        return views.one(society, societyJdbc.current(), bill);
    }

    private BillResponse confirmed(CurrentSociety society, BillRow bill, String action) {
        BillResponse view = views.one(society, societyJdbc.current(), bill);
        audit.record(action, "BILL", bill.publicId(), bill.unitLabel() + ", " + BillingRules.what(bill)
                + ": " + BillingRules.rupees(view.total()) + ", " + view.method()
                + (view.reference() == null ? "" : " " + view.reference()) + ", " + view.receiptNo());
        billing.tell(society, List.of(bill), b -> BillingRules.rupees(view.total()) + " for " + b.unitLabel() + ", "
                + BillingRules.what(b) + ", is confirmed. Receipt " + view.receiptNo() + ".");
        return view;
    }

    private BillResponse part(CurrentSociety society, BillRow bill, int amount) {
        BillResponse view = views.one(society, societyJdbc.current(), bill);
        String text = BillingRules.rupees(amount) + " for " + bill.unitLabel() + ", " + BillingRules.what(bill);
        audit.record("PART_PAYMENT", "BILL", bill.publicId(), text + ". Still due " + BillingRules.rupees(view.total()));
        billing.tell(society, List.of(bill), b -> text + ", arrived. Still due: " + BillingRules.rupees(view.total()) + ".");
        return view;
    }

    /** Every payment of a bill, newest first; the Society Admin can undo a confirmed one. */
    public List<PaymentResponse> payments(String billId) {
        SocietyPermissions.requireMoney();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        BillRow bill = store.bill(db, billId, false).orElseThrow(BillingService::notFound);
        return store.paymentsOf(db, bill.id()).stream().map(p -> new PaymentResponse(p.publicId(), p.amount(), p.penalty(),
                p.part(), p.method(), p.reference(), p.paidOn(), p.status(), p.refuseReason())).toList();
    }

    // ----- receipt -----

    /** The receipt of a paid bill as a PDF, for the unit's residents and the Society Admin. */
    public LinkResponse receipt(String billId) {
        CurrentSociety society = SocietyContext.require();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        BillRow bill = store.bill(db, billId, false).orElseThrow(BillingService::notFound);
        if (!society.hasAnyRole(SocietyRole.SOCIETY_ADMIN, SocietyRole.TREASURER) && !access.myUnitIds(society).contains(bill.unitPublicId())) {
            throw BillingService.notFound();
        }
        BillingService.require(bill, "PAID", "A receipt exists after the payment is confirmed");
        BillResponse view = views.one(society, db, bill);
        return files.link("receipt-" + view.receiptNo() + ".pdf", pdf.receipt(society.name(), view));
    }

    // ----- helpers -----

    /**
     * @param units only a bill of these units (404 otherwise); null for the Society Admin
     * @param amount less than what is due: a part payment; null: everything
     */
    private BillRow enter(CurrentSociety society, String billId, String method, String reference, LocalDate day,
                          String status, Set<String> units, Integer amount) {
        LocalDateTime now = LocalDateTime.now();
        try {
            return societyJdbc.inTransaction(db -> {
                BillRow bill = store.bill(db, billId, true)
                        .filter(b -> units == null || units.contains(b.unitPublicId()) && !"DRAFT".equals(b.status()))
                        .orElseThrow(BillingService::notFound);
                BillingService.require(bill, "DUE", switch (bill.status()) {
                    case "PAID" -> "This bill is already paid";
                    case "CHECK" -> "A payment for this bill already waits for the Society Admin";
                    default -> "This bill is not open";
                });
                int penalty = BillingRules.penalty(bill, day);
                int due = bill.rest() + penalty;
                if (amount != null && (amount < 1 || amount > due)) {
                    throw new IllegalArgumentException("Enter an amount up to " + BillingRules.rupees(due));
                }
                if (amount != null && amount >= bill.rest() && amount < due) {
                    throw new IllegalArgumentException("With the penalty " + BillingRules.rupees(due)
                            + " is due. Enter it all, or remove the penalty first");
                }
                boolean part = amount != null && amount < due;
                store.insertPayment(db, new PaymentRow(0, UUID.randomUUID().toString(), bill.id(),
                        part ? amount : due, part ? 0 : penalty, method, reference, day, status, society.userId(), now, null,
                        part));
                if (part) {
                    store.updateBill(db, bill.id(), "paid_part = paid_part + :part", new MapSqlParameterSource("part", amount));
                    return store.bill(db, billId, false).orElseThrow();
                }
                store.updateBill(db, bill.id(), "status = :s", new MapSqlParameterSource("s",
                        "CONFIRMED".equals(status) ? "PAID" : "CHECK"));
                return store.bill(db, billId, false).orElseThrow();
            });
        } catch (DuplicateKeyException ex) {
            throw BillingService.conflict("This UTR number was already used for a bill");
        }
    }

    private BillRow decide(CurrentSociety society, String paymentId, Set<String> expected, String status, String reason,
                           String billStatus) {
        return societyJdbc.inTransaction(db -> {
            PaymentRow payment = store.payment(db, paymentId).orElseThrow(() ->
                    new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment not found"));
            BillRow bill = store.bill(db, payment.billId(), true).orElseThrow(BillingService::notFound);
            if (payment.part() && !"DUE".equals(bill.status())) {
                throw BillingService.conflict("Undo the last payment of this bill first");
            }
            if (!store.decidePayment(db, payment.id(), expected, status, reason, society.userId(), LocalDateTime.now())) {
                throw BillingService.conflict("This payment has already changed. Refresh and try again");
            }
            if (payment.part()) {
                store.updateBill(db, bill.id(), "paid_part = paid_part - :part",
                        new MapSqlParameterSource("part", payment.amount()));
            } else {
                store.updateBill(db, bill.id(), "status = :s", new MapSqlParameterSource("s", billStatus));
            }
            return store.bill(db, bill.id(), false).orElseThrow();
        });
    }
}
