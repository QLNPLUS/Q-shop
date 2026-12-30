package com.qshop.client.presentation;

import com.qshop.client.QButton;
import com.qshop.client.ShopTextures;
import com.qshop.config.ShopClientUiConfig;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Local visual preference only. Never sends a packet or edits a shop/server setting. */
public final class ShopPresentationSettingsScreen extends Screen {
    private final Screen parent;
    private int px,py,pw,ph,pad,bh;
    public ShopPresentationSettingsScreen(Screen parent){super(Component.translatable("qshop.ui.settings.title"));this.parent=parent;}
    @Override protected void init(){
        int margin=ShopUi.metric("outerMargin",10),gap=ShopUi.metric("peerGap",4);
        pad=Math.min(12,ShopUi.metric("contentPadding",8));bh=20;
        pw=Math.max(20,Math.min(278,width-2*margin));ph=Math.min(112,height);
        px=(width-pw)/2;py=(height-ph)/2;
        int available=Math.max(4,pw-2*pad-gap), btn=available/2,y=py+ph-pad-bh;
        addRenderableWidget(new QButton(px+pad,y,btn,bh,
            Component.translatable(ShopClientUiConfig.useLibrary()?"qshop.ui.auto":"qshop.ui.off"),
            b->{ShopClientUiConfig.set(!ShopClientUiConfig.useLibrary()); rebuildWidgets();}));
        addRenderableWidget(new QButton(px+pad+btn+gap,y,available-btn,bh,Component.translatable("gui.done"),b->onClose()));
    }
    @Override public void render(GuiGraphics g,int mx,int my,float dt){
        if(!ShopUi.draw(g,"backdrop",0,0,width,height,0))g.fill(0,0,width,height,0x91000000);
        if(!ShopUi.draw(g,"modal",px,py,pw,ph,0))ShopTextures.menuPanel(g,px,py,pw,ph);
        label(g,getTitle(),py+pad,"heading");label(g,Component.translatable("qshop.ui.status."+ShopUi.status()),py+pad+24,"body");
        for(var renderable:renderables)renderable.render(g,mx,my,dt);
    }
    private void label(GuiGraphics g,Component t,int y,String role){
        if(!ShopUi.text(g,t,px+pad,y,pw-2*pad,16,role,false,ShopUi.color("text",-1)))
            g.drawString(font,t,px+pad,y+3,0xffffffff,false);
    }
    @Override public void onClose(){if(minecraft!=null)minecraft.setScreen(parent);}
    @Override public boolean isPauseScreen(){return false;}
}