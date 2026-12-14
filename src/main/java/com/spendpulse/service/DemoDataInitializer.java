package com.spendpulse.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;

/**
 * PRD 4 - first-launch demo seed.
 *
 * Only runs when expense_record is empty. Generates 14 days of 2~4 realistic
 * transactions (plus one fixed rent payment) tuned so that the Burn Index lands
 * slightly fast (YELLOW / just touching the RED line), making every chart, the
 * health grid and the daily-report list meaningful on the very first page load.
 */
@Component
public class DemoDataInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataInitializer.class);
    private static final BigDecimal RENT = new BigDecimal("2200");
    private static final double TARGET_BURN_INDEX = 1.08;
    private static final int SEED_DAYS = 14;

    private static final String[][] TEMPLATES = {
            {"牛肉面", "餐饮美食", "28"}, {"便利店早餐", "餐饮美食", "12"},
            {"拿铁咖啡", "餐饮美食", "22"}, {"外卖午餐", "餐饮美食", "33"},
            {"水果酸奶", "餐饮美食", "25"}, {"公司楼下简餐", "餐饮美食", "30"},
            {"地铁通勤", "交通出行", "6"}, {"打车回家", "交通出行", "32"},
            {"共享单车", "交通出行", "3"}, {"公交", "交通出行", "4"},
            {"超市日用", "居家日用", "58"}, {"纸巾洗衣液", "居家日用", "36"},
            {"纯棉T恤", "服饰美容", "89"}, {"面膜", "服饰美容", "45"},
            {"电影票", "休闲娱乐", "42"}, {"周末桌游", "休闲娱乐", "68"},
            {"技术书", "学习提升", "56"}, {"线上课程", "学习提升", "99"},
            {"感冒药", "医疗健康", "28"}, {"同事聚餐", "餐饮美食", "76"},
            {"早餐豆浆油条", "餐饮美食", "9"}, {"咖啡豆", "居家日用", "48"}
    };

    private final ExpenseService expenseService;
    private final BudgetService budgetService;
    private final ReportService reportService;
    private final com.spendpulse.repository.ExpenseRecordRepository expenseRepo;
    private final com.spendpulse.repository.BudgetConfigRepository budgetRepo;

    public DemoDataInitializer(ExpenseService expenseService, BudgetService budgetService,
                               ReportService reportService,
                               com.spendpulse.repository.ExpenseRecordRepository expenseRepo,
                               com.spendpulse.repository.BudgetConfigRepository budgetRepo) {
        this.expenseService = expenseService;
        this.budgetService = budgetService;
        this.reportService = reportService;
        this.expenseRepo = expenseRepo;
        this.budgetRepo = budgetRepo;
    }

    @Override
    public void run(String... args) {
        LocalDate today = LocalDate.now();
        int year = today.getYear();

        // A reset ledger keeps its (freshly initialized) budget rows but has no expenses:
        // the annual row acts as the "already initialized / demo must not come back" marker.
        if (expenseRepo.count() > 0 || budgetRepo.findByYearAndMonth(year, 0).isPresent()) {
            reportService.compensate(); // still back-fill anything missed while the app was closed
            return;
        }

        int month = today.getMonthValue();
        int D = today.lengthOfMonth();

        budgetService.initializeYear(year, BudgetService.DEFAULT_ANNUAL, BudgetService.BALANCED_PLANNING);
        // PRD 4: annual 60,000 / current month 5,000 / BALANCED_PLANNING
        budgetService.setMonthlyBudget(year, month, BudgetService.DEFAULT_MONTHLY, RENT);

        // Effective elastic budget = 5000 - 2200 (reserve OR occurred rent) = 2800
        BigDecimal effective = BudgetService.DEFAULT_MONTHLY.subtract(RENT);
        // Target elastic spend so that Burn Index ~= 1.08 (slightly fast) on the current day
        BigDecimal targetPerDay = effective.multiply(BigDecimal.valueOf(TARGET_BURN_INDEX))
                .divide(BigDecimal.valueOf(D), 4, RoundingMode.HALF_UP);

        Random rnd = new Random(20261214L);
        List<LocalDate> days = new ArrayList<>();
        for (int i = SEED_DAYS - 1; i >= 0; i--) days.add(today.minusDays(i));

        // Build all elastic items first so their total can be normalized to the target velocity
        List<SeedItem> items = new ArrayList<>();
        LocalDate rentDate = null;
        for (LocalDate day : days) {
            int count = 2 + rnd.nextInt(3); // 2~4 transactions per day
            Set<Integer> used = new HashSet<>();
            for (int k = 0; k < count; k++) {
                int idx;
                do { idx = rnd.nextInt(TEMPLATES.length); } while (!used.add(idx) && used.size() < TEMPLATES.length);
                String[] t = TEMPLATES[idx];
                BigDecimal raw = new BigDecimal(t[2]).multiply(
                        BigDecimal.valueOf(0.8 + rnd.nextDouble() * 0.5)); // +/- variation
                items.add(new SeedItem(day, t[0], t[1], raw.setScale(2, RoundingMode.HALF_UP)));
            }
            if (rentDate == null && day.getYear() == year && day.getMonthValue() == month) rentDate = day;
        }
        if (rentDate == null) rentDate = today;

        BigDecimal rawTotal = BigDecimal.ZERO;
        for (SeedItem it : items) rawTotal = rawTotal.add(it.amount);
        BigDecimal desiredTotal = targetPerDay.multiply(BigDecimal.valueOf(days.size()));
        BigDecimal factor = desiredTotal.divide(rawTotal, 8, RoundingMode.HALF_UP);

        BigDecimal allocated = BigDecimal.ZERO;
        for (int i = 0; i < items.size(); i++) {
            SeedItem it = items.get(i);
            BigDecimal amount = (i == items.size() - 1)
                    ? desiredTotal.subtract(allocated)
                    : it.amount.multiply(factor).setScale(2, RoundingMode.HALF_UP);
            allocated = allocated.add(amount);
            expenseService.add(it.name, amount, it.category, false, it.date);
        }

        // One fixed rigid rent payment (excluded from elastic burn-rate, deducted from total budget)
        expenseService.add("本月房租", RENT, "固定账单", true, rentDate);

        reportService.compensate(); // populate the daily-report list immediately
        log.info("SpendPulse demo seed ready: {} elastic transactions + 1 fixed rent, {} annual / {} monthly, target burn index {}",
                items.size(), BudgetService.DEFAULT_ANNUAL, BudgetService.DEFAULT_MONTHLY, TARGET_BURN_INDEX);
    }

    private static final class SeedItem {
        final LocalDate date;
        final String name;
        final String category;
        final BigDecimal amount;
        SeedItem(LocalDate date, String name, String category, BigDecimal amount) {
            this.date = date;
            this.name = name;
            this.category = category;
            this.amount = amount;
        }
    }
}
