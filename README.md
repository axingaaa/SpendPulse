# SpendPulse — Intelligent Budget & Burn-Rate Analytics

> A zero-configuration, single-machine personal finance dashboard that answers one question after every purchase:
> **"At this pace, will I still be solvent at the end of the month?"**

Unlike a plain ledger app that only records transactions, SpendPulse applies a **financial-grade Burn Rate model**, a **daily consumption candlestick (K-line) chart**, and a **red / yellow / green capital health grid** to turn raw expenses into a live, forward-looking spending limit.

<img width="1692" height="1160" alt="image" src="https://github.com/user-attachments/assets/4fc57755-1ae1-4274-9d34-7458e8d58776" />


<!-- SCREENSHOT PLACEHOLDER: replace docs/screenshots/dashboard.png with a full-page screenshot of the dashboard -->

---

## Table of Contents

- [Highlights](#highlights)
- [Tech Stack & Architecture](#tech-stack--architecture)
- [Quick Start](#quick-start)
- [Core Algorithms](#core-algorithms)
- [Accounting Modes](#accounting-modes)
- [Database Schema](#database-schema)
- [REST API](#rest-api)
- [Reports & Idempotent Compensation](#reports--idempotent-compensation)
- [Demo Data & Resetting the Ledger](#demo-data--resetting-the-ledger)
- [Project Structure](#project-structure)
- [Troubleshooting](#troubleshooting)

---

## Highlights

| # | Feature | What it does |
|---|---------|--------------|
| 1 | **Capital Health Grid** | A large, colour-shifting card driven by the **Burn Index** (`spend ratio / time progress`): 🟢 sufficient, 🟢🟡 on pace, 🔴 critically fast. Shows the exact **"maximum you can spend per remaining day"**. |
| 2 | **Burn Rate Chart** | Ideal linear consumption (dashed) vs. actual cumulative elastic spend (solid, with area gradient) vs. a **weighted month-end forecast extension** (dashed). |
| 3 | **Daily Consumption K-Line** | Every day's transactions become an OHLC candle: `Open` = first purchase, `Close` = last purchase, `High` = largest single purchase (long upper shadow exposes impulsive spending), `Low` = smallest. Red bullish candle = over-budget day, green bearish candle = healthy day, plus a **MA5** line and a rich hover tooltip with that day's items. |
| 4 | **Three Accounting Modes** | `PURE_TRACKING`, `BALANCED_PLANNING`, `STRICT_FRUGALITY` — switching instantly changes the effective budget, warning thresholds and UI copy. |
| 5 | **Annual ↔ Monthly Budget Linkage** | Set an annual budget and all 12 months are evenly initialized; customize one month and the **remaining, not-yet-customized months are re-allocated** with an over-allocation warning. |
| 6 | **Zero-Config Persistence** | Embedded SQLite (`sqlite-jdbc` + Hibernate community dialect). The database file is created automatically at `./data/spendpulse.db`. No MySQL, no Redis, no Docker. |
| 7 | **No Frontend Build Step** | One static SPA served by Spring Boot, using Vue 3 + Tailwind CSS + Apache ECharts 5 from CDN. No Node.js / npm required. |
| 8 | **Self-Healing Reports** | `@Scheduled` daily / monthly reports plus an idempotent compensation pass on every dashboard load, so a laptop that is not running 24/7 never loses a report. |
| 9 | **One-Click Reset** | A prominent, double-confirmed "Clear demo data / Reset ledger" action in the top navigation. |

---

## Tech Stack & Architecture

| Layer | Choice |
|-------|--------|
| Runtime | Java 17+ |
| Framework | Spring Boot 3.4.0 (Maven), Spring Web, Spring Data JPA / Hibernate 6 |
| Database | Embedded SQLite via `org.xerial:sqlite-jdbc`, dialect `org.hibernate.community.dialect.SQLiteDialect` from `hibernate-community-dialects` |
| Scheduling | Spring `@Scheduled` (`0 0 22 * * ?` and `0 5 0 1 * ?`) |
| Frontend | `static/index.html` + `app.js` + `style.css`; Vue 3 (global build), Tailwind CSS (Play CDN), Apache ECharts 5 |
| Storage | `./data/spendpulse.db` — created on first launch |

```
Browser (Vue 3 SPA + ECharts)
        │  GET /api/dashboard, POST /api/expenses, ...
        ▼
Spring Boot 3 REST controller  ──►  AnalyticsService (Burn Index, SafeDaily, forecast, OHLC/MA5)
                               ──►  BudgetService   (annual/monthly linkage, modes)
                               ──►  ReportService   (@Scheduled + compensation)
                               ──►  Spring Data JPA repositories
                                          │
                                          ▼
                                  SQLite file ./data/spendpulse.db
```

`SpendPulseApplication.main()` creates `./data` before the DataSource is initialized. HikariCP is pinned to **one connection**, because SQLite is a single-writer engine — this avoids `SQLITE_BUSY / database is locked` under concurrent requests.

---

## Quick Start

### Prerequisites

- **JDK 17 or newer** (`java -version`)
- **Maven 3.8+** (`mvn -version`)
- Internet access on first launch only (for dependency download and the three frontend CDNs)

### Run

```bash
git clone <your-repo-url> spendpulse
cd spendpulse

mvn clean package -DskipTests
java -jar target/spendpulse-1.0.0.jar
```

Or simply:

```bash
mvn spring-boot:run
```

Then open **<http://localhost:8080>**.

On the very first launch the app creates `./data/spendpulse.db`, seeds 14 days of realistic demo transactions (plus one fixed rent payment), and generates the daily-report history — so all charts, the health grid and the report panel are populated immediately.

> To use a different port: `java -jar target/spendpulse-1.0.0.jar --server.port=9090`.

---

## Core Algorithms

Given a statistics day `d` in a month of `D` days:

| Variable | Formula |
|----------|---------|
| Time progress | `T_progress = d / D` |
| Fixed deduction | `max(fixed_expense_reserve, Σ fixed expenses occurred)` — "reserved **or** occurred", never double counted |
| Effective elastic budget (balanced) | `B_eff = monthly_budget − fixed_deduction` |
| Effective elastic budget (strict) | `B_eff = (monthly_budget − fixed_deduction) × 0.80` |
| Elastic spend | `S_var = Σ non-fixed expenses up to day d` |
| Spend ratio | `S_ratio = S_var / B_eff` |
| **Burn Index** | `I_burn = S_ratio / T_progress` |
| **Safe daily limit** | `max(0, (B_eff − S_var) / max(1, D − d))` |
| Forecast daily pace | `0.60 × (S_var / d) + 0.40 × (last-7-day average)` |
| Forecast month-end | `S_var + forecast_daily × (D − d)` → surplus / overspend |

### Health grid thresholds

| Status | Condition | Meaning |
|--------|-----------|---------|
| 🟢 `GREEN` | `I_burn < 0.90` | Spending slower than time; funds ample |
| 🟡 `YELLOW` | `0.90 ≤ I_burn ≤ 1.15` | On pace; keep steady |
| 🔴 `RED` | `I_burn > 1.15` **or** `S_var > B_eff` | Critically fast / already over the elastic budget |

Worked example from the spec: 3,000 budget on day 10 of 30 (`T_progress = 33.3%`) → GREEN below 900, YELLOW 900–1,150, RED above 1,150 (2,000 spent gives `I_burn = 2.0`).

`STRICT_FRUGALITY` tightens the thresholds to `0.80 / 1.00` and additionally converts the remaining elastic budget into equivalents of **¥20 cups of coffee** and **¥30 simple meals**.

### Candlestick mapping

| OHLC | Source |
|------|--------|
| Open | First transaction amount of the day |
| Close | Last transaction amount of the day |
| High | Largest single transaction of the day |
| Low | Smallest single transaction of the day |

No transaction → `Open = Close = High = Low = 0`. A day total above the **initial daily elastic allowance** (`B_eff / D`) renders a red bullish "warning" candle; otherwise a green bearish "healthy" candle. `MA5` is the 5-day moving average of daily totals. Because a single rent payment would flatten the whole chart, the default K-line series uses **elastic transactions only**; a toggle in the chart header switches to **all transactions including fixed bills** (both series are computed on the backend).

---

## Accounting Modes

| Mode | Behaviour |
|------|-----------|
| `PURE_TRACKING` (纯记账) | No red/yellow warnings. Health grid turns neutral blue/grey "自由记录中"; emphasis on category composition and the transaction list. |
| `BALANCED_PLANNING` (财务规划, default) | `B_eff = monthly_budget − fixed`, normal time-progress evaluation with the standard `0.90 / 1.15` thresholds. |
| `STRICT_FRUGALITY` (省吃俭用) | Forces a 20% savings cushion (`× 0.80`), tightens thresholds to `0.80 / 1.00`, and shows coffee / meal equivalents. |

---

## Database Schema

Four tables, created automatically by `spring.jpa.hibernate.ddl-auto=update`:

| Table | Key columns |
|-------|-------------|
| `budget_config` | `id`, `year`, `month` (`0` = annual row), `total_budget`, `fixed_expense_reserve`, `accounting_mode`, `updated_at` |
| `expense_record` | `id` (auto increment), `item_name`, `amount`, `category`, `is_fixed`, `expense_date`, `created_at` |
| `daily_report` | `id`, `report_date` (unique), `total_spent`, `tx_count`, `max_single_amount`, `safe_daily_limit_snapshot`, `health_status`, `summary_text` |
| `monthly_report` | `id`, `year_month` (unique), `budget_amount`, `actual_spent`, `variance_amount`, `green_days`, `yellow_days`, `red_days`, `top_category`, `summary_text` |

Implementation notes:
- `budget_config.updated_at != NULL` marks a **manually customized month**; auto-allocated months keep it `NULL`. This is how PRD 3.1's "months not manually customized" is represented without adding a fifth column.
- `daily_report.health_status` stays within `GREEN | YELLOW | RED`; in pure-tracking mode the neutral dashboard state is persisted as `GREEN`.
- `monthly_report.variance_amount` is positive for a surplus and negative for overspending.

Categories: `餐饮美食`, `交通出行`, `居家日用`, `服饰美容`, `休闲娱乐`, `学习提升`, `医疗健康`, `固定账单`, `其他`.

---

## REST API

| Method | Path | Description |
|--------|------|-------------|
| `GET` | `/api/dashboard?year=&month=` | Full aggregated snapshot (analytics, charts, ledger, reports, budget overview) + compensation check |
| `POST` | `/api/expenses` | Add an expense `{itemName, amount, category, isFixed, expenseDate}` |
| `DELETE` | `/api/expenses/{id}` | Delete a mis-recorded expense |
| `POST` | `/api/config/annual` | `{year, amount}` — set annual budget and re-allocate all non-custom months |
| `POST` | `/api/config/monthly` | `{year, month, amount, fixedExpenseReserve}` — customize a month, re-allocate remaining months |
| `POST` | `/api/config/mode` | `{mode}` — switch accounting mode |
| `POST` | `/api/reports/compensate` | Frontend-triggered compensation check |
| `POST` | `/api/reports/daily/{date}` | Regenerate a specific daily report |
| `POST` | `/api/reports/monthly/{yyyy-MM}` | Regenerate a specific monthly report |
| `POST` | `/api/reset` | Clear demo data / reset the ledger |

Example:

```bash
curl -X POST http://localhost:8080/api/expenses \
  -H "Content-Type: application/json" \
  -d '{"itemName":"Latte","amount":22,"category":"餐饮美食","isFixed":false}'
```

---

## Reports & Idempotent Compensation

- **`@Scheduled(cron = "0 0 22 * * ?")`** — 22:00 every day, writes `daily_report` for today (total, count, max single amount, SafeDaily snapshot, health status, generated Chinese commentary).
- **`@Scheduled(cron = "0 5 0 1 * ?")`** — 00:05 on the 1st, writes `monthly_report` for the previous month (budget, actual, variance, green/yellow/red day counts, top category, monthly check-up summary).
- **Compensation** — every `/api/dashboard` call (and the "🔄 补算报表" button) checks whether **yesterday's daily report** and **last month's monthly report** exist, and back-fills any missing daily reports from the earliest transaction date (bounded to the last two months). Upserts are keyed by the UNIQUE `report_date` / `year_month` indexes: find-by-key then insert-or-overwrite — the JPA equivalent of SQLite's `INSERT OR REPLACE`, so repeated runs never duplicate rows.

---

## Demo Data & Resetting the Ledger

`DemoDataInitializer` runs only when `expense_record` is empty:

- Annual budget **¥60,000**, current-month budget **¥5,000**, mode `BALANCED_PLANNING`, fixed-expense reserve **¥2,200**.
- **14 days × 2–4** realistic transactions (noodles, coffee, metro, supermarket, movies, books, …) plus **one fixed rent payment**.
- Amounts are normalized so the demo Burn Index lands near **1.08** — slightly fast, i.e. yellow / just touching the red line — making every visualization meaningful on first open.

Use **"🗑 清空演示数据 / 重置账本"** in the top bar (with a second confirmation) to delete all transactions and reports and reset the budgets to defaults. Note that the seed only runs at application startup, so resetting leaves a clean ledger.

---

## Project Structure

```
.
├── pom.xml
├── README.md
├── .gitignore
└── src/main
    ├── java/com/spendpulse
    │   ├── SpendPulseApplication.java
    │   ├── controller/ApiController.java
    │   ├── dto/AnalyticsResult.java
    │   ├── entity/{BudgetConfig,ExpenseRecord,DailyReport,MonthlyReport}.java
    │   ├── repository/  (4 Spring Data JPA repositories)
    │   ├── service/
    │   │   ├── AnalyticsService.java        # burn index, health grid, safe daily, forecast, OHLC/MA5
    │   │   ├── BudgetService.java           # annual/monthly linkage + modes
    │   │   ├── ExpenseService.java          # ledger writes
    │   │   ├── ReportService.java           # @Scheduled + idempotent compensation
    │   │   ├── DemoDataInitializer.java     # first-launch seed
    │   │   └── SystemService.java           # reset ledger
    │   └── util/Numbers.java
    └── resources
        ├── application.properties
        └── static/{index.html, app.js, style.css}
```

---

## Troubleshooting

| Symptom | Fix |
|---------|-----|
| Charts are blank / page looks unstyled | The three CDNs (Vue, Tailwind, ECharts) need internet access on first load; check the browser console. |
| `database is locked` | HikariCP is already pinned to 1 connection in `application.properties`; avoid opening the DB file with another writer. |
| `Unable to determine Dialect` / dialect class not found | Make sure `hibernate-community-dialects` resolved (managed by Spring Boot 3.4.0 → Hibernate 6.6.2.Final) and `mvn clean package` was run with JDK 17+. |
| Wants a fresh start | Stop the app, delete `./data/spendpulse.db`, restart (or use the in-app reset button). |
| Port 8080 busy | `java -jar target/spendpulse-1.0.0.jar --server.port=9090` |

---

## Screenshots

| View | Screenshot |
|------|------------|
| Full dashboard | ![dashboard placeholder](docs/screenshots/dashboard.png) |
| Health grid & burn chart | ![burn chart placeholder](docs/screenshots/burn-chart.png) |
| Candlestick + MA5 | ![kline placeholder](docs/screenshots/kline.png) |

<!-- Replace the three placeholder images under docs/screenshots/ before publishing. -->

---

Built with Java 17 · Spring Boot 3 · SQLite · Vue 3 · Apache ECharts 5.
