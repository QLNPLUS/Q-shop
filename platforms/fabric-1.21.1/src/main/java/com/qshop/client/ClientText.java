package com.qshop.client;

import com.qshop.util.QText;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;

/** Client-only text measurement. The base currency text formatter has no client dependencies. */
final class ClientText {
    private ClientText() {}

    static Component clip(String text, Font font, int maxWidth) {
        if (text == null || text.isEmpty() || maxWidth <= 0) {
            return Component.empty();
        }
        if (font.width(text) <= maxWidth) {
            return QText.parse(text);
        }
        return QText.parse(font.plainSubstrByWidth(text, maxWidth));
    }

    static Component clip(Component text, Font font, int maxWidth) {
        if (text == null || maxWidth <= 0) {
            return Component.empty();
        }
        if (font.width(text) <= maxWidth) {
            return text;
        }
        return Component.literal(font.plainSubstrByWidth(text.getString(), maxWidth));
    }
}
