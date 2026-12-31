package com.jannetai.backend.society.billing;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** SQL for bills, payments and expenses (society migrations V7 and V12). */
@Component
public class BillingStore {

    /** kind: NONE, FIXED (rupees per started month) or PERCENT (of the bill, per started month). */
    public record PenaltyRule(String kind, int amount, BigDecimal percent, int graceDays) {
    }

    public record SettingsRow(boolean autoCreate, int createDay, int payByDay, int unitAmount, PenaltyRule rule,
                              String upiId, String lastAutoPeriod) {
    }

    /** title: null for the maintenance bill of the month. paidPart: confirmed part payments of an open bill. */
    public record BillRow(long id, String publicId, String period, String unitPublicId, String unitLabel, int amount,
                          String status, LocalDate dueOn, PenaltyRule rule, String penaltyRemovedWhy,
                          String cancelReason, LocalDateTime remindedAt, String title, int paidPart) {
        /** What is left without penalty. */
        public int rest() {
            return amount - paidPart;
        }
    }

    /** amount includes the penalty. part: only a part of the bill, the rest stays due. */
    public record PaymentRow(long id, String publicId, long billId, int amount, int penalty, String method,
                             String reference, LocalDate paidOn, String status, long enteredByUserId,
                             LocalDateTime enteredAt, String refuseReason, boolean part) {
    }

    /** source: MANUAL, SALARY or BOOKING. */
    public record ExpenseRow(String publicId, String title, int amount, LocalDate spentOn, String photoKey,
                             String category, String source) {
    }

    private static final RowMapper<BillRow> BILL = (rs, i) -> new BillRow(rs.getLong("bill_id"),
            rs.getString("public_id"), rs.getString("period"), rs.getString("unit_public_id"),
            rs.getString("unit_label"), rs.getInt("amount"), rs.getString("status"), date(rs, "due_on"), rule(rs),
            rs.getString("penalty_removed_why"), rs.getString("cancel_reason"), ts(rs, "reminded_at"),
            rs.getString("title"), rs.getInt("paid_part"));
    private static final String BILL_SELECT = "SELECT bill_id, public_id, period, unit_public_id, unit_label, amount, "
            + "status, due_on, penalty_kind, penalty_amount, penalty_percent, grace_days, penalty_removed_why, "
            + "cancel_reason, reminded_at, title, paid_part FROM bills ";

    private static final RowMapper<PaymentRow> PAYMENT = (rs, i) -> new PaymentRow(rs.getLong("payment_id"),
            rs.getString("public_id"), rs.getLong("bill_id"), rs.getInt("amount"), rs.getInt("penalty"),
            rs.getString("method"), rs.getString("reference"), date(rs, "paid_on"), rs.getString("status"),
            rs.getLong("entered_by_user_id"), ts(rs, "entered_at"), rs.getString("refuse_reason"),
            rs.getBoolean("is_part"));
    private static final String PAYMENT_SELECT = "SELECT payment_id, public_id, bill_id, amount, penalty, method, "
            + "reference, paid_on, status, entered_by_user_id, entered_at, refuse_reason, is_part FROM bill_payments ";

    // ----- settings -----

    /** @param lock true inside a transaction that makes bills or changes the settings: one at a time */
    public SettingsRow settings(NamedParameterJdbcTemplate db, boolean lock) {
        return db.queryForObject("SELECT auto_create, create_day, pay_by_day, unit_amount, penalty_kind, penalty_amount, "
                        + "penalty_percent, grace_days, upi_id, last_auto_period FROM billing_settings "
                        + "WHERE settings_id = 1" + (lock ? " FOR UPDATE" : ""), Map.of(),
                (rs, i) -> new SettingsRow(rs.getBoolean("auto_create"), rs.getInt("create_day"),
                        rs.getInt("pay_by_day"), rs.getInt("unit_amount"), rule(rs), rs.getString("upi_id"),
                        rs.getString("last_auto_period")));
    }

    public void saveSettings(NamedParameterJdbcTemplate db, SettingsRow s, long userId) {
        db.update("UPDATE billing_settings SET auto_create = :auto, create_day = :create, pay_by_day = :pay, "
                        + "unit_amount = :amount, penalty_kind = :kind, penalty_amount = :pa, penalty_percent = :pp, "
                        + "grace_days = :grace, upi_id = :upi, updated_by_user_id = :user WHERE settings_id = 1",
                penaltyParams(s.rule()).addValue("auto", s.autoCreate()).addValue("create", s.createDay())
                        .addValue("pay", s.payByDay()).addValue("amount", s.unitAmount()).addValue("upi", s.upiId())
                        .addValue("user", userId));
    }

    public void autoCreated(NamedParameterJdbcTemplate db, String period) {
        db.update("UPDATE billing_settings SET last_auto_period = :p WHERE settings_id = 1", Map.of("p", period));
    }

    public void setUnitAmount(NamedParameterJdbcTemplate db, String unitPublicId, int amount) {
        db.update("INSERT INTO billing_unit_amounts (unit_public_id, amount) VALUES (:u, :a) "
                        + "ON DUPLICATE KEY UPDATE amount = VALUES(amount)",
                new MapSqlParameterSource("u", unitPublicId).addValue("a", amount));
    }

    // ----- bills -----

    /** A draft for every active unit that has no bill of this month yet; returns how many were made. */
    public int createDrafts(NamedParameterJdbcTemplate db, String period) {
        MapSqlParameterSource params = new MapSqlParameterSource("p", period);
        List<SqlParameterSource> rows = db.query("SELECT u.public_id, u.label, COALESCE(a.amount, s.unit_amount) AS amount "
                        + "FROM units u JOIN billing_settings s ON s.settings_id = 1 "
                        + "LEFT JOIN billing_unit_amounts a ON a.unit_public_id = u.public_id "
                        + "WHERE u.is_active = TRUE AND COALESCE(a.amount, s.unit_amount) > 0 AND NOT EXISTS "
                        + "(SELECT 1 FROM bills b WHERE b.unit_public_id = u.public_id AND b.period = :p "
                        + "AND b.title IS NULL AND b.status <> 'CANCELLED')", params,
                (rs, i) -> new MapSqlParameterSource("id", UUID.randomUUID().toString()).addValue("p", period)
                        .addValue("unit", rs.getString("public_id")).addValue("label", rs.getString("label"))
                        .addValue("amount", rs.getInt("amount")));
        db.batchUpdate("INSERT INTO bills (public_id, period, unit_public_id, unit_label, amount) "
                + "VALUES (:id, :p, :unit, :label, :amount)", rows.toArray(SqlParameterSource[]::new));
        return rows.size();
    }

    /** An extra charge for these flats (null = every active one), sent at once; returns the ids of the new bills. */
    public List<String> createExtra(NamedParameterJdbcTemplate db, String period, String title, int amount,
                                    LocalDate dueOn, Collection<String> unitPublicIds, LocalDateTime now) {
        List<String> ids = new ArrayList<>();
        List<SqlParameterSource> rows = db.query("SELECT u.public_id, u.label FROM units u WHERE u.is_active = TRUE "
                        + (unitPublicIds == null ? "" : "AND u.public_id IN (:units) ") + "AND NOT EXISTS (SELECT 1 FROM bills b "
                        + "WHERE b.unit_public_id = u.public_id AND b.period = :p AND LOWER(b.title) = LOWER(:title) "
                        + "AND b.status <> 'CANCELLED')",
                new MapSqlParameterSource("p", period).addValue("title", title).addValue("units", unitPublicIds),
                (rs, i) -> {
                    String id = UUID.randomUUID().toString();
                    ids.add(id);
                    return new MapSqlParameterSource("id", id).addValue("p", period).addValue("title", title)
                            .addValue("unit", rs.getString("public_id")).addValue("label", rs.getString("label"))
                            .addValue("amount", amount).addValue("due", dueOn).addValue("now", now);
                });
        db.batchUpdate("INSERT INTO bills (public_id, period, title, unit_public_id, unit_label, amount, status, due_on, "
                + "sent_at) VALUES (:id, :p, :title, :unit, :label, :amount, 'DUE', :due, :now)",
                rows.toArray(SqlParameterSource[]::new));
        return ids;
    }

    /** Every sent and unpaid bill (without those whose payment waits), oldest first; unit null = of all flats. */
    public List<BillRow> open(NamedParameterJdbcTemplate db, String unitPublicId, boolean lock) {
        return db.query(BILL_SELECT + "WHERE status = 'DUE' " + (unitPublicId == null ? "" : "AND unit_public_id = :unit ")
                + "ORDER BY due_on, bill_id" + (lock ? " FOR UPDATE" : ""), new MapSqlParameterSource("unit", unitPublicId), BILL);
    }

    public int deleteDrafts(NamedParameterJdbcTemplate db, String period) {
        return db.update("DELETE FROM bills WHERE period = :p AND status = 'DRAFT'", Map.of("p", period));
    }

    /** Drafts of the month become bills with a pay-by day and today's penalty rule. */
    public int sendDrafts(NamedParameterJdbcTemplate db, String period, LocalDate dueOn, PenaltyRule rule,
                          LocalDateTime now) {
        return db.update("UPDATE bills SET status = 'DUE', due_on = :due, penalty_kind = :kind, penalty_amount = :pa, "
                        + "penalty_percent = :pp, grace_days = :grace, sent_at = :now "
                        + "WHERE period = :p AND status = 'DRAFT'",
                penaltyParams(rule).addValue("due", dueOn).addValue("now", now).addValue("p", period));
    }

    public List<BillRow> bills(NamedParameterJdbcTemplate db, String period) {
        return db.query(BILL_SELECT + "WHERE period = :p ORDER BY LENGTH(unit_label), unit_label, bill_id",
                Map.of("p", period), BILL);
    }

    /** What the people of these units see: no drafts, newest month first. */
    public List<BillRow> billsOfUnits(NamedParameterJdbcTemplate db, Collection<String> unitPublicIds) {
        return unitPublicIds.isEmpty() ? List.of() : db.query(BILL_SELECT + "WHERE unit_public_id IN (:units) "
                        + "AND status <> 'DRAFT' ORDER BY period DESC, unit_label LIMIT 120",
                new MapSqlParameterSource("units", unitPublicIds), BILL);
    }

    public Optional<BillRow> bill(NamedParameterJdbcTemplate db, String publicId, boolean lock) {
        return db.query(BILL_SELECT + "WHERE public_id = :id" + (lock ? " FOR UPDATE" : ""),
                Map.of("id", publicId), BILL).stream().findFirst();
    }

    public Optional<BillRow> bill(NamedParameterJdbcTemplate db, long id, boolean lock) {
        return db.query(BILL_SELECT + "WHERE bill_id = :id" + (lock ? " FOR UPDATE" : ""), Map.of("id", id), BILL)
                .stream().findFirst();
    }

    /** Only for a row locked in the same transaction. {@code set} is always a constant from the service. */
    public void updateBill(NamedParameterJdbcTemplate db, long id, String set, MapSqlParameterSource params) {
        db.update("UPDATE bills SET " + set + " WHERE bill_id = :billId", params.addValue("billId", id));
    }

    // ----- payments -----

    public long insertPayment(NamedParameterJdbcTemplate db, PaymentRow p) {
        GeneratedKeyHolder key = new GeneratedKeyHolder();
        boolean confirmed = "CONFIRMED".equals(p.status());
        db.update("INSERT INTO bill_payments (public_id, bill_id, amount, penalty, is_part, method, reference, paid_on, status, "
                        + "entered_by_user_id, entered_at, decided_by_user_id, decided_at) VALUES (:id, :bill, :amount, "
                        + ":penalty, :part, :method, :ref, :paid, :status, :by, :at, :dby, :dat)",
                new MapSqlParameterSource("id", p.publicId()).addValue("bill", p.billId())
                        .addValue("amount", p.amount()).addValue("penalty", p.penalty()).addValue("part", p.part())
                        .addValue("method", p.method()).addValue("ref", p.reference()).addValue("paid", p.paidOn())
                        .addValue("status", p.status()).addValue("by", p.enteredByUserId())
                        .addValue("at", p.enteredAt()).addValue("dby", confirmed ? p.enteredByUserId() : null)
                        .addValue("dat", confirmed ? p.enteredAt() : null),
                key, new String[]{"payment_id"});
        return key.getKey().longValue();
    }

    public Optional<PaymentRow> payment(NamedParameterJdbcTemplate db, String publicId) {
        return db.query(PAYMENT_SELECT + "WHERE public_id = :id", Map.of("id", publicId), PAYMENT).stream().findFirst();
    }

    /** False when somebody else decided it meanwhile. */
    public boolean decidePayment(NamedParameterJdbcTemplate db, long id, Collection<String> expected, String status,
                                 String reason, long userId, LocalDateTime now) {
        return db.update("UPDATE bill_payments SET status = :s, refuse_reason = :r, decided_by_user_id = :u, "
                        + "decided_at = :now WHERE payment_id = :id AND status IN (:expected)",
                new MapSqlParameterSource("s", status).addValue("r", reason).addValue("u", userId)
                        .addValue("now", now).addValue("id", id).addValue("expected", expected)) == 1;
    }

    /** The newest payment of each bill (also a refused one, to show the reason). */
    public Map<Long, PaymentRow> newestPayments(NamedParameterJdbcTemplate db, Collection<Long> billIds) {
        Map<Long, PaymentRow> out = new HashMap<>();
        if (!billIds.isEmpty()) {
            db.query(PAYMENT_SELECT + "WHERE bill_id IN (:ids) ORDER BY payment_id",
                    new MapSqlParameterSource("ids", billIds), PAYMENT).forEach(p -> out.put(p.billId(), p));
        }
        return out;
    }

    /** All payments of a bill, newest first. */
    public List<PaymentRow> paymentsOf(NamedParameterJdbcTemplate db, long billId) {
        return db.query(PAYMENT_SELECT + "WHERE bill_id = :id ORDER BY payment_id DESC", Map.of("id", billId), PAYMENT);
    }

    /** Payments that wait for the Society Admin, oldest first. */
    public List<PaymentRow> pending(NamedParameterJdbcTemplate db) {
        return db.query(PAYMENT_SELECT + "WHERE status = 'PENDING' ORDER BY payment_id LIMIT 500", Map.of(), PAYMENT);
    }

    /** Confirmed money of the days from..to: how many payments and how much. */
    public long[] received(NamedParameterJdbcTemplate db, LocalDate from, LocalDate to) {
        return db.queryForObject("SELECT COUNT(*) AS n, COALESCE(SUM(amount), 0) AS total FROM bill_payments "
                        + "WHERE status = 'CONFIRMED' AND paid_on BETWEEN :from AND :to",
                new MapSqlParameterSource("from", from).addValue("to", to),
                (rs, i) -> new long[]{rs.getLong("n"), rs.getLong("total")});
    }

    // ----- expenses -----

    public void insertExpense(NamedParameterJdbcTemplate db, ExpenseRow e, long userId) {
        db.update("INSERT INTO society_expenses (public_id, title, category, source, amount, spent_on, photo_key, "
                        + "added_by_user_id) VALUES (:id, :title, :category, :source, :amount, :spent, :photo, :user)",
                new MapSqlParameterSource("id", e.publicId()).addValue("title", e.title())
                        .addValue("amount", e.amount()).addValue("spent", e.spentOn()).addValue("photo", e.photoKey())
                        .addValue("category", e.category()).addValue("source", e.source()).addValue("user", userId));
    }

    public List<ExpenseRow> expenses(NamedParameterJdbcTemplate db, LocalDate from, LocalDate to) {
        return db.query("SELECT public_id, title, amount, spent_on, photo_key, category, source FROM society_expenses "
                        + "WHERE removed_at IS NULL AND spent_on BETWEEN :from AND :to ORDER BY spent_on, expense_id",
                new MapSqlParameterSource("from", from).addValue("to", to), BillingStore::expense);
    }

    public Optional<ExpenseRow> expense(NamedParameterJdbcTemplate db, String publicId) {
        return db.query("SELECT public_id, title, amount, spent_on, photo_key, category, source FROM society_expenses "
                + "WHERE removed_at IS NULL AND public_id = :id", Map.of("id", publicId), BillingStore::expense)
                .stream().findFirst();
    }

    public boolean removeExpense(NamedParameterJdbcTemplate db, String publicId, String reason, LocalDateTime now) {
        return db.update("UPDATE society_expenses SET removed_at = :now, remove_reason = :r "
                        + "WHERE public_id = :id AND removed_at IS NULL",
                new MapSqlParameterSource("now", now).addValue("r", reason).addValue("id", publicId)) == 1;
    }

    // ----- helpers -----

    private static ExpenseRow expense(ResultSet rs, int i) throws SQLException {
        return new ExpenseRow(rs.getString("public_id"), rs.getString("title"), rs.getInt("amount"),
                date(rs, "spent_on"), rs.getString("photo_key"), rs.getString("category"), rs.getString("source"));
    }

    private static MapSqlParameterSource penaltyParams(PenaltyRule rule) {
        return new MapSqlParameterSource("kind", rule.kind()).addValue("pa", rule.amount())
                .addValue("pp", rule.percent()).addValue("grace", rule.graceDays());
    }

    private static PenaltyRule rule(ResultSet rs) throws SQLException {
        return new PenaltyRule(rs.getString("penalty_kind"), rs.getInt("penalty_amount"),
                rs.getBigDecimal("penalty_percent"), rs.getInt("grace_days"));
    }

    private static LocalDate date(ResultSet rs, String column) throws SQLException {
        return rs.getObject(column, LocalDate.class);
    }

    private static LocalDateTime ts(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toLocalDateTime();
    }
}
