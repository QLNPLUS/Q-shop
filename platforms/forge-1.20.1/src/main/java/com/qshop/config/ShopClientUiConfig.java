package com.qshop.config;
import net.minecraftforge.common.ForgeConfigSpec;
/** This spec is registered as CLIENT; never synced to remote clients or read by a menu/server. */
public final class ShopClientUiConfig {
    public static final ForgeConfigSpec SPEC;
    private static final ForgeConfigSpec.BooleanValue USE;
    static {
        var b=new ForgeConfigSpec.Builder();b.push("presentation");
        USE=b.comment("Use compatible Sightplane UI Library screens when installed. Set false to use the original QShop, Requester and SellBox presentation.").define("useSightplaneUi",true);
        b.pop();SPEC=b.build();
    }
    private ShopClientUiConfig(){}
    public static boolean useLibrary(){return USE.get();}
    public static void set(boolean enabled){USE.set(enabled);USE.save();}
}