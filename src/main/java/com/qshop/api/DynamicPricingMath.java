package com.qshop.api;

import com.qshop.shop.DynamicPricing;

/**
 * 动态价格核心数学工具(纯 Java,服务端/客户端共享,可直接单元测试)。
 *
 * <p>批量交易采用<b>精确分段积分/求和</b>:一次性卖出 50,000 个煤炭所得总价与分 50 次每次卖出 1,000 个完全一致,
 * 杜绝"一次性囤货绕过动态降价"漏洞。</p>
 */
public final class DynamicPricingMath {

    private static final double EXP_EPS = 1e-12D;

    private DynamicPricingMath() {
    }

    /** 计算单次交易计入动态价格的交易量增量:按交易次数累计(每次交易计 1)。 */
    public static int volumePerUnit(DynamicPricing cfg, int itemsPerUnit) {
        return 1;
    }

    /** 整数货币模式下对动态价格产生的小数向上取整;开启小数时按货币小数位四舍五入。 */
    private static double roundDynamicPrice(double raw, int decimals) {
        int d = CurrencyMath.clampDecimals(decimals);
        if (d == 0) {
            return CurrencyMath.ceilInteger(raw);
        }
        return CurrencyMath.round(raw, d);
    }

    /** 计算在当前累计交易量 {@code currentVolume} 下的瞬时价格倍率(已钳制在 [min, max])。 */
    public static double unitMultiplier(DynamicPricing cfg, int sign, long currentVolume) {
        if (cfg == null || !cfg.isActive() || sign == 0) {
            return 1.0D;
        }
        long vol = Math.max(0L, currentVolume);
        double rate = cfg.stepPercent / 100.0D;
        double minM = Math.max(0.0001D, cfg.minMultiplier);
        double maxM = Math.max(minM, cfg.maxMultiplier);
        double raw;
        if (cfg.mode == DynamicPricing.CurveMode.EXPONENTIAL) {
            double base = expBase(rate, sign);
            raw = Math.pow(base, (double) vol / (double) cfg.stepVolume);
        } else {
            long steps = Math.floorDiv(vol, cfg.stepVolume);
            raw = 1.0D + sign * (double) steps * rate;
        }
        return clamp(raw, minM, maxM);
    }

    /** 计算在当前累计交易量下的瞬时单价(按货币小数位舍入)。 */
    public static double currentUnitPrice(double baseUnitPrice, int decimals,
                                          DynamicPricing cfg, int sign, long currentVolume) {
        if (!Double.isFinite(baseUnitPrice) || baseUnitPrice <= CurrencyMath.EPSILON) {
            return 0D;
        }
        if (cfg == null || !cfg.isActive()) {
            return CurrencyMath.round(baseUnitPrice, decimals);
        }
        double mult = unitMultiplier(cfg, sign, currentVolume);
        return roundDynamicPrice(baseUnitPrice * mult, decimals);
    }

    /**
     * 计算从 {@code startVolume} 起连续交易 {@code units} 个单位(每单位增加 {@code volumePerUnit} 交易量)
     * 时的全部单位倍率总和 {@code sum_{k=0}^{units-1} multiplier(startVolume + k * volumePerUnit)}。
     */
    public static double totalMultiplierSum(DynamicPricing cfg, int sign,
                                            long startVolume, int units, int volumePerUnit) {
        if (units <= 0) {
            return 0D;
        }
        if (cfg == null || !cfg.isActive() || sign == 0) {
            return units;
        }
        long vol = Math.max(0L, startVolume);
        int vpu = Math.max(1, volumePerUnit);
        double rate = cfg.stepPercent / 100.0D;
        double minM = Math.max(0.0001D, cfg.minMultiplier);
        double maxM = Math.max(minM, cfg.maxMultiplier);

        if (cfg.mode == DynamicPricing.CurveMode.EXPONENTIAL) {
            return exponentialMultiplierSum(cfg.stepVolume, rate, minM, maxM, sign, vol, units, vpu);
        }
        return stepMultiplierSum(cfg.stepVolume, rate, minM, maxM, sign, vol, units, vpu);
    }

    /** 计算连续交易 {@code units} 个单位后的精确总金额(已按货币精度舍入)。 */
    public static double totalAmount(double baseUnitPrice, int decimals,
                                     DynamicPricing cfg, int sign,
                                     long startVolume, int units, int volumePerUnit) {
        if (units <= 0 || !Double.isFinite(baseUnitPrice) || baseUnitPrice <= CurrencyMath.EPSILON) {
            return 0D;
        }
        if (cfg == null || !cfg.isActive()) {
            return CurrencyMath.multiply(baseUnitPrice, units, decimals);
        }
        double multSum = totalMultiplierSum(cfg, sign, startVolume, units, volumePerUnit);
        return roundDynamicPrice(baseUnitPrice * multSum, decimals);
    }

    /**
     * 在给定余额 {@code balance} 下,结合动态价格计算最多可负担的交易单位数(上限 {@code maxCap})。
     * 通过二分查找精确求解,同时兼容涨价与降价曲线。
     */
    public static int maxAffordableUnits(double balance, double baseUnitPrice, int decimals,
                                         DynamicPricing cfg, int sign,
                                         long startVolume, int volumePerUnit, int maxCap) {
        if (maxCap <= 0 || !Double.isFinite(balance) || balance <= CurrencyMath.EPSILON) {
            return 0;
        }
        if (!Double.isFinite(baseUnitPrice) || baseUnitPrice <= CurrencyMath.EPSILON) {
            return maxCap;
        }
        if (cfg == null || !cfg.isActive()) {
            long plain = CurrencyMath.maxAffordableUnits(balance, baseUnitPrice);
            return (int) Math.min(maxCap, Math.min(plain, Integer.MAX_VALUE));
        }
        double firstCost = totalAmount(baseUnitPrice, decimals, cfg, sign, startVolume, 1, volumePerUnit);
        if (!CurrencyMath.hasAtLeast(balance, firstCost)) {
            return 0;
        }
        double minUnitCost = Math.max(1e-9D, baseUnitPrice * Math.max(0.0001D, cfg.minMultiplier));
        long optimistic = CurrencyMath.maxAffordableUnits(balance, minUnitCost);
        int hi = (int) Math.min(maxCap, Math.min(Math.max(1L, optimistic + 1L), Integer.MAX_VALUE));
        int lo = 1;
        while (lo < hi) {
            int mid = lo + (hi - lo + 1) / 2;
            double cost = totalAmount(baseUnitPrice, decimals, cfg, sign, startVolume, mid, volumePerUnit);
            if (CurrencyMath.hasAtLeast(balance, cost)) {
                lo = mid;
            } else {
                hi = mid - 1;
            }
        }
        return lo;
    }

    private static double stepMultiplierSum(long stepVolume, double rate, double minM, double maxM,
                                            int sign, long startVolume, int units, int vpu) {
        double sum = 0D;
        long v = startVolume;
        long remaining = units;
        long step = Math.max(1L, stepVolume);
        int safetyGuard = 0;

        while (remaining > 0L) {
            long s = Math.floorDiv(v, step);
            double raw = 1.0D + sign * (double) s * rate;
            if (sign < 0 && raw <= minM + EXP_EPS) {
                sum += remaining * minM;
                break;
            }
            if (sign > 0 && raw >= maxM - EXP_EPS) {
                sum += remaining * maxM;
                break;
            }
            double clamped = clamp(raw, minM, maxM);
            // 算出从当前 v 起有多少个连续单位仍落在同一个阶梯桶 s 中
            long bucketEndExclusive = (s + 1L) * step;
            long countInBucket = 1L + (bucketEndExclusive - 1L - v) / vpu;
            long take = Math.min(remaining, Math.max(1L, countInBucket));
            sum += take * clamped;
            remaining -= take;
            v += take * (long) vpu;

            if (++safetyGuard > 200_000 && remaining > 0L) {
                // 极端极小步长兜底:用梯形均值近似剩余未触顶区间,防止 CPU 卡死
                double startRaw = clamp(1.0D + sign * (double) Math.floorDiv(v, step) * rate, minM, maxM);
                long endV = v + (remaining - 1L) * (long) vpu;
                double endRaw = clamp(1.0D + sign * (double) Math.floorDiv(endV, step) * rate, minM, maxM);
                sum += remaining * 0.5D * (startRaw + endRaw);
                break;
            }
        }
        return sum;
    }

    private static double exponentialMultiplierSum(long stepVolume, double rate, double minM, double maxM,
                                                   int sign, long startVolume, int units, int vpu) {
        double base = expBase(rate, sign);
        double invStep = 1.0D / (double) Math.max(1L, stepVolume);
        double a = Math.pow(base, (double) startVolume * invStep);
        double q = Math.pow(base, (double) vpu * invStep);

        if (Math.abs(q - 1.0D) < EXP_EPS) {
            return units * clamp(a, minM, maxM);
        }

        double lnQ = Math.log(q);
        // 找到离开入口钳制区间的起始索引 kStart, 以及进入出口钳制区间的起始索引 kEnd
        int kStart = 0;
        int kEnd = units;
        double entryBound;
        double exitBound;

        if (sign < 0) {
            // 严格递减: 可能先高于 maxM, 中间在 (minM, maxM], 最后 <= minM
            entryBound = maxM;
            exitBound = minM;
            if (a > maxM) {
                double kf = Math.log(maxM / a) / lnQ;
                kStart = (int) Math.min(units, Math.max(0L, (long) Math.ceil(kf)));
            }
            if (a <= minM) {
                kEnd = 0;
            } else {
                double kf = Math.log(minM / a) / lnQ;
                kEnd = (int) Math.min(units, Math.max(0L, (long) Math.ceil(kf)));
            }
        } else {
            // 严格递增: 可能先低于 minM, 中间在 [minM, maxM), 最后 >= maxM
            entryBound = minM;
            exitBound = maxM;
            if (a < minM) {
                double kf = Math.log(minM / a) / lnQ;
                kStart = (int) Math.min(units, Math.max(0L, (long) Math.ceil(kf)));
            }
            if (a >= maxM) {
                kEnd = 0;
            } else {
                double kf = Math.log(maxM / a) / lnQ;
                kEnd = (int) Math.min(units, Math.max(0L, (long) Math.ceil(kf)));
            }
        }

        // 微调浮点边界误差(最多调整 1 格确保精确)
        while (kStart > 0 && isWithinOrPastEntry(a * Math.pow(q, kStart - 1), sign, minM, maxM)) {
            kStart--;
        }
        while (kStart < units && !isWithinOrPastEntry(a * Math.pow(q, kStart), sign, minM, maxM)) {
            kStart++;
        }
        while (kEnd > kStart && isAtOrPastExit(a * Math.pow(q, kEnd - 1), sign, minM, maxM)) {
            kEnd--;
        }
        while (kEnd < units && !isAtOrPastExit(a * Math.pow(q, kEnd), sign, minM, maxM)) {
            kEnd++;
        }
        if (kEnd < kStart) {
            kEnd = kStart;
        }

        double sum = 0D;
        if (kStart > 0) {
            sum += kStart * entryBound;
        }
        int midCount = kEnd - kStart;
        if (midCount > 0) {
            double firstMid = a * Math.pow(q, kStart);
            sum += firstMid * (1.0D - Math.pow(q, midCount)) / (1.0D - q);
        }
        int tailCount = units - kEnd;
        if (tailCount > 0) {
            sum += tailCount * exitBound;
        }
        return sum;
    }

    private static boolean isWithinOrPastEntry(double raw, int sign, double minM, double maxM) {
        return sign < 0 ? raw <= maxM : raw >= minM;
    }

    private static boolean isAtOrPastExit(double raw, int sign, double minM, double maxM) {
        return sign < 0 ? raw <= minM : raw >= maxM;
    }

    private static double expBase(double rate, int sign) {
        if (sign < 0) {
            return rate < 1.0D ? Math.max(1e-6D, 1.0D - rate) : Math.exp(-rate);
        }
        return 1.0D + rate;
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }
}
