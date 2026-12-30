package com.qshop.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.qshop.client.layout.EntryGridLayout;
import com.qshop.config.QShopCommonConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Locale;

/**
 * Optional client-side layout editor. Offsets are persisted outside the world in config/qshop_layout.json.
 * The editor is intentionally gated by qshop-common.toml so normal players never see its controls.
 */
public final class ShopLayoutDebug {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String FILE_NAME = "qshop_layout.json";
    private static final ResourceLocation STYLE_FILE = ResourceLocation.fromNamespaceAndPath("qshop", "style.json");
    private static final ResourceLocation BUNDLED_LAYOUT = ResourceLocation.fromNamespaceAndPath("qshop", "qshop_layout.json");
    private static final int MAX_OFFSET = 512;
    private static final EnumMap<Layout, EnumMap<Widget, Position>> DEFAULT_POSITIONS = defaultPositions();
    private static final EnumMap<Layout, EnumMap<Widget, Position>> POSITIONS = emptyPositions();
    private static final EnumMap<TradeWidget, Position> DEFAULT_TRADE_POSITIONS = defaultTradePositions();
    private static final EnumMap<TradeWidget, Position> TRADE_POSITIONS = new EnumMap<>(TradeWidget.class);
    private static final EnumMap<PickerWidget, Position> DEFAULT_PICKER_POSITIONS = defaultPickerPositions();
    private static final EnumMap<PickerWidget, Position> PICKER_POSITIONS = new EnumMap<>(PickerWidget.class);
    private static final EnumMap<TabWidget, Position> DEFAULT_TAB_POSITIONS = defaultTabPositions();
    private static final EnumMap<TabWidget, Position> TAB_POSITIONS = new EnumMap<>(TabWidget.class);
    private static final EnumMap<TradePopupWidget, Position> DEFAULT_TRADE_POPUP_POSITIONS = defaultTradePopupPositions();
    private static final EnumMap<TradePopupWidget, Position> TRADE_POPUP_POSITIONS = new EnumMap<>(TradePopupWidget.class);
    private static final EnumMap<TradeChartPopupWidget, Position> DEFAULT_TRADE_CHART_POPUP_POSITIONS = defaultTradeChartPopupPositions();
    private static final EnumMap<TradeChartPopupWidget, Position> TRADE_CHART_POPUP_POSITIONS = new EnumMap<>(TradeChartPopupWidget.class);
    private static final EnumMap<Layout, EntryGridLayout.Anchors> GRID_ANCHORS = new EnumMap<>(Layout.class);
    static {
        for (Layout layout : Layout.values()) {
            GRID_ANCHORS.put(layout, new EntryGridLayout.Anchors());
        }
    }

    private static EntryGridLayout.Mode gridMode = EntryGridLayout.Mode.FITTED;
    private static Widget selected = Widget.GRID;
    private static TradeWidget selectedTrade = TradeWidget.PANEL;
    private static PickerWidget selectedPicker = PickerWidget.PANEL;
    private static TabWidget selectedTab = TabWidget.PANEL;
    private static TradePopupWidget selectedTradePopup = TradePopupWidget.PANEL;
    private static TradeChartPopupWidget selectedTradeChartPopup = TradeChartPopupWidget.PANEL;
    private static Layout activeLayout = Layout.WIDE;
    private static DebugScreen activeScreen = DebugScreen.SHOP;
    private static final int DEFAULT_CHART_UP = 0xFF4D4F;
    private static final int DEFAULT_CHART_DOWN = 0x3FD968;
    private static final int DEFAULT_CHART_FLAT = 0xC8CED8;
    private static final int DEFAULT_CHART_GRID = 0x343944;
    private static final int DEFAULT_CHART_BASELINE = 0xE5B84B;
    private static int styleFadeColor = -1;
    private static int styleChartUpColor = -1;
    private static int styleChartDownColor = -1;
    private static int styleChartFlatColor = -1;
    private static int styleChartGridColor = -1;
    private static int styleChartBaselineColor = -1;
    private static boolean enabled;
    private static boolean loaded;

    /**
     * 调试层识别的界面标识。这些名字同时是 {@code SCREENS.md} 里登记的开发对话用界面名,
     * 新增界面时两边要一起补,别让文档和代码各叫各的。
     */
    public enum DebugScreen {
        SHOP("Shop"),
        /**
         * 普通交易悬浮窗(无走势图)。作为 ShopScreen 内部浮层,打开时通过
         * {@link #setTradePopupScreen(DebugScreen)} 临时切换 F8 调试目标,关闭后回到主商店。
         */
        TRADE_POPUP("Trade popup"),
        /** 带价格走势图的交易悬浮窗(左侧走势图 + 右侧交易窗独立偏移)。 */
        TRADE_POPUP_CHART("Trade popup (chart)"),
        TRADE_SETTINGS("Trade settings"),
        ITEM_PICKER("Item browser"),
        TAB_SETTINGS("Tab settings"),
        SHOP_INFO("Shop info"),
        ITEM_NBT("Item NBT editor");

        private final String label;

        DebugScreen(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public enum Layout {
        STANDARD("7x3"),
        WIDE("8x4");

        private final String label;

        Layout(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        private static Layout from(boolean wide) {
            return wide ? WIDE : STANDARD;
        }
    }

    public enum Widget {
        PANEL("Panel"),
        TAB_BAR("Tab bar"),
        TAB_SCROLLBAR("Tab scrollbar"),
        GRID("Entry grid"),
        GRID_SCROLLBAR("Entry scrollbar"),
        ADD_BUTTON("Add entry button"),
        EDIT_BUTTON("Edit mode button"),
        SEARCH_BOX("Search box"),
        SEARCH_BUTTON("Search button"),
        LAYOUT_BUTTON("Layout button"),
        CLOSE_BUTTON("Close button");

        private final String label;

        Widget(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public enum TradeWidget {
        PANEL("Panel"),
        HEADER("Header"),
        TITLE_ROW("Title row"),
        DESCRIPTION_ROW("Description row"),
        DISPLAY_ROW("Display item row"),
        PLAYER_GIVE_ROW("Player payment row"),
        PLAYER_ITEM_ROW("Player item row"),
        SHOP_GIVE_ROW("Shop reward row"),
        SHOP_ITEM_ROW("Shop item row"),
        PRICE_ROW("Price row"),
        LIMITS_ROW("Limits row"),
        RESET_ROW("Reset row"),
        REQUIREMENTS_ROW("Requirements row"),
        STAGE_DESCRIPTION_ROW("Stage description row"),
        VISIBILITY_ROW("Visibility option"),
        TYPE_ROW("Derived type row"),
        COMMAND_HEADER("Command header"),
        COMMAND_ROWS("Command rows"),
        BOTTOM_ACTIONS("Bottom actions");

        private final String label;

        TradeWidget(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public enum PickerWidget {
        PANEL("Panel"),
        MODE_BUTTON("Mode button"),
        CLOSE_BUTTON("Close button"),
        BACK_BUTTON("Back button"),
        SEARCH_BOX("Search box"),
        GRID("Item grid");

        private final String label;

        PickerWidget(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public enum TabWidget {
        PANEL("Panel"),
        TITLE("Title"),
        NAME_ROW("Name row"),
        ICON_ROW("Icon row"),
        QUESTS_ROW("Quest requirements row"),
        STAGES_ROW("Stage requirements row"),
        STAGE_DESCRIPTIONS_ROW("Stage descriptions row"),
        DESCRIPTION_ROW("Description row"),
        VISIBILITY_ROW("Visibility option"),
        EMPTY_CONTENT_ROW("Empty content option"),
        DELETE_BUTTON("Delete button"),
        SAVE_BUTTON("Save button"),
        CANCEL_BUTTON("Cancel button");

        private final String label;

        TabWidget(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public enum TradePopupWidget {
        PANEL("Trade panel"),
        HEADER("Header"),
        CONTENT("Items & currencies"),
        LIMIT_INFO("Limit & max info"),
        QUANTITY_BOX("Quantity input"),
        SLIDER_ROW("Slider & step/max"),
        ACTION_BUTTONS("Trade & cancel buttons");

        private final String label;

        TradePopupWidget(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public enum TradeChartPopupWidget {
        PANEL("Trade panel"),
        HEADER("Header"),
        CONTENT("Items & currencies"),
        LIMIT_INFO("Limit & max info"),
        QUANTITY_BOX("Quantity input"),
        SLIDER_ROW("Slider & step/max"),
        ACTION_BUTTONS("Trade & cancel buttons"),
        CHART_PANEL("Chart panel"),
        CHART_HEADER("Chart header"),
        CHART_PLOT("Chart plot area"),
        CHART_STATS("Chart stats box"),
        CHART_FOOTER("Chart footer");

        private final String label;

        TradeChartPopupWidget(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        public static TradeChartPopupWidget fromBase(TradePopupWidget base) {
            return switch (base) {
                case PANEL -> PANEL;
                case HEADER -> HEADER;
                case CONTENT -> CONTENT;
                case LIMIT_INFO -> LIMIT_INFO;
                case QUANTITY_BOX -> QUANTITY_BOX;
                case SLIDER_ROW -> SLIDER_ROW;
                case ACTION_BUTTONS -> ACTION_BUTTONS;
            };
        }
    }

    private ShopLayoutDebug() {
    }

    public static void beginScreen(boolean wideLayout) {
        activeScreen = DebugScreen.SHOP;
        activeLayout = Layout.from(wideLayout);
        loaded = false;
        load();
    }

    public static void beginScreen(DebugScreen screen) {
        activeScreen = screen == null ? DebugScreen.SHOP : screen;
        loaded = false;
        load();
    }

    /** Selects the offset set used by the currently visible 7x3 or 8x4 screen. */
    public static void setLayout(boolean wideLayout) {
        activeScreen = DebugScreen.SHOP;
        activeLayout = Layout.from(wideLayout);
        load();
    }

    /**
     * 在 ShopScreen 内打开/关闭交易浮层时切换 F8 调试上下文(普通交易 / 带走势图交易 / 返回主商店)。
     * 不清空已加载缓存,也不影响主商店的 activeLayout。
     */
    public static void setTradePopupScreen(DebugScreen popupScreen) {
        load();
        if (popupScreen == DebugScreen.TRADE_POPUP || popupScreen == DebugScreen.TRADE_POPUP_CHART) {
            activeScreen = popupScreen;
        } else {
            activeScreen = DebugScreen.SHOP;
        }
    }

    public static boolean isEnabled() {
        return !ShopSurface.active() && enabled && QShopCommonConfig.layoutDebugEnabled();
    }

    public static boolean isConfiguredEnabled() {
        if(ShopSurface.active())return false;
        return QShopCommonConfig.layoutDebugEnabled();
    }

    public static boolean toggle() {
        if(ShopSurface.active())return false;
        if (!QShopCommonConfig.layoutDebugEnabled()) {
            return false;
        }
        load();
        enabled = !enabled;
        return enabled;
    }

    public static void setGridMode(EntryGridLayout.Mode mode) {
        gridMode = mode;
        if (mode == EntryGridLayout.Mode.FITTED && selected == Widget.GRID_SCROLLBAR) {
            selected = Widget.GRID;
        }
    }

    public static void selectGrid() {
        selected = Widget.GRID;
    }

    public static boolean moveGrid(int dx, int dy) {
        return GRID_ANCHORS.get(activeLayout).move(gridMode, defaultGridAnchor(activeLayout, gridMode), dx, dy);
    }

    public static void saveGrid() {
        save();
    }

    public static void resetGrid() {
        if (GRID_ANCHORS.get(activeLayout).reset(gridMode)) {
            save();
        }
    }

    public static Widget selected() {
        return selected;
    }

    public static TradeWidget selectedTrade() {
        return selectedTrade;
    }

    public static PickerWidget selectedPicker() {
        return selectedPicker;
    }

    public static TabWidget selectedTab() {
        return selectedTab;
    }

    public static TradePopupWidget selectedTradePopup() {
        return selectedTradePopup;
    }

    public static TradeChartPopupWidget selectedTradeChartPopup() {
        return selectedTradeChartPopup;
    }

    public static void selectNext(boolean reverse) {
        int direction = reverse ? -1 : 1;
        switch (activeScreen) {
            case TRADE_POPUP -> {
                TradePopupWidget[] widgets = TradePopupWidget.values();
                int index = selectedTradePopup.ordinal();
                selectedTradePopup = widgets[Math.floorMod(index + direction, widgets.length)];
            }
            case TRADE_POPUP_CHART -> {
                TradeChartPopupWidget[] widgets = TradeChartPopupWidget.values();
                int index = selectedTradeChartPopup.ordinal();
                selectedTradeChartPopup = widgets[Math.floorMod(index + direction, widgets.length)];
            }
            case TRADE_SETTINGS -> {
                TradeWidget[] widgets = TradeWidget.values();
                int index = selectedTrade.ordinal();
                selectedTrade = widgets[Math.floorMod(index + direction, widgets.length)];
            }
            case ITEM_PICKER -> {
                PickerWidget[] widgets = PickerWidget.values();
                int index = selectedPicker.ordinal();
                selectedPicker = widgets[Math.floorMod(index + direction, widgets.length)];
            }
            case TAB_SETTINGS -> {
                TabWidget[] widgets = TabWidget.values();
                int index = selectedTab.ordinal();
                selectedTab = widgets[Math.floorMod(index + direction, widgets.length)];
            }
            default -> {
                Widget[] widgets = Widget.values();
                int index = selected.ordinal();
                do {
                    index = Math.floorMod(index + direction, widgets.length);
                    selected = widgets[index];
                } while (selected == Widget.LAYOUT_BUTTON
                        || (selected == Widget.GRID_SCROLLBAR && gridMode == EntryGridLayout.Mode.FITTED));
            }
        }
    }

    public static int x(Widget widget, int normalX) {
        return ShopSurface.active()?normalX:normalX + position(widget).x();
    }

    public static int y(Widget widget, int normalY) {
        return ShopSurface.active()?normalY:normalY + position(widget).y();
    }

    public static int x(TradeWidget widget, int normalX) {
        return ShopSurface.active()?normalX:normalX + position(widget).x();
    }

    public static int y(TradeWidget widget, int normalY) {
        return ShopSurface.active()?normalY:normalY + position(widget).y();
    }

    public static int x(PickerWidget widget, int normalX) {
        return ShopSurface.active()?normalX:normalX + position(widget).x();
    }

    public static int y(PickerWidget widget, int normalY) {
        return ShopSurface.active()?normalY:normalY + position(widget).y();
    }

    public static int x(TabWidget widget, int normalX) {
        return ShopSurface.active()?normalX:normalX + position(widget).x();
    }

    public static int y(TabWidget widget, int normalY) {
        return ShopSurface.active()?normalY:normalY + position(widget).y();
    }

    public static int x(TradePopupWidget widget, int normalX) {
        return ShopSurface.active()?normalX:normalX + position(widget).x();
    }

    public static int y(TradePopupWidget widget, int normalY) {
        return ShopSurface.active()?normalY:normalY + position(widget).y();
    }

    public static int x(TradeChartPopupWidget widget, int normalX) {
        return ShopSurface.active()?normalX:normalX + position(widget).x();
    }

    public static int y(TradeChartPopupWidget widget, int normalY) {
        return ShopSurface.active()?normalY:normalY + position(widget).y();
    }

    public static int tradePopupX(boolean withChart, TradePopupWidget widget, int normalX) {
        return withChart ? x(TradeChartPopupWidget.fromBase(widget), normalX) : x(widget, normalX);
    }

    public static int tradePopupY(boolean withChart, TradePopupWidget widget, int normalY) {
        return withChart ? y(TradeChartPopupWidget.fromBase(widget), normalY) : y(widget, normalY);
    }

    /** Resource-pack theme color for the tab fade masks, with the client config as fallback. */
    public static int fadeColor() {
        load();
        return styleFadeColor >= 0 ? styleFadeColor : QShopCommonConfig.fadeColor();
    }

    /** 价格走势图上涨线条颜色(默认红色 #FF4D4F,可在材质包 assets/qshop/style.json colors.chart_up 覆盖)。 */
    public static int chartUpColor() {
        load();
        return styleChartUpColor >= 0 ? styleChartUpColor : DEFAULT_CHART_UP;
    }

    /** 价格走势图下跌线条颜色(默认绿色 #3FD968,可在材质包 assets/qshop/style.json colors.chart_down 覆盖)。 */
    public static int chartDownColor() {
        load();
        return styleChartDownColor >= 0 ? styleChartDownColor : DEFAULT_CHART_DOWN;
    }

    /** 价格走势图持平线条颜色(默认灰白 #C8CED8,可在 colors.chart_flat 覆盖)。 */
    public static int chartFlatColor() {
        load();
        return styleChartFlatColor >= 0 ? styleChartFlatColor : DEFAULT_CHART_FLAT;
    }

    /** 价格走势图辅助网格颜色(默认 #343944,可在 colors.chart_grid 覆盖)。 */
    public static int chartGridColor() {
        load();
        return styleChartGridColor >= 0 ? styleChartGridColor : DEFAULT_CHART_GRID;
    }

    /** 价格走势图 100% 基准线颜色(默认 #E5B84B,可在 colors.chart_baseline 覆盖)。 */
    public static int chartBaselineColor() {
        load();
        return styleChartBaselineColor >= 0 ? styleChartBaselineColor : DEFAULT_CHART_BASELINE;
    }

    public static void moveSelected(int dx, int dy) {
        if (!isEnabled()) {
            return;
        }
        switch (activeScreen) {
            case TRADE_POPUP -> {
                Position current = position(selectedTradePopup);
                TRADE_POPUP_POSITIONS.put(selectedTradePopup,
                        new Position(clamp(current.x() + dx), clamp(current.y() + dy)));
            }
            case TRADE_POPUP_CHART -> {
                Position current = position(selectedTradeChartPopup);
                TRADE_CHART_POPUP_POSITIONS.put(selectedTradeChartPopup,
                        new Position(clamp(current.x() + dx), clamp(current.y() + dy)));
            }
            case TRADE_SETTINGS -> {
                Position current = position(selectedTrade);
                TRADE_POSITIONS.put(selectedTrade,
                        new Position(clamp(current.x() + dx), clamp(current.y() + dy)));
            }
            case ITEM_PICKER -> {
                Position current = position(selectedPicker);
                PICKER_POSITIONS.put(selectedPicker,
                        new Position(clamp(current.x() + dx), clamp(current.y() + dy)));
            }
            case TAB_SETTINGS -> {
                Position current = position(selectedTab);
                TAB_POSITIONS.put(selectedTab,
                        new Position(clamp(current.x() + dx), clamp(current.y() + dy)));
            }
            default -> {
                if (selected == Widget.GRID) {
                    if (moveGrid(dx, dy)) {
                        saveGrid();
                    }
                    return;
                }
                Position current = position(selected);
                POSITIONS.get(activeLayout).put(selected,
                        new Position(clamp(current.x() + dx), clamp(current.y() + dy)));
            }
        }
        save();
    }

    public static void renderOverlay(GuiGraphics graphics, Font font,
                                     int x, int y, int width, int height) {
        if (!isEnabled()) {
            return;
        }
        int right = x + Math.max(1, width);
        int bottom = y + Math.max(1, height);
        graphics.fill(x, y, right, y + 1, 0xFFFFD54F);
        graphics.fill(x, bottom - 1, right, bottom, 0xFFFFD54F);
        graphics.fill(x, y, x + 1, bottom, 0xFFFFD54F);
        graphics.fill(right - 1, y, right, bottom, 0xFFFFD54F);

        String context = activeScreen == DebugScreen.SHOP ? activeLayout.label() : activeScreen.label();
        String label = "F8 Debug | " + context + " | Tab: " + selectedLabel()
                + " | arrows: 5px | Alt: 1px";
        Position selectedPosition = selectedPosition();
        String offset = "offset " + selectedPosition.x() + ", " + selectedPosition.y();
        if (activeScreen == DebugScreen.SHOP) {
            String modeKey = gridMode == EntryGridLayout.Mode.SCROLLING
                    ? "qshop.gui.layout.grid_scrolling" : "qshop.gui.layout.grid_fitted";
            label = label + " | " + Component.translatable(modeKey).getString();
            if (selected == Widget.GRID) {
                offset = Component.translatable("qshop.gui.layout.grid_controls",
                        selectedPosition.x(), selectedPosition.y()).getString();
            }
        }
        int textWidth = Math.max(font.width(label), font.width(offset));
        int panelX = 4;
        int panelY = 4;
        graphics.fill(panelX - 2, panelY - 2, panelX + textWidth + 4,
                panelY + font.lineHeight * 2 + 3, 0xCC111111);
        graphics.drawString(font, Component.literal(label), panelX, panelY, 0xFFFFD54F, false);
        graphics.drawString(font, Component.literal(offset), panelX,
                panelY + font.lineHeight, 0xFFFFFFFF, false);
    }

    private static EntryGridLayout.Anchor defaultGridAnchor(Layout layout, EntryGridLayout.Mode mode) {
        Position baseline = DEFAULT_POSITIONS.get(layout).get(Widget.GRID);
        return new EntryGridLayout.Anchor(mode == EntryGridLayout.Mode.SCROLLING ? baseline.x() : 0, baseline.y());
    }

    private static Position position(Widget widget) {
        if (widget == Widget.GRID) {
            EntryGridLayout.Anchor anchor = GRID_ANCHORS.get(activeLayout)
                    .offset(gridMode, defaultGridAnchor(activeLayout, gridMode));
            return new Position(anchor.x(), anchor.y());
        }
        EnumMap<Widget, Position> positions = POSITIONS.get(activeLayout);
        EnumMap<Widget, Position> defaults = DEFAULT_POSITIONS.get(activeLayout);
        return positions.getOrDefault(widget, defaults.getOrDefault(widget, new Position(0, 0)));
    }

    private static Position position(TradeWidget widget) {
        return TRADE_POSITIONS.getOrDefault(widget,
                DEFAULT_TRADE_POSITIONS.getOrDefault(widget, new Position(0, 0)));
    }

    private static Position position(PickerWidget widget) {
        return PICKER_POSITIONS.getOrDefault(widget,
                DEFAULT_PICKER_POSITIONS.getOrDefault(widget, new Position(0, 0)));
    }

    private static Position position(TabWidget widget) {
        return TAB_POSITIONS.getOrDefault(widget,
                DEFAULT_TAB_POSITIONS.getOrDefault(widget, new Position(0, 0)));
    }

    private static Position position(TradePopupWidget widget) {
        return TRADE_POPUP_POSITIONS.getOrDefault(widget,
                DEFAULT_TRADE_POPUP_POSITIONS.getOrDefault(widget, new Position(0, 0)));
    }

    private static Position position(TradeChartPopupWidget widget) {
        return TRADE_CHART_POPUP_POSITIONS.getOrDefault(widget,
                DEFAULT_TRADE_CHART_POPUP_POSITIONS.getOrDefault(widget, new Position(0, 0)));
    }

    private static Position selectedPosition() {
        return switch (activeScreen) {
            case TRADE_POPUP -> position(selectedTradePopup);
            case TRADE_POPUP_CHART -> position(selectedTradeChartPopup);
            case TRADE_SETTINGS -> position(selectedTrade);
            case ITEM_PICKER -> position(selectedPicker);
            case TAB_SETTINGS -> position(selectedTab);
            default -> position(selected);
        };
    }

    private static String selectedLabel() {
        return switch (activeScreen) {
            case TRADE_POPUP -> selectedTradePopup.label();
            case TRADE_POPUP_CHART -> selectedTradeChartPopup.label();
            case TRADE_SETTINGS -> selectedTrade.label();
            case ITEM_PICKER -> selectedPicker.label();
            case TAB_SETTINGS -> selectedTab.label();
            default -> selected.label();
        };
    }

    private static EnumMap<Layout, EnumMap<Widget, Position>> emptyPositions() {
        EnumMap<Layout, EnumMap<Widget, Position>> positions = new EnumMap<>(Layout.class);
        for (Layout layout : Layout.values()) {
            positions.put(layout, new EnumMap<>(Widget.class));
        }
        return positions;
    }

    private static EnumMap<Layout, EnumMap<Widget, Position>> defaultPositions() {
        EnumMap<Layout, EnumMap<Widget, Position>> positions = emptyPositions();
        EnumMap<Widget, Position> standard = positions.get(Layout.STANDARD);
        standard.put(Widget.PANEL, new Position(0, 0));
        standard.put(Widget.TAB_BAR, new Position(6, 0));
        standard.put(Widget.TAB_SCROLLBAR, new Position(0, 0));
        standard.put(Widget.GRID, new Position(0, 0));
        standard.put(Widget.GRID_SCROLLBAR, new Position(1, -1));
        standard.put(Widget.ADD_BUTTON, new Position(27, -3));
        standard.put(Widget.EDIT_BUTTON, new Position(21, -3));
        standard.put(Widget.SEARCH_BOX, new Position(-1, -19));
        standard.put(Widget.SEARCH_BUTTON, new Position(15, -3));
        standard.put(Widget.LAYOUT_BUTTON, new Position(9, -3));
        standard.put(Widget.CLOSE_BUTTON, new Position(3, -3));

        EnumMap<Widget, Position> wide = positions.get(Layout.WIDE);
        wide.put(Widget.PANEL, new Position(0, 0));
        wide.put(Widget.TAB_BAR, new Position(6, 0));
        wide.put(Widget.TAB_SCROLLBAR, new Position(0, 0));
        wide.put(Widget.GRID, new Position(4, -14));
        wide.put(Widget.GRID_SCROLLBAR, new Position(-2, 0));
        wide.put(Widget.ADD_BUTTON, new Position(27, -4));
        wide.put(Widget.EDIT_BUTTON, new Position(21, -4));
        wide.put(Widget.SEARCH_BOX, new Position(-1, -20));
        wide.put(Widget.SEARCH_BUTTON, new Position(15, -4));
        wide.put(Widget.LAYOUT_BUTTON, new Position(9, -4));
        wide.put(Widget.CLOSE_BUTTON, new Position(3, -4));
        return positions;
    }

    private static EnumMap<TradeWidget, Position> defaultTradePositions() {
        EnumMap<TradeWidget, Position> positions = new EnumMap<>(TradeWidget.class);
        for (TradeWidget widget : TradeWidget.values()) {
            positions.put(widget, new Position(0, 0));
        }
        return positions;
    }

    private static EnumMap<PickerWidget, Position> defaultPickerPositions() {
        EnumMap<PickerWidget, Position> positions = new EnumMap<>(PickerWidget.class);
        for (PickerWidget widget : PickerWidget.values()) {
            positions.put(widget, new Position(0, 0));
        }
        return positions;
    }

    private static EnumMap<TabWidget, Position> defaultTabPositions() {
        EnumMap<TabWidget, Position> positions = new EnumMap<>(TabWidget.class);
        for (TabWidget widget : TabWidget.values()) {
            positions.put(widget, new Position(0, 0));
        }
        positions.put(TabWidget.NAME_ROW, new Position(0, -5));
        positions.put(TabWidget.ICON_ROW, new Position(0, -10));
        positions.put(TabWidget.QUESTS_ROW, new Position(0, -11));
        positions.put(TabWidget.STAGES_ROW, new Position(0, 9));
        positions.put(TabWidget.STAGE_DESCRIPTIONS_ROW, new Position(0, 9));
        positions.put(TabWidget.DESCRIPTION_ROW, new Position(0, -46));
        positions.put(TabWidget.VISIBILITY_ROW, new Position(0, -10));
        positions.put(TabWidget.EMPTY_CONTENT_ROW, new Position(0, -11));
        positions.put(TabWidget.DELETE_BUTTON, new Position(0, -15));
        positions.put(TabWidget.SAVE_BUTTON, new Position(0, -15));
        positions.put(TabWidget.CANCEL_BUTTON, new Position(0, -20));
        return positions;
    }

    private static EnumMap<TradePopupWidget, Position> defaultTradePopupPositions() {
        EnumMap<TradePopupWidget, Position> positions = new EnumMap<>(TradePopupWidget.class);
        for (TradePopupWidget widget : TradePopupWidget.values()) {
            positions.put(widget, new Position(0, 0));
        }
        return positions;
    }

    private static EnumMap<TradeChartPopupWidget, Position> defaultTradeChartPopupPositions() {
        EnumMap<TradeChartPopupWidget, Position> positions = new EnumMap<>(TradeChartPopupWidget.class);
        for (TradeChartPopupWidget widget : TradeChartPopupWidget.values()) {
            positions.put(widget, new Position(0, 0));
        }
        positions.put(TradeChartPopupWidget.PANEL, new Position(4, 0));
        positions.put(TradeChartPopupWidget.CHART_PANEL, new Position(2, 0));
        return positions;
    }

    private static int clamp(int value) {
        return Math.max(-MAX_OFFSET, Math.min(MAX_OFFSET, value));
    }

    private static Path file() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve(FILE_NAME);
    }

    private static void load() {
        if (loaded) {
            return;
        }
        loaded = true;
        for (EnumMap<Widget, Position> positions : POSITIONS.values()) {
            positions.clear();
        }
        GRID_ANCHORS.values().forEach(EntryGridLayout.Anchors::clear);
        TRADE_POSITIONS.clear();
        PICKER_POSITIONS.clear();
        TAB_POSITIONS.clear();
        TRADE_POPUP_POSITIONS.clear();
        TRADE_CHART_POPUP_POSITIONS.clear();
        styleFadeColor = -1;
        styleChartUpColor = -1;
        styleChartDownColor = -1;
        styleChartFlatColor = -1;
        styleChartGridColor = -1;
        styleChartBaselineColor = -1;
        loadResourcePackStyle(BUNDLED_LAYOUT);
        loadResourcePackStyle(STYLE_FILE);
        loadLocalLayout();
    }

    private static void loadResourcePackStyle(ResourceLocation location) {
        try {
            Minecraft minecraft = Minecraft.getInstance();
            Resource resource = minecraft.getResourceManager().getResource(location).orElse(null);
            if (resource == null) {
                return;
            }
            try (Reader reader = new InputStreamReader(resource.open(), StandardCharsets.UTF_8)) {
                readStyleJson(reader, false);
            }
        } catch (Exception exception) {
            System.err.println("[qshop] Could not read resource-pack style JSON: " + exception.getMessage());
        }
    }

    private static void loadLocalLayout() {
        Path file = file();
        if (!Files.isRegularFile(file)) {
            return;
        }
        try (Reader reader = Files.newBufferedReader(file)) {
            readStyleJson(reader, true);
        } catch (Exception exception) {
            System.err.println("[qshop] Could not read layout debug JSON: " + exception.getMessage());
        }
    }

    private static void readStyleJson(Reader reader, boolean localFile) throws IOException {
        JsonElement root = JsonParser.parseReader(reader);
        if (!root.isJsonObject()) {
            return;
        }
        JsonObject rootObject = root.getAsJsonObject();
        readStyle(rootObject);
        JsonObject layouts = rootObject.getAsJsonObject("layouts");
        if (layouts != null) {
            for (Layout layout : Layout.values()) {
                JsonElement rawLayout = layouts.get(layout.name().toLowerCase(Locale.ROOT));
                if (rawLayout != null && rawLayout.isJsonObject()) {
                    JsonObject layoutObject = rawLayout.getAsJsonObject();
                    JsonObject widgets = layoutObject.getAsJsonObject("widgets");
                    if (widgets != null) {
                        readWidgets(widgets, layout, localFile);
                    }
                }
            }
        } else {
            // Version 1 stored one shared widget map. Keep it as the 7x3 offsets;
            // the 8x4 layout starts with independent default offsets.
            JsonObject widgets = rootObject.getAsJsonObject("widgets");
            if (widgets != null) {
                readWidgets(widgets, Layout.STANDARD, localFile);
            }
        }

        JsonObject screens = rootObject.getAsJsonObject("screens");
        if (screens != null) {
            JsonElement trade = screens.get("trade_settings");
            if (trade != null && trade.isJsonObject()) {
                readTradeWidgets(trade.getAsJsonObject().getAsJsonObject("widgets"));
            }
            JsonElement picker = screens.get("item_picker");
            if (picker != null && picker.isJsonObject()) {
                readPickerWidgets(picker.getAsJsonObject().getAsJsonObject("widgets"));
            }
            JsonElement tab = screens.get("tab_settings");
            if (tab != null && tab.isJsonObject()) {
                readTabWidgets(tab.getAsJsonObject().getAsJsonObject("widgets"));
            }
            JsonElement tradePopup = screens.get("trade_popup");
            if (tradePopup != null && tradePopup.isJsonObject()) {
                readTradePopupWidgets(tradePopup.getAsJsonObject().getAsJsonObject("widgets"));
            }
            JsonElement tradePopupChart = screens.get("trade_popup_chart");
            if (tradePopupChart != null && tradePopupChart.isJsonObject()) {
                readTradeChartPopupWidgets(tradePopupChart.getAsJsonObject().getAsJsonObject("widgets"));
            }
        }
    }

    private static void readWidgets(JsonObject widgets, Layout layout, boolean localFile) {
        EntryGridLayout.Anchors anchors = GRID_ANCHORS.get(layout);
        for (EntryGridLayout.Mode mode : EntryGridLayout.Mode.values()) {
            JsonElement raw = widgets.get(mode.configKey());
            if (raw != null && raw.isJsonObject()) {
                JsonObject value = raw.getAsJsonObject();
                anchors.load(mode, localFile, new EntryGridLayout.Anchor(readInt(value, "x"), readInt(value, "y")));
            }
        }
        EnumMap<Widget, Position> positions = POSITIONS.get(layout);
        for (Widget widget : Widget.values()) {
            if (widget == Widget.GRID) {
                continue;
            }
            JsonElement raw = widgets.get(widget.name().toLowerCase(Locale.ROOT));
            if (raw == null || !raw.isJsonObject()) {
                continue;
            }
            JsonObject value = raw.getAsJsonObject();
            positions.put(widget, new Position(clamp(readInt(value, "x")), clamp(readInt(value, "y"))));
        }
        // Version 2 used one shared top_controls offset for the text buttons.
        // Keep that user adjustment as the initial offset for both new icons.
        JsonElement legacy = widgets.get("top_controls");
        if (legacy != null && legacy.isJsonObject()) {
            Position legacyPosition = new Position(clamp(readInt(legacy.getAsJsonObject(), "x")),
                    clamp(readInt(legacy.getAsJsonObject(), "y")));
            JsonElement addButton = widgets.get("add_button");
            JsonElement editButton = widgets.get("edit_button");
            if (addButton == null || !addButton.isJsonObject()) {
                positions.put(Widget.ADD_BUTTON, legacyPosition);
            }
            if (editButton == null || !editButton.isJsonObject()) {
                positions.put(Widget.EDIT_BUTTON, legacyPosition);
            }
        }
    }

    private static void readStyle(JsonObject rootObject) {
        JsonObject colors = rootObject.getAsJsonObject("colors");
        if (colors == null) {
            return;
        }
        Integer parsed = readColor(colors.get("fade_mask"));
        if (parsed != null) {
            styleFadeColor = parsed;
        }
        Integer chartUp = readColor(colors.get("chart_up"));
        if (chartUp != null) {
            styleChartUpColor = chartUp;
        }
        Integer chartDown = readColor(colors.get("chart_down"));
        if (chartDown != null) {
            styleChartDownColor = chartDown;
        }
        Integer chartFlat = readColor(colors.get("chart_flat"));
        if (chartFlat != null) {
            styleChartFlatColor = chartFlat;
        }
        Integer chartGrid = readColor(colors.get("chart_grid"));
        if (chartGrid != null) {
            styleChartGridColor = chartGrid;
        }
        Integer chartBaseline = readColor(colors.get("chart_baseline"));
        if (chartBaseline != null) {
            styleChartBaselineColor = chartBaseline;
        }
    }

    private static Integer readColor(JsonElement value) {
        if (value == null || !value.isJsonPrimitive()) {
            return null;
        }
        try {
            if (value.getAsJsonPrimitive().isNumber()) {
                return value.getAsInt() & 0xFFFFFF;
            }
            if (!value.getAsJsonPrimitive().isString()) {
                return null;
            }
            String text = value.getAsString().trim();
            if (text.startsWith("#")) {
                text = text.substring(1);
            } else if (text.startsWith("0x") || text.startsWith("0X")) {
                text = text.substring(2);
            }
            if (text.length() != 6) {
                return null;
            }
            return Integer.parseInt(text, 16) & 0xFFFFFF;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static int readInt(JsonObject object, String key) {
        JsonElement value = object.get(key);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()
                ? value.getAsInt() : 0;
    }

    private static void readTradeWidgets(JsonObject widgets) {
        if (widgets == null) {
            return;
        }
        for (TradeWidget widget : TradeWidget.values()) {
            JsonElement raw = widgets.get(widget.name().toLowerCase(Locale.ROOT));
            if (raw != null && raw.isJsonObject()) {
                JsonObject value = raw.getAsJsonObject();
                TRADE_POSITIONS.put(widget,
                        new Position(clamp(readInt(value, "x")), clamp(readInt(value, "y"))));
            }
        }
    }

    private static void readPickerWidgets(JsonObject widgets) {
        if (widgets == null) {
            return;
        }
        for (PickerWidget widget : PickerWidget.values()) {
            JsonElement raw = widgets.get(widget.name().toLowerCase(Locale.ROOT));
            if (raw != null && raw.isJsonObject()) {
                JsonObject value = raw.getAsJsonObject();
                PICKER_POSITIONS.put(widget,
                        new Position(clamp(readInt(value, "x")), clamp(readInt(value, "y"))));
            }
        }
    }

    private static void readTabWidgets(JsonObject widgets) {
        if (widgets == null) {
            return;
        }
        for (TabWidget widget : TabWidget.values()) {
            JsonElement raw = widgets.get(widget.name().toLowerCase(Locale.ROOT));
            if (raw != null && raw.isJsonObject()) {
                JsonObject value = raw.getAsJsonObject();
                TAB_POSITIONS.put(widget,
                        new Position(clamp(readInt(value, "x")), clamp(readInt(value, "y"))));
            }
        }
    }

    private static void readTradePopupWidgets(JsonObject widgets) {
        if (widgets == null) {
            return;
        }
        for (TradePopupWidget widget : TradePopupWidget.values()) {
            JsonElement raw = widgets.get(widget.name().toLowerCase(Locale.ROOT));
            if (raw != null && raw.isJsonObject()) {
                JsonObject value = raw.getAsJsonObject();
                TRADE_POPUP_POSITIONS.put(widget,
                        new Position(clamp(readInt(value, "x")), clamp(readInt(value, "y"))));
            }
        }
    }

    private static void readTradeChartPopupWidgets(JsonObject widgets) {
        if (widgets == null) {
            return;
        }
        for (TradeChartPopupWidget widget : TradeChartPopupWidget.values()) {
            JsonElement raw = widgets.get(widget.name().toLowerCase(Locale.ROOT));
            if (raw != null && raw.isJsonObject()) {
                JsonObject value = raw.getAsJsonObject();
                TRADE_CHART_POPUP_POSITIONS.put(widget,
                        new Position(clamp(readInt(value, "x")), clamp(readInt(value, "y"))));
            }
        }
    }

    private static void save() {
        JsonObject root = new JsonObject();
        root.addProperty("version", 4);
        root.addProperty("description", "Component offsets relative to each QShop layout.");
        JsonObject layouts = new JsonObject();
        for (Layout layout : Layout.values()) {
            JsonObject layoutObject = new JsonObject();
            layoutObject.addProperty("label", layout.label());
            JsonObject widgets = new JsonObject();
            for (Widget widget : Widget.values()) {
                if (widget == Widget.GRID) {
                    continue;
                }
                Position defaultPosition = DEFAULT_POSITIONS.get(layout).getOrDefault(widget, new Position(0, 0));
                Position position = POSITIONS.get(layout).getOrDefault(widget, defaultPosition);
                JsonObject value = new JsonObject();
                value.addProperty("x", position.x());
                value.addProperty("y", position.y());
                widgets.add(widget.name().toLowerCase(Locale.ROOT), value);
            }
            for (EntryGridLayout.Mode mode : EntryGridLayout.Mode.values()) {
                EntryGridLayout.Anchor anchor = GRID_ANCHORS.get(layout).saved(mode);
                if (anchor != null) {
                    widgets.add(mode.configKey(), positionJson(new Position(anchor.x(), anchor.y())));
                }
            }
            layoutObject.add("widgets", widgets);
            layouts.add(layout.name().toLowerCase(Locale.ROOT), layoutObject);
        }
        root.add("layouts", layouts);

        JsonObject screens = new JsonObject();
        screens.add("trade_settings", saveTradeWidgets("Trade settings", TRADE_POSITIONS, DEFAULT_TRADE_POSITIONS));
        screens.add("item_picker", savePickerWidgets("Item browser", PICKER_POSITIONS, DEFAULT_PICKER_POSITIONS));
        screens.add("tab_settings", saveTabWidgets("Tab settings", TAB_POSITIONS, DEFAULT_TAB_POSITIONS));
        screens.add("trade_popup", saveTradePopupWidgets("Trade popup", TRADE_POPUP_POSITIONS, DEFAULT_TRADE_POPUP_POSITIONS));
        screens.add("trade_popup_chart", saveTradeChartPopupWidgets("Trade popup (chart)",
                TRADE_CHART_POPUP_POSITIONS, DEFAULT_TRADE_CHART_POPUP_POSITIONS));
        root.add("screens", screens);
        Path file = file();
        try {
            Files.createDirectories(file.getParent());
            try (Writer writer = Files.newBufferedWriter(file)) {
                GSON.toJson(root, writer);
            }
        } catch (IOException exception) {
            System.err.println("[qshop] Could not save layout debug JSON: " + exception.getMessage());
        }
    }

    private static JsonObject saveTradeWidgets(String label,
                                                EnumMap<TradeWidget, Position> positions,
                                                EnumMap<TradeWidget, Position> defaults) {
        JsonObject screen = new JsonObject();
        screen.addProperty("label", label);
        JsonObject widgets = new JsonObject();
        for (TradeWidget widget : TradeWidget.values()) {
            Position position = positions.getOrDefault(widget, defaults.getOrDefault(widget, new Position(0, 0)));
            widgets.add(widget.name().toLowerCase(Locale.ROOT), positionJson(position));
        }
        screen.add("widgets", widgets);
        return screen;
    }

    private static JsonObject savePickerWidgets(String label,
                                                EnumMap<PickerWidget, Position> positions,
                                                EnumMap<PickerWidget, Position> defaults) {
        JsonObject screen = new JsonObject();
        screen.addProperty("label", label);
        JsonObject widgets = new JsonObject();
        for (PickerWidget widget : PickerWidget.values()) {
            Position position = positions.getOrDefault(widget, defaults.getOrDefault(widget, new Position(0, 0)));
            widgets.add(widget.name().toLowerCase(Locale.ROOT), positionJson(position));
        }
        screen.add("widgets", widgets);
        return screen;
    }

    private static JsonObject saveTabWidgets(String label,
                                              EnumMap<TabWidget, Position> positions,
                                              EnumMap<TabWidget, Position> defaults) {
        JsonObject screen = new JsonObject();
        screen.addProperty("label", label);
        JsonObject widgets = new JsonObject();
        for (TabWidget widget : TabWidget.values()) {
            Position position = positions.getOrDefault(widget, defaults.getOrDefault(widget, new Position(0, 0)));
            widgets.add(widget.name().toLowerCase(Locale.ROOT), positionJson(position));
        }
        screen.add("widgets", widgets);
        return screen;
    }

    private static JsonObject saveTradePopupWidgets(String label,
                                                    EnumMap<TradePopupWidget, Position> positions,
                                                    EnumMap<TradePopupWidget, Position> defaults) {
        JsonObject screen = new JsonObject();
        screen.addProperty("label", label);
        JsonObject widgets = new JsonObject();
        for (TradePopupWidget widget : TradePopupWidget.values()) {
            Position position = positions.getOrDefault(widget, defaults.getOrDefault(widget, new Position(0, 0)));
            widgets.add(widget.name().toLowerCase(Locale.ROOT), positionJson(position));
        }
        screen.add("widgets", widgets);
        return screen;
    }

    private static JsonObject saveTradeChartPopupWidgets(String label,
                                                         EnumMap<TradeChartPopupWidget, Position> positions,
                                                         EnumMap<TradeChartPopupWidget, Position> defaults) {
        JsonObject screen = new JsonObject();
        screen.addProperty("label", label);
        JsonObject widgets = new JsonObject();
        for (TradeChartPopupWidget widget : TradeChartPopupWidget.values()) {
            Position position = positions.getOrDefault(widget, defaults.getOrDefault(widget, new Position(0, 0)));
            widgets.add(widget.name().toLowerCase(Locale.ROOT), positionJson(position));
        }
        screen.add("widgets", widgets);
        return screen;
    }

    private static JsonObject positionJson(Position position) {
        JsonObject value = new JsonObject();
        value.addProperty("x", position.x());
        value.addProperty("y", position.y());
        return value;
    }

    private record Position(int x, int y) {
    }
}
