package com.qshop.net;

import com.qshop.QShopMod;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Server -> client: informs the local player that a shop trade completed. */
public class TradeSuccessPacket implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<TradeSuccessPacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(QShopMod.MODID, "trade_success"));
    public static final StreamCodec<FriendlyByteBuf, TradeSuccessPacket> STREAM_CODEC =
            CustomPacketPayload.codec(TradeSuccessPacket::encode, TradeSuccessPacket::decode);

    public final String shopToClose;
    public final long closeToken;
    public TradeSuccessPacket() { this("", 0L); }
    public TradeSuccessPacket(String shopToClose, long closeToken) {
        this.shopToClose = shopToClose;
        this.closeToken = closeToken;
    }

    public static void encode(TradeSuccessPacket packet, FriendlyByteBuf buf) {
        if (packet.closeToken != 0L) {
            buf.writeUtf(packet.shopToClose);
            buf.writeLong(packet.closeToken);
        }
    }

    public static TradeSuccessPacket decode(FriendlyByteBuf buf) {
        if (!buf.isReadable()) return new TradeSuccessPacket(); // legacy success has exactly zero bytes
        if (buf.readableBytes() < Long.BYTES + 2) throw new IllegalArgumentException("Incomplete shop close confirmation request");
        String shop = buf.readUtf();
        if (shop.isBlank() || buf.readableBytes() != Long.BYTES) throw new IllegalArgumentException("Invalid shop close confirmation request");
        long token = buf.readLong();
        if (token == 0L) throw new IllegalArgumentException("Missing shop close token");
        return new TradeSuccessPacket(shop, token);
    }

    public void handle(IPayloadContext context) {
        context.enqueueWork(() -> QShopNetwork.clientReceivers().tradeSuccess().accept(this));
    }

    @Override
    public CustomPacketPayload.Type<TradeSuccessPacket> type() {
        return TYPE;
    }
}
