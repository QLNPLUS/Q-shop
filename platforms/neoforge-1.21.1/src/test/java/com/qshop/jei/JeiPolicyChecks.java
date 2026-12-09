package com.qshop.jei;

import com.qshop.jei.JeiPolicy.Mode;

import java.util.Arrays;

public final class JeiPolicyChecks {
    private static int checks;

    public static void main(String[] args) {
        Mode[] values = {null, Mode.INHERIT, Mode.HIDDEN, Mode.READ_ONLY, Mode.JUMP};
        for (boolean enabled : new boolean[]{false, true}) {
            for (Mode global : values) {
                for (Mode shop : values) {
                    for (Mode tab : values) {
                        for (Mode entry : values) {
                            Mode[] nearestFirst = {entry, tab, shop, global};
                            Mode expected = !enabled || Arrays.asList(nearestFirst).contains(Mode.HIDDEN)
                                    ? Mode.HIDDEN
                                    : Arrays.stream(nearestFirst)
                                            .filter(mode -> mode != null && mode != Mode.INHERIT)
                                            .findFirst().orElse(Mode.READ_ONLY);
                            same(JeiPolicy.resolve(enabled, global, shop, tab, entry), expected,
                                    Arrays.toString(nearestFirst) + ", enabled=" + enabled);
                        }
                    }
                }
            }
        }
        same(Mode.fromName(null), Mode.INHERIT, "missing text");
        same(Mode.fromName("  Jump  "), Mode.JUMP, "case-insensitive input");
        same(Mode.fromName("Read_Only"), Mode.READ_ONLY, "mixed case");
        same(Mode.fromName("hidden"), Mode.HIDDEN, "explicit veto");
        same(Mode.fromName("inherit"), Mode.INHERIT, "explicit inheritance");
        same(Mode.fromName(""), Mode.HIDDEN, "malformed empty value");
        same(Mode.fromName("TYPO"), Mode.HIDDEN, "malformed mode");
        System.out.println("JeiPolicyChecks: " + checks + " checks passed");
    }

    private static void same(Mode actual, Mode expected, String label) {
        if (actual != expected) throw new AssertionError(label + ": expected " + expected + ", got " + actual);
        checks++;
    }
}
