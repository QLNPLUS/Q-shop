package com.qshop.client;

/** Geometry shared by actual rendering/widget placement and a loader-free regression. */
final class ShopSurfaceLayout {
    private ShopSurfaceLayout() {}
    static int panelX(int viewportWidth,int tabWidth,int panelWidth,int gap){
        return (viewportWidth-(tabWidth+gap+panelWidth))/2+tabWidth+gap;
    }
    static int tabX(int panelX,int tabWidth,int gap){return panelX-tabWidth-gap;}
    static int headerInset(int preferred){
        // Match compact 16-unit QShop icon targets with room for four slot rows;
        // native slot dimensions cannot be arbitrarily reduced just to meet pixel padding.
        return Math.max(2,Math.min(preferred,6));
    }
    static int headerX(int panelX,int panelWidth,int inset,int gap,int ordinal){
        return panelX+panelWidth-inset-16-ordinal*(16+gap);
    }
    static int headerY(int panelY,int inset){return panelY+inset;}
    static int gridTop(int panelY,int inset,int gap){return panelY+inset+16+gap;}
    static int rows(int panelY,int panelHeight,int inset,int gap,int pitch,int cardHeight){
        int available=panelY+panelHeight-inset-gridTop(panelY,inset,gap);
        return Math.max(1, Math.min(4,1+Math.floorDiv(available-cardHeight,pitch)));
    }
    static int tradeX(int chartX,int chartWidth,int gap){return chartX+chartWidth+gap;}

    /** Half-open coordinates. Every fragment owns a disjoint set of pixels. */
    record Clip(int x0,int y0,int x1,int y1) {
        static Clip box(int x,int y,int w,int h){return new Clip(x,y,x+w,y+h);}
        boolean empty(){return x0>=x1||y0>=y1;}
        boolean contains(int x,int y){return x>=x0&&x<x1&&y>=y0&&y<y1;}
        Clip intersection(Clip other){
            return new Clip(Math.max(x0,other.x0),Math.max(y0,other.y0),
                    Math.min(x1,other.x1),Math.min(y1,other.y1));
        }
    }

    /** Subtract the UNION of zero, one or several real modal bounds. No overlapping
     * fragments: top/bottom span the whole source width, side strips only the middle. */
    static java.util.List<Clip> visibleFragments(Clip source,Clip... covered){
        if(source.empty())return java.util.List.of();
        java.util.List<Clip> result=java.util.List.of(source);
        for(Clip cover:covered){
            var next=new java.util.ArrayList<Clip>();
            for(Clip r:result){
                Clip o=r.intersection(cover);
                if(o.empty()){next.add(r);continue;}
                add(next,new Clip(r.x0,r.y0,r.x1,o.y0));
                add(next,new Clip(r.x0,o.y1,r.x1,r.y1));
                add(next,new Clip(r.x0,o.y0,o.x0,o.y1));
                add(next,new Clip(o.x1,o.y0,r.x1,o.y1));
            }
            result=next;
        }
        return java.util.List.copyOf(result);
    }
    private static void add(java.util.List<Clip> into,Clip r){if(!r.empty())into.add(r);}

    /** Shared framebuffer edge rounding; do not floor the left and independently
     * ceil a width, since fractional local zoom would double-own boundary pixels. */
    static Clip rasterize(Clip r,int viewportW,int viewportH,double localScale,double guiScale){
        return new Clip(edge(r.x0,viewportW,localScale,guiScale),edge(r.y0,viewportH,localScale,guiScale),
                        edge(r.x1,viewportW,localScale,guiScale),edge(r.y1,viewportH,localScale,guiScale));
    }
    private static int edge(int coordinate,int viewport,double localScale,double guiScale){
        double center=viewport/2.0;
        return (int)Math.round((center+(coordinate-center)*localScale)*guiScale);
    }

    /** One committed transform and occluder set for the entire behind-modal
     * layer. Each independent draw node shares these physical boundaries.
     * Local child clips cannot overwrite the outer modal exclusion. */
    static final class Occlusion {
        private final int width,height;
        private final double localScale,guiScale;
        private final Clip framebuffer;
        private final Clip[] covers;
        Occlusion(int width,int height,int frameWidth,int frameHeight,double localScale,double guiScale,Clip... logicalCovers){
            this.width=width;this.height=height;this.localScale=localScale;this.guiScale=guiScale;
            this.framebuffer=Clip.box(0,0,frameWidth,frameHeight);
            this.covers=new Clip[logicalCovers.length];
            for(int i=0;i<covers.length;i++)covers[i]=pixels(logicalCovers[i]);
        }
        Clip pixels(Clip logical){return rasterize(logical,width,height,localScale,guiScale).intersection(framebuffer);}
        java.util.List<Clip> exposed(Clip logical){return visibleFragments(pixels(logical),covers);}
    }


    static final int WIDE_WIDTH=500,WIDE_HEIGHT=420,COMPACT_WIDTH=318,COMPACT_HEIGHT=640;
    static boolean compact(int vw,int vh){return (long)vw*10<(long)vh*12;}
    static int baseWidth(int vw,int vh){return compact(vw,vh)?COMPACT_WIDTH:WIDE_WIDTH;}
    static int baseHeight(int vw,int vh){return compact(vw,vh)?COMPACT_HEIGHT:WIDE_HEIGHT;}

    /** Outer frames and their one resolved content rectangle. Spacing tokens
     * have already been converted at the effective native*local scale. */
    record Store(int x,int y,int width,int height,int pad,int verticalPad,int gap,int section,int gutter,int heading,int hairline,int minimumBand,boolean compact){
        int right(){return x+width;} int bottom(){return y+height;}
        int contentX(){return x+pad;} int contentRight(){return right()-pad;}
        int contentW(){return contentRight()-contentX();}
        Clip inside(Clip r){return new Clip(r.x0()+pad,r.y0()+verticalPad,r.x1()-pad,r.y1()-verticalPad);}
        int titleHeight(){return Math.max(16,heading);}
        int headingBandH(){return Math.max(minimumBand,titleHeight()+gap+hairline);}
        int headerY(){return y+verticalPad;}
        Clip headerBand(){return Clip.box(contentX(),headerY(),contentW(),headingBandH());}
        int controlY(){return headerY()+(titleHeight()-16)/2;}
        int controlX(int ordinal){return contentRight()-16-ordinal*(16+gap);}
        int toolsY(){return controlY();}
        int searchW(){return contentW();}
        int tabsY(){return headerBand().y1()+gap;}
        int tabH(){return 22;} int tabW(){return 84;} int tabPitch(){return tabW()+gap;}
        int tabArrowW(){return tabH();}
        Clip tabLeft(){return Clip.box(contentX(),tabsY(),tabArrowW(),tabH());}
        Clip tabRight(){return Clip.box(contentRight()-tabArrowW(),tabsY(),tabArrowW(),tabH());}
        Clip tabs(){return new Clip(tabLeft().x1()+gap,tabsY(),tabRight().x0()-gap,tabsY()+tabH());}
        int tabsWidth(){return tabs().x1()-tabs().x0();}
        int tabRailY(){return tabsY()+tabH()+gap;}
        int tabRailH(){return 4;}
        int tabX(int index,float scroll){return Math.round(tabs().x0()+index*tabPitch()-scroll);}
        int tabMax(int count,boolean canAdd){return Math.max(0,(count+(canAdd?1:0))*tabPitch()-gap-tabsWidth());}
        boolean withinTabs(double mx,double my){return contains(tabs(),mx,my);}
        int tabAt(double mx,double my,float scroll,int count){
            if(!withinTabs(mx,my))return -1;
            for(int i=0;i<count;i++){int px=tabX(i,scroll);if(mx>=px&&mx<px+tabW())return i;}
            return -1;
        }
        Clip headerFrame(){return new Clip(x,y,right(),tabRailY()+tabRailH()+verticalPad);}
        int bodyY(){return headerFrame().y1()+gutter;}
        Clip ledgerFrame(){return Clip.box(x,bottom()-2*verticalPad-20,width,2*verticalPad+20);}
        Clip ledger(){return inside(ledgerFrame());}
        int bodyBottom(){return ledgerFrame().y0()-gutter;}
        int detailWidth(){return compact?width:220;}
        Clip detailFrame(){
            if(compact)return Clip.box(x,bodyBottom()-300,width,300);
            return Clip.box(right()-detailWidth(),bodyY(),detailWidth(),bodyBottom()-bodyY());
        }
        Clip listFrame(){
            Clip d=detailFrame();
            return compact?new Clip(x,bodyY(),right(),d.y0()-gutter)
                    :new Clip(x,bodyY(),d.x0()-gutter,bodyBottom());
        }
        Clip detail(){return inside(detailFrame());}
        Clip list(){return inside(listFrame());}
        Clip listHeader(){return Clip.box(list().x0(),list().y0(),list().x1()-list().x0(),headingBandH());}
        int columnsY(){return listHeader().y1()+gap;}
        int columnsH(){return 12;}
        int gridX(){return list().x0();}
        int gridY(){return columnsY()+columnsH()+gap;}
        int gridW(){return list().x1()-list().x0()-5-gap;}
        int rowPitch(){return 30+Math.max(1,gap/2);}
        int rowCount(){return Math.max(1,(list().y1()-gridY())/rowPitch());}
        int gridH(){return rowCount()*rowPitch();}
        int cardW(){return gridW();} int cardH(){return rowPitch()-Math.max(2,gap);}
        int gridRailX(){return list().x1()-4;}
        int detailPad(){return verticalPad;}
        int detailInnerX(){return detail().x0();}
        int detailInnerW(){return detail().x1()-detail().x0();}
        int detailHeaderY(){return detail().y0();}
        Clip detailHeader(){return Clip.box(detailInnerX(),detailHeaderY(),detailInnerW(),headingBandH());}
        int historyY(){return detailHeaderY()+(titleHeight()-16)/2;}
        int detailTabY(){return detailHeader().y1()+gap;}
        int detailTabsW(){return detailInnerW();}
        int qtyH(){return 16;}
        int qtyGap(){return gap;}
        int qtyStep(){return qtyH();}
        int qtyPeer(){return Math.min(32,(detailInnerW()-4*qtyGap()-2*qtyStep()-44)/2);}
        int qtyInputW(){return detailInnerW()-2*qtyPeer()-2*qtyStep()-4*qtyGap();}
        int qtyRowY(){return sliderY()-gap-qtyH();}
        int qtyX(int ordinal){
            int x=detailInnerX(),p=qtyPeer(),step=qtyStep(),g=qtyGap(),v=qtyInputW();
            return switch(ordinal){case 0 -> x;case 1->x+p+g;
                case 2->x+p+step+2*g;
                case 3->x+p+step+v+3*g;
                case 4->x+p+2*step+v+4*g;
                default->throw new IllegalArgumentException();};
        }
        int sliderY(){return confirmY()-gap-sliderH();}
        int sliderH(){return 15;}
        int confirmY(){return detail().y1()-18;}
        int detailContentY(){return detailTabY()+16+gap;}
        int limitY(){return qtyRowY()-gap-12;}
        int assetGap(){return Math.max(4,gap);}
        int assetHeaderH(){return 14;}
        Clip assetSide(boolean pay){return assetSide(pay,0);}
        Clip assetSide(boolean pay,int descriptionH){
            int gap=assetGap(),half=(detailInnerW()-gap)/2;
            int start=detailContentY()+Math.max(0,descriptionH)+assetHeaderH()+this.gap;
            int xx=pay?detailInnerX():detailInnerX()+half+gap;
            return new Clip(xx,start,xx+(pay?half:detailInnerW()-gap-half),limitY()-this.gap);
        }
        Clip chart(){
            return new Clip(detailInnerX(),detailTabY(),detail().x1(),detail().y1());
        }
        int chartPlotY(){return chart().y0()+16+gap;}
        int chartFooterY(){return chart().y1()-22;}
        int chartStatsY(){return chartFooterY()-gap-22;}
        int chartPlotH(){return chartStatsY()-gap-chartPlotY();}
        static Store create(int vw,int vh,int padding,int verticalPad,int gap,int section,int gutter,int heading,int hairline,int minimumBand){
            boolean compact=ShopSurfaceLayout.compact(vw,vh);
            int w=baseWidth(vw,vh),h=baseHeight(vw,vh);
            var candidate=new Store((vw-w)/2,(vh-h)/2,w,h,Math.max(1,padding),Math.max(1,verticalPad),Math.max(1,gap),
                    Math.max(1,section),Math.max(1,gutter),Math.max(1,heading),Math.max(1,hairline),Math.max(1,minimumBand),compact);
            // At normal desktop size the physical tokens already fit. An
            // extremely small viewport cannot contain all fixed native widgets
            // at target gaps; compress spacing consistently, never overlap
            // transaction controls or hide items. Normal desktop profile does not
            // enter this branch.
            while((candidate.gridY()+candidate.rowPitch()>candidate.list().y1()
                    ||candidate.assetSide(true).y1()-candidate.assetSide(true).y0()<25+candidate.gap()+12
                    ||candidate.qtyInputW()<32)&&(candidate.pad()>1||candidate.gap()>1||candidate.gutter()>1||candidate.heading()>1)){
                candidate=new Store(candidate.x(),candidate.y(),w,h,Math.max(1,candidate.pad()-1),Math.max(1,candidate.verticalPad()-1),
                        Math.max(1,candidate.gap()-1),Math.max(1,candidate.section()-1),Math.max(1,candidate.gutter()-2),
                        Math.max(1,candidate.heading()-1),candidate.hairline(),candidate.minimumBand(),compact);
            }
            return candidate;
        }
        /** Compatibility helper for the earlier pure layout fixtures. */
        static Store create(int vw,int vh,int pad,int gap,int section){
            return create(vw,vh,pad,pad,gap,section,section,Math.max(2,pad*5/3),1,1);
        }
    }
    /** Formal masthead anchored to the EXISTING owner's content lanes.
     * Reserve a lower rule and peer spacing above the real first body row;
     * actual header controls remain in their native hit rectangles. */
    static Clip adminMasthead(int left,int frameTop,int width,int inset,int firstBodyY,
                              int topPadding,int peerGap,int minimumBand,int[] trailing){
        int x=left+inset,right=left+width-inset,top=frameTop+Math.max(1,topPadding);
        int lastControl=frameTop;
        for(int i=0;i+3<trailing.length;i+=4){
            if(trailing[i+2]<1||trailing[i+3]<1)continue;
            // A real title-row control can start above the preferred ink origin.
            // Keep it within the same formal band; never move its real hit target.
            if(trailing[i+1]>=frameTop+1&&trailing[i+1]<firstBodyY)top=Math.min(top,trailing[i+1]);
            lastControl=Math.max(lastControl,trailing[i+1]+trailing[i+3]);
        }
        int latest=firstBodyY-1;
        int preferred=Math.max(lastControl+1,firstBodyY-Math.max(1,peerGap));
        int bottom=Math.min(latest,Math.min(preferred,Math.max(top+minimumBand,lastControl+1)));
        top=Math.max(frameTop+1,Math.min(top,bottom-minimumBand));
        return new Clip(x,top,right,Math.max(top+1,bottom));
    }

    static boolean contains(Clip r,double mx,double my){return mx>=r.x0&&mx<r.x1&&my>=r.y0&&my<r.y1;}

    static int boundedUnits(long value,int maximum){return maximum<=0?0:(int)Math.max(1L,Math.min(value,maximum));}
    static double sliderFraction(int value,int maximum){return maximum<=1?0:(boundedUnits(value,maximum)-1.0)/(maximum-1.0);}
    static int sliderUnits(double fraction,int maximum){
        if(maximum<=0)return 0;
        if(maximum==1)return 1;
        if(!Double.isFinite(fraction))return 1;
        return boundedUnits(1L+Math.round(Math.max(0.0,Math.min(1.0,fraction))*(maximum-1.0)),maximum);
    }

    /** Transform all logical panel edges identically to QShopScreen's centered
     * render transform, then map to real unscaled GUI rectangles. Covers both
     * negative base coordinates on small windows and fractional zoom. */
    static int[] screenRects(int vw,int vh,double scale,int[] logical){
        if(logical.length%4!=0||!Double.isFinite(scale)||scale<=0)return new int[0];
        var out=new java.util.ArrayList<Integer>();
        for(int i=0;i<logical.length;i+=4){
            int l=guiEdge(logical[i],vw,scale),t=guiEdge(logical[i+1],vh,scale);
            int r=guiEdge(logical[i]+logical[i+2],vw,scale),b=guiEdge(logical[i+1]+logical[i+3],vh,scale);
            if(l>=r||t>=b)continue;
            out.add(l);out.add(t);out.add(r-l);out.add(b-t);
        }
        return out.stream().mapToInt(Integer::intValue).toArray();
    }
    private static int guiEdge(int p,int viewport,double scale){
        double center=viewport/2.0;
        return Math.max(0,Math.min(viewport,(int)Math.round(center+(p-center)*scale)));
    }
}
