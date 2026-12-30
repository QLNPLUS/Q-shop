package com.qshop.api;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/**
 * Precision-safe arithmetic and formatting helpers for QShop currencies.
 *
 * <p>Balances and prices stay {@code double} in public APIs and NBT for backward
 * compatibility, while calculations go through {@link BigDecimal} to avoid IEEE 754
 * artifacts such as {@code 0.1 + 0.2 = 0.30000000000000004} or
 * {@code (long)(0.3 / 0.1) = 2}.</p>
 */
public final class CurrencyMath {

    public static final int DEFAULT_DECIMALS = 2;
    public static final int MAX_DECIMALS = 4;
    public static final double EPSILON = 1e-9D;
    private static final BigDecimal EPSILON_BD = BigDecimal.valueOf(EPSILON);

    private CurrencyMath() {
    }

    public static int clampDecimals(int decimals) {
        return Math.max(0, Math.min(MAX_DECIMALS, decimals));
    }

    /** Rounds a finite value to {@code decimals} places and snaps dust near zero to {@code 0}. */
    public static double round(double value, int decimals) {
        if (!Double.isFinite(value) || Math.abs(value) < EPSILON) {
            return 0D;
        }
        double rounded = BigDecimal.valueOf(value)
                .setScale(clampDecimals(decimals), RoundingMode.HALF_UP)
                .doubleValue();
        return Math.abs(rounded) < EPSILON ? 0D : rounded;
    }

    /**
     * Rounds a positive finite value UP to the next integer while eliminating tiny IEEE 754 noise
     * (e.g. {@code 10.000000000000002 -> 10}, {@code 10.01 -> 11}, {@code 0.1 -> 1}, {@code 0 -> 0}).
     */
    public static double ceilInteger(double value) {
        if (!Double.isFinite(value) || value <= EPSILON) {
            return 0D;
        }
        BigDecimal cleaned = BigDecimal.valueOf(value).setScale(6, RoundingMode.HALF_UP);
        if (cleaned.compareTo(BigDecimal.ZERO) <= 0) {
            return 0D;
        }
        return cleaned.setScale(0, RoundingMode.CEILING).doubleValue();
    }

    public static double normalize(double value) {
        return round(value, MAX_DECIMALS);
    }

    public static double add(double a, double b, int decimals) {
        if (!Double.isFinite(a)) a = 0D;
        if (!Double.isFinite(b)) b = 0D;
        BigDecimal sum = BigDecimal.valueOf(a).add(BigDecimal.valueOf(b));
        double rounded = sum.setScale(clampDecimals(decimals), RoundingMode.HALF_UP).doubleValue();
        return Math.abs(rounded) < EPSILON ? 0D : rounded;
    }

    public static double subtract(double a, double b, int decimals) {
        if (!Double.isFinite(a)) a = 0D;
        if (!Double.isFinite(b)) b = 0D;
        BigDecimal diff = BigDecimal.valueOf(a).subtract(BigDecimal.valueOf(b));
        double rounded = diff.setScale(clampDecimals(decimals), RoundingMode.HALF_UP).doubleValue();
        return Math.abs(rounded) < EPSILON ? 0D : rounded;
    }

    public static double multiply(double unitPrice, long units, int decimals) {
        if (!Double.isFinite(unitPrice) || units <= 0L || Math.abs(unitPrice) < EPSILON) {
            return 0D;
        }
        BigDecimal total = BigDecimal.valueOf(unitPrice).multiply(BigDecimal.valueOf(units));
        double rounded = total.setScale(clampDecimals(decimals), RoundingMode.HALF_UP).doubleValue();
        return Math.abs(rounded) < EPSILON ? 0D : rounded;
    }

    public static double multiply(double a, double b, int decimals) {
        if (!Double.isFinite(a) || !Double.isFinite(b) || Math.abs(a) < EPSILON || Math.abs(b) < EPSILON) {
            return 0D;
        }
        BigDecimal total = BigDecimal.valueOf(a).multiply(BigDecimal.valueOf(b));
        double rounded = total.setScale(clampDecimals(decimals), RoundingMode.HALF_UP).doubleValue();
        return Math.abs(rounded) < EPSILON ? 0D : rounded;
    }

    public static boolean hasAtLeast(double balance, double cost) {
        if (!Double.isFinite(cost) || cost <= EPSILON) {
            return true;
        }
        if (!Double.isFinite(balance)) {
            return false;
        }
        return balance + EPSILON >= cost;
    }

    /**
     * Exact maximum integral units affordable for {@code balance} at {@code unitPrice}.
     * Fixes floating-point division drift such as {@code 0.3 / 0.1 = 2.9999999999999996}.
     */
    public static long maxAffordableUnits(double balance, double unitPrice) {
        if (!Double.isFinite(unitPrice) || unitPrice <= EPSILON) {
            return Long.MAX_VALUE;
        }
        if (!Double.isFinite(balance) || balance <= EPSILON) {
            return 0L;
        }
        BigDecimal bal = BigDecimal.valueOf(balance).add(EPSILON_BD);
        BigDecimal price = BigDecimal.valueOf(unitPrice);
        BigDecimal quotient = bal.divideToIntegralValue(price);
        if (quotient.compareTo(BigDecimal.ZERO) <= 0) {
            return 0L;
        }
        BigDecimal maxLong = BigDecimal.valueOf(Long.MAX_VALUE);
        if (quotient.compareTo(maxLong) >= 0) {
            return Long.MAX_VALUE;
        }
        return quotient.longValue();
    }

    /**
     * Clean decimal string with up to {@code maxDecimals} fractional digits and no trailing zeroes
     * or scientific notation (e.g. {@code 1.50 -> "1.5"}, {@code 5.00 -> "5"}).
     */
    public static String formatNumber(double value, int maxDecimals) {
        if (!Double.isFinite(value) || Math.abs(value) < EPSILON) {
            return "0";
        }
        BigDecimal bd = BigDecimal.valueOf(value)
                .setScale(clampDecimals(maxDecimals), RoundingMode.HALF_UP)
                .stripTrailingZeros();
        if (bd.compareTo(BigDecimal.ZERO) == 0) {
            return "0";
        }
        return bd.toPlainString();
    }

    public static String formatNumber(double value) {
        return formatNumber(value, MAX_DECIMALS);
    }

    /** Compact K/M/B display for large values; clean decimal formatting below 1,000. */
    public static String compactNumber(double value, int maxDecimals) {
        if (!Double.isFinite(value) || Math.abs(value) < EPSILON) {
            return "0";
        }
        double abs = Math.abs(value);
        if (abs >= 1_000_000_000D) {
            return oneDecimal(value / 1_000_000_000D) + "B";
        }
        if (abs >= 1_000_000D) {
            return oneDecimal(value / 1_000_000D) + "M";
        }
        if (abs >= 1_000D) {
            return oneDecimal(value / 1_000D) + "K";
        }
        return formatNumber(value, maxDecimals);
    }

    public static String compactNumber(double value) {
        return compactNumber(value, MAX_DECIMALS);
    }

    private static String oneDecimal(double v) {
        String s = String.format(Locale.ROOT, "%.1f", v);
        return s.endsWith(".0") ? s.substring(0, s.length() - 2) : s;
    }

    /** Input box regex allowing non-negative decimals up to {@code decimals} fractional digits. */
    public static String priceInputRegex(int decimals) {
        int d = clampDecimals(decimals);
        if (d == 0) {
            return "\\d{0,9}";
        }
        return "\\d{0,9}(\\.\\d{0," + d + "})?";
    }
}
