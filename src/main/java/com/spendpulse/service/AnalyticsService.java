package com.spendpulse.service;

import com.spendpulse.dto.AnalyticsResult;
import com.spendpulse.entity.ExpenseRecord;
import com.spendpulse.repository.ExpenseRecordRepository;
import com.spendpulse.util.Numbers;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;

/**
 * The financial core of SpendPulse.
 *
 * PRD 3.2 effective elastic budget, PRD 3.3 health grid / Burn Index / SafeDaily /
 * weighted month-end forecast, PRD 3.4 candlestick OHLC + MA5, burn curve.
 * Every formula is implemented explicitly so the numbers can be audited.
 */
@Service
public class AnalyticsService {

    private static final double GREEN_LIMIT = 0.90;
    private static final double RED_LIMIT = 1.15;
    private static final double STRICT_GREEN_LIMIT = 0.80; // tightened warning thresholds
    private static final double STRICT_RED_LIMIT = 1.00;
    private static final BigDecimal COFFEE_PRICE = new BigDecimal("20");
    private static final BigDecimal MEAL_PRICE = new BigDecimal("30");
    private static final BigDecimal STRICT_CUSHION = new BigDecimal("0.80");

    private static final String COLOR_RED = "#ef4444";   // over-budget day: red bullish candle (warning)
    private static final String COLOR_GREEN = "#16a34a"; // on-budget day: green bearish candle (healthy)

    private final BudgetService budgetService;
    private final ExpenseRecordRepository expenseRepo;

    public AnalyticsService(BudgetService budgetService, ExpenseRecordRepository expenseRepo) {
        this.budgetService = budgetService;
        this.expenseRepo = expenseRepo;
    }

    public AnalyticsResult current() {
        LocalDate today = LocalDate.now();
        return compute(today.getYear(), today.getMonthValue(), today.getDayOfMonth());
    }

    /** Compute the full snapshot as of day `statDay` of `year-month`. */
    public AnalyticsResult compute(int year, int month, int statDay) {
        LocalDate first = LocalDate.of(year, month, 1);
        int D = first.lengthOfMonth();
        int d = Math.max(1, Math.min(statDay, D));
        LocalDate statDate = first.withDayOfMonth(d);

        AnalyticsResult r = new AnalyticsResult();
        r.year = year;
        r.month = month;
        r.statDay = d;
        r.daysInMonth = D;
        r.statDate = statDate.toString();
        r.mode = budgetService.mode(year);
        r.monthlyBudget = budgetService.monthlyBudget(year, month);
        r.annualBudget = budgetService.annualBudget(year);
        r.fixedReserve = budgetService.fixedReserve(year, month);
        r.budgetOverview = budgetService.overview(year);

        List<ExpenseRecord> monthRecords = expenseRepo
                .findByExpenseDateBetweenOrderByExpenseDateAscIdAsc(first, first.withDayOfMonth(D));
        List<ExpenseRecord> valid = new ArrayList<>();
        Map<Integer, List<ExpenseRecord>> byDay = new TreeMap<>();
        for (ExpenseRecord e : monthRecords) {
            if (e.getExpenseDate() == null || e.getExpenseDate().isAfter(statDate)) continue;
            valid.add(e);
            byDay.computeIfAbsent(e.getExpenseDate().getDayOfMonth(), k -> new ArrayList<>()).add(e);
        }

        // ---- fixed rigid expenses: "already occurred OR reserved" -> take the larger (no double counting)
        BigDecimal fixedOccurred = BigDecimal.ZERO;
        BigDecimal elasticSpent = BigDecimal.ZERO;
        BigDecimal monthTotal = BigDecimal.ZERO;
        Map<String, BigDecimal> byCategory = new LinkedHashMap<>();
        for (ExpenseRecord e : valid) {
            BigDecimal amt = Numbers.nz(e.getAmount());
            monthTotal = monthTotal.add(amt);
            byCategory.merge(e.getCategory(), amt, BigDecimal::add);
            if (Boolean.TRUE.equals(e.getIsFixed())) fixedOccurred = fixedOccurred.add(amt);
            else elasticSpent = elasticSpent.add(amt);
        }
        r.fixedOccurred = Numbers.r2(fixedOccurred);
        r.fixedDeduction = Numbers.r2(Numbers.max(r.fixedReserve, fixedOccurred));
        r.elasticSpent = Numbers.r2(elasticSpent);
        r.monthTotalSpent = Numbers.r2(monthTotal);
        r.monthTxCount = valid.size();
        r.categoryBreakdown = byCategory;

        // ---- PRD 3.2: effective elastic budget by accounting mode
        BigDecimal net = Numbers.max(BigDecimal.ZERO, r.monthlyBudget.subtract(r.fixedDeduction));
        boolean strict = BudgetService.STRICT_FRUGALITY.equals(r.mode);
        boolean pure = BudgetService.PURE_TRACKING.equals(r.mode);
        r.savingsCushionRate = strict ? 0.20 : 0.0;
        r.effectiveElasticBudget = Numbers.r2(strict ? net.multiply(STRICT_CUSHION) : net);
        BigDecimal Beff = r.effectiveElasticBudget;

        // ---- PRD 3.3: time progress / spend ratio / Burn Index
        r.timeProgress = d / (double) D;
        r.spendRatio = Beff.signum() == 0 ? 0 : elasticSpent.divide(Beff, 8, RoundingMode.HALF_UP).doubleValue();
        r.burnIndex = r.timeProgress == 0 ? 0 : r.spendRatio / r.timeProgress;

        double greenLimit = strict ? STRICT_GREEN_LIMIT : GREEN_LIMIT;
        double redLimit = strict ? STRICT_RED_LIMIT : RED_LIMIT;
        if (pure) {
            r.healthStatus = "NEUTRAL";
            r.healthTitle = "自由记录中";
            r.healthHint = "纯记账模式：不启用超支红黄灯，重点关注分类构成与日常流水。";
        } else if (elasticSpent.compareTo(Beff) > 0 || r.burnIndex > redLimit) {
            r.healthStatus = "RED";
            r.healthTitle = "严重超速";
            r.healthHint = "消费速度已明显快于时间进度，建议立刻收紧非必要支出。";
        } else if (r.burnIndex >= greenLimit) {
            r.healthStatus = "YELLOW";
            r.healthTitle = "配速刚好";
            r.healthHint = "消费贴合时间进度，保持当前节奏即可平稳到月底。";
        } else {
            r.healthStatus = "GREEN";
            r.healthTitle = "资金充足";
            r.healthHint = "花销慢于时间进度，本月弹性额度较为充裕。";
        }

        // ---- SafeDaily & weighted month-end forecast
        int remainingDays = Math.max(1, D - d);
        r.remainingElastic = Numbers.r2(Numbers.max(BigDecimal.ZERO, Beff.subtract(elasticSpent)));
        r.safeDailyLimit = Numbers.r2(Numbers.max(BigDecimal.ZERO,
                Beff.subtract(elasticSpent).divide(BigDecimal.valueOf(remainingDays), 8, RoundingMode.HALF_UP)));
        r.initialDailyBudget = Numbers.r2(Beff.divide(BigDecimal.valueOf(D), 8, RoundingMode.HALF_UP));

        BigDecimal monthAvg = elasticSpent.divide(BigDecimal.valueOf(d), 8, RoundingMode.HALF_UP);
        int windowStart = Math.max(1, d - 6);
        BigDecimal last7Sum = BigDecimal.ZERO;
        for (int day = windowStart; day <= d; day++) {
            for (ExpenseRecord e : byDay.getOrDefault(day, List.of())) {
                if (!Boolean.TRUE.equals(e.getIsFixed())) last7Sum = last7Sum.add(Numbers.nz(e.getAmount()));
            }
        }
        int windowDays = d - windowStart + 1;
        BigDecimal last7Avg = last7Sum.divide(BigDecimal.valueOf(windowDays), 8, RoundingMode.HALF_UP);
        r.currentDailyPace = Numbers.r2(monthAvg);
        r.last7DailyPace = Numbers.r2(last7Avg);
        // 60% month-to-date daily average + 40% last-7-days daily average
        r.forecastDaily = Numbers.r2(monthAvg.multiply(new BigDecimal("0.60"))
                .add(last7Avg.multiply(new BigDecimal("0.40"))));
        r.forecastElasticTotal = Numbers.r2(elasticSpent.add(
                r.forecastDaily.multiply(BigDecimal.valueOf(D - d))));
        r.forecastVariance = Numbers.r2(Beff.subtract(r.forecastElasticTotal));
        r.forecastTotalSpent = Numbers.r2(r.fixedDeduction.add(r.forecastElasticTotal));
        r.forecastMonthEndVariance = Numbers.r2(r.monthlyBudget.subtract(r.forecastTotalSpent));

        // ---- PRD 3.2 strict mode: "how many coffees / simple meals are left"
        if (strict) {
            r.coffeeCups = r.remainingElastic.divide(COFFEE_PRICE, 0, RoundingMode.DOWN).intValue();
            r.simpleMeals = r.remainingElastic.divide(MEAL_PRICE, 0, RoundingMode.DOWN).intValue();
        }

        // ---- yearly progress (card 4)
        LocalDate yearStart = LocalDate.of(year, 1, 1);
        LocalDate yearEnd = LocalDate.of(year, 12, 31);
        BigDecimal yearSpent = BigDecimal.ZERO;
        for (ExpenseRecord e : expenseRepo.findByExpenseDateBetweenOrderByExpenseDateAscIdAsc(yearStart, yearEnd)) {
            if (!e.getExpenseDate().isAfter(LocalDate.now())) yearSpent = yearSpent.add(Numbers.nz(e.getAmount()));
        }
        r.yearSpent = Numbers.r2(yearSpent);
        r.yearRemaining = Numbers.r2(r.annualBudget.subtract(yearSpent));
        r.yearUsageRate = r.annualBudget.signum() == 0 ? 0
                : yearSpent.divide(r.annualBudget, 8, RoundingMode.HALF_UP).doubleValue();

        buildBurnChart(r, byDay);
        buildDailyTotals(r, byDay, D);
        buildKLine(r, byDay, D, false, r.candlesticks, r.ma5);
        buildKLine(r, byDay, D, true, r.candlesticksAll, r.ma5All);
        return r;
    }

    /** Ideal straight line vs actual cumulative elastic spend vs weighted forecast extension. */
    private void buildBurnChart(AnalyticsResult r, Map<Integer, List<ExpenseRecord>> byDay) {
        int D = r.daysInMonth;
        int d = r.statDay;
        BigDecimal cumulative = BigDecimal.ZERO;
        BigDecimal atStatDay = BigDecimal.ZERO;
        for (int day = 1; day <= D; day++) {
            r.burnLabels.add(day + "日");
            r.idealLine.add(Numbers.r2(r.effectiveElasticBudget
                    .multiply(BigDecimal.valueOf(day)).divide(BigDecimal.valueOf(D), 8, RoundingMode.HALF_UP)));
            for (ExpenseRecord e : byDay.getOrDefault(day, List.of())) {
                if (!Boolean.TRUE.equals(e.getIsFixed())) cumulative = cumulative.add(Numbers.nz(e.getAmount()));
            }
            if (day == d) atStatDay = cumulative;
            r.actualLine.add(day <= d ? Numbers.r2(cumulative) : null);
            if (day < d) {
                r.forecastLine.add(null);
            } else {
                r.forecastLine.add(Numbers.r2(atStatDay.add(
                        r.forecastDaily.multiply(BigDecimal.valueOf(day - d)))));
            }
        }
    }

    /** Per-day detail used by the candlestick tooltip. */
    private void buildDailyTotals(AnalyticsResult r, Map<Integer, List<ExpenseRecord>> byDay, int D) {
        for (int day = 1; day <= D; day++) {
            BigDecimal total = BigDecimal.ZERO, elastic = BigDecimal.ZERO, fixed = BigDecimal.ZERO;
            List<Map<String, Object>> items = new ArrayList<>();
            for (ExpenseRecord e : byDay.getOrDefault(day, List.of())) {
                BigDecimal amt = Numbers.nz(e.getAmount());
                total = total.add(amt);
                if (Boolean.TRUE.equals(e.getIsFixed())) fixed = fixed.add(amt);
                else elastic = elastic.add(amt);
                Map<String, Object> it = new LinkedHashMap<>();
                it.put("name", e.getItemName());
                it.put("amount", Numbers.r2(amt));
                it.put("category", e.getCategory());
                it.put("fixed", Boolean.TRUE.equals(e.getIsFixed()));
                items.add(it);
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("day", day);
            m.put("total", Numbers.r2(total));
            m.put("elasticTotal", Numbers.r2(elastic));
            m.put("fixedTotal", Numbers.r2(fixed));
            m.put("count", items.size());
            m.put("items", items);
            r.dailyTotals.add(m);
        }
    }

    /**
     * PRD 3.4: map daily transactions to OHLC.
     * Open  = first transaction of the day (ordered by id)
     * Close = last transaction of the day
     * High  = largest single transaction (long upper shadow reveals impulsive big purchases)
     * Low   = smallest single transaction
     * No transaction -> Open=Close=High=Low=0.
     * Day total > initial daily elastic budget => red bullish "warning" candle; otherwise green bearish "healthy" candle.
     * MA5 = 5-day moving average of daily totals.
     */
    private void buildKLine(AnalyticsResult r, Map<Integer, List<ExpenseRecord>> byDay, int D,
                            boolean includeFixed, List<Map<String, Object>> target, List<BigDecimal> maTarget) {
        List<BigDecimal> totals = new ArrayList<>();
        for (int day = 1; day <= D; day++) {
            List<ExpenseRecord> tx = new ArrayList<>();
            for (ExpenseRecord e : byDay.getOrDefault(day, List.of())) {
                if (includeFixed || !Boolean.TRUE.equals(e.getIsFixed())) tx.add(e);
            }
            tx.sort(Comparator.comparing(ExpenseRecord::getId, Comparator.nullsLast(Comparator.naturalOrder())));

            BigDecimal open = BigDecimal.ZERO, close = BigDecimal.ZERO, high = BigDecimal.ZERO,
                    low = BigDecimal.ZERO, total = BigDecimal.ZERO;
            if (!tx.isEmpty()) {
                open = Numbers.nz(tx.get(0).getAmount());
                close = Numbers.nz(tx.get(tx.size() - 1).getAmount());
                for (ExpenseRecord e : tx) {
                    BigDecimal amt = Numbers.nz(e.getAmount());
                    high = high.max(amt);
                    low = low.signum() == 0 ? amt : low.min(amt);
                    total = total.add(amt);
                }
            }
            totals.add(total);
            boolean overBudget = total.compareTo(r.initialDailyBudget) > 0;
            String color = overBudget ? COLOR_RED : COLOR_GREEN;
            Map<String, Object> item = new LinkedHashMap<>();
            // ECharts candlestick expects [open, close, low, high]
            item.put("value", List.of(open, close, low, high));
            Map<String, Object> style = new LinkedHashMap<>();
            style.put("color", color);
            style.put("color0", color);
            style.put("borderColor", color);
            style.put("borderColor0", color);
            item.put("itemStyle", style);
            item.put("total", Numbers.r2(total));
            item.put("count", tx.size());
            item.put("overBudget", overBudget);
            target.add(item);
        }
        for (int i = 0; i < D; i++) {
            if (i < 4) {
                maTarget.add(null);
            } else {
                BigDecimal sum = BigDecimal.ZERO;
                for (int j = i - 4; j <= i; j++) sum = sum.add(totals.get(j));
                maTarget.add(Numbers.r2(sum.divide(BigDecimal.valueOf(5), 8, RoundingMode.HALF_UP)));
            }
        }
    }

    /** Health status as persisted in daily_report (its column enum is GREEN|YELLOW|RED). */
    public String persistedStatus(AnalyticsResult r) {
        return "NEUTRAL".equals(r.healthStatus) ? "GREEN" : r.healthStatus;
    }
}
