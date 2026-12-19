package com.qshop.shop;

import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.StringTag;

/** Shared public presentation-field projection for every Requester loader and protocol version. */
final class RequesterPreviewData {
    private RequesterPreviewData() {}

    // Never copy arbitrary CUSTOM_DATA, container contents, capabilities, embedded commands or owner metadata.
    // TaCZ deliberately uses one registry item for many visual IDs. Its published item NBT schema
    // (GunItemDataAccessor / AttachmentItemDataAccessor) is treated as public variant information.
    private static final Set<String> TACZ_VALUES = Set.of("GunId", "GunDisplayId", "GunFireMode", "HasBulletInBarrel",
            "GunCurrentAmmoCount", "GunLevelExp", "DummyAmmo", "MaxDummyAmmo", "AttachmentLock", "HeatAmount", "OverHeated",
            "AttachmentId", "AmmoId", "AmmoCount", "Creative", "AllTypeCreative", "Level", "Skin", "ZoomNumber", "LaserColor", "BlockId");
    private static final Set<String> ATTACHMENTS = Set.of("AttachmentSCOPE", "AttachmentMUZZLE", "AttachmentSTOCK",
            "AttachmentGRIP", "AttachmentLASER", "AttachmentEXTENDED_MAG");

    static void simple(CompoundTag src, CompoundTag dst, String key) {
        var v = src.get(key);
        if (v instanceof NumericTag || v instanceof StringTag) {
            if (v.sizeInBytes() > 4096) throw new IllegalArgumentException("preview field too long");
            dst.put(key, v.copy());
        }
    }
    static CompoundTag variant(CompoundTag src, boolean nested) {
        var dst = new CompoundTag();
        for (String key : TACZ_VALUES) simple(src, dst, key);
        if (!nested) for (String key : ATTACHMENTS) {
            if (!(src.get(key) instanceof CompoundTag original)) continue;
            var child = new CompoundTag();
            simple(original, child, "id"); simple(original, child, "Count"); simple(original, child, "count");
            if (original.get("tag") instanceof CompoundTag tag) child.put("tag", variant(tag, true));
            if (original.get("components") instanceof CompoundTag parts
                    && parts.get("minecraft:custom_data") instanceof CompoundTag tag) {
                var projected = new CompoundTag();
                projected.put("minecraft:custom_data", variant(tag, true));
                child.put("components", projected);
            }
            if (!child.isEmpty()) dst.put(key, child);
        }
        return dst;
    }
}
