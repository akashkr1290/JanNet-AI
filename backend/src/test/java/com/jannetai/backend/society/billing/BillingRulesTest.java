package com.jannetai.backend.society.billing;

import com.jannetai.backend.society.billing.BillingStore.PenaltyRule;
import com.jannetai.backend.society.billing.dto.BillingDtos.BillResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.ExpenseResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.IncomeResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.LedgerResponse;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BillingRulesTest {

    private static final LocalDate DUE = LocalDate.of(2026, 12, 10);
    private static final PenaltyRule FIXED = new PenaltyRule("FIXED", 50, BigDecimal.ZERO, 5);
    private static final PenaltyRule PERCENT = new PenaltyRule("PERCENT", 0, new BigDecimal("1.75"), 0);

    private static int penalty(PenaltyRule rule, int year, int month, int day) {
        return BillingRules.penalty(2500, DUE, rule, false, LocalDate.of(year, month, day));
    }

    @Test
    void aFixedPenaltyStartsAfterTheExtraDaysAndCountsEveryStartedMonth() {
        assertThat(penalty(FIXED, 2026, 12, 10)).isZero();
        assertThat(penalty(FIXED, 2026, 12, 15)).isZero();
        assertThat(penalty(FIXED, 2026, 12, 16)).isEqualTo(50);
        assertThat(penalty(FIXED, 2027, 1, 15)).isEqualTo(50);
        assertThat(penalty(FIXED, 2027, 1, 16)).isEqualTo(100);
    }

    @Test
    void aPercentPenaltyIsRoundedToARupeeAndNeverAboveTheBill() {
        assertThat(penalty(PERCENT, 2026, 12, 11)).isEqualTo(44); // 1.75% of 2500 = 43.75
        assertThat(penalty(PERCENT, 2027, 1, 11)).isEqualTo(88);  // 87.50
        assertThat(penalty(PERCENT, 2040, 1, 1)).isEqualTo(2500);
    }

    @Test
    void noPenaltyWithoutARuleOrWhenItWasRemoved() {
        LocalDate late = DUE.plusYears(1);
        assertThat(BillingRules.penalty(2500, DUE, new PenaltyRule("NONE", 50, BigDecimal.ONE, 0), false, late)).isZero();
        assertThat(BillingRules.penalty(2500, DUE, FIXED, true, late)).isZero();
    }

    @Test
    void monthsAndDays() {
        LocalDate today = LocalDate.of(2026, 12, 26);
        assertThat(BillingRules.billMonth("2027-01", today)).isEqualTo(YearMonth.of(2027, 1));
        for (String wrong : new String[]{null, "", "2026-13", "12-2026", "2027-02", "2025-11", "2026-1"}) {
            assertThatThrownBy(() -> BillingRules.billMonth(wrong, today)).as("%s", wrong)
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(BillingRules.defaultDueOn(YearMonth.of(2027, 1), 10, today)).isEqualTo(LocalDate.of(2027, 1, 10));
        assertThat(BillingRules.defaultDueOn(YearMonth.of(2026, 12), 10, today)).isEqualTo(LocalDate.of(2027, 1, 5));
        assertThat(BillingRules.paidOn(null, today)).isEqualTo(today);
        assertThatThrownBy(() -> BillingRules.paidOn(today.plusDays(1), today)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> BillingRules.paidOn(today.minusDays(91), today)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void upiNumbersAndLinks() {
        assertThat(BillingRules.cleanUtr(" 6123 4567 8901 ")).isEqualTo("612345678901");
        for (String wrong : new String[]{null, "61234567890", "6123456789012", "61234567890A"}) {
            assertThatThrownBy(() -> BillingRules.cleanUtr(wrong)).hasMessageContaining("12 digits");
        }
        assertThat(BillingRules.cleanUpiId(" greenpark@sbi ")).isEqualTo("greenpark@sbi");
        assertThat(BillingRules.cleanUpiId(" ")).isNull();
        for (String wrong : new String[]{"greenpark", "a@b", "green park@sbi", "x@y&am=1", "me@mail.com"}) {
            assertThatThrownBy(() -> BillingRules.cleanUpiId(wrong)).as(wrong).hasMessageContaining("UPI ID");
        }
        assertThat(BillingRules.upiLink("greenpark@sbi", "Green Park & Co", 2550, "A-103 December 2026")).isEqualTo(
                "upi://pay?pa=greenpark%40sbi&pn=Green%20Park%20%26%20Co&am=2550.00&cu=INR&tn=A-103%20December%202026");
    }

    @Test
    void rupeesAreGroupedTheIndianWay() {
        assertThat(BillingRules.rupees(0)).isEqualTo("Rs 0");
        assertThat(BillingRules.rupees(950)).isEqualTo("Rs 950");
        assertThat(BillingRules.rupees(2550)).isEqualTo("Rs 2,550");
        assertThat(BillingRules.rupees(230000)).isEqualTo("Rs 2,30,000");
        assertThat(BillingRules.rupees(12345678)).isEqualTo("Rs 1,23,45,678");
        assertThat(BillingRules.rupees(-1200)).isEqualTo("- Rs 1,200");
        assertThat(BillingRules.receiptNo(42)).isEqualTo("R-000042");
    }

    @Test
    void receiptAndLedgerArePdfs() {
        BillResponse paid = new BillResponse("b", "2026-12", "A-103", 2500, 50, 2550, "PAID", false, DUE, null, null,
                "p", "UPI", "612345678901", DUE.plusDays(8), "R-000042", null, null, null, 0);
        LedgerResponse ledger = new LedgerResponse("2026-12", 230000, 92, 92, 120, 142000, 88000,
                List.of(new ExpenseResponse("e", "Security staff", 72000, DUE, true, "SECURITY", false, false)), 220000,
                List.of(new IncomeResponse("i", "Booking: Community hall", 10000, DUE, true)));
        BillingPdf pdf = new BillingPdf();
        for (byte[] file : List.of(pdf.receipt("Green Park", paid), pdf.ledger("Green Park", ledger))) {
            assertThat(new String(file, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
            assertThat(file.length).isGreaterThan(900);
        }
    }

    @Test
    void aDownloadLinkOpensOnlyItsFile() {
        BillingFiles files = new BillingFiles();
        String url = files.link("receipt.pdf", new byte[]{1}).url();
        assertThat(url).matches("/api/v1/public/society-files/[A-Za-z0-9_-]{43}");
        String token = url.substring(url.lastIndexOf('/') + 1);
        assertThat(files.find(token).orElseThrow().name()).isEqualTo("receipt.pdf");
        assertThat(files.find("A".repeat(43))).isEmpty();
    }

    @Test
    void aNameThePdfFontCannotPrintIsReplaced() {
        assertThat(BillingPdf.printable("Lift service", "Expense")).isEqualTo("Lift service");
        assertThat(BillingPdf.printable("\u0932\u093f\u092b\u094d\u091f", "Expense")).isEqualTo("Expense");
    }
}
