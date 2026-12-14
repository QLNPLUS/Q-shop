package com.qshop.client;

import net.minecraft.client.input.KeyEvent;

/** Preserve the platform's second key field when forwarding a key to a child. */
final class NativeKeys {
    private NativeKeys() {}

    static int secondary(KeyEvent event) { return event.keycode(); }

    static KeyEvent event(int key, int secondary, int modifiers) {
        return new KeyEvent(key, secondary, modifiers, false);
    }
}
