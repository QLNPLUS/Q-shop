package com.qshop.client;

import com.qshop.client.layout.ShopPresentation;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.qshop.config.QShopCommonConfig;
import com.qshop.shop.ShopEntryType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Map;

/**
 * QShop GUI 材质(assets/qshop/textures/gui/ 下的拆分 PNG,每个元素一个文件,便于单独修改):
 *   panel.png / panel_wide.png / panel_edit.png    面板(250x200 / 280x200 / 250x300)
 *   slot*.png                     格子 20x20(普通/悬停/编辑/编辑悬停)
 *   button*.png                   按钮 60x16(普通/悬停/禁用)
 *   input*.png                    输入框 96x12(普通/聚焦)
 *   track.png / knob*.png         滑块轨道 96x8 / 把手 8x14
 *   checkbox_*.png                勾选框 12x12
 *   close/layout/add/edit/search/plus/minus/trash*.png   小图标 12x12
 *
 * <p>带边框的元素使用九宫格绘制,边框保持 1px 不拉伸。
 */
public final class ShopTextures {

    private static final ResourceLocation PANEL = rl("panel");
    private static final ResourceLocation PANEL_WIDE = rl("panel_wide");
    private static final ResourceLocation PANEL_EDIT = rl("panel_edit");
    private static final ResourceLocation PANEL_ADD = rl("panel_add");
    private static final ResourceLocation PANEL_TAB = rl("panel_tab");
    private static final ResourceLocation PANEL_PICKER = rl("panel_picker");
    private static final ResourceLocation PANEL_NBT = rl("panel_nbt");
    private static final ResourceLocation PANEL_NBT_MODAL = rl("panel_nbt_modal");
    private static final ResourceLocation SLOT = rl("slot");
    private static final ResourceLocation SLOT_HOVER = rl("slot_hover");
    private static final ResourceLocation SLOT_EDIT = rl("slot_edit");
    private static final ResourceLocation SLOT_EDIT_HOVER = rl("slot_edit_hover");
    private static final ResourceLocation SLOT_UNMET = rl("slot_unmet");
    private static final ResourceLocation BTN = rl("button");
    private static final ResourceLocation BTN_HOVER = rl("button_hover");
    private static final ResourceLocation BTN_DISABLED = rl("button_disabled");
    private static final ResourceLocation BTN_CONFIRM = rl("button_confirm");
    private static final ResourceLocation BTN_CONFIRM_HOVER = rl("button_confirm_hover");
    private static final ResourceLocation INPUT = rl("input");
    private static final ResourceLocation INPUT_FOCUS = rl("input_focus");
    private static final ResourceLocation TRACK = rl("track");
    private static final ResourceLocation KNOB = rl("knob");
    private static final ResourceLocation KNOB_HOVER = rl("knob_hover");
    private static final ResourceLocation CHECK_OFF = rl("checkbox_off");
    private static final ResourceLocation CHECK_ON = rl("checkbox_on");
    private static final ResourceLocation CHECK_OFF_HOVER = rl("checkbox_off_hover");
    private static final ResourceLocation CHECK_ON_HOVER = rl("checkbox_on_hover");
    private static final ResourceLocation CLOSE = rl("close");
    private static final ResourceLocation CLOSE_HOVER = rl("close_hover");
    private static final ResourceLocation LAYOUT = rl("layout");
    private static final ResourceLocation LAYOUT_HOVER = rl("layout_hover");
    private static final ResourceLocation ADD = rl("add");
    private static final ResourceLocation ADD_HOVER = rl("add_hover");
    private static final ResourceLocation EDIT = rl("edit");
    private static final ResourceLocation EDIT_HOVER = rl("edit_hover");
    private static final ResourceLocation SEARCH = rl("search");
    private static final ResourceLocation SEARCH_ACTIVE = rl("search_active");
    private static final ResourceLocation SEARCH_HOVER = rl("search_hover");
    private static final ResourceLocation PLUS = rl("plus");
    private static final ResourceLocation PLUS_HOVER = rl("plus_hover");
    private static final ResourceLocation MINUS = rl("minus");
    private static final ResourceLocation MINUS_HOVER = rl("minus_hover");
    private static final ResourceLocation TRASH = rl("trash");
    private static final ResourceLocation TRASH_HOVER = rl("trash_hover");
    private static final ResourceLocation BUY = rl("buy");
    private static final ResourceLocation SELL = rl("sell");
    private static final ResourceLocation BARTER = rl("barter");
    private static final ResourceLocation COMMAND = rl("command");
    private static final ResourceLocation PRICE_BAR = rl("price_bar");
    private static final ResourceLocation TAB_BAR = rl("tab_bar");
    private static final ResourceLocation TAB_BTN = rl("tab_btn");
    private static final ResourceLocation TAB_BTN_HOVER = rl("tab_btn_hover");
    private static final ResourceLocation TAB_BTN_SEL = rl("tab_btn_sel");
    private static final ResourceLocation TAB_BTN_UNMET = rl("tab_btn_unmet");
    private static final ResourceLocation MENU_PANEL = rl("menu_panel");
    private static final ResourceLocation TRADE_PANEL = rl("trade_panel");
    private static final ResourceLocation TRADE_PANEL_COMPLEX = rl("trade_panel_complex");
    private static final ResourceLocation PRICE_CHART_PANEL = rl("price_chart_panel");
    private static final ResourceLocation DIVIDER = rl("divider");
    private static final ResourceLocation EDIT_TAB = rl("edit_tab");
    private static final ResourceLocation EDIT_TAB_HOVER = rl("edit_tab_hover");
    private static final ResourceLocation EDIT_TAB_SEL = rl("edit_tab_sel");
    private static final ResourceLocation CURRENCY_EXCHANGE = rl("currency_exchange");
    private static final ResourceLocation TREND_UP_GOOD = rl("trend_up_good");
    private static final ResourceLocation TREND_UP_BAD = rl("trend_up_bad");
    private static final ResourceLocation TREND_DOWN_GOOD = rl("trend_down_good");
    private static final ResourceLocation TREND_DOWN_BAD = rl("trend_down_bad");
    private static final ResourceLocation SCROLL_TRACK = rl("scroll_track");
    private static final ResourceLocation SCROLL_KNOB = rl("scroll_knob");

    private ShopTextures() {
    }

    private static ResourceLocation rl(String name) {
        return ResourceLocation.fromNamespaceAndPath("qshop", "textures/gui/" + name + ".png");
    }

    /** Darken the world behind QShop without invoking Screen's post-processing blur. */
    public static void background(GuiGraphics g, int width, int height) {
        if (ShopSurface.surface(g, "backdrop", 0, 0, width, height, 0)) return;
        g.fill(0, 0, width, height, 0x66000000);
    }

    /**
     * Render registered widgets without calling Screen.render(), which would
     * draw the background a second time and may apply the vanilla blur pass.
     */
    public static void renderWidgets(Screen screen, GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        for (Renderable renderable : screen.renderables) {
            renderable.render(g, mouseX, mouseY, partialTick);
        }
    }

    // ---------------- 面板 ----------------

    public static void panel(GuiGraphics g, int x, int y) {
        if (ShopSurface.surface(g, "panel", x, y, 250, 200, 0)) return;
        g.blit(PANEL, x, y, 0, 0, 250, 200, 250, 200);
    }

    /** 8x4 布局主面板(280x200),独立材质以便单独换皮肤。 */
    public static void panelWide(GuiGraphics g, int x, int y) {
        if (ShopSurface.surface(g, "panel", x, y, 280, 200, 0)) return;
        g.blit(PANEL_WIDE, x, y, 0, 0, 280, 200, 280, 200);
    }

    /** 编辑界面高面板(250x300),使用九宫格扩展底部空间。 */
    public static void panelEdit(GuiGraphics g, int x, int y) {
        if (ShopSurface.surface(g, "panel", x, y, 250, 300, 0)) return;
        blit9(g, PANEL_EDIT, x, y, 250, 300, 250, 280, 4);
    }

    /** 树形 NBT 编辑主面板(332x248 独立 1:1 材质,无形变拉伸;材质包可单独替换 panel_nbt.png) */
    public static void panelNbt(GuiGraphics g, int x, int y) {
        if (ShopSurface.surface(g, "panel", x, y, 332, 248, 0)) return;
        g.blit(PANEL_NBT, x, y, 0, 0, 332, 248, 332, 248);
    }

    /** 树形 NBT 新增/编辑弹窗面板(256x152 独立 1:1 材质,无形变拉伸;材质包可单独替换 panel_nbt_modal.png) */
    public static void panelNbtModal(GuiGraphics g, int x, int y) {
        if (ShopSurface.surface(g, "modal", x, y, 256, 152, 0)) return;
        g.blit(PANEL_NBT_MODAL, x, y, 0, 0, 256, 152, 256, 152);
    }

    /** 添加条目窗口面板(250x200,绿色调描边) */
    public static void panelAdd(GuiGraphics g, int x, int y) {
        if (ShopSurface.surface(g, "panel", x, y, 250, 200, 0)) return;
        g.blit(PANEL_ADD, x, y, 0, 0, 250, 200, 250, 200);
    }

    /** 编辑子商店窗口面板(250x200,蓝色调描边) */
    public static void panelTab(GuiGraphics g, int x, int y) {
        if (ShopSurface.surface(g, "panel", x, y, 250, 200, 0)) return;
        g.blit(PANEL_TAB, x, y, 0, 0, 250, 200, 250, 200);
    }

    /** 物品选择器面板(250x214,琥珀色调描边;比标准面板高 14px,容纳 5 行物品网格) */
    public static void panelPicker(GuiGraphics g, int x, int y) {
        if (ShopSurface.surface(g, "panel", x, y, 250, 214, 0)) return;
        g.blit(PANEL_PICKER, x, y, 0, 0, 250, 214, 250, 214);
    }

    // ---------------- 左侧 tab 栏 / 子商店按钮 ----------------

    /** 左侧 tab 栏背景(46x200 固定尺寸,不拉伸;修改 tab_bar.png 即可换皮肤) */
    public static void tabBar(GuiGraphics g, int x, int y) {
        if (ShopSurface.surface(g, "panel", x, y, 46, 200, 0)) return;
        g.blit(TAB_BAR, x, y, 0, 0, 46, 200, 46, 200);
    }

    /** tab 按钮九宫格边距(4px) */
    private static final int TAB_BTN_BORDER = 4;

    /** 子商店按钮 40x24(选中/悬停三态) */
    public static void tabButton(GuiGraphics g, int x, int y, boolean selected, boolean hover) {
        tabButton(g, x, y, selected, hover, false);
    }

    /** 子商店按钮;未满足条件时使用独立暗色材质。 */
    public static void tabButton(GuiGraphics g, int x, int y, boolean selected, boolean hover, boolean unmet) {
        tabButton(g, x, y, 40, selected, hover, unmet);
    }

    /** 子商店按钮(自定义宽度,例如出现滚动条时略微收缩避免遮挡)。 */
    public static void tabButton(GuiGraphics g, int x, int y, int width, boolean selected, boolean hover, boolean unmet) {
        if (ShopSurface.surface(g,"tab", x,y,width,24,ShopSurface.state(hover,selected,unmet))) return;
        ResourceLocation tex = unmet ? TAB_BTN_UNMET : (selected ? TAB_BTN_SEL : (hover ? TAB_BTN_HOVER : TAB_BTN));
        blit9(g, tex, x, y, width, 24, 40, 24, TAB_BTN_BORDER);
    }

    /** 子商店按钮命中检测 */
    public static boolean tabButtonHit(int x, int y, double mx, double my) {
        return hitTest(TAB_BTN, x, y, 40, 24, mx, my, TAB_BTN_BORDER, 40, 24);
    }

    // ---------------- 悬浮面板(右键菜单 / 交易窗) ----------------

    /** 右键菜单面板(96x80 九宫格,border 4) */
    public static void menuPanel(GuiGraphics g, int x, int y, int w, int h) {
        if (ShopSurface.surface(g, "modal", x, y, w, h, 0)) return;
        blit9(g, MENU_PANEL, x, y, w, h, 96, 80, 4);
    }

    /** 交易窗面板(150x128 九宫格,border 6) */
    public static void tradePanel(GuiGraphics g, int x, int y, int w, int h) {
        if (ShopSurface.surface(g, "modal", x, y, w, h, 0)) return;
        blit9(g, TRADE_PANEL, x, y, w, h, 150, 128, 6);
    }

    /** 组合交易悬浮窗面板(200x174 独立 1:1 材质,避免棋盘格拉伸;材质包可单独替换 trade_panel_complex.png) */
    public static void tradePanelComplex(GuiGraphics g, int x, int y) {
        if (ShopSurface.surface(g, "modal", x, y, 200, 174, 0)) return;
        g.blit(TRADE_PANEL_COMPLEX, x, y, 0, 0, 200, 174, 200, 174);
    }

    /** 交易悬浮窗左侧价格走势图面板(124x174 独立 1:1 材质;材质包可单独替换 price_chart_panel.png) */
    public static void priceChartPanel(GuiGraphics g, int x, int y) {
        if (ShopSurface.surface(g, "modal", x, y, 124, 174, 0)) return;
        g.blit(PRICE_CHART_PANEL, x, y, 0, 0, 124, 174, 124, 174);
    }

    /** 水平分隔线(32x2,左右 1px 保护边拉伸;材质包可替换 divider.png) */
    public static void divider(GuiGraphics g, int x, int y, int w) {
        if (ShopSurface.surface(g, "divider_h", x,y,w,2,0)) return;
        if (w <= 2) {
            return;
        }
        g.blit(DIVIDER, x, y, 0, 0, 1, 2, 32, 2);
        g.blit(DIVIDER, x + 1, y, w - 2, 2, 1, 0, 30, 2, 32, 2);
        g.blit(DIVIDER, x + w - 1, y, 31, 0, 1, 2, 32, 2);
    }

    /** 交易条目设置页顶部标签按钮(56x14 九宫格;材质包可替换 edit_tab*.png) */
    public static void editTab(GuiGraphics g, int x, int y, int w, int h, boolean selected, boolean hover) {
        if (ShopSurface.surface(g, "tab", x,y,w,h,ShopSurface.state(hover,selected,false))) return;
        ResourceLocation tex = selected ? EDIT_TAB_SEL : (hover ? EDIT_TAB_HOVER : EDIT_TAB);
        blit9(g, tex, x, y, w, h, 56, 14, 3);
    }

    /** 单格纯货币兑换图标(16x16;材质包可替换 currency_exchange.png) */
    public static void currencyExchangeIcon(GuiGraphics g, int x, int y) {
        g.blit(CURRENCY_EXCHANGE, x, y, 0, 0, 16, 16, 16, 16);
    }

    /** 动态价格涨跌趋势图标(7x7;材质包可分别替换 trend_up/down_good/bad.png) */
    public static void trendIcon(GuiGraphics g, int x, int y, boolean up, boolean favorable) {
        ResourceLocation tex = up
                ? (favorable ? TREND_UP_GOOD : TREND_UP_BAD)
                : (favorable ? TREND_DOWN_GOOD : TREND_DOWN_BAD);
        g.blit(tex, x, y, 0, 0, 7, 7, 7, 7);
    }

    // ---------------- tab 列表渐变遮罩 / 滚动条 ----------------

    /** 遮罩高度(px) */
    private static final int MASK_H = 10;

    /** 顶部渐隐遮罩(实心 → 透明)，使用 GuiGraphics 以继承调用方的 Z 层。 */
    public static void tabFadeTop(GuiGraphics g, int x, int y, int w) {
        if (ShopSurface.active()) return;
        if (!QShopCommonConfig.showFadeMasks()) {
            return;
        }
        int c = ShopLayoutDebug.fadeColor();
        int r = (c >> 16) & 0xFF;
        int gn = (c >> 8) & 0xFF;
        int b = c & 0xFF;
        for (int i = 0; i < MASK_H; i++) {
            int a = 255 - (int) (255 * (i / (float) MASK_H));
            g.fill(x, y + i, x + w, y + i + 1, (a << 24) | (r << 16) | (gn << 8) | b);
        }
    }

    /** 底部渐隐遮罩(透明 → 实心) */
    public static void tabFadeBottom(GuiGraphics g, int x, int y, int w) {
        if (ShopSurface.active()) return;
        if (!QShopCommonConfig.showFadeMasks()) {
            return;
        }
        int c = ShopLayoutDebug.fadeColor();
        int r = (c >> 16) & 0xFF;
        int gn = (c >> 8) & 0xFF;
        int b = c & 0xFF;
        for (int i = 0; i < MASK_H; i++) {
            int a = (int) (255 * (i / (float) MASK_H));
            g.fill(x, y + i, x + w, y + i + 1, (a << 24) | (r << 16) | (gn << 8) | b);
        }
    }

    /** 滚动条轨道(3px,9 宫格拉伸,border 1) */
    public static void scrollTrack(GuiGraphics g, int x, int y, int h) {
        if (ShopSurface.surface(g, "track", x,y,3,h,0)) return;
        blit9(g, SCROLL_TRACK, x, y, 3, h, 8, 16, 1);
    }

    /** 滚动条滑块(5px,9 宫格拉伸,border 2) */
    public static void scrollKnob(GuiGraphics g, int x, int y, int h) {
        if (ShopSurface.surface(g, "thumb", x,y,5,h,0)) return;
        blit9(g, SCROLL_KNOB, x, y, 5, h, 16, 16, 2);
    }

    // ---------------- 九宫格 ----------------

    /** 以 border 像素边框做九宫格拉伸绘制(整个贴图 tw x th),源尺寸与目标尺寸分离,不会平铺 */
    private static void blit9(GuiGraphics g, ResourceLocation tex, int x, int y, int w, int h, int tw, int th, int border) {
        int iw = tw - border * 2;
        int ih = th - border * 2;
        int mw = w - border * 2;
        int mh = h - border * 2;
        // 四角(1:1)
        g.blit(tex, x, y, 0, 0, border, border, tw, th);
        g.blit(tex, x + w - border, y, tw - border, 0, border, border, tw, th);
        g.blit(tex, x, y + h - border, 0, th - border, border, border, tw, th);
        g.blit(tex, x + w - border, y + h - border, tw - border, th - border, border, border, tw, th);
        // 四边(单轴拉伸)
        if (mw > 0) {
            g.blit(tex, x + border, y, mw, border, border, 0, iw, border, tw, th);
            g.blit(tex, x + border, y + h - border, mw, border, border, th - border, iw, border, tw, th);
        }
        if (mh > 0) {
            g.blit(tex, x, y + border, border, mh, 0, border, border, ih, tw, th);
            g.blit(tex, x + w - border, y + border, border, mh, tw - border, border, border, ih, tw, th);
        }
        // 中心(双轴拉伸)
        if (mw > 0 && mh > 0) {
            g.blit(tex, x + border, y + border, mw, mh, border, border, iw, ih, tw, th);
        }
    }

    // ---------------- 裁剪 ----------------

    /**
     * 启用裁剪(左上角坐标 + 宽高,同时换算 QShop 局部缩放、物理 GUI 缩放与 Y 翻转)。
     * 先 flush 保证裁剪只影响后续绘制的元素。
     */
    public static void enableScissor(GuiGraphics g, int x, int y, int w, int h) {
        g.flush();
        net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
        com.mojang.blaze3d.platform.Window window = minecraft.getWindow();
        int viewportWidth = minecraft.screen == null ? window.getGuiScaledWidth() : minecraft.screen.width;
        int viewportHeight = minecraft.screen == null ? window.getGuiScaledHeight() : minecraft.screen.height;
        double left = QShopScreenInput.toScaledCoordinate(x, viewportWidth);
        double top = QShopScreenInput.toScaledCoordinate(y, viewportHeight);
        double right = QShopScreenInput.toScaledCoordinate(x + w, viewportWidth);
        double bottom = QShopScreenInput.toScaledCoordinate(y + h, viewportHeight);
        double guiScale = window.getGuiScale();
        com.mojang.blaze3d.systems.RenderSystem.enableScissor(
                (int) Math.floor(left * guiScale),
                window.getHeight() - (int) Math.ceil(bottom * guiScale),
                Math.max(0, (int) Math.ceil((right - left) * guiScale)),
                Math.max(0, (int) Math.ceil((bottom - top) * guiScale)));
    }

    public static void disableScissor(GuiGraphics g) {
        g.flush();
        com.mojang.blaze3d.systems.RenderSystem.disableScissor();
    }

    // ---------------- 格子 ----------------

    /** 格子九宫格边距(3px 边框区,拉伸时边框保持清晰) */
    private static final int SLOT_BORDER = 3;

    public static void slot(GuiGraphics g, int x, int y, int w, int h, boolean hover, boolean edit) {
        slot(g, x, y, w, h, hover, edit, false);
    }

    /** 交易条目格子;未满足条件时使用独立暗色材质。 */
    public static void slot(GuiGraphics g, int x, int y, int w, int h, boolean hover, boolean edit, boolean unmet) {
        if (ShopSurface.surface(g,"slot",x,y,w,h,ShopSurface.state(hover,edit,unmet))) return;
        ResourceLocation tex = unmet ? SLOT_UNMET : (hover ? (edit ? SLOT_EDIT_HOVER : SLOT_HOVER) : (edit ? SLOT_EDIT : SLOT));
        blit9(g, tex, x, y, w, h, 20, 20, SLOT_BORDER);
    }

    // ---------------- 按钮 ----------------

    /** 按钮九宫格边距(保留更多两侧渐变/描边) */
    private static final int BTN_BORDER = 4;

    // Check once when the popup opens, not on every frame. Optional pair: 60x16, same hit mask.
    static boolean hasTradeConfirmationSprites() {
        var resources = Minecraft.getInstance().getResourceManager();
        return ShopPresentation.hasConfirmationPair(
                resources.getResource(BTN).map(r -> r.sourcePackId()).orElse(null),
                resources.getResource(BTN_CONFIRM).map(r -> r.sourcePackId()).orElse(null),
                resources.getResource(BTN_CONFIRM_HOVER).map(r -> r.sourcePackId()).orElse(null));
    }

    static void tradeConfirmation(GuiGraphics g, int x, int y, int w, int h, boolean hover) {
        if (ShopSurface.surface(g, "button",x,y,w,h,ShopSurface.state(hover,true,false))) return;
        blit9(g, hover ? BTN_CONFIRM_HOVER : BTN_CONFIRM, x, y, w, h, 60, 16, BTN_BORDER);
    }

    public static void button(GuiGraphics g, int x, int y, int w, int h, boolean hover, boolean enabled) {
        if (ShopSurface.surface(g, "button",x,y,w,h,ShopSurface.state(hover,false,!enabled))) return;
        ResourceLocation tex = enabled ? (hover ? BTN_HOVER : BTN) : BTN_DISABLED;
        blit9(g, tex, x, y, w, h, 60, 16, BTN_BORDER);
    }

    // ---------------- 透明度命中检测 ----------------

    private static final Map<ResourceLocation, NativeImage> IMG_CACHE = new HashMap<>();

    private static NativeImage pixels(ResourceLocation tex) {
        NativeImage img = IMG_CACHE.get(tex);
        if (img != null) {
            return img;
        }
        try {
            var opt = Minecraft.getInstance().getResourceManager().getResource(tex);
            if (opt.isPresent()) {
                try (var in = opt.get().open()) {
                    img = NativeImage.read(in);
                }
            }
        } catch (Exception ignored) {
        }
        if (img == null) {
            return null;
        }
        IMG_CACHE.put(tex, img);
        return img;
    }

    /** 九宫格拉伸下,屏幕局部坐标 → 材质归一化坐标(0..1) */
    private static float uv(int p, int size, int border, int texSize) {
        if (p < border) {
            return p / (float) texSize;
        }
        if (p >= size - border) {
            return (texSize - (size - p)) / (float) texSize;
        }
        return (border + (p - border) / (float) Math.max(1, size - 2 * border) * (texSize - 2 * border)) / texSize;
    }

    /**
     * 命中检测:交互区域 = 材质非完全透明像素(修改材质大小即可改变按钮大小)。
     * 采样失败(如贴图未加载)时退回矩形检测。
     */
    public static boolean hitTest(ResourceLocation tex, int x, int y, int w, int h,
                                  double mx, double my, int border, int texW, int texH) {
        if (mx < x || mx >= x + w || my < y || my >= y + h) {
            return false;
        }
        if (ShopSurface.active()) return true; // The visible library control owns this whole rectangle.
        NativeImage img = pixels(tex);
        if (img == null) {
            return true;
        }
        float u = uv((int) (mx - x), w, border, texW);
        float v = uv((int) (my - y), h, border, texH);
        int px = Math.min(img.getWidth() - 1, (int) (u * img.getWidth()));
        int py = Math.min(img.getHeight() - 1, (int) (v * img.getHeight()));
        return ((img.getPixelRGBA(px, py) >>> 24) & 0xFF) > 8;
    }

    /** 按钮命中检测(普通态材质) */
    public static boolean buttonHit(int x, int y, int w, int h, double mx, double my) {
        return hitTest(BTN, x, y, w, h, mx, my, BTN_BORDER, 60, 16);
    }

    /** 小图标命中检测(12x12,按当前图标材质) */
    public static boolean iconHit(Icon icon, int x, int y, double mx, double my) {
        ResourceLocation tex = switch (icon) {
            case CLOSE -> CLOSE;
            case LAYOUT -> LAYOUT;
            case ADD -> ADD;
            case EDIT -> EDIT;
            case SEARCH -> SEARCH;
            case PLUS -> PLUS;
            case MINUS -> MINUS;
            case TRASH -> TRASH;
        };
        return hitTest(tex, x, y, 12, 12, mx, my, 0, 12, 12);
    }

    /** 勾选框命中检测(12x12,按当前勾选状态材质) */
    public static boolean checkboxHit(boolean selected, int x, int y, double mx, double my) {
        return hitTest(selected ? CHECK_ON : CHECK_OFF, x, y, 12, 12, mx, my, 0, 12, 12);
    }

    // ---------------- 立即模式绘制(绕过一切延迟缓冲,保证最上层) ----------------

    /**
     * 用 Tesselator 立即模式画纯色矩形。
     * 不经任何 MultiBufferSource,绘制即刻落屏,物理上不可能被之后的内容覆盖。
     */
    public static void fillImmediate(int x, int y, int w, int h, int color) {
        float a = ((color >>> 24) & 0xFF) / 255f;
        float r = ((color >>> 16) & 0xFF) / 255f;
        float g = ((color >>> 8) & 0xFF) / 255f;
        float b = (color & 0xFF) / 255f;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        Matrix4f m = new Matrix4f();
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,
                DefaultVertexFormat.POSITION_COLOR);
        buf.addVertex(m, x, y + h, 0).setColor(r, g, b, a);
        buf.addVertex(m, x + w, y + h, 0).setColor(r, g, b, a);
        buf.addVertex(m, x + w, y, 0).setColor(r, g, b, a);
        buf.addVertex(m, x, y, 0).setColor(r, g, b, a);
        BufferUploader.drawWithShader(buf.buildOrThrow());
    }

    /** 用 Tesselator 立即模式画按钮(九宫格),绘制即刻落屏 */
    public static void buttonImmediate(int x, int y, int w, int h, boolean hover, boolean enabled) {
        ResourceLocation tex = enabled ? (hover ? BTN_HOVER : BTN) : BTN_DISABLED;
        blit9Immediate(tex, x, y, w, h, 60, 16, BTN_BORDER);
    }

    private static void blit9Immediate(ResourceLocation tex, int x, int y, int w, int h,
                                       int tw, int th, int border) {
        int iw = tw - border * 2;
        int ih = th - border * 2;
        int mw = w - border * 2;
        int mh = h - border * 2;
        RenderSystem.setShaderTexture(0, tex);
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        Matrix4f m = new Matrix4f();
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,
                DefaultVertexFormat.POSITION_TEX_COLOR);
        quad(buf, m, x, y, border, border, 0, 0, border, border, tw, th);
        quad(buf, m, x + w - border, y, border, border, tw - border, 0, border, border, tw, th);
        quad(buf, m, x, y + h - border, border, border, 0, th - border, border, border, tw, th);
        quad(buf, m, x + w - border, y + h - border, border, border, tw - border, th - border, border, border, tw, th);
        if (mw > 0) {
            quad(buf, m, x + border, y, mw, border, border, 0, iw, border, tw, th);
            quad(buf, m, x + border, y + h - border, mw, border, border, th - border, iw, border, tw, th);
        }
        if (mh > 0) {
            quad(buf, m, x, y + border, border, mh, 0, border, border, ih, tw, th);
            quad(buf, m, x + w - border, y + border, border, mh, tw - border, border, border, ih, tw, th);
        }
        if (mw > 0 && mh > 0) {
            quad(buf, m, x + border, y + border, mw, mh, border, border, iw, ih, tw, th);
        }
        BufferUploader.drawWithShader(buf.buildOrThrow());
    }

    private static void quad(BufferBuilder buf, Matrix4f m, int x, int y, int w, int h,
                             int u, int v, int uw, int vh, int tw, int th) {
        float f = 1f / tw;
        float g = 1f / th;
        buf.addVertex(m, x, y + h, 0).setUv(u * f, (v + vh) * g).setColor(255, 255, 255, 255);
        buf.addVertex(m, x + w, y + h, 0).setUv((u + uw) * f, (v + vh) * g).setColor(255, 255, 255, 255);
        buf.addVertex(m, x + w, y, 0).setUv((u + uw) * f, v * g).setColor(255, 255, 255, 255);
        buf.addVertex(m, x, y, 0).setUv(u * f, v * g).setColor(255, 255, 255, 255);
    }

    // ---------------- 小图标 ----------------

    public enum Icon { CLOSE, LAYOUT, ADD, EDIT, SEARCH, PLUS, MINUS, TRASH }

    public static void icon(GuiGraphics g, int x, int y, Icon icon, boolean hover) {
        icon(g, x, y, icon, false, hover);
    }

    public static void icon(GuiGraphics g, int x, int y, Icon icon, boolean active, boolean hover) {
        if (ShopSurface.icon(g,x,y,icon,active,hover)) return;
        ResourceLocation tex = switch (icon) {
            case CLOSE -> hover ? CLOSE_HOVER : CLOSE;
            case LAYOUT -> hover ? LAYOUT_HOVER : LAYOUT;
            case ADD -> hover ? ADD_HOVER : ADD;
            case EDIT -> hover ? EDIT_HOVER : EDIT;
            case SEARCH -> hover ? SEARCH_HOVER : (active ? SEARCH_ACTIVE : SEARCH);
            case PLUS -> hover ? PLUS_HOVER : PLUS;
            case MINUS -> hover ? MINUS_HOVER : MINUS;
            case TRASH -> hover ? TRASH_HOVER : TRASH;
        };
        g.blit(tex, x, y, 0, 0, 12, 12, 12, 12);
    }

    /** 交易类型角标(格子左上角):购买/出售/交换/指令各一张材质 */
    public static void typeIcon(GuiGraphics g, int x, int y, ShopEntryType type) {
        ResourceLocation tex = switch (type) {
            case BUY -> BUY;
            case SELL -> SELL;
            case BARTER -> BARTER;
            case COMMAND -> COMMAND;
        };
        g.blit(tex, x, y, 0, 0, 12, 12, 12, 12);
    }

    /** 删除按钮(编辑模式,8x8,按用户自定义材质缩放绘制) */
    public static void trashIcon(GuiGraphics g, int x, int y, boolean hover) {
        g.blit(hover ? TRASH_HOVER : TRASH, x, y, 0, 0, 8, 8, 12, 12);
    }

    // ---------------- 价格背景条 ----------------

    /** 价格背景条九宫格边距 */
    private static final int PRICE_BAR_BORDER = 5;

    /** 价格文字后面的灰色背景条(宽度按文字自适应) */
    public static void priceBar(GuiGraphics g, int x, int y, int w) {
        if (ShopSurface.active()) return;
        blit9(g, PRICE_BAR, x, y, w, 10, 32, 12, PRICE_BAR_BORDER);
    }

    // ---------------- 滑块 ----------------

    public static void track(GuiGraphics g, int x, int y, int w) {
        if (ShopSurface.surface(g, "track_h",x,y,w,8,0)) return;
        blit9(g, TRACK, x, y, w, 8, 96, 8, 1);
    }

    public static void knob(GuiGraphics g, int x, int y, boolean hover) {
        if (ShopSurface.surface(g, "thumb_h",x,y,8,14,ShopSurface.state(hover,false,false))) return;
        g.blit(hover ? KNOB_HOVER : KNOB, x, y, 0, 0, 8, 14, 8, 14);
    }

    // ---------------- 输入框 ----------------

    /** 输入框九宫格边距 */
    private static final int INPUT_BORDER = 2;

    public static void input(GuiGraphics g, int x, int y, int w, int h, boolean focused) {
        if (ShopSurface.surface(g, "input",x,y,w,h,focused?com.qshop.client.presentation.ShopUi.FOCUSED:0)) return;
        blit9(g, focused ? INPUT_FOCUS : INPUT, x, y, w, h, 96, 12, INPUT_BORDER);
    }

    // ---------------- 勾选框 ----------------

    public static void checkbox(GuiGraphics g, int x, int y, boolean selected, boolean hover) {
        if (ShopSurface.surface(g, "checkbox",x,y,12,12,ShopSurface.state(hover,selected,false))) return;
        ResourceLocation tex = selected ? (hover ? CHECK_ON_HOVER : CHECK_ON) : (hover ? CHECK_OFF_HOVER : CHECK_OFF);
        g.blit(tex, x, y, 0, 0, 12, 12, 12, 12);
    }
}
