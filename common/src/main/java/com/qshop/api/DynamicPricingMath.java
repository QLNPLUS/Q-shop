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
        if (cfg != null && cfg.hasMarketLink() &&
                com.qshop.market.MarketLinkRules.validWeight(cfg.marketUnitsPerTrade)) return cfg.marketUnitsPerTrade;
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
        return unitMultiplier(cfg, sign, currentVolume, 1.0D);
    }

    /**
     * 计算瞬时价格倍率(同时支持交易量曲线与 {@link DynamicPricing.CurveMode#RANDOM} 随机市场行情)。
     */
    public static double unitMultiplier(DynamicPricing cfg, int sign, long currentVolume, double marketMultiplier) {
        if (cfg == null || !cfg.isActive()) {
            return 1.0D;
        }
        double minM = Math.max(0.0001D, cfg.minMultiplier);
        double maxM = Math.max(minM, cfg.maxMultiplier);
        if (cfg.mode == DynamicPricing.CurveMode.RANDOM) {
            double m = Double.isFinite(marketMultiplier) && marketMultiplier > 0D ? marketMultiplier : 1.0D;
            return clamp(m, minM, maxM);
        }
        if (sign == 0) {
            return 1.0D;
        }
        long vol = Math.max(0L, currentVolume);
        double rate = cfg.stepPercent / 100.0D;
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

    /**
     * 随机市场波动单步演进(带温和均值回归的几何随机漫步,确定性由 {@code seed} 决定)。
     */
    public static double nextRandomMultiplier(DynamicPricing cfg, double prevMultiplier, long seed) {
        if (cfg == null || !cfg.isActive()) {
            return 1.0D;
        }
        double minM = Math.max(0.0001D, cfg.minMultiplier);
        double maxM = Math.max(minM, cfg.maxMultiplier);
        double prev = clamp(Double.isFinite(prevMultiplier) && prevMultiplier > 0D ? prevMultiplier : 1.0D, minM, maxM);
        double maxDelta = Math.max(0.005D, Math.min(2.0D, cfg.stepPercent / 100.0D));
        long z = seed + 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        z = z ^ (z >>> 31);
        double u = (z >>> 11) * 0x1.0p-53;
        double anchor = clamp(1.0D, minM, maxM);
        double delta;
        DynamicPricing.Direction dir = cfg.direction == null ? DynamicPricing.Direction.AUTO : cfg.direction;
        if (dir == DynamicPricing.Direction.INCREASE) {
            // 偏涨:约 74% 概率上涨,26% 概率小幅回调
            delta = (u * 1.35D - 0.35D) * maxDelta + (anchor - prev) * 0.05D;
        } else if (dir == DynamicPricing.Direction.DECREASE) {
            // 偏跌:约 74% 概率下跌,26% 概率小幅反弹
            delta = (u * 1.35D - 1.0D) * maxDelta + (anchor - prev) * 0.05D;
        } else {
            // 双向均衡随机漫步 + 温和均值回归,呈现自然股票波浪
            delta = (u * 2.0D - 1.0D) * maxDelta + (anchor - prev) * 0.12D;
        }
        double raw = prev * Math.max(0.05D, 1.0D + delta);
        double rounded = Math.round(raw * 10000.0D) / 10000.0D;
        return clamp(rounded, minM, maxM);
    }

    /**
     * 计算随机市场模式下执行 {@code tradedVolume} 次交易后被供需推动的新市场倍率(已钳制在 [min, max])。
     * {@code sign > 0} 买盘推高价格, {@code sign < 0} 卖盘压低价格。
     */
    public static double randomPostTradeMultiplier(DynamicPricing cfg, int sign,
                                                   double currentMarketMultiplier, long tradedVolume) {
        if (cfg == null || !cfg.isActive()) {
            return 1.0D;
        }
        double minM = Math.max(0.0001D, cfg.minMultiplier);
        double maxM = Math.max(minM, cfg.maxMultiplier);
        double cur = clamp(Double.isFinite(currentMarketMultiplier) && currentMarketMultiplier > 0D
                ? currentMarketMultiplier : 1.0D, minM, maxM);
        if (!cfg.hasRandomVolumeImpact() || sign == 0 || tradedVolume <= 0L) {
            return cur;
        }
        double shift = sign * (cfg.randomVolumeImpactPercent / 100.0D)
                * ((double) tradedVolume / (double) Math.max(1L, cfg.stepVolume));
        // This is an internal multiplier, not a currency amount. Do not erase tiny trades.
        return clamp(cur + shift, minM, maxM);
    }

    /** 计算在当前累计交易量下的瞬时单价(按货币小数位舍入)。 */
    public static double currentUnitPrice(double baseUnitPrice, int decimals,
                                          DynamicPricing cfg, int sign, long currentVolume) {
        return currentUnitPrice(baseUnitPrice, decimals, cfg, sign, currentVolume, 1.0D);
    }

    /** 计算瞬时单价(同时支持随机市场行情倍率)。 */
    public static double currentUnitPrice(double baseUnitPrice, int decimals,
                                          DynamicPricing cfg, int sign, long currentVolume, double marketMultiplier) {
        if (!Double.isFinite(baseUnitPrice) || baseUnitPrice <= CurrencyMath.EPSILON) {
            return 0D;
        }
        if (cfg == null || !cfg.isActive()) {
            return CurrencyMath.round(baseUnitPrice, decimals);
        }
        double mult = unitMultiplier(cfg, sign, currentVolume, marketMultiplier);
        return roundDynamicPrice(baseUnitPrice * mult, decimals);
    }

    /**
     * 计算从 {@code startVolume} 起连续交易 {@code units} 个单位(每单位增加 {@code volumePerUnit} 交易量)
     * 时的全部单位倍率总和 {@code sum_{k=0}^{units-1} multiplier(startVolume + k * volumePerUnit)}。
     */
    public static double totalMultiplierSum(DynamicPricing cfg, int sign,
                                            long startVolume, int units, int volumePerUnit) {
        return totalMultiplierSum(cfg, sign, startVolume, units, volumePerUnit, 1.0D);
    }

    /** 计算连续交易 {@code units} 个单位的倍率总和(随机模式下全额按当前市场倍率结算)。 */
    public static double totalMultiplierSum(DynamicPricing cfg, int sign,
                                            long startVolume, int units, int volumePerUnit, double marketMultiplier) {
        if (units <= 0) {
            return 0D;
        }
        if (cfg == null || !cfg.isActive()) {
            return units;
        }
        if (cfg.mode == DynamicPricing.CurveMode.RANDOM) {
            double startM = unitMultiplier(cfg, sign, startVolume, marketMultiplier);
            if (!cfg.hasRandomVolumeImpact() || sign == 0 || units <= 1) {
                return units * startM;
            }
            double minM = Math.max(0.0001D, cfg.minMultiplier);
            double maxM = Math.max(minM, cfg.maxMultiplier);
            int vpu = Math.max(1, volumePerUnit);
            double slope = (cfg.randomVolumeImpactPercent / 100.0D)
                    * ((double) vpu / (double) Math.max(1L, cfg.stepVolume));
            return randomVolumeImpactSum(startM, slope, minM, maxM, sign, units);
        }
        if (sign == 0) {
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
        return totalAmount(baseUnitPrice, decimals, cfg, sign, startVolume, units, volumePerUnit, 1.0D);
    }

    /** 计算连续交易 {@code units} 个单位后的精确总金额(同时支持随机市场行情倍率)。 */
    public static double totalAmount(double baseUnitPrice, int decimals,
                                     DynamicPricing cfg, int sign,
                                     long startVolume, int units, int volumePerUnit, double marketMultiplier) {
        if (units <= 0 || !Double.isFinite(baseUnitPrice) || baseUnitPrice <= CurrencyMath.EPSILON) {
            return 0D;
        }
        if (cfg == null || !cfg.isActive()) {
            return CurrencyMath.multiply(baseUnitPrice, units, decimals);
        }
        double multSum = totalMultiplierSum(cfg, sign, startVolume, units, volumePerUnit, marketMultiplier);
        return roundDynamicPrice(baseUnitPrice * multSum, decimals);
    }

    /**
     * 在给定余额 {@code balance} 下,结合动态价格计算最多可负担的交易单位数(上限 {@code maxCap})。
     * 通过二分查找精确求解,同时兼容涨价、降价与随机行情曲线。
     */
    public static int maxAffordableUnits(double balance, double baseUnitPrice, int decimals,
                                         DynamicPricing cfg, int sign,
                                         long startVolume, int volumePerUnit, int maxCap) {
        return maxAffordableUnits(balance, baseUnitPrice, decimals, cfg, sign, startVolume, volumePerUnit, maxCap, 1.0D);
    }

    public static int maxAffordableUnits(double balance, double baseUnitPrice, int decimals,
                                         DynamicPricing cfg, int sign,
                                         long startVolume, int volumePerUnit, int maxCap, double marketMultiplier) {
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
        double firstCost = totalAmount(baseUnitPrice, decimals, cfg, sign, startVolume, 1, volumePerUnit, marketMultiplier);
        if (!CurrencyMath.hasAtLeast(balance, firstCost)) {
            return 0;
        }
        double minUnitCost = Math.max(1e-9D, baseUnitPrice * Math.max(0.0001D, cfg.minMultiplier));
        long optimistic = CurrencyMath.maxAffordableUnits(balance, minUnitCost);
        int hi = (int) Math.min(maxCap, Math.min(Math.max(1L, optimistic + 1L), Integer.MAX_VALUE));
        int lo = 1;
        while (lo < hi) {
            int mid = lo + (hi - lo + 1) / 2;
            double cost = totalAmount(baseUnitPrice, decimals, cfg, sign, startVolume, mid, volumePerUnit, marketMultiplier);
            if (CurrencyMath.hasAtLeast(balance, cost)) {
                lo = mid;
            } else {
                hi = mid - 1;
            }
        }
        return lo;
    }

    private static double randomVolumeImpactSum(double startM, double slope,
                                                double minM, double maxM, int sign, int units) {
        if (!(slope > 0.0D) || sign == 0) {
            return units * startM;
        }
        double bound = sign > 0 ? maxM : minM;
        double dist = sign > 0 ? (bound - startM) : (startM - bound);
        if (dist <= 0.0D) {
            return units * bound;
        }
        // Bound in floating point before narrowing: for tiny rates dist/slope can exceed Long.MAX_VALUE.
        long rampCount = (long) Math.min((double)units, Math.floor(dist / slope) + 1.0D);
        double rampSum = rampCount * startM + sign * slope * (rampCount * (rampCount - 1.0D) / 2.0D);
        long clampedCount = (long) units - rampCount;
        return rampSum + clampedCount * bound;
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
