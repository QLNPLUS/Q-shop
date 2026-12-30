package com.qshop.client.presentation;

import com.qshop.QShopMod;
import com.qshop.config.ShopClientUiConfig;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Client-only, loader-independent presentation entry point shared by QShop family mods.
 * Never obtains a menu/stack/wallet and never handles a packet or a click. An absent,
 * incompatible or disabled renderer leaves the caller's existing screen untouched. */
public final class ShopUi {
    public static final int HOVER=1, SELECTED=2, DISABLED=4, FOCUSED=8, PRESSED=16, LOCKED=32, ROW_ALTERNATE=64, CONFLICT=128;
    private static SightplanePresentation driver;
    private static boolean checked;
    private static String availability="absent";
    private static java.lang.ref.WeakReference<net.minecraft.client.gui.screens.Screen> unsupportedWorkspace=new java.lang.ref.WeakReference<>(null);
    private ShopUi(){}
    public static boolean enabled(){
        if(!ShopClientUiConfig.useLibrary()) return false;
        if(unsupportedWorkspace.get()!=null&&unsupportedWorkspace.get()==net.minecraft.client.Minecraft.getInstance().screen)return false;
        if(!checked) probe();
        return driver!=null;
    }
    /** Addons require this capability rather than old presentation-only enabled(). */
    public static boolean worldBackdropEnabled(){return enabled();}
    private static void probe(){
        checked=true;
        if(!UiPlatform.libraryInstalled()){availability="absent";return;}
        try{
            driver=new SightplanePresentation();
            availability="active";
            QShopMod.LOGGER.info("[QShop presentation] Sightplane public surface and unified world backdrop API verified.");
        }catch(ReflectiveOperationException|RuntimeException|LinkageError e){failed(e);}
    }
    private static void failed(Throwable e){
        if(e instanceof Error fatal && !(e instanceof LinkageError)) throw fatal;
        SightplanePresentation previous=driver;driver=null;availability="incompatible";
        if(previous!=null)try{previous.closeScreen();}catch(RuntimeException|LinkageError ignored){}catch(Throwable closeError){if(closeError instanceof Error fatal)throw fatal;}
        QShopMod.LOGGER.warn("[QShop presentation] Optional surface unavailable; preserving original interface: {}", e.toString());
    }
    public static void rejectWorkspace(net.minecraft.client.gui.screens.Screen screen){unsupportedWorkspace=new java.lang.ref.WeakReference<>(screen);}
    public static void retryWorkspace(net.minecraft.client.gui.screens.Screen screen){if(unsupportedWorkspace.get()==screen)unsupportedWorkspace.clear();}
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
    public static int metric(String role,int fallback){return metric(role,fallback,1);}
    /** Local-only physical target for layout, also respecting a consumer's own zoom. */
    public static int space(int physicalPixels,double localScale,int minimum){
        double scale=net.minecraft.client.Minecraft.getInstance().getWindow().getGuiScale()*localScale;
        return Math.max(minimum,(int)Math.round(physicalPixels/Math.max(.25,scale)));
    }
    /** Pure native workspace geometry from the verified optional library. See UiContainerWorkspace.fit.
     * Returns null if the library is unavailable or the genuine slot geometry cannot fit.
     * No Minecraft Slot or transaction is ever obtained here. */
    public static int[] workspace(int width,int height,int groupCount,int groupCols,int groupRows,int pitch,
                                  int titleH,int captionH,int pad,int gutter,int gap,int outer){
        if(!enabled())return null;
        try{return driver.workspace(width,height,groupCount,groupCols,groupRows,pitch,titleH,captionH,pad,gutter,gap,outer);}
        catch(Throwable e){failed(e);return null;}
    }
    /** Render the existing numeric slider according to actual widget geometry. */
    public static boolean slider(GuiGraphics g,int x,int y,int w,int h,double fraction,boolean focused,
                                 boolean hot,boolean dragging,boolean active,int inset){
        if(!enabled())return false;
        try{return driver.slider(g,x,y,w,h,fraction,focused,hot,dragging,active,inset);}
        catch(Throwable e){failed(e);return false;}
    }
    /** Shared screen root glass. Rectangles are unscaled actual GUI x/y/w/h; invoke before all foreground. */
    public static boolean panelGlass(GuiGraphics g,int width,int height,int[] screenRects){
        if(!enabled()||screenRects==null)return false;
        try{return driver.panelGlass(g,width,height,screenRects);}catch(Throwable e){failed(e);return false;}
    }
    /** Use the shared library text tooltip without losing the caller's actual Components. */
    public static boolean tooltip(GuiGraphics g,net.minecraft.client.gui.Font font,java.util.List<Component> values,int mx,int my,int w,int h){
        if(!enabled())return false;
        try{return driver.tooltip(g,font,values,mx,my,w,h);}catch(Throwable e){failed(e);return false;}
    }
    public static boolean sectionHeader(GuiGraphics g,Component label,int x,int y,int w,int h,double localScale,int[] trailingRectTuples){
        if(!enabled()||trailingRectTuples==null)return false;
        try{return driver.sectionHeader(g,label,x,y,w,h,localScale,trailingRectTuples);}catch(Throwable e){failed(e);return false;}
    }
    public static int metric(String role,int fallback,double localScale){
        if(!enabled())return fallback;
        try{return driver.metric(role,fallback,localScale);}catch(Throwable e){failed(e);return fallback;}
    }
    public static boolean textScaled(GuiGraphics g,Component label,int x,int y,int w,int h,String role,boolean centered,int argb,double localScale){
        if(!enabled())return false;
        try{return driver.text(g,label,x,y,w,h,role,centered,argb,localScale);}catch(Throwable e){failed(e);return false;}
    }
    /** Construct the library's real native EditBox; all caller responders/focus semantics stay native. */
    public static net.minecraft.client.gui.components.EditBox inputField(net.minecraft.client.gui.Font font,int x,int y,int w,int h,Component label,int capGui){
        if(!enabled())return null;
        try{return driver.inputField(font,x,y,w,h,label,capGui);}catch(Throwable e){failed(e);return null;}
    }
    /** Formal below-rule title, input is the one-time resolved content band. */
    public static boolean panelHeader(GuiGraphics g,Component label,int x,int y,int w,int h,double localScale,int[] trailingRectTuples){
        if(!enabled()||trailingRectTuples==null)return false;
        try{return driver.panelHeader(g,label,x,y,w,h,localScale,trailingRectTuples);}catch(Throwable e){failed(e);return false;}
    }
    public static int measureText(Component label,int maxWidth,String role,double localScale){
        if(!enabled())return 0;
        try{return driver.measureText(label,maxWidth,role,localScale);}catch(Throwable e){failed(e);return 0;}
    }
    public static java.util.List<net.minecraft.util.FormattedCharSequence> wrap(Component label,int maxWidth,String role,double localScale){
        if(!enabled())return java.util.List.of();
        try{return driver.wrap(label,maxWidth,role,localScale);}catch(Throwable e){failed(e);return java.util.List.of();}
    }
    public static boolean wrappedLine(GuiGraphics g,net.minecraft.util.FormattedCharSequence line,int x,int y,int w,int h,String role,int argb,double localScale){
        if(!enabled())return false;
        try{return driver.wrappedLine(g,line,x,y,w,h,role,argb,localScale);}catch(Throwable e){failed(e);return false;}
    }
    public static int[] scrollTabs(int x,int y,int w,int h,int[] widths,int gap,int arrows,int offset){
        if(!enabled())return null;
        try{return driver.scrollTabs(x,y,w,h,widths,gap,arrows,offset);}catch(Throwable e){failed(e);return null;}
    }
    public static int[] expandSearch(int x,int y,int w,int h,int iconW,int preferredW,int minW,int gap,double progress){
        if(!enabled())return null;
        try{return driver.expandSearch(x,y,w,h,iconW,preferredW,minW,gap,progress);}catch(Throwable e){failed(e);return null;}
    }
    public static double searchProgress(double progress,boolean expanded,double seconds){
        if(!enabled())return expanded?1:0;
        try{return driver.searchProgress(progress,expanded,seconds);}catch(Throwable e){failed(e);return expanded?1:0;}
    }
    public static int[] quantityGroup(int x,int y,int w,int h,int sliderH,int gap,int stepW,int minValueW,int minEdgeW,int preferredEdgeW){
        if(!enabled())return null;
        try{return driver.quantityGroup(x,y,w,h,sliderH,gap,stepW,minValueW,minEdgeW,preferredEdgeW);}catch(Throwable e){failed(e);return null;}
    }
    public static int readoutWidth(Component label,Component value,Component unit,boolean unitBefore,int height,double localScale){
        if(!enabled())return 0;
        try{return driver.readoutWidth(label,value,unit,unitBefore,height,localScale);}catch(Throwable e){failed(e);return 0;}
    }
    public static boolean readout(GuiGraphics g,int x,int y,int w,int h,Component label,Component value,Component unit,boolean unitBefore,double localScale){
        if(!enabled())return false;
        try{return driver.readout(g,x,y,w,h,label,value,unit,unitBefore,localScale);}catch(Throwable e){failed(e);return false;}
    }
    /** Same profile candidates as the shared direct-library clients; physical px,
     * never a second host-defined density table. */
    public static int[][] densityCandidatesPx(){
        if(!enabled())return null;
        try{return driver.densityCandidates();}catch(Throwable e){failed(e);return null;}
    }
    public static int[][] densityCandidates(double localScale,boolean reserveScroll){
        if(!enabled())return null;
        try{return driver.densityCandidates(localScale,reserveScroll);}catch(Throwable e){failed(e);return null;}
    }
    public static int controlHeight(double localScale){
        if(!enabled())return 16;
        try{return driver.controlHeight(localScale);}catch(Throwable e){failed(e);return 16;}
    }
    public static int headingCap(double localScale){
        if(!enabled())return 9;
        try{return driver.headingCap(localScale);}catch(Throwable e){failed(e);return 9;}
    }
    public static int descriptionLineHeight(double localScale){
        if(!enabled())return 9;
        try{return driver.descriptionLineHeight(localScale);}catch(Throwable e){failed(e);return 9;}
    }
    public static int[] inspectorBaseSize(int vw,int vh,int[] spec){
        if(!enabled())return null;
        try{return driver.inspectorBaseSize(vw,vh,spec);}catch(Throwable e){failed(e);return null;}
    }
    public static int[] projectRect(int vw,int vh,double local,double pixel,int fw,int fh,int[] logical){
        if(!enabled())return null;
        try{return driver.projectRect(vw,vh,local,pixel,fw,fh,logical);}catch(Throwable e){failed(e);return null;}
    }
    public static int[] projectScreenRects(int vw,int vh,double local,int[] logical){
        if(!enabled())return null;
        try{return driver.screenRects(vw,vh,local,logical);}catch(Throwable e){failed(e);return null;}
    }
    public static int[] subtractRects(int[] source,int[] covers){
        if(!enabled())return null;
        try{return driver.subtractRects(source,covers);}catch(Throwable e){failed(e);return null;}
    }
    public static double logicalCoordinate(double actual,int viewport,double local){
        if(!enabled())return Double.NaN;
        try{return driver.inverse(actual,viewport,local);}catch(Throwable e){failed(e);return Double.NaN;}
    }
    public static int[] fontRoleTokensPx(){
        if(!enabled())return null;
        try{return driver.fontRoleTokensPx();}catch(Throwable e){failed(e);return null;}
    }
    public static int[] fontRoleTokens(double localScale){
        if(!enabled())return null;
        try{return driver.fontRoleTokens(localScale);}catch(Throwable e){failed(e);return null;}
    }
    public static int formalHeaderHeight(double localScale,int trailingControlHeightGui){
        if(!enabled())return 0;
        try{return driver.formalHeaderHeight(localScale,trailingControlHeightGui);}catch(Throwable e){failed(e);return 0;}
    }
    public static double nearestFittingScale(double requested,double maximum,java.util.function.DoublePredicate fits){
        if(!enabled())return Double.NaN;
        try{return driver.nearestFittingScale(requested,maximum,fits);}catch(Throwable e){failed(e);return Double.NaN;}
    }
    public static int[] formWorkspace(int vw,int vh,double local,int minimumBand,int[] spec,int[] rows,int[] gaps,int scroll){
        if(!enabled())return null;
        try{return driver.formWorkspace(vw,vh,local,minimumBand,spec,rows,gaps,scroll);}catch(Throwable e){failed(e);return null;}
    }
    public static int[] captionRow(int[] row,int captionWidth,int gap,int minControlW){
        if(!enabled())return null;
        try{return driver.captionRow(row,captionWidth,gap,minControlW);}catch(Throwable e){failed(e);return null;}
    }
    public static int[] fixedGrid(int[] body,int pitch,int minCols,int maxCols,int minRows,int maxRows){
        if(!enabled())return null;
        try{return driver.fixedGrid(body,pitch,minCols,maxCols,minRows,maxRows);}catch(Throwable e){failed(e);return null;}
    }
    public static int[] panelPlan(int x,int y,int w,int h,int inset,int scrollHit,int headerH,int afterHeaderGap,int footerH,int beforeFooterGap){
        if(!enabled())return null;
        try{return driver.panelPlan(x,y,w,h,inset,scrollHit,headerH,afterHeaderGap,footerH,beforeFooterGap);}catch(Throwable e){failed(e);return null;}
    }
    public static int[] formRows(int x,int y,int w,int h,int scrollOffset,int[] rowHeights,int[] gapsBefore){
        if(!enabled())return null;
        try{return driver.formRows(x,y,w,h,scrollOffset,rowHeights,gapsBefore);}catch(Throwable e){failed(e);return null;}
    }
    public static int[] inspectorWorkspace(int vw,int vh,double localScale,int minimumTitleBand,int[] spec){
        if(!enabled())return null;
        try{return driver.inspectorWorkspace(vw,vh,localScale,minimumTitleBand,spec);}catch(Throwable e){failed(e);return null;}
    }
    public static int[] inspectorDescription(int[] receipt,int lineHeight,int lineCount){
        if(!enabled())return null;
        try{return driver.inspectorDescription(receipt,lineHeight,lineCount);}catch(Throwable e){failed(e);return null;}
    }
    public static int[] inspectorAssetViewport(int[] receipt,boolean leading,int descriptionHeight){
        if(!enabled())return null;
        try{return driver.inspectorAsset(receipt,leading,descriptionHeight);}catch(Throwable e){failed(e);return null;}
    }
    public static int[] inspectorAssetScrollLane(int[] receipt,boolean leading,int descHeight){
        if(!enabled())return null;
        try{return driver.inspectorAssetScrollLane(receipt,leading,descHeight);}catch(Throwable e){failed(e);return null;}
    }
    public static int[] inspectorDescriptionScrollLane(int[] receipt,int lineHeight,int count){
        if(!enabled())return null;
        try{return driver.inspectorDescriptionScrollLane(receipt,lineHeight,count);}catch(Throwable e){failed(e);return null;}
    }
    public static int[] inspectorRowLines(int[] receipt,int rowY){
        if(!enabled())return null;
        try{return driver.inspectorLines(receipt,rowY);}catch(Throwable e){failed(e);return null;}
    }
    public static int[] fillPeers(int x,int y,int w,int h,int count,int gap,int minimum){
        if(!enabled())return null;
        try{return driver.fillPeers(x,y,w,h,count,gap,minimum);}catch(Throwable e){failed(e);return null;}
    }
    public static int[] anchoredRow(int x,int y,int w,int h,int gap,int[] min,int[] preferred,int[] max,int[] flags,int[] heights){
        if(!enabled())return null;
        try{return driver.anchoredRow(x,y,w,h,gap,min,preferred,max,flags,heights);}catch(Throwable e){failed(e);return null;}
    }
    public static int textWidth(Component label,String role,double localScale){
        return measureText(label,10000,role,localScale);
    }
    public static int[] equalPeers(int x,int y,int w,int h,int count,int gap,int minimum,int preferred,String align){
        if(!enabled())return null;
        try{return driver.equalPeers(x,y,w,h,count,gap,minimum,preferred,align);}catch(Throwable e){failed(e);return null;}
    }
    public static int[] scrollThumb(int x,int y,int w,int h,int visible,int total,int offset){
        return scrollThumb(x,y,w,h,visible,total,offset,1,false);
    }
    public static int[] scrollThumb(int x,int y,int w,int h,int visible,int total,int offset,double localScale){
        return scrollThumb(x,y,w,h,visible,total,offset,localScale,false);
    }
    public static int[] scrollThumb(int x,int y,int w,int h,int visible,int total,int offset,double localScale,boolean horizontal){
        if(!enabled()||w<=0||h<=0||visible<=0)return null;
        try{return driver.scrollThumb(x,y,w,h,visible,total,offset,localScale,horizontal);}catch(Throwable e){failed(e);return null;}
    }
    public static int scrollOffset(int x,int y,int w,int h,int visible,int total,int offset,double coordinate,double grab){
        return scrollOffset(x,y,w,h,visible,total,offset,coordinate,grab,1,false);
    }
    public static int scrollOffset(int x,int y,int w,int h,int visible,int total,int offset,double coordinate,double grab,double localScale){
        return scrollOffset(x,y,w,h,visible,total,offset,coordinate,grab,localScale,false);
    }
    public static int scrollOffset(int x,int y,int w,int h,int visible,int total,int offset,double coordinate,double grab,double localScale,boolean horizontal){
        if(!enabled()||w<=0||h<=0||visible<=0)return offset;
        try{return driver.scrollOffset(x,y,w,h,visible,total,offset,coordinate,grab,localScale,horizontal);}catch(Throwable e){failed(e);return offset;}
    }
    /** Additive formal V2 contract, cached during the complete optional-library probe. */
    public static int[][] formalDensityCandidates(double localScale,boolean reserveScroll){
        if(!enabled())return null;
        try{return driver.formalDensityCandidates(localScale,reserveScroll);}catch(Throwable e){failed(e);return null;}
    }
    public static int[] formalMetrics(double localScale,int[] trailingH,int physicalInset){
        if(!enabled())return null;
        try{return driver.formalMetrics(localScale,trailingH,physicalInset);}catch(Throwable e){failed(e);return null;}
    }
    public static int[] formalTrailing(int[] band,int rowH,int gap,int[] widths,int[] heights){
        if(!enabled())return null;
        try{return driver.formalTrailing(band,rowH,gap,widths,heights);}catch(Throwable e){failed(e);return null;}
    }
    public static boolean formalHeaderV2(GuiGraphics g,Component label,int x,int y,int w,int h,double localScale,int densityInsetPx,int[] trailingRects){
        if(!enabled())return false;
        try{return driver.formalHeaderV2(g,label,x,y,w,h,localScale,densityInsetPx,trailingRects);}catch(Throwable e){failed(e);return false;}
    }
    public static int[] inspectorWorkspaceV2(int vw,int vh,double localScale,int minBand,int[] spec){
        if(!enabled())return null;
        try{return driver.inspectorWorkspaceV2(vw,vh,localScale,minBand,spec);}catch(Throwable e){failed(e);return null;}
    }
    public static int[] formWorkspaceV2(int vw,int vh,double localScale,int minBand,int[] spec,int[] rows,int[] gaps,int offset){
        if(!enabled())return null;
        try{return driver.formWorkspaceV2(vw,vh,localScale,minBand,spec,rows,gaps,offset);}catch(Throwable e){failed(e);return null;}
    }
    public static int[] formColumnsFrame(int vw,int vh,int pl,int pr,int ml,int mr,int inset,int gutter,int outer,int head,int after,int foot,int before,int hit,int natural){
        if(!enabled())return null;
        try{return driver.formColumnsFrame(vw,vh,pl,pr,ml,mr,inset,gutter,outer,head,after,foot,before,hit,natural);}catch(Throwable e){failed(e);return null;}
    }
    public static int[] formColumnsProbe(int x,int y,int w,int h,int gutter,int ml,int mr,int section){
        if(!enabled())return null;
        try{return driver.formColumnsProbe(x,y,w,h,gutter,ml,mr,section);}catch(Throwable e){failed(e);return null;}
    }
    public static int[] formColumnsPlan(int x,int y,int w,int h,int gutter,int ml,int mr,int section,int offset,int[] lh,int[] lg,int[] rh,int[] rg){
        if(!enabled())return null;
        try{return driver.formColumnsPlan(x,y,w,h,gutter,ml,mr,section,offset,lh,lg,rh,rg);}catch(Throwable e){failed(e);return null;}
    }
    public static int[] modalListFit(int x,int y,int w,int h,int ax,int ay,int total,int minW,double local){
        if(!enabled())return null;
        try{return driver.modalListFit(x,y,w,h,ax,ay,total,minW,local);}catch(Throwable e){failed(e);return null;}
    }
    public static int[] modalListCursor(int offset,int focus,int delta,int total,int visible,boolean keyboard){
        if(!enabled())return null;
        try{return driver.modalListCursor(offset,focus,delta,total,visible,keyboard);}catch(Throwable e){failed(e);return null;}
    }
    public static int[] formFrame(int vw,int vh,int pl,int pr,int ml,int mr,int inset,int gutter,int outer,int head,int after,int foot,int before,int hit,int natural){
        return formColumnsFrame(vw,vh,pl,pr,ml,mr,inset,gutter,outer,head,after,foot,before,hit,natural);
    }
    /** Projected native band, row and actual controls; preserves the true common physical center. */
    public static boolean formalHeaderV2(GuiGraphics g,Component label,int[] band,int[] row,double ownerLocalScale,int densityInsetPx,int[] controls){
        if(!enabled())return false;
        try{return driver.formalHeaderV2(g,label,band,row,ownerLocalScale,densityInsetPx,controls);}catch(Throwable e){failed(e);return false;}
    }
    public static int[] formWorkspaceV2(int vw,int vh,double localScale,int minimumBand,int[] spec,int[] rows,int[] gaps,int offset,boolean hasHeaderControls){
        if(!enabled())return null;
        try{return driver.formWorkspaceV2(vw,vh,localScale,minimumBand,spec,rows,gaps,offset,hasHeaderControls);}catch(Throwable e){failed(e);return null;}
    }
    /** The very same exact title measure as paint, without drawing or changing native hitboxes. */
    public static boolean formalHeaderFits(Component title,int[] actualBand,int[] actualRow,double ownerLocalScale,int densityInsetPx,int[] controls){
        if(!enabled())return false;
        try{return driver.formalHeaderFits(title,actualBand,actualRow,ownerLocalScale,densityInsetPx,controls);}catch(Throwable e){failed(e);return false;}
    }
    public static void closeScreen(){
        if(driver!=null)try{driver.closeScreen();}catch(Throwable e){failed(e);}
    }
}
