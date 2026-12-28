package com.qshop.config;
import net.neoforged.neoforge.common.ModConfigSpec;
/** This spec is registered as CLIENT; never synced to remote clients or read by a menu/server. */
public final class ShopClientUiConfig {
    public static final ModConfigSpec SPEC;
    private static final ModConfigSpec.BooleanValue USE;
    static {
        var b=new ModConfigSpec.Builder();b.push("presentation");
        USE=b.comment("Use compatible Sightplane UI Library screens when installed. Set false to use the original QShop, Requester and SellBox presentation.").define("useSightplaneUi",true);
        b.pop();SPEC=b.build();
    }
    private ShopClientUiConfig(){}
    public static boolean useLibrary(){return USE.get();}
    public static void set(boolean enabled){USE.set(enabled);USE.save();}
}