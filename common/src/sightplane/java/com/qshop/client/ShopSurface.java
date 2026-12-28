package com.qshop.client;

import com.qshop.client.presentation.ShopUi;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Screen-owned layout and adapters for the optional surface. No menus, packets, funds or items here. */
final class ShopSurface {
    private ShopSurface() {}
    static boolean active() { return ShopUi.enabled(); }
    static int metric(String role,int fallback) { return ShopUi.metric(role,fallback); }
    static int ink(String role,int fallback) { return ShopUi.color(role,fallback); }
    static int state(boolean hover,boolean selected,boolean disabled) {
        return (hover?ShopUi.HOVER:0)|(selected?ShopUi.SELECTED:0)|(disabled?ShopUi.DISABLED:0);
    }
    static boolean surface(GuiGraphics g,String role,int x,int y,int w,int h,int state) {
        return ShopUi.draw(g,role,x,y,w,h,state);
    }
    static boolean text(GuiGraphics g,Component label,int x,int y,int w,int h,String role,boolean center,int color) {
        return ShopUi.text(g,label,x,y,Math.max(0,w),Math.max(0,h),role,center,
                (color & 0xff000000)==0 ? color|0xff000000 : color);
    }
    /** A native component with authored color/style spans stays native (currency names,
     * user shop titles, item metadata); a plain caption uses the common library font. */
    static boolean plain(GuiGraphics g,Component label,int x,int y,int w,int h,String role,boolean center,int color) {
        if (!active() || !unstyled(label)) return false;
        return text(g,label,x,y,w,h,role,center,color);
    }
    private static boolean unstyled(Component c) {
        if (!c.getStyle().isEmpty() || c.getString().indexOf('\u00a7')>=0) return false;
        for(Component child:c.getSiblings()) if(!unstyled(child)) return false;
        return true;
    }
    /** Only the owner knows where native fields, buttons and the independent pane end.
     * Measure to the next real widget on this row; do not paint a card under a form row. */
    static void form(Screen screen, GuiGraphics g, Font font, Component caption,
                     int x,int y,int color,int right,String role) {
        if (active()) {
            int gap=metric("peerGap",3), room=Math.max(1,right-x);
            for(var child:screen.children()) {
                if(child instanceof AbstractWidget widget && widget.visible && widget.getX()>x
                        && widget.getY()<y+8 && widget.getY()+widget.getHeight()>y) {
                    room=Math.min(room,Math.max(1,widget.getX()-x-gap));
                }
            }
            int fg=ink(role.equals("heading")?"accent":"text",color);
            if(text(g,caption,x,y-1,room,11,role,false,fg))return;
        }
        g.drawString(font,caption,x,y,color);
    }
    static boolean icon(GuiGraphics g,int x,int y,ShopTextures.Icon icon,boolean selected,boolean hover) {
        if(!active())return false;
        String glyph=switch(icon){case LAYOUT -> "GRID";case EDIT -> "SETTINGS";case SEARCH -> "SEARCH";default -> null;};
        int st=state(hover,selected,false);
        if(glyph!=null && surface(g,"icon:"+glyph,x,y,12,12,st))return true;
        String symbol=switch(icon){case CLOSE -> "×";case PLUS,ADD -> "+";case MINUS -> "−";default -> null;};
        // The original domain-specific trash art retains its action identity.
        return symbol!=null && text(g,Component.literal(symbol),x,y,12,12,"body",true,ink(selected||hover?"accent":"text",0xffffffff));
    }
}
