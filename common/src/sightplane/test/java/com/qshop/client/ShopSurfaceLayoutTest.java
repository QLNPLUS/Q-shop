package com.qshop.client;

public final class ShopSurfaceLayoutTest {
    private static int rounded(int physical,int scale){return Math.max(1,Math.round((float)physical/scale));}
    public static void main(String[] args){
        final int[][] sizes={{1600,1000},{1280,720},{1920,1080}};
        for(int[] size:sizes)for(int scale=1;scale<=4;scale++){
            int vw=(size[0]+scale-1)/scale,vh=(size[1]+scale-1)/scale;
            int gap=rounded(28,scale),peer=rounded(6,scale),pad=ShopSurfaceLayout.headerInset(rounded(12,scale));
            int pw=280,tw=46,ph=200,top=(vh-ph)/2;
            int px=ShopSurfaceLayout.panelX(vw,tw,pw,gap),tx=ShopSurfaceLayout.tabX(px,tw,gap);
            int right=ShopSurfaceLayout.headerX(px,pw,pad,peer,0),hy=ShopSurfaceLayout.headerY(top,pad);
            check(px-(tx+tw)==gap,"gutter");
            check(px+pw-right-16==pad && hy-top==pad,"equal top/right insets");
            for(int i=1;i<=3;i++){
                int x=ShopSurfaceLayout.headerX(px,pw,pad,peer,i),next=ShopSurfaceLayout.headerX(px,pw,pad,peer,i-1);
                check(next-(x+16)==peer,"peer gap and distinct hits");
            }
            int gy=ShopSurfaceLayout.gridTop(top,pad,peer),rows=ShopSurfaceLayout.rows(top,ph,pad,peer,41,40);
            check(gy>=hy+16+peer,"no grid overlap");
            check(gy+(rows-1)*41+40<=top+ph-pad,"visible rows within layout");
            int chartX=tx+4,tradeX=ShopSurfaceLayout.tradeX(chartX,124,gap);
            check(tradeX-(chartX+124)==gap,"chart/confirm gutter");
            if(size[0]==1600&&size[1]==1000&&scale==3){
                check(vw==534&&vh==334,"fixture GUI3 viewport");
                check(px==154&&tx==99&&gap==9&&peer==2&&hy==71,"GUI3 recorded geometry");
                check(right==414&&ShopSurfaceLayout.headerX(px,pw,pad,peer,1)==396,"search/close");
                System.out.printf("GUI3 fixture: panel %d, sidebar %d, search %d, close %d, y=%d, width=16, gap=%d, inset=%d, gutter=%d%n",px,tx,396,right,hy,peer,pad,gap);
            }
        }
        System.out.println("12 layout cases passed");
        fragmentProperties();
        workspaceProperties();
        adminMastheadProperties();
        System.out.println("Modal occlusion: explicit fixtures, 3000 random cases and framebuffer zoom/rounding cases passed");

    }
    private static ShopSurfaceLayout.Clip clip(int x,int y,int w,int h){return ShopSurfaceLayout.Clip.box(x,y,w,h);}
    private static void partition(ShopSurfaceLayout.Clip source,ShopSurfaceLayout.Clip... excludes){
        verifyPartition(source,ShopSurfaceLayout.visibleFragments(source,excludes),excludes);
    }
    private static void verifyPartition(ShopSurfaceLayout.Clip source,java.util.List<ShopSurfaceLayout.Clip> pieces,
                                        ShopSurfaceLayout.Clip... excludes){
        long expected=0,actual=0;
        for(var piece:pieces) {
            check(!piece.empty(),"no empty fragments");
            check(piece.x0()>=source.x0()&&piece.y0()>=source.y0()&&piece.x1()<=source.x1()&&piece.y1()<=source.y1(),"within source");
            actual+=(long)(piece.x1()-piece.x0())*(piece.y1()-piece.y0());
        }
        for(int y=source.y0();y<source.y1();y++)for(int x=source.x0();x<source.x1();x++){
            boolean covered=false;
            for(var omit:excludes)if(omit.contains(x,y)){covered=true;break;}
            int owners=0;
            for(var piece:pieces)if(piece.contains(x,y))owners++;
            check(owners==(covered?0:1),"exact ownership: covered=0, exposed=1");
            if(!covered)expected++;
        }
        check(expected==actual,"sum of areas equals exact exposed pixel count");
    }
    private static void fragmentProperties(){
        var background=clip(10,20,30,40);
        partition(background); // no modal
        partition(background,clip(100,200,1,1)); // no intersection
        partition(background,background); // complete coverage
        partition(background,clip(0,0,80,90)); // larger modal completely covers source
        partition(background,clip(20,30,4,10)); // island => 4 strips
        partition(background,clip(0,10,20,20),clip(30,40,20,30)); // two corner intersections
        partition(background,clip(15,30,10,20),clip(22,32,13,20)); // overlapping covers
        partition(background,clip(20,20,0,10)); // zero width
        partition(clip(10,10,0,0),background); // empty source
        var random=new java.util.Random(1228);
        for(int i=0;i<3000;i++){
            var src=clip(random.nextInt(11)-5,random.nextInt(11)-5,random.nextInt(24),random.nextInt(24));
            var c1=clip(random.nextInt(45)-20,random.nextInt(45)-20,random.nextInt(28),random.nextInt(28));
            var c2=clip(random.nextInt(45)-20,random.nextInt(45)-20,random.nextInt(28),random.nextInt(28));
            partition(src,c1,c2);
            partition(src,c2,c1); // independent of chart/trade subtraction order
        }
        // Centered local zoom + Minecraft GUI scaling; validate the actual
        // framebuffer rectangles, not only integer coordinates on the UI plane.
        for(int scale=1;scale<=4;scale++)for(double zoom:new double[]{.625,.83,1.0,1.125,1.73}){
            var src=ShopSurfaceLayout.rasterize(clip(70,60,24,20),213,147,zoom,scale);
            var trade=ShopSurfaceLayout.rasterize(clip(76,64,25,10),213,147,zoom,scale);
            var chart=ShopSurfaceLayout.rasterize(clip(66,68,10,18),213,147,zoom,scale);
            check(trade.x0()==chart.x1(),"equal rasterized adjacent edges");
            partition(src,trade,chart);
        }
        // Actual 1280x960 GUI3 double-popup screenshot geometry. Treat each
        // layer as an independent paint node; no ordinary pane, header, tab
        // list, search/controls, balance or grid can reveal ink within covers.
        // Other nodes may layer normally outside covers (e.g. panel beneath title).
        for(int scale=1;scale<=4;scale++)for(double zoom:new double[]{.625,.83,1.0,1.125,1.73}){
            int fw=1280,fh=960,vw=(fw+scale-1)/scale,vh=(fh+scale-1)/scale;
            int px=101,top=60,tx=46;
            var chart=clip(47,73,124,174);
            var trade=clip(180,73,200,174);
            var shared=new ShopSurfaceLayout.Occlusion(vw,vh,fw,fh,zoom,scale,chart,trade);
            var chartPixels=shared.pixels(chart);var tradePixels=shared.pixels(trade);
            var layers=new ShopSurfaceLayout.Clip[]{
                    clip(px,top,280,200),clip(tx,top,46,200), // both panes + scrim
                    clip(px+4,top+4,240,16),clip(tx,top,46,38), // titles and shop logo
                    clip(tx+3,top+38,40,139),clip(tx+39,top+38,5,139), // tabs and rail
                    clip(tx,top+187,46,13), // balance readout
                    clip(px+12,top+22,256,164),clip(px+267,top+22,5,164), // grid and rail
                    clip(px+4,top+5,240,14),clip(px+242,top+4,16,16),clip(px+260,top+4,16,16),
                    clip(-10,-5,20,20),clip(vw-3,vh-4,20,20) // screen edges
            };
            for(var layer:layers)verifyPartition(shared.pixels(layer),shared.exposed(layer),chartPixels,tradePixels);
            if(scale==3&&zoom==1.0){
                // The chart overdraw crop from the real Forge report must not
                // own any old tab glyph pixels with the committed exclusions.
                var tab=layers[4];
                for(var visible:shared.exposed(tab))for(int y=320;y<=338;y++)for(int x=173;x<=247;x++)
                    check(!visible.contains(x,y),"suppressed QA tab glyph crop");
            }
        }
    }
    private static void workspaceProperties(){
        int cases=0,zoomCases=0;
        for(int[] fs:new int[][]{{1920,1080},{1600,1000},{1280,960},{800,1200}})for(int scale=1;scale<=4;scale++){
            int vw=(fs[0]+scale-1)/scale,vh=(fs[1]+scale-1)/scale;
            double fit=Math.min((fs[0]/(double)scale-16)/ShopSurfaceLayout.baseWidth(vw,vh),
                (fs[1]/(double)scale-16)/ShopSurfaceLayout.baseHeight(vw,vh));
            for(double zoom:new double[]{fit*.6,fit*.81,fit}){
                double actual=scale*zoom;
                int pad=physical(16,actual),vp=physical(12,actual),peer=physical(6,actual),pane=physical(28,actual);
                var w=ShopSurfaceLayout.Store.create(vw,vh,pad,vp,peer,physical(18,actual),pane,physical(20,actual),physical(1,actual),(int)Math.ceil((27.0+scale)/actual));
                boolean compact=fs[0]<fs[1];
                check(w.compact()==compact,"A wide/B stacked");
                check(w.pad()==pad&&w.verticalPad()==vp&&w.gap()==peer&&w.gutter()==pane,"normal desktop target spacing, no compact fallback: "+java.util.Arrays.toString(fs)+" GUI"+scale+" zoom="+zoom+" requested "+pad+"/"+peer+"/"+pane+" actual "+w);
                check(w.listFrame().intersection(w.detailFrame()).empty(),"detail/list are independent");
                check(w.ledgerFrame().intersection(w.detailFrame()).empty()&&w.ledgerFrame().intersection(w.listFrame()).empty(),"fixed ledger outside panes");
                for(var frame:new ShopSurfaceLayout.Clip[]{w.headerFrame(),w.listFrame(),w.detailFrame(),w.ledgerFrame()}){
                    var inner=w.inside(frame);
                    check(inner.x0()-frame.x0()==pad&&frame.x1()-inner.x1()==pad
                            &&inner.y0()-frame.y0()==vp&&frame.y1()-inner.y1()==vp,"four equal physical padding targets");
                }
                check(w.listFrame().y0()-w.headerFrame().y1()==pane&&w.ledgerFrame().y0()-w.detailFrame().y1()==pane,"vertical pane gutters");
                check((compact?w.detailFrame().y0()-w.listFrame().y1():w.detailFrame().x0()-w.listFrame().x1())==pane,"independent whole-pane gutter");
                for(var band:new ShopSurfaceLayout.Clip[]{w.headerBand(),w.listHeader(),w.detailHeader()}){
                    check((band.y1()-band.y0())*actual>=20+6+1,"real minimum below-title band");
                    // Rule's X0/X1 share the full content width; the native
                    // shared UiSectionHeader below plan paints exactly 1 pixel
                    // at yBottomPx-1, independent of trailing controls.
                    var physical=ShopSurfaceLayout.rasterize(band,vw,vh,zoom,scale);
                    check(physical.y1()-physical.y0()>=27,"native physical title band");
                    check(physical.x1()-physical.x0()>0,"full content width rule");
                }
                check(w.tabsY()-w.headerBand().y1()==peer&&w.columnsY()-w.listHeader().y1()==peer
                    &&w.detailTabY()-w.detailHeader().y1()==peer,"title-to-content peer spacing");
                check(w.headerBand().x0()==w.contentX()&&w.headerBand().x1()==w.contentRight()
                    &&w.listHeader().x0()==w.list().x0()&&w.listHeader().x1()==w.list().x1()
                    &&w.detailHeader().x0()==w.detail().x0()&&w.detailHeader().x1()==w.detail().x1(),"full lower line aligned to each content rect");
                check(w.gridY()+w.gridH()<=w.list().y1(),"whole-row list viewport");
                check(w.gridX()+w.gridW()+w.gap()<=w.gridRailX()&&w.gridRailX()+4==w.list().x1(),"scroll lane inside content not padding");
                for(int i=1;i<=3;i++)check(w.controlX(i-1)-w.controlX(i)-16==w.gap(),"header controls peer gap");
                check(w.controlY()+16<=w.headerBand().y1()-w.hairline()&&w.tabLeft().x1()+peer==w.tabs().x0()&&w.tabs().x1()+peer==w.tabRight().x0(),"control never intersects lower rule");
                int[] widths={w.qtyPeer(),w.qtyStep(),w.qtyInputW(),w.qtyStep(),w.qtyPeer()};
                for(int i=0;i<4;i++)check(w.qtyX(i)+widths[i]+w.qtyGap()==w.qtyX(i+1),"quantity row peer gap");
                check(w.qtyInputW()>=44&&w.qtyX(4)+w.qtyPeer()==w.detailInnerX()+w.detailInnerW(),"quantity full real input width");
                check(w.qtyRowY()+w.qtyH()+peer==w.sliderY()&&w.sliderY()+w.sliderH()+peer==w.confirmY(),"quantity/slider/confirm separate");
                check(w.confirmY()+18==w.detail().y1(),"confirm bottom uses exact panel content inset");
                var pay=w.assetSide(true);var get=w.assetSide(false);
                check(pay.x0()==w.detail().x0()&&get.x1()==w.detail().x1()
                    &&get.x0()-pay.x1()==w.assetGap()&&pay.y1()-pay.y0()>=25
                    &&pay.y1()+peer==w.limitY(),"asset columns aligned with actual full content and independent scrolling");
                var chart=w.chart();
                check(chart.x0()==w.detail().x0()&&chart.x1()==w.detail().x1()&&chart.y0()==w.detailTabY()&&chart.y1()==w.detail().y1()
                    &&w.chartPlotH()>45&&w.chartPlotY()+w.chartPlotH()+peer==w.chartStatsY()
                    &&w.chartFooterY()+22==chart.y1(),"chart matches detail content and lower status row");
                // Native rounding may quantize positions to whole GUI units;
                // physical gap tolerance at most one actual logical pixel.
                var lf=ShopSurfaceLayout.rasterize(w.listFrame(),vw,vh,zoom,scale);
                var df=ShopSurfaceLayout.rasterize(w.detailFrame(),vw,vh,zoom,scale);
                int physicalGutter=compact?df.y0()-lf.y1():df.x0()-lf.x1();
                check(Math.abs(physicalGutter-28)<=Math.ceil(actual)+1,"physical gutter target");
                for(float scroll:new float[]{0f,.25f,30.75f,w.tabMax(24,true)}){
                    for(int i=0;i<24;i++){
                        int x=Math.max(w.tabX(i,scroll),w.tabs().x0()),end=Math.min(w.tabX(i,scroll)+w.tabW(),w.tabs().x1());
                        if(x<end){
                            check(w.tabAt(x,w.tabsY()+2,scroll,24)==i,"rendered first visible tab hit");
                            check(w.tabAt(end-1,w.tabsY()+2,scroll,24)==i,"rendered last visible tab hit");
                        }
                    }
                }
                zoomCases++;
            }
            cases++;
        }
        System.out.println("Formal panel content geometry: "+zoomCases+" native+local zoom cases");
        for(int cap:new int[]{0,1,2,3,99,10000,Integer.MAX_VALUE}){
            for(long quantity:new long[]{Long.MIN_VALUE,-1,0,1,2,20,10000,Integer.MAX_VALUE,Long.MAX_VALUE}){
                int bounded=ShopSurfaceLayout.boundedUnits(quantity,cap);
                check(ShopSurfaceLayout.sliderUnits(ShopSurfaceLayout.sliderFraction(bounded,cap),cap)==bounded,
                        "integer slider round-trip including empty range and huge counts");
            }
            check(ShopSurfaceLayout.sliderUnits(0,cap)==(cap>0?1:0)&&ShopSurfaceLayout.sliderUnits(1,cap)==cap,"real endpoints");
        }
        // Same centered local scale as the render/input path; frost rectangles
        // are mapped back to native screen coordinates before library sampling.
        for(int[] fs:new int[][]{{534,334},{320,240},{300,500},{427,320}}){
            var w=ShopSurfaceLayout.Store.create(fs[0],fs[1],4,2,6);
            double zoom=Math.min((fs[0]-16.0)/w.width(),(fs[1]-16.0)/w.height());
            int[] logical=new int[16];int idx=0;
            for(var rect:new ShopSurfaceLayout.Clip[]{w.headerFrame(),w.listFrame(),w.detailFrame(),w.ledgerFrame()}){
                logical[idx++]=rect.x0();logical[idx++]=rect.y0();logical[idx++]=rect.x1()-rect.x0();logical[idx++]=rect.y1()-rect.y0();
            }
            int[] nativeRects=ShopSurfaceLayout.screenRects(fs[0],fs[1],zoom,logical);
            check(nativeRects.length==16,"four actual backdrop rectangles");
            var rects=new java.util.ArrayList<ShopSurfaceLayout.Clip>();
            for(int i=0;i<nativeRects.length;i+=4){
                var r=clip(nativeRects[i],nativeRects[i+1],nativeRects[i+2],nativeRects[i+3]);
                check(r.x0()>=0&&r.y0()>=0&&r.x1()<=fs[0]&&r.y1()<=fs[1],"actual glass within screen");
                for(var old:rects)check(r.intersection(old).empty(),"actual independent translucent surfaces don't overlap/double tint");
                rects.add(r);
            }
        }
        System.out.println("Workspace geometry: "+cases+" wide/compact GUI cases, real glass screen mapping, native quantity endpoints and integer round trips passed");
    }
    private static void adminMastheadProperties(){
        int cases=0,full=0,compact=0;
        // Formal screens use real owner geometry, not a new arbitrary row:
        // editor with top-only extension; info/tab actual first input; picker
        // actual mode and close; NBT actual count, mode and read-only icon.
        for(int[] fs:new int[][]{{1920,1080},{1600,1000},{1280,960},{800,1200}})for(int gui=1;gui<=4;gui++){
            int vw=(fs[0]+gui-1)/gui,vh=(fs[1]+gui-1)/gui;
            int[][] forms={{280,340,12,28},{312,170,12,37},{312,248,12,27},{310,290,12,27},{366,286,8,24}};
            for(int type=0;type<forms.length;type++)for(double zoomRatio:new double[]{.6,.81,1}){
                int width=forms[type][0],height=forms[type][1],inset=forms[type][2],first=forms[type][3];
                int left=(vw-width)/2,top=(vh-height)/2;
                double scale=zoomRatio*Math.min((fs[0]/(double)gui-16)/width,(fs[1]/(double)gui-16)/height);
                double activeScale=scale*gui;
                int gap=physical(6,activeScale),pad=physical(12,activeScale),min=(int)Math.ceil((27.0+gui)/activeScale);
                // Item picker: only actual title buttons moved; real search still
                // x+12 and y+27; NBT: real count box/input and toolbar intact.
                int[] trail=switch(type){
                    case 3->new int[]{left+width-28-88-gap,top+6,88,14,left+width-28,top+6,16,16};
                    case 4->new int[]{left+190,top+7,44,12,left+width-8-82,top+5,82,14,left+158,top+6,28,12,left+158-gap-16,top+4,16,16};
                    default->new int[0];};
                var band=ShopSurfaceLayout.adminMasthead(left,top,width,inset,top+first,pad,gap,min,trail);
                check(band.x0()==left+inset&&band.x1()==left+width-inset,"formal title uses real content left/right anchors");
                check(band.y0()>top&&band.y1()<top+first,"title rule inside frame, separated from real body");
                for(int i=0;i<trail.length;i+=4){
                    check(trail[i]+trail[i+2]<=left+width-inset,"header controls fit true right content");
                    check(trail[i+1]+trail[i+3]<=band.y1()-1,"shared header rule does not overlap any toolbar hit rect");
                }
                var actual=ShopSurfaceLayout.rasterize(band,vw,vh,scale,gui);
                var actualFrame=ShopSurfaceLayout.rasterize(clip(left,top,width,height),vw,vh,scale,gui);
                check(actualFrame.x0()>=0&&actualFrame.y0()>=0&&actualFrame.x1()<=fs[0]+gui&&actualFrame.y1()<=fs[1]+gui,"actual formal frame fits viewport zoom");
                check(actual.x0()>=actualFrame.x0()&&actual.x1()<=actualFrame.x1(),"title actual frame alignment");
                if(actual.y1()-actual.y0()>=27)full++;else compact++;
                cases++;
            }
        }
        check(full>=220,"normal physical viewports use formal header; tiny remainder has nonoverlap fallback");
        System.out.printf("Administrative formal title: %d view/zoom cases (%d full formal bands, %d small safe fallback), existing toolbar/body anchors preserved%n",cases,full,compact);
    }
    private static int physical(int px,double scale){return Math.max(1,(int)Math.round(px/scale));}
    private static void check(boolean pass,String label){if(!pass)throw new AssertionError(label);}
}
