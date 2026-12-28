package com.qshop.client.presentation;
import net.neoforged.fml.ModList;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
public final class UiPlatform {
    private UiPlatform(){}
    public static boolean libraryInstalled(){return ModList.get().isLoaded("sightplane_ui");}
    public static void register(ModContainer container){
        container.registerExtensionPoint(IConfigScreenFactory.class,(containerOrClient,parent)->new ShopPresentationSettingsScreen(parent)); 
    }
}