package com.spendpulse.controller;

import com.spendpulse.dto.AnalyticsResult;
import com.spendpulse.entity.ExpenseRecord;
import com.spendpulse.repository.ExpenseRecordRepository;
import com.spendpulse.service.*;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/** Single REST surface for the static SPA. */
@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class ApiController {

    private final AnalyticsService analytics;
    private final BudgetService budgetService;
    private final ExpenseService expenseService;
    private final ExpenseRecordRepository expenseRepo;
    private final ReportService reportService;
    private final SystemService systemService;

    public ApiController(AnalyticsService analytics, BudgetService budgetService,
                         ExpenseService expenseService, ExpenseRecordRepository expenseRepo,
                         ReportService reportService, SystemService systemService) {
        this.analytics = analytics;
        this.budgetService = budgetService;
        this.expenseService = expenseService;
        this.expenseRepo = expenseRepo;
        this.reportService = reportService;
        this.systemService = systemService;
    }

    /**
     * One aggregated payload for the whole dashboard.
     * Also runs the PRD 3.5 idempotent compensation check on every call.
     */
    @GetMapping("/dashboard")
    public Map<String, Object> dashboard(@RequestParam(required = false) Integer year,
                                         @RequestParam(required = false) Integer month) {
        LocalDate today = LocalDate.now();
        int y = year == null ? today.getYear() : year;
        int m = month == null ? today.getMonthValue() : month;
        int d = (y == today.getYear() && m == today.getMonthValue())
                ? today.getDayOfMonth() : LocalDate.of(y, m, 1).lengthOfMonth();

        int compensated = reportService.compensate();
        AnalyticsResult result = analytics.compute(y, m, d);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("analytics", result);
        out.put("recentExpenses", expenseRepo.findTop60ByOrderByExpenseDateDescIdDesc());
        out.put("dailyReports", reportService.recentDaily());
        out.put("monthlyReports", reportService.recentMonthly());
        out.put("categories", ExpenseService.CATEGORIES);
        out.put("compensatedReports", compensated);
        out.put("serverTime", LocalDate.now().toString());
        return out;
    }

    @PostMapping("/expenses")
    public ResponseEntity<Map<String, Object>> addExpense(@RequestBody Map<String, Object> body) {
        BigDecimal amount = decimal(body.get("amount"));
        LocalDate date = body.get("expenseDate") == null || String.valueOf(body.get("expenseDate")).isBlank()
                ? LocalDate.now() : LocalDate.parse(String.valueOf(body.get("expenseDate")));
        ExpenseRecord e = expenseService.add(
                str(body.get("itemName")), amount, str(body.get("category")),
                Boolean.TRUE.equals(body.get("isFixed")), date);
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("ok", true, "id", e.getId()));
    }

    @DeleteMapping("/expenses/{id}")
    public Map<String, Object> deleteExpense(@PathVariable Long id) {
        expenseService.delete(id);
        return Map.of("ok", true);
    }

    @PostMapping("/config/annual")
    public Map<String, Object> setAnnual(@RequestBody Map<String, Object> body) {
        int y = body.get("year") == null ? LocalDate.now().getYear() : Integer.parseInt(str(body.get("year")));
        return budgetService.setAnnualBudget(y, decimal(body.get("amount")));
    }

    @PostMapping("/config/monthly")
    public Map<String, Object> setMonthly(@RequestBody Map<String, Object> body) {
        int y = body.get("year") == null ? LocalDate.now().getYear() : Integer.parseInt(str(body.get("year")));
        int m = body.get("month") == null ? LocalDate.now().getMonthValue() : Integer.parseInt(str(body.get("month")));
        return budgetService.setMonthlyBudget(y, m, decimal(body.get("amount")),
                body.get("fixedExpenseReserve") == null ? null : decimal(body.get("fixedExpenseReserve")));
    }

    @PostMapping("/config/mode")
    public Map<String, Object> setMode(@RequestBody Map<String, Object> body) {
        int y = body.get("year") == null ? LocalDate.now().getYear() : Integer.parseInt(str(body.get("year")));
        budgetService.setMode(y, str(body.get("mode")));
        return Map.of("ok", true, "mode", str(body.get("mode")));
    }

    /** Frontend-triggered compensation check (PRD 3.5). */
    @PostMapping("/reports/compensate")
    public Map<String, Object> compensate() {
        return Map.of("ok", true, "created", reportService.compensate());
    }

    /** Manual regeneration of a specific daily / monthly report, useful for verification. */
    @PostMapping("/reports/daily/{date}")
    public Map<String, Object> regenerateDaily(@PathVariable String date) {
        reportService.generateDaily(LocalDate.parse(date));
        return Map.of("ok", true);
    }

    @PostMapping("/reports/monthly/{yearMonth}")
    public Map<String, Object> regenerateMonthly(@PathVariable String yearMonth) {
        reportService.generateMonthly(java.time.YearMonth.parse(yearMonth));
        return Map.of("ok", true);
    }

    @PostMapping("/reset")
    public Map<String, Object> reset() {
        systemService.resetLedger();
        return Map.of("ok", true, "message", "Ledger cleared. Budget reset to 60,000 / 5,000 per month.");
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> handleBadRequest(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage() == null ? "Bad request" : e.getMessage()));
    }

    private static String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    private static BigDecimal decimal(Object o) {
        if (o == null) return null;
        try {
            return new BigDecimal(String.valueOf(o));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid number: " + o);
        }
    }
}
