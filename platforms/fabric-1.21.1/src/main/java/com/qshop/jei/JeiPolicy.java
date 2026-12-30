package com.qshop.jei;

import java.util.Locale;

/** Resolves configured JEI visibility only. Native server authorization is checked separately. */
public final class JeiPolicy {
    private JeiPolicy() {}

    /** INHERIT is only a local setting, never a mode sent as the effective policy. */
    public enum Mode {
        INHERIT,
        HIDDEN,
        READ_ONLY,
        JUMP;

        /**
         * A missing value inherits. An unknown explicit value fails closed so a typo
         * does not accidentally expose or enable jumps for a configured offer.
         */
        public static Mode fromName(String name) {
            if (name == null) return INHERIT;
            try {
                return valueOf(name.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException invalid) {
                return HIDDEN;
            }
        }
    }

    /** Hidden anywhere in the chain is a veto. Otherwise the nearest explicit visible mode wins. */
    public static Mode resolve(boolean globallyEnabled, Mode globalDefault, Mode shop, Mode tab, Mode entry) {
        if (!globallyEnabled || globalDefault == Mode.HIDDEN || shop == Mode.HIDDEN
                || tab == Mode.HIDDEN || entry == Mode.HIDDEN) {
            return Mode.HIDDEN;
        }
        if (visible(entry)) return entry;
        if (visible(tab)) return tab;
        if (visible(shop)) return shop;
        return visible(globalDefault) ? globalDefault : Mode.READ_ONLY;
    }

    private static boolean visible(Mode mode) {
        return mode == Mode.READ_ONLY || mode == Mode.JUMP;
    }
}
