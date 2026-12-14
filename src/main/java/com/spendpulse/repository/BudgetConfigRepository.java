package com.spendpulse.repository;

import com.spendpulse.entity.BudgetConfig;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BudgetConfigRepository extends JpaRepository<BudgetConfig, Long> {

    Optional<BudgetConfig> findByYearAndMonth(Integer year, Integer month);

    List<BudgetConfig> findByYearOrderByMonthAsc(Integer year);

    void deleteByYear(Integer year);
}
