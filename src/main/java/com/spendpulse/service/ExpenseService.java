package com.spendpulse.service;

import com.spendpulse.entity.ExpenseRecord;
import com.spendpulse.repository.ExpenseRecordRepository;
import com.spendpulse.util.Numbers;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Ledger write operations. All derived metrics are recomputed on the next dashboard call. */
@Service
public class ExpenseService {

    public static final List<String> CATEGORIES = List.of(
            "餐饮美食", "交通出行", "居家日用", "服饰美容",
            "休闲娱乐", "学习提升", "医疗健康", "固定账单", "其他");

    private final ExpenseRecordRepository repo;

    public ExpenseService(ExpenseRecordRepository repo) {
        this.repo = repo;
    }

    @Transactional
    public ExpenseRecord add(String itemName, BigDecimal amount, String category,
                             Boolean isFixed, LocalDate expenseDate) {
        if (itemName == null || itemName.isBlank()) throw new IllegalArgumentException("Item name is required");
        if (amount == null || amount.signum() <= 0) throw new IllegalArgumentException("Amount must be greater than 0");
        String cat = (category == null || category.isBlank()) ? "其他" : category;
        if (!CATEGORIES.contains(cat)) throw new IllegalArgumentException("Unknown category: " + cat);

        ExpenseRecord e = new ExpenseRecord();
        e.setItemName(itemName.trim().length() > 128 ? itemName.trim().substring(0, 128) : itemName.trim());
        e.setAmount(Numbers.r2(amount));
        e.setCategory(cat);
        e.setIsFixed(Boolean.TRUE.equals(isFixed));
        e.setExpenseDate(expenseDate == null ? LocalDate.now() : expenseDate);
        e.setCreatedAt(LocalDateTime.now());
        return repo.save(e);
    }

    @Transactional
    public void delete(Long id) {
        if (id == null || !repo.existsById(id)) throw new IllegalArgumentException("Expense not found: " + id);
        repo.deleteById(id);
    }

    @Transactional
    public void clearAll() {
        repo.deleteAll();
    }
}
