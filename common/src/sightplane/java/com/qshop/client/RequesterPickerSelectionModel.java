package com.qshop.client;

/** Selection-only presentation state. No callback, wallet, quote, inventory,
 * packet, price or native Slot lives here. A row merely selects an identity;
 * the owner must prove that the same visible row still exists on explicit
 * binding. The server/addon remain the actual request authority. */
final class RequesterPickerSelectionModel {
    record Identity(String shop,String tab,String entry,int tabIndex,int entryIndex) {}
    private Identity selected;
    static Identity candidate(String shop,String tab,String entry,int tabIndex,int entryIndex,boolean tabAllowed,boolean entryAllowed){
        if(shop==null||shop.isBlank()||tab==null||tab.isBlank()||entry==null||entry.isBlank()||
                tabIndex<0||entryIndex<0||!tabAllowed||!entryAllowed)return null;
        return new Identity(shop,tab,entry,tabIndex,entryIndex);
    }
    boolean select(Identity id){selected=id;return id!=null;}
    void clear(){selected=null;}
    boolean matches(Identity current){return selected!=null&&selected.equals(current);}
    Identity chosen(){return selected;}
}
