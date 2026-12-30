package com.qshop.compat;

import net.minecraftforge.fml.ModList;

/** Loader detection and the author-published native wallet ABI for this Minecraft line. */
final class CobbleDollarsPlatform {
    static final String SUPPORTED_VERSION = "1.5.2+1.20.1";
    static final String PLAYER_INTERFACE = "fr.harmex.cobbledollars.common.client.ICobbleDollarsData";
    static final String WALLET_FIELD = "DATA_COBBLE_DOLLARS_ID";
    static final String GETTER = "getCobbleDollars";
    static final String SETTER = "setCobbleDollars";
    static final Class<?> AMOUNT_TYPE = int.class;
    static final long MAX_EXACT = Integer.MAX_VALUE;

    private CobbleDollarsPlatform() {}

    static String installedVersion() {
        return ModList.get().getModContainerById("cobbledollars")
                .map(mod -> mod.getModInfo().getVersion().toString()).orElse("");
    }
}
