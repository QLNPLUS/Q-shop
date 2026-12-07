package com.qshop.shop;

/**
 * 交易条目的动态定价配置(纯数据模型,客户端/服务端共用,无 Minecraft 运行时依赖)。
 *
 * <p>随着交易量累计,价格按阶梯({@link CurveMode#STEP})或指数({@link CurveMode#EXPONENTIAL})
 * 曲线动态变化,并钳制在 [{@link #minMultiplier}, {@link #maxMultiplier}] 之间;
 * 周期重置默认跟随条目的限购重置周期({@link ResetMode#FOLLOW_LIMIT})。</p>
 */
public class DynamicPricing {

    public enum CurveMode {
        /** 线性阶梯:每累计 stepVolume 个交易量,倍率线性增减 stepPercent% */
        STEP,
        /** 平滑指数:每累计 stepVolume 个交易量,倍率按 (1 ± stepPercent%) 指数缩放 */
        EXPONENTIAL;

        public static CurveMode fromName(String name) {
            if (name == null) return STEP;
            try {
                return valueOf(name.trim().toUpperCase(java.util.Locale.ROOT));
            } catch (Exception e) {
                return STEP;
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
        /** 自动:玩家付出货币(BUY)随交易量涨价,玩家获得货币(SELL)随交易量降价 */
        AUTO,
        /** 强制降价(越卖/越买越便宜) */
        DECREASE,
        /** 强制涨价(越卖/越买越贵) */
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
        /** 按物品总数累计(例如卖 50,000 个煤炭) */
        ITEMS,
        /** 按交易次数(单位)累计 */
        UNITS;

        public static CountBy fromName(String name) {
            if (name == null) return ITEMS;
            try {
                return valueOf(name.trim().toUpperCase(java.util.Locale.ROOT));
            } catch (Exception e) {
                return ITEMS;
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
    public CountBy countBy = CountBy.ITEMS;
    /** 每变化一个步长所需的累计交易量(物品数或交易次数) */
    public long stepVolume = 1000L;
    /** 每步长变化百分比(如 5.0 表示 5%) */
    public double stepPercent = 5.0D;
    /** 最低倍率下限(如 0.1 表示最低降到原价 10%) */
    public double minMultiplier = 0.1D;
    /** 最高倍率上限(如 5.0 表示最高涨到原价 500%) */
    public double maxMultiplier = 5.0D;
    /** 交易量重置周期 */
    public ResetMode reset = ResetMode.FOLLOW_LIMIT;

    public boolean isActive() {
        return enabled && stepVolume > 0L && Double.isFinite(stepPercent) && stepPercent > 0D;
    }

    /** 校验并钳制所有字段到合法范围。 */
    public void sanitize() {
        if (mode == null) mode = CurveMode.STEP;
        if (scope == null) scope = Scope.GLOBAL;
        if (direction == null) direction = Direction.AUTO;
        if (countBy == null) countBy = CountBy.ITEMS;
        if (reset == null) reset = ResetMode.FOLLOW_LIMIT;
        if (stepVolume < 1L) stepVolume = 1L;
        if (!Double.isFinite(stepPercent) || stepPercent < 0D) stepPercent = 0D;
        if (stepPercent > 1000D) stepPercent = 1000D;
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
        c.mode = mode == null ? CurveMode.STEP : mode;
        c.scope = scope == null ? Scope.GLOBAL : scope;
        c.direction = direction == null ? Direction.AUTO : direction;
        c.countBy = countBy == null ? CountBy.ITEMS : countBy;
        c.stepVolume = stepVolume;
        c.stepPercent = stepPercent;
        c.minMultiplier = minMultiplier;
        c.maxMultiplier = maxMultiplier;
        c.reset = reset == null ? ResetMode.FOLLOW_LIMIT : reset;
        c.sanitize();
        return c;
    }
}
