package com.qshop.client;

import com.qshop.api.QShopAddonApi.RequesterShop;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/** Native QShop list for the NeoForge 1.21.1 Requester picker; only filtered server rows reach it. */
public final class RequesterShopListScreen extends QShopScreen {
    private static final int WIDTH = 244;
    private static final int HEIGHT = 196;
    private static final int ROWS = 6;
    private final List<RequesterShop> shops;
    private final Consumer<RequesterShop> onSelected;
    private final Runnable onCancel;
    private int page;
    private boolean finished;

    private RequesterShopListScreen(List<RequesterShop> shops, Consumer<RequesterShop> onSelected, Runnable onCancel) {
        super(Component.translatable("qshop.requester.picker.shops"));
        this.shops = List.copyOf(shops);
        this.onSelected = Objects.requireNonNull(onSelected);
        this.onCancel = Objects.requireNonNull(onCancel);
    }

    public static Screen create(List<RequesterShop> shops, Consumer<RequesterShop> onSelected, Runnable onCancel) {
        return new RequesterShopListScreen(shops, onSelected, onCancel);
    }

    @Override protected int qshopContentWidth() { return WIDTH; }
    @Override protected int qshopContentHeight() { return HEIGHT; }

    private int pages() { return Math.max(1, (shops.size() + ROWS - 1) / ROWS); }
    private int left() { return (width - WIDTH) / 2; }
    private int top() { return (height - HEIGHT) / 2; }

    @Override
    protected void init() {
        addButtons();
    }

    private void addButtons() {
        clearWidgets();
        int x = left();
        int y = top();
        for (int i = 0; i < ROWS && page * ROWS + i < shops.size(); i++) {
            RequesterShop shop = shops.get(page * ROWS + i);
            Component label = Component.literal(font.plainSubstrByWidth(shop.displayName(), WIDTH - 57));
            addRenderableWidget(Button.builder(label, b -> select(shop))
                    .bounds(x + 33, y + 25 + i * 21, WIDTH - 43, 20).build());
        }
        Button previous = addRenderableWidget(Button.builder(Component.literal("<"), b -> turn(-1))
                .bounds(x + 10, y + HEIGHT - 32, 22, 20).build());
        Button next = addRenderableWidget(Button.builder(Component.literal(">"), b -> turn(1))
                .bounds(x + 84, y + HEIGHT - 32, 22, 20).build());
        previous.active = page > 0;
        next.active = page + 1 < pages();
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> onClose())
                .bounds(x + WIDTH - 91, y + HEIGHT - 32, 81, 20).build());
    }

    private void turn(int change) {
        page = Math.max(0, Math.min(pages() - 1, page + change));
        addButtons();
    }

    private void select(RequesterShop shop) {
        if (finished) return;
        // Selection starts an async request. Back must be able to reuse this
        // exact screen with its current page; only Cancel closes it for good.
        onSelected.accept(shop);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // Minecraft 1.21 blurs the existing framebuffer in Screen.renderBackground.
        // Flush the scene first, then draw roster content after blur and before the widgets.
        g.flush();
        super.renderBackground(g, mouseX, mouseY, partialTick);
        g.flush();

        int x = left();
        int y = top();
        g.fill(x, y, x + WIDTH, y + HEIGHT, 0xf0242127);
        g.drawCenteredString(font, title, width / 2, y + 8, 0xffffff);
        if (shops.isEmpty()) {
            g.drawCenteredString(font, Component.translatable("qshop.requester.picker.empty"),
                    width / 2, y + 84, 0xdedede);
        }
        for (int i = 0; i < ROWS && page * ROWS + i < shops.size(); i++) {
            var icon = shops.get(page * ROWS + i).icon();
            if (!icon.isEmpty()) g.renderItem(icon, x + 12, y + 27 + i * 21);
        }
        g.drawCenteredString(font, (page + 1) + "/" + pages(), x + 58, y + HEIGHT - 26, 0xffffff);
    }

    @Override
    public void onClose() {
        if (finished) return;
        finished = true;
        onCancel.run();
    }
}
