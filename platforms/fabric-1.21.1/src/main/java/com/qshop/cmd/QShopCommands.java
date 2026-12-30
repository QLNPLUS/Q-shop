package com.qshop.cmd;

import com.qshop.compat.CobbleDollarsCompat;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.qshop.api.CurrencyMath;
import com.qshop.currency.Currency;
import com.qshop.currency.CurrencyRegistry;
import com.qshop.api.CurrencyService;
import com.qshop.net.QShopNetwork;
import com.qshop.net.SyncWalletPacket;
import com.qshop.shop.LimitReset;
import com.qshop.shop.Shop;
import com.qshop.shop.ShopEntry;
import com.qshop.shop.ShopEntryType;
import com.qshop.shop.ShopJson;
import com.qshop.shop.ShopManager;
import com.qshop.trade.DynamicPricingService;
import com.qshop.util.QLang;
import com.qshop.wallet.IWallet;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * /qshop 指令。
 */
public final class QShopCommands {

    private QShopCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("qshop")
                // ---------------- 打开商店 ----------------
                .then(Commands.literal("open")
                        .then(Commands.argument("shop", StringArgumentType.word())
                                .executes(ctx -> open(ctx, StringArgumentType.getString(ctx, "shop"), null))
                                .then(Commands.argument("player", EntityArgument.player())
                                        .requires(s -> s.hasPermission(2))
                                        .executes(ctx -> open(ctx, StringArgumentType.getString(ctx, "shop"),
                                                EntityArgument.getPlayer(ctx, "player"))))))
                .then(Commands.literal("list").executes(QShopCommands::list))
                .then(Commands.literal("balance").executes(QShopCommands::balance))
                .then(Commands.literal("reload")
                        .requires(s -> s.hasPermission(2))
                        .executes(ctx -> {
                            ShopManager.reload();
                            ctx.getSource().sendSuccess(() -> Component.translatable("qshop.cmd.reloaded", ShopManager.all().size()), true);
                            return 1;
                        }))
                .then(Commands.literal("overwrite")
                        .requires(s -> s.hasPermission(2))
                        .executes(ctx -> {
                            int copied = ShopManager.overwriteConfig();
                            if (copied < 0) {
                                ctx.getSource().sendFailure(Component.translatable("qshop.cmd.overwrite_failed"));
                                return 0;
                            }
                            ctx.getSource().sendSuccess(() -> Component.translatable(
                                    "qshop.cmd.overwritten", copied, ShopManager.all().size()), true);
                            return 1;
                        }))
                .then(Commands.literal("backup")
                        .requires(s -> s.hasPermission(2))
                        .executes(ctx -> {
                            int copied = ShopManager.saveWorldConfigToTemplate();
                            if (copied < 0) {
                                ctx.getSource().sendFailure(Component.translatable("qshop.cmd.backup_failed"));
                                return 0;
                            }
                            ctx.getSource().sendSuccess(() -> Component.translatable(
                                    "qshop.cmd.backed_up", copied), true);
                            return 1;
                        }))
                // ---------------- 货币管理 ----------------
                .then(Commands.literal("currency")
                        .then(Commands.literal("list").executes(QShopCommands::currencyList))
                        .then(Commands.literal("create").requires(s -> s.hasPermission(2))
                                .then(Commands.argument("id", StringArgumentType.word())
                                        .then(Commands.argument("name", StringArgumentType.string())
                                                .executes(ctx -> currencyCreate(ctx, null, ""))
                                                .then(Commands.argument("color", StringArgumentType.string())
                                                        .executes(ctx -> currencyCreate(ctx, StringArgumentType.getString(ctx, "color"), ""))
                                                        .then(Commands.argument("symbol", StringArgumentType.string())
                                                                .executes(ctx -> currencyCreate(ctx,
                                                                        StringArgumentType.getString(ctx, "color"),
                                                                        StringArgumentType.getString(ctx, "symbol"))))))))
                        .then(Commands.literal("symbol").requires(s -> s.hasPermission(2))
                                .then(Commands.argument("id", StringArgumentType.word())
                                        .then(Commands.argument("symbol", StringArgumentType.string())
                                                .executes(ctx -> currencySymbol(ctx, "SUFFIX", false))
                                                .then(Commands.argument("position", StringArgumentType.word())
                                                        .executes(ctx -> currencySymbol(ctx,
                                                                StringArgumentType.getString(ctx, "position"), false))
                                                        .then(Commands.argument("space", BoolArgumentType.bool())
                                                                .executes(ctx -> currencySymbol(ctx,
                                                                        StringArgumentType.getString(ctx, "position"),
                                                                        BoolArgumentType.getBool(ctx, "space"))))))))
                        .then(Commands.literal("decimals").requires(s -> s.hasPermission(2))
                                .then(Commands.argument("id", StringArgumentType.word())
                                        .then(Commands.argument("decimals", IntegerArgumentType.integer(0, CurrencyMath.MAX_DECIMALS))
                                                .executes(QShopCommands::currencyDecimals))))
                        .then(Commands.literal("give").requires(s -> s.hasPermission(2))
                                .then(Commands.argument("player", EntityArgument.player())
                                        .then(Commands.argument("currency", StringArgumentType.word())
                                                .then(Commands.argument("amount", DoubleArgumentType.doubleArg(0))
                                                        .executes(ctx -> currencyChange(ctx, true, true))
                                                        .then(Commands.argument("trigger", BoolArgumentType.bool())
                                                                .executes(ctx -> currencyChange(ctx, true,
                                                                        BoolArgumentType.getBool(ctx, "trigger"))))))))
                        .then(Commands.literal("take").requires(s -> s.hasPermission(2))
                                .then(Commands.argument("player", EntityArgument.player())
                                        .then(Commands.argument("currency", StringArgumentType.word())
                                                .then(Commands.argument("amount", DoubleArgumentType.doubleArg(0))
                                                        .executes(ctx -> currencyChange(ctx, false, true))
                                                        .then(Commands.argument("trigger", BoolArgumentType.bool())
                                                                .executes(ctx -> currencyChange(ctx, false,
                                                                        BoolArgumentType.getBool(ctx, "trigger"))))))))
                        .then(Commands.literal("set").requires(s -> s.hasPermission(2))
                                .then(Commands.argument("player", EntityArgument.player())
                                        .then(Commands.argument("currency", StringArgumentType.word())
                                                .then(Commands.argument("amount", DoubleArgumentType.doubleArg(0))
                                                        .executes(ctx -> currencySet(ctx, true))
                                                        .then(Commands.argument("trigger", BoolArgumentType.bool())
                                                                .executes(ctx -> currencySet(ctx,
                                                                        BoolArgumentType.getBool(ctx, "trigger")))))))))
                // ---------------- 商店管理 ----------------
                .then(RequesterVisibilityCommands.node(s -> s.hasPermission(2)))
                .then(Commands.literal("shop")
                        .then(Commands.literal("list").executes(QShopCommands::list))
                        .then(Commands.literal("create").requires(s -> s.hasPermission(2))
                                .then(Commands.argument("id", StringArgumentType.word())
                                        .executes(ctx -> shopCreate(ctx, null, null))
                                        .then(Commands.argument("displayName", StringArgumentType.string())
                                                .executes(ctx -> shopCreate(ctx, StringArgumentType.getString(ctx, "displayName"), null))
                                                .then(Commands.argument("currency", StringArgumentType.word())
                                                        .executes(ctx -> shopCreate(ctx,
                                                                StringArgumentType.getString(ctx, "displayName"),
                                                                StringArgumentType.getString(ctx, "currency"))))))))
                // ---------------- 游戏内编辑 ----------------
                .then(Commands.literal("edit").requires(s -> s.hasPermission(2))
                        .then(Commands.argument("shop", StringArgumentType.word())
                                .then(Commands.literal("add")
                                        .then(Commands.argument("type", StringArgumentType.word())
                                                .executes(ctx -> addEntry(ctx, -1))
                                                .then(Commands.argument("price", DoubleArgumentType.doubleArg(0))
                                                        .executes(ctx -> addEntry(ctx, DoubleArgumentType.getDouble(ctx, "price")))
                                                        .then(Commands.argument("currency", StringArgumentType.word())
                                                                .executes(ctx -> addEntry(ctx, DoubleArgumentType.getDouble(ctx, "price")))))))
                                .then(Commands.literal("remove")
                                        .then(Commands.argument("index", IntegerArgumentType.integer(0))
                                                .executes(ctx -> removeEntry(ctx))))
                                .then(Commands.literal("setitem")
                                        .then(Commands.argument("index", IntegerArgumentType.integer(0))
                                                .executes(ctx -> setItem(ctx))))
                                .then(Commands.literal("set")
                                        .then(Commands.argument("index", IntegerArgumentType.integer(0))
                                                .then(Commands.argument("field", StringArgumentType.word())
                                                        .then(Commands.argument("value", StringArgumentType.greedyString())
                                                                .executes(ctx -> setField(ctx))))))))
                // ---------------- 动态价格管理 ----------------
                .then(Commands.literal("dynamic").requires(s -> s.hasPermission(2))
                        .then(Commands.literal("reset")
                                .then(Commands.argument("shop", StringArgumentType.word())
                                        .executes(ctx -> dynamicReset(ctx, -1, -1))
                                        .then(Commands.argument("tab", IntegerArgumentType.integer(0))
                                                .then(Commands.argument("entry", IntegerArgumentType.integer(0))
                                                        .executes(ctx -> dynamicReset(ctx,
                                                                IntegerArgumentType.getInteger(ctx, "tab"),
                                                                IntegerArgumentType.getInteger(ctx, "entry"))))))))
                // ---------------- 工具 ----------------
                .then(Commands.literal("item")
                        .requires(s -> s.hasPermission(2))
                        .executes(ctx -> {
                            if (!(ctx.getSource().getEntity() instanceof ServerPlayer player)) {
                                ctx.getSource().sendFailure(Component.translatable("qshop.cmd.player_required"));
                                return 0;
                            }
                            ItemStack held = player.getMainHandItem();
                            if (held.isEmpty()) {
                                ctx.getSource().sendFailure(Component.translatable("qshop.cmd.need_item"));
                                return 0;
                            }
                            ctx.getSource().sendSuccess(() -> Component.translatable("qshop.cmd.item_printed", ShopJson.stackToBase64(held)), false);
                            return 1;
                        }))
        );
    }

    // ---------------- open / list / balance ----------------

    private static int open(CommandContext<CommandSourceStack> ctx, String shopId, ServerPlayer target) {
        Shop shop = ShopManager.byIdOrUuid(shopId);
        if (shop == null) {
            ctx.getSource().sendFailure(Component.translatable("qshop.msg.shop_missing", shopId));
            return 0;
        }
        ServerPlayer player = target != null ? target
                : (ctx.getSource().getEntity() instanceof ServerPlayer sp ? sp : null);
        if (player == null) {
            ctx.getSource().sendFailure(Component.translatable("qshop.cmd.player_required"));
            return 0;
        }
        ShopManager.openShop(player, shop);
        return 1;
    }

    private static int list(CommandContext<CommandSourceStack> ctx) {
        ctx.getSource().sendSuccess(() -> Component.translatable("qshop.cmd.shop_list"), false);
        for (Shop shop : ShopManager.all()) {
            final Shop s = shop;
            ctx.getSource().sendSuccess(() -> Component.literal(" - " + s.id + " [" + s.uuid + "] ")
                    .append(QLang.name(s.displayName, "qshop.shop." + s.id, s.id))
                    .append(" (" + Component.translatable("qshop.cmd.entry_count").getString() + ": " + s.entries.size() + ")"), false);
        }
        return 1;
    }

    private static int balance(CommandContext<CommandSourceStack> ctx) {
        if (!(ctx.getSource().getEntity() instanceof ServerPlayer player)) {
            ctx.getSource().sendFailure(Component.translatable("qshop.cmd.player_required"));
            return 0;
        }
        IWallet wallet = CurrencyService.INSTANCE.getWallet(player);
        if (wallet == null) {
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatable("qshop.cmd.balance_self"), false);
        for (Currency c : CurrencyRegistry.all()) {
            Component line = Component.literal(" - ")
                    .append(c.displayNameComponent())
                    .append(": ").append(CobbleDollarsCompat.owns(c.id) && !Double.isFinite(CobbleDollarsCompat.balance(player))
                            ? Component.translatable("qshop.msg.cobbledollars_unavailable")
                            : Component.literal(CurrencyRegistry.format(c.id, CurrencyService.INSTANCE.getBalance(player, c.id))))
                    .withStyle(style -> style.withColor(c.color));
            ctx.getSource().sendSuccess(() -> line, false);
        }
        return 1;
    }

    // ---------------- 货币 ----------------

    private static int currencyChange(CommandContext<CommandSourceStack> ctx, boolean give, boolean trigger)
            throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(ctx, "player");
        String currency = StringArgumentType.getString(ctx, "currency");
        double amount = DoubleArgumentType.getDouble(ctx, "amount");
        IWallet wallet = CurrencyService.INSTANCE.getWallet(player);
        if (wallet == null) {
            return 0;
        }
        if (give) {
            if (CobbleDollarsCompat.owns(currency)) {
                if (!CurrencyService.INSTANCE.creditCobbleDollars(player, amount, CurrencyService.SOURCE_COMMAND, null, trigger)) {
                    ctx.getSource().sendFailure(Component.translatable("qshop.msg.cobbledollars_unavailable"));
                    return 0;
                }
            } else {
                CurrencyService.INSTANCE.deposit(player, currency, amount,
                        CurrencyService.SOURCE_COMMAND, null, trigger);
            }
            ctx.getSource().sendSuccess(() -> Component.translatable("qshop.cmd.currency_give",
                    player.getGameProfile().getName(), CurrencyRegistry.format(amount), CurrencyRegistry.displayNameComponent(currency)), true);
        } else {
            if (!CurrencyService.INSTANCE.withdraw(player, currency, amount,
                    CurrencyService.SOURCE_COMMAND, null, trigger)) {
                ctx.getSource().sendFailure(Component.translatable("qshop.msg.not_enough_currency"));
                return 0;
            }
            ctx.getSource().sendSuccess(() -> Component.translatable("qshop.cmd.currency_take",
                    player.getGameProfile().getName(), CurrencyRegistry.format(amount), CurrencyRegistry.displayNameComponent(currency)), true);
        }
        QShopNetwork.sendToPlayer(player, new SyncWalletPacket(CurrencyService.INSTANCE.snapshot(player)));
        return 1;
    }

    private static int currencySet(CommandContext<CommandSourceStack> ctx, boolean trigger) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(ctx, "player");
        String currency = StringArgumentType.getString(ctx, "currency");
        double amount = DoubleArgumentType.getDouble(ctx, "amount");
        IWallet wallet = CurrencyService.INSTANCE.getWallet(player);
        if (wallet == null) {
            return 0;
        }
        if (CobbleDollarsCompat.owns(currency)) {
            if (!CurrencyService.INSTANCE.setCobbleDollars(player, amount, CurrencyService.SOURCE_COMMAND, null, trigger)) {
                ctx.getSource().sendFailure(Component.translatable("qshop.msg.cobbledollars_unavailable"));
                return 0;
            }
        } else {
            CurrencyService.INSTANCE.set(player, currency, amount,
                    CurrencyService.SOURCE_COMMAND, null, trigger);
        }
        ctx.getSource().sendSuccess(() -> Component.translatable("qshop.cmd.currency_set",
                player.getGameProfile().getName(), CurrencyRegistry.displayNameComponent(currency), CurrencyRegistry.format(amount)), true);
        QShopNetwork.sendToPlayer(player, new SyncWalletPacket(CurrencyService.INSTANCE.snapshot(player)));
        return 1;
    }

    private static int currencyList(CommandContext<CommandSourceStack> ctx) {
        ctx.getSource().sendSuccess(() -> Component.translatable("qshop.cmd.currency_list"), false);
        for (Currency c : CurrencyRegistry.all()) {
            final Currency cc = c;
            String extra = (cc.hasSymbol() ? " [" + cc.symbol + "]" : "")
                    + " (decimals=" + cc.decimals + ")";
            ctx.getSource().sendSuccess(() -> Component.literal(" - " + cc.id + " = ")
                    .append(cc.displayNameComponent())
                    .append(extra)
                    .withStyle(style -> style.withColor(cc.color)), false);
        }
        return 1;
    }

    private static int currencyCreate(CommandContext<CommandSourceStack> ctx, String color, String symbol) {
        String id = StringArgumentType.getString(ctx, "id");
        String name = StringArgumentType.getString(ctx, "name");
        if (CurrencyRegistry.create(id, name, color, symbol, Currency.SymbolPosition.SUFFIX, false,
                CurrencyMath.DEFAULT_DECIMALS)) {
            ShopManager.broadcastAllShops();
            ctx.getSource().sendSuccess(() -> Component.translatable("qshop.cmd.currency_created", id, name), true);
            return 1;
        }
        ctx.getSource().sendFailure(Component.translatable("qshop.cmd.currency_exists", id));
        return 0;
    }

    private static int currencySymbol(CommandContext<CommandSourceStack> ctx, String position, boolean space) {
        String id = StringArgumentType.getString(ctx, "id");
        String symbol = StringArgumentType.getString(ctx, "symbol");
        if (CurrencyRegistry.updateSymbol(id, symbol, Currency.SymbolPosition.fromName(position), space)) {
            ShopManager.broadcastAllShops();
            ctx.getSource().sendSuccess(() -> Component.translatable("qshop.cmd.currency_updated", id), true);
            return 1;
        }
        ctx.getSource().sendFailure(Component.translatable("qshop.cmd.currency_missing", id));
        return 0;
    }

    private static int currencyDecimals(CommandContext<CommandSourceStack> ctx) {
        String id = StringArgumentType.getString(ctx, "id");
        int decimals = IntegerArgumentType.getInteger(ctx, "decimals");
        if (CurrencyRegistry.updateDecimals(id, decimals)) {
            ShopManager.broadcastAllShops();
            ctx.getSource().sendSuccess(() -> Component.translatable("qshop.cmd.currency_updated", id), true);
            return 1;
        }
        ctx.getSource().sendFailure(Component.translatable("qshop.cmd.currency_missing", id));
        return 0;
    }

    // ---------------- 商店管理 ----------------

    private static int shopCreate(CommandContext<CommandSourceStack> ctx, String displayName, String currency) {
        String id = StringArgumentType.getString(ctx, "id");
        if (ShopManager.get(id) != null) {
            ctx.getSource().sendFailure(Component.translatable("qshop.cmd.shop_exists", id));
            return 0;
        }
        Shop shop = new Shop();
        shop.id = id;
        shop.displayName = displayName == null ? "" : displayName;
        // 默认货币:参数为空时默认金币(coins)
        shop.currency = (currency == null || currency.isEmpty()) ? "coins" : currency;
        shop.uuid = java.util.UUID.randomUUID();
        ShopManager.save(shop);
        ctx.getSource().sendSuccess(() -> Component.translatable("qshop.cmd.shop_created", id), true);
        return 1;
    }

    // ---------------- 动态价格管理 ----------------

    private static int dynamicReset(CommandContext<CommandSourceStack> ctx, int tabIndex, int entryIndex) {
        String shopRef = StringArgumentType.getString(ctx, "shop");
        Shop shop = ShopManager.byIdOrUuid(shopRef);
        if (shop == null) {
            ctx.getSource().sendFailure(Component.translatable("qshop.msg.shop_missing", shopRef));
            return 0;
        }
        if (tabIndex < 0 || entryIndex < 0) {
            DynamicPricingService.resetShop(ctx.getSource().getServer(), shop);
            ctx.getSource().sendSuccess(() -> Component.translatable("qshop.cmd.dynamic_reset_shop", shop.id), true);
            return 1;
        }
        if (!DynamicPricingService.resetEntry(ctx.getSource().getServer(), shop, tabIndex, entryIndex)) {
            ctx.getSource().sendFailure(Component.translatable("qshop.msg.invalid_entry"));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatable("qshop.cmd.dynamic_reset_entry",
                shop.id, tabIndex, entryIndex), true);
        return 1;
    }

    // ---------------- 编辑 ----------------

    private static int addEntry(CommandContext<CommandSourceStack> ctx, double priceArg) {
        CommandSourceStack src = ctx.getSource();
        Shop shop = ShopManager.byIdOrUuid(StringArgumentType.getString(ctx, "shop"));
        if (shop == null) {
            src.sendFailure(Component.translatable("qshop.msg.shop_missing", StringArgumentType.getString(ctx, "shop")));
            return 0;
        }
        if (!(src.getEntity() instanceof ServerPlayer player)) {
            src.sendFailure(Component.translatable("qshop.cmd.player_required"));
            return 0;
        }
        String typeName = StringArgumentType.getString(ctx, "type").toUpperCase();
        double price = priceArg >= 0 ? priceArg : 1.0;
        String currency = getArgOr(ctx, "currency", CurrencyRegistry.firstId());

        ShopEntryType type;
        try {
            type = ShopEntryType.valueOf(typeName);
        } catch (IllegalArgumentException ex) {
            src.sendFailure(Component.translatable("qshop.cmd.bad_type"));
            return 0;
        }
        if (!ShopManager.addEntryFromHeld(player, shop, type, price, currency)) {
            src.sendFailure(Component.translatable("qshop.cmd.need_item"));
            return 0;
        }
        src.sendSuccess(() -> Component.translatable("qshop.cmd.entry_added", shop.entries.size() - 1), true);
        return 1;
    }

    private static int removeEntry(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        Shop shop = ShopManager.byIdOrUuid(StringArgumentType.getString(ctx, "shop"));
        int index = IntegerArgumentType.getInteger(ctx, "index");
        if (shop == null || index < 0 || index >= shop.entries.size()) {
            return 0;
        }
        shop.entries.remove(index);
        ShopManager.save(shop);
        src.sendSuccess(() -> Component.translatable("qshop.cmd.entry_removed", index), true);
        return 1;
    }

    private static int setItem(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        Shop shop = ShopManager.byIdOrUuid(StringArgumentType.getString(ctx, "shop"));
        int index = IntegerArgumentType.getInteger(ctx, "index");
        if (shop == null || index < 0 || index >= shop.entries.size()) {
            return 0;
        }
        if (!(src.getEntity() instanceof ServerPlayer player)) {
            src.sendFailure(Component.translatable("qshop.cmd.player_required"));
            return 0;
        }
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty()) {
            src.sendFailure(Component.translatable("qshop.cmd.need_item"));
            return 0;
        }
        ShopEntry e = shop.entries.get(index);
        if (e.type == ShopEntryType.BARTER) {
            if (!e.receive.isEmpty()) {
                e.receive.set(0, held.copy());
            } else {
                e.receive.add(held.copy());
            }
            ItemStack off = player.getOffhandItem();
            if (!off.isEmpty()) {
                if (!e.give.isEmpty()) {
                    e.give.set(0, off.copy());
                } else {
                    e.give.add(off.copy());
                }
            }
        } else {
            e.item = held.copy();
        }
        ShopManager.save(shop);
        src.sendSuccess(() -> Component.translatable("qshop.cmd.entry_updated", index, "item"), true);
        return 1;
    }

    private static int setField(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        Shop shop = ShopManager.byIdOrUuid(StringArgumentType.getString(ctx, "shop"));
        int index = IntegerArgumentType.getInteger(ctx, "index");
        if (shop == null || index < 0 || index >= shop.entries.size()) {
            return 0;
        }
        String field = StringArgumentType.getString(ctx, "field").toLowerCase();
        String value = StringArgumentType.getString(ctx, "value");
        ShopEntry e = shop.entries.get(index);
        try {
            switch (field) {
                case "price" -> e.price = Math.max(0, Double.parseDouble(value));
                case "currency" -> e.currencyId = value;
                case "globallimit" -> e.globalLimit = Math.max(-1, Integer.parseInt(value));
                case "playerlimit" -> e.playerLimit = Math.max(-1, Integer.parseInt(value));
                case "reset" -> e.reset = LimitReset.fromName(value);
                default -> {
                    src.sendFailure(Component.translatable("qshop.cmd.unknown_field", field));
                    return 0;
                }
            }
        } catch (NumberFormatException ex) {
            src.sendFailure(Component.translatable("qshop.cmd.bad_number", value));
            return 0;
        }
        ShopManager.save(shop);
        src.sendSuccess(() -> Component.translatable("qshop.cmd.entry_updated", index, field), true);
        return 1;
    }

    private static String getArgOr(CommandContext<CommandSourceStack> ctx, String name, String def) {
        try {
            return StringArgumentType.getString(ctx, name);
        } catch (IllegalArgumentException e) {
            return def;
        }
    }
}
