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
    private int rosterWidth(){return ShopSurface.active()?304:WIDTH;}
    private static final int HEIGHT = 196;
    private int rosterHeight(){return ShopSurface.active()?224:HEIGHT;}
    private static final int ROWS = 6;
    private int rosterRows(){return ShopSurface.active()?7:ROWS;}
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

    @Override protected int qshopContentWidth() { return rosterWidth(); }
    @Override protected int qshopContentHeight() { return rosterHeight(); }

    private int pages() { return Math.max(1, (shops.size() + rosterRows() - 1) / rosterRows()); }
    private int left() { return (width - rosterWidth()) / 2; }
    private int top() { return (height - rosterHeight()) / 2; }

    @Override
    protected void init() {
        addButtons();
    }

    private void addButtons() {
        clearWidgets();
        int x = left();
        int y = top();
        if(ShopSurface.active()) {
            var r=rosterLayout();
            for(int i=0; i<rosterRows() && page*rosterRows()+i<shops.size(); i++) {
                RequesterShop shop=shops.get(page*rosterRows()+i);
                addRenderableWidget(new QButton(r.buttonX(),r.rowY(i),r.buttonW(),r.rowH(),
                        Component.literal(shop.displayName()),b->select(shop)));
            }
            var previous=addRenderableWidget(new QButton(r.start(),r.footer(),22,20,Component.literal("<"),b->turn(-1)));
            var next=addRenderableWidget(new QButton(r.next(),r.footer(),22,20,Component.literal(">"),b->turn(1)));
            previous.active=page>0; next.active=page+1<pages();
            addRenderableWidget(new QButton(r.end()-70,r.footer(),70,20,Component.translatable("gui.cancel"),b->onClose()));
            return;
        }
        for (int i = 0; i < rosterRows() && page * rosterRows() + i < shops.size(); i++) {
            RequesterShop shop = shops.get(page * rosterRows() + i);
            Component label = Component.literal(font.plainSubstrByWidth(shop.displayName(), rosterWidth() - 57));
            addRenderableWidget(Button.builder(label, b -> select(shop))
                    .bounds(x + 33, y + 25 + i * 21, rosterWidth() - 43, 20).build());
        }
        Button previous = addRenderableWidget(Button.builder(Component.literal("<"), b -> turn(-1))
                .bounds(x + 10, y + rosterHeight() - 32, 22, 20).build());
        Button next = addRenderableWidget(Button.builder(Component.literal(">"), b -> turn(1))
                .bounds(x + 84, y + rosterHeight() - 32, 22, 20).build());
        previous.active = page > 0;
        next.active = page + 1 < pages();
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> onClose())
                .bounds(x + rosterWidth() - 91, y + rosterHeight() - 32, 81, 20).build());
    }

    /** One layout drives both rows (native picker callbacks) and item/page ink. */
    private record Roster(int start,int end,int first,int step,int rowH,int gap,int footer) {
        int buttonX(){return start+16+gap;} int buttonW(){return end-buttonX();}
        int rowY(int i){return first+i*step;} int next(){return start+22+gap+28+gap;}
    }
    private Roster rosterLayout() {
        int p=ShopSurface.metric("contentPadding",8),gap=ShopSurface.metric("peerGap",3);
        int footer=top()+rosterHeight()-p-20, first=top()+p+16+gap;
        int available=footer-gap-first, step=available/rosterRows();
        return new Roster(left()+p,left()+rosterWidth()-p,first,step,Math.max(12,step-gap),gap,footer);
    }
    private void renderRoster(GuiGraphics g) {
        var r=rosterLayout();
        if(!qshopGlassPainted())ShopSurface.surface(g,"panel",left(),top(),rosterWidth(),rosterHeight(),0);
        ShopSurface.text(g,title,r.start(),top()+ShopSurface.metric("contentPadding",8),r.end()-r.start(),16,
                "heading",false,ShopSurface.ink("text",0xffffffff));
        if(shops.isEmpty())ShopSurface.text(g,Component.translatable("qshop.requester.picker.empty"),
                r.start(),top()+rosterHeight()/2-9,r.end()-r.start(),18,"description",true,ShopSurface.ink("muted",0xffdddddd));
        for(int i=0;i<rosterRows() && page*rosterRows()+i<shops.size();i++){
            var icon=shops.get(page*rosterRows()+i).icon();
            if(!icon.isEmpty())g.renderItem(icon,r.start(),r.rowY(i)+(r.rowH()-16)/2);
        }
        ShopSurface.text(g,Component.literal((page+1)+"/"+pages()),r.start()+22+r.gap(),r.footer(),28,20,
                "body",true,ShopSurface.ink("text",0xffffffff));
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
        if(ShopSurface.active()){ renderRoster(g); return; }
        g.flush();
        super.renderBackground(g, mouseX, mouseY, partialTick);
        g.flush();

        int x = left();
        int y = top();
        g.fill(x, y, x + rosterWidth(), y + rosterHeight(), 0xf0242127);
        g.drawCenteredString(font, title, width / 2, y + 8, 0xffffff);
        if (shops.isEmpty()) {
            g.drawCenteredString(font, Component.translatable("qshop.requester.picker.empty"),
                    width / 2, y + 84, 0xdedede);
        }
        for (int i = 0; i < rosterRows() && page * rosterRows() + i < shops.size(); i++) {
            var icon = shops.get(page * rosterRows() + i).icon();
            if (!icon.isEmpty()) g.renderItem(icon, x + 12, y + 27 + i * 21);
        }
        g.drawCenteredString(font, (page + 1) + "/" + pages(), x + 58, y + rosterHeight() - 26, 0xffffff);
    }

    @Override
    public void onClose() {
        if (finished) return;
        finished = true;
        onCancel.run();
    }
}
