package com.qshop.client.presentation;

/** Actual native EditBox geometry gate. UiTextField requires at least 10×10
 * GUI units; the shared expandable-search receipt also supplies its own
 * real has-input flag. Neither control identity nor text data is synthetic. */
public final class ShopInputFieldPolicy {
    private static final int NATIVE_MINIMUM=10;
    private ShopInputFieldPolicy(){}
    public static boolean canConstruct(int width,int height,int cap){
        return width>=NATIVE_MINIMUM&&height>=NATIVE_MINIMUM&&cap>=1;
    }
    public static boolean revealReady(int[] receipt,int cap){
        return receipt!=null&&receipt.length>=13&&receipt[12]==1&&canConstruct(receipt[6],receipt[7],cap);
    }
    public static boolean openingKeyboardAllowed(boolean openingDraft,boolean active,boolean focused,boolean editable){
        return openingDraft&&active&&focused&&editable;
    }
    /** The native EditBox highlight text is the final consistency check.
     * A recorded native virtual setter anchor disambiguates repeated text
     * (both left/right can contain the same selection). Never manufacture a
     * selection when the actual field currently has none. */
    public static int selectionAnchor(String value,int cursor,String highlighted,int recordedAnchor){
        int length=value.length(),at=Math.max(0,Math.min(cursor,length));
        if(highlighted==null||highlighted.isEmpty())return at;
        if(recordedAnchor>=0&&recordedAnchor<=length&&Math.abs((long)recordedAnchor-at)==highlighted.length()&&
                value.regionMatches(Math.min(recordedAnchor,at),highlighted,0,highlighted.length()))return recordedAnchor;
        int n=highlighted.length();
        if(at>=n&&value.regionMatches(at-n,highlighted,0,n))return at-n;
        if(at+n<=length&&value.regionMatches(at,highlighted,0,n))return at+n;
        return at;
    }
    public static boolean needsReplacement(boolean open,boolean skinned,int currentCap,int requestedCap,int[] receipt){
        return open&&revealReady(receipt,requestedCap)&&(!skinned||currentCap!=requestedCap);
    }
}
