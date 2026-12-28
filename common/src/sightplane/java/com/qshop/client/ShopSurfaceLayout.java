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


    static final int WIDE_WIDTH=500,WIDE_HEIGHT=370,COMPACT_WIDTH=318,COMPACT_HEIGHT=540;
    /** Visually unified wide workspace; narrow windows arrange the same two
     * functional panes vertically. All children share these committed bounds. */
    record Store(int x,int y,int width,int height,int pad,int gap,int section,boolean compact){
        int right(){return x+width;} int bottom(){return y+height;}
        int contentX(){return x+pad;} int contentRight(){return right()-pad;}
        int contentW(){return contentRight()-contentX();}
        int headerY(){return y+pad;} int controlX(int ordinal){return contentRight()-16-ordinal*(16+gap);}
        int toolsY(){return headerY()+20+gap;}
        int searchW(){return contentW();}
        int tabsY(){return toolsY()+16+gap;}
        int tabH(){return 22;} int tabW(){return 84;} int tabPitch(){return tabW()+gap;}
        Clip tabs(){return Clip.box(contentX(),tabsY(),contentW(),tabH());}
        int tabRailY(){return tabsY()+tabH()+Math.max(1,gap/2);}
        int tabRailH(){return 4;}
        int tabX(int index,float scroll){return Math.round(contentX()+index*tabPitch()-scroll);}
        int tabMax(int count,boolean canAdd){return Math.max(0,(count+(canAdd?1:0))*tabPitch()-gap-contentW());}
        boolean withinTabs(double mx,double my){return contains(tabs(),mx,my);}
        int tabAt(double mx,double my,float scroll,int count){
            if(!withinTabs(mx,my))return -1;
            for(int i=0;i<count;i++){int px=tabX(i,scroll);if(mx>=px&&mx<px+tabW())return i;}
            return -1;
        }
        int bodyY(){return tabRailY()+tabRailH()+section;}
        Clip ledger(){return Clip.box(contentX(),bottom()-pad-20,contentW(),20);}
        int bodyBottom(){return ledger().y0()-section;}
        int detailWidth(){return compact?contentW():212;}
        Clip detail(){
            if(compact)return Clip.box(contentX(),bodyBottom()-240,contentW(),240);
            return Clip.box(contentRight()-detailWidth(),bodyY(),detailWidth(),bodyBottom()-bodyY());
        }
        Clip list(){
            Clip d=detail();
            return compact?new Clip(contentX(),bodyY(),contentRight(),d.y0()-section)
                    :new Clip(contentX(),bodyY(),d.x0()-section,bodyBottom());
        }
        int gridX(){return list().x0();}
        int gridY(){return list().y0()+32;}
        int gridW(){return list().x1()-list().x0()-9;}
        int rowPitch(){return 30+Math.max(1,gap/2);}
        int rowCount(){return Math.max(1,(list().y1()-gridY())/rowPitch());}
        int gridH(){return rowCount()*rowPitch();}
        int cardW(){return gridW();} int cardH(){return rowPitch()-Math.max(2,gap);}
        int gridRailX(){return list().x1()-4;}
        int detailPad(){return Math.max(6,pad);}
        int detailInnerX(){return detail().x0()+detailPad();}
        int detailInnerW(){return detailWidth()-2*detailPad();}
        int detailHeaderY(){return detail().y0()+detailPad();}
        int detailTabY(){return detailHeaderY()+18;}
        int detailTabsW(){return detailInnerW();}
        int qtyRowY(){return detail().y1()-detailPad()-62;}
        int qtyH(){return 16;} int qtyPeer(){return 25;} int qtyGap(){return Math.max(2,gap);}
        int qtyInputW(){return detailInnerW()-4*(qtyPeer()+qtyGap());}
        int qtyX(int ordinal){
            int x=detailInnerX();
            return switch(ordinal){case 0 -> x;case 1->x+qtyPeer()+qtyGap();
                case 2->x+2*(qtyPeer()+qtyGap());
                case 3->x+2*(qtyPeer()+qtyGap())+qtyInputW()+qtyGap();
                case 4->x+3*(qtyPeer()+qtyGap())+qtyInputW()+qtyGap();
                default->throw new IllegalArgumentException();};
        }
        int sliderY(){return qtyRowY()+19;} int sliderH(){return 15;}
        int confirmY(){return detail().y1()-detailPad()-18;}
        int detailContentY(){return detailTabY()+20;}
        int limitY(){return qtyRowY()-24;}
        static Store create(int vw,int vh,int padding,int gap,int section){
            boolean compact=(long)vw*10<(long)vh*12;
            int w=compact?COMPACT_WIDTH:WIDE_WIDTH,h=compact?COMPACT_HEIGHT:WIDE_HEIGHT;
            return new Store((vw-w)/2,(vh-h)/2,w,h,Math.max(4,Math.min(10,padding)),
                    Math.max(2,Math.min(6,gap)),Math.max(3,Math.min(8,section)),compact);
        }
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
