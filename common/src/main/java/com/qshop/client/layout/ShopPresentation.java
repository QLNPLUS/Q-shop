package com.qshop.client.layout;

/** Pure geometry and presentation choices shared by the shop screen adapters. */
public final class ShopPresentation {
    public static final int SCRIM = 0x50000000;
    public static final int MAX_ITEMS = 6;
    public static final int ITEM_PITCH = 20;
    private static final int LABEL_GAP = 6;
    private static final int ORIGINAL_INSET = 32;

    private ShopPresentation() {}

    public record Columns(int inset, int contentWidth) {
        public int labelWidth() {
            return Math.max(0, inset - LABEL_GAP);
        }
    }

    /** One aligned origin for Receive and Pay. Keep all six item pitches, even with a custom font. */
    public static Columns columns(int width, int receiveWidth, int payWidth) {
        int maxInset = Math.max(0, width - MAX_ITEMS * ITEM_PITCH);
        int measured = Math.min(maxInset, Math.max(receiveWidth, payWidth));
        int inset = Math.min(maxInset, Math.max(ORIGINAL_INSET, measured + LABEL_GAP));
        return new Columns(inset, width - inset);
    }

    public static float tabTextTop(boolean iconVisible, int height, int lineHeight, float scale) {
        return iconVisible ? 17.0f : (height - lineHeight * scale) / 2.0f;
    }

    /** Never borrow a confirmation sprite from an unrelated lower-priority resource pack. */
    public static boolean hasConfirmationPair(String button, String normal, String hover) {
        return button != null && button.equals(normal) && button.equals(hover);
    }
}
