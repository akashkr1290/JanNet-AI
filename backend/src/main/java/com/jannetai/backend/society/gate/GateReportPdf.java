package com.jannetai.backend.society.gate;

import com.jannetai.backend.society.gate.GateStore.EntryRow;
import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * The daily gate register as a PDF (OpenPDF, like the civic reports): every
 * visitor and vehicle of one Indian calendar day with times in Indian time.
 * Visitors' mobile numbers are left out of the PDF on purpose.
 */
@Component
public class GateReportPdf {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("hh:mm a", Locale.ENGLISH);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEEE, dd MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a", Locale.ENGLISH);

    public byte[] build(String societyName, LocalDate day, List<EntryRow> entries, LocalDateTime generatedAtUtc) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4.rotate(), 28, 28, 32, 28);
        try {
            PdfWriter.getInstance(doc, out);
            doc.open();
            Font title = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 15);
            Font body = FontFactory.getFont(FontFactory.HELVETICA, 9);
            Font muted = FontFactory.getFont(FontFactory.HELVETICA, 8, new Color(100, 110, 120));

            doc.add(new Paragraph(societyName + " - Gate register", title));
            doc.add(new Paragraph(day.format(DAY) + " (Indian time)    Generated " + indian(generatedAtUtc, STAMP), body));
            long visitors = entries.stream().filter(e -> !"RESIDENT".equals(e.kind())).count();
            long vehicles = entries.stream().filter(e -> e.vehiclePlate() != null).count();
            long denied = entries.stream().filter(e -> e.status() == GateStatus.DENIED || e.status() == GateStatus.NO_ANSWER).count();
            long stillInside = entries.stream().filter(e -> e.status() == GateStatus.INSIDE).count();
            doc.add(new Paragraph("Entries: " + entries.size() + "    Visitors: " + visitors + "    Vehicles: " + vehicles
                    + "    Not let in: " + denied + "    Still inside: " + stillInside, body));
            doc.add(new Paragraph(" ", body));

            PdfPTable table = new PdfPTable(new float[]{7, 7, 15, 8, 8, 11, 16, 7, 10});
            table.setWidthPercentage(100);
            table.setHeaderRows(1);
            Font bold = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9);
            for (String h : List.of("No.", "In", "Visitor", "Type", "Flat", "Vehicle", "Let in by", "Out", "Status")) {
                PdfPCell cell = new PdfPCell(new Phrase(h, bold));
                cell.setBackgroundColor(new Color(232, 240, 250));
                cell.setHorizontalAlignment(Element.ALIGN_LEFT);
                table.addCell(cell);
            }
            for (EntryRow e : entries) {
                cell(table, body, GateRules.number(e.id()));
                cell(table, body, e.enteredAt() == null ? "-" : indian(e.enteredAt(), TIME));
                cell(table, body, e.visitorName() + (e.guestCount() > 1 ? " (+" + (e.guestCount() - 1) + ")" : "")
                        + (e.company() == null ? "" : ", " + e.company()));
                cell(table, body, kind(e.kind()));
                cell(table, body, e.unitLabel() == null ? "-" : e.unitLabel());
                cell(table, body, e.vehiclePlate() == null ? "-" : GateRules.displayPlate(e.vehiclePlate()));
                cell(table, body, letInBy(e));
                cell(table, body, e.exitedAt() == null ? "-" : indian(e.exitedAt(), TIME));
                cell(table, body, status(e.status()));
            }
            if (entries.isEmpty()) {
                PdfPCell none = new PdfPCell(new Phrase("No entries on this day.", body));
                none.setColspan(9);
                table.addCell(none);
            }
            doc.add(table);
            doc.add(new Paragraph("Logged by the guard on duty in NagrikConnect Society. Visitors' mobile numbers are not printed. "
                    + "Rows are kept for the society's retention period and then deleted.", muted));
            doc.close();
        } catch (Exception e) {
            if (doc.isOpen()) {
                doc.close();
            }
            throw new IllegalStateException("Could not make the gate register PDF: " + e.getMessage(), e);
        }
        return out.toByteArray();
    }

    private static void cell(PdfPTable table, Font font, String text) {
        table.addCell(new PdfPCell(new Phrase(text, font)));
    }

    static String indian(LocalDateTime utc, DateTimeFormatter format) {
        return utc.atOffset(ZoneOffset.UTC).atZoneSameInstant(GateRules.ZONE).format(format);
    }

    static String kind(String kind) {
        return switch (kind) {
            case "GUEST" -> "Guest";
            case "DELIVERY" -> "Delivery";
            case "CAB" -> "Cab";
            case "SERVICE" -> "Service";
            case "RESIDENT" -> "Resident";
            default -> kind;
        };
    }

    static String letInBy(EntryRow e) {
        if (e.approvedVia() == null) {
            return e.decidedByName() == null ? "-" : "Answered by " + e.decidedByName();
        }
        return switch (e.approvedVia()) {
            case "RESIDENT" -> "Flat: " + (e.decidedByName() == null ? "-" : e.decidedByName());
            case "PASS" -> "Code from " + (e.decidedByName() == null ? "flat" : e.decidedByName());
            case "OWN_VEHICLE" -> "Resident vehicle";
            case "CALL" -> "Guard after call" + (e.guardNote() == null ? "" : ": " + e.guardNote());
            default -> e.approvedVia();
        };
    }

    static String status(GateStatus status) {
        return switch (status) {
            case WAITING -> "Waiting";
            case INSIDE -> "Inside";
            case LEFT -> "Left";
            case DENIED -> "Not let in";
            case NO_ANSWER -> "No answer";
            case PARCEL_AT_GATE -> "Parcel at gate";
            case PARCEL_COLLECTED -> "Parcel collected";
        };
    }
}
