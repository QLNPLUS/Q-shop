package com.qshop;

import com.qshop.compat.CobbleDollarsCompat;
import com.qshop.api.CurrencyService;
import com.qshop.cmd.QShopCommands;
import com.qshop.shop.ShopManager;
import com.qshop.shop.ShopJson;
import com.qshop.trade.DynamicPricingService;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;

/** Owns the live Fabric server instance. Client reconnects never start or reset market clocks. */
final class QShopServerLifecycle {
    private static MinecraftServer active;
    private static int marketTicks;

    private QShopServerLifecycle() {}

    static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) ->
                QShopCommands.register(dispatcher));
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            active = server;
            marketTicks = 0;
            ShopJson.bindRegistries(server.registryAccess());
            ShopManager.load(server);
            CobbleDollarsCompat.initialize();
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (active != server) return;
            CobbleDollarsCompat.flush(server);
            if (++marketTicks >= 100) {
                marketTicks = 0;
                DynamicPricingService.tickRandomMarkets(server);
            }
        });
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) ->
                CurrencyService.INSTANCE.onPlayerRespawn(oldPlayer, newPlayer, alive));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            if (active == server) {
                CobbleDollarsCompat.shutdown();
                ShopManager.clear(server);
            ShopJson.bindRegistries(null);
                active = null;
                marketTicks = 0;
            }
        });
    }
}
