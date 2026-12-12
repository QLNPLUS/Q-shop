package com.qshop.client.layout;

import static com.qshop.client.layout.EntryGridLayout.Mode.FITTED;
import static com.qshop.client.layout.EntryGridLayout.Mode.SCROLLING;

public final class EntryGridLayoutChecks {
    private static int checks;

    public static void main(String[] args) {
        equal(FITTED, EntryGridLayout.mode(0, 4));
        equal(FITTED, EntryGridLayout.mode(3, 4));
        equal(FITTED, EntryGridLayout.mode(4, 4));
        equal(SCROLLING, EntryGridLayout.mode(5, 4));
        equal(0, EntryGridLayout.maxScroll(4, 4, 41, 40, 163));
        equal(41, EntryGridLayout.maxScroll(5, 4, 41, 40, 163));
        equal(246, EntryGridLayout.maxScroll(10, 4, 41, 40, 163));
        equal(0, EntryGridLayout.maxScroll(2, 4, 41, 40, 163));
        equal(12, EntryGridLayout.centeredInset(280, 8, 32, 31));
        equal(13, EntryGridLayout.centeredInset(281, 8, 32, 31));

        var anchors = new EntryGridLayout.Anchors();
        var scrollDefault = new EntryGridLayout.Anchor(4, -14);
        var fitDefault = new EntryGridLayout.Anchor(0, -14);
        var legacy = new EntryGridLayout.Anchor(9, -10);
        var customFit = new EntryGridLayout.Anchor(-6, -14);
        var packFit = new EntryGridLayout.Anchor(-1, -11);

        equal("grid", SCROLLING.configKey());
        equal("grid_no_scroll", FITTED.configKey());
        anchors.load(SCROLLING, true, legacy); // Existing v1/v2/v3 "grid" after its layout is selected.
        equal(legacy, anchors.offset(SCROLLING, scrollDefault));
        equal(fitDefault, anchors.offset(FITTED, fitDefault));
        equal(null, anchors.saved(FITTED));
        equal(true, anchors.move(FITTED, fitDefault, -6, 0));
        equal(customFit, anchors.offset(FITTED, fitDefault));
        equal(legacy, anchors.saved(SCROLLING));
        equal(true, anchors.move(SCROLLING, scrollDefault, 2, 3));
        equal(new EntryGridLayout.Anchor(11, -7), anchors.saved(SCROLLING));
        equal(customFit, anchors.saved(FITTED));
        equal(false, anchors.move(FITTED, fitDefault, 0, 0));

        anchors.load(FITTED, false, packFit);
        equal(customFit, anchors.offset(FITTED, fitDefault));
        equal(true, anchors.reset(FITTED));
        equal(packFit, anchors.offset(FITTED, fitDefault));
        equal(new EntryGridLayout.Anchor(11, -7), anchors.saved(SCROLLING));
        equal(false, anchors.reset(FITTED));
        equal(true, anchors.reset(SCROLLING));
        equal(scrollDefault, anchors.offset(SCROLLING, scrollDefault));
        equal(null, anchors.saved(FITTED));

        var reloaded = new EntryGridLayout.Anchors();
        reloaded.load(FITTED, true, customFit);
        reloaded.load(SCROLLING, true, legacy);
        equal(legacy, reloaded.offset(SCROLLING, scrollDefault));
        equal(customFit, reloaded.offset(FITTED, fitDefault));
        reloaded.clear();
        equal(fitDefault, reloaded.offset(FITTED, fitDefault));
        equal(scrollDefault, reloaded.offset(SCROLLING, scrollDefault));
        equal(new EntryGridLayout.Anchor(-512, 512), new EntryGridLayout.Anchor(-1000, 1000));

        System.out.println("EntryGridLayoutChecks: " + checks + " checks passed");
    }

    private static void equal(Object expected, Object actual) {
        checks++;
        if (!java.util.Objects.equals(expected, actual)) {
            throw new AssertionError("Expected " + expected + ", got " + actual);
        }
    }
}
