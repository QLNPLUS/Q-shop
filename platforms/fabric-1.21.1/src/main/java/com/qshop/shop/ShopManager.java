package com.qshop.shop;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.qshop.api.CurrencyService;
import com.qshop.currency.Currency;
import com.qshop.currency.CurrencyRegistry;
import com.qshop.data.QShopSavedData;
import com.qshop.net.ClientShopEntry;
import com.qshop.net.ClientTab;
import com.qshop.trade.DynamicPricingService;
import com.qshop.trade.RequirementCheck;
import com.qshop.net.OpenShopPacket;
import com.qshop.net.QShopNetwork;
import com.qshop.net.jei.JeiCatalogService;
import com.qshop.net.jei.StableEntryRef;
import com.qshop.wallet.IWallet;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * 商店管理器。商店定义文件位于世界目录下的 serverconfig/qshop/shops/,
 * 一个商店一个 JSON 文件,文件名为商店 id。
 */
public final class ShopManager {

    private static final Logger LOGGER = LogManager.getLogger("QShop");

    private static final Map<String, Shop> SHOPS = new LinkedHashMap<>();
    private static final Map<UUID, Shop> BY_UUID = new HashMap<>();

    private static final String CONFIG_DIRECTORY = "qshop";
    private static final String CURRENCIES_FILE = "currencies.json";
    private static final String SHOPS_DIRECTORY = "shops";
    private static final String DEFAULT_CURRENCIES_RESOURCE = "/config/qshop/currencies.json";
    private static final String DEFAULT_STARTER_RESOURCE = "/config/qshop/shops/starter.json";

    private static MinecraftServer server;

    private ShopManager() {
    }

    /** 服务器启动时调用 */
    public static void load(MinecraftServer srv) {
        server = srv;
        Path template = templateDir();
        ensureTemplateConfig(template);
        importDefaultConfig(template, worldConfigDir());
        reload();
    }

    /** Drop live per-world references; never write state while clearing a stopped server. */
    public static void clear(MinecraftServer stopped) {
        if (server != stopped) return;
        SHOPS.clear();
        BY_UUID.clear();
        CurrencyRegistry.clear();
        server = null;
    }

    /**
     * Creates the server-wide QShop template under config/qshop.
     * The template is initialized from resources only when its files do not exist.
     */
    private static void ensureTemplateConfig(Path template) {
        if (server == null || server.getServerDirectory() == null) {
            return;
        }
        try {
            Files.createDirectories(template);
            ensureTemplateFile(template.resolve(CURRENCIES_FILE), DEFAULT_CURRENCIES_RESOURCE,
                    defaultCurrenciesJson());

            Path shops = template.resolve(SHOPS_DIRECTORY);
            Files.createDirectories(shops);
            if (!containsShopJson(shops)) {
                ensureTemplateFile(shops.resolve("starter.json"), DEFAULT_STARTER_RESOURCE,
                        defaultStarterShopJson());
            }
        } catch (IOException e) {
            LOGGER.error("QShop: failed to initialize global QShop template at {}", template, e);
        }
    }

    private static void ensureTemplateFile(Path file, String resourcePath, String fallback) throws IOException {
        if (Files.exists(file)) {
            return;
        }
        Files.createDirectories(file.getParent());
        try (InputStream input = ShopManager.class.getResourceAsStream(resourcePath)) {
            if (input != null) {
                Files.copy(input, file);
            } else {
                Files.writeString(file, fallback);
            }
        }
        LOGGER.info("QShop: initialized template file {}", file);
    }

    /** Imports the global template into a new or empty world configuration. */
    private static void importDefaultConfig(Path source, Path target) {
        if (hasQShopConfig(target) || !Files.isDirectory(source)) {
            return;
        }
        boolean skipStarter = hasNonStarterShop(source);
        try {
            int copied = copyConfigTree(source, target, false, skipStarter);
            if (copied > 0) {
                LOGGER.info("QShop: imported {} template files from {} to {}", copied, source, target);
            }
        } catch (IOException e) {
            LOGGER.error("QShop: failed to import global QShop template from {}", source, e);
        }
    }

    private static boolean hasQShopConfig(Path directory) {
        if (!Files.isDirectory(directory)) {
            return false;
        }
        if (Files.isRegularFile(directory.resolve(CURRENCIES_FILE))) {
            return true;
        }
        return containsShopJson(directory.resolve(SHOPS_DIRECTORY));
    }

    private static boolean containsShopJson(Path directory) {
        if (!Files.isDirectory(directory)) {
            return false;
        }
        try (Stream<Path> files = Files.list(directory)) {
            return files.anyMatch(path -> Files.isRegularFile(path)
                    && path.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".json"));
        } catch (IOException e) {
            LOGGER.warn("QShop: failed to inspect shop files in {}", directory, e);
            return false;
        }
    }

    private static boolean hasNonStarterShop(Path source) {
        Path shops = source.resolve("shops");
        if (!Files.isDirectory(shops)) {
            return false;
        }
        try (Stream<Path> files = Files.list(shops)) {
            return files.anyMatch(path -> Files.isRegularFile(path)
                    && path.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".json")
                    && !path.getFileName().toString().equalsIgnoreCase("starter.json"));
        } catch (IOException e) {
            LOGGER.warn("QShop: failed to inspect default shop files in {}", shops, e);
            return false;
        }
    }

    private static boolean isStarterShop(Path relative) {
        return relative.getNameCount() == 2
                && relative.getName(0).toString().equalsIgnoreCase("shops")
                && relative.getName(1).toString().equalsIgnoreCase("starter.json");
    }

    private static int copyConfigTree(Path source, Path target, boolean overwrite, boolean skipStarter) throws IOException {
        if (!Files.isDirectory(source)) {
            return 0;
        }
        int copied = 0;
        try (Stream<Path> paths = Files.walk(source)) {
            for (Path path : paths.sorted().toList()) {
                Path relative = source.relativize(path);
                if (skipStarter && isStarterShop(relative)) {
                    LOGGER.info("QShop: skipped starter template because another shop is present");
                    continue;
                }
                Path destination = target.resolve(relative);
                if (Files.isDirectory(path)) {
                    Files.createDirectories(destination);
                } else if (Files.isRegularFile(path)) {
                    Files.createDirectories(destination.getParent());
                    if (overwrite) {
                        Files.copy(path, destination, StandardCopyOption.REPLACE_EXISTING);
                        copied++;
                    } else if (Files.notExists(destination)) {
                        Files.copy(path, destination);
                        copied++;
                    }
                }
            }
        }
        return copied;
    }

    /** Replaces matching world configuration files with the global template. */
    public static int overwriteConfig() {
        if (server == null || server.getServerDirectory() == null) {
            return -1;
        }
        Path template = templateDir();
        ensureTemplateConfig(template);
        try {
            int copied = copyConfigTree(template, worldConfigDir(), true, false);
            reload();
            return copied;
        } catch (IOException e) {
            LOGGER.error("QShop: failed to overwrite world configuration from {}", template, e);
            return -1;
        }
    }

    /** Saves the current world's configuration to the global template after backing it up. */
    public static int saveWorldConfigToTemplate() {
        if (server == null || server.getServerDirectory() == null) {
            return -1;
        }

        Path worldConfig = worldConfigDir();
        Path template = templateDir();
        if (!Files.isDirectory(worldConfig)) {
            LOGGER.error("QShop: world configuration directory does not exist: {}", worldConfig);
            return -1;
        }

        try {
            if (Files.exists(template)) {
                if (!Files.isDirectory(template)) {
                    LOGGER.error("QShop: global configuration path is not a directory: {}", template);
                    return -1;
                }
                String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS"));
                Path backup = Files.createTempDirectory(template.getParent(), "qshop-backup-" + timestamp + "-");
                copyConfigTree(template, backup, false, false);
                LOGGER.info("QShop: backed up global configuration from {} to {}", template, backup);
            }

            int copied = copyConfigTree(worldConfig, template, true, false);
            LOGGER.info("QShop: copied {} world configuration files from {} to {}", copied, worldConfig, template);
            return copied;
        } catch (IOException e) {
            LOGGER.error("QShop: failed to save world configuration from {} to {}", worldConfig, template, e);
            return -1;
        }
    }

    /** 重新读取全部商店文件(保留内存中已有的 uuid) */
    public static void reload() {
        SHOPS.clear();
        BY_UUID.clear();
        if (server == null) {
            return;
        }
        CurrencyRegistry.load(worldConfigDir().resolve(CURRENCIES_FILE));
        Path dir = shopsDir();
        try {
            Files.createDirectories(dir);
            try (Stream<Path> list = Files.list(dir)) {
                for (Path p : list.filter(x -> x.getFileName().toString().endsWith(".json")).sorted(Comparator.comparing(x -> x.getFileName().toString())).toList()) {
                    try {
                        JsonObject obj = JsonParser.parseString(Files.readString(p)).getAsJsonObject();
                        boolean idsChanged = ShopJson.seedMissingEntryIds(obj);
                        Shop shop = ShopJson.shopFromJson(obj);
                        if (shop == null || shop.id.isEmpty()) {
                            LOGGER.warn("QShop: 跳过无效商店文件 {}", p);
                            continue;
                        }
                        if (SHOPS.containsKey(shop.id)) {
                            LOGGER.warn("QShop: 商店 id 重复,跳过 {}", shop.id);
                            continue;
                        }
                        if (shop.uuid == null) {
                            shop.uuid = UUID.randomUUID();
                            obj.addProperty("uuid", shop.uuid.toString());
                            idsChanged = true;
                        }
                        if (idsChanged) writeIdentityMigration(p, obj);
                        shop.sourceFile = p;
                        SHOPS.put(shop.id, shop);
                        BY_UUID.put(shop.uuid, shop);
                    } catch (Exception e) {
                        LOGGER.error("QShop: 加载商店文件失败 {}", p, e);
                    }
                }
            }
        } catch (IOException e) {
            LOGGER.error("QShop: 读取商店目录失败", e);
        }
        LOGGER.info("QShop: 已加载 {} 个商店", SHOPS.size());
        com.qshop.market.LinkedMarketWorld.reload(server,worldConfigDir().resolve("markets.json"));
        broadcastAllShops();
    }

    /** Write only added identities; keep unknown JSON fields intact on this one-time migration. */
    private static void writeIdentityMigration(Path path, JsonObject doc) throws IOException {
        Path temp = Files.createTempFile(path.getParent(), "qshop-identities-", ".tmp");
        try {
            Files.writeString(temp, new GsonBuilder().setPrettyPrinting().create().toJson(doc));
            try {
                Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException unsupported) {
                Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    public static boolean hasEntryId(Shop shop, String id) {
        if (shop == null || id == null || id.isBlank()) return false;
        for (ShopTab tab : shop.tabs)
            for (ShopEntry entry : tab.entries)
                if (id.equals(entry.uuid)) return true;
        return false;
    }

    /** Publish and persist a shop with unique entry identities. */
    public static void save(Shop shop) {
        if (server == null || shop == null || shop.id == null || shop.id.isEmpty()) {
            return;
        }
        if (shop.uuid == null) {
            shop.uuid = UUID.randomUUID();
        }
        shop.ensureTabs();
        ShopJson.validateEntryIds(shop);
        shop.dataVersion++;
        writeShopFile(shop);
        SHOPS.put(shop.id, shop);
        BY_UUID.put(shop.uuid, shop);
        com.qshop.market.LinkedMarketWorld.invalidate(server);
        broadcastShopUpdate(shop);
    }

    /** 仅写文件(不更新内存) */
    private static void writeShopFile(Shop shop) {
        try {
            Path dir = shopsDir();
            Files.createDirectories(dir);
            JsonObject obj = ShopJson.shopToJson(shop);
            Gson gson = new GsonBuilder().setPrettyPrinting().create();
            Path file = dir.resolve(shop.id + ".json");
            Files.writeString(file, gson.toJson(obj));
            if (shop.sourceFile == null) shop.sourceFile = file;
        } catch (IOException e) {
            LOGGER.error("QShop: 保存商店 {} 失败", shop.id, e);
        }
    }

    /** Checked commit for the Requester policy command; no successful reply on I/O failure. */
    public static boolean saveRequesterVisibility(Shop shop, int tab, int entry) {
        if (server == null || shop == null || SHOPS.get(shop.id) != shop) return false;
        try {
            Path dir = shopsDir();
            Files.createDirectories(dir);
            Path file = shop.sourceFile;
            if (file == null || !file.normalize().getParent().equals(dir.normalize())
                    || !Files.isRegularFile(file) || Files.isSymbolicLink(file)) return false;
            JsonObject source = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            if (!RequesterVisibilityDocument.update(source, shop, tab, entry)) return false;
            writeIdentityMigration(file, source);
        } catch (IOException | RuntimeException e) {
            LOGGER.error("QShop: failed to save Requester visibility for {}", shop.id, e);
            return false;
        }
        shop.dataVersion++;
        // Not an ordinary shop update. Existing selectors re-authorize on use,
        // and visibility authoring must not advance markets via broadcast quotes.
        return true;
    }

    public static boolean deleteShop(String id) {
        Shop s = SHOPS.remove(id);
        if (s != null) {
            BY_UUID.remove(s.uuid);
        }
        try {
            Files.deleteIfExists(shopsDir().resolve(id + ".json"));
            return s != null;
        } catch (IOException e) {
            LOGGER.error("QShop: 删除商店文件 {} 失败", id, e);
            return s != null;
        }
    }

    /** 按商店 ID 或商店 UUID 查找商店。 */
    public static Shop get(String idOrUuid) {
        if (idOrUuid == null) {
            return null;
        }
        Shop direct = SHOPS.get(idOrUuid);
        return direct != null ? direct : byUuid(idOrUuid);
    }

    public static Shop byUuid(String uuid) {
        try {
            return BY_UUID.get(UUID.fromString(uuid));
        } catch (Exception e) {
            return null;
        }
    }

    /** 先按 id 查找,再按 uuid 查找 */
    public static Shop byIdOrUuid(String idOrUuid) {
        return get(idOrUuid);
    }

    public static List<Shop> all() {
        return new ArrayList<>(SHOPS.values());
    }

    public static Path templateDir() {
        return FabricLoader.getInstance().getConfigDir().resolve(CONFIG_DIRECTORY);
    }

    public static Path worldConfigDir() {
        return server.getWorldPath(LevelResource.ROOT).resolve("serverconfig").resolve(CONFIG_DIRECTORY);
    }

    public static Path shopsDir() {
        return worldConfigDir().resolve(SHOPS_DIRECTORY);
    }

    // ---------------- 打开商店 ----------------

    public static void openShop(ServerPlayer player, String idOrUuid) {
        Shop shop = byIdOrUuid(idOrUuid);
        if (shop != null) {
            openShop(player, shop);
        } else {
            player.sendSystemMessage(com.qshop.notice.QShopNotices.mark(net.minecraft.network.chat.Component.translatable("qshop.msg.shop_missing", idOrUuid)));
        }
    }

    /** 向玩家发送打开商店的数据包(含余额、限额用量、编辑权限等) */
    public static void openShop(ServerPlayer player, Shop shop) {
        openShop(player, shop, false);
    }

    /** 向在线客户端推送商店变化；客户端只会应用当前打开该商店的刷新包。 */
    public static void openShop(ServerPlayer player, Shop shop, boolean refresh) {
        if (!refresh && shop != null) com.qshop.market.LinkedMarketWorld.watch(player.getServer(),player,shop.id);
        OpenShopPacket packet = buildShopView(player, shop, refresh, null);
        if (packet != null) QShopNetwork.sendToPlayer(player, packet);
    }

    /**
     * Prepare the canonical ordinary shop screen focused on the one authorized JEI offer.
     * This never sends an unsolicited primary-channel open and never enables editing.
     */
    public static OpenShopPacket openShopFromJei(ServerPlayer player, Shop shop, StableEntryRef focus) {
        if (!JeiCatalogService.mayOpen(player, shop, focus)) return null;
        com.qshop.market.LinkedMarketWorld.watch(player.getServer(),player,shop.id);
        return buildShopView(player, shop, false, focus);
    }

    private static OpenShopPacket buildShopView(ServerPlayer player, Shop shop, boolean refresh,
                                                StableEntryRef focus) {
        if (player == null || shop == null) return null;
        IWallet wallet = CurrencyService.INSTANCE.getWallet(player);
        Map<String, Double> balances = CurrencyService.INSTANCE.snapshot(player);
        QShopSavedData data = null;
        if (focus == null) shop.ensureTabs();
        final boolean editing = focus == null && player.hasPermissions(2) && player.isCreative();
        List<ClientTab> tabs = new ArrayList<>();
        for (int ti = 0; ti < shop.tabs.size(); ti++) {
            ShopTab tab = shop.tabs.get(ti);
            if (focus != null && !focus.tabUuid().toString().equalsIgnoreCase(tab.uuid)) continue;
            boolean tabMet = RequirementCheck.satisfied(player, tab);
            if (!tabMet && (focus != null || (!editing && !tab.showWhenRequirementsNotMet))) {
                // 子商店的任务/阶段要求未满足且未开启显示:非编辑玩家看不到该子商店
                continue;
            }
            ClientTab ct = new ClientTab();
            ct.serverIndex = ti;
            ct.requirementsMet = tabMet;
            ct.showWhenRequirementsNotMet = tab.showWhenRequirementsNotMet;
            ct.hideWhenEmpty = tab.hideWhenEmpty;
            ct.uuid = tab.uuid == null ? "" : tab.uuid;
            ct.name = focus == null ? tab.name : JeiCatalogService.safeLabel(tab.name);
            ct.description = focus != null || tab.description == null ? "" : tab.description;
            ct.icon = focus == null ? tab.icon.copy() : cosmeticIcon(tab.icon);
            if (focus == null) {
                ct.requiredQuests.addAll(tab.requiredQuests);
                ct.requiredStages.addAll(tab.requiredStages);
                ct.requiredStageDescriptions.addAll(tab.requiredStageDescriptions);
            }
            for (int i = 0; i < tab.entries.size(); i++) {
                ShopEntry e = tab.entries.get(i);
                if (focus != null && !focus.entryUuid().toString().equalsIgnoreCase(e.uuid)) continue;
                boolean requirementsMet = RequirementCheck.satisfied(player, e);
                if (!requirementsMet && (focus != null || (!editing && !e.showWhenRequirementsNotMet))) {
                    continue;
                }
                int usedGlobal = 0;
                int usedPlayer = 0;
                String period = e.reset.periodKey(player.getServer());
                // 限购键与交易服务一致:按条目 uuid(无 uuid 时退回位置键)
                String key = e.uuid != null && !e.uuid.isEmpty()
                        ? shop.id + "|" + e.uuid
                        : shop.id + "|" + ti + "|" + i;
                if (e.globalLimit > 0) {
                    if (data == null) {
                        data = QShopSavedData.get(player.getServer());
                    }
                    usedGlobal = data.globalCounts.getCount(key, period);
                }
                if (e.playerLimit > 0 && wallet != null) {
                    usedPlayer = wallet.getLimitCount(key, period);
                }
                // 达到全局或个人限购上限后，普通模式隐藏该交易项目；编辑模式仍保留，便于管理员调整配置。
                if (!editing && ((e.globalLimit > 0 && usedGlobal >= e.globalLimit)
                        || (e.playerLimit > 0 && usedPlayer >= e.playerLimit))) {
                    continue;
                }
                var quote = DynamicPricingService.capture(player.getServer(), player.getUUID(), shop, ti, i, e);
                List<Double> priceHistory;
                if (!quote.ready()) {
                    priceHistory = List.of();
                } else if (quote.link() != null) {
                    priceHistory = quote.link().history();
                } else if (quote.v2State() != null) {
                    priceHistory = List.copyOf(quote.v2State().history);
                } else {
                    priceHistory = DynamicPricingService.getPriceHistory(player.getServer(),
                            player.getUUID(), shop, ti, i, e);
                }
                ClientShopEntry clientEntry = ClientShopEntry.from(e, i, requirementsMet, usedGlobal, usedPlayer,
                        quote.volume(), quote.multiplier(), priceHistory);
                clientEntry.dynamicQuoteReady = quote.ready();
                if (quote.link() != null) {
                    clientEntry.marketQuotePricing = quote.pricing();
                    clientEntry.marketQuoteToken = quote.marketToken();
                }
                if (focus != null) {
                    clientEntry.displayName = JeiCatalogService.safeLabel(clientEntry.displayName);
                    clientEntry.description = "";
                    clientEntry.displayItem = cosmeticIcon(clientEntry.displayItem);
                    clientEntry.commands.clear();
                    clientEntry.requiredQuests.clear();
                    clientEntry.requiredStages.clear();
                    clientEntry.requiredStageDescriptions.clear();
                }
                ct.entries.add(clientEntry);
            }
            tabs.add(ct);
        }
        // The limit rule above is the exact native normal-view visibility rule:
        // a reached positive limit hides the target. Currency or item shortage does not.
        if (focus != null && (tabs.size() != 1 || tabs.get(0).entries.size() != 1)) return null;
        List<Currency> currencies = CurrencyRegistry.all();
        ItemStack icon = focus == null ? shop.icon : cosmeticIcon(shop.icon);
        String displayCurrency = shop.currency == null || shop.currency.isEmpty()
                ? (CurrencyRegistry.firstId() == null ? "" : CurrencyRegistry.firstId())
                : shop.currency;
        String shopName = shop.displayNameOrKey();
        if (focus != null) {
            shopName = JeiCatalogService.safeLabel(shopName);
            var visible = tabs.get(0).entries.get(0);
            java.util.Set<String> relevant = new java.util.LinkedHashSet<>();
            visible.payCurrencies.forEach(c -> relevant.add(c.currencyId()));
            visible.rewardCurrencies.forEach(c -> relevant.add(c.currencyId()));
            balances.keySet().retainAll(relevant);
            currencies = currencies.stream().filter(c -> relevant.contains(c.id)).toList();
            if (!relevant.contains(displayCurrency)) displayCurrency = relevant.stream().findFirst().orElse("");
        }
        return new OpenShopPacket(shop.id, shopName, displayCurrency, icon, tabs, balances,
                currencies, editing, shop.dataVersion, refresh);
    }

    private static ItemStack cosmeticIcon(ItemStack original) {
        return original == null || original.isEmpty() ? ItemStack.EMPTY : new ItemStack(original.getItem());
    }

    /** 将一个已保存的商店变化主动推送给所有在线玩家。 */
    public static void broadcastShopUpdate(Shop shop) {
        broadcastShopUpdateExcept(shop, null);
    }

    /** 将商店变化推送给除 {@code exclude} 之外的在线玩家(用于全服动态价格变化实时刷新)。 */
    public static void broadcastShopUpdateExcept(Shop shop, ServerPlayer exclude) {
        if (server == null || shop == null) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (exclude != null && player.getUUID().equals(exclude.getUUID())) {
                continue;
            }
            openShop(player, shop, true);
        }
    }

    /** 手动 reload 或货币属性更新后同步所有仍打开商店界面的客户端。 */
    public static void broadcastAllShops() {
        if (server == null || server.getPlayerList().getPlayers().isEmpty()) {
            return;
        }
        for (Shop shop : SHOPS.values()) {
            broadcastShopUpdate(shop);
        }
    }

    /**
     * 向商店添加交易条目(GUI 物品选择器路径)。
     *
     * @param item        BUY/SELL 交易物品;BARTER 获得物;COMMAND 忽略
     * @param giveItem    BARTER 付出物(可空)
     * @param displayItem 展示物品(可空)
     * @param command     COMMAND 类型的指令文本(可空)
     */
    public static boolean addEntry(Shop shop, ShopEntryType type, ItemStack item, ItemStack giveItem,
                                   ItemStack displayItem, double price, String currency, String command) {
        return addEntryToTab(shop, 0, type, item, giveItem, displayItem, price, currency, command,
                List.of(), List.of(), false);
    }

    /** 向指定子商店添加交易条目 */
    public static boolean addEntryToTab(Shop shop, int tabIndex, ShopEntryType type, ItemStack item, ItemStack giveItem,
                                        ItemStack displayItem, double price, String currency, String command) {
        return addEntryToTab(shop, tabIndex, type, item, giveItem, displayItem, price, currency, command,
                List.of(), List.of(), false);
    }

    /** 向指定子商店添加交易条目(含任务/阶段要求) */
    public static boolean addEntryToTab(Shop shop, int tabIndex, ShopEntryType type, ItemStack item, ItemStack giveItem,
                                        ItemStack displayItem, double price, String currency, String command,
                                        List<String> requiredQuests, List<String> requiredStages) {
        return addEntryToTab(shop, tabIndex, type, item, giveItem, displayItem, price, currency, command,
                requiredQuests, requiredStages, false);
    }

    /** 向指定子商店添加交易条目(含任务/阶段要求与未满足时显示设置) */
    public static boolean addEntryToTab(Shop shop, int tabIndex, ShopEntryType type, ItemStack item, ItemStack giveItem,
                                        ItemStack displayItem, double price, String currency, String command,
                                        List<String> requiredQuests, List<String> requiredStages,
                                        boolean showWhenRequirementsNotMet) {
        if (shop == null) {
            return false;
        }
        shop.ensureTabs();
        List<ShopEntry> list = shop.entriesOf(tabIndex);
        ShopEntry e = new ShopEntry();
        e.uuid = UUID.randomUUID().toString();
        e.currencyId = currency == null ? "" : currency;
        e.price = Math.max(0, price);
        e.displayItem = displayItem == null ? ItemStack.EMPTY : displayItem.copy();
        e.type = type;
        if (requiredQuests != null) {
            for (String s : requiredQuests) {
                if (s != null && !s.isBlank()) {
                    e.requiredQuests.add(s.trim());
                }
            }
        }
        if (requiredStages != null) {
            for (String s : requiredStages) {
                if (s != null && !s.isBlank()) {
                    e.requiredStages.add(s.trim());
                }
            }
        }
        e.showWhenRequirementsNotMet = showWhenRequirementsNotMet;
        switch (type) {
            case BARTER -> {
                if (item == null || item.isEmpty()) {
                    return false;
                }
                e.receive.add(item.copy());
                if (giveItem != null && !giveItem.isEmpty()) {
                    e.give.add(giveItem.copy());
                }
            }
            case COMMAND -> {
                if (command != null && !command.isBlank()) {
                    e.commands.add(new ShopCommand(command.trim(), false, true));
                }
                // 指令条目可附带物品代价(简化模型:玩家提供物品+商店提供指令)
                if (item != null && !item.isEmpty()) {
                    e.item = item.copy();
                }
            }
            default -> {
                if (item == null || item.isEmpty()) {
                    return false;
                }
                e.item = item.copy();
            }
        }
        list.add(e);
        save(shop);
        return true;
    }

    /**
     * 用玩家手持物品向商店添加交易条目(BARTER:主手=获得物,副手=付出物;COMMAND:无需物品)。
     * 返回是否成功。
     */
    public static boolean addEntryFromHeld(ServerPlayer player, Shop shop, ShopEntryType type,
                                           double price, String currency) {
        if (player == null || shop == null) {
            return false;
        }
        ItemStack item = ItemStack.EMPTY;
        ItemStack give = ItemStack.EMPTY;
        if (type == ShopEntryType.BARTER) {
            item = player.getMainHandItem();
            give = player.getOffhandItem();
        } else if (type != ShopEntryType.COMMAND) {
            item = player.getMainHandItem();
        }
        return addEntry(shop, type, item, give, ItemStack.EMPTY, price, currency, "");
    }

    // ---------------- 默认示例商店 ----------------

    private static String defaultStarterShopJson() {
        return """
                {
                  "id": "starter",
                  "displayName": "lang:qshop.shop.starter",
                  "entries": [
                    {
                      "type": "SELL",
                      "item": { "item": "minecraft:diamond", "count": 1 },
                      "currency": "coins",
                      "price": 50.0
                    },
                    {
                      "type": "BUY",
                      "item": { "item": "minecraft:oak_log", "count": 8 },
                      "currency": "coins",
                      "price": 1.0
                    },
                    {
                      "type": "BARTER",
                      "give": [ { "item": "minecraft:emerald", "count": 3 } ],
                      "receive": [ { "item": "minecraft:diamond", "count": 1 } ]
                    }
                  ]
                }
                """;
    }

    private static String defaultCurrenciesJson() {
        return """
                {
                  "currencies": [
                    { "id": "coins", "name": "金币", "lang": "qshop.currency.coins", "color": "#FFD700" },
                    { "id": "points", "name": "点数", "lang": "qshop.currency.points", "color": "#55FFFF" }
                  ]
                }
                """;
    }
}
