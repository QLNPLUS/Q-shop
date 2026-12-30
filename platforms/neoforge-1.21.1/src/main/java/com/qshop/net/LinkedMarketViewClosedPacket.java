package com.qshop.net;

import com.qshop.market.LinkedMarketWorld;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Removes only the sender's existing live market view. It never opens or authorizes a shop. */
public record LinkedMarketViewClosedPacket(String shopId) implements CustomPacketPayload {
    public static final Type<LinkedMarketViewClosedPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("qshop","linked_market_view_closed"));
    public static final StreamCodec<FriendlyByteBuf, LinkedMarketViewClosedPacket> STREAM_CODEC =
            StreamCodec.of((buffer, value) -> buffer.writeUtf(value.shopId(),256),
                    buffer -> new LinkedMarketViewClosedPacket(buffer.readUtf(256)));
    @Override public Type<LinkedMarketViewClosedPacket> type() { return TYPE; }
    public void handle(IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player)
                LinkedMarketWorld.closeView(player.getServer(),player,shopId);
        });
    }
}
