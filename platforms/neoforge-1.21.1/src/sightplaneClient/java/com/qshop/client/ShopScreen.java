package com.qshop.client;

import com.qshop.client.presentation.ShopUi;
import com.qshop.client.presentation.ShopInputFieldPolicy;

import com.qshop.client.layout.EntryGridLayout;
import com.qshop.client.layout.ShopPresentation;

import com.qshop.api.CurrencyMath;
import com.qshop.api.DynamicPricingMath;
import com.qshop.currency.Currency;
import com.qshop.currency.CurrencyDisplays;
import com.qshop.config.QShopCommonConfig;
import com.qshop.net.AddTabPacket;
import com.qshop.net.ClientShopEntry;
import com.qshop.net.ClientTab;
import com.qshop.net.CopyEntryPacket;
import com.qshop.net.MoveTabPacket;
import com.qshop.net.OpenShopPacket;
import com.qshop.net.QShopNetwork;
import com.qshop.net.RemoveEntryPacket;
import com.qshop.net.RemoveTabPacket;
import com.qshop.net.ReorderEntryPacket;
import com.qshop.net.SwapEntryPacket;
import com.qshop.net.TradePacket;
import com.qshop.net.jei.StableEntryRef;
import com.qshop.network.ShopViewModel;
import com.qshop.network.TradeRequest;
import com.qshop.shop.CurrencyAmount;
import com.qshop.shop.ShopEntryType;
import com.qshop.trade.ItemHelper;
import com.qshop.util.QLang;
import com.qshop.util.QText;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.Set;
import java.util.UUID;

/**
 * 商店主界面:可切换 7x3 / 8x4 的列 x 行网格,平滑滚动动画;
 * 点击条目打开交易子窗口;编辑模式支持拖拽交换排序、右键菜单(悬浮式,不替换界面)。
 */
public class ShopScreen extends QShopScreen {

    private static final int GUI_W = 250;
    private static final int GUI_W_WIDE = 280;
    private static final int GUI_H = 200;
    // 原版 renderItemDecorations 会把基础层数量文字提升约 +200Z；幽灵必须高于它。
    private static final float DRAG_LAYER_Z = 350.0f;
    private static final float TAB_MASK_LAYER_Z = 300.0f;
    private static final float TRADE_LAYER_Z = 400.0f;
    private static final float MENU_LAYER_Z = 600.0f;

    // ---- 左侧子商店 tab 栏(在主面板左侧) ----
    private static final int TAB_BAR_W = 46;
    private static int paneGap() {return ShopSurface.metric("paneGap",6);}
    private static int chartGap() {return ShopSurface.metric("paneGap",CHART_GAP);}

    private static final int TAB_W = 40;
    private static final int TAB_H = 24;
    private static final int TAB_PITCH = 26;
    /** tab 列表区域:从 y+38 到 y+38+TAB_LIST_H(给底部余额留位) */
    private static final int TAB_LIST_H = 146;
    /** 列表上下渐隐遮罩高度(滚动时内容淡出;也是留白死区,保证条目能完整显示) */
    private static final int TAB_MASK_H = 10;
    private int tabScroll = 0;
    private float tabScrollAnim = 0;

    final OpenShopPacket data;
    final ShopViewModel view;
    private final List<ClientTab> visibleTabs = new ArrayList<>();
    int scroll = 0;
    boolean editMode = false;

    /**
     * 编辑模式开关的记忆(客户端会话级):开启后跨关闭/重开商店界面保持,
     * 需手动关闭才能回到非编辑模式。生存模式(服务端 editing=false)优先级更高,强制关闭。
     */
    private static boolean rememberedEditMode = false;

    /** 在服务端刷新回包到达前,由编辑操作显式保存当前模式。 */
    static void rememberEditModeForTransition(boolean editMode) {
        rememberedEditMode = editMode;
    }

    static boolean rememberedEditMode() {
        return rememberedEditMode;
    }

    /**
     * 客户端会话内按商店记忆最近打开的子商店。使用 tab UUID 而不是序号,
     * 避免子商店排序后恢复到错误的 tab。
     */
    private static final Map<String, String> rememberedTabUuids = new HashMap<>();

    int activeTab = 0;
    private int requestedServerTab = 0;
    private ClientShopEntry initialJeiEntry;
    private StableEntryRef jeiFocus;

    private ShopSurfaceLayout.Store store;
    private QIconButton headerAddButton,headerEditButton,headerSearchButton,headerCloseButton;
    private int left;
    private int top;
    private boolean wideLayout;
    private float scrollAnim = 0;

    // ---- 当前布局几何(标准 7x3 / 宽面板 8x4) ----
    private int cols = 6;
    private int rows = 3;
    private int cellW = 38;
    private int cellH = 48;
    /**
     * 格子价格的默认绘制缩放。
     * <p>插件可以通过 {@code CurrencyPriceDisplay#compactScale} 单独指定某个货币的缩放：
     * 面额文本（{@code 18 银 60 铜}）比原来的 {@code 2.2K 铜} 宽，需要更小的倍数才放得下两档。
     * 没有插件指定时用这个默认值，画面与引入钩子之前一致。</p>
     */
    private static final float DEFAULT_PRICE_SCALE = 0.6f;
    private int stepX = 38;
    private int stepY = 49;
    private int visible = 18;

    // ---- 虚拟网格排布(支持 1×1 与 2×1 宽格子混排,scroll 表示纵向像素偏移) ----
    private record PlacedCell(int entryIndex, int row, int col, int colSpan) {
    }

    private record PopupIconHit(int x, int y, int w, int h, ItemStack stack) {
    }

    private record CellItemHit(int entryIndex, int x, int y, int w, int h, ItemStack stack) {
    }

    private final List<PlacedCell> placedCells = new ArrayList<>();
    private int totalGridRows = 0;
    private EntryGridLayout.Mode gridMode = EntryGridLayout.Mode.FITTED;
    private boolean gridDebugCaptured;
    private boolean gridDebugDragging;
    private boolean gridDebugMoved;
    private double gridDebugMouseX;
    private double gridDebugMouseY;
    private final List<PopupIconHit> popupIconHits = new ArrayList<>();
    private final List<CellItemHit> cellItemHits = new ArrayList<>();

    // ---- 编辑模式拖拽排序状态 ----
    private int pressedIndex = -1;
    private boolean dragActive = false;

    // ---- 滚动条拖动状态(与条目拖拽排序互斥) ----
    private boolean draggingGridScrollbar = false;
    private boolean draggingTabScrollbar = false;

    // ---- 编辑模式右键菜单(悬浮在商店界面上,不替换屏幕) ----
    private static final int MENU_W = 96;
    private static final int MENU_H = 80;
    private int menuIndex = -1;
    private int menuX = 0;
    private int menuY = 0;

    // ---- 编辑模式:子商店(tab)右键菜单(编辑/删除/上移/下移) ----
    private int tabMenuIndex = -1;
    private int tabMenuX = 0;
    private int tabMenuY = 0;
    private ShopSurfaceLayout.ActionList formalMenu;
    private int formalMenuOffset,formalMenuFocus=-1;
    private String formalMenuTab="",formalMenuEntry="";
    private int formalMenuServerTab=-1,formalMenuServerEntry=-1;
    private boolean formalMenuDragging;


    // ---- 交易悬浮窗(统一 200×174 面板,全部单物品/多物品/指令交易共用一套界面) ----
    private static final int TRADE_W = 200;
    private static final int TRADE_H = 174;
    private static final int CHART_W = 124;
    private static final int CHART_GAP = 2;
    private static final int TRADE_STEP_BUTTON_W = 32;
    private static final int TRADE_MAX_BUTTON_W = 28;
    private static final int TRADE_STEP_BUTTON_GAP = 4;
    /** 数量输入框默认值(打开交易窗即显示,不再是空 + 占位提示)。 */
    private static final String TRADE_UNITS_DEFAULT = "1";
    /** 步长按钮始终显示 1x;可循环的步长随最大交易次数放大(见 {@link #cycleTradeStep()})。 */
    /** 滚轮判定时滑块纵向放宽量:覆盖 8px 轨道与比轨道高 6px 的滑块本体。 */
    private static final int TRADE_SLIDER_WHEEL_SLOP = 6;
    private int tradeIndex = -1;
    private boolean tradeHistoryVisible,tradeAwaitingRefresh,workspaceTradePointer;
    private boolean searchFieldSkinned,quantityFieldSkinned;
    private int searchInputCap,quantityInputCap;
    private int detailPayScroll,detailReceiveScroll,detailScrollDrag=-1;
    private List<Component> detailHoverTooltip;
    private int detailLineH(){return workspace().assetRowH();}
    private QButton tradeOneButton,tradeMinusButton,tradePlusButton,historyButton;
    private String selectedTradeUuid="";
    private int selectedTradeTab=-1;
    private long selectedTradeQuote;
    private boolean tradeModal(){return !ShopSurface.active()&&tradeIndex>=0;}
    private boolean selectionValid(){
        if(readonlyRequesterPicker())return requesterPreview.matches(requesterIdentity(tradeIndex));
        return tradeIndex>=0&&tradeIndex<data.entries.size()&&!selectedTradeUuid.isBlank()&&selectedTradeTab==activeServerTabIndex()
                && selectedTradeUuid.equals(data.entries.get(tradeIndex).uuid)
                && selectedTradeQuote==data.entries.get(tradeIndex).marketQuoteToken;
    }
    private int tradeMaxUnits = 0;
    private int tradeStep = 1;
    private boolean tradeSyncing = false;
    private boolean overlayPointerCapture = false;
    private List<Component> chartHoverTooltip = null;
    private EditBox tradeUnitsBox;
    private QSlider tradeSlider;
    private QButton tradeStepButton;
    private QButton tradeMaxButton;
    private QButton tradeConfirmButton;
    private QButton tradeCancelButton;
    private final List<AbstractWidget> tradeWidgets = new ArrayList<>();

    // ---- 商店搜索 ----
    private static final int SEARCH_BUTTON_SIZE = 16;
    private static final int SEARCH_BOX_H = 14;
    private static final int SEARCH_BOX_WIDTH_REDUCTION = 30;
    private static final int SEARCH_TEXT_X_OFFSET = 4;
    private static final int SEARCH_TEXT_Y_OFFSET = 3;
    private boolean searchActive;
    private float searchReveal;
    private int descriptionScroll;
    private Component cachedDescription;
    private java.util.List<net.minecraft.util.FormattedCharSequence> descriptionLines=java.util.List.of();
    private int descriptionLineWidth,descriptionLineCap;
    private String searchQuery = "";
    private EditBox searchBox;

    /** Search text is rendered one pixel lower without moving the hitbox or input background. */
    private static final class SearchEditBox extends EditBox {
        private boolean openingDraft,editableDraft=true;
        private int selectionAnchor;
        private SearchEditBox(net.minecraft.client.gui.Font font, int x, int y, int w, int h,
                              Component message) {
            super(font, x, y, w, h, message);
        }

        void prepareOpeningDraft(){openingDraft=true;}
        int selectionAnchor(){return selectionAnchor;}
        @Override public void setHighlightPos(int pos){
            super.setHighlightPos(pos);selectionAnchor=Math.max(0,Math.min(pos,getValue().length()));
        }
        @Override public void setEditable(boolean value){super.setEditable(value);editableDraft=value;}
        @Override public boolean canConsumeInput(){
            // Explicitly focused native draft accepts keyboard immediately
            // during the small invisible opening interval, never a mouse hit.
            return ShopInputFieldPolicy.openingKeyboardAllowed(openingDraft,active,isFocused(),editableDraft)||super.canConsumeInput();
        }
        @Override
        public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            g.pose().pushPose();
            g.pose().translate(SEARCH_TEXT_X_OFFSET, SEARCH_TEXT_Y_OFFSET, 0.0D);
            super.renderWidget(g, mouseX, mouseY, partialTick);
            g.pose().popPose();
        }
    }

    private Consumer<PickerSelection> requesterSelection;
    private Runnable requesterCancel;
    private boolean requesterFinished,requesterPresentationActive;
    private final RequesterPickerSelectionModel requesterPreview=new RequesterPickerSelectionModel();
    private QButton requesterSetButton,requesterBackButton;
    private boolean readonlyRequesterPicker(){return isRequesterPicker()&&ShopSurface.active();}
    private RequesterPickerSelectionModel.Identity requesterIdentity(int index){
        if(requesterFinished||activeTab<0||activeTab>=visibleTabs.size()||index<0||index>=data.entries.size())return null;
        ClientTab tab=visibleTabs.get(activeTab);ClientShopEntry offer=data.entries.get(index);
        return RequesterPickerSelectionModel.candidate(data.shopId,tab.uuid,offer.uuid,tab.serverIndex,offer.serverIndex,tab.requirementsMet,offer.requirementsMet);
    }
    private void selectRequesterPreview(int index){
        if(!readonlyRequesterPicker())return;
        var identity=requesterIdentity(index);if(identity==null)return;
        if(tradeIndex==index&&requesterPreview.matches(identity))return;
        closeTrade();
        if(!requesterPreview.select(identity))return;
        tradeIndex=index;tradeStep=1;tradeMaxUnits=0;
        var w=workspace();
        requesterSetButton=new QButton(w.detailInnerX(),w.confirmY(),w.detailInnerW(),w.confirmH(),
            Component.translatable("qshop.requester.picker.set_offer"),b->bindRequesterPreview());
        addTradeWidget(requesterSetButton);
    }
    private void bindRequesterPreview(){
        if(!readonlyRequesterPicker()||!selectionValid())return;
        // This is the sole selection action; the existing add-on callback
        // owns authorization, pending request/denial and actual binding.
        pickRequesterOffer(tradeIndex);
    }
    private ShopSurfaceLayout.Clip requesterBackRect(){
        var w=workspace();var l=w.ledger();int full=l.x1()-l.x0();
        int preferred=Math.min(full,Math.max(56,ShopUi.textWidth(Component.translatable("qshop.gui.back"),"body",QShopScreenInput.renderScale())+2*w.gap()));
        int[] plan=ShopUi.anchoredRow(l.x0(),l.y0(),full,l.y1()-l.y0(),w.gap(),
            new int[]{1,preferred},new int[]{1,preferred},new int[]{full,preferred},new int[]{1,0},new int[]{0,0});
        return plan!=null&&plan.length==8?ShopViewport.rect(plan,4):ShopSurfaceLayout.Clip.box(l.x1()-preferred,l.y0(),preferred,l.y1()-l.y0());
    }
    private void moveRequesterButtons(){
        if(!readonlyRequesterPicker())return;
        if(requesterBackButton!=null){var r=requesterBackRect();moveWidget(requesterBackButton,r.x0(),r.y0(),r.x1()-r.x0(),r.y1()-r.y0());}
        if(requesterSetButton!=null&&selectionValid()){var r=workspace().confirm();moveWidget(requesterSetButton,r.x0(),r.y0(),r.x1()-r.x0(),r.y1()-r.y0());}
    }

    /** Stable selections; the original indexes are advisory, not trade or edit authority. */
    public record PickerSelection(String shopId, String tabUuid, String entryUuid, int tabIndex, int entryIndex) {}

    /**
     * Displays the native QShop tab/offer grid in selection-only mode. The addon owns the
     * originating screen and must re-authorize every selection before applying it.
     */
    public static ShopScreen requesterPicker(OpenShopPacket data, Consumer<PickerSelection> selected, Runnable cancelled) {
        if (data.editing || data.refresh || data.tabs.isEmpty()) {
            throw new IllegalArgumentException("Expected a filtered Requester picker snapshot");
        }
        ShopScreen screen = new ShopScreen(data);
        screen.requesterSelection = Objects.requireNonNull(selected);
        screen.requesterCancel = Objects.requireNonNull(cancelled);
        return screen;
    }

    boolean isRequesterPicker() {
        return requesterSelection != null;
    }

    private void pickRequesterOffer(int index) {
        if (requesterFinished || activeTab < 0 || activeTab >= visibleTabs.size()
                || index < 0 || index >= data.entries.size()) return;
        ClientTab tab = visibleTabs.get(activeTab);
        ClientShopEntry offer = data.entries.get(index);
        if (tab.uuid.isBlank() || offer.uuid.isBlank() || !tab.requirementsMet || !offer.requirementsMet) return;
        // The addon's server may decline a stale selection. Leave Back and
        // retry usable; the addon owns the in-flight request guard.
        requesterSelection.accept(new PickerSelection(data.shopId, tab.uuid, offer.uuid,
                tab.serverIndex, offer.serverIndex));
    }

    @Override
    public void onClose() {
        finishGridDebugDrag();
        if (!isRequesterPicker()) {
            super.onClose();
        } else if (!requesterFinished) {
            requesterFinished = true;
            requesterCancel.run();
        }
    }

    public ShopScreen(OpenShopPacket data) {
        super(QText.name(data.shopName, "qshop.shop." + data.shopId, data.shopId));
        this.data = data;
        this.view = new ShopViewModel(data.snapshot());
        // 仅使用 8x4 布局（已注释停用 7x3 布局）
        // this.wideLayout = QShopCommonConfig.lastLayoutWide();
        this.wideLayout = true;
        this.searchActive = QShopCommonConfig.searchActive();
        // 全新打开:恢复记忆的编辑模式(生存模式 editing=false 时强制关闭,优先级更高)
        this.editMode = view.editingAllowed() && rememberedEditMode;
        this.requestedServerTab = view.initialServerTab(rememberedTabUuids.get(data.shopId));
    }

    // JEI can only display an already-authorized native snapshot. Refuse ambiguous or filtered UUIDs.
    static ShopScreen fromJeiFocus(OpenShopPacket data, StableEntryRef focus, boolean preview) {
        if (!focus.shopId().equals(data.shopId)) return null;
        ClientTab targetTab = null;
        for (ClientTab tab : data.tabs) {
            if (!matchesUuid(focus.tabUuid(), tab.uuid)) continue;
            if (targetTab != null) return null;
            targetTab = tab;
        }
        if (targetTab == null || targetTab.serverIndex < 0 || !targetTab.requirementsMet) return null;
        ClientShopEntry targetEntry = null;
        for (ClientShopEntry entry : targetTab.entries) {
            if (!matchesUuid(focus.entryUuid(), entry.uuid)) continue;
            if (targetEntry != null) return null;
            targetEntry = entry;
        }
        if (targetEntry == null || targetEntry.serverIndex < 0 || !targetEntry.requirementsMet
                || targetEntry.type == ShopEntryType.COMMAND || !targetEntry.commands.isEmpty()
                || entryLimitReached(targetEntry)) return null;

        // A primary refresh can contain the entire ordinary shop, possibly with admin editing.
        // Keep a JEI-initiated session on the one authorized row. Only an explicit ordinary
        // open may switch to the full shop, and a refresh never opens another trade modal.
        ClientTab tab = new ClientTab();
        tab.serverIndex = targetTab.serverIndex;
        tab.uuid = targetTab.uuid;
        tab.name = targetTab.name;
        tab.icon = jeiIcon(targetTab.icon);
        targetEntry.description = "";
        targetEntry.displayItem = jeiIcon(targetEntry.displayItem);
        targetEntry.requiredQuests.clear();
        targetEntry.requiredStages.clear();
        targetEntry.requiredStageDescriptions.clear();
        tab.entries.add(targetEntry);

        Set<String> visibleCurrencies = new LinkedHashSet<>();
        targetEntry.payCurrencies.forEach(amount -> visibleCurrencies.add(amount.currencyId()));
        targetEntry.rewardCurrencies.forEach(amount -> visibleCurrencies.add(amount.currencyId()));
        Map<String, Double> balances = new HashMap<>();
        for (String id : visibleCurrencies) {
            if (data.balances.containsKey(id)) balances.put(id, data.balances.get(id));
        }
        String currency = visibleCurrencies.contains(data.shopCurrency)
                ? data.shopCurrency : visibleCurrencies.stream().findFirst().orElse("");
        OpenShopPacket narrow = new OpenShopPacket(data.shopId, data.shopName, currency, jeiIcon(data.icon),
                List.of(tab), balances, data.currencies.stream().filter(c -> visibleCurrencies.contains(c.id)).toList(),
                false, data.dataVersion, false);
        ShopScreen screen = new ShopScreen(narrow);
        screen.jeiFocus = focus;
        screen.requestedServerTab = tab.serverIndex;
        if (preview) screen.initialJeiEntry = targetEntry;
        return screen;
    }

    StableEntryRef jeiFocus() {
        return jeiFocus;
    }

    private static ItemStack jeiIcon(ItemStack original) {
        return original == null || original.isEmpty() ? ItemStack.EMPTY : new ItemStack(original.getItem());
    }

    private static boolean matchesUuid(UUID expected, String candidate) {
        if (expected == null || candidate == null || candidate.length() != 36) return false;
        return expected.toString().equalsIgnoreCase(candidate);
    }
    public ShopScreen(OpenShopPacket data, int scroll, boolean editMode) {
        this(data);
        this.scroll = Math.max(0, scroll);
        // 编辑模式必须同时有服务端权限(创造+op),否则强制关闭;并更新记忆状态
        this.editMode = editMode && view.editingAllowed();
        rememberedEditMode = this.editMode;
    }

    public ShopScreen(OpenShopPacket data, int scroll, boolean editMode, int activeServerTab) {
        this(data, scroll, editMode);
        this.requestedServerTab = Math.max(0, activeServerTab);
    }

    public ShopScreen(OpenShopPacket data, int scroll, boolean editMode, int activeServerTab, int tabScroll) {
        this(data, scroll, editMode, activeServerTab);
        this.tabScroll = Math.max(0, tabScroll);
    }

    @Override
    protected int qshopContentWidth() {
        if(ShopSurface.active()){var size=ShopUi.inspectorBaseSize(width,height,ShopSurfaceLayout.INSPECTOR_SPEC);if(size!=null)return size[0];}
        return TAB_BAR_W + paneGap() + panelWidth();
    }

    @Override
    protected int qshopContentHeight() {
        if(ShopSurface.active()){var size=ShopUi.inspectorBaseSize(width,height,ShopSurfaceLayout.INSPECTOR_SPEC);if(size!=null)return size[1];}
        return panelHeight();
    }

    @Override
    protected void init() {
        ShopUi.retryWorkspace(this);store=null;
        ShopLayoutDebug.beginScreen(wideLayout);
        configureLayout();
        requesterPresentationActive=readonlyRequesterPicker();
        applyVisibleTabs(requestedServerTab);
        applyActiveTabEntries();
        scrollAnim = scroll;
        scrollActiveTabIntoView();
        tabScrollAnim = tabScroll;

        layout();
        if (initialJeiEntry != null) {
            ClientShopEntry target = initialJeiEntry;
            initialJeiEntry = null; // Screen resize/re-init must not re-open the preview.
            int entryIndex = data.entries.indexOf(target);
            if (entryIndex >= 0) {
                for (PlacedCell cell : placedCells) {
                    if (cell.entryIndex() != entryIndex) continue;
                    scroll = Mth.clamp(cell.row() * stepY, 0, maxScroll());
                    scrollAnim = scroll;
                    break;
                }
                openTrade(entryIndex);
            }
        }
    }

    private void configureLayout() {
        if(ShopSurface.active()){
            double scale=QShopScreenInput.renderScale();
            store=resolveStore(scale);
            if(store==null){
                double fitted=ShopUi.nearestFittingScale(scale,QShopScreenInput.scaleBounds().maximum(),candidate->resolveStore(candidate)!=null);
                if(Double.isFinite(fitted)){QShopCommonConfig.setGuiScale(fitted);scale=QShopScreenInput.renderScale();store=resolveStore(scale);}
            }
            if(store==null){ShopUi.rejectWorkspace(this);configureLayout();return;}
            lastValidWorkspaceScale=scale;committedFontRoles=ShopUi.fontRoleTokensPx();
            var w=store;
            this.left=w.x();this.top=w.y();
            cols=1;rows=w.rowCount();
            cellW=w.cardW();cellH=w.cardH();stepX=w.gridW();stepY=w.rowPitch();
            visible=cols*rows;
            rebuildGridLayout();
            return;
        }
        // 仅使用 8x4 布局（已注释停用 7x3 布局）
        // int width = wideLayout ? GUI_W_WIDE : GUI_W;
        int width = GUI_W_WIDE;
        int groupWidth = TAB_BAR_W + paneGap() + width;
        int groupLeft = (this.width - groupWidth) / 2;
        // left stores the panel origin; include the tab bar in the centered group.
        this.left = ShopSurface.active()?ShopSurfaceLayout.panelX(this.width,TAB_BAR_W,width,paneGap()):groupLeft + TAB_BAR_W + paneGap();
        this.top = (this.height - GUI_H) / 2;
        // 8x4:略缩小格子和行距，保留 200px 面板高度，并为滚动条留出右侧空间。
        cols = 8;
        rows = 4;
        cellW = 31;
        stepX = 32;
        cellH = 29;
        stepY = 41;
        /* 已注释停用 7x3 布局
        if (!wideLayout) {
            cols = 7;
            rows = 3;
            cellW = 32;
            stepX = 33;
            cellH = 31;
            stepY = 44;
        }
        */
        if (ShopSurface.active())rows=ShopSurfaceLayout.rows(top,GUI_H,headerInset(),
                ShopSurface.metric("peerGap",2),stepY,cellH+11);
        visible = cols * rows;
        rebuildGridLayout();
    }

    /** 将当前条目按 1×1 / 2×1 宽度排布到虚拟网格行中(2×1 跨列放不下时自动换行)。 */
    private void rebuildGridLayout() {
        placedCells.clear();
        if (data.entries == null || data.entries.isEmpty()) {
            totalGridRows = 0;
            updateGridMode();
            return;
        }
        int curRow = 0;
        int curCol = 0;
        for (int i = 0; i < data.entries.size(); i++) {
            ClientShopEntry e = data.entries.get(i);
            int span = Math.min(cols, e.isWideCell() ? 2 : 1);
            if (curCol + span > cols) {
                curRow++;
                curCol = 0;
            }
            placedCells.add(new PlacedCell(i, curRow, curCol, span));
            curCol += span;
            if (curCol >= cols) {
                curRow++;
                curCol = 0;
            }
        }
        totalGridRows = placedCells.isEmpty() ? 0 : placedCells.get(placedCells.size() - 1).row + 1;
        updateGridMode();
    }

    private boolean keepingLinkedMarketView;

    /** A replacement screen displaying the same server shop inherits this existing subscription. */
    void keepLinkedMarketViewForReplacement() {
        keepingLinkedMarketView = true;
    }

    @Override
    public void removed() {
        if (!keepingLinkedMarketView && !isRequesterPicker() && data != null && data.shopId != null && data.shopId.length() <= 256
                && minecraft != null && minecraft.getConnection() != null) {
            QShopNetwork.sendToServer(new com.qshop.net.LinkedMarketViewClosedPacket(data.shopId));
        }
        finishGridDebugDrag();
        super.removed();
    }

    private void finishGridDebugDrag() {
        gridDebugDragging = false;
        if (gridDebugMoved) {
            gridDebugMoved = false;
            ShopLayoutDebug.saveGrid();
        }
    }

    private void updateGridMode() {
        EntryGridLayout.Mode next = EntryGridLayout.mode(totalGridRows, rows);
        if (next != gridMode) {
            // End a gesture in the old mode before switching, never save its remainder in the other slot.
            finishGridDebugDrag();
            gridMode = next;
            pressedIndex = -1;
            dragActive = false;
        }
        ShopLayoutDebug.setGridMode(gridMode);
        int limit = maxScroll();
        scroll = Mth.clamp(scroll, 0, limit);
        scrollAnim = Mth.clamp(scrollAnim, 0f, limit);
        if (limit == 0) {
            draggingGridScrollbar = false;
        }
    }

    private int cellSlotWidth(int colSpan) {
        if(ShopSurface.active())return cellTotalWidth(colSpan);
        return colSpan <= 1 ? cellH : (colSpan - 1) * stepX + cellH;
    }

    private int cellTotalWidth(int colSpan) {
        return colSpan <= 1 ? cellW : (colSpan - 1) * stepX + cellW;
    }

    private PlacedCell placedCellForEntry(int entryIndex) {
        if (entryIndex >= 0 && entryIndex < placedCells.size()) {
            PlacedCell pc = placedCells.get(entryIndex);
            if (pc.entryIndex == entryIndex) {
                return pc;
            }
        }
        for (PlacedCell pc : placedCells) {
            if (pc.entryIndex == entryIndex) {
                return pc;
            }
        }
        return null;
    }

    private ShopSurfaceLayout.Clip workspaceHeaderFrame(){return workspace().headerFrame();}
    private ShopSurfaceLayout.Clip workspaceListFrame(){return workspace().listFrame();}
    private ShopSurfaceLayout.Clip workspaceDetailFrame(){return workspace().detailFrame();}
    private ShopSurfaceLayout.Clip workspaceLedgerFrame(){return workspace().ledgerFrame();}
    @Override protected int[] qshopGlassRects(){
        if(!ShopSurface.active())return super.qshopGlassRects();
        var frames=new ShopSurfaceLayout.Clip[]{workspaceHeaderFrame(),workspaceListFrame(),workspaceDetailFrame(),workspaceLedgerFrame()};
        int[] coords=new int[frames.length*4];
        for(int i=0;i<frames.length;i++){
            var frame=frames[i];coords[i*4]=frame.x0();coords[i*4+1]=frame.y0();
            coords[i*4+2]=frame.x1()-frame.x0();coords[i*4+3]=frame.y1()-frame.y0();
        }
        return coords;
    }
    private void fallbackFrame(GuiGraphics g,ShopViewport.Occlusion mask,ShopSurfaceLayout.Clip frame){
        if(!qshopGlassPainted())drawBehind(g,mask,frame,false,()->ShopSurface.surface(g,"panel",
                frame.x0(),frame.y0(),frame.x1()-frame.x0(),frame.y1()-frame.y0(),0));
    }

    private double lastValidWorkspaceScale=1.0;
    private double plannedScale=Double.NaN;
    private int plannedW=-1,plannedH=-1;
    private int[] plannedProfile,plannedFontRoles,committedFontRoles;
    private ShopSurfaceLayout.Store plannedStore;
    private ShopSurfaceLayout.Store resolveStore(double scale){
        var projected=ShopUi.densityCandidates(scale,true);
        if(projected==null||projected.length==0)return null;
        int[] profile=projected[0],font=ShopUi.fontRoleTokensPx();if(font==null)return null;
        if(plannedW==width&&plannedH==height&&scale==plannedScale&&java.util.Arrays.equals(profile,plannedProfile)&&java.util.Arrays.equals(font,plannedFontRoles))return plannedStore;
        int minimumBand=1;
        plannedW=width;plannedH=height;plannedScale=scale;plannedProfile=profile.clone();plannedFontRoles=font;
        var committed=ShopSurfaceLayout.Store.fromReceipt(ShopUi.inspectorWorkspaceV2(width,height,scale,minimumBand,ShopSurfaceLayout.INSPECTOR_SPEC));
        if(committed!=null&&readonlyRequesterPicker()){
            var f=committed.detailFrame();
            int header=committed.assets().y0()-committed.detail().y0()-committed.section();
            int[] plan=ShopUi.panelPlan(f.x0(),f.y0(),f.x1()-f.x0(),f.y1()-f.y0(),committed.pad(),committed.scrollHit(),
                header,committed.section(),committed.confirmH(),committed.gap());
            committed=committed.withReadonlyAssets(plan);
        }
        if(committed!=null){
            int[] sizes=new int[view.editingAllowed()?4:2];java.util.Arrays.fill(sizes,committed.controlH());
            int[] top=ShopUi.formalTrailing(ShopViewport.pack(committed.headerBand()),committed.titleHeight(),committed.gap(),sizes,sizes);
            boolean readonly=readonlyRequesterPicker();
            int historyWidth=readonly?0:Math.max(72,ShopUi.textWidth(Component.translatable("qshop.gui.price_chart_title"),"button",scale)+2*committed.gap());
            int[] history=readonly?null:ShopUi.formalTrailing(ShopViewport.pack(committed.detailHeader()),committed.titleHeight(),committed.gap(),new int[]{historyWidth},new int[]{committed.controlH()});
            committed=committed.withHeaderButtons(top,history,readonly);
        }
        return plannedStore=committed;
    }
    private ShopSurfaceLayout.Store workspace(){
        return store;
    }
    private static void moveWidget(AbstractWidget widget,int x,int y,int w){
        if(widget==null)return;widget.setX(x);widget.setY(y);widget.setWidth(w);
    }
    private static void moveWidget(AbstractWidget widget,int x,int y,int w,int h){
        if(widget==null)return;moveWidget(widget,x,y,w);widget.setHeight(h);
    }
    private void moveHeaderWidget(AbstractWidget widget,int ordinal){
        if(widget!=null){var r=workspace().headerButton(ordinal);moveWidget(widget,r.x0(),r.y0(),r.x1()-r.x0(),r.y1()-r.y0());}
    }
    private int searchOrdinal(){return 1+(view.editingAllowed()?1:0)+(view.editingAllowed()&&editMode?1:0);}
    /** Re-resolve only geometry when a zoom step changes integer physical tokens.
     * Never close/reopen a trade, send a packet, rediscover shop data, or reset
     * the authoritative quote or pending confirmation gate. */
    @Override protected void resolveContentGeometry(double scale){
        if(isRequesterPicker()&&requesterPresentationActive!=readonlyRequesterPicker()){
            // Optional presentation changed while open. Clear the preview and
            // rebuild actual legacy/themed widgets, never convert it to a trade.
            closeTrade();int old=scroll;configureLayout();
            requesterPresentationActive=readonlyRequesterPicker();
            applyActiveTabEntries();scroll=Mth.clamp(old,0,maxScroll());scrollAnim=scroll;
            scrollActiveTabIntoView();layout();return;
        }
        if(!ShopSurface.active())return;
        int[] font=ShopUi.fontRoleTokensPx();
        boolean fontChanged=!java.util.Arrays.equals(font,committedFontRoles);
        // No native target moves while a real pointer owns a drag.
        if(fontChanged&&(dragActive||draggingGridScrollbar||draggingTabScrollbar||detailScrollDrag>=0||workspaceTradePointer))return;
        var next=resolveStore(scale);var previous=store;
        if(next==null&&fontChanged){
            double fitted=ShopUi.nearestFittingScale(scale,QShopScreenInput.scaleBounds().maximum(),candidate->resolveStore(candidate)!=null);
            if(Double.isFinite(fitted)){QShopCommonConfig.setGuiScale(fitted);scale=QShopScreenInput.renderScale();next=resolveStore(scale);}
        }
        if(next==null){
            if(previous!=null&&scale!=lastValidWorkspaceScale)QShopCommonConfig.setGuiScale(lastValidWorkspaceScale);
            return;
        }
        lastValidWorkspaceScale=scale;committedFontRoles=font;
        if(next.equals(previous)&&!fontChanged)return;

        store=next;
        if(previous==null)return;
        // Cancel any old drag before moving hit regions.
        draggingGridScrollbar=false;draggingTabScrollbar=false;
        pressedIndex=-1;dragActive=false;detailScrollDrag=-1;workspaceTradePointer=false;
        closeMenu();closeTabMenu();
        left=next.x();top=next.y();cols=1;rows=next.rowCount();cellW=next.cardW();cellH=next.cardH();
        stepX=next.gridW();stepY=next.rowPitch();visible=cols*rows;
        int oldScroll=scroll;rebuildGridLayout();
        scroll=Mth.clamp((int)Math.round(oldScroll*(double)next.rowPitch()/previous.rowPitch()),0,maxScroll());scrollAnim=scroll;
        tabScroll=Mth.clamp((int)Math.round(tabScroll*(double)next.tabPitch()/previous.tabPitch()),0,maxTabScroll());tabScrollAnim=tabScroll;
        moveHeaderWidget(headerAddButton,2);moveHeaderWidget(headerEditButton,1);
        moveHeaderWidget(headerSearchButton,searchOrdinal());moveHeaderWidget(headerCloseButton,0);
        int cap=actualInputCap();
        moveRequesterButtons();
        refreshSearchAvailability();
        if(searchBox!=null)syncWorkspaceSearch(cap);

        if(tradeIndex>=0&&selectionValid()&&tradeUnitsBox!=null){
            var old=tradeUnitsBox;boolean focused=old.isFocused();quantityInputCap=cap;
            tradeUnitsBox=createWorkspaceQuantity(old.getValue(),cap);tradeWidgets.remove(old);removeWidget(old);addTradeWidget(tradeUnitsBox);
            restoreFieldSelection(old,tradeUnitsBox);if(focused){setFocused(tradeUnitsBox);tradeUnitsBox.setFocused(true);}
            moveQuantityWidget(tradeOneButton,0);
            moveQuantityWidget(tradeMinusButton,1);
            moveQuantityWidget(tradePlusButton,3);
            moveQuantityWidget(tradeMaxButton,4);
            moveQuantityWidget(tradeSlider,5);
            moveWidget(tradeConfirmButton,next.detailInnerX(),next.confirmY(),next.detailInnerW(),next.confirmH());
            if(historyButton!=null){var r=next.historyButton();moveWidget(historyButton,r.x0(),r.y0(),r.x1()-r.x0(),r.y1()-r.y0());}
            refreshWorkspaceQuantity();
        }
    }

    private int panelWidth() {
        return ShopSurface.active()&&store!=null?store.width():wideLayout ? GUI_W_WIDE : GUI_W;
    }
    private int panelHeight(){return ShopSurface.active()&&store!=null?store.height():GUI_H;}
    private ShopSurfaceLayout.Store lastTabStore;
    private int lastTabCount=-1,lastTabOffset;
    private int[] lastTabGeometry;
    private int[] workspaceTabPlan(){
        var w=workspace();int count=visibleTabs.size()+(view.editingAllowed()&&editMode?1:0);
        int offset=Math.round(tabScrollAnim);
        if(w.equals(lastTabStore)&&count==lastTabCount&&offset==lastTabOffset)return lastTabGeometry;
        int[] widths=new int[Math.max(1,count)];java.util.Arrays.fill(widths,w.tabW());
        lastTabStore=w;lastTabCount=count;lastTabOffset=offset;
        return lastTabGeometry=ShopUi.scrollTabs(w.contentX(),w.tabsY(),w.contentW(),w.tabH(),widths,w.gap(),w.tabArrowW(),offset);
    }
    private ShopSurfaceLayout.Clip tabReceipt(int at,ShopSurfaceLayout.Clip fallback){
        int[] plan=workspaceTabPlan();
        return plan==null||at+3>=plan.length?fallback:ShopSurfaceLayout.Clip.box(plan[at],plan[at+1],plan[at+2],plan[at+3]);
    }
    private int workspaceTabX(int index){
        var w=workspace();return tabReceipt(15+index*4,ShopSurfaceLayout.Clip.box(w.tabs().x0(),w.tabsY(),w.tabW(),w.tabH())).x0();
    }
    private ShopSurfaceLayout.Clip workspaceTabViewport(){return tabReceipt(4,workspace().tabs());}
    private ShopSurfaceLayout.Clip workspaceTabArrow(boolean right){return tabReceipt(right?8:0,right?workspace().tabRight():workspace().tabLeft());}
    private boolean workspaceWithinTabs(double mx,double my){return ShopSurfaceLayout.contains(workspaceTabViewport(),mx,my);}



    private int panelX() {
        return ShopLayoutDebug.x(ShopLayoutDebug.Widget.PANEL, left);
    }

    private int panelY() {
        return ShopLayoutDebug.y(ShopLayoutDebug.Widget.PANEL, top);
    }

    private int gridX() {
        if (ShopSurface.active()) return workspace().gridX();
        int base = gridMode == EntryGridLayout.Mode.SCROLLING
                ? left + (wideLayout ? 8 : 11)
                : panelX() + EntryGridLayout.centeredInset(panelWidth(), cols, stepX, cellW);
        return ShopLayoutDebug.x(ShopLayoutDebug.Widget.GRID, base);
    }

    private int gridY() {
        // The optional search field lives within the same header; never move its hitbox
        // underneath a newly drawn panel-local caption. Leave the full four-row grid below.
        if (ShopSurface.active())return workspace().gridY();
        return ShopLayoutDebug.y(ShopLayoutDebug.Widget.GRID, top + (wideLayout ? 37 : 40));
    }

    private int gridViewportHeight() {
        if(ShopSurface.active())return workspace().gridH();
        return wideLayout ? GUI_H - 37 : rows * stepY;
    }

    private int tabBarX() {
        if(ShopSurface.active())return workspace().contentX();
        return ShopLayoutDebug.x(ShopLayoutDebug.Widget.TAB_BAR, left - TAB_BAR_W - paneGap());
    }

    private int tabBarY() {
        if(ShopSurface.active())return workspace().tabsY();
        return ShopLayoutDebug.y(ShopLayoutDebug.Widget.TAB_BAR, top);
    }

    // A compact header owns one physical-inset budget. Reserve search-field/slot space below.
    private int liveHeaderRight(){
        return Math.min(Math.min(searchButtonX(),closeButtonX()),view.editingAllowed()?
                (editMode?Math.min(editButtonX(),addButtonX()):editButtonX()):Integer.MAX_VALUE);
    }
    private int headerInset(){return ShopSurfaceLayout.headerInset(ShopSurface.metric("contentPadding",4));}
    private int headerControl(int ordinal,int legacyFromRight){
        return ShopSurface.active()?workspace().headerButton(ordinal).x0():left+panelWidth()-legacyFromRight;
    }
    private int headerControlY(int ordinal){
        return ShopSurface.active()?workspace().headerButton(ordinal).y0():top+6;
    }
    private int layoutButtonX() {
        return ShopLayoutDebug.x(ShopLayoutDebug.Widget.LAYOUT_BUTTON, left + panelWidth() - 38);
    }

    private int layoutButtonY() {
        return ShopLayoutDebug.y(ShopLayoutDebug.Widget.LAYOUT_BUTTON, top + 6);
    }

    private int searchButtonX() {
        // 布局切换按钮已移除,搜索/编辑/添加按钮整体右移 12px 补齐空位
        int ordinal=ShopSurface.active()?searchOrdinal():1;
        return ShopLayoutDebug.x(ShopLayoutDebug.Widget.SEARCH_BUTTON, headerControl(ordinal,44));
    }

    private int searchButtonY() {
        return ShopLayoutDebug.y(ShopLayoutDebug.Widget.SEARCH_BUTTON,headerControlY(searchOrdinal()));
    }

    private int[] workspaceSearch(){return workspaceSearch(searchReveal);}
    private int[] workspaceSearch(float reveal){
        var w=workspace();
        var button=w.headerButton(searchOrdinal());int control=button.x1()-button.x0(),right=button.x1(),left=Math.min(button.x0(),w.contentX()+Math.max(98,4*control));
        return ShopUi.expandSearch(left,button.y0(),Math.max(control,right-left),button.y1()-button.y0(),control,168,Math.max(12,control),w.gap(),reveal);
    }
    private int searchBoxX() {
        if(ShopSurface.active()){
            var plan=workspaceSearch();if(plan!=null)return plan[4];
            return searchButtonX()-workspace().gap()-searchBoxWidth();
        }
        return ShopLayoutDebug.x(ShopLayoutDebug.Widget.SEARCH_BOX, left + 8);
    }
    private int searchBoxY() {
        if(ShopSurface.active()){
            var plan=workspaceSearch();return plan==null?workspace().headerButton(searchOrdinal()).y0():plan[5];
        }
        return ShopLayoutDebug.y(ShopLayoutDebug.Widget.SEARCH_BOX, top + 22);
    }
    private int searchBoxWidth() {
        if(ShopSurface.active()){
            var plan=workspaceSearch();return plan==null?12:Math.max(1,plan[6]);
        }
        return panelWidth() - 70 - SEARCH_BOX_WIDTH_REDUCTION;
    }

    private int searchBoxHeight(){if(!ShopSurface.active())return SEARCH_BOX_H;var r=workspace().headerButton(searchOrdinal());return r.y1()-r.y0();}
    private int closeButtonX() {
        return ShopLayoutDebug.x(ShopLayoutDebug.Widget.CLOSE_BUTTON, headerControl(0,20));
    }

    private int closeButtonY() {
        return ShopLayoutDebug.y(ShopLayoutDebug.Widget.CLOSE_BUTTON,headerControlY(0));
    }

    private int addButtonX() {
        return ShopLayoutDebug.x(ShopLayoutDebug.Widget.ADD_BUTTON, headerControl(ShopSurface.active()?2:3,80));
    }

    private int addButtonY() {
        return ShopLayoutDebug.y(ShopLayoutDebug.Widget.ADD_BUTTON,headerControlY(2));
    }

    private int editButtonX() {
        return ShopLayoutDebug.x(ShopLayoutDebug.Widget.EDIT_BUTTON, headerControl(ShopSurface.active()?1:2,62));
    }

    private int editButtonY() {
        return ShopLayoutDebug.y(ShopLayoutDebug.Widget.EDIT_BUTTON,headerControlY(1));
    }

    private void layout() {
        closeMenu();
        closeTrade();
        this.clearWidgets();
        headerAddButton=headerEditButton=headerSearchButton=headerCloseButton=null;requesterBackButton=null;
        searchBox = null;searchFieldSkinned=false;
        if(ShopSurface.active()){searchReveal=searchActive?1f:0f;refreshSearchAvailability();}

        if (searchActive) {
            if(ShopSurface.active()) {
                searchInputCap=actualInputCap();searchBox=createWorkspaceSearch(searchQuery,searchInputCap);
                addRenderableWidget(searchBox);
            }else {
                searchBox = new SearchEditBox(this.font, searchBoxX(), searchBoxY(), searchBoxWidth(), SEARCH_BOX_H,
                        Component.translatable("qshop.gui.search"));
                searchBox.setMaxLength(128);
                searchBox.setBordered(false);
                searchBox.setValue(searchQuery);
                searchBox.setResponder(value -> {
                    searchQuery = value == null ? "" : value;
                    applyActiveTabEntries();
                    scroll = 0;
                    scrollAnim = 0;
                });
                addRenderableWidget(searchBox);
            }
        }

        // 顶行控件全部使用独立的 16x16 图标和独立布局偏移。
        if (view.editingAllowed() && editMode) {
            QIconButton addButton = new QIconButton(addButtonX(), addButtonY(), ShopTextures.Icon.ADD,
                    this::openAdd);
            addButton.setTooltip(Tooltip.create(Component.translatable("qshop.gui.add")));
            if(ShopSurface.active())moveHeaderWidget(addButton,2);addRenderableWidget(addButton);headerAddButton=addButton;
        }
        if (view.editingAllowed()) {
            QIconButton editButton = new QIconButton(editButtonX(), editButtonY(), ShopTextures.Icon.EDIT,
                    () -> {
                        int preferredTab = activeServerTabIndex();
                        editMode = !editMode;
                        rememberedEditMode = editMode;
                        scroll = 0;
                        scrollAnim = 0;
                        applyVisibleTabs(preferredTab);
                        applyActiveTabEntries();
                        layout();
                    });
            editButton.setActive(editMode);
            editButton.setTooltip(Tooltip.create(Component.translatable("qshop.gui.edit")));
            if(ShopSurface.active())moveHeaderWidget(editButton,1);addRenderableWidget(editButton);headerEditButton=editButton;
        }
        QIconButton searchButton = new QIconButton(searchButtonX(), searchButtonY(), ShopTextures.Icon.SEARCH,
                this::toggleSearch);
        searchButton.setActive(searchActive);
        searchButton.setTooltip(Tooltip.create(Component.translatable("qshop.gui.search")));
        if(ShopSurface.active())moveHeaderWidget(searchButton,searchOrdinal());addRenderableWidget(searchButton);headerSearchButton=searchButton;
        if(ShopSurface.active())refreshSearchAvailability();

        /* 已注释停用 7x3 / 8x4 布局切换按钮，统一使用 8x4 布局
        QIconButton layoutButton = new QIconButton(layoutButtonX(), layoutButtonY(), ShopTextures.Icon.LAYOUT,
                this::toggleLayout);
        layoutButton.setTooltip(Tooltip.create(Component.translatable("qshop.gui.layout_switch")));
        addRenderableWidget(layoutButton);
        */
        headerCloseButton=new QIconButton(closeButtonX(),closeButtonY(),ShopTextures.Icon.CLOSE,this::onClose);
        if(ShopSurface.active())moveHeaderWidget(headerCloseButton,0);
        addRenderableWidget(headerCloseButton);
        if(readonlyRequesterPicker()){
            var r=requesterBackRect();
            requesterBackButton=addRenderableWidget(new QButton(r.x0(),r.y0(),r.x1()-r.x0(),r.y1()-r.y0(),Component.translatable("qshop.gui.back"),b->onClose()));
        }
    }

    private void toggleSearch() {
        if(ShopSurface.active()){
            if(!searchActive&&!refreshSearchAvailability())return;
            searchActive=!searchActive;
            if(!isRequesterPicker())QShopCommonConfig.setSearchActive(searchActive);
            if(headerSearchButton!=null)headerSearchButton.setActive(searchActive);
            if(searchActive){
                if(searchBox==null){searchInputCap=actualInputCap();searchBox=createWorkspaceSearch(searchQuery,searchInputCap);addRenderableWidget(searchBox);}
                searchBox.active=true;searchBox.visible=ShopInputFieldPolicy.revealReady(workspaceSearch(),actualInputCap());searchBox.setEditable(true);
                if(!searchBox.getValue().equals(searchQuery))searchBox.setValue(searchQuery);
                if(!searchQuery.isEmpty()){applyActiveTabEntries();scroll=0;scrollAnim=0;}
                searchBox.setFocused(true);setFocused(searchBox);
            }else{
                if(searchBox!=null){if(getFocused()==searchBox)setFocused(null);searchBox.setFocused(false);searchBox.active=false;searchBox.setEditable(false);}
                // Explicit close retains the existing clear-filter contract;
                // no relayout occurs while a field is animating its geometry.
                if(!searchQuery.isEmpty()){searchQuery="";applyActiveTabEntries();scroll=0;scrollAnim=0;}
            }
            return;
        }
        searchActive = !searchActive;
        if (!isRequesterPicker()) QShopCommonConfig.setSearchActive(searchActive);
        if (!searchActive) {
            searchQuery = "";
        }
        applyActiveTabEntries();
        scroll = 0;
        scrollAnim = 0;
        layout();
        if (searchActive && searchBox != null) {
            searchBox.setFocused(true);
        }
    }

    /* 已注释停用 7x3 布局切换
    private void toggleLayout() {
        wideLayout = !wideLayout;
        QShopCommonConfig.setLastLayout(wideLayout);
        ShopLayoutDebug.setLayout(wideLayout);
        scroll = 0;
        scrollAnim = 0;
        closeTrade();
        configureLayout();
        layout();
    }
    */

    @Override
    protected void renderContent(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if(ShopSurface.active()){renderWorkspace(g,mouseX,mouseY,partialTick);return;}
        // 仅使用 8x4 布局（已注释停用 7x3 面板）
        // if (wideLayout) {
        //     ShopTextures.panelWide(g, panelX(), panelY());
        // } else {
        //     ShopTextures.panel(g, panelX(), panelY());
        // }
        final var behind=tradeOcclusion();
        if(ShopSurface.active())drawWorkspaceHeader(g,behind,mouseX,mouseY);
        else {
            ShopTextures.panelWide(g,panelX(),panelY());
            renderTabBar(g,mouseX,mouseY,behind);
        }

        // 空商店提示(网格区域居中)
        if (data.entries.isEmpty()) {
            Component emptyMessage = visibleTabs.isEmpty()
                    ? Component.translatable("qshop.gui.no_visible_tabs")
                    : Component.translatable("qshop.gui.empty");
            drawBehind(g,behind,ShopSurfaceLayout.Clip.box(gridX(),gridY(),cols*stepX,gridViewportHeight()),false,()->{
                if(!ShopSurface.text(g,emptyMessage,gridX(),gridY()+gridViewportHeight()/2-7,cols*stepX,14,
                        "body",true,ShopSurface.ink("muted",0xffdddddd)))
                    g.drawCenteredString(this.font, emptyMessage,
                        gridX() + (cols * stepX) / 2, gridY() + gridViewportHeight() / 2 - 4, 0xFFFFFF);
            });
        }

        // 像素平滑滚动动画(基于真实帧间隔指数缓动,帧率无关)
        int maxScroll = maxScroll();
        scroll = Mth.clamp(scroll, 0, maxScroll);
        scrollAnim = smoothApproach(scrollAnim, scroll, frameDeltaSeconds(), 16.0f, 0.05f);

        // 网格(手动渲染,像素平滑滚动;裁剪到网格视口,防止溢出面板;支持 1×1 与 2×1 宽格子)
        cellItemHits.clear();
        PlacedCell hoveredCell = menuIndex < 0 && tabMenuIndex < 0 && tradeIndex < 0 ? placedCellAt(mouseX, mouseY) : null;
        int hovered = hoveredCell == null ? -1 : hoveredCell.entryIndex;
        int gx = gridX();
        int gy = gridY();
        int viewH = gridViewportHeight();
        drawBehind(g,behind,ShopSurfaceLayout.Clip.box(gx,gy,cols*stepX,viewH),true,
                ()->drawGridCells(g,gx,gy,viewH,behind==null?hovered:-1,mouseX,mouseY));
        if(behind!=null)cellItemHits.clear();

        // 主网格滚动条(可滚动时才显示;滑块与 scrollAnim 同步平滑移动)
        if (maxScroll > 0) {
            int zoneY = gridScrollbarY();
            int zoneH = viewH;
            int total = maxScroll + zoneH;
            int knobH = Math.max(8, zoneH * zoneH / total);
            int knobY = zoneY + Math.round((zoneH - knobH) * Mth.clamp(scrollAnim / maxScroll, 0f, 1f));
            int sbX = gridScrollbarX();
            drawBehind(g,behind,ShopSurfaceLayout.Clip.box(sbX-1,zoneY,5,zoneH),false,()-> {
                ShopTextures.scrollTrack(g, sbX, zoneY, zoneH);
                ShopTextures.scrollKnob(g, sbX - 1, knobY, knobH);
            });
        }

        if (searchActive && searchBox != null) {
            drawBehind(g,behind,ShopSurfaceLayout.Clip.box(searchBoxX(),searchBoxY(),searchBoxWidth(),searchBoxHeight()),false,
                    ()->ShopTextures.input(g,searchBoxX(),searchBoxY(),searchBoxWidth(),searchBoxHeight(),searchBox.isFocused()));
        }

        // 主界面控件先绘制，浮层不会再被关闭/编辑按钮覆盖。
        renderWidgets(g,mouseX,mouseY,partialTick,false,behind);

        // 悬浮 tooltip(菜单/交易窗打开时不显示,避免盖住它们)
        // 槽位部分 = 物品/组合交易 tooltip;价格条部分 = 完整价格 / 交换数量(与余额 tooltip 同理)
        if (!dragActive && menuIndex < 0 && tabMenuIndex < 0 && tradeIndex < 0 && hoveredCell != null) {
            int slot = cellH;
            int cellY = Math.round(gy + hoveredCell.row * stepY - scrollAnim);
            if (mouseY >= cellY && mouseY <= cellY + slot) {
                renderCellTooltip(g, hoveredCell.entryIndex, mouseX, mouseY);
            } else if (mouseY > cellY + slot && mouseY <= cellY + slot + 13) {
                renderPriceTooltip(g, hoveredCell.entryIndex, mouseX, mouseY);
            }
        }
        int hoveredTab = tabIndexAt(mouseX, mouseY);
        if (!dragActive && menuIndex < 0 && tabMenuIndex < 0 && tradeIndex < 0 && hoveredTab >= 0) {
            ClientTab ct = visibleTabs.get(hoveredTab);
            if (ct != null) {
                List<Component> lines = tabTooltipLines(ct);
                if (!lines.isEmpty()) {
                    renderQShopTooltip(g, lines);
                }
            }
        }

        flushAll(g);

        // tab 栏渐隐遮罩:在全部基础层落屏后立即绘制,确保压在图标/文字之上
        if(behind==null&&!ShopSurface.active())renderTabMasks(g); // active surfaces have no legacy fade-mask art

        // 拖拽幽灵高于主界面的物品和控件。
        if (dragActive && pressedIndex >= 0 && menuIndex < 0 && tabMenuIndex < 0 && tradeIndex < 0) {
            PlacedCell dragPc = placedCellForEntry(pressedIndex);
            if (dragPc != null) {
                g.pose().pushPose();
                g.pose().translate(0, 0, DRAG_LAYER_Z);
                PlacedCell tgtPc = placedCellAt(mouseX, mouseY);
                if (tgtPc != null && tgtPc.entryIndex != pressedIndex) {
                    int ty = Math.round(gy + tgtPc.row * stepY - scrollAnim);
                    ShopTextures.slot(g, gx + tgtPc.col * stepX, ty,
                            cellSlotWidth(tgtPc.colSpan), cellH, true, true);
                }
                int ghostW = cellTotalWidth(dragPc.colSpan);
                drawCell(g, dragPc, mouseX - ghostW / 2, mouseY - 24, true, mouseX, mouseY, true);
                // 单格数量徽标:原版 renderItemDecorations 内部硬编码 z+200,会把数字顶到幽灵层之上;
                // 这里在幽灵图层(DRAG_LAYER_Z)内手动绘制,数字属于幽灵本身
                if (dragPc.colSpan == 1) {
                    ClientShopEntry ge = data.entries.get(pressedIndex);
                    ItemStack gicon = cellIcon(ge);
                    if (!gicon.isEmpty() && gicon.getCount() != 1) {
                        int gslot = cellH;
                        int gix = mouseX - ghostW / 2 + (gslot - 16) / 2;
                        int giy = mouseY - 24 + (gslot - 16) / 2;
                        String cnt = String.valueOf(gicon.getCount());
                        g.drawString(this.font, cnt, gix + 17 - this.font.width(cnt), giy + 9, 0xFFFFFF, true);
                    }
                }
                g.flush();
                g.pose().popPose();
            }
        }

        // 交易窗口和它自己的控件位于同一个显式浮层。
        if (tradeIndex >= 0) {
            g.pose().pushPose();
            g.pose().translate(0, 0, TRADE_LAYER_Z - 1.0f);
            drawTradeScrim(g,behind);
            g.flush();
            g.pose().translate(0, 0, 1.0f);
            drawTradePanel(g, mouseX, mouseY);
            renderWidgets(g, mouseX, mouseY, partialTick, true);
            g.flush();
            if (menuIndex < 0 && tabMenuIndex < 0) {
                boolean showedIconTip = false;
                for (PopupIconHit hit : popupIconHits) {
                    if (mouseX >= hit.x && mouseX <= hit.x + hit.w
                            && mouseY >= hit.y && mouseY <= hit.y + hit.h) {
                        renderQShopTooltip(g, hit.stack);
                        g.flush();
                        showedIconTip = true;
                        break;
                    }
                }
                if (!showedIconTip && chartHoverTooltip != null && !chartHoverTooltip.isEmpty()) {
                    renderQShopTooltip(g, chartHoverTooltip);
                    g.flush();
                }
            }
            g.pose().popPose();
        }

        // 右键菜单始终位于最高层(条目菜单与 tab 菜单互斥,不会同时出现)。
        if (menuIndex >= 0 || tabMenuIndex >= 0) {
            g.pose().pushPose();
            g.pose().translate(0, 0, MENU_LAYER_Z);
            if (menuIndex >= 0) {
                renderMenu(g, mouseX, mouseY);
            }
            if (tabMenuIndex >= 0) {
                renderTabMenu(g, mouseX, mouseY);
            }
            g.flush();
            g.pose().popPose();
        }

        renderLayoutDebug(g);

    }

    private void recordCellHit(CellItemHit hit){
        cellItemHits.add(hit);
    }

    private void drawGridCells(GuiGraphics g,int gx,int gy,int viewH,int hovered,int mouseX,int mouseY){
        for (PlacedCell pc : placedCells) {
            int y = Math.round(gy + pc.row * stepY - scrollAnim);
            if (y + stepY <= gy || y >= gy + viewH) {
                continue;
            }
            int x = gx + pc.col * stepX;
            drawCell(g, pc, x, y, pc.entryIndex == hovered, mouseX, mouseY, false);
        }
    }

    private ShopViewport.Occlusion tradeOcclusion() {
        if(!ShopSurface.active() || tradeIndex<0)return null;
        var window=Minecraft.getInstance().getWindow();
        double zoom=QShopScreenInput.renderScale(),nativeScale=window.getGuiScale();
        var trade=ShopSurfaceLayout.Clip.box(tradePanelX(),tradePanelY(),tradePanelW(),tradePanelH());
        var covers=hasTradePriceChart()
                ? new ShopSurfaceLayout.Clip[]{trade,ShopSurfaceLayout.Clip.box(tradeChartX(),tradeChartY(),CHART_W,tradePanelH())}
                : new ShopSurfaceLayout.Clip[]{trade};
        return new ShopViewport.Occlusion(width,height,window.getWidth(),window.getHeight(),zoom,nativeScale,covers);
    }

    /** Paint one node of the background draw-list against the committed modal
     * exclusion and, where required, its native child view rectangle. No nested
     * scissor enables: every pass owns one mutually exclusive intersection.
     * Input/scroll bookkeeping belongs outside the paint Runnable. */
    private void drawBehind(GuiGraphics g,ShopViewport.Occlusion behind,ShopSurfaceLayout.Clip region,
                            boolean legacyChildClip,Runnable paint){
        if(behind==null){
            if(!legacyChildClip){paint.run();return;}
            ShopTextures.enableScissor(g,region.x0(),region.y0(),region.x1()-region.x0(),region.y1()-region.y0());
            try{paint.run();}finally{ShopTextures.disableScissor(g);}
            return;
        }
        var fragments=behind.exposed(region);
        if(fragments.isEmpty())return;
        var window=Minecraft.getInstance().getWindow();
        g.flush();
        try {
            for(var visible:fragments){
                com.mojang.blaze3d.systems.RenderSystem.enableScissor(
                        visible.x0(),window.getHeight()-visible.y1(),
                        visible.x1()-visible.x0(),visible.y1()-visible.y0());
                paint.run();
                g.flush();
            }
        } finally {
            ShopTextures.disableScissor(g);
        }
    }

    private void renderLayoutDebug(GuiGraphics g) {
        if(readonlyRequesterPicker())return;
        if (!ShopLayoutDebug.isEnabled()) {
            return;
        }
        syncTradeDebugScreen();
        int x;
        int y;
        int w;
        int h;
        if (tradeIndex >= 0) {
            boolean withChart = hasTradePriceChart();
            if (withChart) {
                ShopLayoutDebug.TradeChartPopupWidget cw = ShopLayoutDebug.selectedTradeChartPopup();
                switch (cw) {
                    case PANEL -> {
                        x = tradePanelX();
                        y = tradePanelY();
                        w = tradePanelW();
                        h = tradePanelH();
                    }
                    case HEADER -> {
                        x = tradeHeaderX();
                        y = tradeHeaderY();
                        w = tradePanelW() - 12;
                        h = 16;
                    }
                    case CONTENT -> {
                        x = tradeContentX();
                        y = tradeContentY();
                        w = tradePanelW() - 20;
                        h = 62;
                    }
                    case LIMIT_INFO -> {
                        x = tradeLimitX();
                        y = tradeLimitY();
                        w = tradePanelW() - 16;
                        h = 20;
                    }
                    case QUANTITY_BOX -> {
                        x = tradeQtyBoxX();
                        y = tradeQtyBoxY();
                        w = 60;
                        h = 12;
                    }
                    case SLIDER_ROW -> {
                        x = tradeSliderRowX();
                        y = tradeSliderRowY();
                        w = tradePanelW() - 16;
                        h = 14;
                    }
                    case ACTION_BUTTONS -> {
                        x = tradeActionRowX();
                        y = tradeActionRowY();
                        w = tradePanelW() - 20;
                        h = 16;
                    }
                    case CHART_PANEL -> {
                        x = tradeChartX();
                        y = tradeChartY();
                        w = CHART_W;
                        h = tradePanelH();
                    }
                    case CHART_HEADER -> {
                        x = tradeChartHeaderX();
                        y = tradeChartHeaderY();
                        w = CHART_W - 14;
                        h = 10;
                    }
                    case CHART_PLOT -> {
                        x = tradeChartPlotX();
                        y = tradeChartPlotY();
                        w = 110;
                        h = 95;
                    }
                    case CHART_STATS -> {
                        x = tradeChartStatsX();
                        y = tradeChartStatsY();
                        w = CHART_W - 18;
                        h = 20;
                    }
                    case CHART_FOOTER -> {
                        x = tradeChartFooterX();
                        y = tradeChartFooterY();
                        w = CHART_W - 12;
                        h = 16;
                    }
                    default -> {
                        return;
                    }
                }
            } else {
                ShopLayoutDebug.TradePopupWidget tw = ShopLayoutDebug.selectedTradePopup();
                switch (tw) {
                    case PANEL -> {
                        x = tradePanelX();
                        y = tradePanelY();
                        w = tradePanelW();
                        h = tradePanelH();
                    }
                    case HEADER -> {
                        x = tradeHeaderX();
                        y = tradeHeaderY();
                        w = tradePanelW() - 12;
                        h = 16;
                    }
                    case CONTENT -> {
                        x = tradeContentX();
                        y = tradeContentY();
                        w = tradePanelW() - 20;
                        h = 62;
                    }
                    case LIMIT_INFO -> {
                        x = tradeLimitX();
                        y = tradeLimitY();
                        w = tradePanelW() - 16;
                        h = 20;
                    }
                    case QUANTITY_BOX -> {
                        x = tradeQtyBoxX();
                        y = tradeQtyBoxY();
                        w = 60;
                        h = 12;
                    }
                    case SLIDER_ROW -> {
                        x = tradeSliderRowX();
                        y = tradeSliderRowY();
                        w = tradePanelW() - 16;
                        h = 14;
                    }
                    case ACTION_BUTTONS -> {
                        x = tradeActionRowX();
                        y = tradeActionRowY();
                        w = tradePanelW() - 20;
                        h = 16;
                    }
                    default -> {
                        return;
                    }
                }
            }
        } else {
            ShopLayoutDebug.Widget widget = ShopLayoutDebug.selected();
            switch (widget) {
                case PANEL -> {
                    x = panelX();
                    y = panelY();
                    w = panelWidth();
                    h = GUI_H;
                }
                case TAB_BAR -> {
                    x = tabBarX();
                    y = tabBarY();
                    w = TAB_BAR_W;
                    h = GUI_H;
                }
                case TAB_SCROLLBAR -> {
                    x = tabScrollbarX() - 1;
                    y = tabScrollbarY();
                    w = 5;
                    h = TAB_LIST_H;
                }
                case GRID -> {
                    x = gridX();
                    y = gridY();
                    w = cols * stepX;
                    h = gridViewportHeight();
                }
                case GRID_SCROLLBAR -> {
                    x = gridScrollbarX() - 1;
                    y = gridScrollbarY();
                    w = 5;
                    h = gridViewportHeight();
                }
                case ADD_BUTTON -> {
                    x = addButtonX();
                    y = addButtonY();
                    w = 16;
                    h = 16;
                }
                case EDIT_BUTTON -> {
                    x = editButtonX();
                    y = editButtonY();
                    w = 16;
                    h = 16;
                }
                case SEARCH_BOX -> {
                    x = searchBoxX();
                    y = searchBoxY();
                    w = searchBoxWidth();
                    h = SEARCH_BOX_H;
                }
                case SEARCH_BUTTON -> {
                    x = searchButtonX();
                    y = searchButtonY();
                    w = SEARCH_BUTTON_SIZE;
                    h = SEARCH_BUTTON_SIZE;
                }
                case LAYOUT_BUTTON -> {
                    x = layoutButtonX();
                    y = layoutButtonY();
                    w = 16;
                    h = 16;
                }
                case CLOSE_BUTTON -> {
                    x = closeButtonX();
                    y = closeButtonY();
                    w = 12;
                    h = 12;
                }
                default -> {
                    return;
                }
            }
        }
        g.flush();
        g.pose().pushPose();
        g.pose().translate(0, 0, MENU_LAYER_Z + 50.0f);
        ShopLayoutDebug.renderOverlay(g, this.font, x, y, w, h);
        g.flush();
        g.pose().popPose();
    }

    private void renderWidgets(GuiGraphics g, int mouseX, int mouseY, float partialTick, boolean tradeLayer) {
        renderWidgets(g,mouseX,mouseY,partialTick,tradeLayer,null);
    }

    private void renderWidgets(GuiGraphics g,int mouseX,int mouseY,float partialTick,boolean tradeLayer,
                               ShopViewport.Occlusion behind) {
        for(var child:this.children()){
            if(child instanceof AbstractWidget widget && tradeWidgets.contains(widget)==tradeLayer){
                if(behind==null){widget.render(g,mouseX,mouseY,partialTick);continue;}
                var tooltip=widget.getTooltip();
                widget.setTooltip(null);
                try {
                    drawBehind(g,behind,ShopSurfaceLayout.Clip.box(widget.getX(),widget.getY(),widget.getWidth(),widget.getHeight()),
                            false,()->widget.render(g,-10000,-10000,partialTick));
                } finally { widget.setTooltip(tooltip); }
            }
        }
    }

    /** 子商店 tooltip:始终显示子商店名称 + 描述/任务/阶段要求(不再回退显示图标物品的 tooltip)。 */
    private List<Component> tabTooltipLines(ClientTab tab) {
        String desc = tab.description == null ? "" : tab.description;
        List<Component> lines = new ArrayList<>();
        String tabName = tab.name == null || tab.name.isEmpty() ? data.shopName : tab.name;
        lines.add(QText.name(tabName, "qshop.shop." + data.shopId, data.shopId));
        if (!desc.isEmpty()) {
            String localized = QLang.text(desc, null, desc);
            for (String line : localized.split("\\n")) {
                if (!line.isBlank()) {
                    lines.add(QText.parse(line));
                }
            }
        }
        if (!tab.requiredQuests.isEmpty()) {
            lines.add(Component.translatable("qshop.msg.req_quest").append(": ")
                    .append(String.join(", ", FtbQuestClient.questNames(tab.requiredQuests)))
                    .withStyle(s -> s.withColor(0xFFAA55)));
            if (!editMode && !tab.requirementsMet) {
                lines.add(Component.translatable("qshop.msg.quest_click_hint")
                        .withStyle(s -> s.withColor(0xFFAA55)));
            }
        }
        if (!tab.requiredStages.isEmpty()) {
            lines.add(Component.translatable("qshop.msg.req_stage").append(": " + stageRequirementLabels(tab))
                    .withStyle(s -> s.withColor(0xFFAA55)));
        }
        return lines;
    }

    private static String stageRequirementLabels(ClientTab tab) {
        List<String> labels = new ArrayList<>();
        for (int i = 0; i < tab.requiredStages.size(); i++) {
            String stage = tab.requiredStages.get(i);
            String description = i < tab.requiredStageDescriptions.size()
                    ? tab.requiredStageDescriptions.get(i) : "";
            labels.add(description == null || description.isBlank() ? stage : description);
        }
        return String.join(", ", labels);
    }

    /** 刷新 GUI 缓冲(双保险:GuiGraphics 缓冲 + 全局 renderBuffers 缓冲) */
    private static void flushAll(GuiGraphics g) {
        g.flush();
        Minecraft.getInstance().renderBuffers().bufferSource().endBatch();
    }

    /** 左侧子商店 tab 栏:顶部商店名,中间可滚动的子商店列表,底部余额 */
    private void updateSearchReveal(){
        searchReveal=(float)ShopUi.searchProgress(searchReveal,searchActive,frameDeltaSeconds());
        if(searchBox==null)return;
        if(!searchActive&&searchReveal==0f){removeWidget(searchBox);searchBox=null;searchFieldSkinned=false;return;}
        syncWorkspaceSearch(actualInputCap());
    }
    private ShopSurfaceLayout.Store columnsStore;
    private boolean columnsEdit;
    private int[] columnsReceipt;
    private int[] workspaceColumns(){
        var w=workspace();
        if(w.equals(columnsStore)&&columnsEdit==editMode&&columnsReceipt!=null)return columnsReceipt;
        double scale=QShopScreenInput.renderScale();
        int type=28;
        for(var t:ShopEntryType.values())type=Math.max(type,12+w.gap()+ShopUi.textWidth(Component.translatable("qshop.type."+t.name()),"body",scale));
        int price=Math.max(42,ShopUi.textWidth(Component.translatable("qshop.gui.unit_price"),"description",scale)+w.gap());
        int width=w.gridW(),gap=w.gap(),h=w.cardH();
        int[] minima=editMode?new int[]{16,24,20,24,12}:new int[]{16,24,20,24};
        int[] preferred=editMode?new int[]{16,24,type,price,12}:new int[]{16,24,type,price};
        int[] maximum=editMode?new int[]{16,width,type,price,12}:new int[]{16,width,type,price};
        int[] flags=editMode?new int[]{0,1,0,0,0}:new int[]{0,1,0,0};
        int[] heights=editMode?new int[]{16,0,0,0,12}:new int[]{16,0,0,0};
        var r=ShopUi.anchoredRow(w.gridX()+gap,0,width-2*gap,h,gap,minima,preferred,maximum,flags,heights);
        columnsStore=w;columnsEdit=editMode;columnsReceipt=r;
        return r;
    }
    private void renderWorkspace(GuiGraphics g,int mouseX,int mouseY,float partialTick){
        updateSearchReveal();
        if(tradeIndex>=0&&!selectionValid())closeTrade();
        refreshScaledInputFields();
        var w=workspace();var list=w.list();var detail=w.detail();
        ShopViewport.Occlusion behind=null;
        if(menuIndex>=0||tabMenuIndex>=0){
            var win=Minecraft.getInstance().getWindow();
            var cut=formalMenu!=null?formalMenu.frame():ShopSurfaceLayout.Clip.box(menuIndex>=0?menuX:tabMenuX,menuIndex>=0?menuY:tabMenuY,MENU_W,MENU_H);
            behind=new ShopViewport.Occlusion(width,height,win.getWidth(),win.getHeight(),
                    QShopScreenInput.renderScale(),win.getGuiScale(),cut);
        }
        final var mask=behind;
        detailHoverTooltip=null;popupIconHits.clear();chartHoverTooltip=null;
        drawWorkspaceHeader(g,mask,mouseX,mouseY);
        fallbackFrame(g,mask,workspaceListFrame());
        fallbackFrame(g,mask,workspaceDetailFrame());
        drawBehind(g,mask,list,false,()->{
            var band=w.listHeader();
            paintWorkspaceHeading(g,Component.translatable("qshop.gui.trade_item"),band,w.titleHeight(),new int[0]);
            int y=w.columnsY();int[] columns=workspaceColumns();
            if(columns==null||columns.length<16)return;
            ShopSurface.text(g,Component.translatable("qshop.gui.item"),columns[4],y,columns[6],w.columnsH(),"description",false,ShopSurface.ink("description",0xffcccccc));
            ShopSurface.text(g,Component.translatable("qshop.gui.type"),columns[8],y,columns[10],w.columnsH(),"description",false,ShopSurface.ink("description",0xffcccccc));
            ShopSurface.text(g,Component.translatable("qshop.gui.unit_price"),columns[12],y,columns[14],w.columnsH(),"description",true,ShopSurface.ink("description",0xffcccccc));
        });
        drawBehind(g,mask,detail,false,()->{
            int[] controls=historyButton==null?new int[0]:new int[]{historyButton.getX(),historyButton.getY(),historyButton.getWidth(),historyButton.getHeight()};
            paintWorkspaceHeading(g,Component.translatable(readonlyRequesterPicker()?"qshop.requester.picker.offer_details":"qshop.gui.edit_tab_trade"),w.detailHeader(),w.titleHeight(),controls);
            if(tradeIndex<0){
                Component empty=readonlyRequesterPicker()?Component.translatable("qshop.requester.picker.choose_offer"):Component.translatable("qshop.gui.select").append(" ").append(Component.translatable("qshop.gui.trade_item"));
                if(tradeAwaitingRefresh)empty=Component.translatable("qshop.msg.market_syncing");
                ShopSurface.text(g,empty,w.detailInnerX(),w.detailTabY(),w.detailInnerW(),Math.max(w.controlH(),w.bodyCap()),"body",false,ShopSurface.ink("muted",0xffcccccc));
            }else if(tradeHistoryVisible&&hasTradePriceChart()){
                drawTradePriceChart(g,data.entries.get(tradeIndex),tradeChartX(),tradeChartY(),mouseX,mouseY);
            }else drawTradePanel(g,mouseX,mouseY);
        });
        if(tradeIndex>=0&&!tradeHistoryVisible&&selectionValid()){
            drawTradeDescription(g,mask,mouseX,mouseY);
            renderWorkspaceTradeSides(g,mask,data.entries.get(tradeIndex),mouseX,mouseY);
        }
        int gx=gridX(),gy=gridY(),viewH=gridViewportHeight();
        int maximum=maxScroll();
        scroll=Mth.clamp(scroll,0,maximum);
        scrollAnim=smoothApproach(scrollAnim,scroll,frameDeltaSeconds(),16,.05f);
        cellItemHits.clear();
        PlacedCell hovered=mask==null?placedCellAt(mouseX,mouseY):null;
        int hover=hovered==null?-1:hovered.entryIndex;
        drawBehind(g,mask,ShopSurfaceLayout.Clip.box(gx,gy,cols*stepX,viewH),true,
                ()->drawGridCells(g,gx,gy,viewH,hover,mouseX,mouseY));
        if(data.entries.isEmpty())drawBehind(g,mask,list,false,()->ShopSurface.text(g,
                Component.translatable("qshop.gui.empty"),gx,gy,w.gridW(),Math.max(w.bodyCap(),w.controlH()),"body",true,ShopSurface.ink("muted",0xffcccccc)));
        if(maximum>0)drawBehind(g,mask,w.gridScrollLane(),false,
            ()->drawSharedScroll(g,w.gridScrollLane(),viewH,viewH+maximum,Math.round(scrollAnim),false,draggingGridScrollbar));
        if(searchBox!=null&&searchBox.visible&&!searchFieldSkinned)
            drawBehind(g,mask,ShopSurfaceLayout.Clip.box(searchBoxX(),searchBoxY(),searchBoxWidth(),searchBoxHeight()),false,
                    ()->ShopTextures.input(g,searchBoxX(),searchBoxY(),searchBoxWidth(),searchBoxHeight(),searchBox.isFocused()));
        renderWidgets(g,mouseX,mouseY,partialTick,false,mask);
        renderWidgets(g,mouseX,mouseY,partialTick,true,mask);
        if(mask==null&&!dragActive){
            if(hovered!=null)renderCellTooltip(g,hovered.entryIndex,mouseX,mouseY);
            else {
                int tab=tabIndexAt(mouseX,mouseY);
                if(tab>=0)renderQShopTooltip(g,tabTooltipLines(visibleTabs.get(tab)));
                else if(tradeIndex>=0){
                    if(tradeHistoryVisible&&chartHoverTooltip!=null)renderQShopTooltip(g,chartHoverTooltip);
                    else if(detailHoverTooltip!=null)renderQShopTooltip(g,detailHoverTooltip);
                    else for(PopupIconHit hit:popupIconHits)if(mouseX>=hit.x&&mouseX<hit.x+hit.w&&mouseY>=hit.y&&mouseY<hit.y+hit.h){
                        renderQShopTooltip(g,hit.stack);break;
                    }
                }
            }
        }
        if(dragActive&&pressedIndex>=0&&mask==null){
            // Reorder still uses the original placed-entry index/server mapping.
            PlacedCell target=placedCellAt(mouseX,mouseY);
            if(target!=null){
                int yy=Math.round(gy+target.row*stepY-scrollAnim);
                drawBehind(g,null,ShopSurfaceLayout.Clip.box(gx,gy,cols*stepX,viewH),true,
                        ()->ShopSurface.surface(g,"selection",gx,yy,cellW,cellH,0));
            }
        }
        g.flush();
        if(menuIndex>=0||tabMenuIndex>=0){
            g.pose().pushPose();g.pose().translate(0,0,MENU_LAYER_Z);
            try {if(menuIndex>=0)renderMenu(g,mouseX,mouseY);if(tabMenuIndex>=0)renderTabMenu(g,mouseX,mouseY);}
            finally{g.flush();g.pose().popPose();}
        }
    }

    /** Single workspace with one title, action cluster, a search/ledger lane and
     * horizontal category strip. Every native hit test reads the same Store. */
    /** Real rule spans the committed content width, not just the caption lane.
     * Clipped context-menu fragments and styled native shop names use the same
     * full-width lower rule as the canonical library header. */
    private void paintWorkspaceHeading(GuiGraphics g,Component heading,ShopSurfaceLayout.Clip band,int titleH,int[] controls){
        int x=band.x0(),y=band.y0(),w=band.x1()-x,h=band.y1()-y;
        if(ShopSurface.formalHeader(g,heading,x,y,w,h,workspace().densityPx(),titleH,controls))return;
        int right=band.x1();
        for(int i=0;i+3<controls.length;i+=4)right=Math.min(right,controls[i]-workspace().gap());
        int room=Math.max(1,right-x);
        if(!ShopSurface.plain(g,heading,x,y,room,titleH,"heading",false,ShopSurface.ink("text",0xffffffff)))
            g.drawString(font,QText.clip(heading,font,room),x,y+Math.max(0,(titleH-font.lineHeight)/2),0xffffffff);
        ShopSurface.surface(g,"divider_h",x,band.y1()-workspace().hairline(),w,workspace().hairline(),0);
    }

    private void drawWorkspaceHeader(GuiGraphics g,ShopViewport.Occlusion behind,int mouseX,int mouseY){
        var w=workspace();
        fallbackFrame(g,behind,workspaceHeaderFrame());
        fallbackFrame(g,behind,workspaceLedgerFrame());
        int titleRight=liveHeaderRight()-w.gap();
        if(searchBox!=null&&searchBox.visible&&searchReveal>0f)titleRight=Math.min(titleRight,searchBoxX()-w.gap());
        final int actualTitleRight=titleRight;
        int titleX=w.contentX();
        var heading=w.headerBand();
        drawBehind(g,behind,heading,false,()->{
            var trailing=new ArrayList<Integer>();
            for(var button:new QIconButton[]{headerAddButton,headerEditButton,headerSearchButton,headerCloseButton}){
                if(button!=null&&button.visible){trailing.add(button.getX());trailing.add(button.getY());trailing.add(button.getWidth());trailing.add(button.getHeight());}
            }
            if(searchBox!=null&&searchBox.visible&&searchReveal>0f){
                trailing.add(searchBox.getX());trailing.add(searchBox.getY());trailing.add(searchBox.getWidth());trailing.add(searchBox.getHeight());
            }
            boolean itemIcon=!data.icon.isEmpty();
            int[] iconSizes=itemIcon?(editMode?new int[]{16,12}:new int[]{16}):(editMode?new int[]{12}:new int[0]);
            if(iconSizes.length>0){
                int[] actual=ShopUi.formalTrailing(new int[]{titleX,heading.y0(),Math.max(1,actualTitleRight-titleX),heading.y1()-heading.y0()},w.titleHeight(),w.gap(),iconSizes,iconSizes);
                if(actual!=null&&actual.length==iconSizes.length*4){
                    for(int k=0;k<iconSizes.length;k++){
                        var r=ShopViewport.rect(actual,4*k);
                        if(itemIcon&&k==0)g.renderItem(data.icon,r.x0(),r.y0());
                        else ShopSurface.surface(g,"icon:SETTINGS",r.x0(),r.y0(),r.x1()-r.x0(),r.y1()-r.y0(),
                            mouseX>=titleX&&mouseX<actualTitleRight&&mouseY>=w.headerY()&&mouseY<w.headerY()+w.titleHeight()?ShopUi.HOVER:0);
                        for(int j=0;j<4;j++)trailing.add(actual[4*k+j]);
                    }
                }
            }
            paintWorkspaceHeading(g,title,heading,w.titleHeight(),trailing.stream().mapToInt(Integer::intValue).toArray());
        });
        var ledger=w.ledger();
        int ledgerMid=ledger.x0()+(ledger.x1()-ledger.x0())/2;
        Component status=readonlyRequesterPicker()?Component.translatable("qshop.requester.picker.readonly_status",data.entries.size()):
                Component.translatable("qshop.gui.trade_item").append(": "+data.entries.size());
        int statusW=readonlyRequesterPicker()?Math.max(1,requesterBackRect().x0()-w.gap()-ledger.x0()):ledgerMid-ledger.x0();
        drawBehind(g,behind,ShopSurfaceLayout.Clip.box(ledger.x0(),ledger.y0(),statusW,ledger.y1()-ledger.y0()),false,
                ()->ShopSurface.text(g,status,ledger.x0(),ledger.y0(),statusW,ledger.y1()-ledger.y0(),"body",false,ShopSurface.ink("muted",0xffcccccc)));
        if(!readonlyRequesterPicker())drawWorkspaceWallet(g,behind,ledger,ledgerMid,mouseX,mouseY);
        else if(behind==null&&ShopSurfaceLayout.contains(ShopSurfaceLayout.Clip.box(ledger.x0(),ledger.y0(),statusW,ledger.y1()-ledger.y0()),mouseX,mouseY))renderQShopTooltip(g,List.of(status));
        tabScroll=Mth.clamp(tabScroll,0,maxTabScroll());
        tabScrollAnim=smoothApproach(tabScrollAnim,tabScroll,frameDeltaSeconds(),16.0f,0.05f);
        paintTabArrow(g,behind,workspaceTabArrow(false),false,mouseX,mouseY);
        paintTabArrow(g,behind,workspaceTabArrow(true),true,mouseX,mouseY);
        drawBehind(g,behind,workspaceTabViewport(),true,()->{
            for(int i=0;i<visibleTabs.size();i++){
                int x=workspaceTabX(i);
                if(x+w.tabW()<=w.tabs().x0()||x>=w.tabs().x1())continue;
                var tab=visibleTabs.get(i);
                boolean hover=behind==null&&tabIndexAt(mouseX,mouseY)==i;
                ShopSurface.surface(g,"tab",x,w.tabsY(),w.tabW(),w.tabH(),ShopSurface.state(hover,i==activeTab,!tab.requirementsMet));
                int inset=4;
                if(!tab.icon.isEmpty()){g.renderItem(tab.icon,x+3,w.tabsY()+3);inset=22;}
                Component label=QText.name(tab.name==null||tab.name.isEmpty()?data.shopName:tab.name,
                        "qshop.shop."+data.shopId,data.shopId);
                if(!ShopSurface.plain(g,label,x+inset,w.tabsY(),w.tabW()-inset-3,w.tabH(),"body",!tab.icon.isEmpty()?false:true,
                        ShopSurface.ink(tab.requirementsMet?"text":"muted",0xffffffff)))
                    g.drawString(font,QText.clip(label,font,w.tabW()-inset-3),x+inset,w.tabsY()+7,0xffffffff);
            }
            if(view.editingAllowed()&&editMode){
                int x=workspaceTabX(visibleTabs.size());
                ShopSurface.surface(g,"button",x,w.tabsY(),w.tabW(),w.tabH(),0);
                ShopSurface.text(g,Component.literal("+"),x,w.tabsY(),w.tabW(),w.tabH(),"body",true,ShopSurface.ink("accent",0xffffa132));
            }
        });
        int maximum=maxTabScroll();
        if(maximum>0){
            int range=w.tabsWidth();
            drawBehind(g,behind,w.tabRail(),false,()->drawSharedScroll(g,w.tabRail(),range,range+maximum,Math.round(tabScrollAnim),true,draggingTabScrollbar));
        }else{
            drawBehind(g,behind,ShopSurfaceLayout.Clip.box(w.tabs().x0(),w.tabRailY()+1,w.tabsWidth(),2),false,
                    ()->ShopSurface.surface(g,"divider_h",w.tabs().x0(),w.tabRailY()+1,w.tabsWidth(),2,0));
        }
    }

    private record WalletValue(Component full,Component amount,Component unit) {}
    private WalletValue walletValue(Currency currency){
        double value=data.balances.getOrDefault(currency.id,0D);
        String name=currency.displayNameText();
        if(!Double.isFinite(value))return new WalletValue(Component.translatable("qshop.msg.cobbledollars_unavailable"),null,null);
        Component full=CurrencyDisplays.format(currency,currency.id,value,false,0,name);
        Component standard=CurrencyDisplays.defaultComponent(currency,value,false,name);
        if(full.equals(standard)){
            // The default branch explicitly owns two semantic fields. Custom
            // formatter/denomination output remains exactly as returned.
            return new WalletValue(full,Component.literal(currency.formatNumber(value,false)),QText.parse(name));
        }
        return new WalletValue(full,null,null);
    }
    private int measureWallet(Component c,int max,String role){
        int result=ShopUi.measureText(c,max,role,QShopScreenInput.renderScale());
        return result<=0&&!c.getString().isEmpty()?Math.min(max,font.width(c)):result;
    }
    private int walletWidth(WalletValue v,Component label,int max,int gap,int height){
        if(v.amount()!=null){
            int actual=ShopUi.readoutWidth(label,v.amount(),v.unit(),false,height,QShopScreenInput.renderScale());
            if(actual>0)return actual;
        }
        int title=label.getString().isEmpty()?0:measureWallet(label,max,"description")+gap;
        return title+measureWallet(v.full(),max,"body");
    }
    private void drawWorkspaceWallet(GuiGraphics g,ShopViewport.Occlusion mask,ShopSurfaceLayout.Clip ledger,int mid,int mx,int my){
        Currency primary=isRequesterPicker()?null:displayCurrency();
        if(primary==null)return;
        List<WalletValue> values=new ArrayList<>();
        values.add(walletValue(primary));
        for(Currency currency:data.currencies)
            if(!currency.id.equals(primary.id)&&data.balances.containsKey(currency.id))values.add(walletValue(currency));
        var w=workspace();int right=ledger.x1(),left=mid+w.gap(),available=right-left,y=ledger.y0(),h=ledger.y1()-y,gap=w.gap();
        Component label=Component.translatable("qshop.gui.balance"),empty=Component.empty();
        if(available<1)return;
        // Domain code selects complete, real values. The common right-anchored
        // row owns all committed x/y and gap placement. An overflow badge
        // never replaces or guesses the actual custom currency component.
        int[] measured=new int[values.size()];long[] prefix=new long[values.size()+1];int count=0;
        for(int i=0;i<values.size();i++){
            measured[i]=Math.max(1,walletWidth(values.get(i),i==0?label:empty,available,gap,h));
            prefix[i+1]=prefix[i]+measured[i]+(i>0?gap:0);
            if(prefix[i+1]>available&&i>0)break;count=i+1;
        }
        int[] peers=null;
        while(count>=1){
            int omitted=values.size()-count;
            int n=count+(omitted>0?1:0);int[] widths=new int[n],heights=new int[n];
            java.util.Arrays.fill(heights,h);long need=prefix[count];
            System.arraycopy(measured,0,widths,0,count);
            if(omitted>0){widths[n-1]=Math.max(1,measureWallet(Component.literal("+"+omitted),available,"body"));need+=widths[n-1]+gap;}
            if(need>available&&count==1){
                // The primary full formatter remains in the tooltip. Display
                // its own clipped styled value at nominal size, not a fake sum.
                int remainder=available-(omitted>0?widths[n-1]+gap:0);
                if(remainder>0)widths[0]=Math.min(widths[0],remainder);
                else {n=1;widths=new int[]{available};heights=new int[]{h};}
                need=available;
            }
            if(need<=available)peers=ShopUi.formalTrailing(new int[]{left,y,available,h},h,gap,widths,heights);
            if(peers!=null&&peers.length==n*4)break;
            peers=null;count--;
        }
        if(peers==null)return;
        final int visible=count;final int[] actual=peers;
        var walletRegion=new ShopSurfaceLayout.Clip(left,y,right,ledger.y1());
        drawBehind(g,mask,walletRegion,false,()->{
            for(int i=0;i<visible;i++){
                var r=ShopViewport.rect(actual,4*i);WalletValue value=values.get(i);Component caption=i==0?label:empty;int width=r.x1()-r.x0();
                if(value.amount()==null||!ShopUi.readout(g,r.x0(),r.y0(),width,r.y1()-r.y0(),caption,value.amount(),value.unit(),false,ShopSurface.localScale(g))){
                    Component complete=caption.getString().isEmpty()?value.full():caption.copy().append(": ").append(value.full());
                    ShopSurface.text(g,complete,r.x0(),r.y0(),width,r.y1()-r.y0(),"body_right",false,ShopSurface.ink("text",0xffffffff));
                }
            }
            if(actual.length==4*(visible+1)){
                var r=ShopViewport.rect(actual,visible*4);
                ShopSurface.text(g,Component.literal("+"+(values.size()-visible)),r.x0(),r.y0(),r.x1()-r.x0(),r.y1()-r.y0(),"body_right",false,ShopSurface.ink("muted",0xffcccccc));
            }
        });
        if(mask==null&&ShopSurfaceLayout.contains(walletRegion,mx,my))
            renderQShopTooltip(g,values.stream().map(WalletValue::full).toList());
    }

    private void paintTabArrow(GuiGraphics g,ShopViewport.Occlusion mask,ShopSurfaceLayout.Clip rect,boolean right,int mouseX,int mouseY){
        boolean disabled=right?tabScroll>=maxTabScroll():tabScroll<=0;
        boolean hover=mask==null&&ShopSurfaceLayout.contains(rect,mouseX,mouseY);
        int st=ShopSurface.state(hover,false,disabled),w=rect.x1()-rect.x0(),h=rect.y1()-rect.y0();
        drawBehind(g,mask,rect,false,()->{
            ShopSurface.surface(g,"button",rect.x0(),rect.y0(),w,h,st);
            ShopSurface.surface(g,right?"icon:CHEVRON_RIGHT":"icon:CHEVRON_LEFT",rect.x0()+(w-12)/2,rect.y0()+(h-12)/2,12,12,st);
        });
    }

    private boolean handleWorkspaceTabClick(double mouseX,double mouseY,int button){
        var w=workspace();
        if(editMode&&view.editingAllowed()&&(button==0||button==1)
                &&mouseX>=w.contentX()&&mouseX<Math.min(liveHeaderRight()-w.gap(),searchBox==null?Integer.MAX_VALUE:searchBoxX()-w.gap())
                &&mouseY>=w.headerY()&&mouseY<w.headerY()+w.titleHeight()){openShopInfo();return true;}
        if(ShopSurfaceLayout.contains(workspaceTabArrow(false),mouseX,mouseY)||ShopSurfaceLayout.contains(workspaceTabArrow(true),mouseX,mouseY)){
            if(button==0){int step=ShopSurfaceLayout.contains(workspaceTabArrow(true),mouseX,mouseY)?w.tabPitch():-w.tabPitch();
                int target=Mth.clamp(tabScroll+step,0,maxTabScroll());
                if(target!=tabScroll){tabScroll=target;QShopSoundEffects.playButtonClick();}
            }
            return true;
        }
        if(!workspaceWithinTabs(mouseX,mouseY))return false;
        int i=tabIndexAt(mouseX,mouseY);
        if(i>=0){
            if(button==1&&editMode)openTabMenu(i,(int)mouseX,(int)mouseY);
            else if(button==0||button==1){
                ClientTab tab=visibleTabs.get(i);
                if(!editMode&&!tab.requirementsMet)FtbQuestClient.openFirstQuest(tab.requiredQuests);
                else switchTab(i);
            }
            return true;
        }
        if(button==0&&view.editingAllowed()&&editMode){
            int x=workspaceTabX(visibleTabs.size());
            if(mouseX>=x&&mouseX<x+w.tabW())addTab();
        }
        return true;
    }

    private void renderTabBar(GuiGraphics g,int mouseX,int mouseY,ShopViewport.Occlusion behind) {
        int x = tabBarX();
        int y = tabBarY();
        drawBehind(g,behind,ShopSurfaceLayout.Clip.box(x,y,TAB_BAR_W,GUI_H),false,()->ShopTextures.tabBar(g,x,y));
        drawBehind(g,behind,ShopSurfaceLayout.Clip.box(x,y,TAB_BAR_W,38),false,()-> {
            // 顶部:商店图标 + 名称
            if (!data.icon.isEmpty()) {
                g.renderItem(data.icon, x + (TAB_BAR_W - 16) / 2, y + 3);
            }
            if (!ShopSurface.plain(g,this.title,x+2,y+19,TAB_BAR_W-4,14,"heading",true,ShopSurface.ink("text",0xffffffff)))
                g.drawCenteredString(this.font, QText.clip(this.title, this.font, TAB_BAR_W - 4),
                    x + TAB_BAR_W / 2, y + 21, 0xFFFFFF);
        });
        // 子商店列表使用独立裁剪区和平滑像素滚动。
        int ty0 = y + 38;
        int endY = ty0 + TAB_LIST_H;
        tabScroll = Mth.clamp(tabScroll, 0, maxTabScroll());
        tabScrollAnim = smoothApproach(tabScrollAnim, tabScroll, frameDeltaSeconds(), 16.0f, 0.05f);
        int tabBtnW = tabButtonWidth();
        drawBehind(g,behind,ShopSurfaceLayout.Clip.box(x+3,ty0,tabBtnW,TAB_LIST_H),true,()-> {
            boolean tabInteractive = menuIndex < 0 && tabMenuIndex < 0 && tradeIndex < 0;
            for (int i = 0; i < visibleTabs.size(); i++) {
                int ty = Math.round(ty0 + i * TAB_PITCH - tabScrollAnim);
                if (ty + TAB_H <= ty0 || ty >= endY) {
                    continue;
                }
                ClientTab t = visibleTabs.get(i);
                boolean sel = i == activeTab;
                boolean hover = tabInteractive && mouseX >= x + 3 && mouseX <= x + 3 + tabBtnW
                        && mouseY >= Math.max(ty, ty0) && mouseY <= Math.min(ty + TAB_H, endY);
                ShopTextures.tabButton(g, x + 3, ty, tabBtnW, sel, hover, !t.requirementsMet);
                boolean iconVisible = !t.icon.isEmpty();
                if (iconVisible) {
                    g.renderItem(t.icon, x + 3 + (tabBtnW - 16) / 2, ty + 1);
                }
                // 名称限制在按钮内部,避免压到下一项(支持 § 颜色代码)
                String name = t.name == null || t.name.isEmpty() ? data.shopName : t.name;
                float textScale = 0.55f;
                Component n = QText.clip(QText.name(name, "qshop.shop." + data.shopId, data.shopId),
                        this.font, (int) ((tabBtnW - 4) / textScale));
                int captionY=iconVisible ? ty+17 : ty;
                if(ShopSurface.plain(g,n,x+5,captionY,tabBtnW-4,iconVisible?7:TAB_H,"body",true,
                        ShopSurface.ink(t.requirementsMet?"text":"muted",0xffffffff))) continue;
                float nx = x + 3 + (tabBtnW - this.font.width(n) * textScale) / 2f;
                float ny = ty + ShopPresentation.tabTextTop(iconVisible, TAB_H, this.font.lineHeight, textScale);
                g.pose().pushPose();
                g.pose().translate(nx, ny, 0);
                g.pose().scale(textScale, textScale, 1.0f);
                g.drawString(this.font, n, 0, 0, 0xFFFFFF);
                g.pose().popPose();
            }

            // 编辑模式的添加按钮参与同一滚动内容，不再与最后一个 tab 重叠。
            if (view.editingAllowed() && editMode) {
                int ay = tabAddY();
                if (ay + 14 > ty0 && ay < endY) {
                    boolean ah = tabInteractive && mouseX >= x + 3 && mouseX <= x + 3 + tabBtnW
                            && mouseY >= Math.max(ay, ty0) && mouseY <= Math.min(ay + 14, endY);
                    ShopTextures.button(g, x + 3, ay, tabBtnW, 14, ah, true);
                    g.drawCenteredString(this.font, "+", x + 3 + tabBtnW / 2, ay + 2, 0xFFFFFF);
                }
            }
        });

        // 遮罩移入 render() 末尾绘制(renderTabMasks),确保压在图标/文字之上

        // tab 列表滚动条(滑槽与子商店 tab 显示区域完全等高;滑块与 tabScrollAnim 同步平滑移动)
        int maxTab = maxTabScroll();
        if (maxTab > 0) {
            int zoneY = tabScrollbarY();
            int zoneH = TAB_LIST_H;
            int total = maxTab + zoneH;
            int knobH = Math.max(8, zoneH * zoneH / total);
            int knobY = zoneY + Math.round((zoneH - knobH) * Mth.clamp(tabScrollAnim / maxTab, 0f, 1f));
            int sbX = tabScrollbarX();
            drawBehind(g,behind,ShopSurfaceLayout.Clip.box(sbX-1,zoneY,5,zoneH),false,()-> {
                ShopTextures.scrollTrack(g, sbX, zoneY, zoneH);
                ShopTextures.scrollKnob(g, sbX - 1, knobY, knobH);
            });
        }

        // 底部:余额(0.6 字号 + K/M 缩写;悬停显示完整余额 tooltip;支持 § 颜色)
        Currency cur = isRequesterPicker() ? null : displayCurrency();
        if (cur != null) {
            double v = data.balances.getOrDefault(cur.id, 0D);
            String curName = cur.displayNameText();
            int balanceWidth = (int) ((TAB_BAR_W - 4) / 0.6f);
            // 悬停给完整面额，格子给紧凑面额(有 symbol 时显示 1$ 等缩写)；没有钩子时退回默认格式
            Component full = Double.isFinite(v)
                    ? CurrencyDisplays.format(cur, cur.id, v, false, 0, curName)
                    : Component.translatable("qshop.msg.cobbledollars_unavailable");
            Component clipped = QText.clip(
                    Double.isFinite(v) ? CurrencyDisplays.format(cur, cur.id, v, true, balanceWidth - 2, curName) : Component.literal("—"),
                    this.font, balanceWidth);
            float bw = this.font.width(clipped) * 0.6f;
            float bx = x + (TAB_BAR_W - bw) / 2f;
            float by = y + GUI_H - 10;
            int balanceHitTop = Math.round(by) - 1;
            int balanceHitBottom = balanceHitTop + 8;
            drawBehind(g,behind,ShopSurfaceLayout.Clip.box(x,y+GUI_H-13,TAB_BAR_W,13),false,()-> {
                g.pose().pushPose();
                g.pose().translate(bx, by, 0);
                g.pose().scale(0.6f, 0.6f, 1.0f);
                g.drawString(this.font, clipped, 0, 0, 0xFFFFFF);
                g.pose().popPose();
            });
            if (menuIndex < 0 && tabMenuIndex < 0 && tradeIndex < 0
                    && mouseX >= bx - 2 && mouseX <= bx + bw + 2
                    && mouseY >= balanceHitTop && mouseY <= balanceHitBottom) {
                renderQShopTooltip(g, List.of(full));
            }
        }
    }

    /** tab 列表最大滚动量:底部为遮罩留死区,保证最后一个子商店/添加按钮能完整显示 */
    private int maxTabScroll() {
        if(ShopSurface.active()){
            int[] plan=workspaceTabPlan();return plan==null?0:plan[13];
        }
        int count = visibleTabs.size();
        int tabsBottom = count == 0 ? 0 : (count - 1) * TAB_PITCH + TAB_H;
        int addBottom = view.editingAllowed() && editMode ? count * TAB_PITCH + 14 : 0;
        return Math.max(0, Math.max(tabsBottom, addBottom) - (TAB_LIST_H - TAB_MASK_H));
    }

    /** 编辑模式“添加子商店”按钮位置：作为列表末尾的一项参与平滑滚动。 */
    private int tabAddY() {
        int ty0 = tabBarY() + 38;
        return Math.round(ty0 + visibleTabs.size() * TAB_PITCH - tabScrollAnim);
    }

    /**
     * tab 列表渐隐遮罩:在 render() 末尾(flushAll 之后)用 fillImmediate 立即绘制。
     * 此时主界面所有基础层内容(含物品图标/文字)已落屏,遮罩必然绘制在最上层。
     * 遮罩左右各缩进 2px(总宽减少 4px);仅在确有内容被遮挡时显示。
     */
    private void renderTabMasks(GuiGraphics g) {
        int x = tabBarX();
        int ty0 = tabBarY() + 38;
        int endY = ty0 + TAB_LIST_H;
        int mx = x + 2;
        int maskRight = maxTabScroll() > 0
                ? Math.min(x + TAB_BAR_W - 2, x + 3 + tabButtonWidth() + 1)
                : x + TAB_BAR_W - 2;
        if (maxTabScroll() > 0 && tabScrollbarX() > x + TAB_BAR_W / 2) {
            maskRight = Math.min(maskRight, tabScrollbarX() - 1);
        }
        int mw = Math.max(0, maskRight - mx);
        g.pose().pushPose();
        g.pose().translate(0, 0, TAB_MASK_LAYER_Z);
        if (tabScrollAnim > 0.05f) {
            ShopTextures.tabFadeTop(g, mx, ty0, mw);
        }
        if (tabScrollAnim < maxTabScroll() - 0.05f) {
            ShopTextures.tabFadeBottom(g, mx, endY - TAB_MASK_H, mw);
        }
        g.flush();
        g.pose().popPose();
    }

    /** tab 按钮可用宽度:出现滚动条时略微收缩,防止滑块压住按钮右侧。 */
    private int tabButtonWidth() {
        if(ShopSurface.active())return workspace().tabW();
        return maxTabScroll() > 0 ? TAB_W - 5 : TAB_W;
    }

    private int tabScrollbarX() {
        if(ShopSurface.active())return workspace().contentX();
        return ShopLayoutDebug.x(ShopLayoutDebug.Widget.TAB_SCROLLBAR, tabBarX() + TAB_BAR_W - 6);
    }

    private int tabScrollbarY() {
        if(ShopSurface.active())return workspace().tabRailY();
        return ShopLayoutDebug.y(ShopLayoutDebug.Widget.TAB_SCROLLBAR, tabBarY() + 38);
    }

    private int gridScrollbarX() {
        if(ShopSurface.active())return workspace().gridRailX();
        return ShopLayoutDebug.x(ShopLayoutDebug.Widget.GRID_SCROLLBAR, gridX() + cols * stepX + 1);
    }

    private int gridScrollbarY() {
        if(ShopSurface.active())return workspace().gridScrollLane().y0();
        return ShopLayoutDebug.y(ShopLayoutDebug.Widget.GRID_SCROLLBAR, gridY());
    }

    private boolean isOverTabScrollbar(double mouseX, double mouseY) {
        if(ShopSurface.active()){
            var w=workspace();
            return maxTabScroll()>0&&mouseX>=w.tabs().x0()&&mouseX<w.tabs().x1()
                    &&mouseY>=w.tabRailY()&&mouseY<w.tabRailY()+w.tabRailH()+2;
        }
        if (maxTabScroll() <= 0) {
            return false;
        }
        int sbX = tabScrollbarX();
        int zoneY = tabScrollbarY();
        int zoneH = TAB_LIST_H;
        return mouseX >= sbX - 2 && mouseX <= sbX + 5 && mouseY >= zoneY && mouseY <= zoneY + zoneH;
    }

    private boolean isOverGridScrollbar(double mouseX, double mouseY) {
        if (maxScroll() <= 0) {
            return false;
        }
        int sbX = gridScrollbarX();
        if(ShopSurface.active())return ShopSurfaceLayout.contains(workspace().gridScrollLane(),mouseX,mouseY);
        int zoneY = gridScrollbarY();
        int zoneH = gridViewportHeight();
        return mouseX >= sbX - 2 && mouseX <= sbX + 5 && mouseY >= zoneY && mouseY <= zoneY + zoneH;
    }

    private void updateTabScrollFromMouse(double mouseY) {
        if(ShopSurface.active()){
            var w=workspace();int maximum=maxTabScroll();
            int range=w.tabsWidth();
            tabScroll=sharedScrollOffset(w.tabRail(),range,range+maximum,tabScroll,mouseY,true);return;
        }
        int maxTab = maxTabScroll();
        if (maxTab <= 0) {
            tabScroll = 0;
            return;
        }
        int zoneY = tabScrollbarY();
        int zoneH = TAB_LIST_H;
        int total = maxTab + zoneH;
        int knobH = Math.max(8, zoneH * zoneH / total);
        int travel = Math.max(1, zoneH - knobH);
        double ratio = Mth.clamp((mouseY - zoneY - knobH / 2.0D) / travel, 0.0D, 1.0D);
        tabScroll = (int) Math.round(ratio * maxTab);
    }

    private void updateGridScrollFromMouse(double mouseY) {
        int maxPx = maxScroll();
        if (maxPx <= 0) {
            scroll = 0;
            return;
        }
        int zoneY = gridScrollbarY();
        int zoneH = gridViewportHeight();
        if(ShopSurface.active()){
            scroll=sharedScrollOffset(workspace().gridScrollLane(),zoneH,zoneH+maxPx,scroll,mouseY,false);return;
        }
        int total = maxPx + zoneH;
        int knobH = Math.max(8, zoneH * zoneH / total);
        int travel = Math.max(1, zoneH - knobH);
        double ratio = Mth.clamp((mouseY - zoneY - knobH / 2.0D) / travel, 0.0D, 1.0D);
        scroll = (int) Math.round(ratio * maxPx);
    }

    private int tabIndexAt(double mouseX, double mouseY) {
        if(ShopSurface.active()){
            if(!workspaceWithinTabs(mouseX,mouseY))return -1;
            for(int i=0;i<visibleTabs.size();i++){
                int x=workspaceTabX(i);if(mouseX>=x&&mouseX<x+workspace().tabW())return i;
            }
            return -1;
        }
        int x = tabBarX();
        int y = tabBarY() + 38;
        int endY = y + TAB_LIST_H;
        int tabBtnW = tabButtonWidth();
        if (mouseX < x + 3 || mouseX > x + 3 + tabBtnW || mouseY < y || mouseY > endY) {
            return -1;
        }
        for (int i = 0; i < visibleTabs.size(); i++) {
            int tabY = Math.round(y + i * TAB_PITCH - tabScrollAnim);
            if (mouseY >= Math.max(tabY, y) && mouseY <= Math.min(tabY + TAB_H, endY)) {
                return i;
            }
        }
        return -1;
    }

    /** 切换到指定子商店 */
    private void switchTab(int i) {
        if (i < 0 || i >= visibleTabs.size() || i == activeTab) {
            return;
        }
        QShopSoundEffects.playButtonClick();
        activeTab = i;
        data.activeTab = activeServerTabIndex();
        rememberActiveTab();
        applyActiveTabEntries();
        scroll = 0;
        scrollAnim = 0;
        scrollActiveTabIntoView();
    }

    /** 记录当前子商店,供关闭后重新打开同一商店时恢复。 */
    private void rememberActiveTab() {
        if (activeTab < 0 || activeTab >= visibleTabs.size()) {
            return;
        }
        String uuid = visibleTabs.get(activeTab).uuid;
        if (uuid != null && !uuid.isEmpty()) {
            if (!isRequesterPicker()) rememberedTabUuids.put(data.shopId, uuid);
        }
    }

    /** 根据编辑模式生成可见子商店列表，并尽量保留当前服务端 tab。 */
    private void applyVisibleTabs(int preferredServerTab) {
        visibleTabs.clear();
        for (ClientTab tab : data.tabs) {
            boolean requirementsVisible = view.tabRequirementsVisible(editMode,
                    tab.requirementsMet, tab.showWhenRequirementsNotMet);
            if (!requirementsVisible) {
                continue;
            }
            if (!editMode && tab.hideWhenEmpty && !hasEntriesForNormalView(tab)) {
                continue;
            }
            visibleTabs.add(tab);
        }
        activeTab = visibleTabs.isEmpty() ? -1 : 0;
        for (int i = 0; i < visibleTabs.size(); i++) {
            if (visibleTabs.get(i).serverIndex == preferredServerTab) {
                activeTab = i;
                break;
            }
        }
        data.activeTab = activeServerTabIndex();
        tabScroll = Mth.clamp(tabScroll, 0, maxTabScroll());
    }

    /** 当前可见 tab 对应的服务端真实序号。 */
    int activeServerTabIndex() {
        if (visibleTabs.isEmpty()) {
            return -1;
        }
        return serverTabIndex(activeTab);
    }

    int tabScroll() {
        return tabScroll;
    }

    private void scrollActiveTabIntoView() {
        if(ShopSurface.active()){
            var w=workspace();
            if(activeTab>=0&&activeTab<visibleTabs.size()){
                int start=activeTab*w.tabPitch();
                if(start<tabScroll)tabScroll=start;
                else if(start+w.tabW()>tabScroll+w.tabsWidth())tabScroll=start+w.tabW()-w.tabsWidth();
            }
            tabScroll=Mth.clamp(tabScroll,0,maxTabScroll());return;
        }
        if (activeTab < 0 || activeTab >= visibleTabs.size()) {
            tabScroll = Mth.clamp(tabScroll, 0, maxTabScroll());
            return;
        }
        int itemTop = activeTab * TAB_PITCH;
        int itemBottom = itemTop + TAB_H;
        if (itemTop < tabScroll + TAB_MASK_H) {
            tabScroll = itemTop - TAB_MASK_H;
        } else if (itemBottom > tabScroll + TAB_LIST_H - TAB_MASK_H) {
            tabScroll = itemBottom - (TAB_LIST_H - TAB_MASK_H);
        }
        tabScroll = Mth.clamp(tabScroll, 0, maxTabScroll());
    }

    private void applyActiveTabEntries() {
        if(ShopSurface.active()&&tradeIndex>=0)closeTrade();
        if (activeTab < 0 || activeTab >= visibleTabs.size()) {
            data.entries = new ArrayList<>();
            rebuildGridLayout();
            return;
        }
        List<ClientShopEntry> all = visibleTabs.get(activeTab).entries;
        if ((!view.editingAllowed() || editMode) && !hasSearchQuery()) {
            data.entries = all;
            rebuildGridLayout();
            return;
        }
        List<ClientShopEntry> visibleEntries = new ArrayList<>();
        for (ClientShopEntry entry : all) {
            boolean normalVisible = editMode || ((entry.requirementsMet || entry.showWhenRequirementsNotMet)
                    && !entryLimitReached(entry));
            if (normalVisible && matchesSearch(entry)) {
                visibleEntries.add(entry);
            }
        }
        data.entries = visibleEntries;
        rebuildGridLayout();
    }

    /** 判断普通浏览模式下该 tab 是否至少有一条会显示的交易条目。 */
    private static boolean hasEntriesForNormalView(ClientTab tab) {
        for (ClientShopEntry entry : tab.entries) {
            if ((entry.requirementsMet || entry.showWhenRequirementsNotMet)
                    && !entryLimitReached(entry)) {
                return true;
            }
        }
        return false;
    }

    private static boolean entryLimitReached(ClientShopEntry entry) {
        return (entry.globalLimit > 0 && entry.usedGlobal >= entry.globalLimit)
                || (entry.playerLimit > 0 && entry.usedPlayer >= entry.playerLimit);
    }

    private boolean hasSearchQuery() {
        return searchActive && !searchQuery.trim().isEmpty();
    }

    /** REI-like search: every whitespace-separated token must match the entry. */
    private boolean matchesSearch(ClientShopEntry entry) {
        if (!hasSearchQuery()) {
            return true;
        }
        String[] tokens = searchQuery.toLowerCase(Locale.ROOT).trim().split("\\s+");
        for (String token : tokens) {
            if (!matchesSearchToken(entry, token)) {
                return false;
            }
        }
        return true;
    }

    private boolean matchesSearchToken(ClientShopEntry entry, String token) {
        if (token.isEmpty()) {
            return true;
        }
        if (token.startsWith("#")) {
            String wantedTag = token.substring(1);
            return !wantedTag.isEmpty() && searchStacks(entry).stream()
                    .anyMatch(stack -> stack.getTags()
                            .anyMatch(tag -> tag.location().toString().toLowerCase(Locale.ROOT).contains(wantedTag)));
        }
        if (token.startsWith("@")) {
            String wantedNamespace = token.substring(1);
            return !wantedNamespace.isEmpty() && searchStacks(entry).stream()
                    .map(stack -> BuiltInRegistries.ITEM.getKey(stack.getItem()))
                    .anyMatch(id -> id != null && id.getNamespace().toLowerCase(Locale.ROOT).contains(wantedNamespace));
        }
        // Prefer the transaction's custom name when present, while retaining
        // item name/ID matching as a fallback for familiar searches.
        if (entry.displayName != null && !entry.displayName.isBlank()
                && containsIgnoreCase(entry.displayName, token)) {
            return true;
        }
        return searchStacks(entry).stream().anyMatch(stack -> {
            var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
            String itemId = id == null ? "" : id.toString();
            return containsIgnoreCase(itemId, token)
                    || containsIgnoreCase(stack.getHoverName().getString(), token);
        });
    }

    private static boolean containsIgnoreCase(String value, String query) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(query);
    }

    private static List<ItemStack> searchStacks(ClientShopEntry entry) {
        List<ItemStack> stacks = new ArrayList<>();
        // 搜索展示物品、槽位图标及组合交易中的所有支付/获得物品。
        addSearchStack(stacks, entry.displayItem);
        addSearchStack(stacks, cellIcon(entry));
        for (ItemStack s : entry.payItems) {
            addSearchStack(stacks, s);
        }
        for (ItemStack s : entry.rewardItems) {
            addSearchStack(stacks, s);
        }
        return stacks;
    }

    private static void addSearchStack(List<ItemStack> stacks, ItemStack stack) {
        if (stack != null && !stack.isEmpty()) {
            stacks.add(stack);
        }
    }

    private int serverIndex(int visibleIndex) {
        if (visibleIndex < 0 || visibleIndex >= data.entries.size()) {
            return visibleIndex;
        }
        int serverIndex = data.entries.get(visibleIndex).serverIndex;
        return serverIndex >= 0 ? serverIndex : visibleIndex;
    }

    /** 可见子商店序号 → 服务端子商店序号(隐藏的子商店被过滤后序号会错位) */
    private int serverTabIndex(int visibleTab) {
        if (visibleTab < 0 || visibleTab >= visibleTabs.size()) {
            return visibleTab;
        }
        int serverIndex = visibleTabs.get(visibleTab).serverIndex;
        return serverIndex >= 0 ? serverIndex : visibleTab;
    }

    private void addTab() {
        rememberEditModeForTransition(editMode);
        QShopSoundEffects.playButtonClick();
        QShopNetwork.sendToServer(new AddTabPacket(data.shopId,
                Component.translatable("qshop.tab.default_name", data.tabs.size() + 1).getString()));
    }

    void openTabEdit(int tabIndex) {
        rememberEditModeForTransition(editMode);
        Minecraft.getInstance().setScreen(new TabEditDialog(data, serverTabIndex(tabIndex)));
    }

    /** 打开商店信息编辑(名称/图标) */
    void openShopInfo() {
        rememberEditModeForTransition(editMode);
        Minecraft.getInstance().setScreen(new ShopInfoDialog(data));
    }

    /** 右键菜单：所有内容继承当前 PoseStack 的显式浮层深度。 */
    private Component[] formalMenuLabels(boolean tab){
        return tab?new Component[]{Component.translatable("qshop.gui.edit_short"),Component.translatable("qshop.gui.remove"),
                Component.translatable("qshop.gui.move_up"),Component.translatable("qshop.gui.move_down")}:
            new Component[]{Component.translatable("qshop.gui.remove"),Component.translatable("qshop.gui.copy"),
                Component.translatable("qshop.gui.move_up"),Component.translatable("qshop.gui.move_down")};
    }
    private Component formalMenuTitle(boolean tab){
        return Component.translatable(tab?"qshop.gui.edit_short":"qshop.gui.trade_item");
    }
    private boolean openFormalMenu(boolean tab,int x,int y){
        if(!editMode||!view.editingAllowed())return false;
        int t=tab?tabMenuIndex:activeTab;
        if(t<0||t>=visibleTabs.size())return false;
        var current=visibleTabs.get(t);
        if(current.uuid==null||current.uuid.isBlank())return false;
        if(!tab&&(menuIndex<0||menuIndex>=data.entries.size()||data.entries.get(menuIndex).uuid==null||data.entries.get(menuIndex).uuid.isBlank()))return false;
        double scale=QShopScreenInput.renderScale();
        int minW=ShopUi.textWidth(formalMenuTitle(tab),"heading",scale)+ShopUi.space(28,scale,4);
        for(Component label:formalMenuLabels(tab))minW=Math.max(minW,ShopUi.textWidth(label,"body",scale)+2*workspace().gap());
        var safe=ShopSurfaceLayout.Clip.box(workspace().x(),workspace().y(),workspace().width(),workspace().height());
        var fit=ShopSurfaceLayout.ActionList.parse(ShopUi.modalListFit(safe.x0(),safe.y0(),safe.x1()-safe.x0(),safe.y1()-safe.y0(),x,y,4,minW,scale));
        if(fit==null)return false;
        formalMenu=fit;formalMenuOffset=0;formalMenuFocus=-1;formalMenuDragging=false;
        formalMenuTab=current.uuid;formalMenuServerTab=serverTabIndex(t);
        formalMenuEntry=tab?"":data.entries.get(menuIndex).uuid;formalMenuServerEntry=tab?-1:serverIndex(menuIndex);
        return true;
    }
    private boolean formalMenuValid(boolean tab){
        if(formalMenu==null||!ShopSurface.active()||!editMode||!view.editingAllowed())return false;
        int t=tab?tabMenuIndex:activeTab;
        if(t<0||t>=visibleTabs.size()||!formalMenuTab.equals(visibleTabs.get(t).uuid)||formalMenuServerTab!=serverTabIndex(t))return false;
        return tab||menuIndex>=0&&menuIndex<data.entries.size()&&formalMenuEntry.equals(data.entries.get(menuIndex).uuid)&&formalMenuServerEntry==serverIndex(menuIndex);
    }
    private boolean formalMenuEnabled(boolean tab,int i){
        if(!formalMenuValid(tab)||i<0||i>3)return false;
        int source=tab?serverTabIndex(tabMenuIndex):serverIndex(menuIndex);
        if(i==2)return source>0;
        if(i==3)return tab?source+1<data.tabs.size():source+1<visibleTabs.get(activeTab).entries.size();
        return true;
    }
    private void closeFormalMenu(){
        formalMenu=null;formalMenuOffset=0;formalMenuFocus=-1;formalMenuDragging=false;formalMenuTab="";formalMenuEntry="";formalMenuServerTab=-1;formalMenuServerEntry=-1;
    }
    private void renderFormalMenu(GuiGraphics g,int mx,int my,boolean tab){
        if(!formalMenuValid(tab)){if(tab)closeTabMenu();else closeMenu();return;}
        var plan=formalMenu;var frame=plan.frame();var box=plan.title();double local=QShopScreenInput.renderScale();
        int[] metrics=ShopUi.formalMetrics(local,new int[0],plan.inset());
        ShopSurface.surface(g,"modal",frame.x0(),frame.y0(),frame.x1()-frame.x0(),frame.y1()-frame.y0(),0);
        if(metrics!=null&&metrics.length==3)ShopSurface.paintAdminMasthead(g,font,formalMenuTitle(tab),box,new int[0],plan.inset(),metrics[1]);
        Component[] labels=formalMenuLabels(tab);
        for(int i=0;i<plan.visible();i++){
            int action=formalMenuOffset+i;if(action>=labels.length)break;var r=plan.row(i);
            boolean enabled=formalMenuEnabled(tab,action),hover=ShopSurfaceLayout.contains(r,mx,my);
            int state=ShopSurface.state(hover&&enabled,action==formalMenuFocus,!enabled)|(i%2==1?ShopUi.ROW_ALTERNATE:0);
            ShopSurface.surface(g,"listRow",r.x0(),r.y0(),r.x1()-r.x0(),r.y1()-r.y0(),state);
            int textGap=workspace().gap();
            ShopSurface.text(g,labels[action],r.x0()+textGap,r.y0(),Math.max(1,r.x1()-r.x0()-2*textGap),r.y1()-r.y0(),"body",false,ShopSurface.ink(enabled?"text":"muted",0xffffffff));
        }
        if(plan.visible()<4)drawSharedScroll(g,plan.rail(),plan.visible(),4,formalMenuOffset,false,formalMenuDragging);
    }
    private void runFormalMenuAction(boolean tab,int i){
        if(!formalMenuEnabled(tab,i)){if(!formalMenuValid(tab)){if(tab)closeTabMenu();else closeMenu();}return;}
        QShopSoundEffects.playButtonClick();if(tab){tabMenuAction(i);closeTabMenu();}else {menuAction(i);closeMenu();}
    }
    private boolean formalMenuClick(double mx,double my,int button,boolean tab){
        if(formalMenu==null)return false;
        if(!formalMenuValid(tab)){if(tab)closeTabMenu();else closeMenu();return true;}
        if(button==0){
            if(formalMenu.visible()<4&&ShopSurfaceLayout.contains(formalMenu.rail(),mx,my)){
                formalMenuDragging=true;formalMenuFocus=-1;formalMenuOffset=sharedScrollOffset(formalMenu.rail(),formalMenu.visible(),4,formalMenuOffset,my,false);return true;
            }
            int action=formalMenu.indexAt(mx,my,formalMenuOffset);if(action>=0){runFormalMenuAction(tab,action);return true;}
        }
        if(!ShopSurfaceLayout.contains(formalMenu.frame(),mx,my)){if(tab)closeTabMenu();else closeMenu();}
        return true;
    }
    private void formalMenuStep(int delta,boolean keyboard){
        int[] cursor=ShopUi.modalListCursor(formalMenuOffset,formalMenuFocus,delta,4,formalMenu.visible(),keyboard);
        if(cursor!=null&&cursor.length==2){formalMenuOffset=cursor[0];formalMenuFocus=cursor[1];}
    }
    private void renderMenu(GuiGraphics g, int mouseX, int mouseY) {
        if(formalMenu!=null){renderFormalMenu(g,mouseX,mouseY,false);return;}
        ShopTextures.menuPanel(g, menuX, menuY, MENU_W, MENU_H);
        Component[] labels = {
                Component.translatable("qshop.gui.remove"),
                Component.translatable("qshop.gui.copy"),
                Component.translatable("qshop.gui.move_up"),
                Component.translatable("qshop.gui.move_down")
        };
        for (int i = 0; i < labels.length; i++) {
            int bx = menuX + 4;
            int by = menuY + 4 + i * 18;
            boolean hover = ShopTextures.buttonHit(bx, by, MENU_W - 8, 14, mouseX, mouseY);
            ShopTextures.button(g, bx, by, MENU_W - 8, 14, hover, true);
            if (!ShopSurface.text(g,labels[i],bx+2,by,MENU_W-12,14,"body",true,ShopSurface.ink("text",0xffffffff)))
                g.drawCenteredString(this.font, labels[i], bx + (MENU_W - 8) / 2, by + 3, 0xFFFFFFFF);
        }
        // 在弹出层的 PoseStack 恢复前提交文字和贴图。
        g.flush();
    }

    /** tab 右键菜单:编辑 / 删除 / 上移 / 下移(与条目菜单同款布局) */
    private void renderTabMenu(GuiGraphics g, int mouseX, int mouseY) {
        if(formalMenu!=null){renderFormalMenu(g,mouseX,mouseY,true);return;}
        ShopTextures.menuPanel(g, tabMenuX, tabMenuY, MENU_W, MENU_H);
        Component[] labels = {
                Component.translatable("qshop.gui.edit_short"),
                Component.translatable("qshop.gui.remove"),
                Component.translatable("qshop.gui.move_up"),
                Component.translatable("qshop.gui.move_down")
        };
        for (int i = 0; i < labels.length; i++) {
            int bx = tabMenuX + 4;
            int by = tabMenuY + 4 + i * 18;
            boolean hover = ShopTextures.buttonHit(bx, by, MENU_W - 8, 14, mouseX, mouseY);
            ShopTextures.button(g, bx, by, MENU_W - 8, 14, hover, true);
            if (!ShopSurface.text(g,labels[i],bx+2,by,MENU_W-12,14,"body",true,ShopSurface.ink("text",0xffffffff)))
                g.drawCenteredString(this.font, labels[i], bx + (MENU_W - 8) / 2, by + 3, 0xFFFFFFFF);
        }
        g.flush();
    }

    /** 允许平滑滚动到最后一行完整对齐:最大像素滚动 = max(0, 内容总高度 - 视口高度) */
    private int maxScroll() {
        return EntryGridLayout.maxScroll(totalGridRows,rows,stepY,cellH+(ShopSurface.active()?0:11),gridViewportHeight());
    }

    private void drawCell(GuiGraphics g, PlacedCell pc, int x, int y, boolean hover, int mouseX, int mouseY, boolean noCount) {
        ClientShopEntry e = data.entries.get(pc.entryIndex);
        if(ShopSurface.active()){drawWorkspaceCell(g,pc,e,x,y,hover,mouseX,mouseY,noCount);return;}
        int slotH = cellH;
        int slotW = cellSlotWidth(pc.colSpan);
        int totalW = cellTotalWidth(pc.colSpan);
        ShopTextures.slot(g, x, y, slotW, slotH, hover, editMode, !editMode && !e.requirementsMet);

        if (pc.colSpan >= 2) {
            drawWideCellInterior(g, pc.entryIndex, e, x, y, slotW, slotH, noCount);
        } else {
            ItemStack icon = cellIcon(e);
            if (!icon.isEmpty()) {
                int ix = x + (slotW - 16) / 2;
                int iy = y + (slotH - 16) / 2;
                g.renderItem(icon, ix, iy);
                if (!noCount) {
                    g.renderItemDecorations(this.font, icon, ix, iy);
                    recordCellHit(new CellItemHit(pc.entryIndex, ix, iy, 16, 16, icon));
                }
            } else if (!e.payCurrencies.isEmpty() && !e.rewardCurrencies.isEmpty()) {
                drawExchangeSymbol(g, x + (slotW - 16) / 2, y + (slotH - 16) / 2);
            }
        }
        // 购买/出售角标(左上角,始终按当前双边交易内容实时推导)
        ShopTextures.typeIcon(g, x + 1, y + 1, e.effectiveType());

        // 价格/数量条(槽下方,随 colSpan 自动横向拉伸)
        int barY = y + slotH + 1;
        int drawY = barY + 2;
        int barW = totalW - 2;
        int barX = x + 1;
        ShopTextures.priceBar(g, barX, barY, barW);
        drawCellPriceBar(g, e, pc.colSpan, barX, barY, drawY, barW);

        if (editMode) {
            // 删除按钮 8x8(比槽右缘缩进 2px)
            int tx = x + totalW - 12;
            int ty = y + 2;
            boolean trashHover = hover && mouseX >= tx && mouseX <= tx + 8 && mouseY >= ty && mouseY <= ty + 8;
            ShopTextures.trashIcon(g, tx, ty, trashHover);
        }
    }

    private Component selectedDescription(){
        if(tradeIndex<0||tradeIndex>=data.entries.size())return Component.empty();
        String source=data.entries.get(tradeIndex).description;
        return source==null||source.isBlank()?Component.empty():QText.name(source,null,source);
    }
    private int descriptionLineH(){return Math.max(7,ShopUi.metric("lineHeight",10,QShopScreenInput.renderScale()));}
    private static ShopSurfaceLayout.Clip fromRect(int[] r){
        return r==null||r.length!=4?ShopSurfaceLayout.Clip.box(0,0,0,0):ShopSurfaceLayout.Clip.box(r[0],r[1],r[2],r[3]);
    }
    private int descriptionHeight(){var r=descriptionRect();return r.y1()-r.y0();}
    private ShopSurfaceLayout.Clip descriptionRect(){
        if(selectedDescription().getString().isBlank())return ShopSurfaceLayout.Clip.box(0,0,0,0);
        return fromRect(ShopUi.inspectorDescription(workspace().receipt(),descriptionLineH(),actualDescriptionLines().size()));
    }
    private void drawSharedScroll(GuiGraphics g,ShopSurfaceLayout.Clip lane,int visible,int total,int offset,boolean horizontal,boolean dragging){
        int w=lane.x1()-lane.x0(),h=lane.y1()-lane.y0();
        int[] knob=ShopUi.scrollThumb(lane.x0(),lane.y0(),w,h,visible,total,offset,QShopScreenInput.renderScale(),horizontal);
        if(knob==null||knob.length!=4)return;
        ShopSurface.surface(g,horizontal?"track_h":"track",lane.x0(),lane.y0(),w,h,0);
        ShopSurface.surface(g,horizontal?"thumb_h":"thumb",knob[0],knob[1],knob[2],knob[3],dragging?ShopUi.PRESSED:0);
    }
    private int sharedScrollOffset(ShopSurfaceLayout.Clip lane,int visible,int total,int offset,double coordinate,boolean horizontal){
        int w=lane.x1()-lane.x0(),h=lane.y1()-lane.y0();
        var thumb=ShopUi.scrollThumb(lane.x0(),lane.y0(),w,h,visible,total,offset,QShopScreenInput.renderScale(),horizontal);
        if(thumb==null||thumb.length!=4)return offset;
        return ShopUi.scrollOffset(lane.x0(),lane.y0(),w,h,visible,total,offset,coordinate,thumb[horizontal?2:3]/2.0,QShopScreenInput.renderScale(),horizontal);
    }
    private java.util.List<net.minecraft.util.FormattedCharSequence> actualDescriptionLines(){
        int width=Math.max(1,workspace().detailInnerW());
        int cap=Math.max(1,ShopUi.metric("description",8,QShopScreenInput.renderScale()));
        Component text=selectedDescription();
        if(!text.equals(cachedDescription)||width!=descriptionLineWidth||cap!=descriptionLineCap){
            cachedDescription=text;descriptionLineWidth=width;descriptionLineCap=cap;
            var measured=ShopUi.wrap(text,width,"description",QShopScreenInput.renderScale());
            descriptionLines=measured==null||measured.isEmpty()&&!text.getString().isEmpty()?font.split(text,width):measured;
        }
        return descriptionLines;
    }
    private int descriptionMaxScroll(){
        var rect=descriptionRect();
        return Math.max(0,actualDescriptionLines().size()*descriptionLineH()-(rect.y1()-rect.y0()));
    }
    private void drawTradeDescription(GuiGraphics g,ShopViewport.Occlusion mask,int mx,int my){
        var rect=descriptionRect();if(rect.empty())return;
        var lines=actualDescriptionLines();int lineH=descriptionLineH(),max=descriptionMaxScroll();
        descriptionScroll=Mth.clamp(descriptionScroll,0,max);
        var view=rect;
        drawBehind(g,mask,view,true,()->{
            for(int i=0;i<lines.size();i++){
                int yy=view.y0()+i*lineH-descriptionScroll;
                if(yy+lineH<=view.y0()||yy>=view.y1())continue;
                var line=lines.get(i);
                if(!ShopUi.wrappedLine(g,line,view.x0(),yy,view.x1()-view.x0(),lineH,"description",ShopSurface.ink("description",0xffcccccc),ShopSurface.localScale(g)))
                    g.drawString(font,line,view.x0(),yy,0xffcccccc);
            }
        });
        if(max>0){
            int h=rect.y1()-rect.y0();var lane=descriptionScrollLane(rect);
            drawBehind(g,mask,lane,false,()->drawSharedScroll(g,lane,h,h+max,descriptionScroll,false,detailScrollDrag==2));
        }
    }
    private ShopSurfaceLayout.Clip detailSide(boolean pay){return fromRect(ShopUi.inspectorAssetViewport(workspace().receipt(),pay,descriptionHeight()));}
    private int detailLineCount(ClientShopEntry e,boolean pay){
        int count=pay?e.payItems.size()+mergedCurrencyRows(e.payCurrencies).size():e.rewardItems.size()+mergedCurrencyRows(e.rewardCurrencies).size()+(e.commands.isEmpty()?0:1);
        return Math.max(1,count);
    }
    private ShopSurfaceLayout.Clip descriptionScrollLane(ShopSurfaceLayout.Clip r){
        return fromRect(ShopUi.inspectorDescriptionScrollLane(workspace().receipt(),descriptionLineH(),actualDescriptionLines().size()));
    }
    private boolean startDetailScroll(double mx,double my){
        if(!selectionValid()||tradeHistoryVisible)return false;
        var desc=descriptionRect();
        if(!desc.empty()&&descriptionMaxScroll()>0&&ShopSurfaceLayout.contains(descriptionScrollLane(desc),mx,my)){
            detailScrollDrag=2;updateDetailScroll(my);return true;
        }
        for(boolean pay:new boolean[]{true,false}){
            var side=detailSide(pay);
            int max=Math.max(0,detailLineCount(data.entries.get(tradeIndex),pay)*detailLineH()-(side.y1()-side.y0()));
            if(max>0&&ShopSurfaceLayout.contains(assetScrollLane(pay),mx,my)){
                detailScrollDrag=pay?0:1;updateDetailScroll(my);return true;
            }
        }
        return false;
    }
    private void updateDetailScroll(double my){
        if(detailScrollDrag<0||!selectionValid())return;
        if(detailScrollDrag==2){
            var d=descriptionRect();int h=d.y1()-d.y0(),max=descriptionMaxScroll();
            descriptionScroll=sharedScrollOffset(descriptionScrollLane(d),h,h+max,descriptionScroll,my,false);
            return;
        }
        boolean pay=detailScrollDrag==0;var side=detailSide(pay);int h=side.y1()-side.y0();
        int max=Math.max(0,detailLineCount(data.entries.get(tradeIndex),pay)*detailLineH()-h);
        int value=sharedScrollOffset(assetScrollLane(pay),h,h+max,pay?detailPayScroll:detailReceiveScroll,my,false);
        if(pay)detailPayScroll=value;else detailReceiveScroll=value;
    }

    private boolean scrollWorkspaceAssets(double mouseX,double mouseY,double delta){
        if(!selectionValid())return false;
        if(ShopSurfaceLayout.contains(descriptionRect(),mouseX,mouseY)){
            descriptionScroll=Mth.clamp(descriptionScroll-scrollDeltaPixels(delta,descriptionLineH()),0,descriptionMaxScroll());return true;
        }
        for(boolean pay:new boolean[]{true,false}){
            var side=detailSide(pay);
            if(ShopSurfaceLayout.contains(side,mouseX,mouseY)){
                int max=Math.max(0,detailLineCount(data.entries.get(tradeIndex),pay)*detailLineH()-(side.y1()-side.y0()));
                int scroll=pay?detailPayScroll:detailReceiveScroll;
                scroll=Mth.clamp(scroll-scrollDeltaPixels(delta,detailLineH()),0,max);
                if(pay)detailPayScroll=scroll;else detailReceiveScroll=scroll;
                return true;
            }
        }
        return false;
    }

    private ShopSurfaceLayout.Clip assetScrollLane(boolean pay){
        return fromRect(ShopUi.inspectorAssetScrollLane(workspace().receipt(),pay,descriptionHeight()));
    }
    private void renderWorkspaceTradeSides(GuiGraphics g,ShopViewport.Occlusion mask,ClientShopEntry e,int mouseX,int mouseY){
        if(!e.dynamicQuoteReady&&!readonlyRequesterPicker())return;
        for(boolean pay:new boolean[]{true,false}){
            var side=detailSide(pay);int width=side.x1()-side.x0();
            int raw=pay?detailPayScroll:detailReceiveScroll;
            int max=Math.max(0,detailLineCount(e,pay)*detailLineH()-(side.y1()-side.y0()));
            int scroll=Mth.clamp(raw,0,max);
            if(pay)detailPayScroll=scroll;else detailReceiveScroll=scroll;
            Component label=Component.translatable(pay?"qshop.gui.pay_section":"qshop.gui.receive_section");
            drawBehind(g,mask,ShopSurfaceLayout.Clip.box(side.x0(),side.y0()-workspace().gap()-workspace().assetHeaderH(),width,workspace().assetHeaderH()),false,()->{
                ShopSurface.surface(g,pay?"icon:TRADE_PAY":"icon:TRADE_RECEIVE",side.x0(),side.y0()-workspace().gap()-12,11,11,0);
                ShopSurface.text(g,label,side.x0()+15,side.y0()-workspace().gap()-workspace().assetHeaderH(),width-15,workspace().assetHeaderH(),"heading",false,ShopSurface.ink("text",0xffffffff));
            });
            drawBehind(g,mask,side,true,()->drawWorkspaceAssetRows(g,e,pay,side,scroll,mask==null,mouseX,mouseY));
            if(max>0){
                int h=side.y1()-side.y0();var lane=assetScrollLane(pay);
                drawBehind(g,mask,lane,false,()->drawSharedScroll(g,lane,h,h+max,scroll,false,detailScrollDrag==(pay?0:1)));
            }
        }
        var a=detailSide(true);
        int divider=a.x1()+workspace().scrollHit()+Math.max(1,(workspace().assetGap()-workspace().scrollHit())/2);
        drawBehind(g,mask,ShopSurfaceLayout.Clip.box(divider,a.y0()-workspace().assetHeaderH()-workspace().gap(),1,a.y1()-a.y0()+workspace().assetHeaderH()+workspace().gap()),false,
                ()->ShopSurface.surface(g,"divider_v",divider,a.y0()-workspace().assetHeaderH()-workspace().gap(),1,a.y1()-a.y0()+workspace().assetHeaderH()+workspace().gap(),0));
    }
    private void drawWorkspaceAssetRows(GuiGraphics g,ClientShopEntry e,boolean pay,ShopSurfaceLayout.Clip view,int scroll,
                                        boolean allowHover,int mouseX,int mouseY){
        List<ItemStack> items=pay?e.payItems:e.rewardItems;
        List<CurrencyAmount> currencies=mergedCurrencyRows(pay?e.payCurrencies:e.rewardCurrencies);
        int count=detailLineCount(e,pay),units=currentTradeUnits();
        int x=view.x0(),width=view.x1()-x;
        for(int i=0;i<count;i++){
            int y=view.y0()+i*detailLineH()-scroll;
            int body=workspace().bodyCap(),lineH=Math.max(body,(detailLineH()-workspace().gap())/2),line1=y+(detailLineH()-2*lineH-workspace().gap())/2,line2=line1+lineH+workspace().gap();
            if(y+detailLineH()<=view.y0()||y>=view.y1())continue;
            boolean hot=allowHover&&mouseX>=x&&mouseX<view.x1()&&mouseY>=Math.max(y,view.y0())&&mouseY<Math.min(y+detailLineH(),view.y1());
            if(i<items.size()){
                ItemStack stack=items.get(i);
                if(stack.isEmpty())continue;
                g.renderItem(stack,x+1,y+(detailLineH()-16)/2);
                Component name=stack.getHoverName();
                if(!ShopSurface.plain(g,name,x+21,line1,width-23,lineH,"body",false,ShopSurface.ink("text",0xffffffff)))
                    g.drawString(font,QText.clip(name,font,width-23),x+21,y+1,0xffffffff);
                long total=(long)stack.getCount()*units;
                Component countText=readonlyRequesterPicker()?Component.literal("× "+stack.getCount()):Component.literal(stack.getCount()+" × "+units+" = "+total);
                ShopSurface.text(g,countText,x+21,line2,width-23,lineH,"body",false,ShopSurface.ink("muted",0xffcccccc));
                if(hot)popupIconHits.add(new PopupIconHit(x,Math.max(y,view.y0()),width,Math.min(y+detailLineH(),view.y1())-Math.max(y,view.y0()),stack));
            }else if(i<items.size()+currencies.size()){
                CurrencyAmount ca=currencies.get(i-items.size());
                Component per=formatCurrencyList(e,List.of(ca),pay,false,0,1);
                Component total=units>0?formatCurrencyList(e,List.of(ca),pay,false,0,units):Component.literal("—");
                if(!ShopSurface.plain(g,per,x+2,line1,width-4,lineH,"body",false,ShopSurface.ink("text",0xffffffff)))
                    g.drawString(font,QText.clip(per,font,width-4),x+2,y+1,0xffffffff);
                Component totalText=readonlyRequesterPicker()?Component.translatable("qshop.requester.picker.per_offer"):Component.literal("×"+units+" = ").append(total);
                if(!ShopSurface.plain(g,totalText,x+2,line2,width-4,lineH,"body",false,ShopSurface.ink("muted",0xffcccccc)))
                    g.drawString(font,QText.clip(totalText,font,width-4),x+2,y+13,0xffffffff);
                if(hot)detailHoverTooltip=List.of(Component.translatable("qshop.gui.unit_price").append(": ").append(per),totalText);
            }else if(!pay&&!e.commands.isEmpty()){
                ShopSurface.surface(g,"icon:COMMAND",x+1,y+(detailLineH()-16)/2,16,16,0);
                Component cmds=Component.translatable("qshop.gui.tip_cmds").append(": "+e.commands.size());
                ShopSurface.text(g,cmds,x+21,line1,width-23,lineH,"body",false,ShopSurface.ink("text",0xffffffff));
                ShopSurface.text(g,Component.translatable("qshop.gui.units").append(": "+units),x+21,line2,width-23,lineH,"body",false,ShopSurface.ink("muted",0xffcccccc));
            }else ShopSurface.text(g,pay?Component.translatable("qshop.gui.free"):Component.literal("—"),
                    x+1,y+1,width-2,18,"body",false,ShopSurface.ink("muted",0xffcccccc));
        }
    }

    /** Real item and metadata, inline semantic action and unambiguous price direction. */
    private void drawWorkspaceCell(GuiGraphics g,PlacedCell pc,ClientShopEntry e,int x,int y,
                                   boolean hover,int mouseX,int mouseY,boolean noCount){
        int w=cellTotalWidth(pc.colSpan),h=cellH,center=y+h/2;
        boolean selected=tradeIndex==pc.entryIndex&&selectionValid();
        int flags=ShopSurface.state(hover,selected,!editMode&&!e.requirementsMet)|(pc.row%2!=0?ShopUi.ROW_ALTERNATE:0);
        ShopSurface.surface(g,"listRow",x,y,w,h,flags);
        ShopSurface.surface(g,"divider_h",x,y+h-1,w,1,0);
        ItemStack icon=cellIcon(e);
        ShopEntryType type=e.effectiveType();
        Component typeLabel=Component.translatable("qshop.type."+type.name());
        Component name=ShopSurface.authoredName(e.displayName,icon.isEmpty()?typeLabel:icon.getHoverName());
        int itemKinds=e.payItems.size()+e.rewardItems.size();
        if(itemKinds>1)name=name.copy().append(" +"+(itemKinds-1));
        int[] columns=workspaceColumns();
        int[] lines=ShopUi.inspectorRowLines(workspace().receipt(),y);
        if(columns==null||columns.length<16||lines==null||lines.length!=4)return;
        int ix=columns[0],iy=y+columns[1];
        if(!icon.isEmpty()){
            g.renderItem(icon,ix,iy);
            if(!noCount){g.renderItemDecorations(font,icon,ix,iy);recordCellHit(new CellItemHit(pc.entryIndex,ix,iy,16,16,icon));}
        }else ShopSurface.surface(g,"icon:TRADE_EXCHANGE",ix,iy,16,16,0);
        String glyph=switch(type){case BUY->"TRADE_RECEIVE";case SELL->"TRADE_PAY";case BARTER->"TRADE_EXCHANGE";case COMMAND->"COMMAND";};
        int labelX=columns[4],labelW=columns[6],actionX=columns[8],actionW=columns[10],priceX=columns[12],priceW=columns[14];
        if(!ShopSurface.plain(g,name,labelX,lines[0],labelW,lines[1],"body",false,ShopSurface.ink("text",0xffffffff)))
            g.drawString(font,QText.clip(name,font,labelW),labelX,lines[0],0xffffffff);
        ShopSurface.surface(g,"icon:"+glyph,actionX,lines[0]+Math.max(0,(lines[1]-12)/2),12,12,0);
        int labelInset=12+workspace().gap();
        ShopSurface.text(g,typeLabel,actionX+labelInset,lines[0],Math.max(1,actionW-labelInset),lines[1],"body",false,ShopSurface.ink("text",0xffffffff));
        Component limit;
        if(readonlyRequesterPicker())limit=Component.translatable("qshop.requester.picker.leg_count",
                e.payItems.size()+mergedCurrencyRows(e.payCurrencies).size(),e.rewardItems.size()+mergedCurrencyRows(e.rewardCurrencies).size());
        else{
            int cap=ShopViewModel.limitCap(e.globalLimit,e.usedGlobal,e.playerLimit,e.usedPlayer);
            limit=cap==Integer.MAX_VALUE?Component.translatable("qshop.gui.not_limited"):
                Component.translatable("qshop.gui.max_trade_times").append(": "+Math.max(0,cap));
        }
        ShopSurface.text(g,limit,labelX,lines[2],labelW,lines[3],"description",false,ShopSurface.ink("muted",0xffcccccc));
        ShopSurface.text(g,Component.translatable(isPureSell(e)?"qshop.gui.receive_section":"qshop.gui.pay_section"),
                priceX,lines[0],priceW,lines[1],"description",true,ShopSurface.ink("muted",0xffcccccc));
        drawWorkspacePrice(g,e,priceX,lines[2],priceW,lines[3]);
        if(editMode){
            int tx=workspaceTrashX(x,w),ty=y+1,size=12;
            boolean hot=hover&&mouseX>=tx&&mouseX<tx+size&&mouseY>=ty&&mouseY<ty+size;
            ShopSurface.surface(g,"button",tx,ty,size,size,hot?ShopUi.HOVER:0);
            if(!ShopSurface.surface(g,"icon:TRASH",tx+2,ty+2,8,8,hot?ShopUi.HOVER:0))
                ShopSurface.text(g,Component.literal("×"),tx,ty,size,size,"body",true,ShopSurface.ink("text",0xffffffff));
        }
    }
    private void drawWorkspacePrice(GuiGraphics g,ClientShopEntry e,int x,int y,int w,int h){
        Component value;
        if(!e.dynamicQuoteReady&&!readonlyRequesterPicker())value=Component.translatable("qshop.gui.market_sync_short");
        else{
            boolean pay=!isPureSell(e);
            List<ItemStack> items=pay?e.payItems:e.rewardItems;
            List<CurrencyAmount> currencies=pay?e.payCurrencies:e.rewardCurrencies;
            MutableComponent out=Component.empty();
            if(!items.isEmpty()){
                var first=items.get(0);
                out.append(first.getCount()+"× ").append(first.getHoverName());
                if(items.size()>1)out.append(" +"+(items.size()-1));
            }
            if(!currencies.isEmpty()){
                if(!items.isEmpty())out.append(" + ");
                out.append(formatCurrencyList(e,currencies,pay,false,0,1));
            }
            value=items.isEmpty()&&currencies.isEmpty()?Component.translatable("qshop.gui.free"):out;
        }
        if(!ShopSurface.text(g,value,x,y,w,h,"body",true,ShopSurface.ink("text",0xffffffff)))
            g.drawString(font,QText.clip(value,font,w),x,y+2,0xffffffff);
    }
    private int workspaceTrashX(int cellX,int cardW){var c=workspaceColumns();return c!=null&&c.length>=20?c[16]:cellX+cardW-14;}
    private void drawExchangeSymbol(GuiGraphics g,int x,int y){
        if(!ShopSurface.active())ShopTextures.currencyExchangeIcon(g,x,y);
        else ShopSurface.surface(g,"icon:TRADE_EXCHANGE",x,y,16,16,0);
    }
    private void drawTrendSymbol(GuiGraphics g,int x,int y,boolean up,boolean favorable){
        if(!ShopSurface.active())ShopTextures.trendIcon(g,x,y,up,favorable);
        else ShopSurface.text(g,Component.literal(up?"↑":"↓"),x,y,8,8,"body",true,ShopSurface.ink("accent",0xffffa132));
    }

    /** 是否属于纯出售条目(仅玩家提供物品 → 商店提供货币,与 1×1 SELL 保持“上物品、下收购价”一致)。 */
    private static boolean isPureSell(ClientShopEntry e) {
        return !e.payItems.isEmpty() && e.payCurrencies.isEmpty()
                && e.rewardItems.isEmpty() && !e.rewardCurrencies.isEmpty()
                && e.commands.isEmpty();
    }

    /**
     * 2×1 宽格子上方槽位渲染:始终展示玩家能获得的东西(Reward),与下方支付条形成清晰的“上得下付”对应;
     * 纯出售(SELL)条目保持与 1×1 SELL 一致的“上方展示出售物品、下方展示收购货币价”。
     */
    private void drawWideCellInterior(GuiGraphics g, int entryIndex, ClientShopEntry e, int x, int y, int slotW, int slotH, boolean noCount) {
        if (!e.displayItem.isEmpty()) {
            int ix = x + (slotW - 16) / 2;
            int iy = y + (slotH - 16) / 2;
            g.renderItem(e.displayItem, ix, iy);
            if (!noCount) {
                g.renderItemDecorations(this.font, e.displayItem, ix, iy);
                recordCellHit(new CellItemHit(entryIndex, ix, iy, 16, 16, e.displayItem));
            }
            return;
        }
        // 1) 有获得物品:居中大图标展示全部获得物品(若同时还赠送货币,在右侧附带紧凑货币文本)
        if (!e.rewardItems.isEmpty()) {
            if (!e.rewardCurrencies.isEmpty() && e.rewardItems.size() == 1) {
                ItemStack s = e.rewardItems.get(0);
                float sc = 0.6f;
                Component extraCur = QText.clip(
                        Component.literal("+").append(formatCurrencyList(e, e.rewardCurrencies, false, true, 48, 1)),
                        this.font, (int) ((slotW - 24) / sc));
                int curW = Math.round(this.font.width(extraCur) * sc);
                int total = 16 + 3 + curW;
                int startX = x + Math.max(2, (slotW - total) / 2);
                int iy = y + (slotH - 16) / 2;
                g.renderItem(s, startX, iy);
                if (!noCount) {
                    g.renderItemDecorations(this.font, s, startX, iy);
                    recordCellHit(new CellItemHit(entryIndex, startX, iy, 16, 16, s));
                }
                drawScaledString(g, extraCur, startX + 19, y + (slotH - 5) / 2, sc, 0xFFFFFF);
                return;
            }
            drawCenteredWideItems(g, entryIndex, e.rewardItems, x, y, slotW, slotH, noCount);
            return;
        }
        // 2) 无获得物品但有获得货币且非纯 SELL(例如纯货币兑换:付 10A 得 2B,上方显示获得的 2B)
        if (!e.rewardCurrencies.isEmpty() && !isPureSell(e)) {
            float sc = 0.72f;
            int maxW = (int) ((slotW - 8) / sc);
            Component rewC = QText.clip(formatCurrencyList(e, e.rewardCurrencies, false, true, maxW, 1),
                    this.font, maxW);
            int rewW = Math.round(this.font.width(rewC) * sc);
            drawScaledString(g, rewC, x + (slotW - rewW) / 2, y + (slotH - Math.round(8 * sc)) / 2, sc, 0xFFFFFF);
            return;
        }
        // 3) 指令交易:展示命令方块
        if (!e.commands.isEmpty() || e.effectiveType() == ShopEntryType.COMMAND) {
            ItemStack cmdIcon = new ItemStack(net.minecraft.world.item.Items.COMMAND_BLOCK);
            int ix = x + (slotW - 16) / 2;
            int iy = y + (slotH - 16) / 2;
            g.renderItem(cmdIcon, ix, iy);
            return;
        }
        // 4) 纯出售条目(SELL):上方展示玩家出售的物品(与 1×1 SELL 语义一致)
        if (!e.payItems.isEmpty()) {
            drawCenteredWideItems(g, entryIndex, e.payItems, x, y, slotW, slotH, noCount);
            return;
        }
        ItemStack icon = cellIcon(e);
        if (!icon.isEmpty()) {
            int ix = x + (slotW - 16) / 2;
            int iy = y + (slotH - 16) / 2;
            g.renderItem(icon, ix, iy);
            if (!noCount) {
                recordCellHit(new CellItemHit(entryIndex, ix, iy, 16, 16, icon));
            }
        }
    }

    /**
     * 在 2×1 宽槽位中居中展示 1..6+ 件物品:
     * 3 件及以上采用轻微的左右/上下错位叠放(按前向 Z 层递增避免 3D 方块 Z-fighting),可直观展示最多 6 件物品。
     */
    private void drawCenteredWideItems(GuiGraphics g, int entryIndex, List<ItemStack> items, int x, int y,
                                       int slotW, int slotH, boolean noCount) {
        int count = items.size();
        if (count == 1) {
            ItemStack s = items.get(0);
            int ix = x + (slotW - 16) / 2;
            int iy = y + (slotH - 16) / 2;
            g.renderItem(s, ix, iy);
            if (!noCount) {
                g.renderItemDecorations(this.font, s, ix, iy);
                recordCellHit(new CellItemHit(entryIndex, ix, iy, 16, 16, s));
            }
            return;
        }
        if (count == 2 || count == 3) {
            int pitchX = count == 2 ? 20 : 16;
            int totalW = (count - 1) * pitchX + 16;
            int startX = x + (slotW - totalW) / 2;
            int iy = y + (slotH - 16) / 2;
            for (int i = 0; i < count; i++) {
                ItemStack s = items.get(i);
                int ix = startX + i * pitchX;
                g.renderItem(s, ix, iy);
                if (!noCount) {
                    g.renderItemDecorations(this.font, s, ix, iy);
                    recordCellHit(new CellItemHit(entryIndex, ix, iy, 16, 16, s));
                }
            }
            return;
        }
        if (count <= 5) {
            float scale = count == 4 ? 0.85f : 0.80f;
            int iconPx = Math.round(16 * scale);
            int pitchX = count == 4 ? 11 : 9;
            int staggerY = count == 4 ? 3 : 4;
            int totalW = (count - 1) * pitchX + iconPx;
            int startX = x + (slotW - totalW) / 2;
            int baseY = y + (slotH - iconPx) / 2;
            for (int i = 0; i < count; i++) {
                ItemStack s = items.get(i);
                int ix = startX + i * pitchX;
                int iy = baseY + ((i & 1) == 0 ? -staggerY : staggerY);
                float zOff = i * 22f;
                renderScaledItemWithCount(g, s, ix, iy, scale, zOff, noCount);
                if (!noCount) {
                    recordCellHit(new CellItemHit(entryIndex, ix, iy, iconPx, iconPx, s));
                }
            }
            return;
        }
        // 6 件及以上:两排交错砖形排布(上排 3 件 + 下排 3 件,轻微左右/上下覆盖,清晰展示全部 6 件)
        float scale = 0.78f;
        int iconPx = Math.round(16 * scale);
        int rowPitchX = 14;
        int botShiftX = 7;
        int totalW = 2 * rowPitchX + botShiftX + iconPx;
        int startX = x + (slotW - totalW) / 2;
        int yTop = y + 3;
        int yBot = y + Math.max(4, slotH - iconPx - 3);
        int show = Math.min(6, count);
        for (int i = 0; i < show; i++) {
            ItemStack s = items.get(i);
            boolean bottomRow = i >= 3;
            int colIdx = bottomRow ? i - 3 : i;
            int ix = startX + colIdx * rowPitchX + (bottomRow ? botShiftX : 0);
            int iy = bottomRow ? yBot : yTop;
            float zOff = i * 22f;
            renderScaledItemWithCount(g, s, ix, iy, scale, zOff, noCount);
            if (!noCount) {
                recordCellHit(new CellItemHit(entryIndex, ix, iy, iconPx, iconPx, s));
            }
        }
        if (count > 6) {
            String extra = "+" + (count - 6);
            int ew = Math.round(this.font.width(extra) * 0.58f);
            g.pose().pushPose();
            g.pose().translate(x + slotW - ew - 2, y + slotH - 6, 275);
            g.pose().scale(0.58f, 0.58f, 1.0f);
            g.drawString(this.font, extra, 0, 0, 0xFFDD66, true);
            g.pose().popPose();
        }
    }

    private void renderScaledItemWithCount(GuiGraphics g, ItemStack stack, int x, int y,
                                           float scale, float zOffset, boolean noCount) {
        g.pose().pushPose();
        g.pose().translate(x, y, zOffset);
        g.pose().scale(scale, scale, 1.0f);
        g.renderItem(stack, 0, 0);
        g.pose().popPose();
        if (!noCount && stack.getCount() > 1) {
            String cnt = String.valueOf(stack.getCount());
            float cScale = Math.min(0.75f, scale * 0.85f);
            int cw = Math.round(this.font.width(cnt) * cScale);
            int iconPx = Math.round(16 * scale);
            g.pose().pushPose();
            g.pose().translate(x + iconPx - cw + 1, y + iconPx - Math.round(8 * cScale) + 1, zOffset + 161f);
            g.pose().scale(cScale, cScale, 1.0f);
            g.drawString(this.font, cnt, 0, 0, 0xFFFFFF, true);
            g.pose().popPose();
        }
    }

    private void drawScaledString(GuiGraphics g, Component text, int x, int y, float scale, int color) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1.0f);
        g.drawString(this.font, text, 0, 0, color);
        g.pose().popPose();
    }

    /**
     * 下方价格/支付条渲染:
     * - 纯出售(SELL):展示玩家可获得的收购货币(与 1×1 SELL 一致);
     * - 其余全部交易(BUY/BARTER/混合/货币兑换/指令):展示玩家需要提供的物品与/或货币。
     */
    private void drawCellPriceBar(GuiGraphics g, ClientShopEntry e, int colSpan,
                                  int barX, int barY, int drawY, int barW) {
        if (!e.dynamicQuoteReady) {
            drawCenteredClipped(g, Component.translatable("qshop.gui.market_sync_short"), barX + barW / 2, drawY, barW, 0xFFFFD54F);
            return;
        }
        if (isPureSell(e)) {
            drawCurrencyPriceBar(g, e, e.rewardCurrencies, false, barX, barY, drawY, barW);
            return;
        }
        boolean hasPayItems = !e.payItems.isEmpty();
        boolean hasPayCur = !e.payCurrencies.isEmpty();

        // 1) 混合支付(物品 + 货币):左侧首件物品小图标 + "+" + 货币文本
        if (hasPayItems && hasPayCur) {
            ItemStack first = e.payItems.get(0);
            String cnt = first.getCount() + "×";
            String moreItems = e.payItems.size() > 1 ? "+" + (e.payItems.size() - 1) : "";
            int cntW = (int) Math.ceil(this.font.width(cnt) * 0.6f);
            int moreW = moreItems.isEmpty() ? 0 : (int) Math.ceil(this.font.width(moreItems) * 0.55f) + 1;
            int itemBlockW = cntW + 1 + 8 + moreW;
            int trendDir = dynamicTrendDirection(e, true);
            int trendW = trendDir != 0 ? 8 : 0;
            float priceScale = DEFAULT_PRICE_SCALE;
            int plusW = (int) Math.ceil(this.font.width("+") * priceScale) + 2;
            int curBudgetPx = Math.max(8, barW - 2 - itemBlockW - plusW - trendW);
            Component curComp = QText.clip(
                    formatCurrencyList(e, e.payCurrencies, true, true, (int) (curBudgetPx / priceScale), 1),
                    this.font, (int) (curBudgetPx / priceScale));
            int curW = (int) Math.ceil(this.font.width(curComp) * priceScale);
            int totalW = itemBlockW + plusW + trendW + curW;
            int cursor = barX + Math.max(1, (barW - totalW) / 2);

            drawScaledString(g, Component.literal(cnt), cursor, drawY, 0.6f, 0xFFFFFF);
            g.pose().pushPose();
            g.pose().translate(cursor + cntW + 1, drawY - 1, 0);
            g.pose().scale(0.5f, 0.5f, 1.0f);
            g.renderItem(first, 0, 0);
            g.pose().popPose();
            cursor += cntW + 1 + 8;
            if (!moreItems.isEmpty()) {
                drawScaledString(g, Component.literal(moreItems), cursor + 1, drawY, 0.55f, 0xFFDD66);
                cursor += moreW;
            }
            drawScaledString(g, Component.literal("+"), cursor + 1, drawY, priceScale, 0xFFCC44);
            cursor += plusW;
            if (trendDir != 0) {
                drawTrendSymbol(g, cursor, barY + 1, trendDir > 0, trendDir < 0);
                cursor += trendW;
            }
            drawScaledString(g, curComp, cursor, drawY, priceScale, 0xFFFFFF);
            return;
        }
        // 2) 纯货币支付(含多货币如 "2A + 2B" 与货币兑换支付侧)
        if (hasPayCur) {
            drawCurrencyPriceBar(g, e, e.payCurrencies, true, barX, barY, drawY, barW);
            return;
        }
        // 3) 纯物品支付(BARTER / 物品+指令:宽格横向排布最多 3 件付出物品,超量显示 +N)
        if (hasPayItems) {
            drawPayItemsBar(g, e.payItems, colSpan >= 2 ? 3 : 1, barX, drawY, barW);
            return;
        }
        // 4) 无任何付出 -> 免费
        float priceScale = DEFAULT_PRICE_SCALE;
        int priceWidth = (int) (barW / priceScale);
        Component free = QText.clip(Component.translatable("qshop.gui.free"), this.font, priceWidth);
        int textW = (int) (this.font.width(free) * priceScale);
        drawScaledString(g, free, barX + (barW - textW) / 2, drawY, priceScale, 0x77FF88);
    }

    private void drawCurrencyPriceBar(GuiGraphics g, ClientShopEntry e, List<CurrencyAmount> list,
                                      boolean isPaySide, int barX, int barY, int drawY, int barW) {
        float priceScale = DEFAULT_PRICE_SCALE;
        if (list.size() == 1) {
            float hookScale = CurrencyDisplays.compactScale(list.get(0).currencyId());
            if (hookScale > 0f) {
                priceScale = hookScale;
            }
        }
        int trendDir = dynamicTrendDirection(e, isPaySide);
        int trendW = trendDir != 0 ? 8 : 0;
        int availBarW = Math.max(8, barW - trendW);
        int priceWidth = (int) (availBarW / priceScale);
        Component raw = formatCurrencyList(e, list, isPaySide, true, Math.max(8, priceWidth - 2), 1);
        Component text = QText.clip(raw, this.font, priceWidth);
        int textW = (int) (this.font.width(text) * priceScale);
        int startX = barX + Math.max(1, (barW - (trendW + textW)) / 2);
        if (trendDir != 0) {
            boolean up = trendDir > 0;
            boolean favorable = isPaySide ? !up : up;
            drawTrendSymbol(g, startX, barY + 1, up, favorable);
            startX += trendW;
        }
        drawScaledString(g, text, startX, drawY, priceScale, 0xFFFFFF);
    }

    /** 在价格条上横向展示多件玩家需要提供的物品(如 3×[绿宝石] 1×[花岗岩]),超宽时自动折叠为 +N。 */
    private void drawPayItemsBar(GuiGraphics g, List<ItemStack> items, int maxShow, int barX, int drawY, int barW) {
        int limit = Math.min(maxShow, items.size());
        int gap = 3;
        int[] cntWidths = new int[limit];
        int[] blockWidths = new int[limit];
        for (int i = 0; i < limit; i++) {
            cntWidths[i] = (int) Math.ceil(this.font.width(items.get(i).getCount() + "×") * 0.6f);
            blockWidths[i] = cntWidths[i] + 1 + 8;
        }
        int show = 1;
        int used = blockWidths[0];
        for (int i = 1; i < limit; i++) {
            int remAfter = items.size() - (i + 1);
            int moreW = remAfter > 0 ? (int) Math.ceil(this.font.width("+" + remAfter) * 0.55f) + 2 : 0;
            if (used + gap + blockWidths[i] + moreW <= barW - 2) {
                used += gap + blockWidths[i];
                show = i + 1;
            } else {
                break;
            }
        }
        int remaining = items.size() - show;
        String more = remaining > 0 ? "+" + remaining : "";
        int moreW = more.isEmpty() ? 0 : (int) Math.ceil(this.font.width(more) * 0.55f) + 2;
        int totalW = used + moreW;
        int cursor = barX + Math.max(1, (barW - totalW) / 2);
        for (int i = 0; i < show; i++) {
            ItemStack gs = items.get(i);
            String count = gs.getCount() + "×";
            drawScaledString(g, Component.literal(count), cursor, drawY, 0.6f, 0xFFFFFF);
            g.pose().pushPose();
            g.pose().translate(cursor + cntWidths[i] + 1, drawY - 1, 0);
            g.pose().scale(0.5f, 0.5f, 1.0f);
            g.renderItem(gs, 0, 0);
            g.pose().popPose();
            cursor += blockWidths[i] + gap;
        }
        if (!more.isEmpty()) {
            drawScaledString(g, Component.literal(more), cursor - gap + 2, drawY, 0.55f, 0xFFDD66);
        }
    }

    /** 动态价格方向: +1 涨价 / -1 降价 / 0 无变化或未启用 */
    private int dynamicTrendDirection(ClientShopEntry e, boolean isPaySide) {
        if (e.quotedPricing() == null || !e.quotedPricing().isActive()) return 0;
        var rule = e.pricingRule();
        if (!rule.valid() || rule.paySide() != isPaySide) {
            return 0;
        }
        return ShopViewModel.trend(e.quotedPricing(), rule.sign(e.quotedPricing()), e.dynamicVolume,
                e.dynamicMarketMultiplier);
    }

    private double dynamicAmount(ClientShopEntry e, CurrencyAmount ca, boolean isPaySide, int units) {
        Currency cur = findCurrency(ca.currencyId());
        int dec = cur == null ? (QShopCommonConfig.enableDecimalCurrency() ? CurrencyMath.MAX_DECIMALS : 0) : cur.decimals;
        var rule = e.quotedPricing() != null && e.quotedPricing().isActive() ? e.pricingRule() : null;
        boolean floating = rule != null && rule.matches(isPaySide, ca.currencyId());
        return ShopViewModel.amount(ca.amount(), dec, units, floating, e.quotedPricing(),
                floating ? rule.sign(e.quotedPricing()) : 0, e.dynamicVolume, e.dynamicMarketMultiplier);
    }

    private Component dynamicMultiplierBadge(ClientShopEntry e) {
        if (e.quotedPricing() == null || !e.quotedPricing().isActive() || !e.pricingRule().valid()) {
            return null;
        }
        int sign = e.pricingRule().sign(e.quotedPricing());
        double mult = DynamicPricingMath.unitMultiplier(e.quotedPricing(), sign, e.dynamicVolume, e.dynamicMarketMultiplier);
        String pct = CurrencyMath.formatNumber(mult * 100.0D, 1) + "%";
        if (Math.abs(mult - 1.0D) <= 0.0005D) {
            return Component.literal(" (" + pct + ")").withStyle(s -> s.withColor(0xCCCCCC));
        }
        boolean up = mult > 1.0D;
        int color = up ? ShopLayoutDebug.chartUpColor() : ShopLayoutDebug.chartDownColor();
        return Component.literal(" " + (up ? "▲" : "▼") + pct).withStyle(s -> s.withColor(color));
    }

    private Component formatSingleCurrency(ClientShopEntry e, CurrencyAmount ca,
                                           boolean isPaySide, boolean compact, int budgetPx, int units) {
        Currency cur = findCurrency(ca.currencyId());
        double amount=readonlyRequesterPicker()?ca.amount():dynamicAmount(e,ca,isPaySide,units);
        return CurrencyDisplays.format(cur, ca.currencyId(), amount, compact, budgetPx,
                currencyName(ca.currencyId()));
    }

    private List<CurrencyAmount> mergedCurrencyRows(List<CurrencyAmount> list) {
        return mergeTradeCurrencies(list).entrySet().stream().map(x -> new CurrencyAmount(x.getKey(), x.getValue())).toList();
    }

    private MutableComponent formatCurrencyList(ClientShopEntry e, List<CurrencyAmount> list,
                                                boolean isPaySide, boolean compact, int budgetPx, int units) {
        MutableComponent out = Component.empty();
        list = mergedCurrencyRows(list);
        int perBudget=readonlyRequesterPicker()&&!compact?0:list.isEmpty()?budgetPx:Math.max(8,budgetPx/list.size());
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) {
                out.append(Component.literal(" + "));
            }
            out.append(formatSingleCurrency(e, list.get(i), isPaySide, compact, perBudget, units));
        }
        return out;
    }

    private void appendDynamicTooltipLines(List<Component> lines, ClientShopEntry e) {
        if (e.quotedPricing() == null || !e.quotedPricing().isActive()) {
            return;
        }
        if (!e.pricingRule().valid()) return;
        int sign = e.pricingRule().sign(e.quotedPricing());
        double mult = DynamicPricingMath.unitMultiplier(e.quotedPricing(), sign, e.dynamicVolume, e.dynamicMarketMultiplier);
        String pct = CurrencyMath.formatNumber(mult * 100.0D, 1) + "%";
        boolean up = mult > 1.0D;
        boolean changed = Math.abs(mult - 1.0D) > 0.0005D;
        int color = !changed ? 0xCCCCCC : (up ? ShopLayoutDebug.chartUpColor() : ShopLayoutDebug.chartDownColor());
        if (e.quotedPricing().isRandomMode()) {
            Component intervalText = Component.translatable("qshop.dynamic.interval." + e.quotedPricing().randomInterval.name());
            lines.add(Component.translatable("qshop.gui.dynamic_tip_random", pct, intervalText)
                    .withStyle(s -> s.withColor(color)));
            return;
        }
        Component scopeText = Component.translatable("qshop.dynamic.scope." + e.quotedPricing().scope.name());
        lines.add(Component.translatable("qshop.gui.dynamic_tip",
                        pct, scopeText, e.dynamicVolume)
                .withStyle(s -> s.withColor(color)));
    }

    /** 由鼠标坐标命中虚拟网格中的格子(兼容 1×1 与 2×1 宽格子及像素平滑滚动) */
    private PlacedCell placedCellAt(double mouseX, double mouseY) {
        int gx = gridX();
        int gy = gridY();
        int viewH = gridViewportHeight();
        if (mouseY < gy || mouseY >= gy + viewH) {
            return null;
        }
        for (PlacedCell pc : placedCells) {
            int cy = Math.round(gy + pc.row * stepY - scrollAnim);
            if (cy + stepY <= gy || cy >= gy + viewH) {
                continue;
            }
            int cx = gx + pc.col * stepX;
            int cw = cellTotalWidth(pc.colSpan);
            if (mouseX >= cx && mouseX < cx + cw && mouseY >= cy && mouseY < cy + (ShopSurface.active()?cellH:stepY)) {
                return pc;
            }
        }
        return null;
    }

    /** 由鼠标坐标计算悬浮/点击的条目序号,-1 表示不在网格内 */
    private int indexAt(double mouseX, double mouseY) {
        PlacedCell pc = placedCellAt(mouseX, mouseY);
        return pc == null ? -1 : pc.entryIndex;
    }

    /** 鼠标是否在网格下方的空白区域(面板内):拖到这里 = 移到末尾 */
    private boolean belowGrid(double mouseX, double mouseY) {
        int gx = gridX();
        int gy = gridY();
        int c = (int) Math.floor((mouseX - gx) / stepX);
        if(ShopSurface.active())return c==0&&mouseY>=gy+gridViewportHeight()&&mouseY<workspace().list().y1();
        return c >= 0 && c < cols && mouseY >= gy + gridViewportHeight() && mouseY <= panelY() + panelHeight();
    }

    @Override
    protected boolean mouseClickedContent(double mouseX, double mouseY, int button) {
        if (!readonlyRequesterPicker()&&!overlayPointerCapture && tradeIndex < 0 && menuIndex < 0 && tabMenuIndex < 0
                && button == 0 && ShopLayoutDebug.isEnabled() && ShopLayoutDebug.selected() == ShopLayoutDebug.Widget.GRID
                && mouseX >= gridX() && mouseX < gridX() + cols * stepX
                && mouseY >= gridY() && mouseY < gridY() + gridViewportHeight()
                && !isOverGridScrollbar(mouseX, mouseY)) {
            gridDebugCaptured = true;
            gridDebugDragging = true;
            gridDebugMouseX = mouseX;
            gridDebugMouseY = mouseY;
            pressedIndex = -1;
            dragActive = false;
            return true;
        }
        // 浮层在按下阶段关闭后，同一次鼠标序列仍由浮层消费，不能落到底层条目。
        if (overlayPointerCapture && menuIndex < 0 && tabMenuIndex < 0 && !tradeModal()) {
            return true;
        }
        // 条目右键菜单打开时:只响应菜单按钮(透明度命中检测);菜单内空白不关闭
        if (menuIndex >= 0) {
            overlayPointerCapture = true;
            // 清除可能卡住的拖拽状态(幽灵会盖在菜单上)
            pressedIndex = -1;
            dragActive = false;
            if(formalMenu!=null)return formalMenuClick(mouseX,mouseY,button,false);
            int bx = menuX + 4;
            int by = menuY + 4;
            for (int i = 0; i < 4; i++) {
                int bxx = bx;
                int byy = by + i * 18;
                if (ShopTextures.buttonHit(bxx, byy, MENU_W - 8, 14, mouseX, mouseY)) {
                    QShopSoundEffects.playButtonClick();
                    menuAction(i);
                    closeMenu();
                    return true;
                }
            }
            boolean inside = mouseX >= menuX && mouseX <= menuX + MENU_W
                    && mouseY >= menuY && mouseY <= menuY + MENU_H;
            if (inside) {
                return true; // 菜单面板内空白:保持打开
            }
            closeMenu();
            return true;
        }
        // tab 右键菜单打开时:行为同条目菜单(编辑/删除/上移/下移)
        if (tabMenuIndex >= 0) {
            overlayPointerCapture = true;
            pressedIndex = -1;
            dragActive = false;
            if(formalMenu!=null)return formalMenuClick(mouseX,mouseY,button,true);
            int bx = tabMenuX + 4;
            int by = tabMenuY + 4;
            for (int i = 0; i < 4; i++) {
                int bxx = bx;
                int byy = by + i * 18;
                if (ShopTextures.buttonHit(bxx, byy, MENU_W - 8, 14, mouseX, mouseY)) {
                    QShopSoundEffects.playButtonClick();
                    tabMenuAction(i);
                    closeTabMenu();
                    return true;
                }
            }
            boolean inside = mouseX >= tabMenuX && mouseX <= tabMenuX + MENU_W
                    && mouseY >= tabMenuY && mouseY <= tabMenuY + MENU_H;
            if (inside) {
                return true;
            }
            closeTabMenu();
            return true;
        }
        // 交易悬浮窗打开时:只响应交易窗内的控件;面板内空白不关闭
        if(ShopSurface.active()&&ShopSurfaceLayout.contains(workspace().detailFrame(),mouseX,mouseY)){
            workspaceTradePointer=button==0;
            this.setFocused(null);
            if(searchBox!=null)searchBox.setFocused(false);
            if(tradeUnitsBox!=null)tradeUnitsBox.setFocused(false);
            if(button==0&&tradeIndex>=0){
                if(startDetailScroll(mouseX,mouseY))return true;
                if(tradeUnitsBox!=null&&tradeUnitsBox.visible&&tradeUnitsBox.active&&
                        mouseX>=tradeUnitsBox.getX()&&mouseX<tradeUnitsBox.getX()+tradeUnitsBox.getWidth()&&
                        mouseY>=tradeUnitsBox.getY()&&mouseY<tradeUnitsBox.getY()+tradeUnitsBox.getHeight()){
                    // Native EditBox can report false before focus is established.
                    // The real field owns both Screen focus and its own caret state.
                    tradeUnitsBox.setFocused(true);this.setFocused(tradeUnitsBox);
                    tradeUnitsBox.mouseClicked(mouseX,mouseY,button);
                    return true;
                }
                for(var widget:List.copyOf(tradeWidgets))
                    if(widget!=tradeUnitsBox&&widget.visible&&widget.active&&widget.mouseClicked(mouseX,mouseY,button)){
                        if(widget==tradeUnitsBox)tradeUnitsBox.setFocused(true);
                        break;
                    }
            }
            return true;
        }
        if(ShopSurface.active()&&tradeUnitsBox!=null){
            if(getFocused()==tradeUnitsBox)setFocused(null);
            tradeUnitsBox.setFocused(false);
        }
        if (tradeModal()) {
            overlayPointerCapture = true;
            pressedIndex = -1;
            dragActive = false;
            int px = tradePanelX();
            int py = tradePanelY();
            int pw = tradePanelW();
            int ph = tradePanelH();
            boolean insideTrade = mouseX >= px && mouseX <= px + pw && mouseY >= py && mouseY <= py + ph;
            boolean insideChart = hasTradePriceChart()
                    && mouseX >= tradeChartX() && mouseX <= tradeChartX() + CHART_W
                    && mouseY >= tradeChartY() && mouseY <= tradeChartY() + ph;
            boolean inside = insideTrade || insideChart;
            // 输入框优先(显式聚焦)
            if (button == 0 && tradeUnitsBox != null
                    && mouseX >= tradeUnitsBox.getX() && mouseX <= tradeUnitsBox.getX() + tradeUnitsBox.getWidth()
                    && mouseY >= tradeUnitsBox.getY() && mouseY <= tradeUnitsBox.getY() + tradeUnitsBox.getHeight()) {
                tradeUnitsBox.setFocused(true);
                tradeUnitsBox.mouseClicked(mouseX, mouseY, button);
                return true;
            }
            if (tradeUnitsBox != null) {
                tradeUnitsBox.setFocused(false);
            }
            for (var w : tradeWidgets) {
                if (w != tradeUnitsBox && w.mouseClicked(mouseX, mouseY, button)) {
                    return true;
                }
            }
            if (inside) {
                return true; // 交易窗面板内空白:保持打开
            }
            closeTrade();
            return true;
        }
        // 搜索框使用自定义事件分发:先明确切换焦点,避免点击被主界面网格消费。
        if (searchBox != null) {
            if(ShopSurface.active()&&!searchActive&&searchBox.visible&&mouseX>=searchBox.getX()&&mouseX<searchBox.getX()+searchBox.getWidth()
                    &&mouseY>=searchBox.getY()&&mouseY<searchBox.getY()+searchBox.getHeight())return true;
            if(ShopSurface.active()&&button==0&&searchBox.visible&&searchBox.active
                    &&mouseX>=searchBox.getX()&&mouseX<searchBox.getX()+searchBox.getWidth()
                    &&mouseY>=searchBox.getY()&&mouseY<searchBox.getY()+searchBox.getHeight()){
                searchBox.setFocused(true);this.setFocused(searchBox);searchBox.mouseClicked(mouseX,mouseY,button);return true;
            }
            if(ShopSurface.active()&&getFocused()==searchBox)setFocused(null);
            searchBox.setFocused(false);
            if (searchBox.mouseClicked(mouseX, mouseY, button)) {
                searchBox.setFocused(true);
                return true;
            }
        }
        // 子商店滚动条点击/拖动(独立于 tab 栏外框检测,确保 F8 调试移出 tab 栏范围后仍可拖动)
        if (button == 0 && isOverTabScrollbar(mouseX, mouseY)) {
            draggingTabScrollbar = true;
            updateTabScrollFromMouse(ShopSurface.active()?mouseX:mouseY);
            return true;
        }
        // 左侧 tab 栏(左键永远切换子商店;编辑模式右键 = tab 菜单)
        if(ShopSurface.active()){
            if(handleWorkspaceTabClick(mouseX,mouseY,button))return true;
        }else{
            int tabX = tabBarX();
            int tabY = tabBarY();
            if (mouseX >= tabX && mouseX <= tabX + TAB_BAR_W && mouseY >= tabY && mouseY <= tabY + GUI_H) {
                // 编辑模式:左键/右键顶部商店名称/图标区域 = 编辑商店信息(名字/图标/货币)
                // 与子商店不同:子商店左键要切换所以只能右键出菜单;商店标题无切换语义,左键直接编辑
                if (editMode && (button == 0 || button == 1) && mouseY >= tabY + 3 && mouseY < tabY + 38) {
                    openShopInfo();
                    return true;
                }
                int ty0 = tabY + 38;
                int endY = ty0 + TAB_LIST_H;
                int tabBtnW = tabButtonWidth();
                for (int i = 0; i < visibleTabs.size(); i++) {
                    int ty = Math.round(ty0 + i * TAB_PITCH - tabScrollAnim);
                    if (ty + TAB_H <= ty0 || ty >= endY) {
                        continue;
                    }
                    if (mouseX >= tabX + 3 && mouseX <= tabX + 3 + tabBtnW
                            && mouseY >= Math.max(ty, ty0) && mouseY <= Math.min(ty + TAB_H, endY)) {
                        if (button == 1 && editMode) {
                            // 编辑模式:右键 = tab 菜单(编辑/删除/上移/下移)
                            openTabMenu(i, (int) mouseX, (int) mouseY);
                        } else if (button == 0 || button == 1) {
                            ClientTab tab = visibleTabs.get(i);
                            if (!editMode && !tab.requirementsMet) {
                                FtbQuestClient.openFirstQuest(tab.requiredQuests);
                            } else {
                                switchTab(i);
                            }
                        }
                        return true;
                    }
                }
                // 编辑模式:添加子商店按钮
                if (editMode) {
                    int ay = tabAddY();
                    if (mouseX >= tabX + 3 && mouseX <= tabX + 3 + tabBtnW
                            && mouseY >= Math.max(ay, ty0) && mouseY <= Math.min(ay + 14, endY)
                            && ay + 14 > ty0 && ay < endY) {
                        addTab();
                        return true;
                    }
                }
                return true;
            }
        }
        // 主网格滚动条点击/拖动
        if (button == 0 && isOverGridScrollbar(mouseX, mouseY)) {
            draggingGridScrollbar = true;
            updateGridScrollFromMouse(mouseY);
            return true;
        }
        // 按钮优先(避免与滚动中条目/删除按钮重叠时误触)
        for (var w : this.children()) {
            if (w.mouseClicked(mouseX, mouseY, button)) {
                return true;
            }
        }
        PlacedCell clickedCell = placedCellAt(mouseX, mouseY);
        if (clickedCell != null) {
            int index = clickedCell.entryIndex;
            if (isRequesterPicker()) {
                if (button == 0) {
                    QShopSoundEffects.playButtonClick();
                    if(readonlyRequesterPicker())selectRequesterPreview(index);
                    else pickRequesterOffer(index);
                }
                return true;
            }
            int gx = gridX();
            int gy = gridY();
            int cellX = gx + clickedCell.col * stepX;
            int cellY = Math.round(gy + clickedCell.row * stepY - scrollAnim);
            // 编辑模式:右键 = 上下文菜单(删除/复制/上移/下移)
            if (editMode && button == 1) {
                openMenu(index, (int) mouseX, (int) mouseY);
                return true;
            }
            // 编辑模式:格子右上角垃圾桶(8x8,左移 2px)= 删除条目
            int trashX = ShopSurface.active()?workspaceTrashX(cellX,cellTotalWidth(clickedCell.colSpan)):cellX+cellTotalWidth(clickedCell.colSpan)-12;
            int trashY = cellY+(ShopSurface.active()?1:2);
            int trashSize=ShopSurface.active()?12:8;
            if (editMode && mouseX >= trashX && mouseX <= trashX + trashSize && mouseY >= trashY && mouseY <= trashY + trashSize) {
                QShopSoundEffects.playButtonClick();
                removeEntry(index);
                return true;
            }
            if (editMode) {
                // 记录按下位置,等待拖动(交换)或松开(编辑)
                pressedIndex = index;
                dragActive = false;
                return true;
            }
            QShopSoundEffects.playButtonClick();
            openTrade(index);
            return true;
        }
        return super.mouseClickedContent(mouseX, mouseY, button);
    }

    @Override
    protected boolean mouseDraggedContent(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (gridDebugCaptured && button == 0) {
            if (gridDebugDragging && ShopLayoutDebug.isEnabled()) {
                int dx = (int) Math.round(mouseX - gridDebugMouseX);
                int dy = (int) Math.round(mouseY - gridDebugMouseY);
                gridDebugMouseX += dx;
                gridDebugMouseY += dy;
                gridDebugMoved |= ShopLayoutDebug.moveGrid(dx, dy);
            }
            return true;
        }
        if (overlayPointerCapture && menuIndex < 0 && tabMenuIndex < 0 && !tradeModal()) {
            return true;
        }
        // 菜单打开时吞掉一切拖动;交易窗打开时只响应窗内控件
        if(formalMenu!=null&&formalMenuDragging&&button==0){
            formalMenuOffset=sharedScrollOffset(formalMenu.rail(),formalMenu.visible(),4,formalMenuOffset,mouseY,false);return true;
        }
        if (menuIndex >= 0 || tabMenuIndex >= 0) {
            return true;
        }
        if(ShopSurface.active()&&workspaceTradePointer){
            if(detailScrollDrag>=0){updateDetailScroll(mouseY);return true;}
            for(var w:List.copyOf(tradeWidgets))if(w.visible&&w.active&&w!=tradeUnitsBox&&w.mouseDragged(mouseX,mouseY,button,dragX,dragY))break;
            return true;
        }
        if (tradeModal()) {
            for (var w : tradeWidgets) {
                // EditBox 独占拖拽(选择文本),会吞掉滑块的拖动,这里跳过它
                if (w == tradeUnitsBox) {
                    continue;
                }
                if (w.mouseDragged(mouseX, mouseY, button, dragX, dragY)) {
                    return true;
                }
            }
            return true;
        }
        if (draggingTabScrollbar) {
            updateTabScrollFromMouse(ShopSurface.active()?mouseX:mouseY);
            return true;
        }
        if (draggingGridScrollbar) {
            updateGridScrollFromMouse(mouseY);
            return true;
        }
        if (editMode && pressedIndex >= 0) {
            dragActive = true;
            return true;
        }
        return super.mouseDraggedContent(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    protected boolean mouseReleasedContent(double mouseX, double mouseY, int button) {
        if (gridDebugCaptured && button == 0) {
            finishGridDebugDrag();
            gridDebugCaptured = false;
            return true;
        }
        if(formalMenuDragging&&button==0)formalMenuDragging=false;
        if (overlayPointerCapture) {
            overlayPointerCapture = false;
            pressedIndex = -1;
            dragActive = false;
            if (tradeIndex >= 0) {
                for (var w : tradeWidgets) {
                    w.mouseReleased(mouseX, mouseY, button);
                }
            }
            return true;
        }
        // 菜单打开时吞掉一切释放,并清除拖拽状态;交易窗打开时只响应窗内控件
        if (menuIndex >= 0 || tabMenuIndex >= 0) {
            pressedIndex = -1;
            dragActive = false;
            return true;
        }
        if(ShopSurface.active()&&workspaceTradePointer){
            workspaceTradePointer=false;detailScrollDrag=-1;
            for(var w:List.copyOf(tradeWidgets))w.mouseReleased(mouseX,mouseY,button);
            return true;
        }
        if (tradeModal()) {
            pressedIndex = -1;
            dragActive = false;
            for (var w : tradeWidgets) {
                if (w.mouseReleased(mouseX, mouseY, button)) {
                    return true;
                }
            }
            return true;
        }
        if (draggingTabScrollbar || draggingGridScrollbar) {
            draggingTabScrollbar = false;
            draggingGridScrollbar = false;
            return true;
        }
        if (pressedIndex >= 0) {
            int index = pressedIndex;
            pressedIndex = -1;
            if (dragActive) {
                dragActive = false;
                int target = indexAt(mouseX, mouseY);
                if (target >= 0 && target != index) {
                    // 拖到某个格子上 = 交换位置
                    QShopSoundEffects.playButtonClick();
                    swapEntries(index, target);
                } else if (target < 0 && belowGrid(mouseX, mouseY)) {
                    // 拖到网格下方空白 = 移到末尾
                    QShopSoundEffects.playButtonClick();
                    reorderInsert(index, data.entries.size() - 1);
                }
                return true;
            }
            // 未拖动 = 单击:进入编辑界面
            openEdit(index);
            return true;
        }
        return super.mouseReleasedContent(mouseX, mouseY, button);
    }

    /** 本地预览交换并通知服务端 */
    private void swapEntries(int a, int b) {
        var entries = data.entries;
        if (a < 0 || a >= entries.size() || b < 0 || b >= entries.size() || a == b) {
            return;
        }
        rememberEditModeForTransition(editMode);
        int serverA = serverIndex(a);
        int serverB = serverIndex(b);
        ClientShopEntry tmp = entries.get(a);
        entries.set(a, entries.get(b));
        entries.set(b, tmp);
        reindexEditedEntries();
        rebuildGridLayout();
        QShopNetwork.sendToServer(new SwapEntryPacket(data.shopId, serverTabIndex(activeTab), serverA, serverB));
    }

    /**
     * 本地预览排序并通知服务端:把 from 条目移动到"原序号 to 处"(插到原 to 之前;to==size 时移到末尾)。
     */
    private void reorderInsert(int from, int to) {
        var entries = data.entries;
        if (from < 0 || from >= entries.size() || to < 0 || to >= entries.size() || from == to) {
            return;
        }
        if (to == from + 1) {
            return; // 位置不变(插到下一个之前 = 原位置)
        }
        rememberEditModeForTransition(editMode);
        int serverFrom = serverIndex(from);
        int serverTo = serverIndex(to);
        ClientShopEntry entry = entries.remove(from);
        entries.add(to, entry);
        reindexEditedEntries();
        rebuildGridLayout();
        QShopNetwork.sendToServer(new ReorderEntryPacket(data.shopId, serverTabIndex(activeTab), serverFrom, serverTo));
    }

    private void reindexEditedEntries() {
        if (!view.editingAllowed() || !editMode) {
            return;
        }
        for (int i = 0; i < data.entries.size(); i++) {
            data.entries.get(i).serverIndex = i;
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (isRequesterPicker() && keyCode == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        if(readonlyRequesterPicker()&&keyCode==GLFW.GLFW_KEY_F8)return true;
        if (keyCode == GLFW.GLFW_KEY_F8 && ShopLayoutDebug.isConfiguredEnabled()) {
            finishGridDebugDrag();
            boolean editingLayout = ShopLayoutDebug.toggle();
            syncTradeDebugScreen();
            if (editingLayout && tradeIndex < 0) {
                ShopLayoutDebug.selectGrid();
                if (searchBox != null) {
                    searchBox.setFocused(false);
                }
            }
            if (tradeIndex >= 0) {
                repositionTradeWidgets();
            } else {
                layout();
            }
            return true;
        }
        if (!readonlyRequesterPicker()&&ShopLayoutDebug.isEnabled()
                && !(tradeUnitsBox != null && tradeUnitsBox.isFocused())
                && !(searchBox != null && searchBox.isFocused())) {
            syncTradeDebugScreen();
            if (keyCode == GLFW.GLFW_KEY_TAB) {
                ShopLayoutDebug.selectNext((modifiers & GLFW.GLFW_MOD_SHIFT) != 0);
                return true;
            }
            if (tradeIndex < 0 && ShopLayoutDebug.selected() == ShopLayoutDebug.Widget.GRID
                    && (keyCode == GLFW.GLFW_KEY_BACKSPACE || keyCode == GLFW.GLFW_KEY_DELETE)) {
                finishGridDebugDrag();
                ShopLayoutDebug.resetGrid();
                return true;
            }
            int step = (modifiers & GLFW.GLFW_MOD_ALT) != 0 ? 1 : 5;
            int dx = 0;
            int dy = 0;
            if (keyCode == GLFW.GLFW_KEY_LEFT) dx = -step;
            if (keyCode == GLFW.GLFW_KEY_RIGHT) dx = step;
            if (keyCode == GLFW.GLFW_KEY_UP) dy = -step;
            if (keyCode == GLFW.GLFW_KEY_DOWN) dy = step;
            if (dx != 0 || dy != 0) {
                ShopLayoutDebug.moveSelected(dx, dy);
                if (tradeIndex >= 0) {
                    repositionTradeWidgets();
                } else {
                    // Widgets hold their bounds, so rebuild them immediately after
                    // changing an offset instead of waiting for the next screen init.
                    layout();
                }
                return true;
            }
        }
        if(formalMenu!=null){
            boolean tab=tabMenuIndex>=0;
            if(keyCode==GLFW.GLFW_KEY_ESCAPE){if(tab)closeTabMenu();else closeMenu();}
            else if(keyCode==GLFW.GLFW_KEY_UP)formalMenuStep(-1,true);
            else if(keyCode==GLFW.GLFW_KEY_DOWN)formalMenuStep(1,true);
            else if(keyCode==GLFW.GLFW_KEY_ENTER||keyCode==GLFW.GLFW_KEY_KP_ENTER)runFormalMenuAction(tab,formalMenuFocus);
            return true;
        }
        if (menuIndex >= 0 && keyCode == 256) {
            closeMenu();
            return true;
        }
        if (tabMenuIndex >= 0 && keyCode == 256) {
            closeTabMenu();
            return true;
        }
        if (searchBox != null && searchBox.isFocused()
                && searchBox.keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }
        if (tradeIndex >= 0) {
            if (keyCode == 256) {
                closeTrade();
                return true;
            }
            if (tradeUnitsBox != null && tradeUnitsBox.isFocused()
                    && tradeUnitsBox.keyPressed(keyCode, scanCode, modifiers)) {
                return true;
            }
        }
        if (QShopScreenInput.handleInventoryKey(this, keyCode, scanCode, hasFocusedInput())) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private boolean hasFocusedInput() {
        return (searchBox != null && searchBox.isFocused())
                || (tradeUnitsBox != null && tradeUnitsBox.isFocused());
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (searchBox != null && searchBox.isFocused()
                && searchBox.charTyped(codePoint, modifiers)) {
            return true;
        }
        if (tradeIndex >= 0 && tradeUnitsBox != null && tradeUnitsBox.isFocused()
                && tradeUnitsBox.charTyped(codePoint, modifiers)) {
            return true;
        }
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    protected boolean mouseScrolledContent(double mouseX, double mouseY, double deltaX, double deltaY) {
        if(ShopSurface.active()&&menuIndex<0&&tabMenuIndex<0&&ShopSurfaceLayout.contains(workspace().detailFrame(),mouseX,mouseY)){
            if(tradeIndex>=0&&!tradeHistoryVisible){
                if(!scrollWorkspaceAssets(mouseX,mouseY,deltaY)&&!readonlyRequesterPicker()&&!tradeAwaitingRefresh)handleTradeWheel(mouseX,mouseY,deltaY);
            }
            return true;
        }
        if(formalMenu!=null){if(deltaY!=0)formalMenuStep(deltaY>0?-1:1,false);return true;}
        if (menuIndex >= 0 || tabMenuIndex >= 0 || tradeModal()) {
            // 交易窗打开时,滚轮在数量输入框/滑块上用于调节数量;其余浮层区域仍然吃掉滚轮(商店不滚动)
            // 1.21.1 的 Screen.mouseScrolled 拆成了 deltaX/deltaY,纵向滚轮即 deltaY
            if (tradeIndex >= 0) {
                handleTradeWheel(mouseX, mouseY, deltaY);
            }
            return true;
        }
        // 鼠标在左侧 tab 栏上时:像素平滑滚动子商店列表
        if(ShopSurface.active()&&workspaceWithinTabs(mouseX,mouseY)){
            int step=scrollDeltaPixels(deltaX!=0.0?deltaX:deltaY,Math.max(12,workspace().tabPitch()/2));
            tabScroll=Mth.clamp(tabScroll-step,0,maxTabScroll());return true;
        }
        int tabX = tabBarX();
        if (!ShopSurface.active() && mouseX >= tabX && mouseX <= tabX + TAB_BAR_W && mouseY >= tabBarY() && mouseY <= tabBarY() + GUI_H) {
            int step = scrollDeltaPixels(deltaY, Math.max(12, TAB_PITCH * 2 / 3));
            int ns = Mth.clamp(tabScroll - step, 0, maxTabScroll());
            if (ns != tabScroll) {
                tabScroll = ns;
            }
            return true;
        }
        int maxPx = maxScroll();
        if (maxPx > 0 && deltaY != 0.0D) {
            int step = scrollDeltaPixels(deltaY, Math.max(14, stepY / 2));
            int ns = Mth.clamp(scroll - step, 0, maxPx);
            if (ns != scroll) {
                scroll = ns;
                return true;
            }
        }
        return super.mouseScrolledContent(mouseX, mouseY, deltaX, deltaY);
    }

    private static int wheelDirection(double delta) {
        return delta > 0 ? 1 : delta < 0 ? -1 : 0;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private boolean hasTradePriceChart() {
        if(isRequesterPicker())return false;
        if (tradeIndex < 0 || tradeIndex >= data.entries.size()) {
            return false;
        }
        return hasTradePriceChart(data.entries.get(tradeIndex));
    }

    private static boolean hasTradePriceChart(ClientShopEntry e) {
        return e != null && e.quotedPricing() != null && e.quotedPricing().isActive()
                && e.dynamicQuoteReady && e.quotedPricing().isRandomMode()
                && e.pricingRule().valid();
    }

    private void syncTradeDebugScreen() {
        if (tradeIndex < 0) {
            ShopLayoutDebug.setTradePopupScreen(null);
        } else if (hasTradePriceChart()) {
            ShopLayoutDebug.setTradePopupScreen(ShopLayoutDebug.DebugScreen.TRADE_POPUP_CHART);
        } else {
            ShopLayoutDebug.setTradePopupScreen(ShopLayoutDebug.DebugScreen.TRADE_POPUP);
        }
    }

    private int tradePanelW() {
        return ShopSurface.active()?workspace().detailWidth():TRADE_W;
    }

    private int tradePanelH() {
        return ShopSurface.active()?workspace().detailFrame().y1()-workspace().detailFrame().y0():TRADE_H;
    }

    private int tradeBasePanelY() {
        if(ShopSurface.active())return workspace().detailFrame().y0();
        return top + Math.max(4, (panelHeight() - tradePanelH()) / 2);
    }

    private int tradeChartBaseX() {
        int groupLeft = ShopSurface.active()?left:left-TAB_BAR_W-paneGap();
        int groupW = ShopSurface.active()?panelWidth():TAB_BAR_W+paneGap()+panelWidth();
        int totalW = CHART_W + chartGap() + tradePanelW();
        int desired = groupLeft + (groupW - totalW) / 2;
        return ShopSurface.active()?desired:Math.max(4, Math.min(Math.max(4, this.width-totalW-4),desired));
    }

    private int tradeChartX() {
        if(ShopSurface.active())return workspace().chart().x0();
        return ShopLayoutDebug.x(ShopLayoutDebug.TradeChartPopupWidget.CHART_PANEL, tradeChartBaseX());
    }

    private int tradeChartY() {
        if(ShopSurface.active())return workspace().chart().y0();
        return ShopLayoutDebug.y(ShopLayoutDebug.TradeChartPopupWidget.CHART_PANEL, tradeBasePanelY());
    }

    private int tradePanelBaseX() {
        if(ShopSurface.active())return workspace().detailFrame().x0();
        if (hasTradePriceChart()) {
            return ShopSurface.active()?ShopSurfaceLayout.tradeX(tradeChartX(),CHART_W,chartGap()):tradeChartBaseX() + CHART_W + chartGap();
        }
        return left + (panelWidth() - tradePanelW()) / 2;
    }

    private int tradePanelX() {
        return ShopLayoutDebug.tradePopupX(hasTradePriceChart(), ShopLayoutDebug.TradePopupWidget.PANEL, tradePanelBaseX());
    }

    private int tradePanelY() {
        return ShopLayoutDebug.tradePopupY(hasTradePriceChart(), ShopLayoutDebug.TradePopupWidget.PANEL, tradeBasePanelY());
    }

    private int tradeHeaderX() {
        if(ShopSurface.active())return workspace().detailInnerX();
        return ShopLayoutDebug.tradePopupX(hasTradePriceChart(), ShopLayoutDebug.TradePopupWidget.HEADER, tradePanelX() + 6);
    }

    private int tradeHeaderY() {
        if(ShopSurface.active())return workspace().detailTabY();
        return ShopLayoutDebug.tradePopupY(hasTradePriceChart(), ShopLayoutDebug.TradePopupWidget.HEADER, tradePanelY()+(ShopSurface.active()?8:4));
    }

    private int tradeContentX() {
        if(ShopSurface.active())return workspace().detailInnerX();
        return ShopLayoutDebug.tradePopupX(hasTradePriceChart(), ShopLayoutDebug.TradePopupWidget.CONTENT, tradePanelX() + 10);
    }

    private int tradeContentY() {
        if(ShopSurface.active())return workspace().detailContentY();
        return ShopLayoutDebug.tradePopupY(hasTradePriceChart(), ShopLayoutDebug.TradePopupWidget.CONTENT, tradePanelY()+(ShopSurface.active()?32:24));
    }

    private int tradeLimitX() {
        if(ShopSurface.active())return workspace().detailInnerX();
        return ShopLayoutDebug.tradePopupX(hasTradePriceChart(), ShopLayoutDebug.TradePopupWidget.LIMIT_INFO, tradePanelX() + 8);
    }

    private int tradeLimitY() {
        if(ShopSurface.active())return workspace().limitY();
        return ShopLayoutDebug.tradePopupY(hasTradePriceChart(), ShopLayoutDebug.TradePopupWidget.LIMIT_INFO, tradePanelY()+(ShopSurface.active()?105:89));
    }

    private int tradeQtyBoxX() {
        if(ShopSurface.active())return quantityRect(2).x0();
        return ShopLayoutDebug.tradePopupX(hasTradePriceChart(), ShopLayoutDebug.TradePopupWidget.QUANTITY_BOX,
                tradePanelX() + (tradePanelW() - 60) / 2);
    }

    private int tradeQtyBoxY() {
        if(ShopSurface.active())return quantityRect(2).y0();
        return ShopLayoutDebug.tradePopupY(hasTradePriceChart(), ShopLayoutDebug.TradePopupWidget.QUANTITY_BOX, tradePanelY()+(ShopSurface.active()?130:112));
    }

    private int tradeSliderRowX() {
        if(ShopSurface.active())return workspace().detailInnerX();
        return ShopLayoutDebug.tradePopupX(hasTradePriceChart(), ShopLayoutDebug.TradePopupWidget.SLIDER_ROW, tradePanelX() + 8);
    }

    private int tradeSliderRowY() {
        if(ShopSurface.active())return workspace().sliderY();
        return ShopLayoutDebug.tradePopupY(hasTradePriceChart(), ShopLayoutDebug.TradePopupWidget.SLIDER_ROW, tradePanelY()+(ShopSurface.active()?146:128));
    }

    private int tradeActionRowX() {
        if(ShopSurface.active())return workspace().detailInnerX();
        return ShopLayoutDebug.tradePopupX(hasTradePriceChart(), ShopLayoutDebug.TradePopupWidget.ACTION_BUTTONS, tradePanelX() + 10);
    }

    private int tradeActionRowY() {
        if(ShopSurface.active())return workspace().confirmY();
        return ShopLayoutDebug.tradePopupY(hasTradePriceChart(), ShopLayoutDebug.TradePopupWidget.ACTION_BUTTONS,
                tradePanelY() + tradePanelH() - 21);
    }

    private int tradeChartHeaderX() {
        if(ShopSurface.active())return workspace().chart().x0();
        return ShopLayoutDebug.x(ShopLayoutDebug.TradeChartPopupWidget.CHART_HEADER, tradeChartX() + 7);
    }

    private int tradeChartHeaderY() {
        if(ShopSurface.active())return workspace().chart().y0();
        return ShopLayoutDebug.y(ShopLayoutDebug.TradeChartPopupWidget.CHART_HEADER, tradeChartY() + 7);
    }

    private int tradeChartPlotX() {
        if(ShopSurface.active())return workspace().chart().x0();
        return ShopLayoutDebug.x(ShopLayoutDebug.TradeChartPopupWidget.CHART_PLOT, tradeChartX() + 7);
    }

    private int tradeChartPlotY() {
        if(ShopSurface.active())return workspace().chartPlotY();
        return ShopLayoutDebug.y(ShopLayoutDebug.TradeChartPopupWidget.CHART_PLOT, tradeChartY() + 23);
    }

    private int tradeChartStatsX() {
        if(ShopSurface.active())return workspace().chart().x0();
        return ShopLayoutDebug.x(ShopLayoutDebug.TradeChartPopupWidget.CHART_STATS, tradeChartX() + 9);
    }

    private int tradeChartStatsY() {
        if(ShopSurface.active())return workspace().chartStatsY();
        return ShopLayoutDebug.y(ShopLayoutDebug.TradeChartPopupWidget.CHART_STATS, tradeChartY() + 128);
    }

    private int tradeChartFooterX() {
        if(ShopSurface.active())return workspace().chart().x0();
        return ShopLayoutDebug.x(ShopLayoutDebug.TradeChartPopupWidget.CHART_FOOTER, tradeChartX() + 6);
    }

    private int tradeChartFooterY() {
        if(ShopSurface.active())return workspace().chartFooterY();
        return ShopLayoutDebug.y(ShopLayoutDebug.TradeChartPopupWidget.CHART_FOOTER, tradeChartY() + 154);
    }

    /** F8 调试调整交易悬浮窗偏移后,原地刷新全部交易控件坐标(不关闭窗口、不丢失已输入数量)。 */
    private void repositionTradeWidgets() {
        if(ShopSurface.active())return;
        if (tradeIndex < 0) {
            return;
        }
        int qtyX = tradeQtyBoxX();
        int qtyY = tradeQtyBoxY();
        if (tradeUnitsBox != null) {
            tradeUnitsBox.setX(qtyX + 2);
            tradeUnitsBox.setY(qtyY + 1);
        }
        int rowX = tradeSliderRowX();
        int rowY = tradeSliderRowY();
        if (tradeSlider != null) {
            tradeSlider.setX(rowX);
            tradeSlider.setY(rowY + 1);
        }
        if (tradeStepButton != null) {
            tradeStepButton.setX(rowX + tradeSliderWidth() + TRADE_STEP_BUTTON_GAP);
            tradeStepButton.setY(rowY);
        }
        if (tradeMaxButton != null) {
            int maxX = rowX + tradeSliderWidth() + TRADE_STEP_BUTTON_GAP;
            if (showTradeStepButton()) {
                maxX += TRADE_STEP_BUTTON_W + TRADE_STEP_BUTTON_GAP;
            }
            tradeMaxButton.setX(maxX);
            tradeMaxButton.setY(rowY);
        }
        int actionW = 84;
        int actX = tradeActionRowX();
        int actY = tradeActionRowY();
        if (tradeConfirmButton != null) {
            tradeConfirmButton.setX(actX);
            tradeConfirmButton.setY(actY);
        }
        if (tradeCancelButton != null) {
            tradeCancelButton.setX(actX + (tradePanelW() - 20) - actionW);
            tradeCancelButton.setY(actY);
        }
    }

    /** 打开交易悬浮窗(统一 200×174 悬浮窗,不替换主商店界面) */
    void openTrade(int entryIndex) {
        if (isRequesterPicker()) return;
        if (tradeIndex >= 0) {
            closeTrade();
        }
        if (entryIndex < 0 || entryIndex >= data.entries.size()) {
            return;
        }
        ClientShopEntry e = data.entries.get(entryIndex);
        if (!editMode && !e.requirementsMet) {
            FtbQuestClient.openFirstQuest(e.requiredQuests);
            return;
        }
        // 清除可能卡住的拖拽状态(幽灵会盖在交易窗上)
        pressedIndex = -1;
        dragActive = false;
        tradeIndex = entryIndex;
        selectedTradeUuid=e.uuid==null?"":e.uuid;selectedTradeTab=activeServerTabIndex();selectedTradeQuote=e.marketQuoteToken;
        syncTradeDebugScreen();
        tradeMaxUnits = computeTradeMaxUnits(e);
        tradeStep = 1;
        if(ShopSurface.active()){buildWorkspaceTradeWidgets();return;}
        int qtyX = tradeQtyBoxX();
        int qtyY = tradeQtyBoxY();
        int rowX = tradeSliderRowX();
        int rowY = tradeSliderRowY();

        tradeUnitsBox = new EditBox(this.font, qtyX + 2, qtyY + 1, 56, 14, Component.literal(""));
        tradeUnitsBox.setMaxLength(10);
        tradeUnitsBox.setFilter(s -> s.matches("\\d{0,10}"));
        tradeUnitsBox.setBordered(false);
        // 默认显示 1(而不是空):清空时仍有 qshop.gui.units_hint 灰色占位提示兜底
        tradeUnitsBox.setValue(TRADE_UNITS_DEFAULT);
        tradeUnitsBox.setResponder(s -> onTradeBoxChanged());
        addTradeWidget(tradeUnitsBox);

        tradeSlider = new QSlider(rowX, rowY + 1, tradeSliderWidth(), 12, this::onTradeSliderChanged);
        tradeSlider.setValueInt(tradeSliderValueForUnits(1), tradeSliderMax());
        addTradeWidget(tradeSlider);
        if (showTradeStepButton()) {
            tradeStepButton = new QButton(rowX + tradeSliderWidth() + TRADE_STEP_BUTTON_GAP, rowY,
                    TRADE_STEP_BUTTON_W, 14, Component.literal(tradeStepLabel()), b -> cycleTradeStep());
            addTradeWidget(tradeStepButton);
        }
        if (showTradeMaxButton()) {
            int maxX = rowX + tradeSliderWidth() + TRADE_STEP_BUTTON_GAP;
            if (showTradeStepButton()) {
                maxX += TRADE_STEP_BUTTON_W + TRADE_STEP_BUTTON_GAP;
            }
            tradeMaxButton = new QButton(maxX, rowY, TRADE_MAX_BUTTON_W, 14,
                    Component.translatable("qshop.gui.max"), b -> applyTradeUnits(tradeMaxUnits));
            addTradeWidget(tradeMaxButton);
        }

        // 上限为 0(余额/物品/限额不足)时:禁用数量控件与确认按钮,避免提交必然失败的交易
        if (tradeMaxUnits <= 0) {
            tradeUnitsBox.setEditable(false);
            tradeSlider.active = false;
        }

        int actionW = 84;
        int actX = tradeActionRowX();
        int actY = tradeActionRowY();
        tradeConfirmButton = QButton.tradeConfirmation(actX, actY, actionW, 16,
                Component.translatable("qshop.gui.trade"), b -> confirmTrade());
        tradeConfirmButton.active = tradeMaxUnits > 0;
        addTradeWidget(tradeConfirmButton);
        tradeCancelButton = new QButton(actX + (tradePanelW() - 20) - actionW, actY, actionW, 16,
                Component.translatable("qshop.gui.cancel"), b -> closeTrade());
        addTradeWidget(tradeCancelButton);
    }

    private int actualInputCap(){
        return Math.max(2,ShopUi.metric("body",8,QShopScreenInput.renderScale()));
    }
    private EditBox createWorkspaceSearch(String value,int cap){
        int[] receipt=workspaceSearch();
        boolean ready=ShopInputFieldPolicy.revealReady(receipt,cap);
        EditBox box=ready?createSkinnedSearch(receipt,cap):null;
        searchFieldSkinned=box!=null;
        if(box==null){
            var nativeDraft=new SearchEditBox(font,searchBoxX(),searchBoxY(),searchBoxWidth(),searchBoxHeight(),Component.translatable("qshop.gui.search"));
            nativeDraft.setBordered(false);
            if(!ready&&ShopInputFieldPolicy.revealReady(workspaceSearch(1f),cap))nativeDraft.prepareOpeningDraft();
            box=nativeDraft;
        }
        configureWorkspaceSearch(box,value);box.visible=ready;
        return box;
    }
    private EditBox createSkinnedSearch(int[] receipt,int cap){
        return ShopUi.inputField(font,receipt[4],receipt[5],receipt[6],receipt[7],Component.translatable("qshop.gui.search"),cap);
    }
    private void configureWorkspaceSearch(EditBox box,String value){
        box.setMaxLength(128);
        box.setValue(value);
        box.setHint(Component.translatable("qshop.gui.search_hint"));
        // Initial value restoration occurs before this sole responder exists.
        // Identical native values never redo filtering or reset the real scroll.
        box.setResponder(v->{String next=v==null?"":v;if(java.util.Objects.equals(searchQuery,next))return;
            searchQuery=next;applyActiveTabEntries();scroll=0;scrollAnim=0;});
    }
    private boolean refreshSearchAvailability(){
        boolean fit=ShopInputFieldPolicy.revealReady(workspaceSearch(1f),actualInputCap());
        if(headerSearchButton!=null)headerSearchButton.setTooltip(Tooltip.create(Component.translatable(fit?"qshop.gui.search":"qshop.gui.search_space")));
        if(fit||!searchActive)return fit;
        // A genuinely unfit full-width lane must not leave an invisible focus
        // or secretly filtered catalogue. Preserve the query as a local draft
        // for a future real opening, without altering persisted preference.
        searchActive=false;searchReveal=0;
        if(searchBox!=null){
            searchBox.setResponder(null);searchBox.setFocused(false);if(getFocused()==searchBox)setFocused(null);
            removeWidget(searchBox);searchBox=null;searchFieldSkinned=false;
        }
        if(headerSearchButton!=null)headerSearchButton.setActive(false);
        if(!searchQuery.isEmpty()){applyActiveTabEntries();scroll=0;scrollAnim=0;}
        return false;
    }
    private void syncWorkspaceSearch(int requestedCap){
        if(searchBox==null)return;
        int[] receipt=workspaceSearch();
        boolean ready=ShopInputFieldPolicy.revealReady(receipt,requestedCap);
        searchBox.visible=ready;
        if(receipt!=null&&receipt.length>=13)moveWidget(searchBox,receipt[4],receipt[5],Math.max(1,receipt[6]),receipt[7]);
        if(!ShopInputFieldPolicy.needsReplacement(searchActive,searchFieldSkinned,searchInputCap,requestedCap,receipt))return;
        EditBox previous=searchBox;
        EditBox actual=createSkinnedSearch(receipt,requestedCap);
        if(actual==null)return; // existing real native draft remains, optional fallback owns availability
        boolean focused=previous.isFocused()||getFocused()==previous;
        configureWorkspaceSearch(actual,previous.getValue());
        actual.active=searchActive;actual.visible=true;actual.setEditable(searchActive);
        restoreFieldSelection(previous,actual);
        // Remove the old responder and real hit target before adding the new one.
        // Neither value restoration nor cursor/anchor changes invoke filtering.
        previous.setResponder(null);previous.setFocused(false);
        if(getFocused()==previous)setFocused(null);
        removeWidget(previous);
        searchBox=actual;searchFieldSkinned=true;searchInputCap=requestedCap;
        addRenderableWidget(actual);
        if(focused){setFocused(actual);actual.setFocused(true);}
    }
    private ShopSurfaceLayout.Clip quantityRect(int ordinal){return workspace().quantity(ordinal);}
    private int quantityWidth(int ordinal){var r=quantityRect(ordinal);return r.x1()-r.x0();}
    private void moveQuantityWidget(AbstractWidget widget,int ordinal){
        var r=quantityRect(ordinal);moveWidget(widget,r.x0(),r.y0(),r.x1()-r.x0(),r.y1()-r.y0());
    }
    private EditBox createWorkspaceQuantity(String value,int cap){
        var w=workspace();var r=quantityRect(2);
        EditBox box=ShopUi.inputField(font,r.x0(),r.y0(),r.x1()-r.x0(),r.y1()-r.y0(),
                Component.translatable("qshop.gui.units"),cap);
        quantityFieldSkinned=box!=null;
        if(box==null)box=new EditBox(font,r.x0()+2,r.y0()+3,r.x1()-r.x0()-4,12,Component.translatable("qshop.gui.units"));
        if(!quantityFieldSkinned)box.setBordered(false);
        else box.setHint(Component.translatable("qshop.gui.units_hint"));
        box.setMaxLength(10);box.setFilter(v->v.matches("[0-9]{0,10}"));box.setValue(value);
        box.setResponder(v->onTradeBoxChanged());return box;
    }
    private void restoreFieldSelection(EditBox previous,EditBox next){
        String text=previous.getValue(),highlight=previous.getHighlighted();
        int cursor=Math.max(0,Math.min(previous.getCursorPosition(),text.length()));
        int anchor=ShopInputFieldPolicy.selectionAnchor(text,cursor,highlight,previous instanceof SearchEditBox nativeSearch?nativeSearch.selectionAnchor():-1);
        next.setCursorPosition(cursor);next.setHighlightPos(anchor);
    }
    /** The animated search input is synchronized once during reveal.
     * Quantity retains its existing committed-cap field refresh, without
     * reopening a shop or changing the authoritative quote/draft. */
    private void refreshScaledInputFields(){
        int cap=actualInputCap();
        if(cap!=quantityInputCap&&quantityFieldSkinned&&tradeUnitsBox!=null&&selectionValid()){
            quantityInputCap=cap;
            var previous=tradeUnitsBox;boolean focused=previous.isFocused();tradeUnitsBox=createWorkspaceQuantity(previous.getValue(),cap);
            tradeWidgets.remove(previous);removeWidget(previous);addTradeWidget(tradeUnitsBox);
            restoreFieldSelection(previous,tradeUnitsBox);
            if(focused){setFocused(tradeUnitsBox);tradeUnitsBox.setFocused(true);}
            refreshWorkspaceQuantity();
        }
    }

    private void buildWorkspaceTradeWidgets(){
        var w=workspace();
        quantityInputCap=actualInputCap();
        tradeUnitsBox=createWorkspaceQuantity(tradeMaxUnits>0?"1":"0",quantityInputCap);
        addTradeWidget(tradeUnitsBox);
        tradeSlider=new QSlider(quantityRect(5).x0(),quantityRect(5).y0(),quantityWidth(5),w.sliderH(),this::onTradeSliderChanged);
        tradeSlider.setValueInt(1,tradeSliderMax());addTradeWidget(tradeSlider);
        tradeOneButton=new QButton(quantityRect(0).x0(),quantityRect(0).y0(),quantityWidth(0),w.qtyH(),Component.literal("1"),b->applyTradeUnits(1));addTradeWidget(tradeOneButton);
        tradeMinusButton=new QButton(quantityRect(1).x0(),quantityRect(1).y0(),quantityWidth(1),w.qtyH(),Component.literal("-"),b->applyTradeUnits(Math.max(1,currentTradeUnits()-1)));addTradeWidget(tradeMinusButton);
        tradePlusButton=new QButton(quantityRect(3).x0(),quantityRect(3).y0(),quantityWidth(3),w.qtyH(),Component.literal("+"),b->applyTradeUnits((int)Math.min((long)tradeMaxUnits,(long)currentTradeUnits()+1L)));addTradeWidget(tradePlusButton);
        tradeMaxButton=new QButton(quantityRect(4).x0(),quantityRect(4).y0(),quantityWidth(4),w.qtyH(),Component.translatable("qshop.gui.max"),b->applyTradeUnits(tradeMaxUnits));addTradeWidget(tradeMaxButton);
        tradeConfirmButton=QButton.tradeConfirmation(w.detailInnerX(),w.confirmY(),w.detailInnerW(),w.confirmH(),Component.translatable("qshop.gui.trade"),b->confirmTrade());addTradeWidget(tradeConfirmButton);
        if(hasTradePriceChart()){
            var r=w.historyButton();historyButton=new QButton(r.x0(),r.y0(),r.x1()-r.x0(),r.y1()-r.y0(),Component.translatable("qshop.gui.price_chart_title"),b->{
                tradeHistoryVisible=!tradeHistoryVisible;
                if(tradeUnitsBox!=null)tradeUnitsBox.setFocused(false);
                refreshWorkspaceQuantity();
            });
            addTradeWidget(historyButton);
        }
        refreshWorkspaceQuantity();
    }

    private void refreshWorkspaceQuantity(){
        if(!ShopSurface.active()||tradeIndex<0||isRequesterPicker())return;
        boolean can=tradeMaxUnits>0&&!tradeAwaitingRefresh&&selectionValid()&&data.entries.get(tradeIndex).requirementsMet;
        for(var w:tradeWidgets){
            if(w==historyButton){w.visible=true;w.active=true;continue;}
            w.visible=!tradeHistoryVisible;
            w.active=can;
        }
        if(tradeUnitsBox!=null){
            tradeUnitsBox.setEditable(can&&!tradeHistoryVisible);
            if(tradeMaxUnits<=0&&!tradeAwaitingRefresh&&!"0".equals(tradeUnitsBox.getValue())){
                tradeSyncing=true;tradeUnitsBox.setValue("0");tradeSyncing=false;
            }
        }
        if(tradeSlider!=null)tradeSlider.active=can&&tradeMaxUnits>1;
        if(tradeOneButton!=null)tradeOneButton.active=can&&currentTradeUnits()!=1;
        if(tradeMinusButton!=null)tradeMinusButton.active=can&&currentTradeUnits()>1;
        if(tradePlusButton!=null)tradePlusButton.active=can&&currentTradeUnits()<tradeMaxUnits;
        if(tradeMaxButton!=null)tradeMaxButton.active=can&&currentTradeUnits()<tradeMaxUnits;
        if(historyButton!=null)historyButton.setMessage(Component.translatable(tradeHistoryVisible?"qshop.gui.edit_tab_trade":"qshop.gui.price_chart_title"));
        if(tradeConfirmButton!=null){
            tradeConfirmButton.active=can&&tradeUnitsBox!=null&&!tradeUnitsBox.getValue().isBlank();
            tradeConfirmButton.setMessage(Component.translatable(tradeAwaitingRefresh?"qshop.msg.market_syncing":"qshop.gui.trade"));
        }
    }

    private void addTradeWidget(AbstractWidget w) {
        tradeWidgets.add(w);
        addRenderableWidget(w);
    }

    private void closeTrade() {
        requesterPreview.clear();requesterSetButton=null;
        tradeIndex = -1;
        selectedTradeUuid="";selectedTradeTab=-1;tradeHistoryVisible=false;workspaceTradePointer=false;
        detailPayScroll=detailReceiveScroll=descriptionScroll=0;detailScrollDrag=-1;detailHoverTooltip=null;
        tradeOneButton=null;tradeMinusButton=null;tradePlusButton=null;historyButton=null;
        syncTradeDebugScreen();
        popupIconHits.clear();
        chartHoverTooltip = null;
        for (var w : tradeWidgets) {
            removeWidget(w);
        }
        tradeWidgets.clear();
        tradeUnitsBox = null;quantityFieldSkinned=false;
        tradeSlider = null;
        tradeStepButton = null;
        tradeMaxButton = null;
        tradeConfirmButton = null;
        tradeCancelButton = null;
        tradeStep = 1;
    }

    /** 服务端刷新交易数据时调用，确保旧交易窗口不能继续提交旧索引。 */
    void interruptForDataRefresh() {
        closeTrade();
        closeMenu();
        closeTabMenu();
        pressedIndex = -1;
        dragActive = false;
        draggingGridScrollbar = false;
        draggingTabScrollbar = false;
        overlayPointerCapture = false;
    }

    private void onTradeBoxChanged() {
        if (tradeSyncing || tradeUnitsBox == null) {
            return;
        }
        // 输入框是主输入:按它算单位数后只同步滑块(保持输入框文本原样,不反向覆写)
        if(ShopSurface.active()){
            String raw=tradeUnitsBox.getValue();
            if(raw.isBlank()){refreshWorkspaceQuantity();return;}
            int units=tradeUnitsFromInput(raw);
            tradeSyncing=true;
            try{
                long number;
                try{number=Long.parseLong(raw);}catch(NumberFormatException bad){number=units;}
                if(number!=units)tradeUnitsBox.setValue(Integer.toString(units));
                if(tradeSlider!=null)tradeSlider.setValueInt(tradeSliderValueForUnits(units),tradeSliderMax());
            }finally{tradeSyncing=false;}
            refreshWorkspaceQuantity();return;
        }
        tradeSyncing = true;
        tradeSlider.setValueInt(tradeSliderValueForUnits(tradeUnitsFromInput(tradeUnitsBox.getValue())),
                tradeSliderMax());
        tradeSyncing = false;
    }

    private void onTradeSliderChanged() {
        if (tradeSyncing || tradeSlider == null) {
            return;
        }
        int sliderValue = Math.max(1, tradeSlider.getValueInt(tradeSliderMax()));
        long v = (long) sliderValue * tradeStep;
        if (tradeMaxUnits > 0) {
            v = Math.min(v, tradeMaxUnits);
        }
        v = Math.max(1L, Math.min(v, Integer.MAX_VALUE));
        applyTradeUnits((int) v);
    }

    private boolean showTradeStepButton() {
        return tradeMaxUnits > 0;
    }

    private boolean showTradeMaxButton() {
        return tradeMaxUnits > 1;
    }

    private int tradeSliderX(int px) {
        return px + 8;
    }

    /** 滑块与右侧按钮共享同一行宽度:加入"最大"按钮后按需缩短滑块。 */
    private int tradeSliderWidth() {
        int reserved = 0;
        if (showTradeStepButton()) {
            reserved += TRADE_STEP_BUTTON_GAP + TRADE_STEP_BUTTON_W;
        }
        if (showTradeMaxButton()) {
            reserved += TRADE_STEP_BUTTON_GAP + TRADE_MAX_BUTTON_W;
        }
        return tradePanelW() - 16 - reserved;
    }

    private int tradeStepButtonX(int px) {
        return tradeSliderX(px) + tradeSliderWidth() + TRADE_STEP_BUTTON_GAP;
    }

    private int tradeMaxButtonX(int px) {
        int x = tradeStepButtonX(px);
        if (showTradeStepButton()) {
            x += TRADE_STEP_BUTTON_W + TRADE_STEP_BUTTON_GAP;
        }
        return x;
    }

    private int tradeSliderMax() {
        if (tradeMaxUnits <= 0) {
            return 1;
        }
        return Math.max(1, (int) Math.min(Integer.MAX_VALUE,
                ((long) tradeMaxUnits + tradeStep - 1L) / tradeStep));
    }

    private int tradeSliderValueForUnits(int units) {
        int effective = tradeMaxUnits > 0 ? Math.min(Math.max(1, units), tradeMaxUnits) : Math.max(1, units);
        return Math.max(1, Math.min(tradeSliderMax(),
                (int) Math.min(Integer.MAX_VALUE, ((long) effective + tradeStep - 1L) / tradeStep)));
    }

    private String tradeStepLabel() {
        return tradeStep + "x";
    }

    private void cycleTradeStep() {
        int[] steps;
        if (tradeMaxUnits >= 1000) {
            steps = new int[]{1, 10, 100, 1000};
        } else if (tradeMaxUnits >= 100) {
            steps = new int[]{1, 10, 100};
        } else if (tradeMaxUnits >= 10) {
            steps = new int[]{1, 10};
        } else {
            steps = new int[]{1};
        }
        if (steps.length <= 1) {
            return;
        }
        int currentUnits = currentTradeUnits();
        int next = steps[0];
        for (int i = 0; i < steps.length; i++) {
            if (steps[i] == tradeStep) {
                next = steps[(i + 1) % steps.length];
                break;
            }
        }
        tradeStep = next;
        tradeSyncing = true;
        tradeSlider.setValueInt(tradeSliderValueForUnits(currentUnits), tradeSliderMax());
        tradeSyncing = false;
        onTradeSliderChanged();
        if (tradeStepButton != null) {
            tradeStepButton.setMessage(Component.literal(tradeStepLabel()));
        }
    }

    private void confirmTrade() {
        if (isRequesterPicker()) return;
        if (tradeIndex < 0 || tradeIndex >= data.entries.size() || tradeMaxUnits <= 0) return;
        ClientShopEntry e = data.entries.get(tradeIndex);
        if (!e.dynamicQuoteReady || e.uuid == null || e.uuid.isBlank()) return;
        if(ShopSurface.active()){
            if(tradeAwaitingRefresh||!selectionValid()||tradeHistoryVisible||!e.requirementsMet||tradeUnitsBox==null||tradeUnitsBox.getValue().isBlank())return;
            int available=computeTradeMaxUnits(e),units=currentTradeUnits();
            if(available<=0||units<1||units>available){
                tradeMaxUnits=available;
                if(available>0)applyTradeUnits(Math.max(1,Math.min(available,units)));else refreshWorkspaceQuantity();
                return;
            }
            // Capture the authority identity and block before emitting the one
            // original protocol packet. Only a fresh server shop snapshot creates
            // a new actionable screen; a stale second input cannot resend.
            tradeAwaitingRefresh=true;refreshWorkspaceQuantity();
            QShopNetwork.sendToServer(new TradePacket(new TradeRequest(data.shopId,serverTabIndex(activeTab),
                    serverIndex(tradeIndex),units,e.uuid),e.marketQuoteToken,
                    java.util.concurrent.ThreadLocalRandom.current().nextLong(1,Long.MAX_VALUE)));
            return;
        }
        int units = parseTradeInput(tradeUnitsBox == null ? TRADE_UNITS_DEFAULT : tradeUnitsBox.getValue());
        QShopNetwork.sendToServer(new TradePacket(new TradeRequest(data.shopId, serverTabIndex(activeTab),
                serverIndex(tradeIndex), units, e.uuid),e.marketQuoteToken,
                java.util.concurrent.ThreadLocalRandom.current().nextLong(1,Long.MAX_VALUE)));
        closeTrade();
    }

    private static int parseTradeInput(String s) {
        try {
            return (int) Math.max(1L, Math.min(Integer.MAX_VALUE, Long.parseLong(s.trim())));
        } catch (Exception e) {
            return 1;
        }
    }

    /** 输入框文本 → 实际交易单位数(空/非法按 1,并钳到上限)。 */
    private int tradeUnitsFromInput(String raw) {
        int input = parseTradeInput(raw);
        return tradeMaxUnits > 0 ? Math.min(input, tradeMaxUnits) : input;
    }

    /** 当前生效的交易单位数(输入框为空时按 1)。 */
    private int currentTradeUnits() {
        if(readonlyRequesterPicker())return 1;
        if(ShopSurface.active()&&tradeMaxUnits<=0)return 0;
        return tradeUnitsFromInput(tradeUnitsBox == null ? TRADE_UNITS_DEFAULT : tradeUnitsBox.getValue());
    }

    /**
     * 把数量写回输入框与滑块。滑块按 {@link #tradeStep} 折算:显示值就是单位数除以步长,
     * 因此 x10/x100/x1000 下"滚一格/拖一格"实际变化的是 10/100/1000 个单位。
     */
    private void applyTradeUnits(int units) {
        if(isRequesterPicker())return;
        if(ShopSurface.active()){
            if(tradeAwaitingRefresh||tradeMaxUnits<=0)return;
            units=ShopSurfaceLayout.boundedUnits(units,tradeMaxUnits);
        }
        tradeSyncing = true;
        if (tradeUnitsBox != null) {
            tradeUnitsBox.setValue(String.valueOf(units));
        }
        tradeSlider.setValueInt(tradeSliderValueForUnits(units), tradeSliderMax());
        tradeSyncing = false;
        if(ShopSurface.active())refreshWorkspaceQuantity();
    }

    /**
     * 在数量输入框或滑块轨道上滚动鼠标滚轮:按当前步长调节交易数量。
     * 只处理交易窗内的这两个区域;其余区域仍由 {@link #mouseScrolledContent} 吃掉滚轮(商店不滚动)。
     */
    private boolean handleTradeWheel(double mouseX, double mouseY, double delta) {
        if(isRequesterPicker())return false;
        if (tradeMaxUnits <= 0) {
            return false; // 上限为 0:控件已禁用,不调节
        }
        int direction = wheelDirection(delta);
        if (direction == 0 || !isOverTradeQuantityControl(mouseX, mouseY)) {
            return false;
        }
        // long 运算后再钳,避免大数量 × 大步长溢出成负数
        long next = (long) currentTradeUnits() + (long) direction * tradeStep;
        applyTradeUnits((int) Math.max(1L, Math.min(next, tradeMaxUnits)));
        return true;
    }

    /**
     * 鼠标是否落在数量输入框或滑块(含 8px 轨道,不只是 8px 宽的滑块本体)上。
     * 滑块纵向放宽到 +-6px,且不依赖 {@link QSlider#isMouseOver} —— 那个只命中滑块本体。
     */
    private boolean isOverTradeQuantityControl(double mouseX, double mouseY) {
        if (tradeUnitsBox != null
                && mouseX >= tradeUnitsBox.getX() && mouseX < tradeUnitsBox.getX() + tradeUnitsBox.getWidth()
                && mouseY >= tradeUnitsBox.getY() && mouseY < tradeUnitsBox.getY() + tradeUnitsBox.getHeight()) {
            return true;
        }
        if (tradeSlider != null) {
            return mouseX >= tradeSlider.getX() && mouseX < tradeSlider.getX() + tradeSlider.getWidth()
                    && mouseY >= tradeSlider.getY() - TRADE_SLIDER_WHEEL_SLOP
                    && mouseY < tradeSlider.getY() + tradeSlider.getHeight() + TRADE_SLIDER_WHEEL_SLOP;
        }
        return false;
    }

    /** 客户端预估最大可交易单位数(限额/全货币余额/全付出物品库存,支持多物品与多货币) */
    private int computeTradeMaxUnits(ClientShopEntry e) {
        if (!e.dynamicQuoteReady) return 0;
        if (e.payItems.isEmpty() && e.payCurrencies.isEmpty()
                && e.rewardItems.isEmpty() && e.rewardCurrencies.isEmpty() && e.commands.isEmpty()) {
            return 0;
        }
        int max = ShopViewModel.limitCap(e.globalLimit, e.usedGlobal, e.playerLimit, e.usedPlayer);
        // 合并相同物品后再计算可支持次数,防止条目重复列同种物品导致高估
        for (ItemStack req : mergeTradeStacks(e.payItems)) {
            if (req.getCount() <= 0) {
                continue;
            }
            max = Math.min(max, countTradeItems(req) / req.getCount());
        }
        // 合并相同货币后再结合动态价格计算最多可负担次数(支持涨价/降价分段求解)
        for (Map.Entry<String, Double> ce : mergeTradeCurrencies(e.payCurrencies).entrySet()) {
            if (ce.getValue() <= 0D) {
                continue;
            }
            double balance = data.balances.getOrDefault(ce.getKey(), 0D);
            Currency cur = findCurrency(ce.getKey());
            int dec = cur == null ? (QShopCommonConfig.enableDecimalCurrency() ? CurrencyMath.MAX_DECIMALS : 0) : cur.decimals;
            var rule = e.quotedPricing() != null && e.quotedPricing().isActive() ? e.pricingRule() : null;
            boolean floating = rule != null && rule.matches(true, ce.getKey());
            int byBalance = ShopViewModel.affordableUnits(balance, ce.getValue(), dec, max, floating,
                    e.quotedPricing(), floating ? rule.sign(e.quotedPricing()) : 0, e.dynamicVolume, e.dynamicMarketMultiplier);
            max = Math.min(max, byBalance);
        }
        return Math.max(0, max);
    }

    /** 无法交易时的具体原因(限购/物品不足/货币不足);与 computeTradeMaxUnits 的判定顺序一致 */
    private Component tradeBlockReason(ClientShopEntry e) {
        if (!e.dynamicQuoteReady) return Component.translatable("qshop.msg.market_syncing");
        if (e.payItems.isEmpty() && e.payCurrencies.isEmpty()
                && e.rewardItems.isEmpty() && e.rewardCurrencies.isEmpty() && e.commands.isEmpty()) {
            return Component.translatable("qshop.gui.cannot_trade");
        }
        if ((e.globalLimit > 0 && e.usedGlobal >= e.globalLimit)
                || (e.playerLimit > 0 && e.usedPlayer >= e.playerLimit)) {
            return Component.translatable("qshop.msg.limit_reached");
        }
        for (ItemStack req : mergeTradeStacks(e.payItems)) {
            if (req.getCount() > 0 && countTradeItems(req) < req.getCount()) {
                return Component.translatable("qshop.msg.not_enough_items");
            }
        }
        for (Map.Entry<String, Double> ce : mergeTradeCurrencies(e.payCurrencies).entrySet()) {
            if (ce.getValue() > 0D) {
                double balance = data.balances.getOrDefault(ce.getKey(), 0D);
                double needOne = dynamicAmount(e, new CurrencyAmount(ce.getKey(), ce.getValue()), true, 1);
                if (!CurrencyMath.hasAtLeast(balance, needOne)) {
                    return Component.translatable("qshop.msg.not_enough_currency");
                }
            }
        }
        return Component.translatable("qshop.gui.cannot_trade");
    }

    private static List<ItemStack> mergeTradeStacks(List<ItemStack> stacks) {
        List<ItemStack> merged = new ArrayList<>();
        for (ItemStack s : stacks) {
            if (s == null || s.isEmpty() || s.getCount() <= 0) {
                continue;
            }
            boolean found = false;
            for (ItemStack existing : merged) {
                if (ItemHelper.sameItem(existing, s)) {
                    existing.setCount(existing.getCount() + s.getCount());
                    found = true;
                    break;
                }
            }
            if (!found) {
                merged.add(s.copy());
            }
        }
        return merged;
    }

    private Map<String, Double> mergeTradeCurrencies(List<CurrencyAmount> list) {
        Map<String, Double> merged = new LinkedHashMap<>();
        for (CurrencyAmount ca : list) {
            if (ca == null || !ca.isValid()) {
                continue;
            }
            Currency cur = findCurrency(ca.currencyId());
            int dec = cur == null ? CurrencyMath.MAX_DECIMALS : cur.decimals;
            double prev = merged.getOrDefault(ca.currencyId(), 0D);
            merged.put(ca.currencyId(), CurrencyMath.add(prev, ca.amount(), dec));
        }
        return merged;
    }

    private static int countTradeItems(ItemStack target) {
        Player player = Minecraft.getInstance().player;
        if (player == null || target.isEmpty()) {
            return 0;
        }
        int count = 0;
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (ItemHelper.sameItem(s, target)) {
                count += s.getCount();
            }
        }
        return count;
    }

    /**
     * 统一交易悬浮窗(200×174):全部单物品、多物品、多货币、混合、货币兑换与指令交易均共用同一套界面
     * (顶部图标+标题+类型、中部上得下付垂直居中、原生 1.0x 清晰字体、白字限购/数量/滑块)。
     */
    // Cover only the two shop surfaces, using their live F8 origins, not the world behind them.
    private void drawTradeScrim(GuiGraphics g,ShopViewport.Occlusion behind) {
        int px = panelX(), py = panelY();
        int tx = tabBarX(), ty = tabBarY();
        drawBehind(g,behind,ShopSurfaceLayout.Clip.box(px,py,panelWidth(),panelHeight()),false,
                ()->g.fill(px,py,px+panelWidth(),py+panelHeight(),ShopPresentation.SCRIM));
        if(ShopSurface.active())return;
        drawBehind(g,behind,ShopSurfaceLayout.Clip.box(tx,ty,TAB_BAR_W,GUI_H),false,
                ()->g.fill(tx,ty,tx+TAB_BAR_W,ty+GUI_H,ShopPresentation.SCRIM));
    }

    private void drawTradePanel(GuiGraphics g, int mouseX, int mouseY) {
        popupIconHits.clear();
        chartHoverTooltip = null;
        ClientShopEntry e = data.entries.get(tradeIndex);
        int pw = tradePanelW();
        int px = tradePanelX();
        int py = tradePanelY();
        if (!ShopSurface.active()&&hasTradePriceChart(e)) {
            drawTradePriceChart(g, e, tradeChartX(), tradeChartY(), mouseX, mouseY);
        }
        if(!ShopSurface.active())ShopTextures.tradePanelComplex(g,px,py);
        // Active workspace already owns its independent detail pane.
        if (!e.dynamicQuoteReady&&!readonlyRequesterPicker()) {
            if(ShopSurface.active())ShopSurface.text(g,Component.translatable("qshop.msg.market_syncing"),workspace().detailInnerX(),workspace().detailTabY(),workspace().detailInnerW(),workspace().controlH(),"body",false,ShopSurface.ink("muted",0xffcccccc));
            else drawCenteredClipped(g, Component.translatable("qshop.msg.market_syncing"), px + pw / 2, py + 62, pw - 12, 0xFFFFD54F);
            return;
        }

        // 标题行:左侧图标+名称,右侧金色类型
        int hdrX = tradeHeaderX();
        int hdrY = tradeHeaderY();
        int hdrW = ShopSurface.active()?workspace().detailInnerW():pw-12;
        ShopEntryType entryType = e.effectiveType();
        Component typeLabel = Component.translatable("qshop.type." + entryType.name());
        int typeWidth=ShopSurface.active()?Math.max(1,ShopUi.textWidth(typeLabel,"body",QShopScreenInput.renderScale())):this.font.width(typeLabel);
        int typeX=hdrX+hdrW-typeWidth;
        int titleH=ShopSurface.active()?workspace().controlH():15;
        ItemStack headIcon = cellIcon(e);
        int titleX = hdrX + 2;
        if (!headIcon.isEmpty()) {
            g.renderItem(headIcon, hdrX, hdrY);
            titleX = hdrX + 18;
        } else if (!e.payCurrencies.isEmpty() && !e.rewardCurrencies.isEmpty()) {
            drawExchangeSymbol(g, hdrX, hdrY);
            titleX = hdrX + 18;
        }
        Component fallbackTitle = !headIcon.isEmpty()
                && !(entryType == ShopEntryType.COMMAND && e.displayItem.isEmpty() && e.rewardItems.isEmpty())
                ? headIcon.getHoverName()
                : typeLabel;
        Component titleC = ShopSurface.authoredName(e.displayName,fallbackTitle);
        int titleMaxW = Math.max(0, typeX - titleX - 4);
        if (!ShopSurface.plain(g,titleC,titleX,hdrY,titleMaxW,titleH,"heading",false,ShopSurface.ink("text",0xffffffff)))
            g.drawString(this.font, QText.clip(titleC, this.font, titleMaxW), titleX, hdrY + 3, 0xFFFFFF);
        if (!ShopSurface.text(g,typeLabel,typeX,hdrY,Math.max(1,hdrX+hdrW-typeX),titleH,"body",true,ShopSurface.ink("accent",0xffffaa00)))
            g.drawString(this.font, typeLabel, typeX, hdrY + 3, 0xFFAA00);

        int units = currentTradeUnits();
        boolean hasCommands = !e.commands.isEmpty() || entryType == ShopEntryType.COMMAND;
        boolean pureCommandReward = hasCommands && e.rewardItems.isEmpty() && e.rewardCurrencies.isEmpty();

        // 计算"获得"+"支付"总高度并在 62px 区域内垂直居中
        int contentX = tradeContentX();
        int contentY = tradeContentY();
        if(ShopSurface.active())ShopSurface.surface(g,"divider_h",contentX,contentY-workspace().gap(),workspace().detailInnerW(),workspace().hairline(),0);
        if(readonlyRequesterPicker())return; // same title/asset renderer, no limits/qty/quote/BUY controls.
        Component receiveLabel = Component.translatable("qshop.gui.receive_section");
        Component payLabel = Component.translatable("qshop.gui.pay_section");
        if(!ShopSurface.active()){
            var columns=ShopPresentation.columns(ShopSurface.active()?workspace().detailInnerW():pw-20,font.width(receiveLabel),font.width(payLabel));
            int rewH = measurePopupSideHeight(e.rewardItems, e.rewardCurrencies, hasCommands, pureCommandReward);
            int payH = measurePopupSideHeight(e.payItems, e.payCurrencies, false, false);
            int sideBudget=ShopSurface.active()?Math.max(58,tradeLimitY()-contentY-3):62;
            int preferredGap=ShopSurface.metric("sectionGap",rewH + payH <= 54 ? 6 : 4);
            int gap=ShopSurface.active()?Math.max(0,Math.min(preferredGap,sideBudget-rewH-payH)):preferredGap;
            int startY=contentY+Math.max(0,(sideBudget-(rewH+gap+payH))/2);

            // 上方:玩家获得(Receive) —— 与 2×1 格子"上得下付"一致
            drawPopupSideSection(g, e, false, contentX, startY, columns, receiveLabel,
                    e.rewardItems, e.rewardCurrencies, hasCommands, e.commands.size(), pureCommandReward,
                    units, mouseX, mouseY);

            // 下方:玩家提供(Pay)
            drawPopupSideSection(g, e, true, contentX, startY + rewH + gap, columns, payLabel,
                    e.payItems, e.payCurrencies, false, 0, false,
                    units, mouseX, mouseY);

        }

        // 限购 + 动态价格倍率徽标 + 最大可交易次数
        int limitCx=tradeLimitX()+(ShopSurface.active()?workspace().detailInnerW():pw-16)/2;
        int limitY = tradeLimitY();
        MutableComponent limitLine = buildLimitComponent(e).copy();
        Component dynBadge = dynamicMultiplierBadge(e);
        if (dynBadge != null) {
            limitLine.append(dynBadge);
        }
        if(ShopSurface.active()){
            Component line=tradeMaxUnits<=0?tradeBlockReason(e):Component.translatable("qshop.gui.max_trade_times").append(": "+tradeMaxUnits);
            ShopSurface.text(g,line,workspace().detailInnerX(),limitY,workspace().detailInnerW(),workspace().limitH(),"body",false,ShopSurface.ink("text",0xffffffff));
            if(mouseX>=workspace().detailInnerX()&&mouseX<workspace().detail().x1()&&mouseY>=limitY&&mouseY<limitY+workspace().limitH())
                detailHoverTooltip=List.of(limitLine,line);
        }else{
        drawCenteredClipped(g, limitLine, limitCx, limitY, ShopSurface.active()?workspace().detailInnerW():pw-16, 0xFFFFFF);
        if (tradeMaxUnits <= 0) {
            drawCenteredClipped(g, tradeBlockReason(e), limitCx, limitY + 11, ShopSurface.active()?workspace().detailInnerW():pw-16, 0xFFFFFF);
        } else {
            drawCenteredClipped(g,
                    Component.translatable("qshop.gui.max_trade_times").append(": " + tradeMaxUnits),
                    limitCx, limitY + 11, ShopSurface.active()?workspace().detailInnerW():pw-16, 0xFFFFFF);
        }

        }

        // 数量输入框
        int inputX = tradeQtyBoxX();
        int inputY = tradeQtyBoxY();
        if(ShopSurface.active()){
            var w=workspace();
            if(!quantityFieldSkinned)ShopSurface.surface(g,"input",inputX,inputY,w.qtyInputW(),w.qtyH(),tradeUnitsBox.isFocused()?ShopUi.FOCUSED:0);
        }else ShopTextures.input(g,inputX,inputY,60,12,tradeUnitsBox.isFocused());
        String boxVal = tradeUnitsBox.getValue();
        if ((!ShopSurface.active()||!quantityFieldSkinned)&&(boxVal == null || boxVal.isEmpty())) {
            drawCenteredClipped(g, Component.translatable("qshop.gui.units_hint"),
                    inputX+(ShopSurface.active()?workspace().qtyInputW():60)/2,inputY+1,ShopSurface.active()?workspace().qtyInputW():60,0x808080);
        }
    }

    /**
     * 在交易悬浮窗左侧绘制股票风格价格波动走势图(124×174 独立材质 price_chart_panel.png)。
     * 线条颜色可由材质包 assets/qshop/style.json 的 colors.chart_up / chart_down / chart_flat 定义(默认红涨绿跌)。
     */
    private void drawTradePriceChart(GuiGraphics g, ClientShopEntry e, int cx, int cy, int mouseX, int mouseY) {
        if(!ShopSurface.active())ShopTextures.priceChartPanel(g,cx,cy);
        // Active history is an inline view in the one persistent detail pane.

        boolean isPaySide = e.pricingRule().paySide();
        int sign = e.pricingRule().sign(e.quotedPricing());
        double curMult = DynamicPricingMath.unitMultiplier(e.quotedPricing(), sign,
                e.dynamicVolume, e.dynamicMarketMultiplier);

        int upRgb = ShopLayoutDebug.chartUpColor();
        int downRgb = ShopLayoutDebug.chartDownColor();
        int flatRgb = ShopLayoutDebug.chartFlatColor();
        int gridRgb = ShopLayoutDebug.chartGridColor();
        int baseRgb = ShopLayoutDebug.chartBaselineColor();

        // 标题行:左侧"价格走势",右侧相对 100% 基准价的涨跌幅(默认红涨绿跌)
        int hdrX = tradeChartHeaderX();
        int hdrY = tradeChartHeaderY();
        int hdrW = ShopSurface.active()?workspace().detailInnerW():CHART_W - 14;
        double deltaPct = (curMult - 1.0D) * 100.0D;
        String deltaText = Math.abs(deltaPct) < 0.05D
                ? "0.0%"
                : (deltaPct > 0D ? "+" : "") + CurrencyMath.formatNumber(deltaPct, 1) + "%";
        int deltaColor = Math.abs(deltaPct) < 0.05D ? flatRgb : (deltaPct > 0D ? upRgb : downRgb);
        int deltaW = this.font.width(deltaText);
        Component chartTitle = Component.translatable("qshop.gui.price_chart_title");
        if(!ShopSurface.text(g,chartTitle,hdrX,hdrY-2,Math.max(20,hdrW-4-deltaW),13,"heading",false,ShopSurface.ink("text",0xffffffff)))
            g.drawString(this.font, QText.clip(chartTitle, this.font, Math.max(20, hdrW - 4 - deltaW)),
                hdrX, hdrY, 0xFFFFFF);
        if(!ShopSurface.text(g,Component.literal(deltaText),hdrX,hdrY,hdrW,15,"body_right",false,deltaColor))g.drawString(this.font, deltaText, hdrX + hdrW - deltaW, hdrY, deltaColor);

        // 整理随机市场历史行情序列
        List<Double> pts = new ArrayList<>();
        if (e.dynamicPriceHistory != null && !e.dynamicPriceHistory.isEmpty()) {
            pts.addAll(e.dynamicPriceHistory);
        }
        if (pts.isEmpty()) {
            pts.add(curMult);
        }
        // A singleton is the actual current sample, never a manufactured earlier
        // history observation. Keep the original fallback geometry untouched.
        if (pts.size() == 1 && !ShopSurface.active()) {
            pts.add(pts.get(0));
        }

        double minVal = Double.POSITIVE_INFINITY;
        double maxVal = Double.NEGATIVE_INFINITY;
        for (double v : pts) {
            if (v < minVal) minVal = v;
            if (v > maxVal) maxVal = v;
        }
        double hiData = maxVal;
        double loData = minVal;
        double axisMin = Math.min(minVal, 1.0D);
        double axisMax = Math.max(maxVal, 1.0D);
        double span = Math.max(0.10D, axisMax - axisMin);
        double yMin = Math.max(0.01D, axisMin - span * 0.14D);
        double yMax = axisMax + span * 0.14D;

        int plotBoxX = tradeChartPlotX();
        int plotBoxY = tradeChartPlotY();
        int plotX = plotBoxX + 4;
        int plotY = plotBoxY + 8;
        int plotBoxW=ShopSurface.active()?workspace().detailInnerW()-1:109;
        int plotBoxH=ShopSurface.active()?workspace().chartPlotH():94;
        int plotW = plotBoxW-9;
        int plotH = plotBoxH-17;

        // 3 条辅助水平网格线
        int gridArgb = 0xFF000000 | gridRgb;
        for (int gi = 1; gi <= 3; gi++) {
            int gy = plotY + (plotH * gi) / 4;
            g.fill(plotBoxX + 1, gy, plotBoxX + plotBoxW, gy + 1, gridArgb);
        }

        // 100% 基准参考虚线
        if (1.0D >= yMin && 1.0D <= yMax) {
            int baseY = plotY + plotH - (int) Math.round((1.0D - yMin) / (yMax - yMin) * plotH);
            int baseArgb = 0xCC000000 | baseRgb;
            for (int dx = plotBoxX + 1; dx < plotBoxX + plotBoxW-1; dx += 4) {
                g.fill(dx, baseY, Math.min(plotBoxX + plotBoxW, dx + 2), baseY + 1, baseArgb);
            }
            if(!ShopSurface.text(g,Component.literal("100%"),plotBoxX+1,Math.max(plotBoxY+1,baseY-10),plotBoxW-4,9,"body_right",false,baseRgb))
                drawScaledString(g, Component.literal("100%"), plotBoxX + plotBoxW-17, Math.max(plotBoxY + 1, baseY - 6), 0.55f, baseRgb);
        }

        // Y 轴上下限刻度标签(浅灰色)
        Component highAxis=Component.literal(CurrencyMath.formatNumber(yMax*100.0D,0)+"%");
        Component lowAxis=Component.literal(CurrencyMath.formatNumber(yMin*100.0D,0)+"%");
        if(!ShopSurface.text(g,highAxis,plotBoxX+2,plotBoxY+1,plotBoxW-4,9,"body",false,0xCCCCCC))
            drawScaledString(g,highAxis,plotBoxX+2,plotBoxY+1,0.55f,0xCCCCCC);
        if(!ShopSurface.text(g,lowAxis,plotBoxX+2,plotBoxY+plotBoxH-9,plotBoxW-4,9,"body",false,0xCCCCCC))
            drawScaledString(g,lowAxis,plotBoxX+2,plotBoxY+plotBoxH-6,0.55f,0xCCCCCC);

        int n = pts.size();
        int[] sx = new int[n];
        int[] sy = new int[n];
        for (int i = 0; i < n; i++) {
            sx[i] = n == 1 ? plotX + plotW : plotX + (int) Math.round(i * (double) plotW / (double) Math.max(1, n - 1));
            double norm = (pts.get(i) - yMin) / Math.max(1e-6D, yMax - yMin);
            sy[i] = plotY + plotH - (int) Math.round(Mth.clamp((float) norm, 0f, 1f) * plotH);
        }

        // 逐段绘制:涨段用 chart_up(默认红),跌段用 chart_down(默认绿),持平用 chart_flat
        int plotBottom = plotY + plotH + 2;
        for (int i = 1; i < n; i++) {
            double prev = pts.get(i - 1);
            double next = pts.get(i);
            int segRgb = Math.abs(next - prev) <= 1e-4D ? flatRgb : (next > prev ? upRgb : downRgb);
            drawChartAreaFill(g, sx[i - 1], sy[i - 1], sx[i], sy[i], plotBottom, 0x26000000 | segRgb);
            drawChartLine(g, sx[i - 1], sy[i - 1], sx[i], sy[i], 0xFF000000 | segRgb);
        }

        // 节点小圆点与最新价格高亮点
        for (int i = 0; i < n; i++) {
            int dotRgb;
            if (i == 0) {
                dotRgb = Math.abs(pts.get(0) - 1.0D) <= 1e-4D ? flatRgb : (pts.get(0) > 1.0D ? upRgb : downRgb);
            } else {
                double d = pts.get(i) - pts.get(i - 1);
                dotRgb = Math.abs(d) <= 1e-4D ? flatRgb : (d > 0D ? upRgb : downRgb);
            }
            if (i == n - 1) {
                g.fill(sx[i] - 1, sy[i] - 1, sx[i] + 3, sy[i] + 3, 0xFF000000 | dotRgb);
                g.fill(sx[i], sy[i], sx[i] + 2, sy[i] + 2, 0xFFFFFFFF);
            } else if (n <= 18) {
                g.fill(sx[i], sy[i], sx[i] + 2, sy[i] + 2, 0xFF000000 | dotRgb);
            }
        }

        // 主货币信息(用于悬停与现价展示)
        String quoteId = e.pricingRule().currencyId();
        Double quoteBase = mergeTradeCurrencies(isPaySide ? e.payCurrencies : e.rewardCurrencies).get(quoteId);
        CurrencyAmount primaryCur = quoteBase == null ? null : new CurrencyAmount(quoteId, quoteBase);

        // 悬停十字准星与历史/走势价格 tooltip
        if (mouseX >= plotBoxX && mouseX <= plotBoxX + plotBoxW && mouseY >= plotBoxY && mouseY <= plotBoxY + plotBoxH) {
            int hoverIdx = 0;
            int bestDist = Integer.MAX_VALUE;
            for (int i = 0; i < n; i++) {
                int dist = Math.abs(mouseX - sx[i]);
                if (dist < bestDist) {
                    bestDist = dist;
                    hoverIdx = i;
                }
            }
            int hx = sx[hoverIdx];
            int hy = sy[hoverIdx];
            g.fill(hx, plotBoxY + 1, hx + 1, plotBoxY + plotBoxH-1, 0x66FFFFFF);
            g.fill(hx - 2, hy - 2, hx + 3, hy + 3, 0xFFFFFFFF);
            double hv = pts.get(hoverIdx);
            int hColor = Math.abs(hv - 1.0D) <= 1e-4D ? flatRgb : (hv > 1.0D ? upRgb : downRgb);
            g.fill(hx - 1, hy - 1, hx + 2, hy + 2, 0xFF000000 | hColor);

            List<Component> tip = new ArrayList<>();
            if (hoverIdx == n - 1) {
                tip.add(Component.translatable("qshop.gui.chart_now").withStyle(s -> s.withColor(0xFFD54F)));
            } else {
                tip.add(Component.translatable("qshop.gui.chart_ago", (n - 1 - hoverIdx))
                        .withStyle(s -> s.withColor(0xFFD54F)));
            }
            double hDelta = (hv - 1.0D) * 100.0D;
            String hPctStr = CurrencyMath.formatNumber(hv * 100.0D, 1) + "% ("
                    + (hDelta > 0.05D ? "+" : "") + CurrencyMath.formatNumber(hDelta, 1) + "%)";
            tip.add(Component.literal(hPctStr).withStyle(s -> s.withColor(hColor)));
            if (primaryCur != null) {
                Currency curObj = findCurrency(primaryCur.currencyId());
                int dec = curObj == null ? (QShopCommonConfig.enableDecimalCurrency() ? CurrencyMath.MAX_DECIMALS : 0) : curObj.decimals;
                double histPrice = dec == 0
                        ? CurrencyMath.ceilInteger(primaryCur.amount() * hv)
                        : CurrencyMath.round(primaryCur.amount() * hv, dec);
                tip.add(Component.translatable("qshop.gui.chart_unit_price").append(": ")
                        .append(CurrencyDisplays.format(curObj, primaryCur.currencyId(), histPrice, false, 0,
                                currencyName(primaryCur.currencyId())))
                        .withStyle(s -> s.withColor(0xFFFFFF)));
            }
            chartHoverTooltip = tip;
        }

        // 下方凹槽统计区:最高/最低倍率 + 当前单价
        int statsX = tradeChartStatsX();
        int statsY = tradeChartStatsY();
        int statsW = ShopSurface.active()?workspace().detailInnerW():CHART_W - 18;
        float statScale = 0.70f;
        Component hiComp = Component.translatable("qshop.gui.chart_high")
                .append(" " + CurrencyMath.formatNumber(hiData * 100.0D, 1) + "%");
        Component loComp = Component.translatable("qshop.gui.chart_low")
                .append(" " + CurrencyMath.formatNumber(loData * 100.0D, 1) + "%");
        int loW = Math.round(this.font.width(loComp) * statScale);
        if(ShopSurface.active()){
            ShopSurface.text(g,hiComp,statsX,statsY,statsW/2,11,"body",false,upRgb);
            ShopSurface.text(g,loComp,statsX+statsW/2,statsY,statsW-statsW/2,11,"body_right",false,downRgb);
        }else{
            drawScaledString(g, hiComp, statsX, statsY, statScale, upRgb);
            drawScaledString(g, loComp, statsX + statsW - loW, statsY, statScale, downRgb);
        }

        if (primaryCur != null) {
            Component curLine = Component.translatable("qshop.gui.chart_current").append(": ")
                    .append(formatSingleCurrency(e, primaryCur, isPaySide, false, 0, 1));
            int maxW = (int) (statsW / statScale);
            if(!ShopSurface.text(g,curLine,statsX,statsY+11,statsW,11,"body",false,0xffffff))drawScaledString(g, QText.clip(curLine, this.font, maxW), statsX, statsY + 11, statScale, 0xFFFFFF);
        }

        // 底部页脚:模式/刷新周期 + 波动上下限区间
        int footW=ShopSurface.active()?workspace().detailInnerW():CHART_W-12;
        int footCx = tradeChartFooterX() + footW / 2;
        int footY = tradeChartFooterY();
        float footScale = 0.66f;
        Component modeLine = e.quotedPricing().isRandomMode()
                ? Component.translatable("qshop.dynamic.mode.RANDOM")
                        .append(" · ")
                        .append(Component.translatable("qshop.dynamic.interval." + e.quotedPricing().randomInterval.name()))
                : Component.translatable("qshop.dynamic.mode." + e.quotedPricing().mode.name())
                        .append(" · ")
                        .append(Component.translatable("qshop.gui.chart_trades", e.dynamicVolume));
        int modeW = Math.round(this.font.width(QText.clip(modeLine, this.font, (int) ((ShopSurface.active()?footW:110) / footScale))) * footScale);
        if(!ShopSurface.text(g,modeLine,tradeChartFooterX(),footY,footW,11,"description",false,0xffcccccc))
            drawScaledString(g, QText.clip(modeLine, this.font, (int) (110 / footScale)),
                footCx - modeW / 2, footY, footScale, 0xFFCCCCCC);

        String rangeStr = CurrencyMath.formatNumber(e.quotedPricing().minMultiplier * 100.0D, 0) + "% ~ "
                + CurrencyMath.formatNumber(e.quotedPricing().maxMultiplier * 100.0D, 0) + "%";
        Component rangeLine = Component.translatable("qshop.gui.chart_range", rangeStr);
        int rangeW = Math.round(this.font.width(rangeLine) * 0.62f);
        if(!ShopSurface.text(g,rangeLine,tradeChartFooterX(),footY+11,footW,11,"description",false,0xffcccccc))drawScaledString(g, rangeLine, footCx - rangeW / 2, footY + 8, 0.62f, 0xFFCCCCCC);
    }

    /** 绘制走势图线段下方柔和半透明填充 */
    private static void drawChartAreaFill(GuiGraphics g, int x0, int y0, int x1, int y1, int bottomY, int argb) {
        if (x1 <= x0) {
            return;
        }
        int dx = x1 - x0;
        for (int x = x0; x < x1; x++) {
            float t = (x - x0) / (float) dx;
            int y = Math.round(y0 + (y1 - y0) * t) + 1;
            if (y < bottomY) {
                g.fill(x, y, x + 1, bottomY, argb);
            }
        }
    }

    /** 绘制 2px 清晰像素折线段(全平台通用,无 OpenGL 线宽限制) */
    private static void drawChartLine(GuiGraphics g, int x0, int y0, int x1, int y1, int argb) {
        int steps = Math.max(1, Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0)));
        for (int i = 0; i <= steps; i++) {
            float t = i / (float) steps;
            int px = Math.round(x0 + (x1 - x0) * t);
            int py = Math.round(y0 + (y1 - y0) * t);
            g.fill(px, py, px + 2, py + 2, argb);
        }
    }

    private static int measurePopupSideHeight(List<ItemStack> items, List<CurrencyAmount> currencies,
                                              boolean hasCommands, boolean pureCommandReward) {
        if (pureCommandReward) {
            return 19;
        }
        boolean hasItems = !items.isEmpty();
        boolean hasLine = !currencies.isEmpty() || hasCommands;
        if (hasItems && hasLine) {
            return 29;
        }
        return hasItems ? 19 : 11;
    }

    /** 绘制统一交易窗中的一侧(原生 1.0x 清晰字体,无槽位底框),返回实际占用高度。 */
    private int drawPopupSideSection(GuiGraphics g, ClientShopEntry e, boolean isPaySide,
                                     int x, int y, ShopPresentation.Columns columns, Component label,
                                     List<ItemStack> items, List<CurrencyAmount> currencies,
                                     boolean hasCommands, int commandCount, boolean pureCommandReward,
                                     int units, int mouseX, int mouseY) {
        int contentX = x + columns.inset();
        int contentW = columns.contentWidth();

        if (pureCommandReward) {
            if(!ShopSurface.text(g,label,x,y + 5-2,columns.labelWidth(),13,"body",false,ShopSurface.ink("description",0xffcccccc)))
                g.drawString(this.font, QText.clip(label, this.font, columns.labelWidth()), x, y + 5, 0xCCCCCC);
            ItemStack cmdIcon = new ItemStack(net.minecraft.world.item.Items.COMMAND_BLOCK);
            g.renderItem(cmdIcon, contentX + 1, y + 1);
            if (units > 1) {
                String cnt = units >= 10000 ? CurrencyMath.compactNumber(units) : String.valueOf(units);
                float cScale = cnt.length() >= 4 ? 0.65f : 0.78f;
                int cw = Math.round(this.font.width(cnt) * cScale);
                g.pose().pushPose();
                g.pose().translate(contentX + 18 - cw, y + 18 - Math.round(8 * cScale), 200);
                g.pose().scale(cScale, cScale, 1.0f);
                g.drawString(this.font, cnt, 0, 0, 0xFFFFFF, true);
                g.pose().popPose();
            }
            Component cmdText = commandCount > 0
                    ? Component.translatable("qshop.gui.tip_cmds").append(" ×" + commandCount)
                    : Component.translatable("qshop.type.COMMAND");
            g.drawString(this.font, QText.clip(cmdText, this.font, Math.max(10, contentW - 22)),
                    contentX + 22, y + 5, 0xFFFFFF);
            return 19;
        }

        boolean hasItems = !items.isEmpty();
        int labelY = hasItems ? y + 5 : y + 1;
        if(!ShopSurface.text(g,label,x,labelY-2,columns.labelWidth(),13,"body",false,ShopSurface.ink("description",0xffcccccc)))
                g.drawString(this.font, QText.clip(label, this.font, columns.labelWidth()), x, labelY, 0xCCCCCC);

        if (hasItems) {
            int maxShow = Math.min(ShopPresentation.MAX_ITEMS, items.size());
            int pitch = ShopPresentation.ITEM_PITCH;
            for (int i = 0; i < maxShow; i++) {
                ItemStack s = items.get(i);
                int sx = contentX + i * pitch;
                g.renderItem(s, sx + 1, y + 1);
                long totalCount = (long) s.getCount() * units;
                if (totalCount > 1) {
                    String cnt = totalCount >= 10000L ? CurrencyMath.compactNumber(totalCount) : String.valueOf(totalCount);
                    float cScale = cnt.length() >= 4 ? 0.65f : 0.78f;
                    int cw = Math.round(this.font.width(cnt) * cScale);
                    g.pose().pushPose();
                    g.pose().translate(sx + 18 - cw, y + 18 - Math.round(8 * cScale), 200);
                    g.pose().scale(cScale, cScale, 1.0f);
                    g.drawString(this.font, cnt, 0, 0, 0xFFFFFF, true);
                    g.pose().popPose();
                }
                popupIconHits.add(new PopupIconHit(sx, y, 18, 18, s));
            }
        }
        MutableComponent line = Component.empty();
        if (!currencies.isEmpty()) {
            line.append(formatCurrencyList(e, currencies, isPaySide, false, 0, units));
        }
        if (hasCommands) {
            if (!line.getString().isEmpty()) {
                line.append(Component.literal(" + "));
            }
            line.append(commandCount > 0
                    ? Component.translatable("qshop.gui.tip_cmds").append(" ×" + commandCount)
                    : Component.translatable("qshop.type.COMMAND"));
        }
        if (line.getString().isEmpty() && !hasItems && isPaySide) {
            line = Component.translatable("qshop.gui.free");
        }
        if (!line.getString().isEmpty()) {
            int textY = hasItems ? y + 20 : y + 1;
            g.drawString(this.font, QText.clip(line, this.font, contentW), contentX, textY, 0xFFFFFF);
            return hasItems ? 29 : 11;
        }
        return hasItems ? 19 : 11;
    }

    private Component buildLimitComponent(ClientShopEntry e) {
        StringBuilder limit = new StringBuilder();
        if (e.globalLimit > 0 || e.playerLimit > 0) {
            limit.append(Component.translatable("qshop.gui.is_limited").getString());
            if (e.globalLimit > 0) {
                limit.append(" ").append(Component.translatable("qshop.gui.tip_global").getString())
                        .append(" ").append(e.usedGlobal).append("/").append(e.globalLimit);
            }
            if (e.playerLimit > 0) {
                limit.append(" ").append(Component.translatable("qshop.gui.tip_player").getString())
                        .append(" ").append(e.usedPlayer).append("/").append(e.playerLimit);
            }
        } else {
            limit.append(Component.translatable("qshop.gui.not_limited").getString());
        }
        return QText.parse(limit.toString());
    }

    private void drawCenteredClipped(GuiGraphics g, Component text, int centerX, int y, int maxWidth, int color) {
        if(ShopSurface.text(g,text,centerX-maxWidth/2,y-1,maxWidth,11,"body",true,color))return;
        g.drawCenteredString(this.font, QText.clip(text, this.font, maxWidth), centerX, y, color);
    }

    void openEdit(int entryIndex) {
        rememberEditModeForTransition(editMode);
        Minecraft.getInstance().setScreen(new ShopEditDialog(data, entryIndex, scroll, editMode));
    }

    void openAdd() {
        rememberEditModeForTransition(editMode);
        Minecraft.getInstance().setScreen(new ShopEditDialog(data, scroll, editMode));
    }

    /** 打开编辑模式右键菜单(悬浮在商店界面上,不替换屏幕) */
    void openMenu(int entryIndex, int mx, int my) {
        // 清除可能卡住的拖拽状态(幽灵会盖在菜单上)
        pressedIndex = -1;
        dragActive = false;
        closeTabMenu();
        menuIndex = entryIndex;
        menuX = Mth.clamp(mx, 2, Math.max(2, width - MENU_W - 2));
        menuY = Mth.clamp(my, 2, Math.max(2, height - MENU_H - 2));
        if(ShopSurface.active()&&!openFormalMenu(false,mx,my))closeMenu();
    }

    /** 打开 tab 右键菜单(编辑/删除/上移/下移) */
    private void openTabMenu(int tabIndex, int mx, int my) {
        pressedIndex = -1;
        dragActive = false;
        closeMenu();
        tabMenuIndex = tabIndex;
        tabMenuX = Mth.clamp(mx, 2, Math.max(2, width - MENU_W - 2));
        tabMenuY = Mth.clamp(my, 2, Math.max(2, height - MENU_H - 2));
        if(ShopSurface.active()&&!openFormalMenu(true,mx,my))closeTabMenu();
    }

    /** tab 菜单按钮动作:0 编辑 / 1 删除 / 2 上移 / 3 下移 */
    private void tabMenuAction(int i) {
        rememberEditModeForTransition(editMode);
        int serverTab = serverTabIndex(tabMenuIndex);
        switch (i) {
            case 0 -> openTabEdit(tabMenuIndex);
            case 1 -> QShopNetwork.sendToServer(new RemoveTabPacket(data.shopId, serverTab));
            case 2 -> QShopNetwork.sendToServer(new MoveTabPacket(data.shopId, serverTab, -1));
            case 3 -> QShopNetwork.sendToServer(new MoveTabPacket(data.shopId, serverTab, 1));
            default -> {
            }
        }
    }

    private void closeTabMenu() {
        if(tabMenuIndex>=0)closeFormalMenu();
        tabMenuIndex = -1;
    }

    private void closeMenu() {
        if(menuIndex>=0)closeFormalMenu();
        menuIndex = -1;
    }

    /** 菜单按钮动作:0 删除 / 1 复制 / 2 上移 / 3 下移 */
    private void menuAction(int i) {
        rememberEditModeForTransition(editMode);
        switch (i) {
            case 0 -> removeEntry(menuIndex);
            case 1 -> QShopNetwork.sendToServer(new CopyEntryPacket(data.shopId, serverTabIndex(activeTab), serverIndex(menuIndex)));
            case 2 -> {
                int source = serverIndex(menuIndex);
                if (source > 0) {
                    QShopNetwork.sendToServer(new ReorderEntryPacket(data.shopId, serverTabIndex(activeTab), source, source - 1));
                }
            }
            case 3 -> {
                int source = serverIndex(menuIndex);
                if (source < visibleTabs.get(activeTab).entries.size() - 1) {
                    QShopNetwork.sendToServer(new ReorderEntryPacket(data.shopId, serverTabIndex(activeTab), source, source + 1));
                }
            }
            default -> {
            }
        }
    }

    void removeEntry(int entryIndex) {
        rememberEditModeForTransition(editMode);
        QShopNetwork.sendToServer(new RemoveEntryPacket(data.shopId, serverTabIndex(activeTab), serverIndex(entryIndex)));
    }

    void onWalletSync(java.util.Map<String, Double> balances) {
        if(isRequesterPicker())return;
        data.balances.clear();
        data.balances.putAll(balances);
        if(ShopSurface.active()&&selectionValid()&&!tradeAwaitingRefresh){
            tradeMaxUnits=computeTradeMaxUnits(data.entries.get(tradeIndex));
            if(tradeMaxUnits>0)applyTradeUnits(currentTradeUnits());
            else refreshWorkspaceQuantity();
        }
    }

    // ---------------- 渲染辅助 ----------------

    private void renderCellTooltip(GuiGraphics g, int index, int mouseX, int mouseY) {
        ClientShopEntry e = data.entries.get(index);
        if(ShopSurface.active()&&(e.dynamicQuoteReady||readonlyRequesterPicker())){
            List<Component> lines=new ArrayList<>();
            ItemStack icon=cellIcon(e);
            lines.add(ShopSurface.authoredName(e.displayName,icon.isEmpty()?Component.translatable("qshop.type."+e.effectiveType().name()):icon.getHoverName()));
            if(e.description!=null&&!e.description.isBlank())lines.add(QText.name(e.description,null,e.description));
            for(boolean pay:new boolean[]{true,false}){
                lines.add(Component.translatable(pay?"qshop.gui.pay_section":"qshop.gui.receive_section").append(":"));
                var items=pay?e.payItems:e.rewardItems;
                var currencies=mergedCurrencyRows(pay?e.payCurrencies:e.rewardCurrencies);
                for(var stack:items)lines.add(Component.literal("  "+stack.getCount()+" × ").append(stack.getHoverName()));
                for(var amount:currencies)lines.add(Component.literal("  ").append(formatSingleCurrency(e,amount,pay,false,0,1)));
                if(!pay&&!e.commands.isEmpty())lines.add(Component.translatable("qshop.gui.tip_cmds").append(": "+e.commands.size()));
                if(pay&&items.isEmpty()&&currencies.isEmpty())lines.add(Component.translatable("qshop.gui.free"));
            }
            if(!readonlyRequesterPicker()){lines.add(buildLimitComponent(e));appendDynamicTooltipLines(lines,e);}
            else lines.add(Component.translatable("qshop.requester.picker.per_offer"));
            renderQShopTooltip(g,lines);return;
        }

        if (!e.dynamicQuoteReady) {
            renderQShopTooltip(g, List.of(Component.translatable("qshop.msg.market_syncing")));
            return;
        }
        ItemStack icon = cellIcon(e);
        boolean custom = (e.displayName != null && !e.displayName.isEmpty())
                || (e.description != null && !e.description.isEmpty());
        if (!custom) {
            // 无自定义标题/描述时,与单格完全统一:悬停哪件物品就显示哪件物品的原版 tooltip(倒序优先命中上层叠放物品),不弹出额外汇总 tooltip
            for (int hi = cellItemHits.size() - 1; hi >= 0; hi--) {
                CellItemHit hit = cellItemHits.get(hi);
                if (hit.entryIndex == index
                        && mouseX >= hit.x - 1 && mouseX <= hit.x + hit.w + 1
                        && mouseY >= hit.y - 1 && mouseY <= hit.y + hit.h + 1) {
                    renderQShopTooltip(g, hit.stack);
                    return;
                }
            }
            PlacedCell pc = placedCellForEntry(index);
            if ((pc == null || pc.colSpan == 1) && !icon.isEmpty()) {
                renderQShopTooltip(g, icon);
            }
            return;
        }
        List<Component> lines = new ArrayList<>();
        ShopEntryType entryType = e.effectiveType();
        String fallbackTitle = !icon.isEmpty()
                ? icon.getHoverName().getString()
                : Component.translatable("qshop.type." + entryType.name()).getString();
        String title = e.displayName != null && !e.displayName.isEmpty() ? e.displayName : fallbackTitle;
        lines.add(QText.name(title, null, fallbackTitle).copy().withStyle(s -> s.withColor(0xFFFFFF)));
        if (e.description != null && !e.description.isEmpty()) {
            lines.add(QText.name(e.description, null, e.description).copy().withStyle(s -> s.withColor(0xCCCCCC)));
        }
        if (e.isMultiOrMixed() || (!e.payItems.isEmpty() && !e.rewardItems.isEmpty())) {
            // 结构化展示支付/获得明细
            lines.add(Component.translatable("qshop.gui.pay_section").append(":")
                    .withStyle(s -> s.withColor(0xFFBB77)));
            if (e.payItems.isEmpty() && e.payCurrencies.isEmpty()) {
                lines.add(Component.literal("  ").append(Component.translatable("qshop.gui.free"))
                        .withStyle(s -> s.withColor(0x77FF88)));
            } else {
                for (ItemStack s : e.payItems) {
                    lines.add(Component.literal("  " + s.getCount() + "× ").append(s.getHoverName())
                            .withStyle(st -> st.withColor(0xFFDDAA)));
                }
                for (CurrencyAmount ca : mergedCurrencyRows(e.payCurrencies)) {
                    double curAmt = dynamicAmount(e, ca, true, 1);
                    lines.add(Component.literal("  ")
                            .append(CurrencyDisplays.format(findCurrency(ca.currencyId()), ca.currencyId(),
                                    curAmt, false, 0, currencyName(ca.currencyId()))));
                }
            }
            lines.add(Component.translatable("qshop.gui.receive_section").append(":")
                    .withStyle(s -> s.withColor(0x77FF88)));
            for (ItemStack s : e.rewardItems) {
                lines.add(Component.literal("  " + s.getCount() + "× ").append(s.getHoverName())
                        .withStyle(st -> st.withColor(0xAAFFAA)));
            }
            for (CurrencyAmount ca : mergedCurrencyRows(e.rewardCurrencies)) {
                double curAmt = dynamicAmount(e, ca, false, 1);
                lines.add(Component.literal("  ")
                        .append(CurrencyDisplays.format(findCurrency(ca.currencyId()), ca.currencyId(),
                                curAmt, false, 0, currencyName(ca.currencyId()))));
            }
        } else {
            switch (entryType) {
                case BUY, COMMAND -> {
                    if (entryType == ShopEntryType.COMMAND && !e.item.isEmpty()) {
                        lines.add(Component.translatable("qshop.gui.need").append(": ")
                                .append(Component.literal(e.item.getCount() + "× " + e.item.getHoverName().getString())
                                        .withStyle(s -> s.withColor(0x55FF55))));
                    } else {
                        double unitPrice = dynamicAmount(e, new CurrencyAmount(e.currencyId, e.price), true, 1);
                        lines.add(Component.translatable("qshop.gui.buy_price").append(": ")
                                .append(CurrencyDisplays.format(findCurrency(e.currencyId), e.currencyId, unitPrice, false, 0,
                                        currencyName(e.currencyId)))
                                .withStyle(s -> s.withColor(0x55FF55)));
                    }
                }
                case SELL -> {
                    double unitPrice = dynamicAmount(e, new CurrencyAmount(e.currencyId, e.price), false, 1);
                    lines.add(Component.translatable("qshop.gui.sell_price").append(": ")
                            .append(CurrencyDisplays.format(findCurrency(e.currencyId), e.currencyId, unitPrice, false, 0,
                                    currencyName(e.currencyId)))
                            .withStyle(s -> s.withColor(0x55FF55)));
                }
                case BARTER -> {
                    StringBuilder sb = new StringBuilder();
                    for (ItemStack s : e.payItems) {
                        if (sb.length() > 0) {
                            sb.append(" + ");
                        }
                        sb.append(s.getCount()).append("×").append(s.getHoverName().getString());
                    }
                    sb.append(" ⇄ ");
                    boolean first = true;
                    for (ItemStack s : e.rewardItems) {
                        if (!first) {
                            sb.append(" + ");
                        }
                        sb.append(s.getCount()).append("×").append(s.getHoverName().getString());
                        first = false;
                    }
                    lines.add(Component.literal(sb.toString()).withStyle(s -> s.withColor(0x55FF55)));
                }
            }
        }
        appendDynamicTooltipLines(lines, e);
        if (e.globalLimit > 0) {
            lines.add(Component.translatable("qshop.gui.tip_global").append(": " + e.usedGlobal + " / " + e.globalLimit)
                    .withStyle(s -> s.withColor(0xFFFF55)));
        }
        if (e.playerLimit > 0) {
            lines.add(Component.translatable("qshop.gui.tip_player").append(": " + e.usedPlayer + " / " + e.playerLimit)
                    .withStyle(s -> s.withColor(0xFFFF55)));
        }
        if (!e.requiredQuests.isEmpty()) {
            lines.add(Component.translatable("qshop.msg.req_quest").append(": "
                            + String.join(", ", FtbQuestClient.questNames(e.requiredQuests)))
                    .withStyle(s -> s.withColor(0xFFAA55)));
            if (!editMode && !e.requirementsMet) {
                lines.add(Component.translatable("qshop.msg.quest_click_hint")
                        .withStyle(s -> s.withColor(0xFFAA55)));
            }
        }
        if (!e.requiredStages.isEmpty()) {
            lines.add(Component.translatable("qshop.msg.req_stage").append(": " + stageRequirementLabels(e))
                    .withStyle(s -> s.withColor(0xFFAA55)));
        }
        if (!e.commands.isEmpty()) {
            lines.add(Component.translatable("qshop.gui.tip_cmds").append(": ")
                    .append(Component.translatable("qshop.gui.tip_cmd_count", e.commands.size()))
                    .withStyle(s -> s.withColor(0xCCCCCC)));
        }
        renderQShopTooltip(g, lines);
    }

    /** 阶段描述按 requiredStages 的索引对应;缺失或为空时显示阶段原文。 */
    private static String stageRequirementLabels(ClientShopEntry entry) {
        List<String> labels = new ArrayList<>();
        for (int i = 0; i < entry.requiredStages.size(); i++) {
            String stage = entry.requiredStages.get(i);
            String description = i < entry.requiredStageDescriptions.size()
                    ? entry.requiredStageDescriptions.get(i) : "";
            labels.add(description == null || description.isBlank() ? stage : description);
        }
        return String.join(", ", labels);
    }

    /** 悬停价格条:与下方价格条内容一一对应(纯出售显示完整收购价,多货币/多项时逐行换行) */
    private void renderPriceTooltip(GuiGraphics g, int index, int mouseX, int mouseY) {
        ClientShopEntry e = data.entries.get(index);
        if (!e.dynamicQuoteReady) {
            renderQShopTooltip(g, List.of(Component.translatable("qshop.msg.market_syncing")));
            return;
        }
        List<Component> lines = new ArrayList<>();
        if (isPureSell(e)) {
            if (e.rewardCurrencies.size() <= 1) {
                lines.add(Component.translatable("qshop.gui.sell_price").append(": ")
                        .append(formatCurrencyList(e, e.rewardCurrencies, false, false, 0, 1)));
            } else {
                lines.add(Component.translatable("qshop.gui.sell_price").append(":"));
                for (CurrencyAmount ca : mergedCurrencyRows(e.rewardCurrencies)) {
                    lines.add(Component.literal("  ")
                            .append(formatSingleCurrency(e, ca, false, false, 0, 1)));
                }
            }
        } else if (e.payItems.isEmpty() && !e.payCurrencies.isEmpty()) {
            if (e.payCurrencies.size() <= 1) {
                lines.add(Component.translatable("qshop.gui.buy_price").append(": ")
                        .append(formatCurrencyList(e, e.payCurrencies, true, false, 0, 1)));
            } else {
                lines.add(Component.translatable("qshop.gui.buy_price").append(":"));
                for (CurrencyAmount ca : mergedCurrencyRows(e.payCurrencies)) {
                    lines.add(Component.literal("  ")
                            .append(formatSingleCurrency(e, ca, true, false, 0, 1)));
                }
            }
        } else if (!e.payItems.isEmpty() || !e.payCurrencies.isEmpty()) {
            int totalEntries = e.payItems.size() + e.payCurrencies.size();
            if (totalEntries == 1) {
                MutableComponent need = Component.translatable("qshop.gui.need").append(": ");
                if (!e.payItems.isEmpty()) {
                    ItemStack gs = e.payItems.get(0);
                    need.append(gs.getCount() + "× ").append(gs.getHoverName());
                } else {
                    need.append(formatSingleCurrency(e, e.payCurrencies.get(0), true, false, 0, 1));
                }
                lines.add(need);
            } else {
                lines.add(Component.translatable("qshop.gui.need").append(":"));
                for (ItemStack gs : e.payItems) {
                    lines.add(Component.literal("  " + gs.getCount() + "× ").append(gs.getHoverName()));
                }
                for (CurrencyAmount ca : mergedCurrencyRows(e.payCurrencies)) {
                    lines.add(Component.literal("  ")
                            .append(formatSingleCurrency(e, ca, true, false, 0, 1)));
                }
            }
        } else {
            lines.add(Component.translatable("qshop.gui.free"));
        }
        appendDynamicTooltipLines(lines, e);
        renderQShopTooltip(g, lines);
    }

    private Currency displayCurrency() {
        for (Currency c : data.currencies) {
            if (c.id.equals(data.shopCurrency)) {
                return c;
            }
        }
        return data.currencies.isEmpty() ? null : data.currencies.get(0);
    }

    private Currency findCurrency(String id) {
        if (id == null) {
            return null;
        }
        for (Currency c : data.currencies) {
            if (c.id.equals(id)) {
                return c;
            }
        }
        return null;
    }

    private String currencyName(String id) {
        Currency c = findCurrency(id);
        return c != null ? c.displayNameText() : id;
    }

    private static ItemStack cellIcon(ClientShopEntry e) {
        if (!e.displayItem.isEmpty()) {
            return e.displayItem;
        }
        if (e.effectiveType() == ShopEntryType.COMMAND && e.rewardItems.isEmpty()) {
            return new ItemStack(net.minecraft.world.item.Items.COMMAND_BLOCK);
        }
        if (!e.rewardItems.isEmpty()) {
            return e.rewardItems.get(0);
        }
        if (!e.payItems.isEmpty()) {
            return e.payItems.get(0);
        }
        if (!e.commands.isEmpty()) {
            return new ItemStack(net.minecraft.world.item.Items.COMMAND_BLOCK);
        }
        return e.item;
    }
}
