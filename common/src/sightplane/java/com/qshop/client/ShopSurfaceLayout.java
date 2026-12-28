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
}
