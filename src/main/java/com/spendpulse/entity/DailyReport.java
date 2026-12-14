package com.spendpulse.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Auto-generated daily financial report (one row per day, idempotent). */
@Entity
@Table(name = "daily_report",
        uniqueConstraints = @UniqueConstraint(name = "uk_daily_report_date", columnNames = "report_date"))
public class DailyReport {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "report_date", nullable = false, unique = true)
    private LocalDate reportDate;

    @Column(name = "total_spent", nullable = false, precision = 14, scale = 2)
    private BigDecimal totalSpent = BigDecimal.ZERO;

    @Column(name = "tx_count", nullable = false)
    private Integer txCount = 0;

    @Column(name = "max_single_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal maxSingleAmount = BigDecimal.ZERO;

    @Column(name = "safe_daily_limit_snapshot", nullable = false, precision = 14, scale = 2)
    private BigDecimal safeDailyLimitSnapshot = BigDecimal.ZERO;

    /** GREEN | YELLOW | RED | NEUTRAL */
    @Column(name = "health_status", nullable = false, length = 16)
    private String healthStatus = "GREEN";

    @Column(name = "summary_text", length = 2000)
    private String summaryText;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public LocalDate getReportDate() { return reportDate; }
    public void setReportDate(LocalDate reportDate) { this.reportDate = reportDate; }

    public BigDecimal getTotalSpent() { return totalSpent; }
    public void setTotalSpent(BigDecimal totalSpent) { this.totalSpent = totalSpent; }

    public Integer getTxCount() { return txCount; }
    public void setTxCount(Integer txCount) { this.txCount = txCount; }

    public BigDecimal getMaxSingleAmount() { return maxSingleAmount; }
    public void setMaxSingleAmount(BigDecimal maxSingleAmount) { this.maxSingleAmount = maxSingleAmount; }

    public BigDecimal getSafeDailyLimitSnapshot() { return safeDailyLimitSnapshot; }
    public void setSafeDailyLimitSnapshot(BigDecimal safeDailyLimitSnapshot) { this.safeDailyLimitSnapshot = safeDailyLimitSnapshot; }

    public String getHealthStatus() { return healthStatus; }
    public void setHealthStatus(String healthStatus) { this.healthStatus = healthStatus; }

    public String getSummaryText() { return summaryText; }
    public void setSummaryText(String summaryText) { this.summaryText = summaryText; }
}
