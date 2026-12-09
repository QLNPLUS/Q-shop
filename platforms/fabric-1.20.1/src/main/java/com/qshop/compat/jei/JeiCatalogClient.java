package com.qshop.compat.jei;

import com.qshop.client.ClientPacketHandler;
import com.qshop.client.JeiCatalogClientTransport;
import com.qshop.net.jei.JeiCatalogSnapshot;
import com.qshop.net.jei.JeiCatalogSnapshot.Entry;
import com.qshop.net.jei.JeiCatalogSnapshot.ItemAmount;
import com.qshop.net.jei.JeiOpenFocus;
import com.qshop.net.jei.StableEntryRef;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.recipe.advanced.ISimpleRecipeManagerPlugin;
import mezz.jei.api.runtime.IJeiRuntime;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.Connection;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/** This class is reachable only through the optional physical-client JEI plugin. */
final class JeiCatalogClient implements ISimpleRecipeManagerPlugin<JeiTrade> {
    static final JeiCatalogClient INSTANCE = new JeiCatalogClient();
    private static final long POLL = TimeUnit.SECONDS.toNanos(5);
    private static final long OPEN_TIMEOUT = TimeUnit.SECONDS.toNanos(5);

    private volatile Listing listing = Listing.EMPTY;
    private final Set<JeiTrade> drawn = new HashSet<>();
    private IJeiRuntime runtime;
    private boolean installed;
    private boolean categoryVisible;
    private Screen drawnOn;
    private Connection connection;
    private ClientLevel level;
    private long nextPoll;
    private long revision = Long.MIN_VALUE;
    private PendingOpen pending;

    private JeiCatalogClient() {}

    void attach(IJeiRuntime next) {
        Minecraft.getInstance().execute(() -> {
            if (!installed) {
                JeiCatalogClientTransport.registerClient(this::receive, this::open);
                ClientTickEvents.END_CLIENT_TICK.register(this::tick);
                ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(this::reset));
                ScreenEvents.BEFORE_INIT.register((client, screen, width, height) -> {
                    if (!isRecipeScreen(screen)) return;
                    ScreenEvents.beforeRender(screen).register((rendered, graphics, mouseX, mouseY, delta) -> {
                        drawnOn = rendered;
                        drawn.clear();
                    });
                    ScreenEvents.remove(screen).register(removed -> {
                        if (pending != null && pending.source() == removed) pending = null;
                        if (drawnOn == removed) {
                            drawnOn = null;
                            drawn.clear();
                        }
                    });
                });
                installed = true;
            }
            reset();
            runtime = next;
            categoryVisible = false;
            next.getRecipeManager().hideRecipeCategory(JeiTradeCategory.TYPE);
        });
    }

    void detach() {
        Minecraft.getInstance().execute(() -> {
            reset();
            runtime = null;
            categoryVisible = false;
        });
    }

    private void tick(Minecraft mc) {
        if (runtime == null) return;
        Connection current = currentConnection(mc);
        if (current != connection || mc.level != level) {
            reset();
            connection = current;
            level = mc.level;
        }
        long now = System.nanoTime();
        expireOpen(mc, now);
        if (connection == null || level == null || mc.player == null || now - nextPoll < 0) return;
        nextPoll = now + POLL;
        JeiCatalogClientTransport.requestCatalog();
    }

    void markDrawn(JeiTrade recipe) {
        if (drawnOn != null && drawnOn == Minecraft.getInstance().screen) drawn.add(recipe);
    }

    private boolean isRecipeScreen(Screen screen) {
        return runtime != null && screen != null && screen == runtime.getRecipesGui();
    }

    private void reset() {
        JeiCatalogClientTransport.reset(null);
        connection = null;
        level = null;
        pending = null;
        revision = Long.MIN_VALUE;
        nextPoll = System.nanoTime();
        replace(Listing.EMPTY);
        drawnOn = null;
        drawn.clear();
    }

    private void receive(Connection receivedOn, JeiCatalogSnapshot packet) {
        Minecraft mc = Minecraft.getInstance();
        if (!isCurrent(mc, receivedOn) || packet.revision() < revision) return;
        revision = packet.revision();
        replace(packet.enabled() ? Listing.create(listing, packet.entries()) : Listing.EMPTY);
    }

    private void replace(Listing next) {
        listing = next;
        ClientPacketHandler.closeInvalidJeiFocus(ref -> {
            Offer offer = next.byRef().get(ref);
            return offer != null && offer.entry().canOpen();
        });
        if (pending != null) {
            Entry current = entry(pending.recipe());
            if (current == null || !current.canOpen()) pending = null;
        }
        if (runtime == null) return;
        boolean visible = !next.all().isEmpty();
        if (categoryVisible != visible) {
            if (visible) runtime.getRecipeManager().unhideRecipeCategory(JeiTradeCategory.TYPE);
            else runtime.getRecipeManager().hideRecipeCategory(JeiTradeCategory.TYPE);
            categoryVisible = visible;
        }
        Screen screen = Minecraft.getInstance().screen;
        if (screen == drawnOn && isRecipeScreen(screen) && drawn.stream().anyMatch(recipe -> entry(recipe) == null)) {
            // JEI may retain already-rendered recipe layouts until its screen changes. Close
            // only when a displayed QShop layout has disappeared/replaced, never on price ticks.
            screen.onClose();
        }
    }

    Entry entry(JeiTrade recipe) {
        Offer current = listing.byRef().get(recipe.ref);
        return current != null && current.recipe() == recipe ? current.entry() : null;
    }

    boolean canOpen(JeiTrade recipe) {
        Entry entry = entry(recipe);
        Minecraft mc = Minecraft.getInstance();
        return entry != null && entry.canOpen() && pending == null
                && isRecipeScreen(mc.screen) && isCurrent(mc, connection);
    }

    boolean beginOpen(JeiTrade recipe) {
        if (!canOpen(recipe)) return false;
        Minecraft mc = Minecraft.getInstance();
        long requestId = JeiCatalogClientTransport.requestOpen(recipe.ref);
        if (requestId <= 0) return false;
        pending = new PendingOpen(requestId, recipe, connection, mc.screen, System.nanoTime() + OPEN_TIMEOUT);
        return true;
    }

    private void open(Connection receivedOn, JeiOpenFocus response) {
        Minecraft mc = Minecraft.getInstance();
        expireOpen(mc, System.nanoTime());
        PendingOpen request = pending;
        if (request == null || request.id() != response.requestId() || request.connection() != receivedOn
                || !request.recipe().ref.equals(response.ref()) || !isCurrent(mc, receivedOn)) return;
        pending = null;
        Entry current = entry(request.recipe());
        if (current == null || !current.canOpen() || !isRecipeScreen(mc.screen)) return;
        StableEntryRef ref = response.ref();
        ClientPacketHandler.openJeiFocus(response.shop(), ref);
    }

    private void expireOpen(Minecraft mc, long now) {
        if (pending != null && (pending.source() != mc.screen || now - pending.expiresAt() >= 0)) pending = null;
    }

    private boolean isCurrent(Minecraft mc, Connection receivedOn) {
        return runtime != null && receivedOn != null && receivedOn == connection && receivedOn == currentConnection(mc)
                && level != null && level == mc.level && mc.player != null;
    }

    private static Connection currentConnection(Minecraft mc) {
        return mc.getConnection() == null ? null : mc.getConnection().getConnection();
    }

    @Override
    public boolean isHandledInput(ITypedIngredient<?> input) {
        return !getRecipesForInput(input).isEmpty();
    }

    @Override
    public boolean isHandledOutput(ITypedIngredient<?> output) {
        return !getRecipesForOutput(output).isEmpty();
    }

    @Override
    public List<JeiTrade> getRecipesForInput(ITypedIngredient<?> input) {
        return lookup(input, listing.inputs());
    }

    @Override
    public List<JeiTrade> getRecipesForOutput(ITypedIngredient<?> output) {
        return lookup(output, listing.outputs());
    }

    @Override
    public List<JeiTrade> getAllRecipes() {
        return listing.all();
    }

    private static List<JeiTrade> lookup(ITypedIngredient<?> ingredient, Map<ResourceLocation, List<JeiTrade>> index) {
        return ingredient.getItemStack().filter(stack -> !stack.isEmpty())
                .map(stack -> index.getOrDefault(BuiltInRegistries.ITEM.getKey(stack.getItem()), List.of()))
                .orElseGet(List::of);
    }

    private record PendingOpen(long id, JeiTrade recipe, Connection connection, Screen source, long expiresAt) {}
    private record Offer(JeiTrade recipe, Entry entry) {}

    private record Listing(Map<StableEntryRef, Offer> byRef, List<JeiTrade> all,
                           Map<ResourceLocation, List<JeiTrade>> inputs, Map<ResourceLocation, List<JeiTrade>> outputs) {
        private static final Listing EMPTY = new Listing(Map.of(), List.of(), Map.of(), Map.of());

        static Listing create(Listing previous, List<Entry> entries) {
            var offers = new LinkedHashMap<StableEntryRef, Offer>();
            var duplicates = new HashSet<StableEntryRef>();
            for (Entry entry : entries) {
                StableEntryRef ref = entry.ref();
                if (duplicates.contains(ref)) continue;
                if (offers.remove(ref) != null) {
                    duplicates.add(ref);
                    continue;
                }
                if (entry.payItems().isEmpty() && entry.rewardItems().isEmpty()) continue;
                Offer existing = previous.byRef().get(ref);
                JeiTrade recipe = existing != null && existing.recipe().sameItems(entry)
                        ? existing.recipe() : new JeiTrade(entry);
                offers.put(ref, new Offer(recipe, entry));
            }
            if (offers.isEmpty()) return EMPTY;
            List<JeiTrade> all = offers.values().stream().map(Offer::recipe).toList();
            return new Listing(Collections.unmodifiableMap(offers), all, index(all, true), index(all, false));
        }

        private static Map<ResourceLocation, List<JeiTrade>> index(List<JeiTrade> all, boolean pay) {
            Map<ResourceLocation, List<JeiTrade>> result = new HashMap<>();
            for (JeiTrade recipe : all) {
                Set<ResourceLocation> seen = new HashSet<>();
                for (ItemAmount amount : pay ? recipe.pay : recipe.reward) {
                    if (seen.add(amount.itemId())) {
                        result.computeIfAbsent(amount.itemId(), ignored -> new ArrayList<>()).add(recipe);
                    }
                }
            }
            result.replaceAll((ignored, recipes) -> List.copyOf(recipes));
            return Map.copyOf(result);
        }
    }
}
