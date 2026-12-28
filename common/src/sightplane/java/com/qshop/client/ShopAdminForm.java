package com.qshop.client;

import com.qshop.client.presentation.ShopUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import static com.qshop.client.ShopSurfaceLayout.Clip;

/** Native business forms bind actual native controls to common layout
 * receipts. This class parses coordinates and delegates painting only. */
final class ShopAdminForm{
    private final int[] a;private final int headerRowH;
    private ShopAdminForm(int[] receipt,int headerRowH){a=receipt;this.headerRowH=headerRowH;}
    static ShopAdminForm fit(int vw,int vh,double local,int[] spec,int[] rows,int[] gaps,int offset){
        return fit(vw,vh,local,spec,rows,gaps,offset,false);
    }
    static ShopAdminForm fit(int vw,int vh,double local,int[] spec,int[] rows,int[] gaps,int offset,boolean hasHeaderControls){
        return parse(ShopUi.formWorkspaceV2(vw,vh,local,1,spec,rows,gaps,offset,hasHeaderControls),local,spec,rows,hasHeaderControls);
    }
    static ShopAdminForm fitExact(int vw,int vh,double local,int[] spec,int[] rows,int[] gaps,int offset){
        return parse(ShopUi.formWorkspaceV2(vw,vh,local,1,spec,rows,gaps,offset),local,spec,rows,false);
    }
    private static ShopAdminForm parse(int[] receipt,double local,int[] spec,int[] rows,boolean hasHeaderControls){
        if(receipt==null||receipt.length!=14+24+4*rows.length+4*spec[4]||receipt[0]!=2)return null;
        int[] metrics=ShopUi.formalMetrics(local,hasHeaderControls?new int[]{receipt[9]}:new int[0],receipt[1]);
        return metrics==null||metrics.length!=3||metrics[0]!=receipt[10]?null:new ShopAdminForm(receipt,metrics[1]);
    }
    static int signature(){
        return 31*java.util.Arrays.hashCode(ShopUi.fontRoleTokensPx())+java.util.Arrays.deepHashCode(ShopUi.densityCandidatesPx());
    }
    @Override public boolean equals(Object other){return other instanceof ShopAdminForm f&&java.util.Arrays.equals(a,f.a);}
    @Override public int hashCode(){return java.util.Arrays.hashCode(a);}
    int densityPx(){return a[1];}int inset(){return a[2];}int section(){return a[4];}int gap(){return a[5];}
    int headerRowH(){return headerRowH;}
    int controlH(){return a[9];}int bodyCap(){return a[7];}int maxScroll(){return a[13];}
    private Clip rect(int index){return ShopViewport.rect(a,14+index*4);}
    Clip frame(){return rect(0);}Clip content(){return rect(1);}Clip title(){return rect(2);}Clip body(){return rect(3);}
    Clip footer(){return rect(4);}Clip scrollLane(){return rect(5);}
    Clip row(int index){return rect(6+index);}
    Clip action(int index){return rect(6+a[11]+index);}
    int[] trailing(int minimumTitle,int[] widths,int[] heights){
        int[] rects=ShopUi.formalTrailing(pack(title()),headerRowH(),gap(),widths,heights);
        if(rects==null||rects.length!=widths.length*4||rects.length==0||rects[0]-title().x0()<minimumTitle+gap())return null;
        // Keep the leading caption lane in existing host native draw contract;
        // the actual widgets are all coordinates from the shared receipt.
        int[] out=new int[rects.length+4];out[0]=title().x0();out[1]=title().y0();out[2]=rects[0]-gap()-title().x0();out[3]=headerRowH();
        System.arraycopy(rects,0,out,4,rects.length);return out;
    }
    boolean titleFits(int vw,int vh,double local,Component title,int[] controls){
        var band=this.title();var row=Clip.box(band.x0(),band.y0(),width(band),headerRowH());
        int[] logical=new int[8+controls.length];
        System.arraycopy(pack(band),0,logical,0,4);System.arraycopy(pack(row),0,logical,4,4);
        System.arraycopy(controls,0,logical,8,controls.length);
        int[] actual=ShopUi.projectScreenRects(vw,vh,local,logical);
        if(actual==null||actual.length!=logical.length)return false;
        return ShopUi.formalHeaderFits(title,java.util.Arrays.copyOfRange(actual,0,4),java.util.Arrays.copyOfRange(actual,4,8),local,densityPx(),java.util.Arrays.copyOfRange(actual,8,actual.length));
    }
    static int width(Clip r){return r.x1()-r.x0();}
    static int height(Clip r){return r.y1()-r.y0();}
    static int[] pack(Clip r){return ShopViewport.pack(r);}
    int captionWidth(Component[] labels,double local){
        int max=1;for(Component label:labels)max=Math.max(max,ShopUi.textWidth(label,"body",local));
        return max;
    }
    Clip[] caption(int row,int captionW,int minControlW){
        var plan=ShopUi.captionRow(pack(row(row)),captionW,gap(),minControlW);
        if(plan==null||plan.length!=8)return null;
        return new Clip[]{ShopViewport.rect(plan,0),ShopViewport.rect(plan,4)};
    }
    Clip[] iconActions(Clip control,int count,int minW){
        // Native icon keeps its real 16x16 item rendering and shared row gaps;
        // the remaining peer actions are one common equal-width receipt.
        var columns=ShopUi.anchoredRow(control.x0(),control.y0(),width(control),height(control),gap(),
            new int[]{16,count*minW+(count-1)*gap()},new int[]{16,count*minW+(count-1)*gap()},
            new int[]{16,width(control)},new int[]{0,1},new int[]{16,0});
        if(columns==null||columns.length!=8)return null;
        var peers=ShopUi.fillPeers(columns[4],columns[5],columns[6],columns[7],count,gap(),minW);
        if(peers==null||peers.length!=count*4)return null;
        Clip[] actual=new Clip[count+1];actual[0]=ShopViewport.rect(columns,0);
        for(int i=0;i<count;i++)actual[i+1]=ShopViewport.rect(peers,i*4);
        return actual;
    }
    static void place(AbstractWidget widget,Clip r){widget.setX(r.x0());widget.setY(r.y0());widget.setWidth(width(r));widget.setHeight(height(r));}
    static void face(GuiGraphics g,EditBox widget){
        ShopSurface.surface(g,"input",widget.getX(),widget.getY(),widget.getWidth(),widget.getHeight(),widget.isFocused()?ShopUi.FOCUSED:0);
    }
    static void label(GuiGraphics g,Component v,Clip r,String role,int color){
        ShopSurface.text(g,v,r.x0(),r.y0(),width(r),height(r),role,false,color);
    }
    void header(QShopScreen owner,GuiGraphics g,Font font,Component heading,int[] controls){
        if(!owner.qshopGlassPainted()){var r=frame();ShopSurface.surface(g,"panel",r.x0(),r.y0(),width(r),height(r),0);}
        ShopSurface.paintAdminMasthead(g,font,heading,title(),controls,densityPx(),headerRowH());
    }
}
