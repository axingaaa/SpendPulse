package com.spendpulse.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;

/** Auto-generated monthly financial check-up (one row per month, idempotent). */
@Entity
@Table(name = "monthly_report",
        uniqueConstraints = @UniqueConstraint(name = "uk_monthly_report_ym", columnNames = "year_month"))
public class MonthlyReport {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** e.g. 2026-12 */
    @Column(name = "year_month", nullable = false, unique = true, length = 7)
    private String yearMonth;

    @Column(name = "budget_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal budgetAmount = BigDecimal.ZERO;

    @Column(name = "actual_spent", nullable = false, precision = 14, scale = 2)
    private BigDecimal actualSpent = BigDecimal.ZERO;

    /** positive = under budget (surplus), negative = overspent */
    @Column(name = "variance_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal varianceAmount = BigDecimal.ZERO;

    @Column(name = "green_days", nullable = false)
    private Integer greenDays = 0;

    @Column(name = "yellow_days", nullable = false)
    private Integer yellowDays = 0;

    @Column(name = "red_days", nullable = false)
    private Integer redDays = 0;

    @Column(name = "top_category", length = 32)
    private String topCategory;

    @Column(name = "summary_text", length = 4000)
    private String summaryText;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getYearMonth() { return yearMonth; }
    public void setYearMonth(String yearMonth) { this.yearMonth = yearMonth; }

    public BigDecimal getBudgetAmount() { return budgetAmount; }
    public void setBudgetAmount(BigDecimal budgetAmount) { this.budgetAmount = budgetAmount; }

    public BigDecimal getActualSpent() { return actualSpent; }
    public void setActualSpent(BigDecimal actualSpent) { this.actualSpent = actualSpent; }

    public BigDecimal getVarianceAmount() { return varianceAmount; }
    public void setVarianceAmount(BigDecimal varianceAmount) { this.varianceAmount = varianceAmount; }

    public Integer getGreenDays() { return greenDays; }
    public void setGreenDays(Integer greenDays) { this.greenDays = greenDays; }

    public Integer getYellowDays() { return yellowDays; }
    public void setYellowDays(Integer yellowDays) { this.yellowDays = yellowDays; }

    public Integer getRedDays() { return redDays; }
    public void setRedDays(Integer redDays) { this.redDays = redDays; }

    public String getTopCategory() { return topCategory; }
    public void setTopCategory(String topCategory) { this.topCategory = topCategory; }

    public String getSummaryText() { return summaryText; }
    public void setSummaryText(String summaryText) { this.summaryText = summaryText; }
}
