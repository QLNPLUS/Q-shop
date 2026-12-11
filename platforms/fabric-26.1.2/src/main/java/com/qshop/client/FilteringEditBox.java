package com.qshop.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringUtil;
import java.util.function.Predicate;

/** Numeric validation compatible with the native 26.1 text widget. */
public final class FilteringEditBox extends EditBox implements QShopFilteredInput {
    private Predicate<String> predicate = value -> true;

    public FilteringEditBox(Font font, int x, int y, int width, int height, Component message) {
        super(font, x, y, width, height, message);
    }

    public static void filter(EditBox box, Predicate<String> predicate) {
        ((QShopFilteredInput) box).setPredicate(predicate);
    }

    @Override public void setPredicate(Predicate<String> value) { predicate = value; }

    @Override public void setValue(String value) {
        if (predicate == null || predicate.test(value)) super.setValue(value);
    }

    @Override public void insertText(String text) {
        if (acceptsInsert(this, predicate, text)) super.insertText(text);
    }

    @Override public void deleteCharsToPos(int position) {
        if (acceptsDelete(this, predicate, position)) super.deleteCharsToPos(position);
    }

    static boolean acceptsInsert(EditBox box, Predicate<String> predicate, String text) {
        int left = Math.min(box.getCursorPosition(), box.highlightPos);
        int right = Math.max(box.getCursorPosition(), box.highlightPos);
        String value = box.getValue();
        int room = box.maxLength - value.length() + right - left;
        if (room <= 0) return false;
        String insert = StringUtil.filterText(text);
        if (insert.length() > room) {
            if (Character.isHighSurrogate(insert.charAt(room-1))) room--;
            insert = insert.substring(0, room);
        }
        return predicate.test(value.substring(0,left)+insert+value.substring(right));
    }

    static boolean acceptsDelete(EditBox box, Predicate<String> predicate, int position) {
        if (box.getCursorPosition() != box.highlightPos) return true;
        int left = Math.max(0, Math.min(box.getCursorPosition(), position));
        int right = Math.min(box.getValue().length(), Math.max(box.getCursorPosition(), position));
        return predicate.test(box.getValue().substring(0,left)+box.getValue().substring(right));
    }
}

interface QShopFilteredInput {
    void setPredicate(Predicate<String> predicate);
}
