package com.qshop.ftb;

import com.qshop.QShopMod;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.ResourceLocation;

import java.util.Locale;
import java.math.BigDecimal;
import java.math.RoundingMode;
import com.qshop.api.CurrencyMath;
import com.qshop.currency.CurrencyRegistry;

/**
 * FTB Quests 集成入口(完全可选,运行时未安装 FTB Quests 时静默跳过)。
 * <p>参考 SDMShop 的 MoneyTask / MoneyReward 实现,为 QShop 提供两个自定义类型:
 * <ul>
 *   <li><b>任务 qshop:money</b> —— 攒够指定货币余额:进度 = 从钱包扣入任务的货币量(消耗资源)。</li>
 *   <li><b>奖励 qshop:money</b> —— 领取时向玩家钱包发放指定货币(+ 可选随机加成)。</li>
 * </ul>
 * 货币可在 FTB Quests 的配置界面里填写货币 id,留空使用 QShop 默认(第一种)货币。
 * <p>注册时机:mod 构造阶段(FTB Quests 的 quest 文件在世界加载时才会解析,远晚于构造)。
 * 注册代码内的 FTB 类引用全部位于被 try 保护的代码路径中,FTB 缺失时只抛
 * NoClassDefFoundError 并跳过,不会影响 QShop 本体。
 */
public final class QShopFtb {

    private QShopFtb() {
    }

    /** Called only when Fabric Loader has discovered FTB Quests, before any world loads. */
    public static void register() {
        var loader = FabricLoader.getInstance();
        if (!loader.isModLoaded("ftbquests") || !loader.isModLoaded("ftblibrary") || !loader.isModLoaded("ftbteams")) return;
        try {
            registerTypes();
            QShopMod.LOGGER.info("Registered FTB Quests task and reward: qshop:money");
        } catch (LinkageError | RuntimeException unsupported) {
            QShopMod.LOGGER.warn("QShop FTB task/reward unavailable on this provider version", unsupported);
        }
    }

    private static void registerTypes() {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("qshop", "money");
        QShopMoneyTask.TYPE = dev.ftb.mods.ftbquests.quest.task.TaskTypes.register(id,
                QShopMoneyTask::new,
                () -> dev.ftb.mods.ftblibrary.icon.Icon.getIcon("qshop:textures/gui/ftb_money.png"))
                .setDisplayName(net.minecraft.network.chat.Component.translatable("qshop.ftb.task_money"));
        QShopMoneyReward.TYPE = dev.ftb.mods.ftbquests.quest.reward.RewardTypes.register(id,
                QShopMoneyReward::new,
                () -> dev.ftb.mods.ftblibrary.icon.Icon.getIcon("qshop:textures/gui/ftb_money.png"))
                .setDisplayName(net.minecraft.network.chat.Component.translatable("qshop.ftb.reward_money"));
    }

    /** A rounded/no-op mutation is not a claimed reward or completed task. */
    static double exactBalanceAfter(String currency, double balance, long amount, boolean debit) {
        if (!Double.isFinite(balance) || balance < 0 || amount <= 0 || CurrencyRegistry.get(currency) == null) {
            return Double.NaN;
        }
        BigDecimal amountDecimal = BigDecimal.valueOf(amount);
        if (amountDecimal.compareTo(BigDecimal.valueOf((double) amount)) != 0) return Double.NaN;
        BigDecimal original = BigDecimal.valueOf(balance);
        BigDecimal desired = (debit ? original.subtract(amountDecimal) : original.add(amountDecimal))
                .setScale(CurrencyRegistry.decimalsOf(currency), RoundingMode.HALF_UP);
        if (desired.signum() < 0) return Double.NaN;
        double next = debit
                ? CurrencyMath.subtract(balance, amount, CurrencyRegistry.decimalsOf(currency))
                : CurrencyMath.add(balance, amount, CurrencyRegistry.decimalsOf(currency));
        return Double.isFinite(next) && next != balance && BigDecimal.valueOf(next).compareTo(desired) == 0
                ? next : Double.NaN;
    }

    /** 配置的货币 id(空 = QShop 默认货币) */
    public static String resolveCurrency(String currency) {
        if (currency != null && !currency.isEmpty()) {
            return currency;
        }
        String first = com.qshop.currency.CurrencyRegistry.firstId();
        return first == null || first.isEmpty() ? "coins" : first;
    }

    /** 大数缩写(FTB 界面显示用):>=1K 用 K,>=1M 用 M,>=1B 用 B(保留 1 位小数) */
    public static String formatCompact(long v) {
        if (v >= 1_000_000_000L) {
            return trim(v / 1_000_000_000d) + "B";
        }
        if (v >= 1_000_000L) {
            return trim(v / 1_000_000d) + "M";
        }
        if (v >= 1_000L) {
            return trim(v / 1_000d) + "K";
        }
        return String.valueOf(v);
    }

    private static String trim(double d) {
        if (d == Math.floor(d) && !Double.isInfinite(d) && !Double.isNaN(d)) {
            return String.valueOf((long) d);
        }
        return String.format(Locale.ROOT, "%.1f", d);
    }
}
