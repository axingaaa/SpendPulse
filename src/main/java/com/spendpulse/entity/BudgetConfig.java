package com.spendpulse.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Budget & mode configuration.
 * month = 0  -> the annual total budget row for `year`.
 * month = 1..12 -> that month's budget.
 *
 * Convention used by the annual/monthly rebalancing rule (PRD 3.1):
 * updatedAt == null means "auto-allocated month" (never manually customized);
 * updatedAt != null means the user explicitly customized this month, so an
 * annual budget change must never overwrite it.
 */
@Entity
@Table(name = "budget_config",
        uniqueConstraints = @UniqueConstraint(name = "uk_budget_year_month", columnNames = {"year", "month"}))
public class BudgetConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "year", nullable = false)
    private Integer year;

    @Column(name = "month", nullable = false)
    private Integer month;

    @Column(name = "total_budget", nullable = false, precision = 14, scale = 2)
    private BigDecimal totalBudget = BigDecimal.ZERO;

    @Column(name = "fixed_expense_reserve", nullable = false, precision = 14, scale = 2)
    private BigDecimal fixedExpenseReserve = BigDecimal.ZERO;

    /** PURE_TRACKING | BALANCED_PLANNING | STRICT_FRUGALITY */
    @Column(name = "accounting_mode", nullable = false, length = 32)
    private String accountingMode = "BALANCED_PLANNING";

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Integer getYear() { return year; }
    public void setYear(Integer year) { this.year = year; }

    public Integer getMonth() { return month; }
    public void setMonth(Integer month) { this.month = month; }

    public BigDecimal getTotalBudget() { return totalBudget; }
    public void setTotalBudget(BigDecimal totalBudget) { this.totalBudget = totalBudget; }

    public BigDecimal getFixedExpenseReserve() { return fixedExpenseReserve; }
    public void setFixedExpenseReserve(BigDecimal fixedExpenseReserve) { this.fixedExpenseReserve = fixedExpenseReserve; }

    public String getAccountingMode() { return accountingMode; }
    public void setAccountingMode(String accountingMode) { this.accountingMode = accountingMode; }

    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
