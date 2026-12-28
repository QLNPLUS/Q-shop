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

    static final int STORE_WIDTH=384, STORE_HEIGHT=300, STORE_COLUMNS=6, STORE_ROWS=4;
    /** Replaces the narrow legacy left column + 8-wide grid with one workspace.
     * Geometry remains native logical coordinates; the screen zoom scales the
     * entire workspace, including its hit regions and real item models. */
    record Store(int x,int y,int pad,int gap,int section){
        int right(){return x+STORE_WIDTH;} int bottom(){return y+STORE_HEIGHT;}
        int contentX(){return x+pad;} int contentRight(){return right()-pad;}
        int contentW(){return contentRight()-contentX();}
        int headerY(){return y+pad;} int controlX(int ordinal){return contentRight()-16-ordinal*(16+gap);}
        int toolsY(){return headerY()+20+gap;}
        int balanceW(){return 106;} int balanceX(){return contentRight()-balanceW();}
        int searchW(){return balanceX()-gap-contentX();}
        int tabsY(){return toolsY()+16+section;}
        int tabH(){return 22;} int tabW(){return 84;} int tabPitch(){return tabW()+gap;}
        Clip tabs(){return Clip.box(contentX(),tabsY(),contentW(),tabH());}
        int tabRailY(){return tabsY()+tabH()+Math.max(1,gap/2);}
        int tabRailH(){return 4;}
        int tabX(int index,float scroll){return Math.round(contentX()+index*tabPitch()-scroll);}
        int tabMax(int count,boolean canAdd){
            int last=(count+(canAdd?1:0))*tabPitch()-gap;
            return Math.max(0,last-contentW());
        }
        boolean withinTabs(double mx,double my){return mx>=contentX()&&mx<contentRight()&&my>=tabsY()&&my<tabsY()+tabH();}
        int tabAt(double mx,double my,float scroll,int count){
            if(!withinTabs(mx,my))return -1;
            // Rendered tab origins are rounded once; the exact same origin
            // is used for hit testing, including fractional scroll edges.
            for(int i=0;i<count;i++){
                int px=tabX(i,scroll);
                if(mx>=px&&mx<px+tabW())return i;
            }
            return -1;
        }
        int gridY(){return tabRailY()+tabRailH()+section;}
        int gridPitchX(){return (contentW()-10)/STORE_COLUMNS;}
        int gridPitchY(){return (bottom()-pad-gridY())/STORE_ROWS;}
        int cellW(){return gridPitchX()-gap;} int cellH(){return gridPitchY()-11-Math.max(1,gap/2);}
        int gridW(){return STORE_COLUMNS*gridPitchX();}
        int gridH(){return STORE_ROWS*gridPitchY();}
        int gridRailX(){return contentRight()-4;}
        static Store create(int vw,int vh,int padding,int gap,int section){
            // Reserve an addressable native layout even at small Minecraft GUI
            // widths; QShop's own zoom clamps the 384x300 canvas to the viewport.
            return new Store((vw-STORE_WIDTH)/2,(vh-STORE_HEIGHT)/2,Math.max(4,Math.min(12,padding)),
                    Math.max(2,Math.min(6,gap)),Math.max(3,Math.min(12,section)));
        }
    }
}
