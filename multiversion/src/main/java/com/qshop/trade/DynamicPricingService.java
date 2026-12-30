package com.qshop.trade;

import com.qshop.api.CurrencyService;
import com.qshop.api.RandomMarketEngine;
import com.qshop.shop.EntryPricingRule;
import com.qshop.data.EntryMarkets;
import com.qshop.api.DynamicPricingMath;
import com.qshop.config.QShopCommonConfig;
import com.qshop.currency.CurrencyRegistry;
import com.qshop.data.MarketPriceHistory;
import com.qshop.data.QShopSavedData;
import com.qshop.market.EntryMarketRuntime;
import com.qshop.market.MarketClockMath;
import com.qshop.shop.DynamicPricing;
import com.qshop.shop.LimitReset;
import com.qshop.shop.Shop;
import com.qshop.shop.ShopEntry;
import com.qshop.shop.ShopManager;
import com.qshop.shop.ShopTab;
import com.qshop.trade.core.TradeCurrencyMath;
import com.qshop.wallet.IWallet;
//? if capability {
/*import com.qshop.wallet.WalletCapability;
*///?}
//? if neolegacy {
/*import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTagVisitor;
*///?} else if neomodern {
/*import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
*///?}
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 服务端动态定价读写与结算服务(供 TradeService、ShopManager、指令、KubeJS 与附属模组共用)。
 */
public final class DynamicPricingService {
    // The linked path is opt-in; ungrouped entries still use the original market adapters.

    /** 随机模式首次初始化时生成的历史回顾点数(让走势图一打开就有真实参考曲线)。 */
    private static final int INITIAL_RANDOM_HISTORY_STEPS = 12;

    private DynamicPricingService() {
    }

    private static boolean v2(ShopEntry e) {
        return e.dynamicPricing != null && e.dynamicPricing.randomV2 && e.dynamicPricing.isRandomMode();
    }
    private static boolean stable(ShopEntry e) {
        return e.uuid != null && !e.uuid.isBlank();
    }

    //? if neosig {
    /*private static String signature(MinecraftServer server, ShopEntry e, EntryPricingRule rule) {
    *///?} else {
    private static String signature(ShopEntry e, EntryPricingRule rule) {
    //?}
        // Delimit length-prefixed identifiers; quantities do not define direction or the traded asset.
        StringBuilder b = new StringBuilder().append(e.dynamicPricing.randomInterval).append(':')
                .append(e.dynamicPricing.direction).append(':').append(rule.paySide()).append(':');
        java.util.function.Consumer<String> add = id -> b.append(id.length()).append(':').append(id);
        add.accept(rule.currencyId());
        //? if neomodern {
        /*var ops = server.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        *///?}
        // Include BOTH sides' non-quote assets for mixed entries, independent of ordering.
        for(boolean pay : new boolean[]{true,false}) {
            b.append(pay ? 'P' : 'R');
            java.util.ArrayList<String> assets=new java.util.ArrayList<>();
            //? if legacy {
            for(var s : (pay ? e.effectivePayItems() : e.effectiveRewardItems()))
                assets.add("item/" + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()) + "/" + s.getTag());
            //?} else if neolegacy {
            /*for (var s : (pay ? e.effectivePayItems() : e.effectiveRewardItems())) {
                // 1.21.1 stores per-stack changes as data components. Fingerprint persistent
                // components with stable SNBT key ordering, independently of the stack count.
                var patch = s.getComponentsPatch();
                String components = patch.isEmpty() ? "" : DataComponentPatch.CODEC
                        .encodeStart(server.registryAccess().createSerializationContext(NbtOps.INSTANCE), patch)
                        .result().map(tag -> new StringTagVisitor().visit(tag))
                        .orElseGet(patch::toString);
                assets.add("item/" + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()) + "/" + components);
            }
            *///?} else if neomodern {
            /*for (var stack : (pay ? e.effectivePayItems() : e.effectiveRewardItems())) {
                var custom = com.qshop.util.ItemStackData.getCustomTag(stack);
                if (custom != null && custom.isEmpty()) {
                    stack = stack.copy();
                    stack.remove(DataComponents.CUSTOM_DATA);
                }
                var patch = stack.getComponentsPatch();
                // NBT compounds emit their keys in sorted order, including nested components.
                String components = DataComponentPatch.CODEC.encodeStart(ops, patch).result()
                        .map(Object::toString).orElseGet(patch::toString);
                assets.add("item/" + BuiltInRegistries.ITEM.getKey(stack.getItem()) + "/" + components);
            }
            *///?} else {
            /*for(var s : (pay ? e.effectivePayItems() : e.effectiveRewardItems()))
                assets.add("item/" + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()) + "/" + s.getComponentsPatch());
            *///?}
            for(var c : (pay ? e.effectivePayCurrencies() : e.effectiveRewardCurrencies()))
                if (!rule.matches(pay,c.currencyId())) assets.add("coin/" + c.currencyId());
            java.util.Collections.sort(assets);
            for(String id : assets) add.accept(id);
        }
        if (e.commands != null && !e.commands.isEmpty()) {
            b.append("commands:"); for(var c:e.commands) if(c!=null && c.command!=null) add.accept(c.command);
        }
        return UUID.nameUUIDFromBytes(b.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
    }

    /** Data-only, bounded advancement. The caller must not settle against a pending snapshot. */
    private static EntryMarkets.Entry prepareMarket(MinecraftServer server, Shop shop, ShopEntry e, EntryPricingRule rule, long target) {
        if (!stable(e) || !rule.valid()) return null;
        var dp=e.dynamicPricing;
        var data=QShopSavedData.get(server);
        String key=EntryMarkets.key(shop.id,e.uuid);
        //? if neosig {
        /*String sig=signature(server,e,rule);
        *///?} else {
        String sig=signature(e,rule);
        //?}
        var m=data.entryMarkets.get(key);
        var old=data.marketPrices.get(shop.id + "|" + e.uuid);
        boolean resume = com.qshop.market.LinkedMarketWorld.resumeStandalone(data, key);
        if (m==null || resume || !m.signature.equals(sig)) {
            // Never infer historical trades or overwrite V1 data when enabling the new model.
            double start=EntryMarketRuntime.startingBaseline(m == null ? null : m.state,
                    m == null && old != null ? old.currentMultiplier : 1d, dp.minMultiplier, dp.maxMultiplier);
            m=new EntryMarkets.Entry(sig,target,start);
            m.point(start); m.announce=true; data.entryMarkets.put(key,m); data.setDirty();
        }
        int now=server.getTickCount();
        if (EntryMarketRuntime.mayCatchUp(m.state, target, m.workTickSet, m.lastWorkTick, now)) {
            m.workTickSet=true; m.lastWorkTick=now;
            var params=dp.marketParams();
            long seed=server.overworld().getSeed(), epoch=old==null ? 0 : old.resetEpoch;
            EntryMarketRuntime.catchUp(m.state, target, dp, params, () -> rule.sign(dp), seed, key, epoch, m::point);
            if (m.state.bucket>=target) m.announce=true;
            data.setDirty();
        }
        return m;
    }
    /** Captures a single calculation and settlement context for all legs of a transaction. */
    public record Quote(ShopEntry entry, EntryPricingRule rule, long volume, double multiplier, boolean ready,
                        @Nullable EntryMarkets.Entry v2State, @Nullable MarketPriceHistory.State legacyState,
                        @Nullable com.qshop.market.LinkedMarketWorld.Link link) {
        public Quote(ShopEntry entry, EntryPricingRule rule, long volume, double multiplier, boolean ready,
                     @Nullable EntryMarkets.Entry v2State, @Nullable MarketPriceHistory.State legacyState) {
            this(entry,rule,volume,multiplier,ready,v2State,legacyState,null);
        }
        public DynamicPricing pricing() { return link == null ? entry.dynamicPricing : link.pricing(); }
        public long marketToken() { return link == null ? -1 : link.token(); }
        public double total(String currency,double base,boolean pay,int count) {
            return totalFor(entry,rule,currency,base,pay,volume,count,multiplier,pricing());
        }
        public int affordable(String currency,double balance,double base,int cap) {
            return affordableFor(entry,rule,currency,balance,base,volume,cap,multiplier,pricing());
        }
    }
    public static Quote capture(MinecraftServer server, @Nullable UUID player, Shop shop,int tab,int idx,ShopEntry e) {
        var rule=EntryPricingRule.resolve(e);
        var linked=com.qshop.market.LinkedMarketWorld.capture(server,shop,e,rule);
        if(linked!=null) return new Quote(e,rule,linked.volume(),linked.multiplier(),linked.ready(),null,null,linked);
        var dp=e.dynamicPricing;
        if(dp==null || !dp.isActive() || !rule.valid())
            return new Quote(e,rule,0L,1d,true,null,null);
        if(v2(e)) {
            long target=currentRandomBucket(server,dp.randomInterval);
            var m=prepareMarket(server,shop,e,rule,target);
            return new Quote(e,rule,m==null ? 0L : m.state.periodUnits,m==null ? 1d : RandomMarketEngine.quote(m.state,dp.minMultiplier,dp.maxMultiplier),
                    m!=null && m.state.bucket>=target,m,null);
        }
        if(dp.isRandomMode()) {
            String key=volumeKey(shop,tab,idx,e);
            ensureRandomUpdated(server,key,dp);
            var st=QShopSavedData.get(server).marketPrices.get(key);
            return new Quote(e,rule,0L,st==null ? 1d : st.currentMultiplier,true,null,st);
        }
        return new Quote(e,rule,getVolume(server,player,shop,tab,idx,e),1d,true,null,null);
    }

    /** 与限购保持同一键规则:优先使用条目稳定 uuid,缺失时退回位置键。 */
    public static String volumeKey(Shop shop, int tabIndex, int entryIndex, ShopEntry entry) {
        return entry.uuid != null && !entry.uuid.isEmpty()
                ? shop.id + "|" + entry.uuid
                : shop.id + "|" + tabIndex + "|" + entryIndex;
    }

    /** 计算条目动态价格实际生效的重置周期。 */
    public static LimitReset effectiveReset(ShopEntry entry) {
        DynamicPricing dp = entry.dynamicPricing;
        if (dp == null || dp.reset == null || dp.reset == DynamicPricing.ResetMode.FOLLOW_LIMIT) {
            return entry.reset == null ? LimitReset.NEVER : entry.reset;
        }
        return switch (dp.reset) {
            case DAILY -> LimitReset.DAILY;
            case WEEKLY -> LimitReset.WEEKLY;
            case MONTHLY -> LimitReset.MONTHLY;
            case NEVER, FOLLOW_LIMIT -> LimitReset.NEVER;
        };
    }

    public static String periodKey(MinecraftServer server, ShopEntry entry) {
        return effectiveReset(entry).periodKey(server);
    }

    public static int volumePerUnit(ShopEntry entry) {
        return DynamicPricingMath.volumePerUnit(entry.dynamicPricing, entry.getCount());
    }

    /** 计算当前随机市场波动所属的周期桶编号。 */
    public static long currentRandomBucket(MinecraftServer server, DynamicPricing.RandomInterval interval) {
        //? if clockmodern {
        /*return MarketClockMath.randomBucket(interval, () -> server.overworld().getOverworldClockTime(),
        *///?} else {
        return MarketClockMath.randomBucket(interval, () -> server.overworld().getDayTime(),
        //?}
                QShopCommonConfig::limitResetWorldTime, System::currentTimeMillis);
    }

    /**
     * 确保指定随机行情条目已推进到当前周期桶;如有推进返回 true 并标记 SavedData 脏。
     */
    public static boolean ensureRandomUpdated(MinecraftServer server, String key, DynamicPricing dp) {
        if (server == null || key == null || dp == null || !dp.isRandomMode() || !dp.isActive()) {
            return false;
        }
        long bucket = currentRandomBucket(server, dp.randomInterval);
        QShopSavedData data = QShopSavedData.get(server);
        MarketPriceHistory.State st = data.marketPrices.getOrCreate(key);
        long worldSeed = server.overworld().getSeed();

        if (st.lastBucket == Long.MIN_VALUE || st.history.isEmpty()) {
            st.history.clear();
            double cur = 1.0D;
            st.appendPoint(cur);
            long startBucket = bucket - INITIAL_RANDOM_HISTORY_STEPS + 1;
            for (long b = startBucket; b <= bucket; b++) {
                cur = DynamicPricingMath.nextRandomMultiplier(dp, cur, EntryMarketRuntime.mixSeed(worldSeed, key, st.resetEpoch, b));
                st.appendPoint(cur);
            }
            st.currentMultiplier = cur;
            st.lastBucket = bucket;
            data.setDirty();
            return true;
        }

        if (bucket > st.lastBucket) {
            long steps = bucket - st.lastBucket;
            long startBucket = steps > MarketPriceHistory.MAX_HISTORY
                    ? bucket - MarketPriceHistory.MAX_HISTORY + 1
                    : st.lastBucket + 1;
            double cur = st.currentMultiplier;
            for (long b = startBucket; b <= bucket; b++) {
                cur = DynamicPricingMath.nextRandomMultiplier(dp, cur, EntryMarketRuntime.mixSeed(worldSeed, key, st.resetEpoch, b));
                st.appendPoint(cur);
            }
            st.currentMultiplier = cur;
            st.lastBucket = bucket;
            data.setDirty();
            return true;
        }
        return false;
    }

    /** 服务端周期性轮询:检查所有商店的随机市场条目,发生行情刷新时主动推送在线客户端。 */
    public static void tickRandomMarkets(MinecraftServer server) {
        if (server == null) {
            return;
        }
        for (Shop shop : ShopManager.all()) {
            if (shop == null) continue;
            shop.ensureTabs();
            boolean shopChanged = false;
            for (int ti = 0; ti < shop.tabs.size(); ti++) {
                ShopTab tab = shop.tabs.get(ti);
                for (int ei = 0; ei < tab.entries.size(); ei++) {
                    ShopEntry entry = tab.entries.get(ei);
                    if (com.qshop.market.LinkedMarketWorld.isLinked(entry)) continue;
                    var dp=entry.dynamicPricing;
                    var rule=EntryPricingRule.resolve(entry);
                    if ((!v2(entry) || !dp.isActive() || !rule.valid()) && stable(entry)) {
                        var data=QShopSavedData.get(server);
                        if(data.entryMarkets.remove(EntryMarkets.key(shop.id,entry.uuid))) data.setDirty();
                    }
                    if (dp==null || !dp.isRandomMode() || !dp.isActive()) continue;
                    if (!rule.valid()) continue;
                    if (v2(entry)) {
                        if (!stable(entry)) continue;
                        long target=currentRandomBucket(server,dp.randomInterval);
                        var current=prepareMarket(server,shop,entry,rule,target);
                        if(current!=null && current.state.bucket>=target && current.announce) {
                            current.announce=false;
                            shopChanged=true;
                        }
                    } else if(ensureRandomUpdated(server,volumeKey(shop,ti,ei,entry),dp)) {
                        shopChanged=true;
                    }
                }
            }
            if (shopChanged) {
                ShopManager.broadcastShopUpdate(shop);
            }
        }
        com.qshop.market.LinkedMarketWorld.tick(server);
    }

    /** 读取指定条目当前的随机市场行情倍率(非随机模式返回 1.0)。 */
    public static double getMarketMultiplier(MinecraftServer server, Shop shop,
                                             int tabIndex, int entryIndex, ShopEntry entry) {
        if (server == null || shop == null || entry == null
                || entry.dynamicPricing == null || !entry.dynamicPricing.isRandomMode()
                || !entry.dynamicPricing.isActive()) {
            return 1.0D;
        }
        return capture(server,null,shop,tabIndex,entryIndex,entry).multiplier();
    }

    /** 读取用于客户端走势图展示的历史价格倍率序列(最新在末尾,最多 24 个点)。 */
    public static List<Double> getPriceHistory(MinecraftServer server, @Nullable UUID playerUuid,
                                               Shop shop, int tabIndex, int entryIndex, ShopEntry entry) {
        List<Double> out = new ArrayList<>();
        if (server == null || shop == null || entry == null
                || entry.dynamicPricing == null || !entry.dynamicPricing.isActive()) {
            return out;
        }
        DynamicPricing dp = entry.dynamicPricing;
        var rule=EntryPricingRule.resolve(entry);
        if (!rule.valid()) return out;
        if (v2(entry)) {
            var q=capture(server,playerUuid,shop,tabIndex,entryIndex,entry);
            if(q.v2State()!=null) out.addAll(q.v2State().history);
            return out;
        }
        String key = volumeKey(shop, tabIndex, entryIndex, entry);
        if (dp.isRandomMode()) {
            ensureRandomUpdated(server, key, dp);
            MarketPriceHistory.State st = QShopSavedData.get(server).marketPrices.get(key);
            if (st != null && !st.history.isEmpty()) {
                out.addAll(st.history);
            } else {
                out.add(1.0D);
            }
            return out;
        }
        int sign=rule.sign(dp);
        long vol = getVolume(server, playerUuid, shop, tabIndex, entryIndex, entry);
        double curMult = DynamicPricingMath.unitMultiplier(dp, sign, vol);

        if (dp.scope == DynamicPricing.Scope.GLOBAL) {
            MarketPriceHistory.State st = QShopSavedData.get(server).marketPrices.get(key);
            if (st != null && !st.history.isEmpty()) {
                out.addAll(st.history);
                // 若周期重置导致当前倍率回到 1.0 而历史仍是旧值,附加当前点
                double last = out.get(out.size() - 1);
                if (Math.abs(last - curMult) > 1e-4D) {
                    out.add(curMult);
                    if (out.size() > MarketPriceHistory.MAX_HISTORY) {
                        out.remove(0);
                    }
                }
                return out;
            }
        }
        // 无独立历史记录(或个人作用域):按 0..vol 采样曲线节点展示价格演变
        if (vol <= 0L) {
            out.add(1.0D);
            return out;
        }
        int samples = (int) Math.min(12L, Math.max(2L, vol + 1L));
        for (int i = 0; i < samples; i++) {
            long sampleVol = i == samples - 1 ? vol : (vol * i) / (samples - 1);
            out.add(DynamicPricingMath.unitMultiplier(dp, sign, sampleVol));
        }
        return out;
    }

    /** 读取指定条目当前的累计动态价格交易量(按 GLOBAL 或 PLAYER 作用域)。 */
    public static long getVolume(MinecraftServer server, @Nullable UUID playerUuid,
                                 Shop shop, int tabIndex, int entryIndex, ShopEntry entry) {
        if (server==null || shop==null || entry==null || entry.dynamicPricing==null
                || !entry.dynamicPricing.isActive() || !EntryPricingRule.resolve(entry).valid()) return 0L;
        if (v2(entry)) {
            var q=capture(server,playerUuid,shop,tabIndex,entryIndex,entry);
            return q.ready() && q.v2State()!=null ? q.v2State().state.periodUnits : 0L;
        }
        if (entry.dynamicPricing.isRandomMode()) return 0L;
        String key = volumeKey(shop, tabIndex, entryIndex, entry);
        String period = periodKey(server, entry);
        if (entry.dynamicPricing.scope == DynamicPricing.Scope.PLAYER) {
            if (playerUuid == null) {
                return 0L;
            }
            return CurrencyService.INSTANCE.getDynamicVolume(server, playerUuid, key, period);
        }
        return QShopSavedData.get(server).dynamicVolumes.getVolume(key, period);
    }

    /** 记录完成交易后的动态价格交易量增量(全服与启用了交易影响的随机市场同时更新行情走势并标记 SavedData 脏)。 */
    public static void recordVolume(MinecraftServer server, @Nullable UUID playerUuid,
                                    Shop shop, int tabIndex, int entryIndex, ShopEntry entry, int tradedUnits) {
        if (server == null || shop == null || entry == null || tradedUnits <= 0
                || entry.dynamicPricing == null || !entry.dynamicPricing.isActive()) {
            return;
        }
        recordVolume(server,playerUuid,shop,tabIndex,entryIndex,entry,tradedUnits,
                capture(server,playerUuid,shop,tabIndex,entryIndex,entry));
    }
    public static void recordVolume(MinecraftServer server, @Nullable UUID playerUuid,
                 Shop shop,int tabIndex,int entryIndex,ShopEntry entry,int tradedUnits,Quote q) {
        if (server==null || shop==null || entry==null || tradedUnits<=0 || q.entry()!=entry || !q.ready()) return;
        if (q.link()!=null) {
            com.qshop.market.LinkedMarketWorld.record(server,q.link(),tradedUnits);
            return;
        }
        if (entry.dynamicPricing==null || !entry.dynamicPricing.isActive() || !q.rule().valid()) return;
        long delta=tradedUnits; // Successful trade units only: a bundle of 64 still counts as one.
        var dp=entry.dynamicPricing;
        int direction=q.rule().sign(dp);
        String key=volumeKey(shop,tabIndex,entryIndex,entry);
        if (dp.isRandomMode()) {
            var data=QShopSavedData.get(server);
            if(q.v2State()!=null) {
                var m=q.v2State();
                RandomMarketEngine.trade(m.state,delta,direction,dp.hasRandomVolumeImpact() ? dp.randomVolumeImpactPercent : 0d,dp.stepVolume,
                        dp.minMultiplier,dp.maxMultiplier);
                m.currentPoint(RandomMarketEngine.quote(m.state,dp.minMultiplier,dp.maxMultiplier));
                data.setDirty();
            } else if (!v2(entry) && dp.hasRandomVolumeImpact() && q.legacyState()!=null) {
                var st=q.legacyState();
                double next=DynamicPricingMath.randomPostTradeMultiplier(dp,direction,st.currentMultiplier,delta);
                if (Double.compare(next,st.currentMultiplier)!=0) {
                    st.currentMultiplier=next;
                    if(st.history.isEmpty()) st.appendPoint(next); else st.history.set(st.history.size()-1,next);
                    data.setDirty();
                }
            }
            return;
        }
        String period = periodKey(server, entry);
        if (entry.dynamicPricing.scope == DynamicPricing.Scope.PLAYER) {
            if (playerUuid != null) {
                CurrencyService.INSTANCE.addDynamicVolume(server, playerUuid, key, delta, period);
            }
        } else {
            QShopSavedData data = QShopSavedData.get(server);
            data.dynamicVolumes.addVolume(key, delta, period);
            long afterVol = data.dynamicVolumes.getVolume(key, period);
            int sign=direction;
            double newMult = DynamicPricingMath.unitMultiplier(entry.dynamicPricing, sign, afterVol);
            data.marketPrices.recordPoint(key, newMult);
            data.setDirty();
        }
    }

    /** 计算指定条目某侧某货币当前的瞬时单价(同时支持交易量模式与随机市场模式)。 */
    public static double currentUnitPrice(MinecraftServer server, @Nullable UUID playerUuid,
                                          Shop shop, int tabIndex, int entryIndex, ShopEntry entry,
                                          String currencyId, double basePrice, boolean isPaySide) {
        if(entry==null || server==null || shop==null) return CurrencyRegistry.normalize(currencyId,basePrice);
        var q=capture(server,playerUuid,shop,tabIndex,entryIndex,entry);
        return q.ready() ? q.total(currencyId,basePrice,isPaySide,1) : 0d;
    }

    /** 计算从指定起始交易量开始连续交易 {@code units} 次时的精确总金额。 */
    public static double totalCurrencyAmount(ShopEntry entry, String currencyId, double basePrice,
                                             boolean isPaySide, long startVolume, int units) {
        return totalCurrencyAmount(entry, currencyId, basePrice, isPaySide, startVolume, units, 1.0D);
    }

    public static double totalCurrencyAmount(ShopEntry entry, String currencyId, double basePrice,
                                             boolean isPaySide, long startVolume, int units, double marketMultiplier) {
        return totalFor(entry,EntryPricingRule.resolve(entry),currencyId,basePrice,isPaySide,startVolume,units,marketMultiplier);
    }
    private static double totalFor(ShopEntry entry,EntryPricingRule rule,String currencyId,double basePrice,boolean isPaySide,
                                   long startVolume,int units,double marketMultiplier) {
        return totalFor(entry,rule,currencyId,basePrice,isPaySide,startVolume,units,marketMultiplier,
                entry == null ? null : entry.dynamicPricing);
    }
    private static double totalFor(ShopEntry entry,EntryPricingRule rule,String currencyId,double basePrice,boolean isPaySide,
                                   long startVolume,int units,double marketMultiplier,DynamicPricing dp) {
        int dec = CurrencyRegistry.decimalsOf(currencyId);
        boolean floating = dp != null && dp.isActive() && rule.matches(isPaySide, currencyId);
        return TradeCurrencyMath.total(basePrice, dec, dp, floating, floating ? rule.sign(dp) : 0,
                startVolume, units, floating ? volumePerUnit(entry) : 1, marketMultiplier);
    }

    /** 计算在余额限制下结合动态价格最多可支付多少个交易单位。 */
    public static int maxAffordableUnits(ShopEntry entry, String currencyId, double balance,
                                         double basePrice, long startVolume, int maxCap) {
        return maxAffordableUnits(entry, currencyId, balance, basePrice, startVolume, maxCap, 1.0D);
    }

    public static int maxAffordableUnits(ShopEntry entry, String currencyId, double balance,
                                         double basePrice, long startVolume, int maxCap, double marketMultiplier) {
        return affordableFor(entry,EntryPricingRule.resolve(entry),currencyId,balance,basePrice,startVolume,maxCap,marketMultiplier);
    }
    private static int affordableFor(ShopEntry entry,EntryPricingRule rule,String currencyId,double balance,double basePrice,
                                    long startVolume,int maxCap,double marketMultiplier) {
        return affordableFor(entry,rule,currencyId,balance,basePrice,startVolume,maxCap,marketMultiplier,
                entry == null ? null : entry.dynamicPricing);
    }
    private static int affordableFor(ShopEntry entry,EntryPricingRule rule,String currencyId,double balance,double basePrice,
                                     long startVolume,int maxCap,double marketMultiplier,DynamicPricing dp) {
        int dec = CurrencyRegistry.decimalsOf(currencyId);
        boolean floating = dp != null && dp.isActive() && rule.matches(true, currencyId);
        return TradeCurrencyMath.affordable(balance, basePrice, dec, dp, floating, floating ? rule.sign(dp) : 0,
                startVolume, floating ? volumePerUnit(entry) : 1, maxCap, marketMultiplier);
    }

    /** 重置单条交易条目的全服 + 在线玩家动态价格交易量与随机行情,并推送刷新。 */
    public static boolean resetEntry(MinecraftServer server, Shop shop, int tabIndex, int entryIndex) {
        if (server == null || shop == null) {
            return false;
        }
        var list = shop.entriesOf(tabIndex);
        if (entryIndex < 0 || entryIndex >= list.size()) {
            return false;
        }
        ShopEntry entry = list.get(entryIndex);
        if (com.qshop.market.LinkedMarketWorld.isLinked(entry)) return false;
        String key = volumeKey(shop, tabIndex, entryIndex, entry);
        QShopSavedData data = QShopSavedData.get(server);
        data.dynamicVolumes.remove(key);
        data.marketPrices.reset(key);
        if (stable(entry)) data.entryMarkets.remove(EntryMarkets.key(shop.id,entry.uuid));
        data.setDirty();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            //? if capability {
            /*IWallet wallet = WalletCapability.get(player);
            *///?} else {
            IWallet wallet = CurrencyService.INSTANCE.getWallet(player);
            //?}
            if (wallet != null) {
                wallet.clearDynamicVolume(key);
            }
        }
        ShopManager.broadcastShopUpdate(shop);
        return true;
    }

    /** 重置整个子商店(该子商店内全部条目)的全服 + 在线玩家动态价格交易量与随机行情,并推送刷新。 */
    public static boolean resetTab(MinecraftServer server, Shop shop, int tabIndex) {
        if (server == null || shop == null) {
            return false;
        }
        shop.ensureTabs();
        if (tabIndex < 0 || tabIndex >= shop.tabs.size()) {
            return false;
        }
        var entries = shop.tabs.get(tabIndex).entries;
        QShopSavedData data = QShopSavedData.get(server);
        for (int i = 0; i < entries.size(); i++) {
            String key = volumeKey(shop, tabIndex, i, entries.get(i));
            data.dynamicVolumes.remove(key);
            data.marketPrices.reset(key);
            if (stable(entries.get(i))) data.entryMarkets.remove(EntryMarkets.key(shop.id,entries.get(i).uuid));
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                //? if capability {
                /*IWallet wallet = WalletCapability.get(player);
                *///?} else {
                IWallet wallet = CurrencyService.INSTANCE.getWallet(player);
                //?}
                if (wallet != null) {
                    wallet.clearDynamicVolume(key);
                }
            }
        }
        data.setDirty();
        ShopManager.broadcastShopUpdate(shop);
        return true;
    }

    /** 重置整个商店(所有子商店条目)的全服 + 在线玩家动态价格交易量与随机行情,并推送刷新。 */
    public static void resetShop(MinecraftServer server, Shop shop) {
        if (server == null || shop == null) {
            return;
        }
        String prefix = shop.id + "|";
        QShopSavedData data = QShopSavedData.get(server);
        data.dynamicVolumes.removePrefix(prefix);
        data.marketPrices.resetPrefix(prefix);
        data.entryMarkets.removeShop(shop.id);
        data.setDirty();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            //? if capability {
            /*IWallet wallet = WalletCapability.get(player);
            *///?} else {
            IWallet wallet = CurrencyService.INSTANCE.getWallet(player);
            //?}
            if (wallet != null) {
                wallet.clearDynamicVolumesWithPrefix(prefix);
            }
        }
        ShopManager.broadcastShopUpdate(shop);
    }
}
