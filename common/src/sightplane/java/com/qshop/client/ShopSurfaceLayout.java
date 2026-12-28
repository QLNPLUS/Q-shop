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


    /** The owner declares native minimum/control preferences only. All active
     * geometry, density negotiation and aspect handling are in UiInspectorWorkspace. */
    static final int[] INSPECTOR_SPEC={500,420,318,640,220,300,16,22,84,4,27,12,20,16,15,18,14,25,12,44,22,32,12,10};

    /** Primitive-only adapter to the optional library receipt. No active host
     * pane, scroll, row, tab or quantity geometry is invented here. */
    static final class Store{
        private final int[] a;
        static Store fromReceipt(int[] receipt){
            return receipt==null||receipt.length!=32+35*4||receipt[0]!=1?null:new Store(receipt);
        }
        private Store(int[] receipt){a=receipt.clone();}
        int[] receipt(){return a;}
        @Override public boolean equals(Object other){return other instanceof Store s&&java.util.Arrays.equals(a,s.a);}
        @Override public int hashCode(){return java.util.Arrays.hashCode(a);}
        private Clip r(int n){int k=32+n*4;return Clip.box(a[k],a[k+1],a[k+2],a[k+3]);}
        int x(){return r(0).x0();} int y(){return r(0).y0();}
        int right(){return r(0).x1();}int bottom(){return r(0).y1();}
        int width(){return right()-x();}int height(){return bottom()-y();}
        boolean compact(){return a[1]!=0;}int densityPx(){return a[2];}
        int pad(){return a[3];}int verticalPad(){return a[3];}int gutter(){return a[4];}
        int section(){return a[5];}int gap(){return a[6];}int scrollHit(){return a[7];}
        int heading(){return a[8];}int bodyCap(){return a[9];}int buttonCap(){return a[10];}int hairline(){return a[11];}
        int titleHeight(){return a[12];}int headingBandH(){return a[13];}int controlH(){return a[14];}
        Clip headerFrame(){return r(1);}Clip headerContent(){return r(2);}Clip headerBand(){return r(3);}
        int contentX(){return headerContent().x0();}int contentRight(){return headerContent().x1();}int contentW(){return contentRight()-contentX();}
        int headerY(){return headerBand().y0();}
        int controlY(){return headerY()+(titleHeight()-controlH())/2;}
        int controlX(int ordinal){return contentRight()-controlH()-ordinal*(controlH()+gap());}
        int toolsY(){return controlY();}int searchW(){return contentW();}
        Clip tabs(){return r(4);}Clip tabLeft(){return r(5);}Clip tabRight(){return r(6);}Clip tabRail(){return r(7);}
        int tabsY(){return tabs().y0();}int tabH(){return a[15];}int tabW(){return a[16];}
        int tabPitch(){return tabW()+gap();}int tabArrowW(){return tabH();}int tabsWidth(){return tabs().x1()-tabs().x0();}
        int tabRailY(){return tabRail().y0();}int tabRailH(){return a[17];}
        Clip listFrame(){return r(8);}Clip list(){return r(9);}Clip listHeader(){return r(10);}
        Clip columns(){return r(11);}int columnsY(){return columns().y0();}int columnsH(){return a[20];}
        Clip grid(){return r(12);}Clip gridScrollLane(){return r(13);}
        int gridX(){return grid().x0();}int gridY(){return grid().y0();}int gridW(){return grid().x1()-grid().x0();}
        int gridH(){return grid().y1()-grid().y0();}int rowPitch(){return a[18];}int cardW(){return gridW();}int cardH(){return a[19];}
        int rowCount(){return a[31];}int gridRailX(){return gridScrollLane().x0()+(gridScrollLane().x1()-gridScrollLane().x0())/2;}
        Clip detailFrame(){return r(14);}Clip detail(){return r(15);}Clip detailHeader(){return r(16);}Clip detailItem(){return r(17);}
        int detailWidth(){return detailFrame().x1()-detailFrame().x0();}int detailPad(){return pad();}
        int detailInnerX(){return detail().x0();}int detailInnerW(){return detail().x1()-detail().x0();}
        int detailHeaderY(){return detailHeader().y0();}
        int historyY(){return detailHeaderY()+(titleHeight()-controlH())/2;}
        int detailTabY(){return detailItem().y0();}int detailTabsW(){return detailInnerW();}
        Clip limits(){return r(18);}int limitY(){return limits().y0();}int limitH(){return a[30];}
        Clip quantity(int ordinal){return r(19+ordinal);}
        int qtyH(){return a[21];}int qtyGap(){return gap();}int qtyRowY(){return quantity(0).y0();}
        int qtyX(int ordinal){return quantity(ordinal).x0();}
        int qtyWidth(int ordinal){var q=quantity(ordinal);return q.x1()-q.x0();}
        int qtyPeer(){return qtyWidth(0);}int qtyStep(){return qtyWidth(1);}int qtyInputW(){return qtyWidth(2);}
        int sliderH(){return a[22];}int sliderY(){return quantity(5).y0();}
        Clip confirm(){return r(25);}int confirmY(){return confirm().y0();}int confirmH(){return a[23];}
        Clip assets(){return r(26);}Clip assetSide(boolean pay){return r(pay?27:28);}
        int detailContentY(){return assets().y0();}int assetGap(){return a[29];}int assetHeaderH(){return a[24];}int assetRowH(){return a[25];}
        Clip chart(){return r(29);}Clip chartPlot(){return r(30);}
        int chartPlotY(){return chartPlot().y0();}int chartPlotH(){return chartPlot().y1()-chartPlot().y0();}
        int chartStatsY(){return r(31).y0();}int chartFooterY(){return r(32).y0();}
        Clip ledgerFrame(){return r(33);}Clip ledger(){return r(34);}
        int bodyY(){return listFrame().y0();}int bodyBottom(){return detailFrame().y1();}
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
