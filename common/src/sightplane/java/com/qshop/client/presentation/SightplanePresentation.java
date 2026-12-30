package com.qshop.client.presentation;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.List;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Optional;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** Public UI Lib surface consumer. Resolve optional types just once; never bundle
 * its classes, require the host mod, or expose an optional type in our public ABI. */
final class SightplanePresentation {
    private static final String PKG="dev.sightplane.ui.";
    private static final MethodHandles.Lookup LOOKUP=MethodHandles.publicLookup();
    // The root painter owns platform blur and the configurable single world shade.
    private final MethodHandle rect,button,input,tile,outline,frame,popup,panel,backdrop,divider,rail,thumb,glyph,
        fontCtor,measure,write,description,close,workspace,slider,paneCtor,paneDraw,paneClose,tooltip,headCtor,headMeasure,headPaint,headClose,scaleCtor,textFieldCtor,listRow,headMeasureBelow,headPaintBelow,headMeasureBelowStyled,headPaintBelowStyled,styledRows,styledMeasure,styledDraw,styledLine,scrollTabs,expandSearch,searchProgress,quantityGroup,readoutMeasure,readoutDraw,
        densityCandidates,densityCandidatesGui,controlHeight,headingCap,descriptionLineHeight,panelPlan,formRows,inspectorBase,inspectorFit,inspectorDescription,inspectorAsset,inspectorAssetScroll,inspectorDescriptionScroll,inspectorLines,scrollModelCtor,scrollThumb,scrollOffset,rectX,rectY,rectW,rectH,equalPeers,anchoredRow,fillPeers,projectRect,screenRects,subtractRects,inverse,formWorkspace,captionRow,fixedGrid,fontRequested,fontTokens,fontProjected,headerBandProjected,nearestFit,headStyleFactory;
    private final MethodHandle formalMetrics,formalTrailing,formalMeasure,formalPaint,formalMeasureStyled,formalPaintStyled,formalMeasureRow,formalMeasureRowStyled,formWorkspaceV2Controlled,
        inspectorFitV2,formWorkspaceV2,formColumnsFrame,formColumnsProbe,formColumnsPlan,modalListFit,modalListCursor;
    private final Map<Integer,Object> formalDensity=new HashMap<>();
    private final FormalHeaderStyleCache formalStyles;
    private final Object peerStart,peerCenter,peerEnd;
    private final Object theme,field,vertical,horizontal,pack,paneStyle;
    private Object headStyle,fontPreference;
    private int[] cachedFontPx;
    private final Map<Double,int[]> projectedFonts=new HashMap<>();
    private Object font,sceneGlass,heading;
    private final Map<String,Object> glyphs=new HashMap<>();
    private final Map<String,Integer> inks=new HashMap<>(), pixels=new HashMap<>();
    private static Class<?> type(String name) throws ClassNotFoundException {
        return Class.forName(PKG+name,false,SightplanePresentation.class.getClassLoader());
    }
    private static MethodHandle method(String cls,String name,Class<?>... args) throws ReflectiveOperationException {
        return LOOKUP.unreflect(type(cls).getMethod(name,args));
    }
    private static Object constant(String cls,String name) throws ReflectiveOperationException {return type(cls).getField(name).get(null);}
    private static int token(String key) throws ReflectiveOperationException {return type("UiTokens").getField(key).getInt(null);}
    private static MethodHandle ctor(String cls,Class<?>...args) throws ReflectiveOperationException {
        return LOOKUP.unreflectConstructor(type(cls).getConstructor(args));
    }
    SightplanePresentation() throws ReflectiveOperationException {
        Class<?> r=type("UiGeometry$Rect"),t=type("HoloTheme"),ax=type("UiScrollModel$Axis"),g=GuiGraphics.class,i=int.class,b=boolean.class;
        // Compatibility boundary: surface1 form layout and physically aligned dividers.
        method("UiFormRow","resolve",type("UiScale"),i,i);
        workspace=method("UiContainerWorkspace","fit",i,i,i,i,i,i,i,i,i,i,i,i);
        slider=method("UiNumberSlider","paintTrack",g,r,t,double.class,b,b,b,b,i);
        paneCtor=ctor("UiPanelBackdrop");
        paneDraw=method("UiPanelBackdrop","draw",g,Collection.class,i,i,type("UiPanelBackdrop$Style"));
        paneClose=method("UiPanelBackdrop","close");
        paneStyle=constant("UiPanelBackdrop$Style","DEFAULT");
        tooltip=method("UiTooltip","draw",g,Font.class,List.class,i,i,i,i);
        headCtor=ctor("UiSectionHeaderPainter");
        textFieldCtor=ctor("UiTextField",Font.class,r,Component.class,Supplier.class,i);
        listRow=method("UiModalSurface","listRow",g,r,Component.class,i,b,b,b,type("UiScale"),type("UiTypography"),t);
        scaleCtor=ctor("UiScale",double.class);
        headMeasure=method("UiSectionHeaderPainter","measure",r,Collection.class,Component.class,type("UiScale"),type("UiSectionHeader$Style"));
        headPaint=method("UiSectionHeaderPainter","paint",g,type("UiSectionHeader$Plan"),t);
        headMeasureBelow=method("UiSectionHeaderPainter","measureBelow",r,Collection.class,Component.class,type("UiScale"),type("UiSectionHeader$Style"));
        headPaintBelow=method("UiSectionHeaderPainter","paintBelow",g,type("UiSectionHeader$BelowPlan"),t);
        headMeasureBelowStyled=method("UiSectionHeaderPainter","measureBelowStyled",r,Collection.class,Component.class,type("UiScale"),type("UiSectionHeader$Style"));
        headPaintBelowStyled=method("UiSectionHeaderPainter","paintBelowStyled",g,type("UiSectionHeader$BelowPlan"),Component.class,t);
        formalMetrics=method("UiFormalHeader","bandForTransform",double.class,double.class,int[].class,i,int[].class);
        formalTrailing=method("UiFormalHeader","trailingRects",int[].class,i,i,int[].class,int[].class);
        Class<?> den=type("UiDensity"),fs=type("UiFormalHeader$Plan");
        // Complete optional ABI gate: explicit SECTION role and the committed
        // density's own physical spacing, not default section() tokens.
        formalStyles=new FormalHeaderStyleCache(method("UiDensity","spacing"),
                method("UiSectionHeader$Style","forRole",type("UiSectionHeader$Role"),type("UiSpacing"),type("UiFontScale")),
                constant("UiSectionHeader$Role","SECTION"));

        formalMeasure=method("UiSectionHeaderPainter","measureFormal",r,Collection.class,Component.class,type("UiScale"),type("UiSectionHeader$Style"),den);
        formalPaint=method("UiSectionHeaderPainter","paintFormal",g,fs,t);
        formalMeasureStyled=method("UiSectionHeaderPainter","measureFormalStyled",r,Collection.class,Component.class,type("UiScale"),type("UiSectionHeader$Style"),den);
        formalPaintStyled=method("UiSectionHeaderPainter","paintFormalStyled",g,fs,Component.class,t);
        formalMeasureRow=method("UiSectionHeaderPainter","measureFormal",r,r,Collection.class,Component.class,type("UiScale"),type("UiSectionHeader$Style"),den,double.class);
        formalMeasureRowStyled=method("UiSectionHeaderPainter","measureFormalStyled",r,r,Collection.class,Component.class,type("UiScale"),type("UiSectionHeader$Style"),den,double.class);
        formWorkspaceV2Controlled=method("UiFormWorkspace","fitV2",i,i,double.class,i,int[].class,int[].class,int[].class,i,int[][].class,int[].class,double.class,b);
        for(String density:new String[]{"COMPACT","DEFAULT","COMFORTABLE"}){
            Object value=constant("UiDensity",density);formalDensity.put((Integer)den.getMethod("insetPx").invoke(value),value);
        }
        inspectorFitV2=method("UiInspectorWorkspace","fitV2",i,i,double.class,i,int[].class,int[][].class,int[].class,double.class);
        formWorkspaceV2=method("UiFormWorkspace","fitV2",i,i,double.class,i,int[].class,int[].class,int[].class,i,int[][].class,int[].class,double.class);
        formColumnsFrame=method("UiFormColumns","frameRects",i,i,i,i,i,i,i,i,i,i,i,i,i,i,i);
        formColumnsProbe=method("UiFormColumns","columnRects",i,i,i,i,i,i,i,i);
        formColumnsPlan=method("UiFormColumns","planRects",i,i,i,i,i,i,i,i,i,int[].class,int[].class,int[].class,int[].class);
        modalListFit=method("UiModalList","fitFormalRects",i,i,i,i,i,i,i,i,double.class,double.class,int[][].class,int[].class);
        modalListCursor=method("UiModalList","cursor",i,i,i,i,i,b);
        headClose=method("UiSectionHeaderPainter","close");
        headStyleFactory=method("UiSectionHeader$Style","section");
        rect=ctor("UiGeometry$Rect",i,i,i,i);
        theme=type("HoloTheme").getMethod("defaults").invoke(null);
        button=method("UiButton","buttonFace",g,r,t,b,b,b,b);
        input=method("UiButton","inputFace",g,r,t,b,b);
        panel=method("UiPanel","draw",g,r,type("UiPanel$Surface"),t,type("SlotFrost"),b);
        field=constant("UiPanel$Surface","FIELD"); popup=method("UiPopup","draw",g,r,t);
        // The previous R6 library must not pass the new world-background ABI gate.
        // Host wraps external top-window painting with the same library overlay scope.
        backdrop=method("UiWorldBackdrop","paint",g,i,i);
        method("UiWorldBackdrop","overlay",Runnable.class);
        tile=method("HoloUi","tile",g,r,t); outline=method("HoloUi","selectionOutline",g,r,i);
        frame=method("HoloUi","hairlineFrame",g,r,i);
        divider=method("UiDivider","paint",g,r,ax,t,double.class,b,b,b);
        horizontal=constant("UiScrollModel$Axis","HORIZONTAL"); vertical=constant("UiScrollModel$Axis","VERTICAL");
        rail=method("UiScrollbar","paintRail",g,r,t,double.class,ax);
        thumb=method("UiScrollbar","paintThumb",g,r,r,t,double.class,b,b,ax);
        pack=constant("IconPack","CARBON"); Class<?> shapes=type("UiGlyph$Shape");
        glyph=method("UiGlyph","draw",g,type("IconPack"),shapes,r,i);
        for(Object s:shapes.getEnumConstants())glyphs.put(((Enum<?>)s).name().toLowerCase(Locale.ROOT),s);
        for(String required:new String[]{"trade_receive","trade_pay","trade_exchange","command","trash"})
            if(!glyphs.containsKey(required))throw new NoSuchFieldException(required);
        fontCtor=ctor("UiTypography"); close=method("UiTypography","close");
        measure=method("UiTypography","measure",Component.class,i,i);
        write=method("UiTypography","draw",g,Component.class,i,i,i,i,i);
        description=method("UiTypography","drawDescription",g,Component.class,i,i,i,i,i,i,i);
        styledRows=method("UiTypography","styledLines",Component.class,i,i);
        styledMeasure=method("UiTypography","measureStyled",Component.class,i,i);
        styledDraw=method("UiTypography","drawStyled",g,Component.class,i,i,i,i,i,b,b);
        styledLine=method("UiTypography","drawStyledLine",g,FormattedCharSequence.class,i,i,i,i,i);
        scrollTabs=method("UiScrollTabs","fit",i,i,i,i,int[].class,i,i,i);
        expandSearch=method("UiExpandableSearch","fit",i,i,i,i,i,i,i,i,double.class);
        searchProgress=method("UiExpandableSearch","advance",double.class,b,double.class);
        quantityGroup=method("UiQuantityGroup","fit",i,i,i,i,i,i,i,i,i,i);
        readoutMeasure=method("UiNumericReadout","measure",Component.class,Component.class,Component.class,b,i,type("UiScale"),type("UiTypography"),t);
        readoutDraw=method("UiNumericReadout","draw",g,r,Component.class,Component.class,Component.class,b,type("UiScale"),type("UiTypography"),t);
        densityCandidates=method("UiDensity","candidateTokens");
        densityCandidatesGui=method("UiDensity","candidateTokensProjected",double.class,b);
        controlHeight=method("UiScale","controlHeight");headingCap=method("UiScale","headingCap");
        descriptionLineHeight=method("UiScale","descriptionLineHeight");
        inspectorBase=method("UiInspectorWorkspace","baseSize",i,i,int[].class);
        panelPlan=method("UiPanelContent","planRects",i,i,i,i,i,i,i,i,i,i);
        formRows=method("UiFormViewport","planRects",i,i,i,i,i,int[].class,int[].class);
        inspectorFit=method("UiInspectorWorkspace","fit",i,i,double.class,i,int[].class,int[][].class,int[].class,double.class);
        inspectorDescription=method("UiInspectorWorkspace","description",int[].class,i,i);
        inspectorAsset=method("UiInspectorWorkspace","assetViewport",int[].class,b,i);
        inspectorAssetScroll=method("UiInspectorWorkspace","assetScrollLane",int[].class,boolean.class,int.class);
        inspectorDescriptionScroll=method("UiInspectorWorkspace","descriptionScrollLane",int[].class,int.class,int.class);
        inspectorLines=method("UiInspectorWorkspace","rowLines",int[].class,i);
        scrollModelCtor=ctor("UiScrollModel",i,i,i);
        scrollThumb=method("UiScrollModel","thumb",r,ax,type("UiScale"));
        scrollOffset=method("UiScrollModel","offsetAt",r,ax,type("UiScale"),double.class,double.class);
        anchoredRow=method("UiAnchor","rowRects",i,i,i,i,i,int[].class,int[].class,int[].class,int[].class,int[].class);
        fillPeers=method("UiAnchor","fillEqualPeers",type("UiGeometry$Rect"),i,i,i);
        fontRequested=method("UiFontScale","requested");
        fontTokens=method("UiFontScale","tokensPx");
        fontProjected=method("UiFontScale","projected",double.class);
        headerBandProjected=method("UiSectionHeader","formalBandForTransform",double.class,double.class,i,int[].class);
        nearestFit=method("UiViewportProjection","nearestFittingScale",double.class,double.class,java.util.function.DoublePredicate.class);
        formWorkspace=method("UiFormWorkspace","fit",i,i,double.class,i,int[].class,int[].class,int[].class,i,int[][].class,int[].class,double.class);
        captionRow=method("UiFormWorkspace","captionRow",int[].class,i,i,i);
        fixedGrid=method("UiFormWorkspace","fixedGrid",int[].class,i,i,i,i,i);
        projectRect=method("UiViewportProjection","projectRect",i,i,double.class,double.class,i,i,int[].class);
        screenRects=method("UiViewportProjection","screenRects",i,i,double.class,int[].class);
        subtractRects=method("UiViewportProjection","subtractRects",int[].class,int[].class);
        inverse=method("UiViewportProjection","inverse",double.class,i,double.class);
        equalPeers=method("UiAnchor","equalPeers",r,i,i,i,i,type("UiAnchor$Align"));
        peerStart=constant("UiAnchor$Align","START");peerCenter=constant("UiAnchor$Align","CENTER");peerEnd=constant("UiAnchor$Align","END");
        rectX=method("UiGeometry$Rect","x");rectY=method("UiGeometry$Rect","y");
        rectW=method("UiGeometry$Rect","w");rectH=method("UiGeometry$Rect","h");
        for(String[] kv:new String[][]{{"text","TEXT"},{"body","TEXT"},{"muted","MUTED_TEXT"},{"description","DESCRIPTION_TEXT"},
            {"accent","ACCENT"},{"error","CONFLICT"},{"border","PANEL_BORDER"},{"divider","RULE"},{"hover","HOVER"}})inks.put(kv[0],token(kv[1]));
        Object spacing=constant("UiSpacing","DEFAULT");
        for(String[] kv:new String[][]{{"outerMargin","outerMarginPx"},{"peerGap","controlRowGapPx"},{"sectionGap","sectionGapPx"},
            {"contentPadding","contentPaddingPx"},{"paneGap","panelGutterPx"}})
            pixels.put(kv[0],(Integer)spacing.getClass().getMethod(kv[1]).invoke(spacing));
        for(String[] kv:new String[][]{{"heading","HEADING_CAP_PX"},{"body","BODY_CAP_PX"},{"description","DESCRIPTION_CAP_PX"},{"readout","READOUT_CAP_PX"},
            {"lineHeight","DESCRIPTION_LINE_HEIGHT_PX"},{"hairline","HAIRLINE_PX"},{"controlHeight","CONTROL_HEIGHT_PX"},{"controlMinHeight","CONTROL_MIN_HEIGHT_PX"}})pixels.put(kv[0],token(kv[1]));
    }
    int[][] densityCandidates() throws Throwable{return (int[][])densityCandidates.invoke();}
    int[][] densityCandidates(double local,boolean reserve) throws Throwable{
        return (int[][])densityCandidatesGui.invoke(Minecraft.getInstance().getWindow().getGuiScale()*local,reserve);
    }
    int[][] formalDensityCandidates(double local,boolean reserve) throws Throwable {
        int[][] physical=densityCandidates(),projected=densityCandidates(local,reserve);
        if(physical.length!=projected.length)return new int[0][];
        int[][] result=new int[physical.length][];
        for(int k=0;k<physical.length;k++){
            if(projected[k].length!=8||physical[k].length!=8)return new int[0][];
            result[k]=java.util.Arrays.copyOf(projected[k],9);result[k][8]=physical[k][0];
        }
        return result;
    }
    int[] formalMetrics(double local,int[] trailing,int inset) throws Throwable {
        return (int[])formalMetrics.invoke(Minecraft.getInstance().getWindow().getGuiScale(),local,trailing,inset,fontPx());
    }
    int[] formalTrailing(int[] band,int rowH,int gap,int[] widths,int[] heights) throws Throwable {
        return (int[])formalTrailing.invoke(band,rowH,gap,widths,heights);
    }
    boolean formalHeaderV2(GuiGraphics g,Component label,int x,int y,int w,int h,double local,int inset,int[] controls) throws Throwable {
        double effective=Minecraft.getInstance().getWindow().getGuiScale()*local;
        Object density=formalDensity.get(inset);
        if(density==null||w<1||h<1||!Double.isFinite(effective)||effective<1||controls.length%4!=0)return false;
        fontPx();if(heading==null)heading=headCtor.invoke();
        boolean authored=styled(label);
        Optional<?> plan=(Optional<?>)(authored?formalMeasureStyled:formalMeasure).invoke(heading,rect.invoke(x,y,w,h),rects(controls),label,scaleCtor.invoke(effective),formalStyles.style(density,fontPreference),density);
        return plan.isPresent()&&(authored?(boolean)formalPaintStyled.invoke(heading,g,plan.get(),label,theme):(boolean)formalPaint.invoke(heading,g,plan.get(),theme));
    }
    private Optional<?> formalPlan(Component label,int[] band,int[] row,double local,int inset,int[] controls) throws Throwable {
        double nativeGui=Minecraft.getInstance().getWindow().getGuiScale();Object density=formalDensity.get(inset);
        if(density==null||band==null||band.length!=4||row==null||row.length!=4||!Double.isFinite(local)||local<=0||controls==null||controls.length%4!=0)return Optional.empty();
        fontPx();if(heading==null)heading=headCtor.invoke();
        return (Optional<?>)(styled(label)?formalMeasureRowStyled:formalMeasureRow).invoke(heading,
            rect.invoke(band[0],band[1],band[2],band[3]),rect.invoke(row[0],row[1],row[2],row[3]),rects(controls),label,scaleCtor.invoke(nativeGui),formalStyles.style(density,fontPreference),density,local);
    }
    boolean formalHeaderFits(Component title,int[] actualBand,int[] actualRow,double ownerLocalScale,int densityInsetPx,int[] controls) throws Throwable{
        return formalPlan(title,actualBand,actualRow,ownerLocalScale,densityInsetPx,controls).isPresent();
    }
    boolean formalHeaderV2(GuiGraphics g,Component label,int[] band,int[] row,double local,int inset,int[] controls) throws Throwable {
        Optional<?> plan=formalPlan(label,band,row,local,inset,controls);
        return plan.isPresent()&&(styled(label)?(boolean)formalPaintStyled.invoke(heading,g,plan.get(),label,theme):(boolean)formalPaint.invoke(heading,g,plan.get(),theme));
    }
    int[] formWorkspaceV2(int vw,int vh,double local,int minimum,int[] spec,int[] rows,int[] gaps,int scroll,boolean hasHeaderControls) throws Throwable {
        double nativeGui=Minecraft.getInstance().getWindow().getGuiScale();
        return (int[])formWorkspaceV2Controlled.invoke(vw,vh,nativeGui*local,minimum,spec,rows,gaps,scroll,densityCandidates(),fontPx(),nativeGui,hasHeaderControls);
    }
    int[] inspectorWorkspaceV2(int w,int h,double local,int minimum,int[] spec) throws Throwable{
        double nativeGui=Minecraft.getInstance().getWindow().getGuiScale();
        return (int[])inspectorFitV2.invoke(w,h,nativeGui*local,minimum,spec,densityCandidates(),fontPx(),nativeGui);
    }
    int[] formWorkspaceV2(int vw,int vh,double local,int minimum,int[] spec,int[] rows,int[] gaps,int scroll) throws Throwable{
        double nativeGui=Minecraft.getInstance().getWindow().getGuiScale();
        return (int[])formWorkspaceV2.invoke(vw,vh,nativeGui*local,minimum,spec,rows,gaps,scroll,densityCandidates(),fontPx(),nativeGui);
    }
    int[] formColumnsFrame(int vw,int vh,int pl,int pr,int ml,int mr,int inset,int gutter,int outer,int head,int after,int foot,int before,int hit,int natural) throws Throwable{
        return (int[])formColumnsFrame.invoke(vw,vh,pl,pr,ml,mr,inset,gutter,outer,head,after,foot,before,hit,natural);
    }
    int[] formColumnsProbe(int x,int y,int w,int h,int gutter,int ml,int mr,int section) throws Throwable{
        return (int[])formColumnsProbe.invoke(x,y,w,h,gutter,ml,mr,section);
    }
    int[] formColumnsPlan(int x,int y,int w,int h,int gutter,int ml,int mr,int section,int offset,int[] lh,int[] lg,int[] rh,int[] rg) throws Throwable{
        return (int[])formColumnsPlan.invoke(x,y,w,h,gutter,ml,mr,section,offset,lh,lg,rh,rg);
    }
    int[] modalListFit(int x,int y,int w,int h,int ax,int ay,int total,int minW,double local) throws Throwable{
        return (int[])modalListFit.invoke(x,y,w,h,ax,ay,total,minW,Minecraft.getInstance().getWindow().getGuiScale(),local,densityCandidates(),fontPx());
    }
    int[] modalListCursor(int offset,int focus,int delta,int total,int visible,boolean keyboard) throws Throwable{
        return (int[])modalListCursor.invoke(offset,focus,delta,total,visible,keyboard);
    }
    int controlHeight(double local) throws Throwable{return projectedFont(local)[7];}
    int headingCap(double local) throws Throwable{return projectedFont(local)[0];}
    int descriptionLineHeight(double local) throws Throwable{return projectedFont(local)[6];}
    int[] inspectorBaseSize(int w,int h,int[] spec) throws Throwable{return (int[])inspectorBase.invoke(w,h,spec);}
    int[] panelPlan(int x,int y,int w,int h,int inset,int hit,int headerH,int afterGap,int footerH,int beforeGap) throws Throwable{
        return (int[])panelPlan.invoke(x,y,w,h,inset,hit,headerH,afterGap,footerH,beforeGap);
    }
    int[] formRows(int x,int y,int w,int h,int offset,int[] heights,int[] gaps) throws Throwable{
        return (int[])formRows.invoke(x,y,w,h,offset,heights,gaps);
    }
    int[] inspectorWorkspace(int w,int h,double local,int minimum,int[] spec) throws Throwable{
        double effective=Minecraft.getInstance().getWindow().getGuiScale()*local;
        return (int[])inspectorFit.invoke(w,h,effective,minimum,spec,densityCandidates(),fontPx(),Minecraft.getInstance().getWindow().getGuiScale());
    }
    int[] inspectorDescription(int[] receipt,int lineH,int count) throws Throwable{return (int[])inspectorDescription.invoke(receipt,lineH,count);}
    int[] inspectorAsset(int[] receipt,boolean leading,int descriptionH) throws Throwable{return (int[])inspectorAsset.invoke(receipt,leading,descriptionH);}
    int[] inspectorAssetScrollLane(int[] receipt,boolean leading,int descHeight) throws Throwable{return (int[])inspectorAssetScroll.invoke(receipt,leading,descHeight);}
    int[] inspectorDescriptionScrollLane(int[] receipt,int lineHeight,int count) throws Throwable{return (int[])inspectorDescriptionScroll.invoke(receipt,lineHeight,count);}
    int[] inspectorLines(int[] receipt,int y) throws Throwable{return (int[])inspectorLines.invoke(receipt,y);}
    private Object scrollScale(double local) throws Throwable{
        return scaleCtor.invoke(Math.max(1,Minecraft.getInstance().getWindow().getGuiScale()*local));
    }
    int[] anchoredRow(int x,int y,int w,int h,int gap,int[] min,int[] preferred,int[] max,int[] flags,int[] heights) throws Throwable{
        return (int[])anchoredRow.invoke(x,y,w,h,gap,min,preferred,max,flags,heights);
    }
    private int[] fontPx() throws Throwable{
        Object current=fontRequested.invoke();
        if(!java.util.Objects.equals(current,fontPreference)||cachedFontPx==null){
            fontPreference=current;cachedFontPx=(int[])fontTokens.invoke(current);
            projectedFonts.clear();formalStyles.clear();headStyle=headStyleFactory.invoke();
        }
        return cachedFontPx;
    }
    private int[] projectedFont(double local) throws Throwable{
        fontPx();double effective=Minecraft.getInstance().getWindow().getGuiScale()*local;
        var p=projectedFonts.get(effective);
        if(p==null){
            p=(int[])fontProjected.invoke(fontPreference,effective);
            if(projectedFonts.size()>=8)projectedFonts.clear();
            projectedFonts.put(effective,p);
        }
        return p;
    }
    int[] fontRoleTokensPx() throws Throwable{return fontPx().clone();}
    int[] fontRoleTokens(double local) throws Throwable{return projectedFont(local).clone();}
    int formalHeaderHeight(double local,int trailing) throws Throwable{
        return (int)headerBandProjected.invoke(Minecraft.getInstance().getWindow().getGuiScale(),local,trailing,fontPx());
    }
    double nearestFittingScale(double requested,double maximum,java.util.function.DoublePredicate fits) throws Throwable{
        return (double)nearestFit.invoke(requested,maximum,fits);
    }
    int[] formWorkspace(int vw,int vh,double local,int minimumBand,int[] spec,int[] rows,int[] gaps,int scroll) throws Throwable{
        double effective=net.minecraft.client.Minecraft.getInstance().getWindow().getGuiScale()*local;
        return (int[])formWorkspace.invoke(vw,vh,effective,minimumBand,spec,rows,gaps,scroll,densityCandidates(),fontPx(),Minecraft.getInstance().getWindow().getGuiScale());
    }
    int[] captionRow(int[] row,int captionWidth,int gap,int minControlW) throws Throwable{return (int[])captionRow.invoke(row,captionWidth,gap,minControlW);}
    int[] fixedGrid(int[] body,int pitch,int minCols,int maxCols,int minRows,int maxRows) throws Throwable{return (int[])fixedGrid.invoke(body,pitch,minCols,maxCols,minRows,maxRows);}
    int[] projectRect(int vw,int vh,double local,double pixel,int fw,int fh,int[] logical) throws Throwable{return (int[])projectRect.invoke(vw,vh,local,pixel,fw,fh,logical);}
    int[] screenRects(int vw,int vh,double local,int[] logical) throws Throwable{return (int[])screenRects.invoke(vw,vh,local,logical);}
    int[] subtractRects(int[] source,int[] covers) throws Throwable{return (int[])subtractRects.invoke(source,covers);}
    double inverse(double coordinate,int viewport,double local) throws Throwable{return (double)inverse.invoke(coordinate,viewport,local);}
    int[] fillPeers(int x,int y,int w,int h,int count,int gap,int minimum) throws Throwable{
        Optional<?> plan=(Optional<?>)fillPeers.invoke(rect.invoke(x,y,w,h),count,gap,minimum);
        if(plan.isEmpty())return new int[0];
        List<?> rs=(List<?>)plan.get();
        int[] result=new int[rs.size()*4];int at=0;
        for(Object box:rs){result[at++]=(int)rectX.invoke(box);result[at++]=(int)rectY.invoke(box);result[at++]=(int)rectW.invoke(box);result[at++]=(int)rectH.invoke(box);}
        return result;
    }
    int[] equalPeers(int x,int y,int w,int h,int count,int gap,int minimum,int preferred,String align) throws Throwable{
        Object side=switch(align==null?"START":align.toUpperCase(Locale.ROOT)){case "CENTER"->peerCenter;case "END"->peerEnd;default->peerStart;};
        Optional<?> plan=(Optional<?>)equalPeers.invoke(rect.invoke(x,y,w,h),count,gap,minimum,preferred,side);
        if(plan.isEmpty())return new int[0];List<?> rs=(List<?>)plan.get();
        int[] result=new int[rs.size()*4];int at=0;
        for(Object box:rs){result[at++]=(int)rectX.invoke(box);result[at++]=(int)rectY.invoke(box);result[at++]=(int)rectW.invoke(box);result[at++]=(int)rectH.invoke(box);}
        return result;
    }
    int[] scrollThumb(int x,int y,int w,int h,int visible,int total,int offset,double local,boolean horizontalAxis) throws Throwable{
        var model=scrollModelCtor.invoke(visible,Math.max(visible,total),offset);
        var thumbRect=scrollThumb.invoke(model,rect.invoke(x,y,w,h),horizontalAxis?horizontal:vertical,scrollScale(local));
        return new int[]{(int)rectX.invoke(thumbRect),(int)rectY.invoke(thumbRect),(int)rectW.invoke(thumbRect),(int)rectH.invoke(thumbRect)};
    }
    int scrollOffset(int x,int y,int w,int h,int visible,int total,int offset,double coordinate,double grab,double local,boolean horizontalAxis) throws Throwable{
        var model=scrollModelCtor.invoke(visible,Math.max(visible,total),offset);
        return (int)scrollOffset.invoke(model,rect.invoke(x,y,w,h),horizontalAxis?horizontal:vertical,scrollScale(local),coordinate,grab);
    }
    int[] workspace(int width,int height,int groups,int columns,int rows,int pitch,int titleH,int captionH,int pad,int gutter,int gap,int outer) throws Throwable {
        return (int[])workspace.invoke(width,height,groups,columns,rows,pitch,titleH,captionH,pad,gutter,gap,outer);
    }
    boolean slider(GuiGraphics g,int x,int y,int w,int h,double fraction,boolean focused,boolean hot,boolean dragging,boolean active,int inset) throws Throwable {
        slider.invoke(g,rect.invoke(x,y,w,h),theme,fraction,focused,hot,dragging,active,inset);
        return true;
    }
    private List<Object> rects(int[] tuples) throws Throwable {
        var result=new ArrayList<Object>();
        for(int n=0;n<tuples.length;n+=4)if(tuples[n+2]>0&&tuples[n+3]>0)
            result.add(rect.invoke(tuples[n],tuples[n+1],tuples[n+2],tuples[n+3]));
        return result;
    }
    boolean panelGlass(GuiGraphics g,int width,int height,int[] screenRects) throws Throwable {
        if(width<1||height<1||screenRects.length==0||screenRects.length%4!=0)return false;
        var shapes=rects(screenRects);if(shapes.isEmpty())return false;
        if(sceneGlass==null)sceneGlass=paneCtor.invoke();
        paneDraw.invoke(sceneGlass,g,shapes,width,height,paneStyle);
        return true;
    }
    EditBox inputField(Font font,int x,int y,int w,int h,Component label,int capGui) throws Throwable {
        if(!ShopInputFieldPolicy.canConstruct(w,h,capGui))return null;
        return (EditBox)textFieldCtor.invoke(font,rect.invoke(x,y,w,h),label,(Supplier<Object>)()->theme,capGui);
    }
    boolean tooltip(GuiGraphics g,Font font,List<Component> values,int mx,int my,int w,int h) throws Throwable {
        return (boolean)tooltip.invoke(g,font,values,mx,my,w,h);
    }
    boolean sectionHeader(GuiGraphics g,Component label,int x,int y,int w,int h,double localScale,int[] controls) throws Throwable {
        double effective=Minecraft.getInstance().getWindow().getGuiScale()*localScale;
        if(w<1||h<1||!Double.isFinite(effective)||effective<1||controls.length%4!=0)return false;
        fontPx();if(heading==null)heading=headCtor.invoke();
        Optional<?> plan=(Optional<?>)headMeasure.invoke(heading,rect.invoke(x,y,w,h),rects(controls),label,scaleCtor.invoke(effective),headStyle);
        return plan.isPresent()&&(boolean)headPaint.invoke(heading,g,plan.get(),theme);
    }
    boolean panelHeader(GuiGraphics g,Component label,int x,int y,int w,int h,double localScale,int[] controls) throws Throwable {
        double effective=Minecraft.getInstance().getWindow().getGuiScale()*localScale;
        if(w<1||h<1||!Double.isFinite(effective)||effective<1||controls.length%4!=0)return false;
        fontPx();if(heading==null)heading=headCtor.invoke();
        boolean authored=styled(label);
        Optional<?> plan=(Optional<?>)(authored?headMeasureBelowStyled:headMeasureBelow).invoke(heading,rect.invoke(x,y,w,h),rects(controls),label,scaleCtor.invoke(effective),headStyle);
        return plan.isPresent()&&(authored?(boolean)headPaintBelowStyled.invoke(heading,g,plan.get(),label,theme):(boolean)headPaintBelow.invoke(heading,g,plan.get(),theme));
    }
    private static boolean styled(Component label){
        if(!label.getStyle().isEmpty())return true;
        for(Component child:label.getSiblings())if(styled(child))return true;
        return false;
    }
    int metric(String role,int fallback) throws Throwable{return metric(role,fallback,1);}
    int metric(String role,int fallback,double localScale) throws Throwable{
        int index=switch(role){case "heading"->0;case "body"->1;case "description"->2;case "button"->3;case "small"->4;
            case "readout"->5;case "lineHeight"->6;case "controlHeight"->7;case "controlMinHeight"->8;default->-1;};
        if(index>=0){int[] p=projectedFont(localScale);return p.length==9?p[index]:fallback;}
        Integer px=pixels.get(role);return px==null?fallback:ShopUi.space(px,localScale,1);
    }
    int ink(String role,int fallback){return inks.getOrDefault(role,fallback);}
    private Object typography() throws Throwable {if(font==null)font=fontCtor.invoke();return font;}
    void closeScreen() throws Throwable {
        Object f=font,p=sceneGlass,h=heading;font=null;sceneGlass=null;heading=null;
        formalStyles.clear();
        try {if(f!=null)close.invoke(f);}
        finally {try{if(p!=null)paneClose.invoke(p);}finally{if(h!=null)headClose.invoke(h);}}
    }
    boolean text(GuiGraphics g,Component label,int x,int y,int w,int h,String role,boolean center,int argb) throws Throwable {
        return text(g,label,x,y,w,h,role,center,argb,1);
    }
    boolean text(GuiGraphics g,Component label,int x,int y,int w,int h,String role,boolean center,int argb,double localScale) throws Throwable {
        if(w<1||h<1||label==null||label.getString().isBlank())return true;
        boolean right=role.endsWith("_right");
        if(right)role=role.substring(0,role.length()-6);
        boolean prose="description".equals(role);
        int cap=Math.min(h,roleCap(role,localScale));
        int color=(argb&0xff000000)==0?argb|0xff000000:argb;
        if(prose){
            int line=Math.max(cap,metric("lineHeight",cap+1,localScale));
            int maxLines=Math.max(1,(h-cap)/line+1);
            List<FormattedCharSequence> rows=wrap(label,w,role,localScale);
            for(int i=0;i<Math.min(rows.size(),maxLines);i++)
                styledLine.invoke(typography(),g,rows.get(i),x,y+(maxLines==1?(h-cap)/2:i*line),cap,w,color);
        }else styledDraw.invoke(typography(),g,label,x,y+(h-cap)/2,cap,w,color,center,right);
        return true;
    }
    int roleCap(String role,double localScale) throws Throwable{
        if(role.endsWith("_right"))role=role.substring(0,role.length()-6);
        String resolved=switch(role){case "heading","description","readout","small","button"->role;default->"body";};
        return metric(resolved,8,localScale);
    }
    int measureText(Component label,int maxWidth,String role,double localScale) throws Throwable {
        return (int)styledMeasure.invoke(typography(),label,roleCap(role,localScale),maxWidth);
    }
    @SuppressWarnings("unchecked")
    List<FormattedCharSequence> wrap(Component label,int maxWidth,String role,double localScale) throws Throwable {
        return (List<FormattedCharSequence>) styledRows.invoke(typography(),label,roleCap(role,localScale),maxWidth);
    }
    boolean wrappedLine(GuiGraphics g,FormattedCharSequence line,int x,int y,int w,int h,String role,int argb,double localScale) throws Throwable {
        if(w<1||h<1||line==null)return true;
        int cap=Math.min(h,roleCap(role,localScale));
        styledLine.invoke(typography(),g,line,x,y+(h-cap)/2,cap,w,(argb&0xff000000)==0?argb|0xff000000:argb);
        return true;
    }
    int[] scrollTabs(int x,int y,int w,int h,int[] widths,int gap,int arrows,int offset) throws Throwable{
        return (int[])scrollTabs.invoke(x,y,w,h,widths,gap,arrows,offset);
    }
    int[] expandSearch(int x,int y,int w,int h,int iconW,int preferredW,int minW,int gap,double progress) throws Throwable {
        return (int[])expandSearch.invoke(x,y,w,h,iconW,preferredW,minW,gap,progress);
    }
    double searchProgress(double progress,boolean expanded,double seconds) throws Throwable {
        return (double)searchProgress.invoke(progress,expanded,seconds);
    }
    int[] quantityGroup(int x,int y,int w,int h,int sliderH,int gap,int stepW,int minValueW,int minEdgeW,int preferredEdgeW) throws Throwable{
        return (int[])quantityGroup.invoke(x,y,w,h,sliderH,gap,stepW,minValueW,minEdgeW,preferredEdgeW);
    }
    private Object effectiveScale(double local) throws Throwable {
        return scaleCtor.invoke(Math.max(1,Minecraft.getInstance().getWindow().getGuiScale()*local));
    }
    int readoutWidth(Component label,Component value,Component unit,boolean unitBefore,int height,double local) throws Throwable {
        return (int)readoutMeasure.invoke(label,value,unit,unitBefore,height,effectiveScale(local),typography(),theme);
    }
    boolean readout(GuiGraphics g,int x,int y,int w,int h,Component label,Component value,Component unit,boolean unitBefore,double local) throws Throwable {
        return (boolean)readoutDraw.invoke(g,rect.invoke(x,y,w,h),label,value,unit,unitBefore,effectiveScale(local),typography(),theme);
    }
    boolean draw(GuiGraphics g,String role,int x,int y,int w,int h,int flags) throws Throwable {
        if(w<=0||h<=0)return true;
        Object r=rect.invoke(x,y,w,h);
        boolean hot=(flags&ShopUi.HOVER)!=0,on=(flags&ShopUi.SELECTED)!=0,active=(flags&(ShopUi.DISABLED|ShopUi.LOCKED))==0,
            focus=(flags&ShopUi.FOCUSED)!=0,pressed=(flags&ShopUi.PRESSED)!=0;
        double scale=Minecraft.getInstance().getWindow().getGuiScale();
        switch(role){
            case "panel" -> panel.invoke(g,r,field,theme,null,false);
            case "modal" -> popup.invoke(g,r,theme);
            case "backdrop" -> backdrop.invoke(g,w,h);
            case "button","tab" -> button.invoke(g,r,theme,active,hot,pressed||on,focus);
            case "listRow" -> {
                double actualScale=Math.max(1,scale*Math.abs(g.pose().last().pose().m00()));
                listRow.invoke(g,r,Component.empty(),(flags&ShopUi.ROW_ALTERNATE)!=0?1:0,on,hot&&active,
                    (flags&ShopUi.CONFLICT)!=0,scaleCtor.invoke(actualScale),typography(),theme);
            }
            case "input" -> input.invoke(g,r,theme,focus,active);
            case "slot" -> {tile.invoke(g,r,theme); if(hot&&active)g.fill(x,y,x+w,y+h,ink("hover",0));if(on||focus)outline.invoke(g,r,ink("accent",-1));if(!active)frame.invoke(g,r,ink("muted",-1));}
            case "checkbox" -> {input.invoke(g,r,theme,hot||focus,active); if(on)text(g,Component.literal("✓"),x,y,w,h,"body",true,ink(active?"accent":"muted",-1));}
            case "selection" -> outline.invoke(g,r,ink("accent",-1));
            case "divider_h","divider_v" -> divider.invoke(g,r,role.equals("divider_h")?vertical:horizontal,theme,scale,false,false,false);
            case "track","track_h" -> rail.invoke(g,r,theme,scale,role.endsWith("_h")?horizontal:vertical);
            case "thumb","thumb_h" -> thumb.invoke(g,r,r,theme,scale,hot,pressed,role.endsWith("_h")?horizontal:vertical);
            default -> {
                if(!role.startsWith("icon:"))return false;
                String id=role.substring(5).toLowerCase(Locale.ROOT);
                Object shape=glyphs.get(id);
                if(shape!=null){glyph.invoke(g,pack,shape,r,ink(!active?"muted":hot||on?"accent":"text",-1));}
                else {String label=switch(id){case "close"->"×";case "add","plus"->"+";case "minus"->"−";default->null;};
                    if(label==null)return false;
                    return text(g,Component.literal(label),x,y,w,h,"body",true,ink(hot||on?"accent":"text",-1));}
            }
        }return true;
    }
}
