package com.qshop.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;

/**
 * 使用 QShop 材质的滑块(1..max 整数取值)。
 */
public class QSlider extends AbstractSliderButton {

    private static final int KNOB_WIDTH = 8;
    private static final int KNOB_HEIGHT = 14;

    private final Runnable onChanged;
    private boolean handleDragging;
    private int currentMax=1;

    public QSlider(int x, int y, int w, int h, Runnable onChanged) {
        super(x, y, w, h, Component.literal(""), 0);
        this.onChanged = onChanged;
    }

    @Override
    protected void updateMessage() {
    }

    @Override
    protected void applyValue() {
        if (onChanged != null) {
            onChanged.run();
        }
    }

    public void setValueInt(int value, int max) {
        currentMax=max;
        this.value = ShopSurface.active()
                ? ShopSurfaceLayout.sliderFraction(value,max)
                : max <= 0 ? 0 : Math.max(0.0, Math.min(1.0, (double) value / max));
    }

    public int getValueInt(int max) {
        return ShopSurface.active()?ShopSurfaceLayout.sliderUnits(this.value,max):(int)Math.round(this.value*max);
    }

    /** 仅把手本体可交互；轨道空白区域点击不会跳转数值。 */
    @Override
    public boolean isMouseOver(double mouseX, double mouseY) {
        if(ShopSurface.active())return active&&visible&&mouseX>=getX()&&mouseX<getX()+width&&mouseY>=getY()&&mouseY<getY()+height;
        int knobX = getX() + (int) (this.value * (width - KNOB_WIDTH));
        int knobY = getY() + (height - KNOB_HEIGHT) / 2;
        return mouseX >= knobX && mouseX < knobX + KNOB_WIDTH
                && mouseY >= knobY && mouseY < knobY + KNOB_HEIGHT;
    }

    @Override
    public boolean keyPressed(int keyCode,int scanCode,int modifiers){
        if(ShopSurface.active()&&active&&visible&&(keyCode==262||keyCode==263)){
            setValueInt(ShopSurfaceLayout.boundedUnits((long)getValueInt(currentMax)+(keyCode==262?1L:-1L),currentMax),currentMax);
            applyValue();return true;
        }
        return super.keyPressed(keyCode,scanCode,modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0 || !isMouseOver(mouseX, mouseY)) {
            handleDragging = false;
            return false;
        }
        handleDragging = super.mouseClicked(mouseX, mouseY, button);
        return handleDragging;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (!handleDragging || button != 0) {
            return false;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        boolean wasDragging = handleDragging;
        handleDragging = false;
        if (!wasDragging) {
            return false;
        }
        super.mouseReleased(mouseX, mouseY, button);
        return true;
    }

    @Override
    public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if(com.qshop.client.presentation.ShopUi.slider(g,getX(),getY(),width,height,this.value,isFocused(),isMouseOver(mouseX,mouseY),handleDragging,active,4))return;
        ShopTextures.track(g, getX(), getY() + (height - 8) / 2, width);
        int knobX = getX() + (int) (this.value * (width - KNOB_WIDTH));
        ShopTextures.knob(g, knobX, getY() + (height - KNOB_HEIGHT) / 2, isMouseOver(mouseX, mouseY));
    }
}
