package com.qshop.net.jei;

/** Plain player-facing catalog text, not styled or arbitrary internal JSON. */
final class JeiCatalogText {
    private static final int MAX_INPUT_UNITS = 4096;

    private JeiCatalogText() {}

    static String plain(String text, int maxUnits) {
        if (text == null || text.isEmpty()) return "";
        int inputLimit = Math.min(text.length(), MAX_INPUT_UNITS);
        StringBuilder result = new StringBuilder(Math.min(inputLimit, maxUnits));
        boolean gap = false;
        for (int i = 0; i < inputLimit; ) {
            int cp = text.codePointAt(i);
            int width = Character.charCount(cp);
            if (i + width > inputLimit) break;
            i += width;
            if (cp == '\u00a7') {
                if (i < inputLimit && isStyleCode(text.charAt(i))) i++;
                continue;
            }
            if (Character.isWhitespace(cp) || Character.isSpaceChar(cp) || cp == 0x85) {
                if (!result.isEmpty()) gap = true;
                continue;
            }
            if (Character.isISOControl(cp) || Character.getType(cp) == Character.SURROGATE
                    || (Character.getType(cp) == Character.FORMAT && cp != 0x200c && cp != 0x200d)) continue;
            if (result.length() + width + (gap ? 1 : 0) > maxUnits) break;
            if (gap) result.append(' ');
            result.appendCodePoint(cp);
            gap = false;
        }
        return result.toString();
    }

    private static boolean isStyleCode(char code) {
        return "0123456789abcdefklmnorx".indexOf(Character.toLowerCase(code)) >= 0;
    }
}
