package com.qshop;

import com.qshop.config.QShopCommonConfig;
import com.qshop.net.QShopNetwork;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** Common Fabric entry point; deliberately contains no physical-client imports. */
public final class QShopMod implements ModInitializer {
    public static final String MODID = "qshop";
    public static final Logger LOGGER = LogManager.getLogger("QShop");
    private static final ResourceLocation TRADE_SUCCESS_ID = new ResourceLocation(MODID, "trade_success");
    public static final SoundEvent TRADE_SUCCESS_SOUND = SoundEvent.createVariableRangeEvent(TRADE_SUCCESS_ID);

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.SOUND_EVENT, TRADE_SUCCESS_ID, TRADE_SUCCESS_SOUND);
        QShopCommonConfig.load(FabricLoader.getInstance().getConfigDir());
        if (FabricLoader.getInstance().isModLoaded("ftbquests")) {
            com.qshop.ftb.QShopFtb.register();
        }
        QShopNetwork.init();
        QShopServerLifecycle.register();
    }
}
