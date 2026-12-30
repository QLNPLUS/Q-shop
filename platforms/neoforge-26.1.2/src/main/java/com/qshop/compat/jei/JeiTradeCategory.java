package com.qshop.compat.jei;

import com.mojang.blaze3d.platform.InputConstants;
import com.qshop.QShopMod;
import com.qshop.net.jei.JeiCatalogSnapshot.CurrencyLeg;
import com.qshop.net.jei.JeiCatalogSnapshot.ItemAmount;
import com.qshop.util.QText;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.gui.inputs.IJeiInputHandler;
import mezz.jei.api.gui.inputs.IJeiUserInput;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.ingredients.IIngredientRenderer;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.types.IRecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import org.lwjgl.glfw.GLFW;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.List;

final class JeiTradeCategory implements IRecipeCategory<JeiTrade> {
    static final IRecipeType<JeiTrade> TYPE = IRecipeType.create(QShopMod.MODID, "shop_offer", JeiTrade.class);
    private static final int WIDTH = 174;
    private static final int ITEMS_PER_ROW = 3;
    private static final int VISIBLE_ITEMS = 2 * ITEMS_PER_ROW;
    private static final int VISIBLE_CURRENCIES = 3;
    private static final int MONEY_STEP = 11;
    private static final int SKIN_CARD_HEIGHT = 134;
    private static final int SKIN_PANEL_BOTTOM = 115;
    private static final int EXTRA_CARD_HEIGHT = (VISIBLE_CURRENCIES - 1) * MONEY_STEP;
    private static final int HEIGHT = SKIN_CARD_HEIGHT + EXTRA_CARD_HEIGHT;
    private static final int MARGIN = 6;
    private static final int CONTENT_WIDTH = WIDTH - MARGIN * 2;
    private static final int PANEL_WIDTH = 78;
    private static final int GIVE_X = 4;
    private static final int GET_X = WIDTH - GIVE_X - PANEL_WIDTH;
    private static final int PANEL_BOTTOM = SKIN_PANEL_BOTTOM + EXTRA_CARD_HEIGHT;
    private static final int SIDE_HEADING_Y = 58;
    private static final int ITEM_Y = 70;
    private static final int ITEM_STEP = 18;
    private static final int FOOTER_Y = PANEL_BOTTOM + 2;
    private static final int FOOTER_LABEL_Y = FOOTER_Y + 3;
    private static final ScreenRectangle BUTTON = new ScreenRectangle(87, FOOTER_Y, 83, 14);
    private static final int INK = 0xFF202020;
    private static final int MUTED_INK = 0xFF444444;
    private static final int WELL_TEXT = 0xFFFFFFFF;
    private static final int WELL_MUTED = 0xFFDDDDDD;
    private static final Identifier SKIN = Identifier.fromNamespaceAndPath(QShopMod.MODID, "textures/gui/jei_offer.png");
    private static final int SKIN_SIZE = 192;
    private static final String ELLIPSIS = "\u2026";

    // Native slots and item identities are retained. Only the visual count overlay for
    // unusually large stacks is abbreviated; its full exact quantity is in the slot tooltip.
    private static final IIngredientRenderer<ItemStack> WIDE_COUNT = new IIngredientRenderer<>() {
        @Override
        public void render(GuiGraphicsExtractor graphics, ItemStack stack) {
            Font font = Minecraft.getInstance().font;
            graphics.item(stack, 0, 0);
            graphics.itemDecorations(font, stack, 0, 0, "99+");
        }

        @Override
        public List<Component> getTooltip(ItemStack stack, TooltipFlag flag) {
            Minecraft mc = Minecraft.getInstance();
            var context = mc.level == null ? Item.TooltipContext.EMPTY : Item.TooltipContext.of(mc.level, mc.player);
            return stack.getTooltipLines(context, mc.player, flag);
        }
    };

    private final IDrawable icon;
    private final IDrawable cardTop;
    private final IDrawable cardExtension;
    private final IDrawable cardBottom;
    private final IDrawable buttonArt;
    private final IDrawable buttonHoverArt;
    private final IDrawable buttonDisabledArt;
    private final IDrawable slotArt;
    private final IDrawable arrowArt;
    private final JeiCatalogClient catalog = JeiCatalogClient.INSTANCE;

    JeiTradeCategory(IGuiHelper gui) {
        icon = gui.createDrawableItemStack(new ItemStack(Items.EMERALD));
        // Reuse the shipped 192x192 atlas as-is, with the same resource-pack UVs.
        // Only the bottom of the inset well repeats; never stretch its border or footer.
        cardTop = sprite(gui, 0, 0, WIDTH, SKIN_PANEL_BOTTOM);
        cardExtension = sprite(gui, 0, SKIN_PANEL_BOTTOM - EXTRA_CARD_HEIGHT, WIDTH, EXTRA_CARD_HEIGHT);
        cardBottom = sprite(gui, 0, SKIN_PANEL_BOTTOM, WIDTH, SKIN_CARD_HEIGHT - SKIN_PANEL_BOTTOM);
        buttonArt = sprite(gui, 0, 136, BUTTON.width(), BUTTON.height());
        buttonHoverArt = sprite(gui, 0, 152, BUTTON.width(), BUTTON.height());
        buttonDisabledArt = sprite(gui, 0, 168, BUTTON.width(), BUTTON.height());
        slotArt = sprite(gui, 88, 136, ITEM_STEP, ITEM_STEP);
        arrowArt = sprite(gui, 112, 136, 8, 9);
    }

    // Identifiers resolve through Minecraft's normal resource manager on every reload.
    private static IDrawable sprite(IGuiHelper gui, int u, int v, int width, int height) {
        return gui.drawableBuilder(SKIN, u, v, width, height).setTextureSize(SKIN_SIZE, SKIN_SIZE).build();
    }

    @Override public IRecipeType<JeiTrade> getRecipeType() { return TYPE; }
    @Override public Component getTitle() { return Component.translatable("qshop.jei.category"); }
    @Override public int getWidth() { return WIDTH; }
    @Override public int getHeight() { return HEIGHT; }
    @Override public IDrawable getIcon() { return icon; }
    @Override public Identifier getIdentifier(JeiTrade recipe) { return recipe.registryName; }
    @Override public boolean isHandled(JeiTrade recipe) { return catalog.entry(recipe) != null; }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, JeiTrade recipe, IFocusGroup focuses) {
        if (catalog.entry(recipe) == null) return;
        addItems(builder, RecipeIngredientRole.INPUT, recipe.pay, GIVE_X);
        addItems(builder, RecipeIngredientRole.OUTPUT, recipe.reward, GET_X);
    }

    private void addItems(IRecipeLayoutBuilder builder, RecipeIngredientRole role, List<ItemAmount> amounts, int panelX) {
        int visible = Math.min(VISIBLE_ITEMS, amounts.size());
        for (int i = 0; i < amounts.size(); i++) {
            ItemAmount amount = amounts.get(i);
            ItemStack stack = amount.stack();
            if (stack.isEmpty()) continue;
            if (i >= visible) {
                // Each actual extra leg remains a separate ingredient on its true side for JEI.
                builder.addInvisibleIngredients(role).addItemStack(stack);
                continue;
            }
            int row = i / ITEMS_PER_ROW;
            int rowSize = Math.min(ITEMS_PER_ROW, visible - row * ITEMS_PER_ROW);
            int rowWidth = rowSize * ITEM_STEP - 2;
            int x = panelX + (PANEL_WIDTH - rowWidth) / 2 + (i % ITEMS_PER_ROW) * ITEM_STEP;
            var slot = builder.addSlot(role, x, ITEM_Y + row * ITEM_STEP).setBackground(slotArt, -1, -1).addItemStack(stack);
            if (amount.count() > 99) slot.setCustomRenderer(VanillaTypes.ITEM_STACK, WIDE_COUNT);
            slot.addRichTooltipCallback((view, tooltip) -> {
                if (amount.count() > 1) tooltip.add(Component.translatable("qshop.jei.item_quantity", amount.count()));
                if (!amount.variantExact()) tooltip.add(Component.translatable("qshop.jei.item_reference"));
            });
        }
    }

    @Override
    public void createRecipeExtras(IRecipeExtrasBuilder builder, JeiTrade recipe, IFocusGroup focuses) {
        builder.addInputHandler(new IJeiInputHandler() {
            @Override
            public ScreenRectangle getArea() {
                return BUTTON;
            }

            @Override
            public boolean handleInput(double x, double y, IJeiUserInput input) {
                var key = input.getKey();
                if (key.getType() != InputConstants.Type.MOUSE || key.getValue() != GLFW.GLFW_MOUSE_BUTTON_LEFT
                        || !catalog.canOpen(recipe)) return false;
                return input.isSimulate() || catalog.beginOpen(recipe);
            }
        });
    }

    @Override
    public void draw(JeiTrade recipe, IRecipeSlotsView slots, GuiGraphicsExtractor graphics, double mouseX, double mouseY) {
        var entry = catalog.entry(recipe);
        if (entry == null) return;
        catalog.markDrawn(recipe);
        Font font = Minecraft.getInstance().font;
        cardTop.draw(graphics, 0, 0);
        cardExtension.draw(graphics, 0, SKIN_PANEL_BOTTOM);
        cardBottom.draw(graphics, 0, PANEL_BOTTOM);

        Breadcrumb path = breadcrumb(font, recipe, entry.shopName(), entry.tabName());
        line(graphics, font, path.shop(), MARGIN, 5, path.shopWidth(),
                mouseY >= 3 && mouseY < 15 && path.onShop(mouseX) ? INK : MUTED_INK);
        line(graphics, font, ">", path.separatorX(), 5, path.separatorWidth(), MUTED_INK);
        line(graphics, font, path.tab(), path.tabX(), 5, path.tabWidth(),
                mouseY >= 3 && mouseY < 15 && path.onTab(mouseX) ? INK : MUTED_INK);
        String title = label(entry.entryName(), "qshop.jei.offer", "Offer");
        line(graphics, font, title, MARGIN, 17, CONTENT_WIDTH, INK);
        drawDescription(graphics, font, label(entry.entryDescription(), null, ""));

        drawPanel(graphics, font, GIVE_X, true, recipe.pay.size(), entry.payCurrencies(), mouseX, mouseY);
        drawPanel(graphics, font, GET_X, false, recipe.reward.size(), entry.rewardCurrencies(), mouseX, mouseY);
        arrowArt.draw(graphics, WIDTH / 2 - 4, 77);

        if (!entry.quoteReady()) {
            line(graphics, font, translated("qshop.jei.base_price_only"), MARGIN, FOOTER_LABEL_Y, 77, INK);
        }
        if (entry.canOpen()) {
            boolean active = catalog.canOpen(recipe);
            boolean hovered = active && onButton(mouseX, mouseY);
            IDrawable background = active ? (hovered ? buttonHoverArt : buttonArt) : buttonDisabledArt;
            background.draw(graphics, BUTTON.left(), BUTTON.top());
            String buttonLabel = clip(font, translated("qshop.jei.open"), BUTTON.width() - 8, true);
            graphics.centeredText(font, buttonLabel, BUTTON.left() + BUTTON.width() / 2, FOOTER_LABEL_Y,
                    active ? WELL_TEXT : 0xFF9A9A9A);
        } else {
            rightAligned(graphics, font, translated("qshop.jei.read_only"), WIDTH - MARGIN, FOOTER_LABEL_Y, 78, MUTED_INK);
        }
    }

    private static void drawDescription(GuiGraphicsExtractor graphics, Font font, String description) {
        if (description.isBlank()) return;
        List<FormattedText> lines = font.getSplitter().splitLines(description, CONTENT_WIDTH, Style.EMPTY);
        for (int i = 0; i < Math.min(2, lines.size()); i++) {
            String text = lines.get(i).getString().strip();
            if (i == 1 && lines.size() > 2) text = clip(font, text, CONTENT_WIDTH - font.width(ELLIPSIS), false) + ELLIPSIS;
            line(graphics, font, text, MARGIN, 29 + i * 10, CONTENT_WIDTH, MUTED_INK);
        }
    }

    private static void drawPanel(GuiGraphicsExtractor graphics, Font font, int x, boolean give, int items, List<CurrencyLeg> currencies,
                                  double mouseX, double mouseY) {
        SideHeading heading = sideHeading(font, x, give, items);
        graphics.text(font, heading.label(), heading.x(), SIDE_HEADING_Y, WELL_TEXT, false);
        if (heading.extraWidth() > 0) {
            boolean hovered = heading.onExtra(mouseX, mouseY);
            graphics.text(font, heading.extra(), heading.extraX(), SIDE_HEADING_Y, hovered ? WELL_TEXT : WELL_MUTED, false);
            if (hovered) {
                graphics.horizontalLine(heading.extraX(), heading.extraX() + heading.extraWidth() - 1, SIDE_HEADING_Y + 8, 0xFFDDDDDD);
            }
        }
        if (items == 0 && currencies.isEmpty()) {
            centered(graphics, font, translated("qshop.jei.none"), x, PANEL_WIDTH, 80, WELL_MUTED);
            return;
        }
        int moneyY = moneyY(items);
        int visible = Math.min(VISIBLE_CURRENCIES, currencies.size());
        for (int i = 0; i < visible; i++) {
            int remainder = currencies.size() - visible;
            String suffix = i == visible - 1 && remainder > 0 ? "  +" + remainder : "";
            // Preserve room for the extra count, then center the complete rendered line.
            String row = currency(font, currencies.get(i), PANEL_WIDTH - 10 - font.width(suffix)) + suffix;
            centered(graphics, font, row, x, PANEL_WIDTH, moneyY + i * MONEY_STEP, WELL_TEXT);
        }
    }

    @Override
    public void getTooltip(ITooltipBuilder tooltip, JeiTrade recipe, IRecipeSlotsView slots, double x, double y) {
        var entry = catalog.entry(recipe);
        if (entry == null || x < 0 || x >= WIDTH) return;
        Font font = Minecraft.getInstance().font;
        Breadcrumb path = breadcrumb(font, recipe, entry.shopName(), entry.tabName());
        if (y >= 3 && y < 15) {
            if (path.onShop(x)) tooltip(tooltip, font, Component.translatable("qshop.jei.shop_scope", path.shop()),
                    label(entry.shopDescription(), null, ""));
            else if (path.onTab(x)) tooltip(tooltip, font, Component.translatable("qshop.jei.tab_scope", path.tab()),
                    label(entry.tabDescription(), null, ""));
        } else if (y >= 16 && y < 49 && x >= MARGIN && x < WIDTH - MARGIN) {
            tooltip(tooltip, font, Component.literal(label(entry.entryName(), "qshop.jei.offer", "Offer")),
                    label(entry.entryDescription(), null, ""));
        } else if (recipe.pay.size() > VISIBLE_ITEMS && sideHeading(font, GIVE_X, true, recipe.pay.size()).onExtra(x, y)) {
            itemTooltip(tooltip, font, "qshop.jei.pay", recipe.pay);
        } else if (recipe.reward.size() > VISIBLE_ITEMS && sideHeading(font, GET_X, false, recipe.reward.size()).onExtra(x, y)) {
            itemTooltip(tooltip, font, "qshop.jei.reward", recipe.reward);
        } else if (onMoney(x, y, GIVE_X, recipe.pay.size(), entry.payCurrencies().size())) {
            moneyTooltip(tooltip, font, "qshop.jei.pay", entry.payCurrencies(), entry.quoteReady());
        } else if (onMoney(x, y, GET_X, recipe.reward.size(), entry.rewardCurrencies().size())) {
            moneyTooltip(tooltip, font, "qshop.jei.reward", entry.rewardCurrencies(), entry.quoteReady());
        } else if (entry.canOpen() && onButton(x, y)) {
            wrap(tooltip, font, Component.translatable("qshop.jei.open_tooltip"));
        } else if (!entry.quoteReady() && y >= FOOTER_Y && y < HEIGHT && x >= MARGIN && x < BUTTON.left()) {
            wrap(tooltip, font, Component.translatable("qshop.jei.price_tooltip"));
        }
    }

    private static void tooltip(ITooltipBuilder tooltip, Font font, Component heading, String detail) {
        wrap(tooltip, font, heading);
        if (!detail.isBlank()) wrap(tooltip, font, Component.literal(detail));
    }

    private static void itemTooltip(ITooltipBuilder tooltip, Font font, String label, List<ItemAmount> items) {
        tooltip.add(Component.translatable(label));
        wrap(tooltip, font, Component.translatable("qshop.jei.item_overflow", items.size() - VISIBLE_ITEMS));
        for (ItemAmount item : items) {
            ItemStack stack = item.stack();
            Component name = stack.isEmpty() ? Component.literal(item.itemId().toString()) : stack.getHoverName();
            wrap(tooltip, font, Component.translatable("qshop.jei.item_leg", item.count(), name));
        }
        if (items.stream().anyMatch(item -> !item.variantExact())) {
            wrap(tooltip, font, Component.translatable("qshop.jei.item_reference"));
        }
    }

    private static void moneyTooltip(ITooltipBuilder tooltip, Font font, String label, List<CurrencyLeg> legs, boolean fixed) {
        tooltip.add(Component.translatable(label));
        for (CurrencyLeg leg : legs) {
            String name = currencyName(leg);
            String code = name.equals(leg.id()) ? "" : " (" + leg.id() + ")";
            wrap(tooltip, font, Component.literal(currencyAmount(leg) + " " + name + code));
        }
        wrap(tooltip, font, Component.translatable(fixed ? "qshop.jei.fixed_tooltip" : "qshop.jei.price_tooltip"));
    }

    private static void wrap(ITooltipBuilder tooltip, Font font, Component text) {
        int width = Math.max(48, Math.min(220, Minecraft.getInstance().getWindow().getGuiScaledWidth() - 36));
        tooltip.addAll(font.getSplitter().splitLines(text, width, Style.EMPTY));
    }

    private static Breadcrumb breadcrumb(Font font, JeiTrade recipe, String rawShop, String rawTab) {
        String shop = label(rawShop, null, recipe.ref.shopId());
        String tab = label(rawTab, "qshop.jei.subshop", "Subshop");
        int separator = font.width(">");
        int available = CONTENT_WIDTH - separator - 10;
        int shopWidth = Math.min(font.width(shop), available - Math.min(available / 2, font.width(tab)));
        int separatorX = MARGIN + shopWidth + 5;
        int tabX = separatorX + separator + 5;
        int tabWidth = Math.min(font.width(tab), CONTENT_WIDTH + MARGIN - tabX);
        return new Breadcrumb(shop, tab, shopWidth, tabWidth, separatorX, separator, tabX);
    }

    private record Breadcrumb(String shop, String tab, int shopWidth, int tabWidth, int separatorX, int separatorWidth, int tabX) {
        boolean onShop(double x) { return x >= MARGIN && x < MARGIN + shopWidth; }
        boolean onTab(double x) { return x >= tabX && x < tabX + tabWidth; }
    }

    private static SideHeading sideHeading(Font font, int panelX, boolean give, int items) {
        String extra = items > VISIBLE_ITEMS ? "+" + (items - VISIBLE_ITEMS) : "";
        int extraWidth = font.width(extra);
        int gap = extra.isEmpty() ? 0 : 5;
        String label = clip(font, translated(give ? "qshop.jei.pay" : "qshop.jei.reward"),
                PANEL_WIDTH - 8 - gap - extraWidth, true);
        int labelWidth = font.width(label);
        int x = panelX + (PANEL_WIDTH - labelWidth - gap - extraWidth) / 2;
        return new SideHeading(x, label, x + labelWidth + gap, extra, extraWidth);
    }

    private record SideHeading(int x, String label, int extraX, String extra, int extraWidth) {
        boolean onExtra(double mouseX, double mouseY) {
            return extraWidth > 0 && mouseX >= extraX - 2 && mouseX < extraX + extraWidth + 2
                    && mouseY >= SIDE_HEADING_Y - 2 && mouseY < SIDE_HEADING_Y + 10;
        }
    }

    private static int moneyY(int items) {
        int rows = (Math.min(items, VISIBLE_ITEMS) + ITEMS_PER_ROW - 1) / ITEMS_PER_ROW;
        return ITEM_Y + rows * ITEM_STEP;
    }

    private static boolean onMoney(double x, double y, int panelX, int items, int currencies) {
        if (currencies == 0 || x < panelX || x >= panelX + PANEL_WIDTH) return false;
        int start = moneyY(items);
        return y >= start - 1 && y < start + (Math.min(currencies, VISIBLE_CURRENCIES) - 1) * MONEY_STEP + 9;
    }

    private static boolean onButton(double x, double y) {
        return x >= BUTTON.left() && x < BUTTON.right() && y >= BUTTON.top() && y < BUTTON.bottom();
    }

    private static String label(String raw, String key, String fallback) {
        return QText.name(raw, key, fallback).getString().strip();
    }

    private static String translated(String key) {
        return Component.translatable(key).getString();
    }

    private static String currencyName(CurrencyLeg leg) {
        return Component.translatableWithFallback("qshop.currency." + leg.id(), leg.id()).getString();
    }

    private static String currencyAmount(CurrencyLeg leg) {
        BigDecimal decimal = BigDecimal.valueOf(leg.amount()).stripTrailingZeros();
        if (decimal.precision() - decimal.scale() <= 12 && decimal.scale() <= 12) return decimal.toPlainString();
        return decimal.toString();
    }

    private static String currency(Font font, CurrencyLeg leg, int width) {
        String amount = currencyAmount(leg);
        if (font.width(amount + " " + ELLIPSIS) > width) {
            // Prefer an explicit approximate number to a bare/truncated amount in a narrow row.
            // The tooltip always uses the exact value and currency name.
            String compact = "~" + BigDecimal.valueOf(leg.amount()).round(new MathContext(3)).stripTrailingZeros();
            if (font.width(compact) < font.width(amount)) amount = compact;
        }
        return clip(font, amount + " " + currencyName(leg), width, true);
    }

    private static String clip(Font font, String text, int width, boolean mark) {
        if (width <= 0) return "";
        if (font.width(text) <= width) return text;
        String end = mark ? ELLIPSIS : "";
        int remaining = width - font.width(end);
        return remaining > 0 ? font.plainSubstrByWidth(text, remaining).stripTrailing() + end : "";
    }

    private static void line(GuiGraphicsExtractor graphics, Font font, String text, int x, int y, int width, int rgb) {
        graphics.text(font, clip(font, text, width, true), x, y, rgb, false);
    }

    private static void centered(GuiGraphicsExtractor graphics, Font font, String text, int x, int width, int y, int rgb) {
        String fits = clip(font, text, width - 8, true);
        graphics.text(font, fits, x + (width - font.width(fits)) / 2, y, rgb, false);
    }

    private static void rightAligned(GuiGraphicsExtractor graphics, Font font, String text, int endX, int y, int width, int rgb) {
        String fits = clip(font, text, width, true);
        graphics.text(font, fits, endX - font.width(fits), y, rgb, false);
    }
}
