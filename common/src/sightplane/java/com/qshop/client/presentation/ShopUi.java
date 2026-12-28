package com.qshop.client.presentation;

import com.qshop.QShopMod;
import com.qshop.config.ShopClientUiConfig;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Client-only, loader-independent presentation entry point shared by QShop family mods.
 * Never obtains a menu/stack/wallet and never handles a packet or a click. An absent,
 * incompatible or disabled renderer leaves the caller's existing screen untouched. */
public final class ShopUi {
    public static final int HOVER=1, SELECTED=2, DISABLED=4, FOCUSED=8, PRESSED=16, LOCKED=32;
    private static SightplanePresentation driver;
    private static boolean checked;
    private static String availability="absent";
    private ShopUi(){}
    public static boolean enabled(){
        if(!ShopClientUiConfig.useLibrary()) return false;
        if(!checked) probe();
        return driver!=null;
    }
    private static void probe(){
        checked=true;
        if(!UiPlatform.libraryInstalled()){availability="absent";return;}
        try{
            driver=new SightplanePresentation();
            availability="active";
            QShopMod.LOGGER.info("[QShop presentation] Sightplane public surface API verified.");
        }catch(ReflectiveOperationException|RuntimeException|LinkageError e){failed(e);}
    }
    private static void failed(Throwable e){
        if(e instanceof Error fatal && !(e instanceof LinkageError)) throw fatal;
        driver=null;availability="incompatible";
        QShopMod.LOGGER.warn("[QShop presentation] Optional surface unavailable; preserving original interface: {}", e.toString());
    }
    public static String status(){if(!ShopClientUiConfig.useLibrary())return "off"; enabled();return availability;}
    public static boolean draw(GuiGraphics g,String role,int x,int y,int w,int h,int state){
        if(!enabled())return false;
        try{return driver.draw(g,role,x,y,w,h,state);}catch(Throwable e){failed(e);return false;}
    }
    public static boolean text(GuiGraphics g,Component text,int x,int y,int w,int h,String role,boolean centered,int argb){
        if(!enabled())return false;
        try{return driver.text(g,text,x,y,w,h,role,centered,argb);}catch(Throwable e){failed(e);return false;}
    }
    public static int color(String role,int fallback){return enabled()?driver.ink(role,fallback):fallback;}
    public static int metric(String role,int fallback){return enabled()?driver.metric(role,fallback):fallback;}
    /** Local-only physical target for layout, also respecting a consumer's own zoom. */
    public static int space(int physicalPixels,double localScale,int minimum){
        double scale=net.minecraft.client.Minecraft.getInstance().getWindow().getGuiScale()*localScale;
        return Math.max(minimum,(int)Math.round(physicalPixels/Math.max(.25,scale)));
    }
    public static void closeScreen(){
        if(driver!=null)try{driver.closeScreen();}catch(Throwable e){failed(e);}
    }
}
