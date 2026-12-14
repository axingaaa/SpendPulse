package com.spendpulse.dto;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Complete analytics snapshot consumed by the dashboard and by report generation. */
public class AnalyticsResult {

    public int year;
    public int month;
    public int statDay;
    public int daysInMonth;
    public String statDate;
    public String mode;

    public BigDecimal monthlyBudget = BigDecimal.ZERO;
    public BigDecimal annualBudget = BigDecimal.ZERO;
    public BigDecimal fixedReserve = BigDecimal.ZERO;
    public BigDecimal fixedOccurred = BigDecimal.ZERO;
    public BigDecimal fixedDeduction = BigDecimal.ZERO;
    public BigDecimal effectiveElasticBudget = BigDecimal.ZERO;

    public BigDecimal elasticSpent = BigDecimal.ZERO;
    public BigDecimal monthTotalSpent = BigDecimal.ZERO;
    public int monthTxCount;

    public double timeProgress;
    public double spendRatio;
    public double burnIndex;

    public String healthStatus = "GREEN";
    public String healthTitle = "";
    public String healthHint = "";

    public BigDecimal safeDailyLimit = BigDecimal.ZERO;
    public BigDecimal currentDailyPace = BigDecimal.ZERO;
    public BigDecimal last7DailyPace = BigDecimal.ZERO;
    public BigDecimal forecastDaily = BigDecimal.ZERO;
    public BigDecimal forecastElasticTotal = BigDecimal.ZERO;
    public BigDecimal forecastVariance = BigDecimal.ZERO;      // vs effective elastic budget
    public BigDecimal forecastMonthEndVariance = BigDecimal.ZERO; // vs full monthly budget
    public BigDecimal forecastTotalSpent = BigDecimal.ZERO;
    public BigDecimal remainingElastic = BigDecimal.ZERO;
    public BigDecimal initialDailyBudget = BigDecimal.ZERO;

    // strict-frugality equivalents
    public int coffeeCups;
    public int simpleMeals;
    public double savingsCushionRate;

    // yearly progress
    public BigDecimal yearSpent = BigDecimal.ZERO;
    public BigDecimal yearRemaining = BigDecimal.ZERO;
    public double yearUsageRate;

    // charts
    public List<String> burnLabels = new ArrayList<>();
    public List<BigDecimal> idealLine = new ArrayList<>();
    public List<BigDecimal> actualLine = new ArrayList<>();   // null after statDay
    public List<BigDecimal> forecastLine = new ArrayList<>(); // null before statDay
    public List<Map<String, Object>> candlesticks = new ArrayList<>();      // elastic only (default)
    public List<BigDecimal> ma5 = new ArrayList<>();
    public List<Map<String, Object>> candlesticksAll = new ArrayList<>();   // includes fixed bills
    public List<BigDecimal> ma5All = new ArrayList<>();
    public List<Map<String, Object>> dailyTotals = new ArrayList<>();
    public Map<String, BigDecimal> categoryBreakdown = new LinkedHashMap<>();
    public Map<String, Object> budgetOverview;
}
