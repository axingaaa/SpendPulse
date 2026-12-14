package com.spendpulse.util;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Defensive decimal helpers (SQLite NUMERIC has no fixed scale). */
public final class Numbers {

    private Numbers() {}

    public static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    /** Round to 2 decimals, HALF_UP - all money exposed to the UI passes through here. */
    public static BigDecimal r2(BigDecimal v) {
        return nz(v).setScale(2, RoundingMode.HALF_UP);
    }

    public static BigDecimal div(BigDecimal a, BigDecimal b) {
        if (b == null || b.compareTo(BigDecimal.ZERO) == 0) return BigDecimal.ZERO;
        return nz(a).divide(b, 8, RoundingMode.HALF_UP);
    }

    public static double ratio(BigDecimal a, BigDecimal b) {
        return div(a, b).doubleValue();
    }

    public static BigDecimal max(BigDecimal a, BigDecimal b) {
        return nz(a).max(nz(b));
    }

    public static BigDecimal min(BigDecimal a, BigDecimal b) {
        return nz(a).min(nz(b));
    }

    public static BigDecimal sum(Iterable<BigDecimal> values) {
        BigDecimal total = BigDecimal.ZERO;
        for (BigDecimal v : values) total = total.add(nz(v));
        return total;
    }
}
