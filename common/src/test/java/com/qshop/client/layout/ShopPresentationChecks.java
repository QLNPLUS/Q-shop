package com.qshop.client.layout;

/** Run directly on Java 17 without Minecraft, a render context, or a language pack. */
public final class ShopPresentationChecks {
    private static int checks;

    public static void main(String[] args) {
        // Simulate compact Chinese, English, German, wider user packs and a missing translation.
        check(ShopPresentation.columns(180, 18, 18).inset() == 32, "compact text moved");
        check(ShopPresentation.columns(180, 39, 18).labelWidth() >= 39, "Receive clipped");
        check(ShopPresentation.columns(180, 43, 34).labelWidth() >= 43, "Erhalten clipped");
        check(ShopPresentation.columns(180, 18, 47).inset() == 53, "wider Pay ignored");
        check(ShopPresentation.columns(180, Integer.MAX_VALUE, 18).inset() == 60, "overlong label");
        for (int receive = 0; receive <= 200; receive++) {
            for (int pay = 0; pay <= 100; pay++) {
                var columns = ShopPresentation.columns(180, receive, pay);
                check(columns.inset() + columns.contentWidth() == 180, "currency outside content");
                check(columns.inset() - columns.labelWidth() >= 6, "label overlaps count");
                check(columns.labelWidth() >= Math.min(54, Math.max(receive, pay)), "label clipped early");
                check(columns.contentWidth() - 22 >= 98, "command icon crowds caption");
                check(columns.contentWidth() >= 5 * 20 + 18, "sixth item or hit box outside");
                check(columns.equals(ShopPresentation.columns(180, pay, receive)), "buy and sell diverged");
            }
        }
        check(ShopPresentation.tabTextTop(true, 24, 9, .55f) == 17, "icon caption moved");
        for (int lineHeight : new int[]{8, 9, 10, 12, 16}) {
            float y = ShopPresentation.tabTextTop(false, 24, lineHeight, .55f);
            check(Math.abs(2 * y + .55f * lineHeight - 24) < .001f, "text not centered");
        }
        check(ShopPresentation.hasConfirmationPair("oak", "oak", "oak"), "opt-in pair not used");
        check(!ShopPresentation.hasConfirmationPair("oak", null, null), "old pack changed");
        check(!ShopPresentation.hasConfirmationPair("oak", "oak", null), "partial pair accepted");
        check(!ShopPresentation.hasConfirmationPair("oak", null, "oak"), "hover only accepted");
        check(!ShopPresentation.hasConfirmationPair("oak", "night", "night"), "lower theme leaked");
        check(!ShopPresentation.hasConfirmationPair("oak", "oak", "night"), "foreign hover");
        check(!ShopPresentation.hasConfirmationPair(null, null, null), "missing resources");
        System.out.println("ShopPresentationChecks: " + checks + " passed");
    }

    private static void check(boolean result, String message) {
        checks++;
        if (!result) throw new AssertionError(message);
    }
}
