package com.qshop.client.presentation;
import com.qshop.QShopMod;
import com.qshop.config.ShopClientUiConfig;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

/** Client command interception only; does not register a command on any server. */
@EventBusSubscriber(modid=QShopMod.MODID,value=Dist.CLIENT)
public final class ShopUiEvents {
    private ShopUiEvents(){}
    @SubscribeEvent public static void close(ScreenEvent.Closing e){ShopUi.closeScreen();}
    @SubscribeEvent public static void register(RegisterClientCommandsEvent e){
        var cmd=Commands.literal("qshopui");
        for(String v:new String[]{"auto","off","status"})cmd.then(Commands.literal(v).executes(c->{
            if(!v.equals("status"))ShopClientUiConfig.set(v.equals("auto"));
            c.getSource().sendSuccess(()->Component.translatable("qshop.ui.status."+ShopUi.status()),false);
            return 1;
        }));
        e.getDispatcher().register(cmd);
    }
}