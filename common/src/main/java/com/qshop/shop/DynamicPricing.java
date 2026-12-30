package com.qshop.shop;

import com.qshop.api.RandomMarketEngine;

/**
 * 交易条目的动态定价配置(纯数据模型,客户端/服务端共用,无 Minecraft 运行时依赖)。
 *
 * <p>支持三种模式:
 * <ul>
 *   <li>{@link CurveMode#STEP}: 线性阶梯,随累计交易次数按阶梯增减;</li>
 *   <li>{@link CurveMode#EXPONENTIAL}: 平滑指数,随累计交易次数指数缩放;</li>
 *   <li>{@link CurveMode#RANDOM}: 随机市场波动,按设定周期({@link RandomInterval})在上下限倍率区间内随机漫步并记录历史走势。</li>
 * </ul></p>
 */
public class DynamicPricing {

    public enum CurveMode {
        /** 线性阶梯:每累计 stepVolume 次交易,倍率线性增减 stepPercent% */
        STEP,
        /** 平滑指数:每累计 stepVolume 次交易,倍率按 (1 ± stepPercent%) 指数缩放 */
        EXPONENTIAL,
        /** 随机市场波动:按刷新周期在 [minMultiplier, maxMultiplier] 之间随机涨跌 */
        RANDOM;

        public static CurveMode fromName(String name) {
            if (name == null) return STEP;
            try {
                return valueOf(name.trim().toUpperCase(java.util.Locale.ROOT));
            } catch (Exception e) {
                return STEP;
            }
        }
    }

    public enum RandomInterval {
        /** 每 1 个游戏小时(1000 ticks,约现实 50 秒) */
        MINECRAFT_HOUR,
        /** 每 1 个游戏日(24000 ticks,跟随主世界重置时刻) */
        MINECRAFT_DAY,
        /** 每现实 10 分钟 */
        REAL_10M,
        /** 每现实 30 分钟 */
        REAL_30M,
        /** 每现实 1 小时 */
        REAL_1H,
        /** 每现实 6 小时 */
        REAL_6H,
        /** 每现实 24 小时 */
        REAL_24H;

        public static RandomInterval fromName(String name) {
            if (name == null) return MINECRAFT_DAY;
            try {
                return valueOf(name.trim().toUpperCase(java.util.Locale.ROOT));
            } catch (Exception e) {
                return MINECRAFT_DAY;
            }
        }
    }

    public enum Scope {
        /** 全服共享交易量 */
        GLOBAL,
        /** 玩家个人独立交易量 */
        PLAYER;

        public static Scope fromName(String name) {
            if (name == null) return GLOBAL;
            try {
                return valueOf(name.trim().toUpperCase(java.util.Locale.ROOT));
            } catch (Exception e) {
                return GLOBAL;
            }
        }
    }

    public enum Direction {
        /** 自动:玩家付出货币(BUY)随交易量涨价,玩家获得货币(SELL)随交易量降价;随机模式下为双向均衡波动 */
        AUTO,
        /** 强制降价(随机模式下偏跌波动) */
        DECREASE,
        /** 强制涨价(随机模式下偏涨波动) */
        INCREASE;

        public static Direction fromName(String name) {
            if (name == null) return AUTO;
            try {
                return valueOf(name.trim().toUpperCase(java.util.Locale.ROOT));
            } catch (Exception e) {
                return AUTO;
            }
        }
    }

    public enum CountBy {
        /** 历史字段保留以兼容旧存档(当前统一按交易次数累计) */
        ITEMS,
        /** 按交易次数(单位)累计 */
        UNITS;

        public static CountBy fromName(String name) {
            if (name == null) return UNITS;
            try {
                return valueOf(name.trim().toUpperCase(java.util.Locale.ROOT));
            } catch (Exception e) {
                return UNITS;
            }
        }
    }

    public enum ResetMode {
        /** 跟随交易条目的 reset 周期 */
        FOLLOW_LIMIT,
        NEVER,
        DAILY,
        WEEKLY,
        MONTHLY;

        public static ResetMode fromName(String name) {
            if (name == null) return FOLLOW_LIMIT;
            try {
                return valueOf(name.trim().toUpperCase(java.util.Locale.ROOT));
            } catch (Exception e) {
                return FOLLOW_LIMIT;
            }
        }
    }

    public boolean enabled = false;
    public CurveMode mode = CurveMode.STEP;
    public Scope scope = Scope.GLOBAL;
    public Direction direction = Direction.AUTO;
    public CountBy countBy = CountBy.UNITS;
    /** 每变化一个步长所需的累计交易次数(仅 STEP / EXPONENTIAL 使用) */
    public long stepVolume = 1000L;
    /** 每步长变化百分比 / 随机模式下单次最大涨跌幅百分比(如 15.0 表示 ±15%) */
    public double stepPercent = 5.0D;
    /** 最低倍率下限(如 0.5 表示最低降到原价 50%) */
    public double minMultiplier = 0.1D;
    /** 最高倍率上限(如 2.0 表示最高涨到原价 200%) */
    public double maxMultiplier = 5.0D;
    /** 交易量重置周期(STEP / EXPONENTIAL) */
    public ResetMode reset = ResetMode.FOLLOW_LIMIT;
    /** 随机市场行情刷新周期(RANDOM) */
    public RandomInterval randomInterval = RandomInterval.MINECRAFT_DAY;
    /** 随机市场下交易量对价格的影响幅度%(每累计 stepVolume 次交易推动价格倍率增减该百分比, 0 表示不受交易量影响) */
    public double randomVolumeImpactPercent = 0.0D;

    /** Select one quoted currency on the player's PAY or REWARD side. AUTO only accepts unambiguous recipes. */
    public String quoteSide = "AUTO";
    public String quoteCurrency = "";
    public boolean randomV2 = false;

    /** Blank keeps the legacy per-entry behavior. The server resolves all policy by this explicit ID. */
    public String marketId = "";
    public int marketUnitsPerTrade = 1;

    public boolean hasMarketLink() { return marketId != null && !marketId.isBlank(); }

    public boolean validMarketLink() {
        return com.qshop.market.MarketLinkRules.validId(marketId)
                && com.qshop.market.MarketLinkRules.validWeight(marketUnitsPerTrade)
                && direction != null && direction != Direction.AUTO
                && ("PAY".equals(quoteSide) || "REWARD".equals(quoteSide))
                && quoteCurrency != null && !quoteCurrency.isBlank();
    }

    /** Copy the group's policy for one quote; never allow local bounds, clock or impact to override it. */
    public DynamicPricing forMarketQuote(DynamicPricing group) {
        DynamicPricing copy = group.copy();
        copy.enabled = true;
        copy.mode = CurveMode.RANDOM;
        copy.scope = Scope.GLOBAL;
        copy.randomV2 = true;
        copy.marketId = marketId;
        copy.marketUnitsPerTrade = marketUnitsPerTrade;
        copy.direction = direction;
        copy.quoteSide = quoteSide;
        copy.quoteCurrency = quoteCurrency;
        return copy;
    }
    private static final RandomMarketEngine.Params V2_DEFAULTS = RandomMarketEngine.Params.defaults();
    public long referenceUnits = V2_DEFAULTS.referenceUnits();
    public int maxPeriods = V2_DEFAULTS.maxPeriods();
    public double maxImpactPercent = V2_DEFAULTS.maxImpactPercent();
    public int idleGrace = V2_DEFAULTS.idleGrace();
    public double idleGainPercent = V2_DEFAULTS.idleGainPercent();
    public double idleCapPercent = V2_DEFAULTS.idleCapPercent();
    public double periodCapPercent = V2_DEFAULTS.periodCapPercent();
    public double totalCapPercent = V2_DEFAULTS.totalCapPercent();

    public RandomMarketEngine.Params marketParams() {
        return new RandomMarketEngine.Params(referenceUnits, maxPeriods, maxImpactPercent, idleGrace, idleGainPercent, idleCapPercent, periodCapPercent, totalCapPercent);
    }

    public boolean isRandomMode() {
        return enabled && mode == CurveMode.RANDOM;
    }

    /** 随机模式下是否启用了交易量对市场价格的推动效果。 */
    public boolean hasRandomVolumeImpact() {
        return isRandomMode() && stepVolume > 0L
                && Double.isFinite(randomVolumeImpactPercent) && randomVolumeImpactPercent > 1e-6D;
    }

    public boolean isActive() {
        if (!enabled || !Double.isFinite(stepPercent) || stepPercent < 0D
                || (stepPercent == 0D && !(randomV2 && mode == CurveMode.RANDOM))) {
            return false;
        }
        if (mode == CurveMode.RANDOM) {
            return maxMultiplier > minMultiplier + 1e-6D;
        }
        return stepVolume > 0L;
    }

    /** 校验并钳制所有字段到合法范围。 */
    public void sanitize() {
        marketId = marketId == null ? "" : marketId.trim();
        quoteSide = quoteSide == null ? "AUTO" : quoteSide.trim().toUpperCase(java.util.Locale.ROOT);
        quoteCurrency = quoteCurrency == null ? "" : quoteCurrency.trim();
        if (quoteSide.length() > 16) quoteSide = "INVALID";
        if (quoteCurrency.length() > 256) { quoteCurrency = ""; quoteSide = "INVALID"; }
        countBy = CountBy.UNITS;
        RandomMarketEngine.Params safe = marketParams();
        referenceUnits = safe.referenceUnits();
        maxPeriods = safe.maxPeriods();
        maxImpactPercent = safe.maxImpactPercent();
        idleGrace = safe.idleGrace();
        idleGainPercent = safe.idleGainPercent();
        idleCapPercent = safe.idleCapPercent();
        periodCapPercent = safe.periodCapPercent();
        totalCapPercent = safe.totalCapPercent();
        if (mode == null) mode = CurveMode.STEP;
        if (scope == null) scope = Scope.GLOBAL;
        if (direction == null) direction = Direction.AUTO;
        if (reset == null) reset = ResetMode.FOLLOW_LIMIT;
        if (randomInterval == null) randomInterval = RandomInterval.MINECRAFT_DAY;
        if (stepVolume < 1L) stepVolume = 1L;
        if (!Double.isFinite(stepPercent) || stepPercent < 0D) stepPercent = 0D;
        if (stepPercent > 1000D) stepPercent = 1000D;
        if (!Double.isFinite(randomVolumeImpactPercent) || randomVolumeImpactPercent < 0D) randomVolumeImpactPercent = 0D;
        if (randomVolumeImpactPercent > 500D) randomVolumeImpactPercent = 500D;
        if (!Double.isFinite(minMultiplier) || minMultiplier < 0.0001D) minMultiplier = 0.0001D;
        if (minMultiplier > 100D) minMultiplier = 100D;
        if (!Double.isFinite(maxMultiplier) || maxMultiplier < minMultiplier) maxMultiplier = Math.max(minMultiplier, 1.0D);
        if (maxMultiplier > 1000D) maxMultiplier = 1000D;
    }

    /**
     * 计算价格变化方向符号(+1 涨价 / -1 降价)。
     *
     * @param isPaySide true 表示玩家付出货币(BUY 等), false 表示玩家获得货币(SELL 等)
     */
    public int effectiveSign(boolean isPaySide) {
        Direction dir = direction == null ? Direction.AUTO : direction;
        return switch (dir) {
            case DECREASE -> -1;
            case INCREASE -> 1;
            case AUTO -> isPaySide ? 1 : -1;
        };
    }

    public DynamicPricing copy() {
        DynamicPricing c = new DynamicPricing();
        c.enabled = enabled;
        c.marketId = marketId;
        c.marketUnitsPerTrade = marketUnitsPerTrade;
        c.quoteSide = quoteSide;
        c.quoteCurrency = quoteCurrency;
        c.randomV2 = randomV2;
        c.referenceUnits = referenceUnits;
        c.maxPeriods = maxPeriods;
        c.maxImpactPercent = maxImpactPercent;
        c.idleGrace = idleGrace;
        c.idleGainPercent = idleGainPercent;
        c.idleCapPercent = idleCapPercent;
        c.periodCapPercent = periodCapPercent;
        c.totalCapPercent = totalCapPercent;
        c.mode = mode == null ? CurveMode.STEP : mode;
        c.scope = scope == null ? Scope.GLOBAL : scope;
        c.direction = direction == null ? Direction.AUTO : direction;
        c.countBy = countBy == null ? CountBy.UNITS : countBy;
        c.stepVolume = stepVolume;
        c.stepPercent = stepPercent;
        c.minMultiplier = minMultiplier;
        c.maxMultiplier = maxMultiplier;
        c.reset = reset == null ? ResetMode.FOLLOW_LIMIT : reset;
        c.randomInterval = randomInterval == null ? RandomInterval.MINECRAFT_DAY : randomInterval;
        c.randomVolumeImpactPercent = randomVolumeImpactPercent;
        c.sanitize();
        return c;
    }
}
