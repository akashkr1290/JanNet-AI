package com.jannetai.backend.society.billing;

import com.jannetai.backend.society.billing.dto.BillingDtos.BillResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.ExpenseResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.IncomeResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.LedgerResponse;
import com.jannetai.backend.society.office.dto.OfficeDtos.MonthReport;
import com.jannetai.backend.society.office.dto.OfficeDtos.Named;
import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.ByteArrayOutputStream;

/** Receipt of one bill and the ledger of one month as PDFs (OpenPDF, like the gate register). */
@Component
public class BillingPdf {

    private static final Font TITLE = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16);
    private static final Font BODY = FontFactory.getFont(FontFactory.HELVETICA, 11);
    private static final Font BOLD = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 11);
    private static final Font MUTED = FontFactory.getFont(FontFactory.HELVETICA, 9, new Color(100, 110, 120));

    public byte[] receipt(String societyName, BillResponse b) {
        return build(PageSize.A5, doc -> {
            doc.add(new Paragraph(printable(societyName, "Society"), TITLE));
            doc.add(new Paragraph("Receipt " + b.receiptNo(), BODY));
            doc.add(new Paragraph(" ", BODY));
            PdfPTable table = table();
            row(table, "Unit", printable(b.unitLabel(), "(name in the app)"), BODY);
            row(table, b.title() == null ? "Maintenance, " + BillingRules.monthName(b.period())
                    : printable(b.title(), "Extra charge (name in the app)"), BillingRules.rupees(b.amount()), BODY);
            if (b.penalty() > 0) {
                row(table, "Late penalty", BillingRules.rupees(b.penalty()), BODY);
            }
            row(table, "Paid", BillingRules.rupees(b.total()), BOLD);
            if (b.paidPart() > 0) {
                row(table, "Of this earlier, in parts", BillingRules.rupees(b.paidPart()), BODY);
            }
            row(table, "Paid on", BillingRules.day(b.paidOn()), BODY);
            row(table, "Paid by", method(b.method()) + (b.reference() == null ? "" : ", " + printable(b.reference(), "(note in the app)")), BODY);
            doc.add(table);
            doc.add(new Paragraph("Confirmed by the Society Admin in MyNivjan. The money went straight to the "
                    + "society; MyNivjan did not receive it.", MUTED));
        });
    }

    public byte[] ledger(String societyName, LedgerResponse l) {
        return build(PageSize.A4, doc -> {
            doc.add(new Paragraph(printable(societyName, "Our society") + " - Society ledger", TITLE));
            doc.add(new Paragraph(BillingRules.monthName(l.period()), BODY));
            doc.add(new Paragraph(" ", BODY));
            PdfPTable table = table();
            row(table, "Received for bills, " + l.payments() + (l.payments() == 1 ? " payment" : " payments"),
                    "+ " + BillingRules.rupees(l.fromBills()), BODY);
            for (IncomeResponse i : l.otherIncome()) {
                row(table, printable(i.title(), "Income (name in the app)") + ", " + BillingRules.day(i.receivedOn()),
                        "+ " + BillingRules.rupees(i.amount()), BODY);
            }
            for (ExpenseResponse e : l.expenses()) {
                row(table, printable(e.title(), "Expense (name in the app)") + ", " + BillingRules.day(e.spentOn()) + (e.billAdded() ? " (bill added)" : ""),
                        "- " + BillingRules.rupees(e.amount()), BODY);
            }
            row(table, "Money in", BillingRules.rupees(l.moneyIn()), BOLD);
            row(table, "Money out", BillingRules.rupees(l.moneyOut()), BOLD);
            row(table, "Left this month", BillingRules.rupees(l.left()), BOLD);
            doc.add(table);
            doc.add(new Paragraph("Bills of this month: " + l.billsPaid() + " of " + l.billsSent() + " paid.", BODY));
            doc.add(new Paragraph("Entered by the Society Admin in MyNivjan. It does not show which unit has not "
                    + "paid.", MUTED));
        });
    }

    /** The month in numbers for the admin team; no names of flats or people. */
    public byte[] month(String societyName, MonthReport r) {
        return build(PageSize.A4, doc -> {
            doc.add(new Paragraph(printable(societyName, "Our society") + " - Month report", TITLE));
            doc.add(new Paragraph(BillingRules.monthName(r.period()), BODY));
            doc.add(new Paragraph(" ", BODY));
            PdfPTable money = table();
            row(money, "Money in", BillingRules.rupees(r.moneyIn()), BODY);
            row(money, "Money out", BillingRules.rupees(r.moneyOut()), BODY);
            row(money, "Left this month", BillingRules.rupees(r.left()), BOLD);
            row(money, "Left the month before", BillingRules.rupees(r.leftBefore()), BODY);
            row(money, "Bills of this month paid", r.billsPaid() + " of " + r.billsSent(), BODY);
            row(money, "Repairs fixed", String.valueOf(r.repairsFixed()), BODY);
            row(money, "Repairs still open", String.valueOf(r.repairsOpen()), BODY);
            if (r.averageHours() != null) {
                row(money, "From report to fixed, on average", r.averageHours() + " hours", BODY);
            }
            for (Named kind : r.repairKinds()) {
                row(money, "Repairs: " + printable(kind.name(), "(name in the app)"), String.valueOf(kind.count()), BODY);
            }
            row(money, "Visitors", String.valueOf(r.visitors()), BODY);
            row(money, "Deliveries", String.valueOf(r.deliveries()), BODY);
            row(money, "Guard rounds with all points", r.roundsComplete() + " of " + r.rounds(), BODY);
            doc.add(money);
            doc.add(new Paragraph("Made by MyNivjan from what the society entered.", MUTED));
        });
    }

    private interface Content {
        void write(Document doc) throws Exception;
    }

    private static byte[] build(Rectangle size, Content content) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(size, 32, 32, 36, 32);
        try {
            PdfWriter.getInstance(doc, out);
            doc.open();
            content.write(doc);
            doc.close();
        } catch (Exception e) {
            throw new IllegalStateException("Could not make the PDF: " + e.getMessage(), e);
        }
        return out.toByteArray();
    }

    private static PdfPTable table() {
        PdfPTable table = new PdfPTable(new float[]{65, 35});
        table.setWidthPercentage(100);
        table.setSpacingAfter(10);
        return table;
    }

    private static void row(PdfPTable table, String left, String right, Font font) {
        PdfPCell a = new PdfPCell(new Phrase(left, font));
        PdfPCell b = new PdfPCell(new Phrase(right, font));
        b.setHorizontalAlignment(Element.ALIGN_RIGHT);
        for (PdfPCell cell : new PdfPCell[]{a, b}) {
            cell.setPadding(6);
            cell.setBorder(Rectangle.BOTTOM);
            cell.setBorderColor(new Color(211, 215, 222));
            table.addCell(cell);
        }
    }

    /** The PDF font has only Latin letters: a Hindi or Tamil name would print as nothing, so say where to read it. */
    static String printable(String text, String otherwise) {
        return text.chars().allMatch(c -> c < 0x100) ? text : otherwise;
    }

    private static String method(String method) {
        return switch (method) {
            case "CASH" -> "Cash";
            case "CHEQUE" -> "Cheque";
            case "BANK" -> "Bank transfer";
            default -> "UPI";
        };
    }
}
