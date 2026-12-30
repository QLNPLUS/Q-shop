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

    /** The owner declares native minimum/control preferences only. All active
     * geometry, density negotiation and aspect handling are in UiInspectorWorkspace. */
    static final int[] INSPECTOR_SPEC={500,420,318,640,220,300,16,22,84,4,27,12,20,16,15,18,14,25,12,44,22,32,12,10};

    /** Primitive-only adapter to the optional library receipt. No active host
     * pane, scroll, row, tab or quantity geometry is invented here. */
    static final class Store{
        private final int[] a;
        private final int[] headerButtons,historyButton;
        static Store fromReceipt(int[] receipt){
            return receipt==null||receipt.length!=32+35*4||(receipt[0]!=1&&receipt[0]!=2)?null:new Store(receipt);
        }
        private Store(int[] receipt){this(receipt,null,null);}
        private Store(int[] receipt,int[] headerButtons,int[] historyButton){
            a=receipt.clone();this.headerButtons=headerButtons==null?null:headerButtons.clone();
            this.historyButton=historyButton==null?null:historyButton.clone();
        }
        /** Actual shared trailing receipts. V2 owners must commit all native
         * button geometry, not infer y/width from a title band afterward. */
        Store withHeaderButtons(int[] top,int[] history,boolean readonly){
            if(top==null||(top.length!=8&&top.length!=16)||(!readonly&&(history==null||history.length!=4)))return null;
            return new Store(a,top,history);
        }
        Clip headerButton(int ordinal){
            if(headerButtons==null||ordinal<0||ordinal>=headerButtons.length/4)throw new IllegalStateException("Missing committed formal button");
            int at=headerButtons.length-4*(1+ordinal);return Clip.box(headerButtons[at],headerButtons[at+1],headerButtons[at+2],headerButtons[at+3]);
        }
        Clip historyButton(){
            if(historyButton==null)throw new IllegalStateException("Readonly inspector has no history action");
            return Clip.box(historyButton[0],historyButton[1],historyButton[2],historyButton[3]);
        }
        /** A read-only offer binding has the same inspector root, title,
         * columns and action footer. The shared panel planner supplies an
         * extended actual body after removing the quantity/slider/limit
         * controls; no alternative skin or independently computed pane. */
        Store withReadonlyAssets(int[] panelPlan){
            if(panelPlan==null||panelPlan.length!=20)return this;
            Clip body=Clip.box(panelPlan[8],panelPlan[9],panelPlan[10],panelPlan[11]);
            Clip prior=assets();if(body.x0()!=prior.x0()||body.y0()!=prior.y0()||body.x1()!=prior.x1()||body.y1()<prior.y1())return this;
            int[] b=a.clone();
            for(int slot:new int[]{26,27,28}){
                Clip r=slot==26?body:r(slot);
                int at=32+slot*4;
                b[at]=r.x0();b[at+1]=r.y0();b[at+2]=r.x1()-r.x0();b[at+3]=body.y1()-r.y0();
            }
            return new Store(b,headerButtons,historyButton);
        }
        int[] receipt(){return a;}
        @Override public boolean equals(Object other){return other instanceof Store s&&java.util.Arrays.equals(a,s.a)&&java.util.Arrays.equals(headerButtons,s.headerButtons)&&java.util.Arrays.equals(historyButton,s.historyButton);}
        @Override public int hashCode(){return 31*(31*java.util.Arrays.hashCode(a)+java.util.Arrays.hashCode(headerButtons))+java.util.Arrays.hashCode(historyButton);}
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
        int searchW(){return contentW();}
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
    /** Read only the common popup receipt; visible rows are the exact same
     * native logical rectangles used by draw and pointer selection. */
    static final class ActionList {
        private final int[] a;
        private ActionList(int[] a){this.a=a.clone();}
        static ActionList parse(int[] a){return a==null||a.length<24||a[0]!=2||a[3]<1||a.length!=20+4*a[3]?null:new ActionList(a);}
        int inset(){return a[1];}int visible(){return a[3];}
        private Clip rect(int at){return Clip.box(a[at],a[at+1],a[at+2],a[at+3]);}
        Clip frame(){return rect(4);}Clip title(){return rect(8);}Clip body(){return rect(12);}Clip rail(){return rect(16);}
        Clip row(int index){if(index<0||index>=visible())throw new IndexOutOfBoundsException(index);return rect(20+4*index);}
        int indexAt(double x,double y,int offset){for(int i=0;i<visible();i++)if(contains(row(i),x,y))return offset+i;return -1;}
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

}
