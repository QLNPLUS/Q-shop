package com.qshop.api;

import static com.qshop.api.RequesterVisibility.Mode.HIDDEN;
import static com.qshop.api.RequesterVisibility.Mode.INHERIT;
import static com.qshop.api.RequesterVisibility.Mode.SHOWN;

public final class RequesterVisibilityChecks {
    private static int checks;

    public static void main(String[] args) {
        var values = new RequesterVisibility.Mode[]{INHERIT, SHOWN, HIDDEN, null};
        for (var shop : values) for (var tab : values) for (var entry : values) {
            check(RequesterVisibility.shown(shop, tab, entry) ==
                    (visible(shop) && visible(tab) && visible(entry)), "hard ancestor veto");
        }
        for (String raw : new String[]{"", "typo", "false", "read_only", null}) {
            check(RequesterVisibility.Mode.fromName(raw) == HIDDEN, "malformed configuration closes access");
        }
        check(RequesterVisibility.Mode.fromName(" shown ") == SHOWN, "case and whitespace");
        check(RequesterVisibility.Mode.fromName("inherit") == INHERIT, "inherit encoding");
        check(RequesterVisibility.Mode.fromName("Hidden") == HIDDEN, "hidden encoding");
        for (boolean online : new boolean[]{false, true}) {
            check(RequesterVisibility.requirementsPass(false, online, () -> {
                throw new AssertionError("unguarded offers must not query any provider");
            }), "backward-compatible unguarded");
        }
        check(!RequesterVisibility.requirementsPass(true, false, () -> {
            throw new AssertionError("offline guards must not read guessed entitlement");
        }), "offline gated fails closed");
        check(RequesterVisibility.requirementsPass(true, true, () -> true), "live native gate passed");
        check(!RequesterVisibility.requirementsPass(true, true, () -> false), "live native gate failed");
        check(!RequesterVisibility.shown(HIDDEN, INHERIT, SHOWN), "explicit shown never overrides parent");
        System.out.println("RequesterVisibilityChecks: " + checks + " checks passed");
    }

    private static boolean visible(RequesterVisibility.Mode mode) {
        return mode == INHERIT || mode == SHOWN;
    }

    private static void check(boolean value, String reason) {
        checks++;
        if (!value) throw new AssertionError(reason);
    }
}
