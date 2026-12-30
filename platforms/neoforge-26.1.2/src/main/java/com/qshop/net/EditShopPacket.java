package com.qshop.net;

import com.qshop.QShopMod;
import com.qshop.currency.CurrencyRegistry;
import com.qshop.shop.CurrencyAmount;
import com.qshop.shop.DynamicPricing;
import com.qshop.shop.EntryLayoutMode;
import com.qshop.shop.LimitReset;
import com.qshop.shop.Shop;
import com.qshop.shop.ShopCommand;
import com.qshop.shop.ShopEntry;
import com.qshop.shop.ShopManager;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;

/**
 * 客户端 → 服务端:游戏内编辑或创建交易条目(仅创造模式 op 2 级及以上)。
 * 支持完整的双边多物品/多货币交易、格子宽度、限购、指令、显示信息与解锁条件。
 */
public class EditShopPacket implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<EditShopPacket> TYPE = new CustomPacketPayload.Type<>(
            Identifier.fromNamespaceAndPath(QShopMod.MODID, "edit_shop"));
    public static final StreamCodec<RegistryFriendlyByteBuf, EditShopPacket> STREAM_CODEC =
            CustomPacketPayload.codec(EditShopPacket::encode, EditShopPacket::decode);

    public String shopId = "";
    public int tabIndex = 0;
    public int entryIndex = 0;
    public final List<ItemStack> payItems = new ArrayList<>();
    public final List<CurrencyAmount> payCurrencies = new ArrayList<>();
    public final List<ItemStack> rewardItems = new ArrayList<>();
    public final List<CurrencyAmount> rewardCurrencies = new ArrayList<>();
    public EntryLayoutMode layoutMode = EntryLayoutMode.AUTO;
    public int globalLimit = -1;
    public int playerLimit = -1;
    public String reset = "NEVER";
    public final List<ShopCommand> commands = new ArrayList<>();
    public String displayName = "";
    public String description = "";
    public ItemStack displayItem = ItemStack.EMPTY;
    public final List<String> requiredQuests = new ArrayList<>();
    public final List<String> requiredStages = new ArrayList<>();
    public final List<String> requiredStageDescriptions = new ArrayList<>();
    public boolean showWhenRequirementsNotMet = false;
    public DynamicPricing dynamicPricing = new DynamicPricing();
    public boolean preferCommand = false;
    public boolean closeBeforeCommands;
    public EditShopPacket withCloseBeforeCommands(boolean close) {
        closeBeforeCommands = close;
        return this;
    }

    public EditShopPacket() {
    }

    public EditShopPacket(String shopId, int tabIndex, int entryIndex,
                          List<ItemStack> payItems, List<CurrencyAmount> payCurrencies,
                          List<ItemStack> rewardItems, List<CurrencyAmount> rewardCurrencies,
                          EntryLayoutMode layoutMode,
                          int globalLimit, int playerLimit, String reset, List<ShopCommand> commands,
                          String displayName, String description, ItemStack displayItem,
                          List<String> requiredQuests, List<String> requiredStages,
                          List<String> requiredStageDescriptions,
                          boolean showWhenRequirementsNotMet) {
        this(shopId, tabIndex, entryIndex, payItems, payCurrencies, rewardItems, rewardCurrencies,
                layoutMode, globalLimit, playerLimit, reset, commands, displayName, description, displayItem,
                requiredQuests, requiredStages, requiredStageDescriptions, showWhenRequirementsNotMet, null);
    }

    public EditShopPacket(String shopId, int tabIndex, int entryIndex,
                          List<ItemStack> payItems, List<CurrencyAmount> payCurrencies,
                          List<ItemStack> rewardItems, List<CurrencyAmount> rewardCurrencies,
                          EntryLayoutMode layoutMode,
                          int globalLimit, int playerLimit, String reset, List<ShopCommand> commands,
                          String displayName, String description, ItemStack displayItem,
                          List<String> requiredQuests, List<String> requiredStages,
                          List<String> requiredStageDescriptions,
                          boolean showWhenRequirementsNotMet,
                          DynamicPricing dynamicPricing) {
        this(shopId, tabIndex, entryIndex, payItems, payCurrencies, rewardItems, rewardCurrencies,
                layoutMode, globalLimit, playerLimit, reset, commands, displayName, description, displayItem,
                requiredQuests, requiredStages, requiredStageDescriptions, showWhenRequirementsNotMet,
                dynamicPricing, false);
    }

    public EditShopPacket(String shopId, int tabIndex, int entryIndex,
                          List<ItemStack> payItems, List<CurrencyAmount> payCurrencies,
                          List<ItemStack> rewardItems, List<CurrencyAmount> rewardCurrencies,
                          EntryLayoutMode layoutMode,
                          int globalLimit, int playerLimit, String reset, List<ShopCommand> commands,
                          String displayName, String description, ItemStack displayItem,
                          List<String> requiredQuests, List<String> requiredStages,
                          List<String> requiredStageDescriptions,
                          boolean showWhenRequirementsNotMet,
                          DynamicPricing dynamicPricing,
                          boolean preferCommand) {
        this.shopId = shopId == null ? "" : shopId;
        this.tabIndex = tabIndex;
        this.entryIndex = entryIndex;
        if (payItems != null) {
            for (ItemStack s : payItems) {
                if (s != null && !s.isEmpty()) this.payItems.add(s.copy());
            }
        }
        if (payCurrencies != null) {
            for (CurrencyAmount ca : payCurrencies) {
                if (ca != null && ca.isValid()) this.payCurrencies.add(ca);
            }
        }
        if (rewardItems != null) {
            for (ItemStack s : rewardItems) {
                if (s != null && !s.isEmpty()) this.rewardItems.add(s.copy());
            }
        }
        if (rewardCurrencies != null) {
            for (CurrencyAmount ca : rewardCurrencies) {
                if (ca != null && ca.isValid()) this.rewardCurrencies.add(ca);
            }
        }
        this.layoutMode = layoutMode == null ? EntryLayoutMode.AUTO : layoutMode;
        this.globalLimit = globalLimit;
        this.playerLimit = playerLimit;
        this.reset = reset == null ? "NEVER" : reset;
        if (commands != null) {
            this.commands.addAll(commands);
        }
        this.displayName = displayName == null ? "" : displayName;
        this.description = description == null ? "" : description;
        this.displayItem = displayItem == null ? ItemStack.EMPTY : displayItem.copy();
        this.showWhenRequirementsNotMet = showWhenRequirementsNotMet;
        this.dynamicPricing = dynamicPricing == null ? new DynamicPricing() : dynamicPricing.copy();
        this.preferCommand = preferCommand;
        if (requiredQuests != null) {
            for (String s : requiredQuests) {
                if (s != null && !s.isBlank()) this.requiredQuests.add(s.trim());
            }
        }
        if (requiredStages != null) {
            for (String s : requiredStages) {
                if (s != null && !s.isBlank()) this.requiredStages.add(s.trim());
            }
        }
        if (requiredStageDescriptions != null) {
            for (String stageDescription : requiredStageDescriptions) {
                this.requiredStageDescriptions.add(stageDescription == null ? "" : stageDescription.trim());
            }
        }
    }

    public static void encode(EditShopPacket p, RegistryFriendlyByteBuf buf) {
        buf.writeUtf(p.shopId);
        buf.writeInt(p.tabIndex);
        buf.writeInt(p.entryIndex);
        writeStacks(p.payItems, buf);
        writeCurrencies(p.payCurrencies, buf);
        writeStacks(p.rewardItems, buf);
        writeCurrencies(p.rewardCurrencies, buf);
        buf.writeByte((p.layoutMode == null ? EntryLayoutMode.AUTO : p.layoutMode).ordinal());
        buf.writeInt(p.globalLimit);
        buf.writeInt(p.playerLimit);
        buf.writeUtf(p.reset);
        buf.writeInt(p.commands.size());
        for (ShopCommand sc : p.commands) {
            buf.writeUtf(sc.command == null ? "" : sc.command);
            buf.writeBoolean(sc.op);
            buf.writeBoolean(sc.silent);
        }
        buf.writeUtf(p.displayName == null ? "" : p.displayName);
        buf.writeUtf(p.description == null ? "" : p.description);
        PacketCodecs.writeItem(buf, p.displayItem);
        buf.writeInt(p.requiredQuests.size());
        for (String s : p.requiredQuests) {
            buf.writeUtf(s == null ? "" : s);
        }
        buf.writeInt(p.requiredStages.size());
        for (String s : p.requiredStages) {
            buf.writeUtf(s == null ? "" : s);
        }
        buf.writeInt(p.requiredStageDescriptions.size());
        for (String stageDescription : p.requiredStageDescriptions) {
            buf.writeUtf(stageDescription == null ? "" : stageDescription);
        }
        buf.writeBoolean(p.showWhenRequirementsNotMet);
        boolean dpEnabled = p.dynamicPricing != null && (p.dynamicPricing.enabled || p.dynamicPricing.hasMarketLink());
        buf.writeBoolean(dpEnabled);
        if (dpEnabled) {
            DynamicPricing dp = p.dynamicPricing;
            buf.writeByte(dp.mode.ordinal());
            buf.writeByte(dp.scope.ordinal());
            buf.writeByte(dp.direction.ordinal());
            buf.writeByte(dp.countBy.ordinal());
            buf.writeLong(dp.stepVolume);
            buf.writeDouble(dp.stepPercent);
            buf.writeDouble(dp.minMultiplier);
            buf.writeDouble(dp.maxMultiplier);
            buf.writeByte(dp.reset.ordinal());
            buf.writeByte(dp.randomInterval.ordinal());
            buf.writeDouble(dp.randomVolumeImpactPercent);
            ClientShopEntry.writePricingExtension(buf, dp);
        }
        buf.writeBoolean(p.preferCommand);
        if (p.closeBeforeCommands) buf.writeBoolean(true);
    }

    public static EditShopPacket decode(RegistryFriendlyByteBuf buf) {
        EditShopPacket p = new EditShopPacket();
        p.shopId = buf.readUtf();
        p.tabIndex = buf.readInt();
        p.entryIndex = buf.readInt();
        readStacks(p.payItems, buf);
        readCurrencies(p.payCurrencies, buf);
        readStacks(p.rewardItems, buf);
        readCurrencies(p.rewardCurrencies, buf);
        int lm = buf.readByte() & 0xFF;
        EntryLayoutMode[] modes = EntryLayoutMode.values();
        p.layoutMode = lm < modes.length ? modes[lm] : EntryLayoutMode.AUTO;
        p.globalLimit = buf.readInt();
        p.playerLimit = buf.readInt();
        p.reset = buf.readUtf();
        int n = buf.readInt();
        for (int i = 0; i < n; i++) {
            p.commands.add(new ShopCommand(buf.readUtf(), buf.readBoolean(), buf.readBoolean()));
        }
        p.displayName = buf.readUtf();
        p.description = buf.readUtf();
        p.displayItem = PacketCodecs.readItem(buf);
        n = buf.readInt();
        for (int i = 0; i < n; i++) {
            p.requiredQuests.add(buf.readUtf());
        }
        n = buf.readInt();
        for (int i = 0; i < n; i++) {
            p.requiredStages.add(buf.readUtf());
        }
        n = buf.readInt();
        for (int i = 0; i < n; i++) {
            p.requiredStageDescriptions.add(buf.readUtf());
        }
        p.showWhenRequirementsNotMet = buf.readBoolean();
        if (buf.readBoolean()) {
            DynamicPricing dp = new DynamicPricing();
            dp.enabled = true;
            DynamicPricing.CurveMode[] curveModes = DynamicPricing.CurveMode.values();
            DynamicPricing.Scope[] scopes = DynamicPricing.Scope.values();
            DynamicPricing.Direction[] dirs = DynamicPricing.Direction.values();
            DynamicPricing.CountBy[] counts = DynamicPricing.CountBy.values();
            DynamicPricing.ResetMode[] resets = DynamicPricing.ResetMode.values();
            int m = buf.readByte() & 0xFF;
            int sc = buf.readByte() & 0xFF;
            int dr = buf.readByte() & 0xFF;
            int cb = buf.readByte() & 0xFF;
            dp.mode = m < curveModes.length ? curveModes[m] : DynamicPricing.CurveMode.STEP;
            dp.scope = sc < scopes.length ? scopes[sc] : DynamicPricing.Scope.GLOBAL;
            dp.direction = dr < dirs.length ? dirs[dr] : DynamicPricing.Direction.AUTO;
            dp.countBy = cb < counts.length ? counts[cb] : DynamicPricing.CountBy.ITEMS;
            dp.stepVolume = buf.readLong();
            dp.stepPercent = buf.readDouble();
            dp.minMultiplier = buf.readDouble();
            dp.maxMultiplier = buf.readDouble();
            int rs = buf.readByte() & 0xFF;
            dp.reset = rs < resets.length ? resets[rs] : DynamicPricing.ResetMode.FOLLOW_LIMIT;
            DynamicPricing.RandomInterval[] intervals = DynamicPricing.RandomInterval.values();
            int ri = buf.readByte() & 0xFF;
            dp.randomInterval = ri < intervals.length ? intervals[ri] : DynamicPricing.RandomInterval.MINECRAFT_DAY;
            dp.randomVolumeImpactPercent = buf.readDouble();
            ClientShopEntry.readPricingExtension(buf, dp);
            dp.sanitize();
            p.dynamicPricing = dp;
        }
        p.preferCommand = buf.isReadable() && buf.readBoolean();
        p.closeBeforeCommands = buf.isReadable() && buf.readBoolean();
        return p;
    }

    public void handle(IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)
                    || !player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)
                    || !player.isCreative()) return;
            Shop shop = ShopManager.get(shopId);
            if (shop == null) {
                return;
            }
            if (tabIndex < 0 || tabIndex >= shop.tabs.size()) return;
            var list = shop.entriesOf(tabIndex);
            ShopEntry e = new ShopEntry();
            apply(e);
            if (e.dynamicPricing.enabled && !com.qshop.shop.EntryPricingRule.resolve(e).valid()) {
                player.sendSystemMessage(com.qshop.notice.QShopNotices.mark(net.minecraft.network.chat.Component.translatable("qshop.gui.market_invalid_quote")));
                return;
            }
            if (entryIndex < 0) {
                if (e.type != com.qshop.shop.ShopEntryType.COMMAND && e.isEmptyTrade()) {
                    return;
                }
                e.ensureUuid();
                list.add(e);
            } else {
                if (entryIndex >= list.size()) {
                    return;
                }
                ShopEntry target = list.get(entryIndex);
                apply(target);
            }
            ShopManager.save(shop);
            ShopManager.openShop(player, shop);
        });
    }

    private void apply(ShopEntry e) {
        e.globalLimit = globalLimit < -1 ? -1 : globalLimit;
        e.playerLimit = playerLimit < -1 ? -1 : playerLimit;
        e.reset = LimitReset.fromName(reset);
        e.commands.clear();
        for (ShopCommand sc : commands) {
            if (sc.command != null && !sc.command.isBlank()) {
                e.commands.add(new ShopCommand(sc.command.trim(), sc.op, sc.silent));
            }
        }
        e.displayName = displayName == null ? "" : displayName;
        e.description = description == null ? "" : description;
        e.displayItem = displayItem == null ? ItemStack.EMPTY : displayItem.copy();
        e.layoutMode = layoutMode == null ? EntryLayoutMode.AUTO : layoutMode;
        e.requiredQuests.clear();
        e.requiredQuests.addAll(requiredQuests);
        e.requiredStages.clear();
        e.requiredStages.addAll(requiredStages);
        e.requiredStageDescriptions.clear();
        e.requiredStageDescriptions.addAll(requiredStageDescriptions);
        e.showWhenRequirementsNotMet = showWhenRequirementsNotMet;
        e.closeBeforeCommands = closeBeforeCommands && !e.commands.isEmpty();
        e.dynamicPricing = dynamicPricing == null ? new DynamicPricing() : dynamicPricing.copy();

        List<CurrencyAmount> normalizedPayCur = normalizeCurrencies(payCurrencies);
        List<CurrencyAmount> normalizedRewardCur = normalizeCurrencies(rewardCurrencies);
        e.applyStructured(payItems, normalizedPayCur, rewardItems, normalizedRewardCur, true, preferCommand);
    }

    private static List<CurrencyAmount> normalizeCurrencies(List<CurrencyAmount> raw) {
        List<CurrencyAmount> out = new ArrayList<>();
        for (CurrencyAmount ca : raw) {
            if (ca == null || !ca.isValid()) continue;
            if (CurrencyRegistry.get(ca.currencyId()) == null) continue;
            double rounded = CurrencyRegistry.normalize(ca.currencyId(), ca.amount());
            CurrencyAmount clean = new CurrencyAmount(ca.currencyId(), rounded);
            if (clean.isValid()) {
                out.add(clean);
            }
        }
        return out;
    }

    private static void writeStacks(List<ItemStack> stacks, RegistryFriendlyByteBuf buf) {
        buf.writeInt(stacks.size());
        for (ItemStack s : stacks) {
            PacketCodecs.writeItem(buf, s);
        }
    }

    private static void readStacks(List<ItemStack> stacks, RegistryFriendlyByteBuf buf) {
        int n = Math.min(buf.readInt(), 32);
        for (int i = 0; i < n; i++) {
            ItemStack s = PacketCodecs.readItem(buf);
            if (!s.isEmpty()) stacks.add(s);
        }
    }

    private static void writeCurrencies(List<CurrencyAmount> list, RegistryFriendlyByteBuf buf) {
        buf.writeInt(list.size());
        for (CurrencyAmount ca : list) {
            buf.writeUtf(ca.currencyId());
            buf.writeDouble(ca.amount());
        }
    }

    private static void readCurrencies(List<CurrencyAmount> list, RegistryFriendlyByteBuf buf) {
        int n = Math.min(buf.readInt(), 32);
        for (int i = 0; i < n; i++) {
            CurrencyAmount ca = new CurrencyAmount(buf.readUtf(), buf.readDouble());
            if (ca.isValid()) list.add(ca);
        }
    }

    @Override
    public CustomPacketPayload.Type<EditShopPacket> type() {
        return TYPE;
    }
}
