package com.qshop.compat;

import net.fabricmc.loader.api.FabricLoader;
import java.math.BigInteger;

/** Loader detection and the author-published native wallet ABI for this Minecraft line. */
final class CobbleDollarsPlatform {
    static final String SUPPORTED_VERSION = "2.0.0+Beta-6.1+1.21.1";
    static final String PLAYER_INTERFACE = "fr.harmex.cobbledollars.common.utils.CobbleDollarsPlayer";
    static final String WALLET_FIELD = "DATA_COBBLEDOLLARS_ID";
    static final String GETTER = "cobbleDollars$getCobbleDollars";
    static final String SETTER = "cobbleDollars$setCobbleDollars";
    static final Class<?> AMOUNT_TYPE = BigInteger.class;
    static final long MAX_EXACT = 9_007_199_254_740_991L;

    private CobbleDollarsPlatform() {}

    static String installedVersion() {
        return FabricLoader.getInstance().getModContainer("cobbledollars")
                .map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("");
    }
}
