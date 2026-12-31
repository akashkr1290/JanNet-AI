package com.jannetai.backend.society.billing;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** SQL for income that is not from bills, the budget and salaries (society migration V12). */
@Component
public class MoneyStore {

    /** What an expense or a budget line is for; the same list as in V12. */
    public static final List<String> CATEGORIES = List.of("SALARY", "SECURITY", "ELECTRICITY", "WATER", "LIFT", "REPAIR",
            "CLEANING", "GARDEN", "EVENT", "OFFICE", "OTHER");

    /** source: MANUAL or BOOKING. */
    public record IncomeRow(String publicId, String title, int amount, LocalDate receivedOn, String source) {
    }

    public record PayRow(int monthlyPay, int baseDays) {
    }

    public record SalaryRow(long userId, String personName, int days, int baseDays, int monthlyPay, int amount,
                            LocalDate paidOn) {
    }

    private static final String INCOME_SELECT = "SELECT public_id, title, amount, received_on, source FROM society_income "
            + "WHERE removed_at IS NULL ";
    private static final RowMapper<IncomeRow> INCOME = (rs, i) -> new IncomeRow(rs.getString("public_id"),
            rs.getString("title"), rs.getInt("amount"), rs.getObject("received_on", LocalDate.class), rs.getString("source"));

    // ----- income -----

    public void insertIncome(NamedParameterJdbcTemplate db, IncomeRow row, long userId) {
        db.update("INSERT INTO society_income (public_id, title, amount, received_on, source, added_by_user_id) "
                        + "VALUES (:id, :title, :amount, :day, :source, :user)",
                new MapSqlParameterSource("id", row.publicId()).addValue("title", row.title()).addValue("amount", row.amount())
                        .addValue("day", row.receivedOn()).addValue("source", row.source()).addValue("user", userId));
    }

    public List<IncomeRow> incomes(NamedParameterJdbcTemplate db, LocalDate from, LocalDate to) {
        return db.query(INCOME_SELECT + "AND received_on BETWEEN :from AND :to ORDER BY received_on, income_id",
                new MapSqlParameterSource("from", from).addValue("to", to), INCOME);
    }

    public Optional<IncomeRow> income(NamedParameterJdbcTemplate db, String publicId) {
        return db.query(INCOME_SELECT + "AND public_id = :id", Map.of("id", publicId), INCOME).stream().findFirst();
    }

    public boolean removeIncome(NamedParameterJdbcTemplate db, String publicId, String reason, LocalDateTime now) {
        return db.update("UPDATE society_income SET removed_at = :now, remove_reason = :r WHERE public_id = :id "
                        + "AND removed_at IS NULL",
                new MapSqlParameterSource("now", now).addValue("r", reason).addValue("id", publicId)) == 1;
    }

    // ----- budget -----

    public Map<String, Integer> budget(NamedParameterJdbcTemplate db, int yearStart) {
        Map<String, Integer> planned = new HashMap<>();
        db.query("SELECT category, amount FROM society_budget WHERE year_start = :y", Map.of("y", yearStart), rs -> {
            planned.put(rs.getString("category"), rs.getInt("amount"));
        });
        return planned;
    }

    /** 0 takes a line away; kinds that are not named stay as they are. */
    public void saveBudget(NamedParameterJdbcTemplate db, int yearStart, Map<String, Integer> planned, long userId) {
        planned.forEach((category, amount) -> {
            MapSqlParameterSource p = new MapSqlParameterSource("y", yearStart).addValue("c", category)
                    .addValue("a", amount).addValue("u", userId);
            if (amount == 0) {
                db.update("DELETE FROM society_budget WHERE year_start = :y AND category = :c", p);
            } else {
                db.update("INSERT INTO society_budget (year_start, category, amount, updated_by_user_id) "
                        + "VALUES (:y, :c, :a, :u) ON DUPLICATE KEY UPDATE amount = VALUES(amount), "
                        + "updated_by_user_id = VALUES(updated_by_user_id)", p);
            }
        });
    }

    public Map<String, Long> spentByCategory(NamedParameterJdbcTemplate db, LocalDate from, LocalDate to) {
        Map<String, Long> spent = new HashMap<>();
        db.query("SELECT category, SUM(amount) AS total FROM society_expenses WHERE removed_at IS NULL "
                        + "AND spent_on BETWEEN :from AND :to GROUP BY category",
                new MapSqlParameterSource("from", from).addValue("to", to), rs -> {
                    spent.put(rs.getString("category"), rs.getLong("total"));
                });
        return spent;
    }

    // ----- salaries -----

    public Map<Long, PayRow> pays(NamedParameterJdbcTemplate db) {
        Map<Long, PayRow> pays = new HashMap<>();
        db.query("SELECT user_id, monthly_pay, base_days FROM staff_pay", Map.of(), rs -> {
            pays.put(rs.getLong("user_id"), new PayRow(rs.getInt("monthly_pay"), rs.getInt("base_days")));
        });
        return pays;
    }

    public void savePay(NamedParameterJdbcTemplate db, long userId, PayRow pay, long by) {
        db.update("INSERT INTO staff_pay (user_id, monthly_pay, base_days, updated_by_user_id) VALUES (:u, :p, :d, :by) "
                        + "ON DUPLICATE KEY UPDATE monthly_pay = VALUES(monthly_pay), base_days = VALUES(base_days), "
                        + "updated_by_user_id = VALUES(updated_by_user_id)",
                new MapSqlParameterSource("u", userId).addValue("p", pay.monthlyPay()).addValue("d", pay.baseDays())
                        .addValue("by", by));
    }

    public Map<Long, SalaryRow> salaries(NamedParameterJdbcTemplate db, String period) {
        Map<Long, SalaryRow> paid = new HashMap<>();
        db.query("SELECT user_id, person_name, days, base_days, monthly_pay, amount, paid_on FROM staff_salaries "
                + "WHERE period = :p", Map.of("p", period), rs -> {
            paid.put(rs.getLong("user_id"), new SalaryRow(rs.getLong("user_id"), rs.getString("person_name"),
                    rs.getInt("days"), rs.getInt("base_days"), rs.getInt("monthly_pay"), rs.getInt("amount"),
                    rs.getObject("paid_on", LocalDate.class)));
        });
        return paid;
    }

    /** DuplicateKeyException when this person is already paid for the month. */
    public void insertSalary(NamedParameterJdbcTemplate db, String period, SalaryRow s, String expenseId, long by) {
        db.update("INSERT INTO staff_salaries (period, user_id, person_name, days, base_days, monthly_pay, amount, paid_on, "
                        + "expense_public_id, created_by_user_id) VALUES (:p, :u, :name, :days, :base, :pay, :amount, :on, "
                        + ":expense, :by)",
                new MapSqlParameterSource("p", period).addValue("u", s.userId()).addValue("name", s.personName())
                        .addValue("days", s.days()).addValue("base", s.baseDays()).addValue("pay", s.monthlyPay())
                        .addValue("amount", s.amount()).addValue("on", s.paidOn()).addValue("expense", expenseId)
                        .addValue("by", by));
    }

    public void forgetSalaries(NamedParameterJdbcTemplate db, String expenseId) {
        db.update("DELETE FROM staff_salaries WHERE expense_public_id = :id", Map.of("id", expenseId));
    }

    /** Days (India) on which each person started duty between two UTC times. */
    public List<Object[]> dutyStarts(NamedParameterJdbcTemplate db, LocalDateTime from, LocalDateTime to) {
        return db.query("SELECT user_id, person_name, role, started_at, ended_at FROM staff_duty "
                        + "WHERE started_at >= :from AND started_at < :to ORDER BY started_at",
                new MapSqlParameterSource("from", from).addValue("to", to),
                (rs, i) -> new Object[]{rs.getLong("user_id"), rs.getString("person_name"), rs.getString("role"),
                        rs.getTimestamp("started_at").toLocalDateTime(), rs.getTimestamp("ended_at") == null});
    }
}
