package com.qshop.ftb;

import com.qshop.currency.CurrencyRegistry;
import com.qshop.QShopMod;
import com.qshop.api.CurrencyService;
import com.qshop.wallet.IWallet;
import de.marhali.json5.Json5Object;
import dev.ftb.mods.ftblibrary.client.config.EditableConfigGroup;
import dev.ftb.mods.ftblibrary.json5.Json5Util;
import dev.ftb.mods.ftblibrary.util.TooltipList;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.reward.Reward;
import dev.ftb.mods.ftbquests.quest.reward.RewardType;
import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * FTB Quests 货币奖励:领取任务奖励时向玩家钱包发放指定货币。
 * <p>字段:currency(货币 id,留空 = QShop 默认货币)、value(基础数量)、
 * random_bonus(随机加成上限,0 = 固定数量)。NBT 键与 SDMShop 保持一致:
 * currency / value / random_bonus。
 */
public class QShopMoneyReward extends Reward {

    public static RewardType TYPE;

    public String currency = "";
    public long value = 1;
    public int randomBonus = 0;

    public QShopMoneyReward(long id, Quest quest) {
        super(id, quest);
    }

    @Override
    public RewardType getType() {
        return TYPE;
    }

    @Override
    public void writeData(Json5Object json, HolderLookup.Provider registries) {
        super.writeData(json, registries);
        json.addProperty("currency", currency == null ? "" : currency);
        json.addProperty("value", value);
        if (randomBonus > 0) {
            json.addProperty("random_bonus", randomBonus);
        }
    }

    @Override
    public void readData(Json5Object json, HolderLookup.Provider registries) {
        super.readData(json, registries);
        currency = Json5Util.getString(json, "currency").orElse("");
        value = Json5Util.getLong(json, "value").orElse(0L);
        randomBonus = Math.max(0, Json5Util.getInt(json, "random_bonus").orElse(0));
    }

    @Override
    public void writeNetData(RegistryFriendlyByteBuf buf) {
        super.writeNetData(buf);
        buf.writeUtf(currency == null ? "" : currency);
        buf.writeLong(value);
        buf.writeInt(randomBonus);
    }

    @Override
    public void readNetData(RegistryFriendlyByteBuf buf) {
        super.readNetData(buf);
        currency = buf.readUtf();
        value = buf.readLong();
        randomBonus = buf.readInt();
    }

    @Override
    public void fillConfigGroup(EditableConfigGroup config) {
        super.fillConfigGroup(config);
        config.addString("currency", currency, v -> currency = v, "");
        config.addLong("value", value, v -> value = v, 1, 1, Long.MAX_VALUE);
        config.addInt("random_bonus", randomBonus, v -> randomBonus = v, 0, 0, Integer.MAX_VALUE);
    }

    @Override
    public boolean claim(ServerPlayer player, boolean notify) {
        IWallet wallet = CurrencyService.INSTANCE.getWallet(player);
        if (wallet == null) {
            return false;
        }
        String id = QShopFtb.resolveCurrency(currency);
        if (value <= 0) return false;
        long amount = value;
        if (randomBonus > 0) {
            long bonus = randomBonus == Integer.MAX_VALUE
                    ? (player.getRandom().nextInt() & Integer.MAX_VALUE)
                    : player.getRandom().nextInt(randomBonus + 1);
            amount += Math.min(Long.MAX_VALUE - amount, bonus);
        }
        double before = wallet.getBalance(id);
        double expected = QShopFtb.exactBalanceAfter(id, before, amount, false);
        if (!Double.isFinite(expected)) return false;
        try {
            return Double.compare(CurrencyService.INSTANCE.deposit(player, id, amount,
                    CurrencyService.SOURCE_FTB_REWARD, null), expected) == 0;
        } catch (RuntimeException notificationFailure) {
            // A listener can throw after a successful commit. Do not allow a repeat claim in that case.
            QShopMod.LOGGER.warn("QShop FTB reward notification failed after attempting wallet mutation", notificationFailure);
            return Double.compare(wallet.getBalance(id), before) != 0;
        }
    }

    @Override
    public Component getAltTitle() {
        String id = QShopFtb.resolveCurrency(currency);
        if (randomBonus > 0) {
            String text = QShopFtb.formatCompact(value) + "~" + QShopFtb.formatCompact(value + Math.min(Long.MAX_VALUE - value, (long) randomBonus));
            return Component.literal(text + " " + currencyDisplay()).withStyle(ChatFormatting.GOLD);
        }
        return Component.literal(CurrencyRegistry.formatWithUnit(id, value, true)).withStyle(ChatFormatting.GOLD);
    }

    @Override
    public String getButtonText() {
        return CurrencyRegistry.formatWithUnit(QShopFtb.resolveCurrency(currency), value, true);
    }

    @Override
    public boolean addTitleInMouseOverText() {
        // 不显示标题行:按钮文字/图标已显示金额,悬停 tooltip 只保留完整数字行,避免重复
        return false;
    }

    @Override
    public void addMouseOverText(TooltipList list) {
        super.addMouseOverText(list);
        // 悬停 tooltip:默认缩写 + 货币类型(如 "1K ￥"),按住 Shift 显示完整数字(如 "1000 ￥")
        boolean shift = net.minecraft.client.Minecraft.getInstance().hasShiftDown();
        String text = shift ? CurrencyRegistry.format(value) : QShopFtb.formatCompact(value);
        if (randomBonus > 0) {
            String max = shift ? CurrencyRegistry.format(value + Math.min(Long.MAX_VALUE - value, (long) randomBonus)) : QShopFtb.formatCompact(value + Math.min(Long.MAX_VALUE - value, (long) randomBonus));
            text = text + "~" + max;
        }
        list.add(Component.literal(text + " " + currencyDisplay()).withStyle(ChatFormatting.GOLD));
    }

    /** 货币显示名(配置的 displayName,如 ￥ / 金币;未配置则回退到货币 id) */
    private String currencyDisplay() {
        return CurrencyRegistry.displayName(QShopFtb.resolveCurrency(currency));
    }
}
