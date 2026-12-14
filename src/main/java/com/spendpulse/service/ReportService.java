package com.spendpulse.service;

import com.spendpulse.dto.AnalyticsResult;
import com.spendpulse.entity.DailyReport;
import com.spendpulse.entity.ExpenseRecord;
import com.spendpulse.entity.MonthlyReport;
import com.spendpulse.repository.DailyReportRepository;
import com.spendpulse.repository.ExpenseRecordRepository;
import com.spendpulse.repository.MonthlyReportRepository;
import com.spendpulse.util.Numbers;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;

/**
 * PRD 3.5 - automatic daily / monthly reports, scheduled plus idempotent compensation.
 *
 * Upserts are keyed by the UNIQUE report_date / year_month indexes: find-by-key then
 * insert-or-overwrite, i.e. the JPA equivalent of SQLite's `INSERT OR REPLACE`.
 * Re-running any generator for the same period never creates a duplicate row.
 */
@Service
public class ReportService {

    private static final Logger log = LoggerFactory.getLogger(ReportService.class);

    private final DailyReportRepository dailyRepo;
    private final MonthlyReportRepository monthlyRepo;
    private final ExpenseRecordRepository expenseRepo;
    private final BudgetService budgetService;
    private final AnalyticsService analytics;

    public ReportService(DailyReportRepository dailyRepo, MonthlyReportRepository monthlyRepo,
                         ExpenseRecordRepository expenseRepo, BudgetService budgetService,
                         AnalyticsService analytics) {
        this.dailyRepo = dailyRepo;
        this.monthlyRepo = monthlyRepo;
        this.expenseRepo = expenseRepo;
        this.budgetService = budgetService;
        this.analytics = analytics;
    }

    /** Every day at 22:00 - summarize today. */
    @Scheduled(cron = "0 0 22 * * ?")
    public void scheduledDaily() {
        try {
            generateDaily(LocalDate.now());
        } catch (Exception e) {
            log.warn("Scheduled daily report failed: {}", e.getMessage());
        }
    }

    /** On the 1st of each month at 00:05 - summarize the previous month. */
    @Scheduled(cron = "0 5 0 1 * ?")
    public void scheduledMonthly() {
        try {
            generateMonthly(YearMonth.now().minusMonths(1));
        } catch (Exception e) {
            log.warn("Scheduled monthly report failed: {}", e.getMessage());
        }
    }

    /**
     * Compensation triggered by the dashboard endpoint (and by the "check now" button),
     * so a laptop that is not running 24/7 never loses a report.
     */
    @Transactional
    public int compensate() {
        int created = 0;
        LocalDate yesterday = LocalDate.now().minusDays(1);
        LocalDate floor = LocalDate.now().minusMonths(2).withDayOfMonth(1);
        LocalDate start = expenseRepo.findTop1ByOrderByExpenseDateAsc().stream()
                .findFirst().map(ExpenseRecord::getExpenseDate).orElse(yesterday);
        if (start.isBefore(floor)) start = floor;

        LocalDate day = start;
        int guard = 0;
        while (!day.isAfter(yesterday) && guard++ < 130) {
            if (dailyRepo.findByReportDate(day).isEmpty()) {
                generateDaily(day);
                created++;
            }
            day = day.plusDays(1);
        }

        YearMonth lastMonth = YearMonth.now().minusMonths(1);
        if (monthlyRepo.findByYearMonth(lastMonth.toString()).isEmpty()) {
            generateMonthly(lastMonth);
            created++;
        }
        return created;
    }

    @Transactional
    public DailyReport generateDaily(LocalDate date) {
        List<ExpenseRecord> tx = expenseRepo.findByExpenseDateOrderByIdAsc(date);
        BigDecimal total = BigDecimal.ZERO, max = BigDecimal.ZERO;
        for (ExpenseRecord e : tx) {
            BigDecimal amt = Numbers.nz(e.getAmount());
            total = total.add(amt);
            max = max.max(amt);
        }
        AnalyticsResult r = analytics.compute(date.getYear(), date.getMonthValue(), date.getDayOfMonth());

        DailyReport report = dailyRepo.findByReportDate(date).orElse(new DailyReport());
        report.setReportDate(date);
        report.setTotalSpent(Numbers.r2(total));
        report.setTxCount(tx.size());
        report.setMaxSingleAmount(Numbers.r2(max));
        report.setSafeDailyLimitSnapshot(r.safeDailyLimit);
        report.setHealthStatus(analytics.persistedStatus(r));

        String statusLabel = switch (r.healthStatus) {
            case "GREEN" -> "绿灯·资金充足";
            case "YELLOW" -> "黄灯·配速刚好";
            case "RED" -> "红灯·严重超速";
            default -> "中性·自由记录中";
        };
        report.setSummaryText(String.format(
                "%d月%d日财务简评：共 %d 笔消费，合计 ¥%s，单笔最高 ¥%s。"
                        + "时间进度 %.1f%%，弹性预算已用 %.1f%%，燃尽指数 %.2f（%s）。"
                        + "当日安全日均限额快照 ¥%s，未来每天最多可花 ¥%s。%s",
                date.getMonthValue(), date.getDayOfMonth(), tx.size(),
                money(total), money(max),
                r.timeProgress * 100, r.spendRatio * 100, r.burnIndex, statusLabel,
                money(r.safeDailyLimit), money(r.safeDailyLimit), r.healthHint));
        return dailyRepo.save(report);
    }

    @Transactional
    public MonthlyReport generateMonthly(YearMonth ym) {
        LocalDate start = ym.atDay(1);
        LocalDate end = ym.atEndOfMonth();
        List<ExpenseRecord> tx = expenseRepo.findByExpenseDateBetweenOrderByExpenseDateAscIdAsc(start, end);
        BigDecimal actual = BigDecimal.ZERO;
        Map<String, BigDecimal> byCategory = new HashMap<>();
        for (ExpenseRecord e : tx) {
            BigDecimal amt = Numbers.nz(e.getAmount());
            actual = actual.add(amt);
            if (e.getCategory() != null) byCategory.merge(e.getCategory(), amt, BigDecimal::add);
        }
        BigDecimal budget = budgetService.monthlyBudget(ym.getYear(), ym.getMonthValue());
        BigDecimal variance = budget.subtract(actual);

        int green = 0, yellow = 0, red = 0;
        for (DailyReport dr : dailyRepo.findByReportDateBetween(start, end)) {
            switch (dr.getHealthStatus() == null ? "" : dr.getHealthStatus()) {
                case "GREEN" -> green++;
                case "YELLOW" -> yellow++;
                case "RED" -> red++;
                default -> { }
            }
        }
        String topCategory = byCategory.entrySet().stream()
                .sorted(Map.Entry.<String, BigDecimal>comparingByValue().reversed())
                .map(Map.Entry::getKey).findFirst().orElse("无");

        MonthlyReport report = monthlyRepo.findByYearMonth(ym.toString()).orElse(new MonthlyReport());
        report.setYearMonth(ym.toString());
        report.setBudgetAmount(Numbers.r2(budget));
        report.setActualSpent(Numbers.r2(actual));
        report.setVarianceAmount(Numbers.r2(variance));
        report.setGreenDays(green);
        report.setYellowDays(yellow);
        report.setRedDays(red);
        report.setTopCategory(topCategory);

        String verdict = variance.signum() >= 0
                ? String.format("恭喜，预算内结余 ¥%s，节奏控制良好，可考虑将结余转入储蓄。", money(variance))
                : String.format("本月超支 ¥%s，建议复盘「%s」类目并下调下月弹性额度。", money(variance.abs()), topCategory);
        report.setSummaryText(String.format(
                "%s 月度财务体检：预算 ¥%s，实际支出 ¥%s（%d 笔），%s。"
                        + "健康格子分布：绿灯 %d 天 / 黄灯 %d 天 / 红灯 %d 天；消费最高分类为「%s」（¥%s）。%s",
                ym, money(budget), money(actual), tx.size(),
                variance.signum() >= 0 ? "结余 ¥" + money(variance) : "超支 ¥" + money(variance.abs()),
                green, yellow, red, topCategory,
                money(byCategory.getOrDefault(topCategory, BigDecimal.ZERO)), verdict));
        return monthlyRepo.save(report);
    }

    public List<DailyReport> recentDaily() {
        return dailyRepo.findTop40ByOrderByReportDateDesc();
    }

    public List<MonthlyReport> recentMonthly() {
        return monthlyRepo.findTop24ByOrderByYearMonthDesc();
    }

    private static String money(BigDecimal v) {
        return Numbers.r2(v).toPlainString();
    }
}
