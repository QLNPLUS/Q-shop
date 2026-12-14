package com.qshop.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Renderable;

/** 26.4 has immutable physical frame coordinates. Match the QShop content matrix
 * and never let a pointer through an open modal or a clipped viewport. */
final class FrameInput {
    private FrameInput() {}

    static int local(int mouse, int dimension) {
        return mouse < 0 ? -10000 : QShopScreenInput.toLogicalCoordinate(mouse, dimension);
    }

    static void extract(Renderable widget, GuiGraphicsExtractor graphics, boolean suppressed) {
        if (suppressed) graphics.extractWithoutMouse(() -> widget.extractRenderState(graphics));
        else widget.extractRenderState(graphics);
    }
}
