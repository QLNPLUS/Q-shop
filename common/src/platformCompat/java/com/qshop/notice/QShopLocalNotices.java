package com.qshop.notice;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;

/** Loaded only by the client UI. Old, absent or disabled Bubble keeps the original local display path. */
public final class QShopLocalNotices {
    private QShopLocalNotices() {}
    private static final Method ACCEPT = findReceiver();

    private static Method findReceiver() {
        try {
            Class<?> type = Class.forName("com.bubbleanyway.api.client.BusinessNotices", false,
                    QShopLocalNotices.class.getClassLoader());
            Method method = type.getMethod("tryAccept", Object.class);
            return method.getReturnType() == boolean.class && Modifier.isStatic(method.getModifiers()) ? method : null;
        } catch (ReflectiveOperationException | LinkageError | SecurityException unavailable) {
            return null;
        }
    }

    public static void show(Component original, Consumer<Component> nativeDisplay) {
        if (ACCEPT != null) {
            try {
                if (Boolean.TRUE.equals(ACCEPT.invoke(null, QShopNotices.mark(original)))) return;
            } catch (ReflectiveOperationException | LinkageError | IllegalArgumentException unavailable) {
                // Fail open: do not lose a player's error message.
            }
        }
        nativeDisplay.accept(original);
    }
}
