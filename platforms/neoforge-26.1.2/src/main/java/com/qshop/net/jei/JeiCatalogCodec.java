package com.qshop.net.jei;

import com.qshop.net.OpenShopPacket;
import com.qshop.net.jei.JeiCatalogSnapshot.CurrencyLeg;
import com.qshop.net.jei.JeiCatalogSnapshot.Entry;
import com.qshop.net.jei.JeiCatalogSnapshot.ItemAmount;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.neoforged.neoforge.network.connection.ConnectionType;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import static com.qshop.net.jei.JeiCatalogSnapshot.*;

/** Self-contained optional payload codec; the primary QShop v6 message table is unchanged. */
final class JeiCatalogCodec {
    static final int MAX_CATALOG_BYTES = 512 * 1024;
    static final int MAX_OPEN_BYTES = 512 * 1024;

    private JeiCatalogCodec() {}

    static void writeRef(FriendlyByteBuf buf, StableEntryRef ref) {
        buf.writeUtf(ref.shopId(), StableEntryRef.MAX_SHOP_ID);
        buf.writeUUID(ref.tabUuid());
        buf.writeUUID(ref.entryUuid());
    }

    static StableEntryRef readRef(FriendlyByteBuf buf) {
        return new StableEntryRef(buf.readUtf(StableEntryRef.MAX_SHOP_ID), buf.readUUID(), buf.readUUID());
    }

    static void writeSnapshot(JeiCatalogSnapshot snapshot, FriendlyByteBuf buf, JeiCatalogProtocol protocol) {
        buf.writeLong(snapshot.revision());
        buf.writeBoolean(snapshot.enabled());
        buf.writeVarInt(snapshot.entries().size());
        for (Entry entry : snapshot.entries()) {
            writeRef(buf, entry.ref());
            buf.writeUtf(entry.shopName(), MAX_LABEL);
            buf.writeUtf(entry.tabName(), MAX_LABEL);
            buf.writeUtf(entry.entryName(), MAX_LABEL);
            writeItems(buf, entry.payItems());
            writeItems(buf, entry.rewardItems());
            writeCurrencies(buf, entry.payCurrencies());
            writeCurrencies(buf, entry.rewardCurrencies());
            buf.writeBoolean(entry.quoteReady());
            buf.writeBoolean(entry.canOpen());
            if (protocol.descriptions) {
                buf.writeUtf(entry.shopDescription(), MAX_DESCRIPTION);
                buf.writeUtf(entry.tabDescription(), MAX_DESCRIPTION);
                buf.writeUtf(entry.entryDescription(), MAX_DESCRIPTION);
            }
        }
    }

    static JeiCatalogSnapshot readSnapshot(FriendlyByteBuf buf, JeiCatalogProtocol protocol) {
        if (buf.readableBytes() > MAX_CATALOG_BYTES) throw new IllegalArgumentException("Catalog frame too large");
        long revision = buf.readLong();
        boolean enabled = buf.readBoolean();
        List<Entry> entries = readList(buf, MAX_ROWS, b -> new Entry(readRef(b), readLabel(b),
                readLabel(b), readLabel(b), readList(b, MAX_LEGS, JeiCatalogCodec::readItem),
                readList(b, MAX_LEGS, JeiCatalogCodec::readItem), readList(b, MAX_LEGS, JeiCatalogCodec::readCurrency),
                readList(b, MAX_LEGS, JeiCatalogCodec::readCurrency), b.readBoolean(), b.readBoolean(),
                protocol.descriptions ? b.readUtf(MAX_DESCRIPTION) : "",
                protocol.descriptions ? b.readUtf(MAX_DESCRIPTION) : "",
                protocol.descriptions ? b.readUtf(MAX_DESCRIPTION) : ""));
        if (buf.isReadable()) throw new IllegalArgumentException("Unexpected catalog frame data");
        return new JeiCatalogSnapshot(revision, enabled, entries);
    }

    private static String readLabel(FriendlyByteBuf buf) {
        // V1 servers may still author legacy color codes; do not reject their valid older frame.
        return JeiCatalogText.plain(buf.readUtf(MAX_LABEL), MAX_LABEL);
    }

    private static void writeItems(FriendlyByteBuf buf, List<ItemAmount> items) {
        buf.writeVarInt(items.size());
        for (ItemAmount item : items) {
            buf.writeUtf(item.itemId().toString(), MAX_ID);
            buf.writeVarInt(item.count());
            buf.writeBoolean(item.variantExact());
        }
    }

    private static ItemAmount readItem(FriendlyByteBuf buf) {
        return new ItemAmount(Identifier.tryParse(buf.readUtf(MAX_ID)), buf.readVarInt(), buf.readBoolean());
    }

    private static void writeCurrencies(FriendlyByteBuf buf, List<CurrencyLeg> list) {
        buf.writeVarInt(list.size());
        for (CurrencyLeg c : list) {
            buf.writeUtf(c.id(), MAX_ID);
            buf.writeDouble(c.amount());
        }
    }

    private static CurrencyLeg readCurrency(FriendlyByteBuf buf) {
        return new CurrencyLeg(buf.readUtf(MAX_ID), buf.readDouble());
    }

    private static <T> List<T> readList(FriendlyByteBuf buf, int max, Function<FriendlyByteBuf, T> decode) {
        int size = buf.readVarInt();
        if (size < 0 || size > max) throw new IllegalArgumentException("Catalog list exceeds limit");
        List<T> out = new ArrayList<>(size);
        for (int i = 0; i < size; i++) out.add(decode.apply(buf));
        return out;
    }

    static byte[] encodeOpen(OpenShopPacket packet, RegistryAccess registries) {
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(512, MAX_OPEN_BYTES), registries, ConnectionType.NEOFORGE);
        try {
            OpenShopPacket.encode(packet, buf);
            byte[] payload = new byte[buf.readableBytes()];
            buf.readBytes(payload);
            return payload;
        } finally {
            buf.release();
        }
    }

    static OpenShopPacket decodeOpen(byte[] payload, RegistryAccess registries) {
        if (payload.length > MAX_OPEN_BYTES) throw new IllegalArgumentException("Open-shop frame too large");
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(payload), registries, ConnectionType.NEOFORGE);
        try {
            OpenShopPacket shop = OpenShopPacket.decode(buf);
            if (buf.isReadable()) throw new IllegalArgumentException("Unexpected open-shop frame data");
            return shop;
        } finally {
            buf.release();
        }
    }
}
