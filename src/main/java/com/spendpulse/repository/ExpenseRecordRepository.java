package com.spendpulse.repository;

import com.spendpulse.entity.ExpenseRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface ExpenseRecordRepository extends JpaRepository<ExpenseRecord, Long> {

    List<ExpenseRecord> findByExpenseDateBetweenOrderByExpenseDateAscIdAsc(LocalDate start, LocalDate end);

    List<ExpenseRecord> findByExpenseDateOrderByIdAsc(LocalDate date);

    List<ExpenseRecord> findTop60ByOrderByExpenseDateDescIdDesc();

    /** Earliest transaction date, used to bound the report back-fill window. */
    List<ExpenseRecord> findTop1ByOrderByExpenseDateAsc();
}
