package com.spendpulse.service;

import com.spendpulse.repository.BudgetConfigRepository;
import com.spendpulse.repository.DailyReportRepository;
import com.spendpulse.repository.ExpenseRecordRepository;
import com.spendpulse.repository.MonthlyReportRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

/** "Clear demo data / reset ledger" action from the top navigation bar. */
@Service
public class SystemService {

    private final ExpenseRecordRepository expenseRepo;
    private final DailyReportRepository dailyRepo;
    private final MonthlyReportRepository monthlyRepo;
    private final BudgetConfigRepository budgetRepo;
    private final BudgetService budgetService;

    public SystemService(ExpenseRecordRepository expenseRepo, DailyReportRepository dailyRepo,
                         MonthlyReportRepository monthlyRepo, BudgetConfigRepository budgetRepo,
                         BudgetService budgetService) {
        this.expenseRepo = expenseRepo;
        this.dailyRepo = dailyRepo;
        this.monthlyRepo = monthlyRepo;
        this.budgetRepo = budgetRepo;
        this.budgetService = budgetService;
    }

    @Transactional
    public void resetLedger() {
        // Batch deletes are flushed immediately, so re-initializing budget rows in the
        // same transaction cannot collide with the (year, month) unique constraint.
        expenseRepo.deleteAllInBatch();
        dailyRepo.deleteAllInBatch();
        monthlyRepo.deleteAllInBatch();
        budgetRepo.deleteAllInBatch();
        budgetService.initializeYear(LocalDate.now().getYear(),
                BudgetService.DEFAULT_ANNUAL, BudgetService.BALANCED_PLANNING);
    }
}
