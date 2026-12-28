package com.qshop.client.presentation;

import dev.sightplane.ui.UiDensity;
import dev.sightplane.ui.UiFontScale;
import dev.sightplane.ui.UiFormalHeader;
import dev.sightplane.ui.UiGeometry.Rect;
import dev.sightplane.ui.UiScale;
import dev.sightplane.ui.UiSectionHeader;
import dev.sightplane.ui.UiSpacing;
import java.lang.invoke.MethodHandles;
import java.util.List;

/** Runs against the actual matching optional-library JAR, never bundles it. */
public final class FormalHeaderStyleCacheCheck {
    private static int checks;
    private static void require(boolean yes,String message){
        checks++;if(!yes)throw new AssertionError(message);
    }
    public static void main(String[] args) throws Throwable{
        var lookup=MethodHandles.publicLookup();
        var cache=new FormalHeaderStyleCache(lookup.unreflect(UiDensity.class.getMethod("spacing")),
            lookup.unreflect(UiSectionHeader.Style.class.getMethod("forRole",UiSectionHeader.Role.class,UiSpacing.class,UiFontScale.class)),UiSectionHeader.Role.SECTION);
        UiSectionHeader.Style[][] saved=new UiSectionHeader.Style[3][3];
        double[] scales={.75,1,1.5};
        for(int i=0;i<scales.length;i++){
            var font=new UiFontScale(scales[i]);
            for(UiDensity density:UiDensity.values()){
                int d=density.ordinal();
                var style=(UiSectionHeader.Style)cache.style(density,font);saved[i][d]=style;
                require(style.equals(UiSectionHeader.Style.forRole(UiSectionHeader.Role.SECTION,density.spacing(),font)),"real chosen style");
                require(style.markerGapPx()==density.spacing().controlRowGapPx(),"real chosen peer gap");
                require(style.textCapPx()==font.headingPx(),"physical cap from captured font");
                require(cache.style(density,new UiFontScale(scales[i]))==style,"same captured profile+font reuses style");
                if(i>0)require(saved[i-1][d]!=style,"identical density rebuilt after font preference changes");
                for(int nativeGui=1;nativeGui<=4;nativeGui++){
                    int[] metrics=UiFormalHeader.bandForTransform(nativeGui,1,new int[]{16},density.insetPx(),font.tokensPx());
                    require(metrics.length==3,"valid formal band");
                    Rect band=new Rect(10,20,400,metrics[0]),row=new Rect(10,20,400,metrics[1]);
                    int peer=(int)Math.ceil(style.markerGapPx()/(double)nativeGui);
                    int[] trailing=UiFormalHeader.trailingRects(new int[]{10,20,400,metrics[0]},metrics[1],peer,new int[]{40},new int[]{16});
                    require(trailing.length==4,"real trailing rect");
                    var control=new Rect(trailing[0],trailing[1],trailing[2],trailing[3]);
                    var plan=UiFormalHeader.measure(band,row,List.of(control),"Title",new UiScale(nativeGui,font),style,density,
                        (value,cap)->Math.max(1,value.length()*cap/2),1).orElseThrow();
                    require(plan.caption().x()-plan.marker().right()==density.spacing().controlRowGapPx(),"exact physical marker-to-caption peer gap");
                    require(plan.actualControls().get(0).x()-plan.caption().right()>=style.markerGapPx(),"trailing controls respect same density");
                    require(plan.rule().y()-plan.row().bottom()>=UiFormalHeader.dividerGapPx(density),"same density's lower-rule clearance");
                }
            }
            require(cache.style(UiDensity.COMPACT,font)==saved[i][UiDensity.COMPACT.ordinal()],"density switch preserves per-profile cached style");
            require(cache.style(UiDensity.COMFORTABLE,font)!=cache.style(UiDensity.DEFAULT,font),"real comfortable style independent");
            require(((UiSectionHeader.Style)cache.style(UiDensity.COMFORTABLE,font)).markerGapPx()==8,"comfortable is genuinely eight physical pixels");
        }
        var font=new UiFontScale(1.5);
        Object previous=cache.style(UiDensity.DEFAULT,font);cache.clear();
        require(cache.style(UiDensity.DEFAULT,font)!=previous,"resource lifecycle invalidates style cache");
        require(cache.style(UiDensity.DEFAULT,font).equals(previous),"same preference still measures same physical style");
        System.out.println("FormalHeaderStyleCache: "+checks+" assertions, exact library profile/typography/marker/control/rule and invalidation PASS");
    }
}
