package com.spendpulse.service;

import com.spendpulse.entity.BudgetConfig;
import com.spendpulse.repository.BudgetConfigRepository;
import com.spendpulse.util.Numbers;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/**
 * PRD 3.1 - annual / monthly budget linkage and PRD 3.2 - accounting modes.
 *
 * The `month = 0` row holds the annual budget and is the authoritative source of
 * the accounting mode for the year. Months 1..12 hold monthly budgets.
 * `updatedAt != null` marks a month as manually customized (never re-allocated).
 */
@Service
public class BudgetService {

    public static final String PURE_TRACKING = "PURE_TRACKING";
    public static final String BALANCED_PLANNING = "BALANCED_PLANNING";
    public static final String STRICT_FRUGALITY = "STRICT_FRUGALITY";

    public static final BigDecimal DEFAULT_ANNUAL = new BigDecimal("60000");
    public static final BigDecimal DEFAULT_MONTHLY = new BigDecimal("5000");

    private final BudgetConfigRepository repo;

    public BudgetService(BudgetConfigRepository repo) {
        this.repo = repo;
    }

    @Transactional
    public BudgetConfig getOrCreate(int year, int month) {
        return repo.findByYearAndMonth(year, month).orElseGet(() -> {
            BudgetConfig c = new BudgetConfig();
            c.setYear(year);
            c.setMonth(month);
            c.setTotalBudget(month == 0 ? DEFAULT_ANNUAL : DEFAULT_MONTHLY);
            c.setFixedExpenseReserve(BigDecimal.ZERO);
            c.setAccountingMode(BALANCED_PLANNING);
            c.setUpdatedAt(null);
            return repo.save(c);
        });
    }

    /** Ensure the 13 rows (annual + 12 months) exist, evenly allocated by default. */
    @Transactional
    public void initializeYear(int year, BigDecimal annualBudget, String mode) {
        BigDecimal annual = annualBudget == null ? DEFAULT_ANNUAL : annualBudget;
        String m = validMode(mode) ? mode : BALANCED_PLANNING;

        BudgetConfig annualRow = getOrCreate(year, 0);
        annualRow.setTotalBudget(annual);
        annualRow.setAccountingMode(m);
        annualRow.setUpdatedAt(LocalDateTime.now());
        repo.save(annualRow);

        BigDecimal perMonth = annual.divide(BigDecimal.valueOf(12), 2, java.math.RoundingMode.HALF_UP);
        for (int month = 1; month <= 12; month++) {
            Optional<BudgetConfig> existing = repo.findByYearAndMonth(year, month);
            if (existing.isEmpty()) {
                BudgetConfig c = new BudgetConfig();
                c.setYear(year);
                c.setMonth(month);
                c.setTotalBudget(perMonth);
                c.setFixedExpenseReserve(BigDecimal.ZERO);
                c.setAccountingMode(m);
                c.setUpdatedAt(null); // auto-allocated, not manually customized
                repo.save(c);
            } else {
                BudgetConfig c = existing.get();
                c.setAccountingMode(m);
                repo.save(c);
            }
        }
    }

    public BudgetConfig config(int year, int month) {
        return getOrCreate(year, month);
    }

    public BigDecimal annualBudget(int year) {
        return Numbers.nz(getOrCreate(year, 0).getTotalBudget());
    }

    public BigDecimal monthlyBudget(int year, int month) {
        return Numbers.nz(getOrCreate(year, month).getTotalBudget());
    }

    public BigDecimal fixedReserve(int year, int month) {
        return Numbers.nz(getOrCreate(year, month).getFixedExpenseReserve());
    }

    public String mode(int year) {
        String m = getOrCreate(year, 0).getAccountingMode();
        return validMode(m) ? m : BALANCED_PLANNING;
    }

    public boolean validMode(String mode) {
        return PURE_TRACKING.equals(mode) || BALANCED_PLANNING.equals(mode) || STRICT_FRUGALITY.equals(mode);
    }

    /** PRD 3.1 - set the annual budget, then evenly initialize all non-customized months. */
    @Transactional
    public Map<String, Object> setAnnualBudget(int year, BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) throw new IllegalArgumentException("Annual budget must be positive");
        BudgetConfig annualRow = getOrCreate(year, 0);
        annualRow.setTotalBudget(Numbers.r2(amount));
        annualRow.setUpdatedAt(LocalDateTime.now());
        repo.save(annualRow);
        rebalance(year, false);
        return overview(year);
    }

    /** PRD 3.1 - customize one month, then re-allocate the remaining non-customized months. */
    @Transactional
    public Map<String, Object> setMonthlyBudget(int year, int month, BigDecimal amount, BigDecimal reserve) {
        if (month < 1 || month > 12) throw new IllegalArgumentException("Month must be 1..12");
        if (amount == null || amount.signum() <= 0) throw new IllegalArgumentException("Monthly budget must be positive");
        BudgetConfig row = getOrCreate(year, month);
        row.setTotalBudget(Numbers.r2(amount));
        if (reserve != null) row.setFixedExpenseReserve(Numbers.r2(reserve));
        row.setUpdatedAt(LocalDateTime.now()); // mark as manually customized
        repo.save(row);
        rebalance(year, true);
        return overview(year);
    }

    /** Reserve for rigid expenses (rent / mortgage); default 0. */
    @Transactional
    public void setFixedReserve(int year, int month, BigDecimal reserve) {
        BudgetConfig row = getOrCreate(year, month);
        row.setFixedExpenseReserve(Numbers.r2(Numbers.nz(reserve)));
        repo.save(row);
    }

    /** PRD 3.2 - mode is stored on every row of the year so the dashboard responds instantly. */
    @Transactional
    public void setMode(int year, String mode) {
        if (!validMode(mode)) throw new IllegalArgumentException("Unknown accounting mode: " + mode);
        for (BudgetConfig c : repo.findByYearOrderByMonthAsc(year)) {
            c.setAccountingMode(mode);
            repo.save(c);
        }
    }

    /**
     * Re-allocation of "suggested" amounts.
     * @param onlyRemaining true  -> only months from current month onwards (PRD: 当年剩余未过月份)
     *                     false -> all 12 months (when the annual budget itself is (re)set)
     */
    @Transactional
    public void rebalance(int year, boolean onlyRemaining) {
        BigDecimal annual = annualBudget(year);
        int currentMonth = LocalDate.now().getYear() == year ? LocalDate.now().getMonthValue() : 1;

        List<BudgetConfig> rows = repo.findByYearOrderByMonthAsc(year);
        Map<Integer, BudgetConfig> byMonth = new HashMap<>();
        for (BudgetConfig c : rows) if (c.getMonth() != null && c.getMonth() >= 1) byMonth.put(c.getMonth(), c);

        BigDecimal assigned = BigDecimal.ZERO;
        List<BudgetConfig> flexible = new ArrayList<>();
        for (int month = 1; month <= 12; month++) {
            BudgetConfig c = byMonth.computeIfAbsent(month, k -> getOrCreate(year, k));
            boolean past = onlyRemaining && month < currentMonth;
            boolean custom = c.getUpdatedAt() != null;
            if (past || custom) {
                assigned = assigned.add(Numbers.nz(c.getTotalBudget()));
            } else {
                flexible.add(c);
            }
        }
        if (flexible.isEmpty()) return;

        BigDecimal suggested = annual.subtract(assigned).divide(BigDecimal.valueOf(flexible.size()), 2, java.math.RoundingMode.HALF_UP);
        if (suggested.signum() < 0) suggested = BigDecimal.ZERO;
        // Put the rounding remainder on the last flexible month so the 12 months sum
        // up to the annual budget exactly when there is no over-allocation.
        BigDecimal remainder = annual.subtract(assigned)
                .subtract(suggested.multiply(BigDecimal.valueOf(flexible.size())));
        for (int i = 0; i < flexible.size(); i++) {
            BudgetConfig c = flexible.get(i);
            c.setTotalBudget(i == flexible.size() - 1 ? suggested.add(remainder) : suggested);
            c.setUpdatedAt(null); // still auto-allocated
            repo.save(c);
        }
    }

    /** Monthly allocation overview + over-allocation warning shown in the UI. */
    public Map<String, Object> overview(int year) {
        BigDecimal annual = annualBudget(year);
        List<Map<String, Object>> months = new ArrayList<>();
        BigDecimal sum = BigDecimal.ZERO;
        for (int month = 1; month <= 12; month++) {
            BudgetConfig c = getOrCreate(year, month);
            sum = sum.add(Numbers.nz(c.getTotalBudget()));
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("month", month);
            m.put("amount", Numbers.r2(c.getTotalBudget()));
            m.put("custom", c.getUpdatedAt() != null);
            m.put("fixedExpenseReserve", Numbers.r2(c.getFixedExpenseReserve()));
            months.add(m);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("year", year);
        out.put("annualBudget", Numbers.r2(annual));
        out.put("mode", mode(year));
        out.put("months", months);
        out.put("sumMonthlyBudgets", Numbers.r2(sum));
        out.put("difference", Numbers.r2(annual.subtract(sum)));
        out.put("overAllocated", sum.compareTo(annual) > 0);
        return out;
    }
}
