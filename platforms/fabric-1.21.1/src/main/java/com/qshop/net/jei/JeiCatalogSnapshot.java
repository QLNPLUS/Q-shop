package com.qshop.net.jei;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.Objects;

/** Bounded public projection. No shop objects, player ledgers, commands, requirement ids or item NBT. */
public record JeiCatalogSnapshot(long revision, boolean enabled, List<Entry> entries) {
    public static final int MAX_ROWS = 128;
    public static final int MAX_LEGS = 8;
    public static final int MAX_LABEL = 96;
    public static final int MAX_DESCRIPTION = 384;
    public static final int MAX_ID = 128;
    public static final int MAX_ITEM_COUNT = 1_000_000;

    public JeiCatalogSnapshot {
        entries = List.copyOf(entries);
        if (revision <= 0L || entries.size() > MAX_ROWS || (!enabled && !entries.isEmpty())) {
            throw new IllegalArgumentException("Invalid catalog snapshot");
        }
    }

    public record Entry(StableEntryRef ref, String shopName, String tabName, String entryName,
                        List<ItemAmount> payItems, List<ItemAmount> rewardItems,
                        List<CurrencyLeg> payCurrencies, List<CurrencyLeg> rewardCurrencies,
                        boolean quoteReady, boolean canOpen,
                        String shopDescription, String tabDescription, String entryDescription) {
        /** Legacy offers contain no descriptions. */
        public Entry(StableEntryRef ref, String shopName, String tabName, String entryName,
                     List<ItemAmount> payItems, List<ItemAmount> rewardItems,
                     List<CurrencyLeg> payCurrencies, List<CurrencyLeg> rewardCurrencies,
                     boolean quoteReady, boolean canOpen) {
            this(ref, shopName, tabName, entryName, payItems, rewardItems, payCurrencies, rewardCurrencies,
                    quoteReady, canOpen, "", "", "");
        }

        public Entry {
            Objects.requireNonNull(ref, "ref");
            label(shopName);
            label(tabName);
            label(entryName);
            description(shopDescription);
            description(tabDescription);
            description(entryDescription);
            payItems = legs(payItems);
            rewardItems = legs(rewardItems);
            payCurrencies = legs(payCurrencies);
            rewardCurrencies = legs(rewardCurrencies);
            if (payItems.isEmpty() && rewardItems.isEmpty()) {
                throw new IllegalArgumentException("Catalog rows need a public item ingredient");
            }
        }

        private static <T> List<T> legs(List<T> input) {
            List<T> copy = List.copyOf(input);
            if (copy.size() > MAX_LEGS) throw new IllegalArgumentException("Too many catalog legs");
            return copy;
        }

        private static void description(String value) {
            if (value == null || value.length() > MAX_DESCRIPTION
                    || !value.equals(JeiCatalogText.plain(value, MAX_DESCRIPTION))) {
                throw new IllegalArgumentException("Invalid catalog description");
            }
        }

        private static void label(String value) {
            if (value == null || value.length() > MAX_LABEL || value.codePoints().anyMatch(Character::isISOControl)) {
                throw new IllegalArgumentException("Invalid catalog label");
            }
        }
    }

    /** variantExact=false explicitly means item-id matching only; actual tags stay server side. */
    public record ItemAmount(ResourceLocation itemId, int count, boolean variantExact) {
        public ItemAmount {
            if (itemId == null || itemId.toString().length() > MAX_ID || count <= 0 || count > MAX_ITEM_COUNT) {
                throw new IllegalArgumentException("Invalid catalog item ingredient");
            }
        }

        public ItemStack stack() {
            var item = BuiltInRegistries.ITEM.get(itemId);
            return item == null || item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item, count);
        }
    }

    /** One trade's exact fixed amount, or the configured base reference on a dynamic row. */
    public record CurrencyLeg(String id, double amount) {
        public CurrencyLeg {
            if (id == null || id.isBlank() || id.length() > MAX_ID || id.codePoints().anyMatch(Character::isISOControl)
                    || !Double.isFinite(amount) || amount < 0D) {
                throw new IllegalArgumentException("Invalid catalog currency ingredient");
            }
        }
    }
}
