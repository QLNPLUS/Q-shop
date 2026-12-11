package com.qshop.client;

import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import java.util.function.Predicate;

/** Preserve QShop's native editor rendering and section-sign text support. */
public final class FilteringQEditBox extends QEditBox implements QShopFilteredInput {
    private Predicate<String> predicate = value -> true;

    public FilteringQEditBox(Font font, int x, int y, int width, int height, Component message) {
        super(font, x, y, width, height, message);
    }

    @Override public void setPredicate(Predicate<String> value) { predicate = value; }

    @Override public void setValue(String value) {
        if (predicate == null || predicate.test(value)) super.setValue(value);
    }

    @Override public void insertText(String text) {
        if (FilteringEditBox.acceptsInsert(this, predicate, text)) super.insertText(text);
    }

    @Override public void deleteCharsToPos(int position) {
        if (FilteringEditBox.acceptsDelete(this, predicate, position)) super.deleteCharsToPos(position);
    }
}
