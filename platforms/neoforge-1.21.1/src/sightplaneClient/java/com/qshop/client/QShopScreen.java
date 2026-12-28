package com.qshop.client;

import com.qshop.client.presentation.ShopUi;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Optional;

/** Base screen that scales only QShop content around the screen center. */
public abstract class QShopScreen extends Screen {

    private int tooltipMouseX;
    private int tooltipMouseY;
    private long lastFrameNanos;
    private float frameDeltaSec = 0.016f;
    private boolean screenGlassPainted;

    protected QShopScreen(Component title) {
        super(title);
    }

    /** Logical width occupied by this screen's QShop content before local scaling. */
    protected int qshopContentWidth() {
        return 250;
    }

    /** Logical height occupied by this screen's QShop content before local scaling. */
    protected int qshopContentHeight() {
        return 200;
    }

    /** Actual logical outer frames before QShop's local transform. The optional
     * renderer samples these independent parts just once in native screen space. */
    protected int[] qshopGlassRects(){
        int w=qshopContentWidth(),h=qshopContentHeight();
        return new int[]{(width-w)/2,(height-h)/2,w,h};
    }
    protected final boolean qshopGlassPainted(){return screenGlassPainted;}

    /** Consumers can resolve new geometry before drawing and before native input.
     * The default keeps every original QShop screen unchanged. */
    protected void resolveContentGeometry(double scale) {}

    private int[] actualGlassRects(double scale){
        return ShopUi.projectScreenRects(width,height,scale,qshopGlassRects());
    }

    @Override
    public final void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Keep the QShop background at its normal size; only QShop content uses the local matrix.
        ShopTextures.background(graphics, this.width, this.height);

        tooltipMouseX = mouseX;
        tooltipMouseY = mouseY;

        long now = System.nanoTime();
        frameDeltaSec = lastFrameNanos == 0L
                ? 0.016f
                : Mth.clamp((now - lastFrameNanos) / 1_000_000_000.0f, 0.0f, 0.05f);
        lastFrameNanos = now;

        double scale = QShopScreenInput.renderScale();
        resolveContentGeometry(scale);
        scale=QShopScreenInput.renderScale(); // Rejected zoom may restore last committed coefficient.
        screenGlassPainted=ShopSurface.active()&&ShopUi.panelGlass(graphics,width,height,actualGlassRects(scale));
        int logicalMouseX=(int)Math.floor(toLogicalCoordinate(mouseX,width));
        int logicalMouseY=(int)Math.floor(toLogicalCoordinate(mouseY,height));
        graphics.pose().pushPose();
        graphics.pose().translate(width / 2.0D, height / 2.0D, 0.0D);
        graphics.pose().scale((float) scale, (float) scale, 1.0F);
        graphics.pose().translate(-width / 2.0D, -height / 2.0D, 0.0D);
        try {
            renderContent(graphics, logicalMouseX, logicalMouseY, partialTick);
        } finally {
            graphics.pose().popPose();
            screenGlassPainted=false;
        }
    }

    /**
     * Renders a QShop tooltip in Minecraft's normal GUI coordinate system.
     * QShop content is rendered under a centered local scale, but tooltips must
     * keep their native size and use the physical mouse position so Minecraft's
     * edge-clamping logic can place them inside the window.
     */
    protected final void renderQShopTooltip(GuiGraphics graphics, ItemStack stack) {
        renderUnscaled(() -> graphics.renderTooltip(this.font, stack, tooltipMouseX, tooltipMouseY), graphics);
    }

    /** Renders a text tooltip without inheriting QShop's local content scale. */
    protected final void renderQShopTooltip(GuiGraphics graphics, List<Component> lines) {
        renderUnscaled(() -> {
            if(!ShopUi.tooltip(graphics,this.font,lines,tooltipMouseX,tooltipMouseY,width,height))
                graphics.renderTooltip(this.font,lines,Optional.empty(),tooltipMouseX,tooltipMouseY);
        }, graphics);
    }

    private void renderUnscaled(Runnable renderer, GuiGraphics graphics) {
        double scale = QShopScreenInput.renderScale();
        graphics.pose().pushPose();
        try {
            if (Double.isFinite(scale) && scale > 0.0D && Math.abs(scale - 1.0D) > 0.0001D) {
                double centerX = width / 2.0D;
                double centerY = height / 2.0D;
                graphics.pose().translate(centerX, centerY, 0.0D);
                graphics.pose().scale((float) (1.0D / scale), (float) (1.0D / scale), 1.0F);
                graphics.pose().translate(-centerX, -centerY, 0.0D);
            }
            renderer.run();
        } finally {
            graphics.pose().popPose();
        }
    }

    /** Real-time seconds elapsed since the previous rendered frame (clamped for smooth animations). */
    protected final float frameDeltaSeconds() {
        return frameDeltaSec;
    }

    /** Frame-rate-independent exponential smoothing for pixel scroll animations. */
    protected static float smoothApproach(float current, float target, float dtSec, float speed, float snapEpsilon) {
        if (Math.abs(target - current) <= snapEpsilon) {
            return target;
        }
        float alpha = 1.0f - (float) Math.exp(-speed * Math.max(0.0f, dtSec));
        float next = current + (target - current) * alpha;
        return Math.abs(target - next) <= snapEpsilon ? target : next;
    }

    /** Converts a mouse wheel delta into a smooth pixel scroll delta while preserving fractional trackpad scrolls. */
    protected static int scrollDeltaPixels(double wheelDelta, int pixelsPerNotch) {
        if (wheelDelta == 0.0D || pixelsPerNotch <= 0) {
            return 0;
        }
        int px = (int) Math.round(wheelDelta * pixelsPerNotch);
        if (px == 0) {
            return wheelDelta > 0.0D ? 1 : -1;
        }
        return px;
    }

    /** Renders QShop components in the local logical coordinate system. */
    protected void renderContent(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public final boolean mouseClicked(double mouseX, double mouseY, int button) {
        resolveContentGeometry(QShopScreenInput.renderScale());
        return mouseClickedContent(toLogicalCoordinate(mouseX, width),
                toLogicalCoordinate(mouseY, height), button);
    }

    protected boolean mouseClickedContent(double mouseX, double mouseY, int button) {
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public final boolean mouseDragged(double mouseX, double mouseY, int button,
                                      double dragX, double dragY) {
        double scale = QShopScreenInput.renderScale();
        resolveContentGeometry(scale);
        scale=QShopScreenInput.renderScale();
        return mouseDraggedContent(toLogicalCoordinate(mouseX, width),
                toLogicalCoordinate(mouseY, height), button, dragX / scale, dragY / scale);
    }

    protected boolean mouseDraggedContent(double mouseX, double mouseY, int button,
                                          double dragX, double dragY) {
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public final boolean mouseReleased(double mouseX, double mouseY, int button) {
        resolveContentGeometry(QShopScreenInput.renderScale());
        return mouseReleasedContent(toLogicalCoordinate(mouseX, width),
                toLogicalCoordinate(mouseY, height), button);
    }

    protected boolean mouseReleasedContent(double mouseX, double mouseY, int button) {
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public final boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        if (QShopScreenInput.handleScaleWheel(deltaY, Screen.hasShiftDown())) {
            resolveContentGeometry(QShopScreenInput.renderScale());
            return true;
        }
        resolveContentGeometry(QShopScreenInput.renderScale());
        return mouseScrolledContent(toLogicalCoordinate(mouseX, width),
                toLogicalCoordinate(mouseY, height), deltaX, deltaY);
    }

    protected boolean mouseScrolledContent(double mouseX, double mouseY,
                                           double deltaX, double deltaY) {
        return super.mouseScrolled(mouseX, mouseY, deltaX, deltaY);
    }

    @Override
    public final void mouseMoved(double mouseX, double mouseY) {
        super.mouseMoved(toLogicalCoordinate(mouseX, width), toLogicalCoordinate(mouseY, height));
    }

    private static double toLogicalCoordinate(double coordinate, int viewportSize) {
        if(ShopSurface.active()){
            double logical=ShopUi.logicalCoordinate(coordinate,viewportSize,QShopScreenInput.renderScale());
            if(Double.isFinite(logical))return logical;
        }
        return QShopScreenInput.toLogicalCoordinate(coordinate,viewportSize);
    }
}
