package com.qshop.shop;

import com.qshop.util.ItemStackData;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.qshop.api.RequesterVisibility;
import com.qshop.jei.JeiPolicy;
import com.qshop.util.QLang;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.TagParser;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.resources.Identifier;
import net.minecraft.core.RegistryAccess;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

/**
 * 商店 JSON 序列化 / 反序列化。
 *
 * <p>物品的三种写法(读取时都支持,保存时统一写为 base64):
 * <pre>
 * "minecraft:diamond"                       - 物品 id,数量 1
 * {"item": "minecraft:diamond", "count": 4} - 物品 id + 数量
 * {"item": "minecraft:diamond", "count": 1,
 *  "nbt": "{...snbt...}"}                   - 物品 id + 数量 + NBT(SNBT 格式)
 * "H4sIAAAAAA...(base64)"                   - 模组保存的压缩 NBT base64 格式
 * </pre>
 */
public final class ShopJson {

    private static final Logger LOGGER = LogManager.getLogger("QShop");
    // Schema-only operations do not require the Minecraft item registries to be bootstrapped.
    private static final class ItemRegistries {
        static final RegistryAccess ACCESS = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    }


    // Shared by JSON files and the KubeJS options object; absent keys keep legacy behavior.
    public static void readPricingOptions(JsonObject source, DynamicPricing dp) {
        if (source.has("marketId")) dp.marketId = source.get("marketId").isJsonPrimitive()
                && source.getAsJsonPrimitive("marketId").isString() ? source.get("marketId").getAsString() : "!invalid";
        if (source.has("marketUnitsPerTrade")) {
            dp.marketUnitsPerTrade = 0;
            var weight = source.get("marketUnitsPerTrade");
            if (weight.isJsonPrimitive() && weight.getAsJsonPrimitive().isNumber()) {
                try { dp.marketUnitsPerTrade = weight.getAsBigDecimal().intValueExact(); }
                catch (ArithmeticException ignored) {}
            }
        }
        if (source.has("quoteSide")) dp.quoteSide = source.get("quoteSide").getAsString();
        if (source.has("quoteCurrency")) dp.quoteCurrency = source.get("quoteCurrency").getAsString();
        if (source.has("randomV2")) dp.randomV2 = source.get("randomV2").getAsBoolean();
        if (source.has("referenceUnits")) dp.referenceUnits = source.get("referenceUnits").getAsLong();
        if (source.has("maxPeriods")) dp.maxPeriods = source.get("maxPeriods").getAsInt();
        if (source.has("maxImpactPercent")) dp.maxImpactPercent = source.get("maxImpactPercent").getAsDouble();
        if (source.has("idleGrace")) dp.idleGrace = source.get("idleGrace").getAsInt();
        if (source.has("idleGainPercent")) dp.idleGainPercent = source.get("idleGainPercent").getAsDouble();
        if (source.has("idleCapPercent")) dp.idleCapPercent = source.get("idleCapPercent").getAsDouble();
        if (source.has("periodCapPercent")) dp.periodCapPercent = source.get("periodCapPercent").getAsDouble();
        if (source.has("totalCapPercent")) dp.totalCapPercent = source.get("totalCapPercent").getAsDouble();
    }

    private static void writePricingOptions(JsonObject target, DynamicPricing dp) {
        if (dp.hasMarketLink()) {
            target.addProperty("marketId", dp.marketId);
            if (dp.marketUnitsPerTrade != 1) target.addProperty("marketUnitsPerTrade", dp.marketUnitsPerTrade);
        }
        target.addProperty("quoteSide", dp.quoteSide);
        target.addProperty("quoteCurrency", dp.quoteCurrency);
        target.addProperty("randomV2", dp.randomV2);
        target.addProperty("referenceUnits", dp.referenceUnits);
        target.addProperty("maxPeriods", dp.maxPeriods);
        target.addProperty("maxImpactPercent", dp.maxImpactPercent);
        target.addProperty("idleGrace", dp.idleGrace);
        target.addProperty("idleGainPercent", dp.idleGainPercent);
        target.addProperty("idleCapPercent", dp.idleCapPercent);
        target.addProperty("periodCapPercent", dp.periodCapPercent);
        target.addProperty("totalCapPercent", dp.totalCapPercent);
    }

    private ShopJson() {
    }

    // ---------------- 物品 ----------------

    public static String stackToBase64(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return "";
        }
        CompoundTag tag = (CompoundTag) ItemStack.CODEC
                .encodeStart(ItemRegistries.ACCESS.createSerializationContext(NbtOps.INSTANCE), normalizeCustomData(stack.copy()))
                .getOrThrow();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            NbtIo.writeCompressed(tag, out);
        } catch (IOException e) {
            throw new RuntimeException("Failed to serialize item", e);
        }
        return Base64.getEncoder().encodeToString(out.toByteArray());
    }

    public static ItemStack stackFromBase64(String s) {
        if (s == null || s.isEmpty()) {
            return ItemStack.EMPTY;
        }
        try {
            byte[] bytes = Base64.getDecoder().decode(s);
            CompoundTag tag = NbtIo.readCompressed(new ByteArrayInputStream(bytes),
                    net.minecraft.nbt.NbtAccounter.unlimitedHeap());
            return normalizeCustomData(ItemStack.CODEC
                    .parse(ItemRegistries.ACCESS.createSerializationContext(NbtOps.INSTANCE), tag)
                    .result()
                    .orElse(ItemStack.EMPTY));
        } catch (Exception e) {
            return ItemStack.EMPTY;
        }
    }

    /** 空 custom_data 组件归一为"没有该组件"(与 ItemHelper.sameItem 的判定保持一致) */
    private static ItemStack normalizeCustomData(ItemStack stack) {
        if (stack != null && !stack.isEmpty()) {
            CompoundTag custom = ItemStackData.getCustomTag(stack);
            if (custom != null && custom.isEmpty()) {
                stack.remove(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
            }
        }
        return stack;
    }

    /** 解析物品的三种写法,失败时抛出异常 */
    public static ItemStack parseItem(JsonElement el) {
        if (el == null || el.isJsonNull()) {
            return ItemStack.EMPTY;
        }
        try {
            if (el.isJsonPrimitive()) {
                String s = el.getAsString();
                if (s.isEmpty()) {
                    return ItemStack.EMPTY;
                }
                if (s.startsWith("H4sI")) {
                    return stackFromBase64(s);
                }
                Item item = BuiltInRegistries.ITEM.get(Identifier.parse(s)).map(holder -> holder.value()).orElse(net.minecraft.world.item.Items.AIR);
                if (item == null || item == net.minecraft.world.item.Items.AIR) {
                    throw new IllegalArgumentException("Unknown item: " + s);
                }
                return new ItemStack(item, 1);
            }
            if (el.isJsonObject()) {
                JsonObject o = el.getAsJsonObject();
                String itemId = o.has("item") ? o.get("item").getAsString() : "";
                if (itemId.isEmpty()) {
                    return ItemStack.EMPTY;
                }
                if (itemId.startsWith("H4sI")) {
                    return stackFromBase64(itemId);
                }
                Item item = BuiltInRegistries.ITEM.get(Identifier.parse(itemId)).map(holder -> holder.value()).orElse(net.minecraft.world.item.Items.AIR);
                // ITEM 注册表是 DefaultedRegistry:未注册 id 返回默认值 AIR 而非 null,
                // 需显式判空,避免未知物品被静默解析成空条目
                if (item == null || item == net.minecraft.world.item.Items.AIR) {
                    throw new IllegalArgumentException("Unknown item: " + itemId);
                }
                int count = o.has("count") ? Math.max(1, o.get("count").getAsInt()) : 1;
                ItemStack stack = new ItemStack(item, count);
                if (o.has("nbt") && o.get("nbt").isJsonPrimitive()) {
                    ItemStackData.setCustomTag(stack, TagParser.parseCompoundFully(o.get("nbt").getAsString()));
                }
                return stack;
            }
        } catch (Exception e) {
            throw new RuntimeException("Failed to parse item: " + el, e);
        }
        return ItemStack.EMPTY;
    }

    // ---------------- 交易条目 ----------------

    private static final String JEI_MODE_KEY = "jeiMode";
    private static final String JEI_SHOP_DESCRIPTION_KEY = "jeiDescription";

    private static JeiPolicy.Mode readJeiMode(JsonObject source) {
        JsonElement mode = source.get(JEI_MODE_KEY);
        if (mode == null) return JeiPolicy.Mode.INHERIT;
        if (!mode.isJsonPrimitive() || !mode.getAsJsonPrimitive().isString()) {
            LOGGER.warn("QShop: JEI mode must be a string; treating it as HIDDEN");
            return JeiPolicy.Mode.HIDDEN;
        }
        return JeiPolicy.Mode.fromName(mode.getAsString());
    }

    private static void writeJeiMode(JsonObject target, JeiPolicy.Mode mode) {
        if (mode != null && mode != JeiPolicy.Mode.INHERIT) {
            target.addProperty(JEI_MODE_KEY, mode.name());
        }
    }

    private static RequesterVisibility.Mode readRequesterVisibility(JsonObject source) {
        JsonElement value = source.get(RequesterVisibility.JSON_KEY);
        if (value == null) return RequesterVisibility.Mode.INHERIT;
        return value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
                ? RequesterVisibility.Mode.fromName(value.getAsString()) : RequesterVisibility.Mode.HIDDEN;
    }

    private static void writeRequesterVisibility(JsonObject target, RequesterVisibility.Mode mode) {
        if (mode != RequesterVisibility.Mode.INHERIT) {
            target.addProperty(RequesterVisibility.JSON_KEY,
                    mode == null ? RequesterVisibility.Mode.HIDDEN.name() : mode.name());
        }
    }

    public static JsonObject entryToJson(ShopEntry e) {
        JsonObject o = new JsonObject();
        e.ensureUuid();
        o.addProperty("uuid", e.uuid);
        o.addProperty("type", e.type.name());
        writeJeiMode(o, e.jeiMode);
        writeRequesterVisibility(o, e.requesterVisibility);
        if (e.displayName != null && !e.displayName.isEmpty()) {
            o.addProperty("displayName", e.displayName);
        }
        if (e.description != null && !e.description.isEmpty()) {
            o.addProperty("description", e.description);
        }
        if (e.displayItem != null && !e.displayItem.isEmpty()) {
            o.addProperty("displayItem", stackToBase64(e.displayItem));
        }
        if (e.layoutMode != null && e.layoutMode != EntryLayoutMode.AUTO) {
            o.addProperty("layout", e.layoutMode.name());
        }
        if (e.usesStructuredJson()) {
            o.add("pay", sideToJson(e.effectivePayItems(), e.effectivePayCurrencies()));
            o.add("reward", sideToJson(e.effectiveRewardItems(), e.effectiveRewardCurrencies()));
        } else if (e.type == ShopEntryType.BARTER) {
            JsonArray give = new JsonArray();
            for (ItemStack s : e.give) {
                give.add(new com.google.gson.JsonPrimitive(stackToBase64(s)));
            }
            o.add("give", give);
            JsonArray receive = new JsonArray();
            for (ItemStack s : e.receive) {
                receive.add(new com.google.gson.JsonPrimitive(stackToBase64(s)));
            }
            o.add("receive", receive);
            o.addProperty("currency", e.currencyId == null ? "" : e.currencyId);
            o.addProperty("price", e.price);
        } else {
            o.addProperty("item", stackToBase64(e.item));
            o.addProperty("currency", e.currencyId == null ? "" : e.currencyId);
            o.addProperty("price", e.price);
        }
        if (e.globalLimit > 0) {
            o.addProperty("globalLimit", e.globalLimit);
        }
        if (e.playerLimit > 0) {
            o.addProperty("playerLimit", e.playerLimit);
        }
        if (e.reset != LimitReset.NEVER) {
            o.addProperty("limitReset", e.reset.name());
        }
        if (e.dynamicPricing != null && (e.dynamicPricing.enabled || e.dynamicPricing.hasMarketLink())) {
            e.dynamicPricing.sanitize();
            JsonObject dp = new JsonObject();
            dp.addProperty("enabled", e.dynamicPricing.enabled);
            dp.addProperty("mode", e.dynamicPricing.mode.name());
            dp.addProperty("scope", e.dynamicPricing.scope.name());
            dp.addProperty("direction", e.dynamicPricing.direction.name());
            dp.addProperty("countBy", e.dynamicPricing.countBy.name());
            dp.addProperty("stepVolume", e.dynamicPricing.stepVolume);
            dp.addProperty("stepPercent", e.dynamicPricing.stepPercent);
            dp.addProperty("minMultiplier", e.dynamicPricing.minMultiplier);
            dp.addProperty("maxMultiplier", e.dynamicPricing.maxMultiplier);
            dp.addProperty("reset", e.dynamicPricing.reset.name());
            dp.addProperty("randomInterval", e.dynamicPricing.randomInterval.name());
            dp.addProperty("randomVolumeImpactPercent", e.dynamicPricing.randomVolumeImpactPercent);
            writePricingOptions(dp, e.dynamicPricing);
            o.add("dynamicPricing", dp);
        }
        if (!e.commands.isEmpty()) {
            JsonArray cmds = new JsonArray();
            for (ShopCommand c : e.commands) {
                JsonObject co = new JsonObject();
                co.addProperty("command", c.command);
                co.addProperty("op", c.op);
                co.addProperty("silent", c.silent);
                cmds.add(co);
            }
            o.add("commands", cmds);
        }
        if (!e.requiredQuests.isEmpty()) {
            JsonArray arr = new JsonArray();
            for (String q : e.requiredQuests) {
                arr.add(q);
            }
            o.add("requiredQuests", arr);
        }
        if (!e.requiredStages.isEmpty()) {
            JsonArray arr = new JsonArray();
            for (String s : e.requiredStages) {
                arr.add(s);
            }
            o.add("requiredStages", arr);
        }
        if (!e.requiredStageDescriptions.isEmpty()) {
            JsonArray arr = new JsonArray();
            for (String description : e.requiredStageDescriptions) {
                arr.add(description == null ? "" : description);
            }
            o.add("requiredStageDescriptions", arr);
        }
        if (e.closeBeforeCommands) o.addProperty("closeBeforeCommands", true);
        if (e.showWhenRequirementsNotMet) {
            o.addProperty("showWhenRequirementsNotMet", true);
        }
        return o;
    }

    public static ShopEntry entryFromJson(JsonObject o) {
        ShopEntry e = new ShopEntry();
        e.jeiMode = readJeiMode(o);
        e.requesterVisibility = readRequesterVisibility(o);
        if (o.has("uuid") && !o.get("uuid").getAsString().isBlank()) {
            e.uuid = o.get("uuid").getAsString().trim();
        }
        e.ensureUuid();
        e.type = o.has("type") ? ShopEntryType.fromName(o.get("type").getAsString()) : ShopEntryType.BUY;
        if (o.has("displayName")) {
            e.displayName = o.get("displayName").getAsString();
        }
        if (o.has("description")) {
            e.description = o.get("description").getAsString();
        }
        if (o.has("displayItem")) {
            try {
                e.displayItem = parseItem(o.get("displayItem"));
            } catch (Exception ex) {
                e.displayItem = ItemStack.EMPTY;
            }
        }
        if (o.has("layout") && o.get("layout").isJsonPrimitive()) {
            e.layoutMode = EntryLayoutMode.fromName(o.get("layout").getAsString());
        }
        if (o.has("commands")) {
            parseCommands(o.getAsJsonArray("commands"), e.commands);
        }
        if (o.has("pay") || o.has("reward")) {
            java.util.List<ItemStack> payItems = new java.util.ArrayList<>();
            java.util.List<CurrencyAmount> payCurrencies = new java.util.ArrayList<>();
            java.util.List<ItemStack> rewardItems = new java.util.ArrayList<>();
            java.util.List<CurrencyAmount> rewardCurrencies = new java.util.ArrayList<>();
            if (o.has("pay") && o.get("pay").isJsonObject()) {
                parseSide(o.getAsJsonObject("pay"), payItems, payCurrencies, null);
            }
            if (o.has("reward") && o.get("reward").isJsonObject()) {
                parseSide(o.getAsJsonObject("reward"), rewardItems, rewardCurrencies, e.commands);
            }
            e.applyStructured(payItems, payCurrencies, rewardItems, rewardCurrencies, false);
        } else {
            if (e.type == ShopEntryType.BARTER) {
                if (o.has("give")) {
                    for (JsonElement el : o.getAsJsonArray("give")) {
                        ItemStack s = parseItem(el);
                        if (!s.isEmpty()) {
                            e.give.add(s);
                        }
                    }
                }
                if (o.has("receive")) {
                    for (JsonElement el : o.getAsJsonArray("receive")) {
                        ItemStack s = parseItem(el);
                        if (!s.isEmpty()) {
                            e.receive.add(s);
                        }
                    }
                }
            } else {
                e.item = parseItem(o.get("item"));
            }
            e.currencyId = o.has("currency") ? o.get("currency").getAsString() : "";
            e.price = o.has("price") ? Math.max(0, o.get("price").getAsDouble()) : 0;
            // 支持简写 prices 数组（向后兼容扩展）
            if (o.has("prices") && o.get("prices").isJsonArray()) {
                java.util.List<CurrencyAmount> multi = parseCurrencies(o.getAsJsonArray("prices"));
                if (!multi.isEmpty()) {
                    java.util.List<ItemStack> pi = e.effectivePayItems();
                    java.util.List<ItemStack> ri = e.effectiveRewardItems();
                    if (e.type == ShopEntryType.SELL) {
                        e.applyStructured(pi, java.util.List.of(), ri, multi, true);
                    } else {
                        e.applyStructured(pi, multi, ri, java.util.List.of(), true);
                    }
                }
            }
        }
        e.globalLimit = o.has("globalLimit") ? o.get("globalLimit").getAsInt() : -1;
        e.playerLimit = o.has("playerLimit") ? o.get("playerLimit").getAsInt() : -1;
        e.reset = o.has("limitReset") ? LimitReset.fromName(o.get("limitReset").getAsString()) : LimitReset.NEVER;
        if (o.has("dynamicPricing") && o.get("dynamicPricing").isJsonObject()) {
            JsonObject dp = o.getAsJsonObject("dynamicPricing");
            DynamicPricing cfg = new DynamicPricing();
            cfg.enabled = !dp.has("enabled") || dp.get("enabled").getAsBoolean();
            if (dp.has("mode")) cfg.mode = DynamicPricing.CurveMode.fromName(dp.get("mode").getAsString());
            if (dp.has("scope")) cfg.scope = DynamicPricing.Scope.fromName(dp.get("scope").getAsString());
            if (dp.has("direction")) cfg.direction = DynamicPricing.Direction.fromName(dp.get("direction").getAsString());
            if (dp.has("countBy")) cfg.countBy = DynamicPricing.CountBy.fromName(dp.get("countBy").getAsString());
            if (dp.has("stepVolume")) cfg.stepVolume = dp.get("stepVolume").getAsLong();
            if (dp.has("stepPercent")) cfg.stepPercent = dp.get("stepPercent").getAsDouble();
            if (dp.has("minMultiplier")) cfg.minMultiplier = dp.get("minMultiplier").getAsDouble();
            if (dp.has("maxMultiplier")) cfg.maxMultiplier = dp.get("maxMultiplier").getAsDouble();
            if (dp.has("reset")) cfg.reset = DynamicPricing.ResetMode.fromName(dp.get("reset").getAsString());
            if (dp.has("randomInterval")) cfg.randomInterval = DynamicPricing.RandomInterval.fromName(dp.get("randomInterval").getAsString());
            if (dp.has("randomVolumeImpactPercent")) cfg.randomVolumeImpactPercent = dp.get("randomVolumeImpactPercent").getAsDouble();
            readPricingOptions(dp, cfg);
            cfg.sanitize();
            e.dynamicPricing = cfg;
        }
        if (o.has("requiredQuests")) {
            for (JsonElement el : o.getAsJsonArray("requiredQuests")) {
                String q = el.getAsString();
                if (q != null && !q.isBlank()) {
                    e.requiredQuests.add(q.trim());
                }
            }
        }
        if (o.has("requiredStages")) {
            for (JsonElement el : o.getAsJsonArray("requiredStages")) {
                String s = el.getAsString();
                if (s != null && !s.isBlank()) {
                    e.requiredStages.add(s.trim());
                }
            }
        }
        if (o.has("requiredStageDescriptions")) {
            for (JsonElement el : o.getAsJsonArray("requiredStageDescriptions")) {
                e.requiredStageDescriptions.add(el.getAsString().trim());
            }
        }
        e.closeBeforeCommands = o.has("closeBeforeCommands") && o.get("closeBeforeCommands").getAsBoolean();
        e.showWhenRequirementsNotMet = o.has("showWhenRequirementsNotMet")
                && o.get("showWhenRequirementsNotMet").getAsBoolean();
        if (e.dynamicPricing != null && e.dynamicPricing.enabled && !EntryPricingRule.resolve(e).valid()) {
            LOGGER.warn("QShop: entry {} has no unique dynamic quote; using fixed amounts until quoteSide and quoteCurrency are set", e.uuid);
        }
        return e;
    }

    private static JsonObject sideToJson(List<ItemStack> items, List<CurrencyAmount> currencies) {
        JsonObject side = new JsonObject();
        if (!items.isEmpty()) {
            JsonArray arr = new JsonArray();
            for (ItemStack s : items) {
                arr.add(new com.google.gson.JsonPrimitive(stackToBase64(s)));
            }
            side.add("items", arr);
        }
        if (!currencies.isEmpty()) {
            JsonArray arr = new JsonArray();
            for (CurrencyAmount ca : currencies) {
                JsonObject co = new JsonObject();
                co.addProperty("currency", ca.currencyId());
                co.addProperty("amount", ca.amount());
                arr.add(co);
            }
            side.add("currencies", arr);
        }
        return side;
    }

    private static void parseSide(JsonObject side, List<ItemStack> itemsOut,
                                  List<CurrencyAmount> currenciesOut, List<ShopCommand> cmdsOut) {
        if (side.has("items") && side.get("items").isJsonArray()) {
            for (JsonElement el : side.getAsJsonArray("items")) {
                ItemStack s = parseItem(el);
                if (!s.isEmpty()) {
                    itemsOut.add(s);
                }
            }
        }
        if (side.has("currencies") && side.get("currencies").isJsonArray()) {
            currenciesOut.addAll(parseCurrencies(side.getAsJsonArray("currencies")));
        }
        if (cmdsOut != null && side.has("commands") && side.get("commands").isJsonArray()) {
            parseCommands(side.getAsJsonArray("commands"), cmdsOut);
        }
    }

    private static List<CurrencyAmount> parseCurrencies(JsonArray arr) {
        List<CurrencyAmount> out = new java.util.ArrayList<>();
        for (JsonElement el : arr) {
            if (!el.isJsonObject()) continue;
            JsonObject co = el.getAsJsonObject();
            String cid = co.has("currency") ? co.get("currency").getAsString()
                    : (co.has("id") ? co.get("id").getAsString() : "");
            double amt = co.has("amount") ? co.get("amount").getAsDouble()
                    : (co.has("price") ? co.get("price").getAsDouble() : 0D);
            CurrencyAmount ca = new CurrencyAmount(cid, amt);
            if (ca.isValid()) {
                out.add(ca);
            }
        }
        return out;
    }

    private static void parseCommands(JsonArray arr, List<ShopCommand> target) {
        for (JsonElement el : arr) {
            if (!el.isJsonObject()) continue;
            JsonObject co = el.getAsJsonObject();
            ShopCommand c = new ShopCommand();
            c.command = co.has("command") ? co.get("command").getAsString() : "";
            c.op = co.has("op") && co.get("op").getAsBoolean();
            c.silent = !co.has("silent") || co.get("silent").getAsBoolean();
            if (!c.command.isEmpty()) {
                target.add(c);
            }
        }
    }

    // ---------------- 商店 ----------------

    public static JsonObject shopToJson(Shop shop) {
        JsonObject o = new JsonObject();
        o.addProperty("id", shop.id);
        writeJeiMode(o, shop.jeiMode);
        writeRequesterVisibility(o, shop.requesterVisibility);
        if (shop.jeiDescription != null && !shop.jeiDescription.isBlank()) {
            o.addProperty(JEI_SHOP_DESCRIPTION_KEY, shop.jeiDescription);
        }
        o.addProperty("uuid", shop.uuid == null ? UUID.randomUUID().toString() : shop.uuid.toString());
        if (shop.displayName != null && !shop.displayName.isEmpty()) {
            o.addProperty("displayName", shop.displayName);
        }
        if (shop.currency != null && !shop.currency.isEmpty()) {
            o.addProperty("currency", shop.currency);
        }
        o.addProperty("icon", stackToBase64(shop.icon));
        shop.ensureTabs();
        // 子商店列表
        JsonArray tabs = new JsonArray();
        for (ShopTab t : shop.tabs) {
            JsonObject to = new JsonObject();
            writeJeiMode(to, t.jeiMode);
            writeRequesterVisibility(to, t.requesterVisibility);
            t.ensureUuid();
            to.addProperty("uuid", t.uuid);
            if (t.name != null && !t.name.isEmpty()) {
                to.addProperty("name", t.name);
            }
            if (t.description != null && !t.description.isEmpty()) {
                to.addProperty("description", t.description);
            }
            if (t.icon != null && !t.icon.isEmpty()) {
                to.addProperty("icon", stackToBase64(t.icon));
            }
            if (!t.requiredQuests.isEmpty()) {
                JsonArray arr = new JsonArray();
                for (String q : t.requiredQuests) {
                    arr.add(q);
                }
                to.add("requiredQuests", arr);
            }
            if (!t.requiredStages.isEmpty()) {
                JsonArray arr = new JsonArray();
                for (String s : t.requiredStages) {
                    arr.add(s);
                }
                to.add("requiredStages", arr);
            }
            if (!t.requiredStageDescriptions.isEmpty()) {
                JsonArray arr = new JsonArray();
                for (String description : t.requiredStageDescriptions) {
                    arr.add(description == null ? "" : description);
                }
                to.add("requiredStageDescriptions", arr);
            }
            if (t.showWhenRequirementsNotMet) {
                to.addProperty("showWhenRequirementsNotMet", true);
            }
            if (!t.hideWhenEmpty) {
                to.addProperty("hideWhenEmpty", false);
            }
            JsonArray es = new JsonArray();
            for (ShopEntry e : t.entries) {
                es.add(entryToJson(e));
            }
            to.add("entries", es);
            tabs.add(to);
        }
        o.add("tabs", tabs);
        // 兼容旧版本:entries = 第一个子商店
        JsonArray entries = new JsonArray();
        if (!shop.tabs.isEmpty()) {
            for (ShopEntry e : shop.tabs.get(0).entries) {
                entries.add(entryToJson(e));
            }
        }
        o.add("entries", entries);
        return o;
    }

    /** 解析一个交易条目 JSON,跳过完全空条目(COMMAND 与纯货币兑换允许无物品) */
    private static void parseEntryInto(Shop shop, JsonElement el, List<ShopEntry> target) {
        try {
            ShopEntry entry = entryFromJson(el.getAsJsonObject());
            if (entry.type != ShopEntryType.COMMAND && entry.isEmptyTrade()) {
                LOGGER.warn("QShop: 商店 {} 跳过空交易条目", shop.id);
                return;
            }
            target.add(entry);
        } catch (Exception e) {
            LOGGER.warn("QShop: 商店 {} 跳过无效交易条目: {}", shop.id, e.getMessage());
        }
    }

    /** Only canonical tab entries participate; the top-level entries array can be a legacy mirror. */
    static boolean seedMissingEntryIds(JsonObject doc) {
        if (doc.has("tabs") && doc.get("tabs").isJsonArray() && doc.getAsJsonArray("tabs").size() > 0) {
            JsonElement first = doc.getAsJsonArray("tabs").get(0);
            boolean changed = first.isJsonObject() && syncLegacyMirror(doc, first.getAsJsonObject());
            for (JsonElement tab : doc.getAsJsonArray("tabs")) {
                if (tab.isJsonObject()) {
                    JsonObject row = tab.getAsJsonObject();
                    if (rawId(row).isEmpty()) {
                        row.addProperty("uuid", UUID.randomUUID().toString());
                        changed = true;
                    }
                    changed |= seedIdsIn(row);
                }
            }
            return changed;
        }
        return seedIdsIn(doc);
    }

    /** When both formats describe the same row, retain an existing ID from either representation. */
    private static boolean syncLegacyMirror(JsonObject doc, JsonObject firstTab) {
        if (!doc.has("entries") || !doc.get("entries").isJsonArray()
                || !firstTab.has("entries") || !firstTab.get("entries").isJsonArray()) return false;
        JsonArray legacy = doc.getAsJsonArray("entries"), canonical = firstTab.getAsJsonArray("entries");
        boolean changed = false;
        for (int i = 0; i < Math.min(legacy.size(), canonical.size()); i++) {
            if (!legacy.get(i).isJsonObject() || !canonical.get(i).isJsonObject()) continue;
            JsonObject a = legacy.get(i).getAsJsonObject(), b = canonical.get(i).getAsJsonObject();
            String aid = rawId(a), bid = rawId(b);
            if (!aid.isEmpty() && !bid.isEmpty()) continue;
            JsonObject left = a.deepCopy(), right = b.deepCopy();
            left.remove("uuid"); right.remove("uuid");
            if (!left.equals(right)) continue; // different entries at the same old slot are not aliases
            String id = !bid.isEmpty() ? bid : !aid.isEmpty() ? aid : UUID.randomUUID().toString();
            if (aid.isEmpty()) a.addProperty("uuid", id);
            if (bid.isEmpty()) b.addProperty("uuid", id);
            changed = true;
        }
        return changed;
    }

    private static String rawId(JsonObject entry) {
        JsonElement id = entry.get("uuid");
        return id != null && id.isJsonPrimitive() ? id.getAsString().trim() : "";
    }

    private static boolean seedIdsIn(JsonObject container) {
        if (!container.has("entries") || !container.get("entries").isJsonArray()) return false;
        boolean changed = false;
        for (JsonElement el : container.getAsJsonArray("entries")) {
            if (!el.isJsonObject()) continue;
            JsonObject entry = el.getAsJsonObject();
            if (!entry.has("uuid") || entry.get("uuid").isJsonNull()
                    || (entry.get("uuid").isJsonPrimitive() && entry.get("uuid").getAsString().isBlank())) {
                entry.addProperty("uuid", UUID.randomUUID().toString());
                changed = true;
            }
        }
        return changed;
    }


    static void requireUniqueEntryId(String shopId, String entryId, java.util.Set<String> seen) {
        if (entryId == null || entryId.isBlank() || !seen.add(entryId))
            throw new IllegalArgumentException("Missing or duplicate entry ID in shop " + shopId + ": " + entryId);
    }

    static void validateEntryIds(Shop shop) {
        if (shop.id == null || shop.id.isBlank() || shop.id.indexOf('|') >= 0) {
            throw new IllegalArgumentException("Invalid shop id: the legacy scope separator | is reserved");
        }
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (ShopTab tab : shop.tabs) {
            for (ShopEntry entry : tab.entries) {
                requireUniqueEntryId(shop.id, entry.uuid, ids);
            }
        }
    }

    /** Parse one shop, rejecting ambiguous persistent entry IDs before installation. */
    public static Shop shopFromJson(JsonObject o) {
        Shop shop = new Shop();
        shop.jeiMode = readJeiMode(o);
        shop.requesterVisibility = readRequesterVisibility(o);
        JsonElement catalogDescription = o.get(JEI_SHOP_DESCRIPTION_KEY);
        if (catalogDescription != null && catalogDescription.isJsonPrimitive()
                && catalogDescription.getAsJsonPrimitive().isString()) {
            shop.jeiDescription = catalogDescription.getAsString();
        }
        shop.id = o.has("id") ? o.get("id").getAsString() : "";
        if (shop.id.isEmpty()) {
            return null;
        }
        if (o.has("uuid")) {
            try {
                shop.uuid = UUID.fromString(o.get("uuid").getAsString());
            } catch (Exception e) {
                shop.uuid = null;
            }
        } else {
            shop.uuid = null;
        }
        if (o.has("displayName")) {
            shop.displayName = o.get("displayName").getAsString();
        }
        // 旧版默认中文名迁移到语言键：只精确匹配 starter 商店的出厂默认名。
        if ("starter".equals(shop.id) && "新手商店".equals(shop.displayName)) {
            shop.displayName = QLang.PREFIX + "qshop.shop.starter";
        }
        if (o.has("currency")) {
            shop.currency = o.get("currency").getAsString();
        }
        if (o.has("icon")) {
            try {
                shop.icon = parseItem(o.get("icon"));
            } catch (Exception e) {
                LOGGER.warn("商店 {} 图标解析失败,忽略", shop.id);
            }
        }
        // 旧格式:直接读取 entries(生成一个默认子商店)
        if (o.has("entries")) {
            for (JsonElement el : o.getAsJsonArray("entries")) {
                parseEntryInto(shop, el, shop.entries);
            }
        }
        // 新格式:子商店列表
        if (o.has("tabs")) {
            shop.tabs.clear();
            for (JsonElement el : o.getAsJsonArray("tabs")) {
                JsonObject to = el.getAsJsonObject();
                ShopTab t = new ShopTab();
                t.jeiMode = readJeiMode(to);
                t.requesterVisibility = readRequesterVisibility(to);
                if (to.has("uuid") && !to.get("uuid").getAsString().isBlank()) {
                    t.uuid = to.get("uuid").getAsString().trim();
                }
                t.ensureUuid();
                t.name = to.has("name") ? to.get("name").getAsString() : "";
                if ("starter".equals(shop.id) && "新手商店".equals(t.name)) {
                    t.name = QLang.PREFIX + "qshop.shop.starter";
                }
                t.description = to.has("description") ? to.get("description").getAsString() : "";
                if (to.has("icon")) {
                    try {
                        t.icon = parseItem(to.get("icon"));
                    } catch (Exception e) {
                        LOGGER.warn("商店 {} 子商店图标解析失败,忽略", shop.id);
                    }
                }
                if (to.has("requiredQuests")) {
                    for (JsonElement qe : to.getAsJsonArray("requiredQuests")) {
                        String q = qe.getAsString();
                        if (q != null && !q.isBlank()) {
                            t.requiredQuests.add(q.trim());
                        }
                    }
                }
                if (to.has("requiredStages")) {
                    for (JsonElement se : to.getAsJsonArray("requiredStages")) {
                        String s = se.getAsString();
                        if (s != null && !s.isBlank()) {
                            t.requiredStages.add(s.trim());
                        }
                    }
                }
                if (to.has("requiredStageDescriptions")) {
                    for (JsonElement de : to.getAsJsonArray("requiredStageDescriptions")) {
                        t.requiredStageDescriptions.add(de.getAsString().trim());
                    }
                }
                t.showWhenRequirementsNotMet = to.has("showWhenRequirementsNotMet")
                        && to.get("showWhenRequirementsNotMet").getAsBoolean();
                t.hideWhenEmpty = !to.has("hideWhenEmpty") || to.get("hideWhenEmpty").getAsBoolean();
                if (to.has("entries")) {
                    for (JsonElement ee : to.getAsJsonArray("entries")) {
                        parseEntryInto(shop, ee, t.entries);
                    }
                }
                shop.tabs.add(t);
            }
        }
        shop.ensureTabs();
        validateEntryIds(shop);
        return shop;
    }
}
