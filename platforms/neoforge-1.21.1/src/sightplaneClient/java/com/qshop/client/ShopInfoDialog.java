package com.qshop.client;

import com.qshop.net.EditShopInfoPacket;
import com.qshop.net.OpenShopPacket;
import com.qshop.net.QShopNetwork;
import com.qshop.util.QLang;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.function.Consumer;

/**
 * 编辑商店信息:显示名 + 图标 + 默认货币(编辑模式下,在 tab 栏顶部右键商店名呼出)。
 * 支持 § 颜色代码,保存后商店名/标题立即生效。
 */
public class ShopInfoDialog extends QShopScreen {

    private static final int GUI_W = 250;
    private int formWidth(){return ShopSurface.active()?312:GUI_W;}
    private static final int GUI_H = 200;
    private int formHeight(){return ShopSurface.active()?170:GUI_H;}
    private static final int LABEL_X = 12;
    private static final int CONTROL_X = 72;
    private int controlX(){return ShopSurface.active()?104:CONTROL_X;}
    private static final int ITEM_ACTION_X = 94;
    private int itemActionX(){return ShopSurface.active()?126:ITEM_ACTION_X;}

    private final OpenShopPacket data;
    /** 原始显示名（可能是 lang: 键或空）；编辑框显示本地化文本，未改动时存回原值 */
    private final String rawName;
    private final String initialName;
    private int left;
    private int top;
    private EditBox nameBox;
    private EditBox currencyBox;
    private QButton iconEditButton;
    private ItemStack icon = ItemStack.EMPTY;
    // 状态字段:从选择器返回时 init() 重建控件,用字段恢复,避免输入丢失
    private String nameStr = "";
    private String currencyStr = "";

    public ShopInfoDialog(OpenShopPacket data) {
        super(Component.translatable("qshop.gui.edit_shop"));
        this.data = data;
        this.rawName = data.shopName == null ? "" : data.shopName;
        this.initialName = QLang.text(this.rawName, "qshop.shop." + data.shopId, data.shopId);
        this.nameStr = this.initialName;
        this.icon = data.icon.copy();
        this.currencyStr = data.shopCurrency == null ? "" : data.shopCurrency;
    }

    @Override
    protected int qshopContentWidth() {
        return formWidth();
    }

    @Override
    protected int qshopContentHeight() {
        return formHeight();
    }

    @Override
    protected void init() {
        ShopLayoutDebug.beginScreen(ShopLayoutDebug.DebugScreen.SHOP_INFO);
        this.left = (this.width - formWidth()) / 2;
        this.top = (this.height - formHeight()) / 2;

        nameBox = new QEditBox(this.font, left + controlX() + 2, top+(ShopSurface.active()?38:28), (ShopSurface.active()?formWidth()-controlX()-16:164),14,Component.literal("")).allowSectionSign();
        nameBox.setMaxLength(64);
        nameBox.setBordered(false);
        nameBox.setValue(nameStr);
        nameBox.setResponder(s -> nameStr = s == null ? "" : s);
        addRenderableWidget(nameBox);

        addRenderableWidget(new QButton(left + itemActionX(), top+(ShopSurface.active()?61:48), 46, 14,
                Component.translatable("qshop.gui.select"), b -> openPicker(s -> icon = s)));
        iconEditButton = addRenderableWidget(new QButton(left + itemActionX() + 50, top+(ShopSurface.active()?61:48), 46, 14,
                Component.translatable("qshop.gui.edit_item"), b -> openNbtEditor()));
        iconEditButton.active = !icon.isEmpty();
        addRenderableWidget(new QButton(left + itemActionX() + 100, top+(ShopSurface.active()?61:48), ShopSurface.active()?46:44,14,
                Component.translatable("qshop.gui.clear"), b -> {
                    icon = ItemStack.EMPTY;
                    iconEditButton.active = false;
                }));

        currencyBox = new QEditBox(this.font, left + controlX() + 2, top+(ShopSurface.active()?84:72), (ShopSurface.active()?formWidth()-controlX()-16:164),14,Component.literal(""));
        currencyBox.setMaxLength(32);
        currencyBox.setBordered(false);
        currencyBox.setValue(currencyStr);
        currencyBox.setResponder(s -> currencyStr = s == null ? "" : s);
        addRenderableWidget(currencyBox);

        addRenderableWidget(new QButton(left+(ShopSurface.active()?12:30), top+(ShopSurface.active()?formHeight()-26:106),ShopSurface.active()?(formWidth()-30)/2:90,16,
                Component.translatable("qshop.gui.save"), b -> save()));
        addRenderableWidget(new QButton(left+(ShopSurface.active()?18+(formWidth()-30)/2:130), top+(ShopSurface.active()?formHeight()-26:106),ShopSurface.active()?(formWidth()-30)/2:90,16,
                Component.translatable("qshop.gui.cancel"), b -> back()));
    }

    private void openPicker(Consumer<ItemStack> setter) {
        Minecraft.getInstance().setScreen(new ItemPickerScreen(this, setter::accept));
    }

    private void openNbtEditor() {
        if (!icon.isEmpty()) {
            Minecraft.getInstance().setScreen(new ItemNbtScreen(this, icon, stack -> icon = stack));
        }
    }

    private void back() {
        Minecraft.getInstance().setScreen(new ShopScreen(data, 0, true, data.activeTab));
    }

    private void save() {
        String newName = nameStr.equals(initialName) ? rawName : nameStr;
        QShopNetwork.sendToServer(new EditShopInfoPacket(data.shopId, newName, icon, currencyStr));
        back();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (nameBox.isFocused() && nameBox.keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }
        if (currencyBox.isFocused() && currencyBox.keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (nameBox.isFocused() && nameBox.charTyped(codePoint, modifiers)) {
            return true;
        }
        if (currencyBox.isFocused() && currencyBox.charTyped(codePoint, modifiers)) {
            return true;
        }
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    protected boolean mouseClickedContent(double mouseX, double mouseY, int button) {
        nameBox.setFocused(false);
        currencyBox.setFocused(false);
        if (nameBox.mouseClicked(mouseX, mouseY, button)) {
            nameBox.setFocused(true);
            return true;
        }
        if (currencyBox.mouseClicked(mouseX, mouseY, button)) {
            currencyBox.setFocused(true);
            return true;
        }
        return super.mouseClickedContent(mouseX, mouseY, button);
    }

    @Override
    protected void renderContent(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if(!ShopSurface.active())ShopTextures.panelTab(g,left,top);
        else {
            if(!qshopGlassPainted())ShopSurface.surface(g,"panel",left,top,formWidth(),formHeight(),0);
            ShopSurface.surface(g,"divider_h",left+12,top+formHeight()-32,formWidth()-24,1,0);
        }

        if(ShopSurface.active()){
            var band=ShopSurface.adminMasthead(g,left,top,formWidth(),LABEL_X,nameBox.getY()-1,new int[0]);
            ShopSurface.paintAdminMasthead(g,font,Component.translatable("qshop.gui.edit_shop"),band,new int[0]);
        }else ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.edit_shop"), left + LABEL_X, top + 8, 0xFFFFFF,left+formWidth()-6,"heading");
        ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.shop_name"), left + LABEL_X, top+(ShopSurface.active()?39:29), 0xFFFFFF,left+formWidth()-6,"body");
        ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.tab_icon"), left + LABEL_X, top+(ShopSurface.active()?64:51), 0xFFFFFF,left+formWidth()-6,"body");
        ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.shop_currency"), left + LABEL_X, top+(ShopSurface.active()?85:73), 0xFFFFFF,left+formWidth()-6,"body");

        // 图标(不画 slot 背景)
        if (!icon.isEmpty()) {
            g.renderItem(icon,left+controlX()+2,top+(ShopSurface.active()?61:48));
        }

        ShopTextures.input(g, left + controlX(), top+(ShopSurface.active()?37:27), (ShopSurface.active()?formWidth()-controlX()-12:168),12,nameBox.isFocused());
        ShopTextures.input(g, left + controlX(), top+(ShopSurface.active()?83:71), (ShopSurface.active()?formWidth()-controlX()-12:168),12,currencyBox.isFocused());

        // 可用货币提示
        if (!data.currencies.isEmpty()) {
            String hint = data.currencies.stream()
                    .map(c -> c.id)
                    .collect(java.util.stream.Collectors.joining(", "));
            ShopSurface.form(this,g,this.font,Component.literal(Component.translatable("qshop.gui.available").getString() + ": " + hint),
                    left + LABEL_X, top+(ShopSurface.active()?105:89), 0xFFFFFF,left+formWidth()-6,"description");
        }

        ShopTextures.renderWidgets(this, g, mouseX, mouseY, partialTick);

        if (!icon.isEmpty() && mouseX >= left + controlX() && mouseX < left + controlX() + 20
                && mouseY>=top+(ShopSurface.active()?61:48)&&mouseY<top+(ShopSurface.active()?81:68)) {
            renderQShopTooltip(g, icon);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
