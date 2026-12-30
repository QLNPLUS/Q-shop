package com.qshop.client;

import com.qshop.client.presentation.ShopUi;

import com.qshop.api.CurrencyMath;
import com.qshop.api.DynamicPricingMath;
import com.qshop.config.QShopCommonConfig;
import com.qshop.currency.Currency;
import com.qshop.net.ClientShopEntry;
import com.qshop.net.EditShopPacket;
import com.qshop.net.OpenShopPacket;
import com.qshop.net.QShopNetwork;
import com.qshop.net.ResetDynamicVolumePacket;
import com.qshop.shop.CurrencyAmount;
import com.qshop.shop.DynamicPricing;
import com.qshop.shop.EntryLayoutMode;
import com.qshop.shop.LimitReset;
import com.qshop.shop.ShopCommand;
import com.qshop.shop.ShopEntry;
import com.qshop.shop.ShopEntryType;
import com.qshop.util.QText;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * 交易条目设置界面（{@code TRADE_SETTINGS}，游戏内编辑/新增，仅创造模式）。
 * <p>采用 4 分页结构：交易内容（支持上下滚动，含玩家提供、商店提供物品/货币/指令、格子宽度）、
 * 外观设置、限购与动态价、解锁条件。</p>
 */
public class ShopEditDialog extends QShopScreen {

    private static final int GUI_W = 250;
    private int formWidth(){return ShopSurface.active()?280:GUI_W;}
    private static final int GUI_H = 300;
    private int formHeight(){return ShopSurface.active()?334:GUI_H;}
    private int mastheadExtra(){return ShopSurface.active()?6:0;}
    private int formTop(){return top-mastheadExtra();}
    private static final int MAX_ITEMS_PER_SIDE = 6;
    private static final int MAX_CURRENCIES_PER_SIDE = 3;
    private static final int MAX_COMMANDS = 5;
    private static final int LABEL_X = 12;
    private static final int CONTROL_X = 72;
    private static final int SLOT_START_X = 52;
    private static final int SLOT_SIZE = 20;
    private static final int SLOT_PITCH = 22;

    private static final int TRADE_VIEW_TOP_OFFSET = 39;
    private static final int TRADE_VIEW_BOTTOM_OFFSET = 276;
    private int viewBottomOffset(){return ShopSurface.active()?308:TRADE_VIEW_BOTTOM_OFFSET;}
    private static final int TRADE_VIEW_H = TRADE_VIEW_BOTTOM_OFFSET - TRADE_VIEW_TOP_OFFSET;
    private int tradeViewHeight(){return ShopSurface.active()&&formalBody!=null?ShopAdminForm.height(formalBody):viewBottomOffset()-TRADE_VIEW_TOP_OFFSET;}

    private static final int TAB_TRADE = 0;
    private static final int TAB_DISPLAY = 1;
    private static final int TAB_LIMITS = 2;
    private static final int TAB_REQS = 3;

    private static class CommandData {
        String cmd = "";
        boolean op = false;
        boolean silent = true;
    }

    private static class CurrencyRow {
        String amountStr = "1";
        int currencyIdx = 0;
    }

    private record ScrolledWidget(AbstractWidget widget, int baseY) {
    }

    private final OpenShopPacket data;
    private final int entryIndex;
    private final ClientShopEntry entry;
    private final int backScroll;
    private final boolean backEditMode;

    private int activeTab = TAB_TRADE;

    private final List<ItemStack> payItems = new ArrayList<>();
    private final List<CurrencyRow> payCurrencies = new ArrayList<>();
    private final List<ItemStack> rewardItems = new ArrayList<>();
    private final List<CurrencyRow> rewardCurrencies = new ArrayList<>();
    private EntryLayoutMode layoutMode = EntryLayoutMode.AUTO;

    private String titleStr = "";
    private String descStr = "";
    private ItemStack displayItem = ItemStack.EMPTY;
    private String globalStr = "-1";
    private String playerStr = "-1";
    private LimitReset reset = LimitReset.NEVER;
    private boolean dynEnabled = false;
    private DynamicPricing.CurveMode dynMode = DynamicPricing.CurveMode.STEP;
    private DynamicPricing.Scope dynScope = DynamicPricing.Scope.GLOBAL;
    private DynamicPricing.Direction dynDirection = DynamicPricing.Direction.AUTO;
    private DynamicPricing.CountBy dynCountBy = DynamicPricing.CountBy.UNITS;
    private String dynStepVolumeStr = "1000";
    private String dynStepPercentStr = "5";
    private String dynMinMultStr = "0.1";
    private String dynMaxMultStr = "5";
    private DynamicPricing.ResetMode dynReset = DynamicPricing.ResetMode.FOLLOW_LIMIT;
    private DynamicPricing.RandomInterval dynRandomInterval = DynamicPricing.RandomInterval.MINECRAFT_DAY;
    private String dynRandomVolImpactStr = "0";
    private String quoteSide = "AUTO", quoteCurrency = "";
    private boolean dynRandomV2 = false;
    private String linkedMarketId = "", linkedMarketWeight = "1";
    private int linkFieldsY;
    private final String[] marketInputs = new String[8];
    private static final String[] MARKET_FIELDS = {"reference", "periods", "impact", "grace", "gain", "idle_cap", "period_cap", "total_cap"};

    private void loadMarketConfiguration(DynamicPricing dp) {
        quoteSide = dp.quoteSide;
        quoteCurrency = dp.quoteCurrency;
        dynRandomV2 = dp.randomV2;
        linkedMarketId = dp.marketId;
        linkedMarketWeight = String.valueOf(dp.marketUnitsPerTrade);
        marketInputs[0] = String.valueOf(dp.referenceUnits);
        marketInputs[1] = String.valueOf(dp.maxPeriods);
        marketInputs[2] = String.valueOf(dp.maxImpactPercent);
        marketInputs[3] = String.valueOf(dp.idleGrace);
        marketInputs[4] = String.valueOf(dp.idleGainPercent);
        marketInputs[5] = String.valueOf(dp.idleCapPercent);
        marketInputs[6] = String.valueOf(dp.periodCapPercent);
        marketInputs[7] = String.valueOf(dp.totalCapPercent);
    }

    private void readMarketConfiguration(DynamicPricing dp) {
        dp.quoteSide = quoteSide;
        dp.quoteCurrency = quoteCurrency;
        dp.randomV2 = dynRandomV2;
        dp.marketId = linkedMarketId;
        try { dp.marketUnitsPerTrade = Integer.parseInt(linkedMarketWeight); }
        catch (NumberFormatException ignored) { dp.marketUnitsPerTrade = 0; }
        try { dp.referenceUnits = Long.parseLong(marketInputs[0]); } catch (NumberFormatException ignored) { }
        try { dp.maxPeriods = Integer.parseInt(marketInputs[1]); } catch (NumberFormatException ignored) { }
        try { dp.maxImpactPercent = Double.parseDouble(marketInputs[2]); } catch (NumberFormatException ignored) { }
        try { dp.idleGrace = Integer.parseInt(marketInputs[3]); } catch (NumberFormatException ignored) { }
        try { dp.idleGainPercent = Double.parseDouble(marketInputs[4]); } catch (NumberFormatException ignored) { }
        try { dp.idleCapPercent = Double.parseDouble(marketInputs[5]); } catch (NumberFormatException ignored) { }
        try { dp.periodCapPercent = Double.parseDouble(marketInputs[6]); } catch (NumberFormatException ignored) { }
        try { dp.totalCapPercent = Double.parseDouble(marketInputs[7]); } catch (NumberFormatException ignored) { }
    }

    private boolean validMarketInputs(DynamicPricing normalized) {
        if (!dynEnabled || !dynRandomV2 || dynMode != DynamicPricing.CurveMode.RANDOM) return true;
        try {
            return Long.parseLong(marketInputs[0]) == normalized.referenceUnits
                    && Integer.parseInt(marketInputs[1]) == normalized.maxPeriods
                    && Double.parseDouble(marketInputs[2]) == normalized.maxImpactPercent
                    && Integer.parseInt(marketInputs[3]) == normalized.idleGrace
                    && Double.parseDouble(marketInputs[4]) == normalized.idleGainPercent
                    && Double.parseDouble(marketInputs[5]) == normalized.idleCapPercent
                    && Double.parseDouble(marketInputs[6]) == normalized.periodCapPercent
                    && Double.parseDouble(marketInputs[7]) == normalized.totalCapPercent;
        } catch (NumberFormatException ignored) { return false; }
    }

    private com.qshop.shop.EntryPricingRule previewRule(DynamicPricing dp) {
        return com.qshop.shop.EntryPricingRule.resolve(dp, payItems.size(), buildCurrencyAmounts(payCurrencies),
                rewardItems.size(), buildCurrencyAmounts(rewardCurrencies),
                commands.stream().anyMatch(c -> c.cmd != null && !c.cmd.isBlank()));
    }

    private Component quoteLabel() {
        if ("AUTO".equals(quoteSide)) return Component.translatable("qshop.gui.quote.auto");
        return Component.translatable("PAY".equals(quoteSide) ? "qshop.gui.quote.pay" : "qshop.gui.quote.reward", quoteCurrency);
    }

    private record QuoteOption(String side, String currency) { }
    private void nextQuote() {
        List<QuoteOption> choices = new ArrayList<>();
        choices.add(new QuoteOption("AUTO", ""));
        for (CurrencyAmount c : buildCurrencyAmounts(payCurrencies)) {
            QuoteOption q = new QuoteOption("PAY", c.currencyId());
            if (!choices.contains(q)) choices.add(q);
        }
        for (CurrencyAmount c : buildCurrencyAmounts(rewardCurrencies)) {
            QuoteOption q = new QuoteOption("REWARD", c.currencyId());
            if (!choices.contains(q)) choices.add(q);
        }
        QuoteOption next = choices.get((choices.indexOf(new QuoteOption(quoteSide, quoteCurrency)) + 1) % choices.size());
        quoteSide = next.side();
        quoteCurrency = next.currency();
        rebuild();
    }

    private String questsStr = "";
    private String stagesStr = "";
    private String stageDescriptionsStr = "";
    private boolean showWhenRequirementsNotMet = false;
    private boolean closeBeforeCommands;
    private final List<CommandData> commands = new ArrayList<>();

    // ---- 交易分页滚动状态 ----
    private final List<AbstractWidget> fixedWidgets = new ArrayList<>();
    private final List<ScrolledWidget> tradeScrolledWidgets = new ArrayList<>();
    private int tradeScroll = 0;
    private int tradeContentHeight = 0;
    private int maxTradeScroll = 0;
    private boolean draggingTradeScrollbar = false;
    private boolean pendingFocusLastCommand = false;
    private EditBox lastCommandBox = null;

    // 交易分页各段相对 TRADE_VIEW_TOP 的纵向坐标
    private int payHeaderRelY;
    private int payItemsRelY;
    private int payCurRelY;
    private int div1RelY;
    private int shopHeaderRelY;
    private int rewItemsRelY;
    private int rewCurRelY;
    private int cmdHeaderRelY;
    private int div2RelY;
    private int layoutRelY;
    private int hintRelY;

    private int left;
    private int top;

    public ShopEditDialog(OpenShopPacket data, int entryIndex, int backScroll, boolean backEditMode) {
        this(data, entryIndex, backScroll, backEditMode, false);
    }

    /** Opens the full editor with blank defaults for creating a new entry. */
    public ShopEditDialog(OpenShopPacket data, int backScroll, boolean backEditMode) {
        this(data, -1, backScroll, backEditMode, true);
    }

    private ShopEditDialog(OpenShopPacket data, int entryIndex, int backScroll, boolean backEditMode,
                           boolean adding) {
        super(Component.translatable("qshop.gui.edit_title"));
        this.data = data;
        this.backScroll = backScroll;
        this.backEditMode = backEditMode;

        loadMarketConfiguration(new DynamicPricing());
        if (adding) {
            this.entry = new ClientShopEntry();
            this.entry.type = ShopEntryType.BUY;
            this.entry.currencyId = data.shopCurrency;
            this.entryIndex = -1;
            if (!data.currencies.isEmpty()) {
                CurrencyRow row = new CurrencyRow();
                row.amountStr = "1";
                row.currencyIdx = currencyIndexOf(data.shopCurrency);
                this.payCurrencies.add(row);
            }
        } else {
            this.entry = data.entries.get(entryIndex);
            this.entryIndex = this.entry.serverIndex >= 0 ? this.entry.serverIndex : entryIndex;
            this.titleStr = entry.displayName == null ? "" : entry.displayName;
            this.descStr = entry.description == null ? "" : entry.description;
            this.displayItem = entry.displayItem.copy();
            for (ItemStack s : entry.payItems) {
                if (!s.isEmpty()) this.payItems.add(s.copy());
            }
            for (CurrencyAmount ca : entry.payCurrencies) {
                if (ca.isValid()) this.payCurrencies.add(rowFrom(ca));
            }
            for (ItemStack s : entry.rewardItems) {
                if (!s.isEmpty()) this.rewardItems.add(s.copy());
            }
            for (CurrencyAmount ca : entry.rewardCurrencies) {
                if (ca.isValid()) this.rewardCurrencies.add(rowFrom(ca));
            }
            this.layoutMode = entry.layoutMode == null ? EntryLayoutMode.AUTO : entry.layoutMode;
            this.globalStr = String.valueOf(entry.globalLimit);
            this.playerStr = String.valueOf(entry.playerLimit);
            this.reset = LimitReset.fromName(entry.resetName);
            if (entry.dynamicPricing != null) {
                DynamicPricing dp = entry.dynamicPricing;
                this.dynEnabled = dp.enabled;
                loadMarketConfiguration(dp);
                this.dynMode = dp.mode == null ? DynamicPricing.CurveMode.STEP : dp.mode;
                this.dynScope = dp.scope == null ? DynamicPricing.Scope.GLOBAL : dp.scope;
                this.dynDirection = dp.direction == null ? DynamicPricing.Direction.AUTO : dp.direction;
                this.dynCountBy = DynamicPricing.CountBy.UNITS;
                this.dynStepVolumeStr = String.valueOf(Math.max(1L, dp.stepVolume));
                this.dynStepPercentStr = CurrencyMath.formatNumber(dp.stepPercent, 2);
                this.dynMinMultStr = CurrencyMath.formatNumber(dp.minMultiplier, 4);
                this.dynMaxMultStr = CurrencyMath.formatNumber(dp.maxMultiplier, 4);
                this.dynReset = dp.reset == null ? DynamicPricing.ResetMode.FOLLOW_LIMIT : dp.reset;
                this.dynRandomInterval = dp.randomInterval == null
                        ? DynamicPricing.RandomInterval.MINECRAFT_DAY : dp.randomInterval;
                this.dynRandomVolImpactStr = CurrencyMath.formatNumber(dp.randomVolumeImpactPercent, 2);
            }
            for (ShopCommand sc : entry.commands) {
                CommandData cd = new CommandData();
                cd.cmd = sc.command;
                cd.op = sc.op;
                cd.silent = sc.silent;
                this.commands.add(cd);
            }
            // 编辑尚无指令文本的 COMMAND 占位条目时预置一行输入框,方便直接补填指令
            if (entry.type == ShopEntryType.COMMAND && this.commands.isEmpty()) {
                this.commands.add(new CommandData());
            }
            this.questsStr = String.join(",", entry.requiredQuests);
            this.stagesStr = String.join(",", entry.requiredStages);
            this.stageDescriptionsStr = String.join(",", entry.requiredStageDescriptions);
            this.showWhenRequirementsNotMet = entry.showWhenRequirementsNotMet;
            this.closeBeforeCommands = entry.closeBeforeCommands;
        }
    }

    private CurrencyRow rowFrom(CurrencyAmount ca) {
        CurrencyRow r = new CurrencyRow();
        r.currencyIdx = currencyIndexOf(ca.currencyId());
        int dec = currencyDecimals(r.currencyIdx);
        r.amountStr = CurrencyMath.formatNumber(ca.amount(), dec);
        return r;
    }

    private int currencyIndexOf(String id) {
        if (id != null) {
            for (int i = 0; i < data.currencies.size(); i++) {
                if (data.currencies.get(i).id.equals(id)) {
                    return i;
                }
            }
        }
        return 0;
    }

    private int currencyDecimals(int idx) {
        if (data.currencies.isEmpty() || idx < 0 || idx >= data.currencies.size()) {
            return QShopCommonConfig.enableDecimalCurrency() ? CurrencyMath.DEFAULT_DECIMALS : 0;
        }
        return data.currencies.get(idx).decimals;
    }

    private String currencyIdAt(int idx) {
        if (data.currencies.isEmpty()) {
            return data.shopCurrency == null ? "" : data.shopCurrency;
        }
        int safe = Math.max(0, Math.min(idx, data.currencies.size() - 1));
        return data.currencies.get(safe).id;
    }

    private Component currencyLabelAt(int idx) {
        if (data.currencies.isEmpty()) {
            return Component.literal(data.shopCurrency == null ? "" : data.shopCurrency);
        }
        int safe = Math.max(0, Math.min(idx, data.currencies.size() - 1));
        Currency c = data.currencies.get(safe);
        String label = c.hasSymbol() ? c.displayNameText() + " (" + c.symbol + ")" : c.displayNameText();
        return Component.literal(this.font.plainSubstrByWidth(label, 76));
    }

    private ShopEntryType derivedType() {
        boolean hasCmd = !commands.isEmpty();
        boolean hasPayItems = !payItems.isEmpty();
        boolean hasPayCur = hasValidCurrency(payCurrencies);
        boolean hasRewItems = !rewardItems.isEmpty();
        boolean hasRewCur = hasValidCurrency(rewardCurrencies);
        return ShopEntry.deriveType(hasPayItems, hasPayCur, hasRewItems, hasRewCur, hasCmd);
    }

    private static boolean hasValidCurrency(List<CurrencyRow> rows) {
        for (CurrencyRow r : rows) {
            if (parseDoubleSafe(r.amountStr) > CurrencyMath.EPSILON) {
                return true;
            }
        }
        return false;
    }

    private static double parseDoubleSafe(String raw) {
        if (raw == null || raw.isBlank()) return 0D;
        try {
            double v = Double.parseDouble(raw.trim());
            return Double.isFinite(v) && v > 0D ? v : 0D;
        } catch (NumberFormatException ignored) {
            return 0D;
        }
    }

    private ShopAdminForm formal;
    private ShopSurfaceLayout.Clip formalBody;
    private int[] formalTabs,formalTools;
    private double formalScale=Double.NaN;
    private int formalSignature;
    private static final int[] FORM_SPEC={312,368,246,16,2,44,1,110},FORM_ROWS={16},FORM_GAPS={0};
    private record EditorPlan(ShopAdminForm frame,ShopSurfaceLayout.Clip body,int[] tabs,int[] tools){}
    private EditorPlan planEditor(double scale){
        var f=ShopAdminForm.fit(width,height,scale,FORM_SPEC,FORM_ROWS,FORM_GAPS,0,true);if(f==null)return null;
        // Native trade/currency/slot rows have real 14–22 logical-unit heights.
        // Fit a safe local coefficient rather than shrink the shared 18px body.
        if(f.bodyCap()>13)return null;
        String[] keys={"qshop.gui.edit_tab_trade","qshop.gui.edit_tab_display","qshop.gui.edit_tab_limits","qshop.gui.edit_tab_reqs"};
        int min=1;for(String key:keys)min=Math.max(min,ShopUi.textWidth(Component.translatable(key),"body",scale)+2*f.gap());
        var tabs=f.row(0);var tabRects=ShopUi.fillPeers(tabs.x0(),tabs.y0(),ShopAdminForm.width(tabs),ShopAdminForm.height(tabs),4,f.gap(),min);
        if(tabRects==null||tabRects.length!=16)return null;
        var b=f.body();int y=tabs.y1()+f.section();if(b.y1()-y<110)return null;
        var body=ShopSurfaceLayout.Clip.box(b.x0(),y,ShopAdminForm.width(b),b.y1()-y);
        int type=1;for(ShopEntryType t:ShopEntryType.values())type=Math.max(type,ShopUi.textWidth(Component.translatable("qshop.type."+t.name()),"body",scale));
        var header=f.title();int[] tools=f.trailing(32,new int[]{16,type},new int[]{16,f.controlH()});
        if(tools==null||tools.length!=12||!f.titleFits(width,height,scale,Component.translatable(entryIndex<0?"qshop.gui.add":"qshop.gui.edit_title"),java.util.Arrays.copyOfRange(tools,4,12)))return null;return new EditorPlan(f,body,tabRects,tools);
    }
    private void commitEditor(EditorPlan p,double scale){
        formal=p.frame();formalBody=p.body();formalTabs=p.tabs();formalTools=p.tools();formalScale=scale;formalSignature=ShopAdminForm.signature();
        // Domain-owned slot pitch/index and existing editor coordinates are
        // retained relative to the newly committed common body content origin.
        left=formalBody.x0()-LABEL_X;top=formalBody.y0()-TRADE_VIEW_TOP_OFFSET;
    }
    private int editorX(){return ShopSurface.active()&&formalBody!=null?formalBody.x0():left+6;}
    private int editorRight(){return ShopSurface.active()&&formalBody!=null?formalBody.x1():left+formWidth()-6;}
    private int editorW(){return editorRight()-editorX();}
    private ShopSurfaceLayout.Clip editorRail(){
        var r=formal.scrollLane();return ShopSurfaceLayout.Clip.box(r.x0(),tradeViewTop(),ShopAdminForm.width(r),tradeViewHeight());
    }
    @Override protected int[] qshopGlassRects(){return ShopSurface.active()&&formal!=null?ShopAdminForm.pack(formal.frame()):super.qshopGlassRects();}
    @Override protected void resolveContentGeometry(double scale){
        if(!ShopSurface.active()||formal==null||draggingTradeScrollbar)return;
        boolean changed=formalSignature!=ShopAdminForm.signature();if(!changed&&scale==formalScale)return;
        var next=planEditor(scale);
        if(next==null&&changed){
            double fitted=ShopUi.nearestFittingScale(scale,QShopScreenInput.scaleBounds().maximum(),candidate->planEditor(candidate)!=null);
            if(Double.isFinite(fitted)){com.qshop.config.QShopCommonConfig.setGuiScale(fitted);scale=QShopScreenInput.renderScale();next=planEditor(scale);}
        }
        if(next==null){com.qshop.config.QShopCommonConfig.setGuiScale(formalScale);return;}
        List<EditBox> before=collectBoxes();int focused=-1,cursor=0;String highlight="",value="";
        for(int i=0;i<before.size();i++)if(before.get(i).isFocused()){focused=i;cursor=before.get(i).getCursorPosition();highlight=before.get(i).getHighlighted();value=before.get(i).getValue();break;}
        int previousScroll=tradeScroll;commitEditor(next,scale);rebuild();tradeScroll=Mth.clamp(previousScroll,0,maxTradeScroll);applyTradeScrollPositions();
        List<EditBox> after=collectBoxes();if(focused>=0&&focused<after.size()){
            var field=after.get(focused);if(field.getValue().equals(value)){
                field.setCursorPosition(Math.min(cursor,value.length()));int anchor=cursor;
                if(!highlight.isEmpty()&&cursor>=highlight.length()&&value.regionMatches(cursor-highlight.length(),highlight,0,highlight.length()))anchor=cursor-highlight.length();
                else if(!highlight.isEmpty()&&cursor+highlight.length()<=value.length()&&value.regionMatches(cursor,highlight,0,highlight.length()))anchor=cursor+highlight.length();
                field.setHighlightPos(anchor);setFocused(field);field.setFocused(true);
            }
        }
    }
    private void drawEditorRail(GuiGraphics g){
        var r=editorRail();int w=ShopAdminForm.width(r),h=ShopAdminForm.height(r);
        var knob=ShopUi.scrollThumb(r.x0(),r.y0(),w,h,h,h+maxTradeScroll,tradeScroll,QShopScreenInput.renderScale());
        if(knob!=null&&knob.length==4){
            ShopSurface.surface(g,"track",r.x0(),r.y0(),w,h,0);
            ShopSurface.surface(g,"thumb",knob[0],knob[1],knob[2],knob[3],draggingTradeScrollbar?ShopUi.PRESSED:0);
        }
    }
    @Override
    protected int qshopContentWidth() {
        return ShopSurface.active()?FORM_SPEC[0]:formWidth();
    }

    @Override
    protected int qshopContentHeight() {
        return ShopSurface.active()?FORM_SPEC[1]:formHeight()+mastheadExtra();
    }

    @Override
    protected void init() {
        ShopUi.retryWorkspace(this);formal=null;formalBody=null;formalScale=Double.NaN;
        if(ShopSurface.active()){
            double scale=QShopScreenInput.renderScale();var plan=planEditor(scale);
            if(plan==null){
                double fitted=ShopUi.nearestFittingScale(scale,QShopScreenInput.scaleBounds().maximum(),candidate->planEditor(candidate)!=null);
                if(Double.isFinite(fitted)){com.qshop.config.QShopCommonConfig.setGuiScale(fitted);scale=QShopScreenInput.renderScale();plan=planEditor(scale);}
            }
            if(plan==null)ShopUi.rejectWorkspace(this);else commitEditor(plan,scale);
        }
        ShopLayoutDebug.beginScreen(ShopLayoutDebug.DebugScreen.TRADE_SETTINGS);
        if(formal==null){left=(width-formWidth())/2;top=(height-qshopContentHeight())/2+mastheadExtra();}
        rebuild();
    }

    private int tradeViewTop() {
        return ShopSurface.active()&&formalBody!=null?formalBody.y0():top+TRADE_VIEW_TOP_OFFSET;
    }

    private int tradeViewBottom() {
        return ShopSurface.active()&&formalBody!=null?formalBody.y1():top+viewBottomOffset();
    }

    private void back() {
        Minecraft.getInstance().setScreen(new ShopScreen(data, backScroll, backEditMode, data.activeTab));
    }

    private void openPicker(Consumer<ItemStack> setter) {
        Minecraft.getInstance().setScreen(new ItemPickerScreen(this, stack -> {
            setter.accept(stack);
            rebuild();
        }));
    }

    private void openNbtEditor(ItemStack stack, Consumer<ItemStack> setter) {
        Minecraft.getInstance().setScreen(new ItemNbtScreen(this, stack, s -> {
            setter.accept(s);
            rebuild();
        }));
    }

    private <T extends AbstractWidget> T addFixedWidget(T w) {
        fixedWidgets.add(w);
        return addRenderableWidget(w);
    }

    private <T extends AbstractWidget> T addScrolledWidget(T w) {
        tradeScrolledWidgets.add(new ScrolledWidget(w, w.getY()));
        return addWidget(w);
    }

    private void applyTradeScrollPositions() {
        tradeScroll = Mth.clamp(tradeScroll, 0, maxTradeScroll);
        for (ScrolledWidget sw : tradeScrolledWidgets) {
            sw.widget().setY(sw.baseY() - tradeScroll);
        }
    }

    private void rebuild() {
        this.clearWidgets();
        fixedWidgets.clear();
        tradeScrolledWidgets.clear();
        lastCommandBox = null;
        draggingTradeScrollbar = false;

        // ---- 顶部 4 分页标签(使用独立材质 edit_tab*.png,材质包可直接替换) ----
        String[] tabKeys = {
                "qshop.gui.edit_tab_trade",
                "qshop.gui.edit_tab_display",
                "qshop.gui.edit_tab_limits",
                "qshop.gui.edit_tab_reqs"
        };
        for (int i = 0; i < tabKeys.length; i++) {
            final int tabIdx = i;
            var tabButton=addFixedWidget(new EditTabButton(left+10+i*(ShopSurface.active()?(formWidth()-20)/4:58),top+22,ShopSurface.active()?(formWidth()-20)/4-2:56,14,
                    Component.translatable(tabKeys[i]), activeTab == tabIdx, () -> {
                if (activeTab != tabIdx) {
                    activeTab = tabIdx;
                    tradeScroll = 0;
                    rebuild();
                }
            }));
            if(ShopSurface.active()&&formal!=null)ShopAdminForm.place(tabButton,ShopViewport.rect(formalTabs,4*i));
        }

        switch (activeTab) {
            case TAB_TRADE -> buildTradeTab();
            case TAB_DISPLAY -> buildDisplayTab();
            case TAB_LIMITS -> buildLimitsTab();
            case TAB_REQS -> buildReqsTab();
        }

        // 固定底部保存/取消按钮
        int btnY=top+(ShopSurface.active()?formHeight()-24:280);
        var saveBtn=addFixedWidget(new QButton(left+12,btnY,ShopSurface.active()?(formWidth()-30)/2:110,16,
                Component.translatable("qshop.gui.save"), b -> save()));
        var cancelBtn=addFixedWidget(new QButton(left+(ShopSurface.active()?18+(formWidth()-30)/2:128),btnY,ShopSurface.active()?(formWidth()-30)/2:110,16,
                Component.translatable("qshop.gui.cancel"), b -> back()));

        if(ShopSurface.active()&&formal!=null){ShopAdminForm.place(saveBtn,formal.action(0));ShopAdminForm.place(cancelBtn,formal.action(1));}
        if (activeTab == TAB_TRADE && pendingFocusLastCommand) {
            pendingFocusLastCommand = false;
            if (lastCommandBox != null) {
                // 自动滚到新增指令行可见位置并聚焦输入框
                int desiredBottom = (lastCommandBox.getY() + tradeScroll - tradeViewTop()) + 20;
                if (desiredBottom > tradeViewHeight()) {
                    tradeScroll = Mth.clamp(desiredBottom - tradeViewHeight(), 0, maxTradeScroll);
                }
                applyTradeScrollPositions();
                for (EditBox b : collectBoxes()) {
                    b.setFocused(false);
                }
                lastCommandBox.setFocused(true);
            }
        }
    }

    private void buildTradeTab() {
        int viewTop = tradeViewTop();
        int relY = 3;

        // ---- 玩家提供 ----
        payHeaderRelY = relY;
        relY += 11;
        payItemsRelY = relY;
        relY += 24;
        payCurRelY = relY;
        relY = buildCurrencyRowsScrolled(payCurrencies, viewTop, relY);

        div1RelY = relY + 3;
        relY += 9;

        // ---- 商店提供(物品 + 货币 + 指令) ----
        shopHeaderRelY = relY;
        relY += 11;
        rewItemsRelY = relY;
        relY += 24;
        rewCurRelY = relY;
        relY = buildCurrencyRowsScrolled(rewardCurrencies, viewTop, relY);

        // 指令行直接归属在"商店提供"下方,支持滚动容纳多条指令
        cmdHeaderRelY = relY + 2;
        if (commands.size() < MAX_COMMANDS) {
            addScrolledWidget(new QButton(left + SLOT_START_X, viewTop + cmdHeaderRelY, 78, 14,
                    Component.translatable("qshop.gui.add_command"), b -> {
                if (commands.size() < MAX_COMMANDS) {
                    commands.add(new CommandData());
                    pendingFocusLastCommand = true;
                    rebuild();
                }
            }));
        }
        relY = cmdHeaderRelY + 18;
        for (int i = 0; i < commands.size() && i < MAX_COMMANDS; i++) {
            final int idx = i;
            CommandData cd = commands.get(i);
            int y = viewTop + relY;
            EditBox cmdBox = addScrolledWidget(stateBox(left + LABEL_X, y, 96, 300, cd.cmd, s -> cd.cmd = s));
            lastCommandBox = cmdBox;
            addScrolledWidget(new QCheckbox(left + 112, y,
                    Component.translatable("qshop.gui.op"), cd.op, v -> cd.op = v));
            addScrolledWidget(new QCheckbox(left + 158, y,
                    Component.translatable("qshop.gui.silent"), cd.silent, v -> cd.silent = v));
            addScrolledWidget(new QIconButton(left + 218, y + 1, ShopTextures.Icon.MINUS, () -> {
                commands.remove(idx);
                rebuild();
            }));
            relY += 18;
        }

        if (!commands.isEmpty()) {
            addScrolledWidget(new QCheckbox(left + LABEL_X, viewTop + relY,
                    Component.translatable("qshop.gui.close_before_commands"), closeBeforeCommands,
                    value -> closeBeforeCommands = value));
            relY += 18;
        }
        div2RelY = relY + 2;
        relY += 8;

        // ---- 格子宽度模式 & 操作提示 ----
        layoutRelY = relY;
        addScrolledWidget(new QButton(left + 76, viewTop + layoutRelY, 154, 14,
                layoutModeText(), b -> {
            layoutMode = layoutMode.next();
            b.setMessage(layoutModeText());
        }));
        relY += 18;
        hintRelY = relY;
        relY += 12;

        tradeContentHeight = relY + 4;
        maxTradeScroll = Math.max(0, tradeContentHeight - tradeViewHeight());
        applyTradeScrollPositions();
    }

    private int buildCurrencyRowsScrolled(List<CurrencyRow> rows, int viewTop, int startRelY) {
        int relY = startRelY;
        for (int i = 0; i < rows.size() && i < MAX_CURRENCIES_PER_SIDE; i++) {
            final int idx = i;
            CurrencyRow row = rows.get(i);
            int y = viewTop + relY;
            int dec = currencyDecimals(row.currencyIdx);
            addScrolledWidget(stateBox(left + SLOT_START_X, y, 60, 14,
                    CurrencyMath.priceInputRegex(dec), row.amountStr, s -> row.amountStr = s));
            addScrolledWidget(new QButton(left + SLOT_START_X + 64, y, 86, 14,
                    currencyLabelAt(row.currencyIdx), b -> {
                if (!data.currencies.isEmpty()) {
                    row.currencyIdx = (row.currencyIdx + 1) % data.currencies.size();
                    double parsed = parseDoubleSafe(row.amountStr);
                    if (parsed > 0D) {
                        row.amountStr = CurrencyMath.formatNumber(parsed, currencyDecimals(row.currencyIdx));
                    }
                    rebuild();
                }
            }));
            addScrolledWidget(new QIconButton(left + SLOT_START_X + 154, y + 1,
                    ShopTextures.Icon.MINUS, () -> {
                rows.remove(idx);
                rebuild();
            }));
            relY += 17;
        }
        if (rows.size() < MAX_CURRENCIES_PER_SIDE && !data.currencies.isEmpty()) {
            addScrolledWidget(new QButton(left + SLOT_START_X, viewTop + relY, 82, 14,
                    Component.translatable("qshop.gui.add_currency"), b -> {
                CurrencyRow row = new CurrencyRow();
                row.amountStr = "1";
                row.currencyIdx = nextUnusedCurrencyIndex(rows);
                rows.add(row);
                rebuild();
            }));
            relY += 17;
        }
        return relY;
    }

    private int nextUnusedCurrencyIndex(List<CurrencyRow> existing) {
        for (int i = 0; i < data.currencies.size(); i++) {
            boolean used = false;
            for (CurrencyRow r : existing) {
                if (r.currencyIdx == i) {
                    used = true;
                    break;
                }
            }
            if (!used) return i;
        }
        return currencyIndexOf(data.shopCurrency);
    }

    private Component layoutModeText() {
        return Component.translatable("qshop.layout." + layoutMode.name());
    }

    private void buildDisplayTab() {
        addFixedWidget(stateBox(left + CONTROL_X, top + 45, 166, 64, titleStr, s -> titleStr = s));
        addFixedWidget(stateBox(left + CONTROL_X, top + 65, 166, 200, descStr, s -> descStr = s));

        // 展示物品操作按钮
        int dy = top + 87;
        addFixedWidget(new QButton(left + 94, dy, 46, 14,
                Component.translatable("qshop.gui.select"), b -> openPicker(s -> displayItem = s)));
        if (!displayItem.isEmpty()) {
            addFixedWidget(new QButton(left + 144, dy, 46, 14,
                    Component.translatable("qshop.gui.edit_item"), b -> openNbtEditor(displayItem, s -> {
                displayItem = s;
                rebuild();
            })));
        }
        addFixedWidget(new QButton(left + 194, dy, 44, 14,
                Component.translatable("qshop.gui.clear"), b -> {
            displayItem = ItemStack.EMPTY;
            rebuild();
        }));
    }

    private boolean isScrollableTab() {
        return activeTab == TAB_TRADE || activeTab == TAB_LIMITS;
    }

    private void buildLimitsTab() {
        int viewTop = tradeViewTop();
        addScrolledWidget(stateBox(left + CONTROL_X, viewTop + 5, 54, 7, "-?\\d{0,7}", globalStr, s -> globalStr = s));
        addScrolledWidget(stateBox(left + 182, viewTop + 5, 50, 7, "-?\\d{0,7}", playerStr, s -> playerStr = s));
        addScrolledWidget(new QButton(left + CONTROL_X, viewTop + 25, 160, 14,
                Component.translatable("qshop.reset." + reset.name()), b -> {
            LimitReset[] values = LimitReset.values();
            reset = values[(reset.ordinal() + 1) % values.length];
            b.setMessage(Component.translatable("qshop.reset." + reset.name()));
        }));

        // ---- 动态定价设置 ----
        addScrolledWidget(new QCheckbox(left + LABEL_X, viewTop + 52,
                Component.translatable("qshop.gui.dynamic_enable"), dynEnabled, v -> {
            dynEnabled = v;
            rebuild();
        }));
        if (!dynEnabled && linkedMarketId.isBlank()) {
            linkFieldsY = 96;
            addLinkedFields(viewTop);
            tradeContentHeight = 140;
            maxTradeScroll = Math.max(0, tradeContentHeight - tradeViewHeight());
            applyTradeScrollPositions();
            return;
        }
        addScrolledWidget(new QButton(left + 58, viewTop + 72, 58, 14,
                Component.translatable("qshop.dynamic.mode." + dynMode.name()), b -> {
            DynamicPricing.CurveMode[] vals = DynamicPricing.CurveMode.values();
            dynMode = vals[(dynMode.ordinal() + 1) % vals.length];
            if (dynMode == DynamicPricing.CurveMode.RANDOM && "5".equals(dynStepPercentStr)) {
                dynStepPercentStr = "15";
            }
            rebuild();
        }));
        if (dynMode == DynamicPricing.CurveMode.RANDOM) {
            addScrolledWidget(new QButton(left + 170, viewTop + 72, 62, 14,
                    Component.translatable("qshop.dynamic.interval." + dynRandomInterval.name()), b -> {
                DynamicPricing.RandomInterval[] vals = DynamicPricing.RandomInterval.values();
                dynRandomInterval = vals[(dynRandomInterval.ordinal() + 1) % vals.length];
                b.setMessage(Component.translatable("qshop.dynamic.interval." + dynRandomInterval.name()));
            }));
        } else {
            addScrolledWidget(new QButton(left + 170, viewTop + 72, 62, 14,
                    Component.translatable("qshop.dynamic.scope." + dynScope.name()), b -> {
                DynamicPricing.Scope[] vals = DynamicPricing.Scope.values();
                dynScope = vals[(dynScope.ordinal() + 1) % vals.length];
                b.setMessage(Component.translatable("qshop.dynamic.scope." + dynScope.name()));
            }));
        }
        addScrolledWidget(new QButton(left + CONTROL_X, viewTop + 92, 160, 14,
                Component.translatable("qshop.dynamic.dir." + dynDirection.name()), b -> {
            DynamicPricing.Direction[] vals = DynamicPricing.Direction.values();
            dynDirection = vals[(dynDirection.ordinal() + 1) % vals.length];
            b.setMessage(Component.translatable("qshop.dynamic.dir." + dynDirection.name()));
        }));

        if (dynMode == DynamicPricing.CurveMode.RANDOM) {
            addScrolledWidget(stateBox(left + CONTROL_X, viewTop + 114, 160, 8, "\\d{0,4}(\\.\\d{0,2})?",
                    dynStepPercentStr, s -> dynStepPercentStr = s));
            // 交易量影响参数:每累计 stepVolume 次交易额外推动价格 ±randomVolumeImpactPercent%
            addScrolledWidget(stateBox(left + 58, viewTop + 136, 58, 12, "\\d{0,12}",
                    dynStepVolumeStr, s -> dynStepVolumeStr = s));
            addScrolledWidget(stateBox(left + 170, viewTop + 136, 62, 8, "\\d{0,4}(\\.\\d{0,2})?",
                    dynRandomVolImpactStr, s -> dynRandomVolImpactStr = s));
            addScrolledWidget(stateBox(left + 58, viewTop + 158, 58, 8, "\\d{0,3}(\\.\\d{0,4})?",
                    dynMinMultStr, s -> dynMinMultStr = s));
            addScrolledWidget(stateBox(left + 170, viewTop + 158, 62, 9, "\\d{0,4}(\\.\\d{0,4})?",
                    dynMaxMultStr, s -> dynMaxMultStr = s));
        } else {
            addScrolledWidget(stateBox(left + 58, viewTop + 114, 58, 12, "\\d{0,12}",
                    dynStepVolumeStr, s -> dynStepVolumeStr = s));
            addScrolledWidget(stateBox(left + 170, viewTop + 114, 62, 8, "\\d{0,4}(\\.\\d{0,2})?",
                    dynStepPercentStr, s -> dynStepPercentStr = s));
            addScrolledWidget(stateBox(left + 58, viewTop + 136, 58, 8, "\\d{0,3}(\\.\\d{0,4})?",
                    dynMinMultStr, s -> dynMinMultStr = s));
            addScrolledWidget(stateBox(left + 170, viewTop + 136, 62, 9, "\\d{0,4}(\\.\\d{0,4})?",
                    dynMaxMultStr, s -> dynMaxMultStr = s));
            addScrolledWidget(new QButton(left + CONTROL_X, viewTop + 158, 160, 14,
                    Component.translatable("qshop.dynamic.reset." + dynReset.name()), b -> {
                DynamicPricing.ResetMode[] vals = DynamicPricing.ResetMode.values();
                dynReset = vals[(dynReset.ordinal() + 1) % vals.length];
                b.setMessage(Component.translatable("qshop.dynamic.reset." + dynReset.name()));
            }));
        }

        String resetBtnKey = dynMode == DynamicPricing.CurveMode.RANDOM
                ? "qshop.gui.dynamic_reset_market_btn" : "qshop.gui.dynamic_reset_btn";
        QButton resetVolBtn = new QButton(left + 172, viewTop + 178, 60, 14,
                Component.translatable(resetBtnKey), b -> {
            if (entryIndex >= 0) {
                QShopNetwork.sendToServer(new ResetDynamicVolumePacket(data.shopId, data.activeTab, entryIndex));
                entry.dynamicVolume = 0L;
                entry.dynamicMarketMultiplier = 1.0D;
                entry.dynamicPriceHistory.clear();
            }
        });
        resetVolBtn.active = entryIndex >= 0 && linkedMarketId.isBlank();
        addScrolledWidget(resetVolBtn);

        addScrolledWidget(new QButton(left + 76, viewTop + 258, 156, 14, quoteLabel(), b -> nextQuote()));
        tradeContentHeight = 282;
        if (dynMode == DynamicPricing.CurveMode.RANDOM) {
            addScrolledWidget(new QCheckbox(left + LABEL_X, viewTop + 281,
                    Component.translatable("qshop.gui.market_v2"), dynRandomV2, value -> {
                        dynRandomV2 = value; rebuild();
                    }));
            tradeContentHeight = 306;
            if (dynRandomV2) {
                for (int i = 0; i < MARKET_FIELDS.length; i++) {
                    final int index = i;
                    boolean integer = i == 0 || i == 1 || i == 3;
                    addScrolledWidget(stateBox(left + 155, viewTop + 306 + i * 20, 77, 18,
                            integer ? "[0-9]{0,18}" : "[0-9]{0,10}([.][0-9]{0,8})?",
                            marketInputs[i], value -> marketInputs[index] = value));
                }
                tradeContentHeight = 310 + MARKET_FIELDS.length * 20;
            }
        }
        linkFieldsY = tradeContentHeight + 6;
        addLinkedFields(viewTop);
        tradeContentHeight = linkFieldsY + 47;
        maxTradeScroll = Math.max(0, tradeContentHeight - tradeViewHeight());
        applyTradeScrollPositions();
    }

    private void addLinkedFields(int top) {
        addScrolledWidget(stateBox(left + 98, top + linkFieldsY, 134, 96, "[a-z0-9_.:/-]{0,96}",
                linkedMarketId, value -> linkedMarketId = value));
        addScrolledWidget(stateBox(left + 161, top + linkFieldsY + 20, 71, 7, "[0-9]{0,7}",
                linkedMarketWeight, value -> linkedMarketWeight = value));
    }

    private DynamicPricing buildDynamicPricing() {
        DynamicPricing dp = new DynamicPricing();
        dp.enabled = dynEnabled;
        readMarketConfiguration(dp);
        dp.mode = dynMode;
        dp.scope = dynScope;
        dp.direction = dynDirection;
        dp.countBy = DynamicPricing.CountBy.UNITS;
        try {
            dp.stepVolume = Math.max(1L, Long.parseLong(dynStepVolumeStr.trim()));
        } catch (Exception ignored) {
            dp.stepVolume = 1000L;
        }
        dp.stepPercent = parseDoubleSafe(dynStepPercentStr);
        dp.randomVolumeImpactPercent = parseDoubleSafe(dynRandomVolImpactStr);
        double minM = parseDoubleSafe(dynMinMultStr);
        dp.minMultiplier = minM > 0D ? minM : 0.1D;
        double maxM = parseDoubleSafe(dynMaxMultStr);
        dp.maxMultiplier = maxM > 0D ? maxM : 5.0D;
        dp.reset = dynReset;
        dp.randomInterval = dynRandomInterval;
        dp.sanitize();
        return dp;
    }

    private void buildReqsTab() {
        addFixedWidget(stateBox(left + CONTROL_X, top + 45, 166, 200, questsStr, s -> questsStr = s));
        addFixedWidget(stateBox(left + CONTROL_X, top + 67, 166, 200, stagesStr, s -> stagesStr = s));
        addFixedWidget(stateBox(left + CONTROL_X, top + 89, 166, 200,
                stageDescriptionsStr, s -> stageDescriptionsStr = s));
        addFixedWidget(new QCheckbox(left + LABEL_X, top + 113,
                Component.translatable("qshop.gui.show_unmet_requirements"), showWhenRequirementsNotMet,
                v -> showWhenRequirementsNotMet = v));
    }

    private EditBox stateBox(int x, int y, int w, int maxLen, String value, Consumer<String> onChanged) {
        EditBox box = new QEditBox(this.font, x + 2, y + 2, Math.max(1, w - 4), 14, Component.literal(""))
                .allowSectionSign();
        box.setMaxLength(maxLen);
        box.setBordered(false);
        box.setValue(value == null ? "" : value);
        box.setResponder(onChanged);
        return box;
    }

    private EditBox stateBox(int x, int y, int w, int maxLen, String filter, String value, Consumer<String> onChanged) {
        EditBox box = stateBox(x, y, w, maxLen, value, onChanged);
        box.setFilter(s -> s.matches(filter));
        return box;
    }

    private static List<String> splitList(String s) {
        List<String> out = new ArrayList<>();
        if (s == null) return out;
        for (String part : s.split(",")) {
            if (!part.isBlank()) out.add(part.trim());
        }
        return out;
    }

    private static List<String> splitStageDescriptions(String s) {
        List<String> out = new ArrayList<>();
        if (s == null || s.isEmpty()) return out;
        for (String part : s.split(",", -1)) {
            out.add(part.trim());
        }
        while (!out.isEmpty() && out.get(out.size() - 1).isEmpty()) {
            out.remove(out.size() - 1);
        }
        return out;
    }

    private List<CurrencyAmount> buildCurrencyAmounts(List<CurrencyRow> rows) {
        List<CurrencyAmount> out = new ArrayList<>();
        for (CurrencyRow row : rows) {
            double v = parseDoubleSafe(row.amountStr);
            if (v > CurrencyMath.EPSILON) {
                int dec = currencyDecimals(row.currencyIdx);
                CurrencyAmount ca = new CurrencyAmount(currencyIdAt(row.currencyIdx), CurrencyMath.round(v, dec));
                if (ca.isValid()) {
                    out.add(ca);
                }
            }
        }
        return out;
    }

    private void save() {
        int globalLimit = -1;
        try {
            globalLimit = Math.max(-1, Integer.parseInt(globalStr.trim()));
        } catch (Exception ignored) {
        }
        int playerLimit = -1;
        try {
            playerLimit = Math.max(-1, Integer.parseInt(playerStr.trim()));
        } catch (Exception ignored) {
        }
        List<ShopCommand> cmds = new ArrayList<>();
        for (int i = 0; i < commands.size() && i < MAX_COMMANDS; i++) {
            CommandData cd = commands.get(i);
            if (cd.cmd != null && !cd.cmd.isBlank()) {
                cmds.add(new ShopCommand(cd.cmd.trim(), cd.op, cd.silent));
            }
        }
        List<CurrencyAmount> payCur = buildCurrencyAmounts(payCurrencies);
        List<CurrencyAmount> rewardCur = buildCurrencyAmounts(rewardCurrencies);
        boolean preferCommand = !commands.isEmpty() && rewardItems.isEmpty() && rewardCur.isEmpty();
        DynamicPricing config = buildDynamicPricing();
        boolean invalidLink = config.hasMarketLink()
                && (!com.qshop.market.MarketLinkRules.validId(config.marketId)
                || !com.qshop.market.MarketLinkRules.validWeight(config.marketUnitsPerTrade)
                || ((!payCur.isEmpty() || !rewardCur.isEmpty()) && (!config.validMarketLink() || !previewRule(config).valid())));
        if (invalidLink || (dynEnabled && !config.hasMarketLink() && (!previewRule(config).valid() || !validMarketInputs(config)))) {
            activeTab = TAB_LIMITS;
            rebuild();
            tradeScroll = 255;
            applyTradeScrollPositions();
            if (Minecraft.getInstance().player != null) com.qshop.notice.QShopLocalNotices.show(
                    Component.translatable(invalidLink ? "qshop.gui.linked_market_invalid"
                             : previewRule(config).valid() ? "qshop.gui.market_invalid_params" : "qshop.gui.market_invalid_quote"),
                    message -> Minecraft.getInstance().player.sendSystemMessage(message));
            return;
        }

        QShopNetwork.sendToServer(new EditShopPacket(
                data.shopId, data.activeTab, entryIndex,
                payItems, payCur, rewardItems, rewardCur, layoutMode,
                globalLimit, playerLimit, reset.name(), cmds,
                titleStr, descStr, displayItem,
                splitList(questsStr), splitList(stagesStr), splitStageDescriptions(stageDescriptionsStr),
                showWhenRequirementsNotMet, config, preferCommand).withCloseBeforeCommands(closeBeforeCommands));
        back();
    }

    // ---------------- 输入路由与滚动 ----------------

    private List<EditBox> collectBoxes() {
        List<EditBox> boxes = new ArrayList<>();
        for (var w : this.children()) {
            if (w instanceof EditBox box) {
                boxes.add(box);
            }
        }
        return boxes;
    }

    private boolean isOverTradeScrollbar(double mouseX, double mouseY) {
        if (!isScrollableTab() || maxTradeScroll <= 0) {
            return false;
        }
        if(ShopSurface.active()&&formal!=null)return ShopSurfaceLayout.contains(editorRail(),mouseX,mouseY);
        return mouseX >= left + formWidth() - 12 && mouseX <= left + formWidth() - 3
                && mouseY >= tradeViewTop() && mouseY < tradeViewBottom();
    }

    private void updateTradeScrollFromMouse(double mouseY) {
        if (maxTradeScroll <= 0) {
            return;
        }
        int zoneY=tradeViewTop();
        if(ShopSurface.active()&&formal!=null){
            var r=editorRail();int w=ShopAdminForm.width(r),h=ShopAdminForm.height(r);
            var knob=ShopUi.scrollThumb(r.x0(),r.y0(),w,h,h,h+maxTradeScroll,tradeScroll,QShopScreenInput.renderScale());
            if(knob!=null&&knob.length==4)tradeScroll=ShopUi.scrollOffset(r.x0(),r.y0(),w,h,h,h+maxTradeScroll,tradeScroll,mouseY,knob[3]/2.0,QShopScreenInput.renderScale());
            applyTradeScrollPositions();return;
        }
        int knobH=tradeScrollbarKnobHeight();
        int travel = Math.max(1, tradeViewHeight() - knobH);
        float frac = Mth.clamp((float) (mouseY - zoneY - knobH / 2.0D) / travel, 0f, 1f);
        tradeScroll = Math.round(frac * maxTradeScroll);
        applyTradeScrollPositions();
    }

    private int tradeScrollbarKnobHeight() {
        if (tradeContentHeight <= tradeViewHeight()) {
            return tradeViewHeight();
        }
        return Math.max(14, tradeViewHeight() * tradeViewHeight() / tradeContentHeight);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        for (EditBox b : collectBoxes()) {
            if (b.isFocused() && b.keyPressed(keyCode, scanCode, modifiers)) {
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        for (EditBox b : collectBoxes()) {
            if (b.isFocused() && b.charTyped(codePoint, modifiers)) {
                return true;
            }
        }
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    protected boolean mouseScrolledContent(double mouseX, double mouseY, double deltaX, double deltaY) {
        if (isScrollableTab() && maxTradeScroll > 0
                && (ShopSurface.active()?mouseX>=editorX()&&mouseX<editorRight():mouseX>=left&&mouseX<=left+formWidth())
                && mouseY >= tradeViewTop() && mouseY < tradeViewBottom()) {
            int dir = deltaY > 0 ? 1 : (deltaY < 0 ? -1 : 0);
            if (dir != 0) {
                tradeScroll = Mth.clamp(tradeScroll - dir * 18, 0, maxTradeScroll);
                applyTradeScrollPositions();
                return true;
            }
        }
        return super.mouseScrolledContent(mouseX, mouseY, deltaX, deltaY);
    }

    @Override
    protected boolean mouseDraggedContent(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (draggingTradeScrollbar) {
            updateTradeScrollFromMouse(mouseY);
            return true;
        }
        return super.mouseDraggedContent(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    protected boolean mouseReleasedContent(double mouseX, double mouseY, int button) {
        if (draggingTradeScrollbar) {
            draggingTradeScrollbar = false;
            return true;
        }
        return super.mouseReleasedContent(mouseX, mouseY, button);
    }

    @Override
    protected boolean mouseClickedContent(double mouseX, double mouseY, int button) {
        if (button == 0 && isOverTradeScrollbar(mouseX, mouseY)) {
            draggingTradeScrollbar = true;
            updateTradeScrollFromMouse(mouseY);
            return true;
        }
        for (EditBox b : collectBoxes()) {
            b.setFocused(false);
        }
        // 固定区域控件优先(顶部标签、底部保存/取消以及非滚动分页控件)
        for (AbstractWidget w : fixedWidgets) {
            if (w instanceof EditBox box) {
                if (box.mouseClicked(mouseX, mouseY, button)) {
                    box.setFocused(true);
                    return true;
                }
            } else if (w.mouseClicked(mouseX, mouseY, button)) {
                return true;
            }
        }
        // 滚动视口内控件(交易分页与限购/动态价格分页共用)
        if(isScrollableTab()&&(!ShopSurface.active()||(mouseX>=editorX()&&mouseX<editorRight()))&&mouseY>=tradeViewTop()&&mouseY<tradeViewBottom()) {
            for (ScrolledWidget sw : tradeScrolledWidgets) {
                AbstractWidget w = sw.widget();
                if (w instanceof EditBox box) {
                    if (box.mouseClicked(mouseX, mouseY, button)) {
                        box.setFocused(true);
                        return true;
                    }
                }
            }
            for (ScrolledWidget sw : tradeScrolledWidgets) {
                AbstractWidget w = sw.widget();
                if (!(w instanceof EditBox) && w.mouseClicked(mouseX, mouseY, button)) {
                    return true;
                }
            }
            if (activeTab == TAB_TRADE) {
                int payRowY = tradeViewTop() + payItemsRelY - tradeScroll;
                if (handleItemSlotsClick(payItems, payRowY, mouseX, mouseY, button)) {
                    return true;
                }
                int rewRowY = tradeViewTop() + rewItemsRelY - tradeScroll;
                if (handleItemSlotsClick(rewardItems, rewRowY, mouseX, mouseY, button)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean handleItemSlotsClick(List<ItemStack> items, int rowY, double mouseX, double mouseY, int button) {
        int slotCount = Math.min(MAX_ITEMS_PER_SIDE, items.size() + (items.size() < MAX_ITEMS_PER_SIDE ? 1 : 0));
        for (int i = 0; i < slotCount; i++) {
            int sx = left + SLOT_START_X + i * SLOT_PITCH;
            if (mouseX >= sx && mouseX < sx + SLOT_SIZE && mouseY >= rowY && mouseY < rowY + SLOT_SIZE) {
                QShopSoundEffects.playButtonClick();
                if (i < items.size()) {
                    final int idx = i;
                    if (button == 1) {
                        items.remove(idx);
                        rebuild();
                    } else if (button == 0) {
                        if (Screen.hasShiftDown()) {
                            openPicker(picked -> {
                                if (!picked.isEmpty()) {
                                    items.set(idx, picked);
                                }
                            });
                        } else {
                            openNbtEditor(items.get(idx), updated -> items.set(idx, updated));
                        }
                    }
                } else if (button == 0 && items.size() < MAX_ITEMS_PER_SIDE) {
                    openPicker(picked -> {
                        if (!picked.isEmpty()) {
                            items.add(picked);
                        }
                    });
                }
                return true;
            }
        }
        return false;
    }

    @Override
    protected void renderContent(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if(!ShopSurface.active())ShopTextures.panelEdit(g,left,top);
        else if(formal==null){if(!qshopGlassPainted())ShopSurface.surface(g,"panel",left,formTop(),formWidth(),qshopContentHeight(),0);
            ShopSurface.surface(g,"divider_h",left+10,top+37,formWidth()-20,1,0);}

        ShopEntryType type = derivedType();
        ItemStack topIcon = !displayItem.isEmpty() ? displayItem
                : (type == ShopEntryType.COMMAND && rewardItems.isEmpty() ? new ItemStack(Items.COMMAND_BLOCK)
                : (!rewardItems.isEmpty() ? rewardItems.get(0)
                : (!payItems.isEmpty() ? payItems.get(0) : ItemStack.EMPTY)));
        Component typeComp = Component.translatable("qshop.type." + type.name());
        if(ShopSurface.active()){
            Component heading=Component.translatable(entryIndex<0?"qshop.gui.add":"qshop.gui.edit_title");
            if(entryIndex>=0){
                Component name=!titleStr.isEmpty()?QText.name(titleStr,null,titleStr):
                        (topIcon.isEmpty()?Component.empty():topIcon.getHoverName());
                if(!name.getString().isEmpty())heading=heading.copy().append(" · ").append(name);
            }
            if(formal!=null){
                int[] trailing=java.util.Arrays.copyOfRange(formalTools,topIcon.isEmpty()?8:4,12);
                formal.header(this,g,font,heading,trailing);
                var icon=ShopViewport.rect(formalTools,4);var label=ShopViewport.rect(formalTools,8);
                if(!topIcon.isEmpty())g.renderItem(topIcon,icon.x0(),icon.y0());
                ShopSurface.text(g,typeComp,label.x0(),label.y0(),ShopAdminForm.width(label),ShopAdminForm.height(label),"body_right",false,ShopSurface.ink("accent",0xffffa132));
            }
        }else{
        if (!topIcon.isEmpty()) {
            g.renderItem(topIcon, left + LABEL_X, top + 3);
            String titleName = (type == ShopEntryType.COMMAND && displayItem.isEmpty() && rewardItems.isEmpty())
                    ? typeComp.getString()
                    : topIcon.getHoverName().getString();
            if(!ShopSurface.plain(g,topIcon.getHoverName(),left+32,top+2,130,16,"heading",false,ShopSurface.ink("text",0xffffffff)))
                g.drawString(this.font, QText.clip(titleName, this.font, 130), left + 32, top + 6, 0xFFFFFF);
        }
        if(!ShopSurface.text(g,typeComp,left+formWidth()-12-this.font.width(typeComp),top+2,this.font.width(typeComp),16,"body",true,ShopSurface.ink("accent",0xffffaa00)))
            g.drawString(this.font, typeComp, left + formWidth() - 12 - this.font.width(typeComp), top + 6, 0xFFAA00);

        }

        ItemStack hoveredSlotStack = ItemStack.EMPTY;
        switch (activeTab) {
            case TAB_TRADE -> hoveredSlotStack = renderTradeTab(g, mouseX, mouseY, partialTick);
            case TAB_DISPLAY -> hoveredSlotStack = renderDisplayTab(g, mouseX, mouseY);
            case TAB_LIMITS -> renderLimitsTab(g, mouseX, mouseY, partialTick);
            case TAB_REQS -> renderReqsTab(g);
        }

        // 非交易分页的输入框背景
        for (AbstractWidget w : fixedWidgets) {
            if (w instanceof EditBox b) {
                ShopTextures.input(g, b.getX() - 2, b.getY() - 1, b.getWidth() + 4, 12, b.isFocused());
            }
        }

        // 渲染固定控件(顶部标签、底部按钮及非滚动分页控件)
        ShopTextures.renderWidgets(this, g, mouseX, mouseY, partialTick);

        if (!hoveredSlotStack.isEmpty()) {
            renderQShopTooltip(g, hoveredSlotStack);
        } else if (activeTab == TAB_LIMITS) {
            renderLimitsTooltip(g, mouseX, mouseY);
        }
    }

    private ItemStack renderTradeTab(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int viewTop = tradeViewTop();
        int viewBottom = tradeViewBottom();
        boolean inView=mouseX>=editorX()&&mouseX<(ShopSurface.active()?editorRight():left+formWidth()-10)
                && mouseY >= viewTop && mouseY < viewBottom;
        int effMouseX = inView ? mouseX : -10000;
        int effMouseY = inView ? mouseY : -10000;

        ItemStack hovered = ItemStack.EMPTY;
        int contentW=ShopSurface.active()&&formal!=null?editorW():maxTradeScroll>0?formWidth()-24:formWidth()-20;

        ShopTextures.enableScissor(g,editorX(),viewTop,ShopSurface.active()?editorW():formWidth()-16,tradeViewHeight());

        // ---- 玩家提供 ----
        ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.player_give"),
                left + LABEL_X, viewTop + payHeaderRelY - tradeScroll, 0xFFFFD54F,editorRight(),"heading");
        int payRowY = viewTop + payItemsRelY - tradeScroll;
        ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.item"),
                left + LABEL_X, payRowY + 6, 0xFFFFFF,editorRight(),"body");
        ItemStack hPay = renderItemSlotRow(g, payItems, payRowY, effMouseX, effMouseY);
        if (!hPay.isEmpty()) hovered = hPay;
        ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.currency"),
                left + LABEL_X, viewTop + payCurRelY - tradeScroll + 2, 0xFFFFFF,editorRight(),"body");

        ShopTextures.divider(g,ShopSurface.active()?editorX():left+10, viewTop + div1RelY - tradeScroll, contentW);

        // ---- 商店提供(物品 + 货币 + 指令) ----
        ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.shop_give"),
                left + LABEL_X, viewTop + shopHeaderRelY - tradeScroll, 0xFF55FF55,editorRight(),"heading");
        int rewRowY = viewTop + rewItemsRelY - tradeScroll;
        ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.item"),
                left + LABEL_X, rewRowY + 6, 0xFFFFFF,editorRight(),"body");
        ItemStack hRew = renderItemSlotRow(g, rewardItems, rewRowY, effMouseX, effMouseY);
        if (!hRew.isEmpty()) hovered = hRew;
        ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.currency"),
                left + LABEL_X, viewTop + rewCurRelY - tradeScroll + 2, 0xFFFFFF,editorRight(),"body");
        ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.commands"),
                left + LABEL_X, viewTop + cmdHeaderRelY - tradeScroll + 2, 0xFFFFFF,editorRight(),"body");

        ShopTextures.divider(g,ShopSurface.active()?editorX():left+10, viewTop + div2RelY - tradeScroll, contentW);

        // ---- 格子宽度 & 操作提示 ----
        ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.cell_layout"),
                left + LABEL_X, viewTop + layoutRelY - tradeScroll + 3, 0xFFFFFF,editorRight(),"body");
        if(!ShopSurface.text(g,Component.translatable("qshop.gui.item_slot_hint"),left+LABEL_X,
                viewTop+hintRelY-tradeScroll,contentW-4,ShopUi.metric("description",11,ShopSurface.localScale(g)),"description",false,ShopSurface.ink("description",0xffcccccc))) {
        g.pose().pushPose();
        g.pose().translate(left + LABEL_X, viewTop + hintRelY - tradeScroll, 0);
        g.pose().scale(0.75f, 0.75f, 1.0f);
        g.drawString(this.font, Component.translatable("qshop.gui.item_slot_hint"), 0, 0, 0xFFCCCCCC);
        g.pose().popPose();
        }

        // 滚动区内输入框背景与控件
        for (ScrolledWidget sw : tradeScrolledWidgets) {
            if (sw.widget() instanceof EditBox b) {
                ShopTextures.input(g, b.getX() - 2, b.getY() - 1, b.getWidth() + 4, 12, b.isFocused());
            }
        }
        for (ScrolledWidget sw : tradeScrolledWidgets) {
            sw.widget().render(g, effMouseX, effMouseY, partialTick);
        }

        ShopTextures.disableScissor(g);

        // 交易分页右侧滚动条(仅内容超出视口时显示)
        if(maxTradeScroll>0&&ShopSurface.active()&&formal!=null)drawEditorRail(g);
        else if (maxTradeScroll > 0) {
            int knobH = tradeScrollbarKnobHeight();
            int knobY = viewTop + Math.round((tradeViewHeight() - knobH) * (tradeScroll / (float) maxTradeScroll));
            int sbX = left + formWidth() - 9;
            ShopTextures.scrollTrack(g, sbX, viewTop, tradeViewHeight());
            ShopTextures.scrollKnob(g, sbX - 1, knobY, knobH);
        }

        return hovered;
    }

    private ItemStack renderItemSlotRow(GuiGraphics g, List<ItemStack> items, int rowY, int mouseX, int mouseY) {
        ItemStack hovered = ItemStack.EMPTY;
        int slotCount = Math.min(MAX_ITEMS_PER_SIDE, items.size() + (items.size() < MAX_ITEMS_PER_SIDE ? 1 : 0));
        for (int i = 0; i < slotCount; i++) {
            int sx = left + SLOT_START_X + i * SLOT_PITCH;
            boolean isHover = mouseX >= sx && mouseX < sx + SLOT_SIZE && mouseY >= rowY && mouseY < rowY + SLOT_SIZE;
            ShopTextures.slot(g, sx, rowY, SLOT_SIZE, SLOT_SIZE, isHover, false);
            if (i < items.size()) {
                ItemStack s = items.get(i);
                g.renderItem(s, sx + 2, rowY + 2);
                g.renderItemDecorations(this.font, s, sx + 2, rowY + 2);
                if (isHover) {
                    hovered = s;
                }
            } else {
                ShopTextures.icon(g, sx + (SLOT_SIZE - 12) / 2, rowY + (SLOT_SIZE - 12) / 2,
                        ShopTextures.Icon.PLUS, isHover);
            }
        }
        return hovered;
    }

    private ItemStack renderDisplayTab(GuiGraphics g, int mouseX, int mouseY) {
        ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.title_field"), left + LABEL_X, top + 47, 0xFFFFFF,editorRight(),"body");
        ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.desc_field"), left + LABEL_X, top + 67, 0xFFFFFF,editorRight(),"body");
        ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.display_item"), left + LABEL_X, top + 89, 0xFFFFFF,editorRight(),"body");
        if (!displayItem.isEmpty()) {
            g.renderItem(displayItem, left + CONTROL_X + 2, top + 86);
            g.renderItemDecorations(this.font, displayItem, left + CONTROL_X + 2, top + 86);
        }
        if (!displayItem.isEmpty() && mouseX >= left + CONTROL_X && mouseX < left + CONTROL_X + 20
                && mouseY >= top + 86 && mouseY < top + 106) {
            return displayItem;
        }
        return ItemStack.EMPTY;
    }

    private void renderLimitsTab(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int viewTop = tradeViewTop();
        int viewBottom = tradeViewBottom();
        boolean inView=mouseX>=editorX()&&mouseX<(ShopSurface.active()?editorRight():left+formWidth()-10)
                && mouseY >= viewTop && mouseY < viewBottom;
        int effMouseX = inView ? mouseX : -10000;
        int effMouseY = inView ? mouseY : -10000;
        int baseY = viewTop - tradeScroll;
        int contentW=ShopSurface.active()&&formal!=null?editorW():maxTradeScroll>0?formWidth()-26:formWidth()-20;

        ShopTextures.enableScissor(g,editorX(),viewTop,ShopSurface.active()?editorW():formWidth()-16,tradeViewHeight());

        ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.global_limit"), left + LABEL_X, baseY + 7, 0xFFFFFF,editorRight(),"body");
        ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.player_limit"), left + 132, baseY + 7, 0xFFFFFF,editorRight(),"body");
        ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.reset"), left + LABEL_X, baseY + 27, 0xFFFFFF,editorRight(),"body");
        ShopTextures.divider(g,ShopSurface.active()?editorX():left+10, baseY + 46, contentW);

        if (!dynEnabled && linkedMarketId.isBlank()) {
            drawScaledHint(g, Component.translatable("qshop.gui.dynamic_disabled_hint"),
                    left + LABEL_X, baseY + 72, contentW - 4, 0.78f, 0xFFCCCCCC);
        } else {
            boolean randomMode = dynMode == DynamicPricing.CurveMode.RANDOM;
            ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.dynamic_mode"), left + LABEL_X, baseY + 75, 0xFFFFFF,editorRight(),"body");
            ShopSurface.form(this,g,this.font,Component.translatable(randomMode ? "qshop.gui.dynamic_interval" : "qshop.gui.dynamic_scope"),
                    left + 122, baseY + 75, 0xFFFFFF,editorRight(),"body");
            ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.dynamic_direction"), left + LABEL_X, baseY + 95, 0xFFFFFF,editorRight(),"body");
            if (randomMode) {
                ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.dynamic_max_swing"), left + LABEL_X, baseY + 116, 0xFFFFFF,editorRight(),"body");
                ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.dynamic_vol_unit"), left + LABEL_X, baseY + 138, 0xFFFFFF,editorRight(),"body");
                ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.dynamic_vol_impact"), left + 122, baseY + 138, 0xFFFFFF,editorRight(),"body");
                ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.dynamic_min"), left + LABEL_X, baseY + 160, 0xFFFFFF,editorRight(),"body");
                ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.dynamic_max"), left + 122, baseY + 160, 0xFFFFFF,editorRight(),"body");
            } else {
                ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.dynamic_step_vol"), left + LABEL_X, baseY + 116, 0xFFFFFF,editorRight(),"body");
                ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.dynamic_step_pct"), left + 122, baseY + 116, 0xFFFFFF,editorRight(),"body");
                ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.dynamic_min"), left + LABEL_X, baseY + 138, 0xFFFFFF,editorRight(),"body");
                ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.dynamic_max"), left + 122, baseY + 138, 0xFFFFFF,editorRight(),"body");
                ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.dynamic_reset"), left + LABEL_X, baseY + 161, 0xFFFFFF,editorRight(),"body");
            }

            DynamicPricing preview = buildDynamicPricing();
            var quote = previewRule(preview);
            double curMult = quote.valid() ? DynamicPricingMath.unitMultiplier(preview, quote.sign(preview),
                    entry.dynamicVolume, entry.dynamicMarketMultiplier) : 1.0D;
            String pctStr = CurrencyMath.formatNumber(curMult * 100.0D, 1) + "%";
            Component info = randomMode
                    ? Component.translatable("qshop.gui.dynamic_random_status", pctStr)
                    : Component.translatable("qshop.gui.dynamic_status_preview", entry.dynamicVolume, pctStr);
            drawScaledHint(g, quote.valid() ? info : Component.translatable("qshop.gui.market_invalid_quote"),
                    left + LABEL_X, baseY + 181, 156, 0.80f, quote.valid() ? 0xFFFFD54F : 0xFFFF7777);
            drawScaledHint(g, Component.translatable("qshop.gui.quote.label"), left + LABEL_X,
                    baseY + 261, 62, 0.8f, 0xFFFFFFFF);
            if (randomMode && dynRandomV2) {
                for (int i = 0; i < MARKET_FIELDS.length; i++) {
                    drawScaledHint(g, Component.translatable("qshop.gui.market." + MARKET_FIELDS[i]),
                            left + LABEL_X, baseY + 309 + i * 20, 138, 0.82f, 0xFFFFFFFF);
                }
            }

            // 下方模式与参数说明(提示文本统一浅灰色 0xFFCCCCCC)
            ShopTextures.divider(g,ShopSurface.active()?editorX():left+10, baseY + 198, contentW);
            int helpW = contentW - 4;
            float helpScale = 0.72f;
            drawScaledHint(g, Component.translatable("qshop.gui.dynamic_help_mode." + dynMode.name()),
                    left + LABEL_X, baseY + 204, helpW, helpScale, 0xFFCCCCCC);
            if (randomMode) {
                drawScaledHint(g, Component.translatable("qshop.gui.dynamic_help_random_dir." + dynDirection.name()),
                        left + LABEL_X, baseY + 214, helpW, helpScale, 0xFFCCCCCC);
                drawScaledHint(g, Component.translatable("qshop.gui.dynamic_help_random_interval",
                                Component.translatable("qshop.dynamic.interval." + dynRandomInterval.name())),
                        left + LABEL_X, baseY + 224, helpW, helpScale, 0xFFCCCCCC);
                Component impactHelp = preview.hasRandomVolumeImpact()
                        ? Component.translatable("qshop.gui.dynamic_help_random_impact_on",
                                preview.stepVolume, CurrencyMath.formatNumber(preview.randomVolumeImpactPercent, 2))
                        : Component.translatable(dynRandomV2 ? "qshop.gui.market_instant_off" : "qshop.gui.dynamic_help_random_impact_off");
                drawScaledHint(g, impactHelp, left + LABEL_X, baseY + 234, helpW, helpScale, 0xFFCCCCCC);
                drawScaledHint(g, Component.translatable("qshop.gui.dynamic_help_random_params"),
                        left + LABEL_X, baseY + 244, helpW, helpScale, 0xFFCCCCCC);
            } else {
                drawScaledHint(g, Component.translatable("qshop.gui.dynamic_help_pair",
                                Component.translatable("qshop.gui.dynamic_help_dir." + dynDirection.name()),
                                Component.translatable("qshop.gui.dynamic_help_scope." + dynScope.name())),
                        left + LABEL_X, baseY + 214, helpW, helpScale, 0xFFCCCCCC);
                drawScaledHint(g, Component.translatable("qshop.gui.dynamic_help_pair",
                                Component.translatable("qshop.gui.dynamic_help_count.UNITS"),
                                Component.translatable("qshop.gui.dynamic_help_reset")),
                        left + LABEL_X, baseY + 224, helpW, helpScale, 0xFFCCCCCC);
                drawScaledHint(g, Component.translatable("qshop.gui.dynamic_help_params"),
                        left + LABEL_X, baseY + 234, helpW, helpScale, 0xFFCCCCCC);
            }
        }

        // 视口内输入框背景与全部滚动控件
        ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.linked_market_id"), left + LABEL_X,
                baseY + linkFieldsY + 2, 0xFFFFFF,editorRight(),"body");
        ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.linked_market_weight"), left + LABEL_X,
                baseY + linkFieldsY + 22, 0xFFFFFF,editorRight(),"body");
        for (ScrolledWidget sw : tradeScrolledWidgets) {
            AbstractWidget w = sw.widget();
            if (w instanceof EditBox b) {
                ShopTextures.input(g, b.getX() - 2, b.getY() - 1, b.getWidth() + 4, 12, b.isFocused());
            }
        }
        for (ScrolledWidget sw : tradeScrolledWidgets) {
            sw.widget().render(g, effMouseX, effMouseY, partialTick);
        }

        ShopTextures.disableScissor(g);

        if(maxTradeScroll>0&&ShopSurface.active()&&formal!=null)drawEditorRail(g);
        else if (maxTradeScroll > 0) {
            int knobH = tradeScrollbarKnobHeight();
            int knobY = viewTop + Math.round((tradeViewHeight() - knobH) * (tradeScroll / (float) maxTradeScroll));
            int sbX = left + formWidth() - 9;
            ShopTextures.scrollTrack(g, sbX, viewTop, tradeViewHeight());
            ShopTextures.scrollKnob(g, sbX - 1, knobY, knobH);
        }
    }

    private void drawScaledHint(GuiGraphics g, Component text, int x, int y, int maxPx, float scale, int color) {
        if(ShopSurface.text(g,text,x,y,maxPx,ShopUi.metric("description",12,ShopSurface.localScale(g)),"description",false,ShopSurface.ink("description",color))) return;
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1.0f);
        g.drawString(this.font, QText.clip(text, this.font, (int) (maxPx / scale)), 0, 0, color);
        g.pose().popPose();
    }

    private void renderLimitsTooltip(GuiGraphics g, int mouseX, int mouseY) {
        int viewTop = tradeViewTop();
        int viewBottom = tradeViewBottom();
        if (!dynEnabled || mouseY < viewTop || mouseY >= viewBottom) {
            return;
        }
        int relY = mouseY - viewTop + tradeScroll;
        boolean randomMode = dynMode == DynamicPricing.CurveMode.RANDOM;
        List<Component> tip = null;
        if (inBox(mouseX, relY, left + 10, 71, 108, 16)) {
            tip = dynamicTip("qshop.gui.dynamic_tip_mode_title",
                    "qshop.gui.dynamic_tip_mode_step", "qshop.gui.dynamic_tip_mode_exp",
                    "qshop.gui.dynamic_tip_mode_random");
        } else if (inBox(mouseX, relY, left + 120, 71, 114, 16)) {
            tip = randomMode
                    ? dynamicTip("qshop.gui.dynamic_tip_interval_title", "qshop.gui.dynamic_tip_interval_desc")
                    : dynamicTip("qshop.gui.dynamic_tip_scope_title",
                            "qshop.gui.dynamic_tip_scope_global", "qshop.gui.dynamic_tip_scope_player");
        } else if (inBox(mouseX, relY, left + 10, 91, 224, 16)) {
            tip = dynamicTip("qshop.gui.dynamic_tip_dir_title",
                    "qshop.gui.dynamic_tip_dir_auto", "qshop.gui.dynamic_tip_dir_dec", "qshop.gui.dynamic_tip_dir_inc");
        } else if (randomMode && inBox(mouseX, relY, left + 10, 113, 224, 16)) {
            tip = dynamicTip("qshop.gui.dynamic_tip_max_swing_title", "qshop.gui.dynamic_tip_max_swing_desc");
        } else if (randomMode && inBox(mouseX, relY, left + 10, 135, 108, 16)) {
            tip = dynamicTip("qshop.gui.dynamic_tip_vol_unit_title", "qshop.gui.dynamic_tip_vol_unit_desc");
        } else if (randomMode && inBox(mouseX, relY, left + 120, 135, 114, 16)) {
            tip = dynamicTip("qshop.gui.dynamic_tip_vol_impact_title", "qshop.gui.dynamic_tip_vol_impact_desc");
        } else if (randomMode && inBox(mouseX, relY, left + 10, 157, 108, 16)) {
            tip = dynamicTip("qshop.gui.dynamic_tip_min_title", "qshop.gui.dynamic_tip_min_desc");
        } else if (randomMode && inBox(mouseX, relY, left + 120, 157, 114, 16)) {
            tip = dynamicTip("qshop.gui.dynamic_tip_max_title", "qshop.gui.dynamic_tip_max_desc");
        } else if (!randomMode && inBox(mouseX, relY, left + 10, 113, 108, 16)) {
            tip = dynamicTip("qshop.gui.dynamic_tip_step_vol_title", "qshop.gui.dynamic_tip_step_vol_desc");
        } else if (!randomMode && inBox(mouseX, relY, left + 120, 113, 114, 16)) {
            tip = dynamicTip("qshop.gui.dynamic_tip_step_pct_title", "qshop.gui.dynamic_tip_step_pct_desc");
        } else if (!randomMode && inBox(mouseX, relY, left + 10, 135, 108, 16)) {
            tip = dynamicTip("qshop.gui.dynamic_tip_min_title", "qshop.gui.dynamic_tip_min_desc");
        } else if (!randomMode && inBox(mouseX, relY, left + 120, 135, 114, 16)) {
            tip = dynamicTip("qshop.gui.dynamic_tip_max_title", "qshop.gui.dynamic_tip_max_desc");
        } else if (!randomMode && inBox(mouseX, relY, left + 10, 157, 224, 16)) {
            tip = dynamicTip("qshop.gui.dynamic_tip_reset_title",
                    "qshop.gui.dynamic_tip_reset_desc1", "qshop.gui.dynamic_tip_reset_desc2");
        } else if (inBox(mouseX, relY, left + 172, 178, 60, 14)) {
            tip = randomMode
                    ? dynamicTip("qshop.gui.dynamic_tip_reset_market_title",
                            entryIndex >= 0 ? "qshop.gui.dynamic_tip_reset_market_desc" : "qshop.gui.dynamic_tip_reset_btn_unsaved")
                    : dynamicTip("qshop.gui.dynamic_tip_reset_btn_title",
                            entryIndex >= 0 ? "qshop.gui.dynamic_tip_reset_btn_desc" : "qshop.gui.dynamic_tip_reset_btn_unsaved");
        }
        if (tip != null) {
            renderQShopTooltip(g, tip);
        }
    }

    private static boolean inBox(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private static List<Component> dynamicTip(String titleKey, String... bodyKeys) {
        List<Component> lines = new ArrayList<>(bodyKeys.length + 1);
        lines.add(Component.translatable(titleKey).withStyle(s -> s.withColor(0xFFD54F)));
        for (String key : bodyKeys) {
            lines.add(Component.translatable(key).withStyle(s -> s.withColor(0xCCCCCC)));
        }
        return lines;
    }

    private void renderReqsTab(GuiGraphics g) {
        ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.req_quests"), left + LABEL_X, top + 47, 0xFFFFFF,editorRight(),"body");
        ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.req_stages"), left + LABEL_X, top + 69, 0xFFFFFF,editorRight(),"body");
        ShopSurface.form(this,g,this.font,Component.translatable("qshop.gui.stage_descriptions"), left + LABEL_X, top + 91, 0xFFFFFF,editorRight(),"body");
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** 顶部标签页按钮:使用独立材质 edit_tab.png / edit_tab_hover.png / edit_tab_sel.png */
    private static final class EditTabButton extends net.minecraft.client.gui.components.AbstractButton {
        private final boolean selected;
        private final Runnable onPress;

        private EditTabButton(int x, int y, int w, int h, Component label, boolean selected, Runnable onPress) {
            super(x, y, w, h, label);
            this.selected = selected;
            this.onPress = onPress;
        }

        @Override
        public void onPress() {
            if (!selected && onPress != null) {
                onPress.run();
            }
        }

        @Override
        public void playDownSound(net.minecraft.client.sounds.SoundManager soundManager) {
            QShopSoundEffects.playButtonClick();
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            boolean hover = !selected && isHoveredOrFocused();
            ShopTextures.editTab(g, getX(), getY(), width, height, selected, hover);
            if(ShopSurface.text(g,getMessage(),getX()+2,getY(),width-4,height,"body",true,ShopSurface.ink("text",0xffffffff)))return;
            var font = Minecraft.getInstance().font;
            Component label = QText.clip(getMessage(), font, width - 4);
            g.drawCenteredString(font, label, getX() + width / 2, getY() + (height - 8) / 2, 0xFFFFFF);
        }

        @Override
        protected void updateWidgetNarration(net.minecraft.client.gui.narration.NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }
}
