package com.qshop.client;

import com.qshop.client.presentation.ShopUi;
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
    private QButton iconEditButton,iconSelectButton,iconClearButton,saveButton,cancelButton;
    private ShopAdminForm formal;
    private double formalScale=Double.NaN;
    private int formalCaption,formalSignature;
    private ShopSurfaceLayout.Clip[] formalIcon;
    private static final int[] FORM_SPEC={312,170,200,16,2,44,0,64};
    private static final int[] ROW_MIN={16,18,16,16},ROW_GAPS={0,1,1,2};
    private static Component[] formLabels(){return new Component[]{
        Component.translatable("qshop.gui.shop_name"),Component.translatable("qshop.gui.tab_icon"),Component.translatable("qshop.gui.shop_currency")};}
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
        ShopUi.retryWorkspace(this);formal=null;formalScale=Double.NaN;
        if(ShopSurface.active()){
            formalScale=QShopScreenInput.renderScale();
            formal=ShopAdminForm.fit(width,height,formalScale,FORM_SPEC,ROW_MIN,ROW_GAPS,0);
            if(formal==null||!measureFormal(formal,formalScale)){
                double fitted=ShopUi.nearestFittingScale(formalScale,QShopScreenInput.scaleBounds().maximum(),candidate->{
                    var trial=ShopAdminForm.fit(width,height,candidate,FORM_SPEC,ROW_MIN,ROW_GAPS,0);
                    return trial!=null&&measureFormal(trial,candidate);
                });
                if(Double.isFinite(fitted)){
                    com.qshop.config.QShopCommonConfig.setGuiScale(fitted);formalScale=QShopScreenInput.renderScale();
                    formal=ShopAdminForm.fit(width,height,formalScale,FORM_SPEC,ROW_MIN,ROW_GAPS,0);
                }
            }
            if(formal==null||!measureFormal(formal,formalScale)){formal=null;ShopUi.rejectWorkspace(this);}
            else formalSignature=ShopAdminForm.signature();
        }
        ShopLayoutDebug.beginScreen(ShopLayoutDebug.DebugScreen.SHOP_INFO);
        this.left = (this.width - formWidth()) / 2;
        this.top = (this.height - formHeight()) / 2;

        nameBox = new QEditBox(this.font, left + controlX() + 2, top+(ShopSurface.active()?38:28), (ShopSurface.active()?formWidth()-controlX()-16:164),14,Component.literal("")).allowSectionSign();
        nameBox.setMaxLength(64);
        nameBox.setBordered(false);
        nameBox.setValue(nameStr);
        nameBox.setResponder(s -> nameStr = s == null ? "" : s);
        addRenderableWidget(nameBox);

        iconSelectButton=addRenderableWidget(new QButton(left + itemActionX(), top+(ShopSurface.active()?61:48), 46, 14,
                Component.translatable("qshop.gui.select"), b -> openPicker(s -> icon = s)));
        iconEditButton = addRenderableWidget(new QButton(left + itemActionX() + 50, top+(ShopSurface.active()?61:48), 46, 14,
                Component.translatable("qshop.gui.edit_item"), b -> openNbtEditor()));
        iconEditButton.active = !icon.isEmpty();
        iconClearButton=addRenderableWidget(new QButton(left + itemActionX() + 100, top+(ShopSurface.active()?61:48), ShopSurface.active()?46:44,14,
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

        saveButton=addRenderableWidget(new QButton(left+(ShopSurface.active()?12:30), top+(ShopSurface.active()?formHeight()-26:106),ShopSurface.active()?(formWidth()-30)/2:90,16,
                Component.translatable("qshop.gui.save"), b -> save()));
        cancelButton=addRenderableWidget(new QButton(left+(ShopSurface.active()?18+(formWidth()-30)/2:130), top+(ShopSurface.active()?formHeight()-26:106),ShopSurface.active()?(formWidth()-30)/2:90,16,
                Component.translatable("qshop.gui.cancel"), b -> back()));
        if(formal!=null)bindFormal();
    }

    private boolean measureFormal(ShopAdminForm plan,double scale){
        int caption=plan.captionWidth(formLabels(),scale);
        var n=plan.caption(0,caption,60);var i=plan.caption(1,caption,120);var c=plan.caption(2,caption,60);
        if(n==null||i==null||c==null)return false;
        int action=1;for(String key:new String[]{"qshop.gui.select","qshop.gui.edit_item","qshop.gui.clear"})
            action=Math.max(action,ShopUi.textWidth(Component.translatable(key),"body",scale)+2*plan.gap());
        var icons=plan.iconActions(i[1],3,action);
        if(icons==null)return false;
        formalCaption=caption;formalIcon=icons;return true;
    }
    private void bindFormal(){
        ShopAdminForm.place(nameBox,formal.caption(0,formalCaption,60)[1]);
        ShopAdminForm.place(currencyBox,formal.caption(2,formalCaption,60)[1]);
        ShopAdminForm.place(iconSelectButton,formalIcon[1]);ShopAdminForm.place(iconEditButton,formalIcon[2]);ShopAdminForm.place(iconClearButton,formalIcon[3]);
        ShopAdminForm.place(saveButton,formal.action(0));ShopAdminForm.place(cancelButton,formal.action(1));
    }
    @Override protected void resolveContentGeometry(double scale){
        if(!ShopSurface.active()||formal==null)return;
        int signature=ShopAdminForm.signature();boolean changed=signature!=formalSignature;
        if(!changed&&scale==formalScale)return;
        var next=ShopAdminForm.fit(width,height,scale,FORM_SPEC,ROW_MIN,ROW_GAPS,0);
        if((next==null||!measureFormal(next,scale))&&changed){
            double fitted=ShopUi.nearestFittingScale(scale,QShopScreenInput.scaleBounds().maximum(),candidate->{
                var trial=ShopAdminForm.fit(width,height,candidate,FORM_SPEC,ROW_MIN,ROW_GAPS,0);
                return trial!=null&&measureFormal(trial,candidate);
            });
            if(Double.isFinite(fitted)){com.qshop.config.QShopCommonConfig.setGuiScale(fitted);scale=QShopScreenInput.renderScale();next=ShopAdminForm.fit(width,height,scale,FORM_SPEC,ROW_MIN,ROW_GAPS,0);}
        }
        if(next==null||!measureFormal(next,scale)){com.qshop.config.QShopCommonConfig.setGuiScale(formalScale);return;}
        formal=next;formalScale=scale;formalSignature=signature;bindFormal();
    }
    @Override protected int[] qshopGlassRects(){return ShopSurface.active()&&formal!=null?ShopAdminForm.pack(formal.frame()):super.qshopGlassRects();}
    private void renderFormal(GuiGraphics g,int mx,int my,float tick){
        formal.header(this,g,font,title,new int[0]);
        int ink=ShopSurface.ink("text",0xffffffff);Component[] labels=formLabels();
        for(int row=0;row<3;row++){var plan=formal.caption(row,formalCaption,row==1?120:60);ShopAdminForm.label(g,labels[row],plan[0],"body",ink);}
        ShopAdminForm.face(g,nameBox);ShopAdminForm.face(g,currencyBox);
        var iconRect=formalIcon[0];if(!icon.isEmpty())g.renderItem(icon,iconRect.x0(),iconRect.y0());
        if(!data.currencies.isEmpty()){
            String hint=data.currencies.stream().map(c->c.id).collect(java.util.stream.Collectors.joining(", "));
            Component info=Component.translatable("qshop.gui.available").append(": "+hint);
            ShopAdminForm.label(g,info,formal.row(3),"description",ShopSurface.ink("description",0xffcccccc));
            if(ShopSurfaceLayout.contains(formal.row(3),mx,my))renderQShopTooltip(g,java.util.List.of(info));
        }
        ShopTextures.renderWidgets(this,g,mx,my,tick);
        if(!icon.isEmpty()&&ShopSurfaceLayout.contains(iconRect,mx,my))renderQShopTooltip(g,icon);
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
        if(ShopSurface.active()&&formal!=null){renderFormal(g,mouseX,mouseY,partialTick);return;}
        if(!ShopSurface.active())ShopTextures.panelTab(g,left,top);
        else {
            if(!qshopGlassPainted())ShopSurface.surface(g,"panel",left,top,formWidth(),formHeight(),0);
            ShopSurface.surface(g,"divider_h",left+12,top+formHeight()-32,formWidth()-24,1,0);
        }

        ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.edit_shop"),left+LABEL_X,top+8,0xFFFFFF,left+formWidth()-6,"heading");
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
