package com.qshop.client;

import com.qshop.client.presentation.ShopUi;
import com.qshop.net.EditTabPacket;
import com.qshop.net.OpenShopPacket;
import com.qshop.net.QShopNetwork;
import com.qshop.net.RemoveTabPacket;
import com.qshop.util.QLang;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * 编辑子商店(tab)的名字、图标与任务/阶段要求(图标类似交易条目的展示物品,通过物品选择器选取)。
 */
public class TabEditDialog extends QShopScreen {

    private static final int GUI_W = 250;
    private int formWidth(){return ShopSurface.active()?312:GUI_W;}
    private static final int GUI_H = 220;
    private int formHeight(){return ShopSurface.active()?248:GUI_H;}
    private static final int LABEL_X = 12;
    private static final int CONTROL_X = 72;
    private int controlX(){return ShopSurface.active()?104:CONTROL_X;}
    private static final int ITEM_ACTION_X = 94;
    private int itemActionX(){return ShopSurface.active()?126:ITEM_ACTION_X;}

    private final OpenShopPacket data;
    private final int tabIndex;
    private final com.qshop.net.ClientTab tab;
    private int left;
    private int top;
    private EditBox nameBox;
    private EditBox descBox;
    private EditBox questsBox;
    private EditBox stagesBox;
    private EditBox stageDescriptionsBox;
    private QButton iconEditButton,iconSelectButton,iconClearButton,deleteButton,saveButton,cancelButton;
    private QCheckbox visibilityBox,emptyBox;
    private ShopAdminForm formal;
    private double formalScale=Double.NaN;
    private int formalCaption,formalSignature;
    private ShopSurfaceLayout.Clip[] formalIcon;
    private static final int[] FORM_SPEC={312,248,200,16,3,40,0,112};
    private static final int[] ROW_MIN={16,18,16,16,16,16,14,14},ROW_GAPS={0,1,1,1,1,1,2,1};
    private static Component[] formLabels(){return new Component[]{
        Component.translatable("qshop.gui.tab_name"),Component.translatable("qshop.gui.tab_icon"),Component.translatable("qshop.gui.req_quests"),
        Component.translatable("qshop.gui.req_stages"),Component.translatable("qshop.gui.stage_descriptions"),Component.translatable("qshop.gui.tab_desc")};}
    private ItemStack icon = ItemStack.EMPTY;
    // 状态字段:从选择器/详情子窗口返回时 init() 会重建控件,必须用字段恢复输入,避免丢失
    /** 原始名称（可能是 lang: 键或空）；编辑框显示本地化文本，未改动时存回原值 */
    private final String rawName;
    private final String initialName;
    private String nameStr = "";
    private String descStr = "";
    private String questsStr = "";
    private String stagesStr = "";
    private String stageDescriptionsStr = "";
    private boolean showWhenRequirementsNotMet = false;
    private boolean hideWhenEmpty = true;

    public TabEditDialog(OpenShopPacket data, int tabIndex) {
        super(Component.translatable("qshop.gui.edit_tab"));
        this.data = data;
        this.tabIndex = tabIndex;
        this.tab = data.tabs.stream().filter(t -> t.serverIndex == tabIndex).findFirst().orElse(null);
        String rawName = "";
        if (this.tab != null) {
            this.icon = this.tab.icon.copy();
            rawName = tab.name == null ? "" : tab.name;
            this.descStr = tab.description == null ? "" : tab.description;
            this.questsStr = String.join(",", tab.requiredQuests);
            this.stagesStr = String.join(",", tab.requiredStages);
            this.stageDescriptionsStr = String.join(",", tab.requiredStageDescriptions);
            this.showWhenRequirementsNotMet = tab.showWhenRequirementsNotMet;
            this.hideWhenEmpty = tab.hideWhenEmpty;
        }
        this.rawName = rawName;
        // 名称为空时界面回退到商店名；编辑框显示同样的文本，未改动时保留原始空值
        this.initialName = rawName.isEmpty()
                ? QLang.text(data.shopName, "qshop.shop." + data.shopId, data.shopId)
                : QLang.text(rawName, null, rawName);
        this.nameStr = this.initialName;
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
            formalScale=QShopScreenInput.renderScale();formal=ShopAdminForm.fit(width,height,formalScale,FORM_SPEC,ROW_MIN,ROW_GAPS,0);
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
        ShopLayoutDebug.beginScreen(ShopLayoutDebug.DebugScreen.TAB_SETTINGS);
        this.left = (this.width - formWidth()) / 2;
        this.top = (this.height - formHeight()) / 2;
        if (tab == null) {
            Minecraft.getInstance().setScreen(new ShopScreen(data, 0, true, data.activeTab));
            return;
        }
        rebuildTabWidgets();
    }

    private void rebuildTabWidgets() {
        clearWidgets();

        nameBox = new QEditBox(this.font,
                tx(ShopLayoutDebug.TabWidget.NAME_ROW, left + controlX() + 2),
                ty(ShopLayoutDebug.TabWidget.NAME_ROW, top + 28),
                (ShopSurface.active()?formWidth()-controlX()-16:164),14,Component.literal("")).allowSectionSign();
        nameBox.setMaxLength(32);
        nameBox.setBordered(false);
        nameBox.setValue(nameStr);
        nameBox.setResponder(s -> nameStr = s == null ? "" : s);
        addRenderableWidget(nameBox);

        // 任务/阶段要求(逗号分隔多个;子商店未满足时非编辑玩家看不到该子商店)
        questsBox = new QEditBox(this.font,
                tx(ShopLayoutDebug.TabWidget.QUESTS_ROW, left + controlX() + 2),
                ty(ShopLayoutDebug.TabWidget.QUESTS_ROW, top + 68),
                (ShopSurface.active()?formWidth()-controlX()-16:164),14,Component.literal("")).allowSectionSign();
        questsBox.setMaxLength(200);
        questsBox.setBordered(false);
        questsBox.setValue(questsStr);
        questsBox.setResponder(s -> questsStr = s == null ? "" : s);
        addRenderableWidget(questsBox);
        stagesBox = new QEditBox(this.font,
                tx(ShopLayoutDebug.TabWidget.STAGES_ROW, left + controlX() + 2),
                ty(ShopLayoutDebug.TabWidget.STAGES_ROW, top + 86),
                (ShopSurface.active()?formWidth()-controlX()-16:164),14,Component.literal("")).allowSectionSign();
        stagesBox.setMaxLength(200);
        stagesBox.setBordered(false);
        stagesBox.setValue(stagesStr);
        stagesBox.setResponder(s -> stagesStr = s == null ? "" : s);
        addRenderableWidget(stagesBox);

        // 阶段描述按 requiredStages 的索引对应,逗号分隔多个描述
        stageDescriptionsBox = new QEditBox(this.font,
                tx(ShopLayoutDebug.TabWidget.STAGE_DESCRIPTIONS_ROW, left + controlX() + 2),
                ty(ShopLayoutDebug.TabWidget.STAGE_DESCRIPTIONS_ROW, top + 104),
                (ShopSurface.active()?formWidth()-controlX()-16:164),14,Component.literal("")).allowSectionSign();
        stageDescriptionsBox.setMaxLength(500);
        stageDescriptionsBox.setBordered(false);
        stageDescriptionsBox.setValue(stageDescriptionsStr);
        stageDescriptionsBox.setResponder(s -> stageDescriptionsStr = s == null ? "" : s);
        addRenderableWidget(stageDescriptionsBox);

        // 描述(悬停在子商店 tab 上时以 tooltip 显示;支持 \n 换行)
        descBox = new QEditBox(this.font,
                tx(ShopLayoutDebug.TabWidget.DESCRIPTION_ROW, left + controlX() + 2),
                ty(ShopLayoutDebug.TabWidget.DESCRIPTION_ROW, top + 122),
                (ShopSurface.active()?formWidth()-controlX()-16:164),14,Component.literal("")).allowSectionSign();
        descBox.setMaxLength(500);
        descBox.setBordered(false);
        descBox.setValue(descStr);
        descBox.setResponder(s -> descStr = s == null ? "" : s);
        addRenderableWidget(descBox);

        iconSelectButton=addRenderableWidget(new QButton(
                tx(ShopLayoutDebug.TabWidget.ICON_ROW, left + itemActionX()),
                ty(ShopLayoutDebug.TabWidget.ICON_ROW, top + 48), 46, 14,
                Component.translatable("qshop.gui.select"), b -> openPicker(s -> icon = s)));
        iconEditButton = addRenderableWidget(new QButton(
                tx(ShopLayoutDebug.TabWidget.ICON_ROW, left + itemActionX() + 50),
                ty(ShopLayoutDebug.TabWidget.ICON_ROW, top + 48), 46, 14,
                Component.translatable("qshop.gui.edit_item"), b -> openNbtEditor()));
        iconEditButton.active = !icon.isEmpty();
        iconClearButton=addRenderableWidget(new QButton(
                tx(ShopLayoutDebug.TabWidget.ICON_ROW, left + itemActionX() + 100),
                ty(ShopLayoutDebug.TabWidget.ICON_ROW, top + 48), ShopSurface.active()?46:44,14,
                Component.translatable("qshop.gui.clear"), b -> {
                    icon = ItemStack.EMPTY;
                    iconEditButton.active = false;
                }));

        visibilityBox=addRenderableWidget(new QCheckbox(
                tx(ShopLayoutDebug.TabWidget.VISIBILITY_ROW, left + LABEL_X),
                ty(ShopLayoutDebug.TabWidget.VISIBILITY_ROW, top + 140),
                Component.translatable("qshop.gui.show_tab_when_unmet"), showWhenRequirementsNotMet,
                v -> showWhenRequirementsNotMet = v));

        emptyBox=addRenderableWidget(new QCheckbox(
                tx(ShopLayoutDebug.TabWidget.EMPTY_CONTENT_ROW, left + LABEL_X),
                ty(ShopLayoutDebug.TabWidget.EMPTY_CONTENT_ROW, top + 157),
                Component.translatable("qshop.gui.hide_tab_when_empty"), hideWhenEmpty,
                v -> hideWhenEmpty = v));

        deleteButton=addRenderableWidget(new QButton(
                tx(ShopLayoutDebug.TabWidget.DELETE_BUTTON, left + 12),
                ty(ShopLayoutDebug.TabWidget.DELETE_BUTTON, top+(ShopSurface.active()?formHeight()-48:176)), ShopSurface.active()?(formWidth()-30)/2:110,16,
                Component.translatable("qshop.gui.delete_tab"), b -> {
                    // 用服务端子商店序号发送(隐藏过滤后可见序号会错位)
                    QShopNetwork.sendToServer(new RemoveTabPacket(data.shopId, tab.serverIndex));
                    back();
                }));
        saveButton=addRenderableWidget(new QButton(
                tx(ShopLayoutDebug.TabWidget.SAVE_BUTTON, left+(ShopSurface.active()?18+(formWidth()-30)/2:128)),
                ty(ShopLayoutDebug.TabWidget.SAVE_BUTTON, top+(ShopSurface.active()?formHeight()-48:176)), ShopSurface.active()?(formWidth()-30)/2:110,16,
                Component.translatable("qshop.gui.save"), b -> save()));
        cancelButton=addRenderableWidget(new QButton(
                tx(ShopLayoutDebug.TabWidget.CANCEL_BUTTON, left + 12),
                ty(ShopLayoutDebug.TabWidget.CANCEL_BUTTON, top+(ShopSurface.active()?formHeight()-26:198)), ShopSurface.active()?formWidth()-24:226,16,
                Component.translatable("qshop.gui.cancel"), b -> back()));
        if(formal!=null)bindFormal();
    }

    private boolean measureFormal(ShopAdminForm plan,double scale){
        int caption=plan.captionWidth(formLabels(),scale);
        for(int row=0;row<6;row++)if(plan.caption(row,caption,row==1?120:60)==null)return false;
        int action=1;for(String key:new String[]{"qshop.gui.select","qshop.gui.edit_item","qshop.gui.clear"})
            action=Math.max(action,ShopUi.textWidth(Component.translatable(key),"body",scale)+2*plan.gap());
        var icons=plan.iconActions(plan.caption(1,caption,120)[1],3,action);
        if(icons==null)return false;
        formalCaption=caption;formalIcon=icons;return true;
    }
    private void bindFormal(){
        EditBox[] fields={nameBox,questsBox,stagesBox,stageDescriptionsBox,descBox};
        int[] rows={0,2,3,4,5};
        for(int i=0;i<fields.length;i++)ShopAdminForm.place(fields[i],formal.caption(rows[i],formalCaption,60)[1]);
        ShopAdminForm.place(iconSelectButton,formalIcon[1]);ShopAdminForm.place(iconEditButton,formalIcon[2]);ShopAdminForm.place(iconClearButton,formalIcon[3]);
        ShopAdminForm.place(visibilityBox,formal.row(6));ShopAdminForm.place(emptyBox,formal.row(7));
        ShopAdminForm.place(deleteButton,formal.action(0));ShopAdminForm.place(saveButton,formal.action(1));ShopAdminForm.place(cancelButton,formal.action(2));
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
        Component[] labels=formLabels();int ink=ShopSurface.ink("text",0xffffffff);
        for(int row=0;row<6;row++)ShopAdminForm.label(g,labels[row],formal.caption(row,formalCaption,row==1?120:60)[0],"body",ink);
        for(EditBox field:editBoxes())ShopAdminForm.face(g,field);
        var r=formalIcon[0];if(!icon.isEmpty())g.renderItem(icon,r.x0(),r.y0());
        ShopTextures.renderWidgets(this,g,mx,my,tick);
        if(!icon.isEmpty()&&ShopSurfaceLayout.contains(r,mx,my))renderQShopTooltip(g,icon);
    }

    private int tx(ShopLayoutDebug.TabWidget widget, int normalX) {
        return ShopLayoutDebug.x(widget, normalX);
    }

    private int ty(ShopLayoutDebug.TabWidget widget, int normalY) {
        return ShopLayoutDebug.y(widget, normalY);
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
        QShopNetwork.sendToServer(new EditTabPacket(data.shopId, tab.serverIndex, newName, descStr, icon,
                splitList(questsStr), splitList(stagesStr), splitStageDescriptions(stageDescriptionsStr),
                showWhenRequirementsNotMet, hideWhenEmpty));
        back();
    }

    private static List<String> splitList(String s) {
        List<String> out = new ArrayList<>();
        if (s == null) {
            return out;
        }
        for (String part : s.split(",")) {
            if (!part.isBlank()) {
                out.add(part.trim());
            }
        }
        return out;
    }

    /** 阶段描述保留中间空位,以便空描述回退到对应阶段名。 */
    private static List<String> splitStageDescriptions(String s) {
        List<String> out = new ArrayList<>();
        if (s == null || s.isEmpty()) {
            return out;
        }
        for (String part : s.split(",", -1)) {
            out.add(part.trim());
        }
        while (!out.isEmpty() && out.get(out.size() - 1).isEmpty()) {
            out.remove(out.size() - 1);
        }
        return out;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_F8 && ShopLayoutDebug.isConfiguredEnabled()) {
            ShopLayoutDebug.toggle();
            rebuildTabWidgets();
            return true;
        }
        if (ShopLayoutDebug.isEnabled() && !hasFocusedBox()) {
            if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_TAB) {
                ShopLayoutDebug.selectNext((modifiers & org.lwjgl.glfw.GLFW.GLFW_MOD_SHIFT) != 0);
                return true;
            }
            int step = (modifiers & org.lwjgl.glfw.GLFW.GLFW_MOD_ALT) != 0 ? 1 : 5;
            int dx = 0;
            int dy = 0;
            if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT) dx = -step;
            if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT) dx = step;
            if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_UP) dy = -step;
            if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN) dy = step;
            if (dx != 0 || dy != 0) {
                ShopLayoutDebug.moveSelected(dx, dy);
                rebuildTabWidgets();
                return true;
            }
        }
        if (nameBox.isFocused() && nameBox.keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }
        if (descBox.isFocused() && descBox.keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }
        if (questsBox.isFocused() && questsBox.keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }
        if (stagesBox.isFocused() && stagesBox.keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }
        if (stageDescriptionsBox.isFocused() && stageDescriptionsBox.keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private boolean hasFocusedBox() {
        return nameBox.isFocused() || descBox.isFocused() || questsBox.isFocused()
                || stagesBox.isFocused() || stageDescriptionsBox.isFocused();
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (nameBox.isFocused() && nameBox.charTyped(codePoint, modifiers)) {
            return true;
        }
        if (descBox.isFocused() && descBox.charTyped(codePoint, modifiers)) {
            return true;
        }
        if (questsBox.isFocused() && questsBox.charTyped(codePoint, modifiers)) {
            return true;
        }
        if (stagesBox.isFocused() && stagesBox.charTyped(codePoint, modifiers)) {
            return true;
        }
        if (stageDescriptionsBox.isFocused() && stageDescriptionsBox.charTyped(codePoint, modifiers)) {
            return true;
        }
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    protected boolean mouseClickedContent(double mouseX, double mouseY, int button) {
        nameBox.setFocused(false);
        descBox.setFocused(false);
        questsBox.setFocused(false);
        stagesBox.setFocused(false);
        stageDescriptionsBox.setFocused(false);
        if (nameBox.mouseClicked(mouseX, mouseY, button)) {
            nameBox.setFocused(true);
            return true;
        }
        if (descBox.mouseClicked(mouseX, mouseY, button)) {
            descBox.setFocused(true);
            return true;
        }
        if (questsBox.mouseClicked(mouseX, mouseY, button)) {
            questsBox.setFocused(true);
            return true;
        }
        if (stagesBox.mouseClicked(mouseX, mouseY, button)) {
            stagesBox.setFocused(true);
            return true;
        }
        if (stageDescriptionsBox.mouseClicked(mouseX, mouseY, button)) {
            stageDescriptionsBox.setFocused(true);
            return true;
        }
        return super.mouseClickedContent(mouseX, mouseY, button);
    }

    @Override
    protected void renderContent(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if(ShopSurface.active()&&formal!=null){renderFormal(g,mouseX,mouseY,partialTick);return;}
        if(!qshopGlassPainted()&&!ShopSurface.surface(g,"panel",left,top,formWidth(),formHeight(),0))
            ShopTextures.panelTab(g,
                tx(ShopLayoutDebug.TabWidget.PANEL, left),
                ty(ShopLayoutDebug.TabWidget.PANEL, top));

        ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.edit_tab"),
                tx(ShopLayoutDebug.TabWidget.TITLE,left+LABEL_X),ty(ShopLayoutDebug.TabWidget.TITLE,top+8),0xFFFFFF,left+formWidth()-6,"heading");

        ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.tab_name"),
                tx(ShopLayoutDebug.TabWidget.NAME_ROW, left + LABEL_X),
                ty(ShopLayoutDebug.TabWidget.NAME_ROW, top + 29), 0xFFFFFF,tx(ShopLayoutDebug.TabWidget.PANEL,left)+formWidth()-6,"body");
        ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.tab_icon"),
                tx(ShopLayoutDebug.TabWidget.ICON_ROW, left + LABEL_X),
                ty(ShopLayoutDebug.TabWidget.ICON_ROW, top + 51), 0xFFFFFF,tx(ShopLayoutDebug.TabWidget.PANEL,left)+formWidth()-6,"body");
        ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.req_quests"),
                tx(ShopLayoutDebug.TabWidget.QUESTS_ROW, left + LABEL_X),
                ty(ShopLayoutDebug.TabWidget.QUESTS_ROW, top + 69), 0xFFFFFF,tx(ShopLayoutDebug.TabWidget.PANEL,left)+formWidth()-6,"body");
        ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.req_stages"),
                tx(ShopLayoutDebug.TabWidget.STAGES_ROW, left + LABEL_X),
                ty(ShopLayoutDebug.TabWidget.STAGES_ROW, top + 87), 0xFFFFFF,tx(ShopLayoutDebug.TabWidget.PANEL,left)+formWidth()-6,"body");
        ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.stage_descriptions"),
                tx(ShopLayoutDebug.TabWidget.STAGE_DESCRIPTIONS_ROW, left + LABEL_X),
                ty(ShopLayoutDebug.TabWidget.STAGE_DESCRIPTIONS_ROW, top + 105), 0xFFFFFF,tx(ShopLayoutDebug.TabWidget.PANEL,left)+formWidth()-6,"body");
        ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.tab_desc"),
                tx(ShopLayoutDebug.TabWidget.DESCRIPTION_ROW, left + LABEL_X),
                ty(ShopLayoutDebug.TabWidget.DESCRIPTION_ROW, top + 123), 0xFFFFFF,tx(ShopLayoutDebug.TabWidget.PANEL,left)+formWidth()-6,"body");

        // 图标(不画 slot 背景)
        int iconX = tx(ShopLayoutDebug.TabWidget.ICON_ROW, left + controlX() + 2);
        int iconY = ty(ShopLayoutDebug.TabWidget.ICON_ROW, top + 48);
        if (!icon.isEmpty()) {
            g.renderItem(icon, iconX, iconY);
        }

        for (EditBox box : editBoxes()) {
            ShopTextures.input(g, box.getX() - 2, box.getY() - 1,
                    box.getWidth() + 4, 12, box.isFocused());
        }

        ShopTextures.renderWidgets(this, g, mouseX, mouseY, partialTick);

        if (!icon.isEmpty() && mouseX >= iconX - 2 && mouseX < iconX + 18
                && mouseY >= iconY && mouseY < iconY + 20) {
            renderQShopTooltip(g, icon);
        }
        renderDebugOverlay(g);
    }

    private List<EditBox> editBoxes() {
        return List.of(nameBox, questsBox, stagesBox, stageDescriptionsBox, descBox);
    }

    private void renderDebugOverlay(GuiGraphics g) {
        if (!ShopLayoutDebug.isEnabled()) {
            return;
        }
        ShopLayoutDebug.TabWidget widget = ShopLayoutDebug.selectedTab();
        int x;
        int y;
        int w;
        int h;
        switch (widget) {
            case PANEL -> {
                x = tx(ShopLayoutDebug.TabWidget.PANEL, left);
                y = ty(ShopLayoutDebug.TabWidget.PANEL, top);
                w = formWidth();
                h = formHeight();
            }
            case TITLE -> {
                x = tx(ShopLayoutDebug.TabWidget.TITLE, left + LABEL_X);
                y = ty(ShopLayoutDebug.TabWidget.TITLE, top + 6);
                w = formWidth() - 24;
                h = 18;
            }
            case NAME_ROW -> {
                x = tx(ShopLayoutDebug.TabWidget.NAME_ROW, left + LABEL_X);
                y = ty(ShopLayoutDebug.TabWidget.NAME_ROW, top + 26);
                w = formWidth() - 24;
                h = 16;
            }
            case ICON_ROW -> {
                x = tx(ShopLayoutDebug.TabWidget.ICON_ROW, left + LABEL_X);
                y = ty(ShopLayoutDebug.TabWidget.ICON_ROW, top + 46);
                w = formWidth() - 24;
                h = 18;
            }
            case QUESTS_ROW -> {
                x = tx(ShopLayoutDebug.TabWidget.QUESTS_ROW, left + LABEL_X);
                y = ty(ShopLayoutDebug.TabWidget.QUESTS_ROW, top + 66);
                w = formWidth() - 24;
                h = 16;
            }
            case STAGES_ROW -> {
                x = tx(ShopLayoutDebug.TabWidget.STAGES_ROW, left + LABEL_X);
                y = ty(ShopLayoutDebug.TabWidget.STAGES_ROW, top + 84);
                w = formWidth() - 24;
                h = 16;
            }
            case STAGE_DESCRIPTIONS_ROW -> {
                x = tx(ShopLayoutDebug.TabWidget.STAGE_DESCRIPTIONS_ROW, left + LABEL_X);
                y = ty(ShopLayoutDebug.TabWidget.STAGE_DESCRIPTIONS_ROW, top + 102);
                w = formWidth() - 24;
                h = 16;
            }
            case DESCRIPTION_ROW -> {
                x = tx(ShopLayoutDebug.TabWidget.DESCRIPTION_ROW, left + LABEL_X);
                y = ty(ShopLayoutDebug.TabWidget.DESCRIPTION_ROW, top + 120);
                w = formWidth() - 24;
                h = 16;
            }
            case VISIBILITY_ROW -> {
                x = tx(ShopLayoutDebug.TabWidget.VISIBILITY_ROW, left + LABEL_X);
                y = ty(ShopLayoutDebug.TabWidget.VISIBILITY_ROW, top + 138);
                w = formWidth() - 24;
                h = 20;
            }
            case DELETE_BUTTON -> {
                x = tx(ShopLayoutDebug.TabWidget.DELETE_BUTTON, left + 12);
                y = ty(ShopLayoutDebug.TabWidget.DELETE_BUTTON, top + 154);
                w = 110;
                h = 16;
            }
            case SAVE_BUTTON -> {
                x = tx(ShopLayoutDebug.TabWidget.SAVE_BUTTON, left+(ShopSurface.active()?18+(formWidth()-30)/2:128));
                y = ty(ShopLayoutDebug.TabWidget.SAVE_BUTTON, top + 154);
                w = 110;
                h = 16;
            }
            case CANCEL_BUTTON -> {
                x = tx(ShopLayoutDebug.TabWidget.CANCEL_BUTTON, left + 12);
                y = ty(ShopLayoutDebug.TabWidget.CANCEL_BUTTON, top+(ShopSurface.active()?formHeight()-48:176));
                w = 226;
                h = 16;
            }
            default -> {
                return;
            }
        }
        g.flush();
        g.pose().pushPose();
        g.pose().translate(0, 0, 500.0f);
        ShopLayoutDebug.renderOverlay(g, this.font, x, y, w, h);
        g.flush();
        g.pose().popPose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
