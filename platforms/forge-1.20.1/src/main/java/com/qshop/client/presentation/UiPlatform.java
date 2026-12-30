package com.qshop.client.presentation;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.client.ConfigScreenHandler.ConfigScreenFactory;
public final class UiPlatform {
    private UiPlatform(){}
    public static boolean libraryInstalled(){return ModList.get().isLoaded("sightplane_ui");}
    public static void register(){
        ModLoadingContext.get().registerExtensionPoint(ConfigScreenFactory.class,()->new ConfigScreenFactory((mc,parent)->new ShopPresentationSettingsScreen(parent))); 
    }
}