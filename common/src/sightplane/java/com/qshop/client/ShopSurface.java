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
        return ShopUi.textScaled(g,label,x,y,Math.max(0,w),Math.max(0,h),role,center,
                (color & 0xff000000)==0 ? color|0xff000000 : color,localScale(g));
    }
    static double localScale(GuiGraphics g){
        var m=g.pose().last().pose();
        double scale=Math.hypot(m.m00(),m.m01());
        return Double.isFinite(scale)&&scale>0?scale:1;
    }
    static boolean header(GuiGraphics g,Component label,int x,int y,int w,int h,int[] controls){
        return header(g,label,x,y,w,h,controls,false);
    }
    static boolean panelHeader(GuiGraphics g,Component label,int x,int y,int w,int h,int[] controls){
        return header(g,label,x,y,w,h,controls,true);
    }
    static int[] widgetRects(AbstractWidget... controls){
        return java.util.Arrays.stream(controls).filter(w->w!=null&&w.visible)
                .flatMapToInt(w->java.util.stream.IntStream.of(w.getX(),w.getY(),w.getWidth(),w.getHeight())).toArray();
    }
    /** Formal administrative windows retain existing actual body/control geometry.
     * Vertical title tokens resolve exactly once against local and native GUI
     * scales; the common lower-rule painter owns its physical hairline. */
    static ShopSurfaceLayout.Clip adminMasthead(GuiGraphics g,int left,int frameTop,int width,int inset,int firstBodyY,int[] controls){
        double local=localScale(g);
        double nativeScale=net.minecraft.client.Minecraft.getInstance().getWindow().getGuiScale();
        int pad=ShopUi.metric("contentPadding",4,local);
        int peer=ShopUi.metric("peerGap",3,local);
        int minimum=(int)Math.ceil((27.0+nativeScale)/Math.max(.25,local*nativeScale));
        return ShopSurfaceLayout.adminMasthead(left,frameTop,width,inset,firstBodyY,pad,peer,minimum,controls);
    }
    static void paintAdminMasthead(GuiGraphics g,Font font,Component label,ShopSurfaceLayout.Clip band,int[] trailing){
        int x=band.x0(),y=band.y0(),w=band.x1()-x,h=band.y1()-y;
        if(panelHeader(g,label,x,y,w,h,trailing))return;
        // Very small viewport cannot fit the full formal title; preserve real
        // body/control hits and readable native title rather than overdraw.
        int right=band.x1(),gap=ShopUi.metric("peerGap",3,localScale(g));
        for(int i=0;i+3<trailing.length;i+=4)right=Math.min(right,trailing[i]-gap);
        int room=Math.max(1,right-x),inkH=Math.max(1,h-gap-1);
        if(!text(g,label,x,y,room,inkH,"heading",false,ink("text",0xffffffff)))
            g.drawString(font,com.qshop.util.QText.clip(label,font,room),x,y,0xffffffff);
        surface(g,"divider_h",x,band.y1()-1,w,1,0);
    }
    private static boolean header(GuiGraphics g,Component label,int x,int y,int w,int h,int[] controls,boolean below){
        // The shared header painter owns its own native scissor; don't nest it
        // within an existing parent-owned raw scissor (e.g. scroll/modal cut).
        // Formal headers support authored styles via the shared below-style planner; inline compatibility retains its plain-only guard.
        if(!active()||(!below&&!unstyled(label))||org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_SCISSOR_TEST))return false;
        var pose=g.pose();var m=pose.last().pose();
        double scale=m.m00(),tx=m.m30(),ty=m.m31();
        if(!(scale>0)||Math.abs(m.m11()-scale)>.001||Math.abs(m.m01())>.001||Math.abs(m.m10())>.001)return false;
        // Vanilla GuiGraphics.enableScissor takes untransformed screen rectangles
        // on both target versions. The library header painter also uses that
        // contract. Resolve actual bounds first, then remove local x/y transform
        // while it paints; this keeps its physical cap, marker and hairline exact.
        int[] header=transformRect(x,y,w,h,scale,tx,ty);
        int[] trailing=new int[controls.length];
        for(int i=0;i+3<controls.length;i+=4){
            int[] actual=transformRect(controls[i],controls[i+1],controls[i+2],controls[i+3],scale,tx,ty);
            System.arraycopy(actual,0,trailing,i,4);
        }
        g.flush();pose.pushPose();
        try{
            pose.translate(-tx/scale,-ty/scale,0);
            pose.scale((float)(1/scale),(float)(1/scale),1);
            return below?ShopUi.panelHeader(g,label,header[0],header[1],header[2],header[3],1,trailing)
                    :ShopUi.sectionHeader(g,label,header[0],header[1],header[2],header[3],1,trailing);
        }finally{g.flush();pose.popPose();}
    }
    private static int[] transformRect(int x,int y,int w,int h,double scale,double tx,double ty){
        int l=(int)Math.round(x*scale+tx),t=(int)Math.round(y*scale+ty);
        int r=(int)Math.round((x+w)*scale+tx),b=(int)Math.round((y+h)*scale+ty);
        return new int[]{l,t,Math.max(0,r-l),Math.max(0,b-t)};
    }
    /** Keep actual ItemStack name components, including authored style,
     * whenever an explicit trade name is absent. The stock route retains
     * its original QLang/QText string fallback. */
    static Component authoredName(String raw,Component fallback){
        if(active()&&(raw==null||raw.isEmpty()))return fallback.copy();
        return com.qshop.util.QText.name(raw,null,fallback.getString());
    }
    /** A native component with authored color/style spans stays native (currency names,
     * user shop titles, item metadata); a plain caption uses the common library font. */
    static boolean plain(GuiGraphics g,Component label,int x,int y,int w,int h,String role,boolean center,int color) {
        if (!active()) return false;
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
            int fg=ink("text",color);
            if(role.equals("heading")&&header(g,caption,x,y-3,room,16,new int[0]))return;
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
