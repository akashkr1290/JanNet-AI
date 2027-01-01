package com.jannetai.backend.society.office;

import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.SocietyPermissions;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.billing.BillingFiles;
import com.jannetai.backend.society.billing.BillingPdf;
import com.jannetai.backend.society.billing.LedgerService;
import com.jannetai.backend.society.billing.dto.BillingDtos.LedgerResponse;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.GateRules;
import com.jannetai.backend.society.office.dto.OfficeDtos.LinkResponse;
import com.jannetai.backend.society.office.dto.OfficeDtos.MonthReport;
import com.jannetai.backend.society.office.dto.OfficeDtos.Named;
import com.jannetai.backend.society.staffpay.StaffPayService;
import com.jannetai.backend.society.staffpay.dto.StaffPayDtos.StaffMember;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.sql.ResultSetMetaData;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The month in numbers for the admin team, as a page and a PDF, and tables (CSV, opens in Excel) for the accountant.
 * Tables with names of flats are for the Society Admin and the Treasurer; the attendance is for the Society Admin.
 */
@Service
public class ReportService {

    private final SocietyJdbc societyJdbc;
    private final LedgerService ledger;
    private final StaffPayService staff;
    private final BillingPdf pdf;
    private final BillingFiles files;
    private final SocietyAudit audit;

    public ReportService(SocietyJdbc societyJdbc, LedgerService ledger, StaffPayService staff, BillingPdf pdf,
                         BillingFiles files, SocietyAudit audit) {
        this.societyJdbc = societyJdbc;
        this.ledger = ledger;
        this.staff = staff;
        this.pdf = pdf;
        this.files = files;
        this.audit = audit;
    }

    public MonthReport month(String period) {
        CurrentSociety society = SocietyPermissions.requireTeam();
        YearMonth month = monthOf(period);
        LedgerResponse money = ledger.ledger(month.toString());
        long before = ledger.ledger(month.minusMonths(1).toString()).left();
        MapSqlParameterSource p = new MapSqlParameterSource("from", utc(month.atDay(1)))
                .addValue("to", utc(month.plusMonths(1).atDay(1)));
        var db = societyJdbc.current();
        Map<String, Object> n = db.queryForMap("SELECT "
                + "(SELECT COUNT(*) FROM complaints WHERE resolved_at >= :from AND resolved_at < :to "
                + "AND status IN ('RESOLVED', 'CLOSED')) AS fixed, "
                + "(SELECT COUNT(*) FROM complaints WHERE status IN ('NEEDS_CATEGORY', 'OPEN', 'ASSIGNED', 'IN_PROGRESS') "
                + "AND created_at < :to) AS still_open, "
                + "(SELECT ROUND(AVG(TIMESTAMPDIFF(MINUTE, created_at, resolved_at)) / 60) FROM complaints "
                + "WHERE resolved_at >= :from AND resolved_at < :to AND status IN ('RESOLVED', 'CLOSED')) AS hours, "
                + "(SELECT COUNT(DISTINCT COALESCE(visit_id, public_id)) FROM gate_entries WHERE entered_at >= :from "
                + "AND entered_at < :to AND kind NOT IN ('RESIDENT', 'DELIVERY')) AS visitors, "
                + "(SELECT COUNT(DISTINCT COALESCE(visit_id, public_id)) FROM gate_entries WHERE entered_at >= :from "
                + "AND entered_at < :to AND kind = 'DELIVERY') AS deliveries, "
                + "(SELECT COUNT(*) FROM guard_rounds WHERE started_at >= :from AND started_at < :to) AS rounds, "
                + "(SELECT COUNT(*) FROM guard_rounds r WHERE r.started_at >= :from AND r.started_at < :to AND r.points_total <= "
                + "(SELECT COUNT(*) FROM round_scans s WHERE s.round_id = r.round_id)) AS complete", p);
        List<Named> kinds = db.query("SELECT c.name, COUNT(*) AS n FROM complaints x JOIN helpdesk_categories c "
                        + "ON c.code = x.category_code WHERE x.created_at >= :from AND x.created_at < :to "
                        + "AND x.status <> 'CANCELLED' GROUP BY c.name ORDER BY n DESC, c.name LIMIT 3", p,
                (rs, i) -> new Named(rs.getString(1), rs.getInt(2)));
        return new MonthReport(month.toString(), money.moneyIn(), money.moneyOut(), money.left(), before, money.billsPaid(),
                money.billsSent(), count(n, "fixed"), count(n, "still_open"),
                n.get("hours") == null ? null : ((Number) n.get("hours")).intValue(), kinds, count(n, "visitors"),
                count(n, "deliveries"), count(n, "rounds"), count(n, "complete"),
                society.hasAnyRole(SocietyRole.SOCIETY_ADMIN, SocietyRole.TREASURER), society.hasRole(SocietyRole.SOCIETY_ADMIN));
    }

    /** kind: REPORT (PDF), BILLS, PAYMENTS, EXPENSES or ATTENDANCE (CSV). */
    public LinkResponse download(String kind, String period) {
        YearMonth month = monthOf(period);
        MapSqlParameterSource p = new MapSqlParameterSource("period", month.toString()).addValue("from", month.atDay(1))
                .addValue("to", month.atEndOfMonth());
        String name = kind == null ? "" : kind;
        if ("REPORT".equals(name)) {
            MonthReport report = month(period);
            return link("month-report-" + month + ".pdf", pdf.month(SocietyPermissions.requireTeam().name(), report));
        }
        CurrentSociety society = "ATTENDANCE".equals(name) ? SocietyPermissions.requireAdmin() : SocietyPermissions.requireMoney();
        String csv = switch (name) {
            case "BILLS" -> table("SELECT unit_label AS Flat, COALESCE(title, 'Maintenance') AS Bill, period AS Month, "
                    + "amount AS Amount, paid_part AS 'Paid in parts', status AS Status, due_on AS 'Pay by' FROM bills "
                    + "WHERE period = :period AND status <> 'DRAFT' ORDER BY unit_label, bill_id", p);
            case "PAYMENTS" -> table("SELECT x.paid_on AS 'Paid on', b.unit_label AS Flat, COALESCE(b.title, 'Maintenance') AS Bill, "
                    + "b.period AS Month, x.amount AS Amount, x.penalty AS 'Of this penalty', x.method AS Method, "
                    + "x.reference AS Reference FROM bill_payments x JOIN bills b ON b.bill_id = x.bill_id "
                    + "WHERE x.status = 'CONFIRMED' AND x.paid_on BETWEEN :from AND :to ORDER BY x.paid_on, x.payment_id", p);
            case "EXPENSES" -> table("SELECT day AS Day, kind AS Kind, title AS Title, money_in AS 'Money in', money_out AS "
                    + "'Money out' FROM (SELECT spent_on AS day, category AS kind, title, NULL AS money_in, amount AS money_out "
                    + "FROM society_expenses WHERE removed_at IS NULL AND spent_on BETWEEN :from AND :to UNION ALL "
                    + "SELECT received_on, 'INCOME', title, amount, NULL FROM society_income WHERE removed_at IS NULL "
                    + "AND received_on BETWEEN :from AND :to) x ORDER BY day, title", p);
            case "ATTENDANCE" -> attendance(month);
            default -> throw new IllegalArgumentException("Unknown report");
        };
        audit.record("REPORT_DOWNLOADED", "SOCIETY", society.publicId(), name.toLowerCase() + " " + month);
        // The mark at the start tells Excel that names in Hindi or Tamil are UTF-8.
        return link(name.toLowerCase() + "-" + month + ".csv", ("\uFEFF" + csv).getBytes(StandardCharsets.UTF_8));
    }

    private String attendance(YearMonth month) {
        StringBuilder out = new StringBuilder(line("Name", "Role", "Days on duty", "On these days", "Pay of a month",
                "Working days", "Days paid", "Salary", "Paid on"));
        for (StaffMember s : staff.month(month.toString()).staff()) {
            out.append(line(s.name(), s.role(), s.workedDays().size(),
                    s.workedDays().stream().map(String::valueOf).collect(Collectors.joining(" ")), s.monthlyPay(), s.baseDays(),
                    s.days(), s.amount(), s.paidOn()));
        }
        return out.toString();
    }

    private String table(String sql, MapSqlParameterSource p) {
        return societyJdbc.current().query(sql, p, rs -> {
            ResultSetMetaData meta = rs.getMetaData();
            Object[] cells = new Object[meta.getColumnCount()];
            for (int i = 0; i < cells.length; i++) {
                cells[i] = meta.getColumnLabel(i + 1);
            }
            StringBuilder out = new StringBuilder(line(cells));
            while (rs.next()) {
                for (int i = 0; i < cells.length; i++) {
                    cells[i] = rs.getObject(i + 1);
                }
                out.append(line(cells));
            }
            return out.toString();
        });
    }

    /** A text that starts like a formula gets a mark, so Excel never runs something a resident typed. */
    static String line(Object... cells) {
        return Arrays.stream(cells).map(c -> {
            String text = c == null ? "" : c.toString();
            if (!(c instanceof Number) && !text.isEmpty() && "=+-@\t\r".indexOf(text.charAt(0)) >= 0) {
                text = "'" + text;
            }
            return "\"" + text.replace("\"", "\"\"") + "\"";
        }).collect(Collectors.joining(",")) + "\r\n";
    }

    private LinkResponse link(String name, byte[] bytes) {
        return new LinkResponse(files.link(name, bytes).url());
    }

    private static YearMonth monthOf(String period) {
        YearMonth now = YearMonth.from(GateRules.indianDate(LocalDateTime.now()));
        try {
            YearMonth month = period == null ? now : YearMonth.parse(period);
            if (!month.isAfter(now) && !month.isBefore(now.minusMonths(36))) {
                return month;
            }
        } catch (DateTimeException ex) {
            // answered below
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose this month or an earlier one");
    }

    private static int count(Map<String, Object> row, String column) {
        return ((Number) row.get(column)).intValue();
    }

    private static LocalDateTime utc(LocalDate indianDay) {
        return indianDay.atStartOfDay(GateRules.ZONE).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
    }
}
