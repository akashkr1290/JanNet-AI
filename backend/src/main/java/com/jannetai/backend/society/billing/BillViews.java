package com.jannetai.backend.society.billing;

import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.billing.BillingStore.BillRow;
import com.jannetai.backend.society.billing.BillingStore.PaymentRow;
import com.jannetai.backend.society.billing.dto.BillingDtos.BillResponse;
import com.jannetai.backend.society.entity.SocietyRole;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Bills the way a person may see them. */
@Component
public class BillViews {

    private final BillingStore store;

    public BillViews(BillingStore store) {
        this.store = store;
    }

    List<BillResponse> of(CurrentSociety viewer, NamedParameterJdbcTemplate db, List<BillRow> bills) {
        Map<Long, PaymentRow> payments = store.newestPayments(db, bills.stream().map(BillRow::id).toList());
        LocalDate today = BillingRules.today();
        return bills.stream().map(b -> of(viewer, b, payments.get(b.id()), today)).toList();
    }

    BillResponse one(CurrentSociety viewer, NamedParameterJdbcTemplate db, BillRow bill) {
        return of(viewer, db, List.of(bill)).get(0);
    }

    static BillResponse of(CurrentSociety viewer, BillRow b, PaymentRow newest, LocalDate today) {
        boolean refused = newest != null && "REFUSED".equals(newest.status());
        PaymentRow p = refused || !("CHECK".equals(b.status()) || "PAID".equals(b.status())) ? null : newest;
        int penalty = p != null ? p.penalty() : "DUE".equals(b.status()) ? BillingRules.penalty(b, today) : 0;
        boolean maySeeReference = p != null && (viewer.hasAnyRole(SocietyRole.SOCIETY_ADMIN, SocietyRole.TREASURER)
                || p.enteredByUserId() == viewer.userId());
        int total = ("PAID".equals(b.status()) ? b.amount() : b.rest()) + penalty;
        return new BillResponse(b.publicId(), b.period(), b.unitLabel(), b.amount(), penalty, total,
                b.status(), BillingRules.late(b, today), b.dueOn(), b.penaltyRemovedWhy(), b.cancelReason(),
                p == null ? null : p.publicId(), p == null ? null : p.method(), maySeeReference ? p.reference() : null,
                p == null ? null : p.paidOn(), "PAID".equals(b.status()) && p != null ? BillingRules.receiptNo(p.id()) : null,
                refused && "DUE".equals(b.status()) ? newest.refuseReason() : null, b.remindedAt(), b.title(), b.paidPart());
    }
}
