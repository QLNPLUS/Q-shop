package com.qshop;

import com.qshop.api.CurrencyService;
import com.qshop.compat.CobbleDollarsCompat;
import com.qshop.currency.CurrencyRegistry;
import com.qshop.cmd.QShopCommands;
import com.qshop.config.QShopCommonConfig;
import com.qshop.net.QShopNetwork;
import com.qshop.net.SyncWalletPacket;
import com.qshop.shop.ShopManager;
import com.qshop.trade.DynamicPricingService;
import com.qshop.wallet.IWallet;
import com.qshop.wallet.WalletCapability;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** NeoForge game-bus events for QShop. */
@EventBusSubscriber(modid = QShopMod.MODID)
public final class ForgeEvents {
    private ForgeEvents() {
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        QShopCommands.register(event.getDispatcher());
    }

    @SubscribeEvent
    public static void onPlayerClone(PlayerEvent.Clone event) {
        IWallet oldWallet = WalletCapability.get(event.getOriginal());
        IWallet newWallet = WalletCapability.get(event.getEntity());
        if (oldWallet == null || newWallet == null) {
            return;
        }
        var snapshot = oldWallet.snapshot();
        newWallet.copyFrom(oldWallet);
        if (event.isWasDeath() && QShopCommonConfig.loseCurrencyOnDeath()) {
            for (var entry : snapshot.entrySet()) {
                double retained = entry.getValue() * QShopCommonConfig.currencyRetention(entry.getKey());
                if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) {
                    CurrencyService.INSTANCE.set(player, entry.getKey(), retained,
                            CurrencyService.SOURCE_DEATH, null);
                } else {
                    newWallet.setBalance(entry.getKey(), retained);
                }
            }
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) {
            IWallet wallet = WalletCapability.get(player);
            if (wallet != null) {
                QShopNetwork.sendToPlayer(player, new SyncWalletPacket(CurrencyService.INSTANCE.snapshot(player)));
            }
        }
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) {
            IWallet wallet = WalletCapability.get(player);
            if (wallet != null) {
                QShopNetwork.sendToPlayer(player, new SyncWalletPacket(CurrencyService.INSTANCE.snapshot(player)));
            }
        }
    }

    private static int marketTickCounter = 0;

    @SubscribeEvent
    public static void onServerStarting(ServerStartingEvent event) {
        marketTickCounter = 0;
        ShopManager.load(event.getServer());
        if (CurrencyRegistry.hasCobbleDollarsCollision()) {
            QShopMod.LOGGER.error("QShop: reserved ID {} is used by a local currency; preserved it in currencies.json, but will not route transactions for it", CobbleDollarsCompat.ID);
            CobbleDollarsCompat.shutdown();
        } else {
            CobbleDollarsCompat.initialize();
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        CobbleDollarsCompat.shutdown();
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        CobbleDollarsCompat.flush(event.getServer());
        if (++marketTickCounter >= 100) {
            marketTickCounter = 0;
            DynamicPricingService.tickRandomMarkets(event.getServer());
        }
    }
}
