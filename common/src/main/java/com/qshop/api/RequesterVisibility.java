package com.qshop.api;

import java.util.Locale;
import java.util.function.BooleanSupplier;

/** Independent, conservative Requester visibility, with no Minecraft dependencies. */
public final class RequesterVisibility {
    public static final String JSON_KEY = "requesterVisibility";

    public enum Mode {
        INHERIT, SHOWN, HIDDEN;

        /** Explicit malformed values fail closed. Absent JSON is handled as INHERIT by its reader. */
        public static Mode fromName(String value) {
            if (value == null) return HIDDEN;
            try {
                return valueOf(value.strip().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException invalid) {
                return HIDDEN;
            }
        }
    }

    private RequesterVisibility() {}

    /** Any hidden/invalid ancestor is final; an all-inherited offer defaults to shown. */
    public static boolean shown(Mode shop, Mode tab, Mode entry) {
        return allowed(shop) && allowed(tab) && allowed(entry);
    }

    private static boolean allowed(Mode mode) {
        return mode == Mode.INHERIT || mode == Mode.SHOWN;
    }

    /** Ungated offers permit offline owners; guarded offers require live native verification. */
    public static boolean requirementsPass(boolean guarded, boolean online, BooleanSupplier verify) {
        return !guarded || (online && verify.getAsBoolean());
    }
}
