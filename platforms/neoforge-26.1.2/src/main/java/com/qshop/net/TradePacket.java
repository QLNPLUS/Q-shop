package com.qshop.net;

import com.qshop.QShopMod;
import com.qshop.network.TradeRequest;
import com.qshop.shop.ShopManager;
import com.qshop.trade.TradeService;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.minecraft.server.level.ServerPlayer;


/** Client trade request: the displayed slot and its stable entry ID must still agree. */
public class TradePacket implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<TradePacket> TYPE = new CustomPacketPayload.Type<>(
            Identifier.fromNamespaceAndPath(QShopMod.MODID, "trade"));
    public static final StreamCodec<FriendlyByteBuf, TradePacket> STREAM_CODEC =
            CustomPacketPayload.codec(TradePacket::encode, TradePacket::decode);

    public String shopId = "";
    public int tabIndex = 0;
    public int entryIndex = 0;
    public int units = 1;
    public String entryUuid = "";
    private long marketToken = -1L;
    private long clickNonce;

    public TradePacket() {
    }

    public TradePacket(String shopId, int tabIndex, int entryIndex, int units, String entryUuid) {
        this(new TradeRequest(shopId, tabIndex, entryIndex, units, entryUuid));
    }

    public TradePacket(TradeRequest request) {
        this(request,-1L,0L);
    }

    public TradePacket(TradeRequest request, long marketToken, long nonce) {
        this.marketToken = marketToken;
        this.clickNonce = nonce;
        this.shopId = request.shopId();
        this.tabIndex = request.tabIndex();
        this.entryIndex = request.entryIndex();
        this.units = request.units();
        this.entryUuid = request.entryUuid();
    }

    /** Server-issued token only; no command, price, entry or permission is accepted here. */
    public static TradePacket closeReply(long token, boolean closed) {
        return new TradePacket(new TradeRequest("", -2, closed ? -2 : -3, 1, ""), -1L, token);
    }

    private TradeRequest request() {
        return new TradeRequest(shopId, tabIndex, entryIndex, units, entryUuid);
    }

    public static void encode(TradePacket p, FriendlyByteBuf buf) {
        TradeRequest request = p.request();
        buf.writeUtf(request.shopId());
        buf.writeInt(request.tabIndex());
        buf.writeInt(request.entryIndex());
        buf.writeInt(request.units());
        buf.writeUtf(request.entryUuid());
        buf.writeLong(p.marketToken);
        buf.writeLong(p.clickNonce);
    }

    public static TradePacket decode(FriendlyByteBuf buf) {
        return new TradePacket(new TradeRequest(
                buf.readUtf(), buf.readInt(), buf.readInt(), buf.readInt(), buf.readUtf()),buf.readLong(),buf.readLong());
    }

    public void handle(IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) return;
            if (shopId.isEmpty() && tabIndex == -2 && (entryIndex == -2 || entryIndex == -3)) {
                TradeService.confirmShopClose(player, clickNonce, entryIndex == -2);
                return;
            }
            TradeRequest request = request();
            var shop = ShopManager.get(request.shopId());
            if (shop == null) {
                player.sendSystemMessage(com.qshop.notice.QShopNotices.mark(Component.translatable("qshop.msg.shop_missing", request.shopId())));
                return;
            }
            // Do not call entriesOf for an invalid tab: older callers use
            // its fallback-to-first-tab behavior. A stale click must fail.
            boolean valid = request.hasTab(shop.tabs.size());
            if (valid) {
                var entries = shop.tabs.get(request.tabIndex()).entries;
                valid = request.hasEntryIndex(entries.size())
                        && request.matchesEntry(entries.get(request.entryIndex()).uuid);
            }
            if (!valid) {
                player.sendSystemMessage(com.qshop.notice.QShopNotices.mark(Component.translatable("qshop.msg.trade_entry_changed")));
                ShopManager.openShop(player, shop, true);
                return;
            }
            var entry = shop.tabs.get(request.tabIndex()).entries.get(request.entryIndex());
            if (com.qshop.market.LinkedMarketWorld.isLinked(entry)) {
                if (!com.qshop.market.LinkedMarketWorld.acceptClientIntent(player.level().getServer(),player,clickNonce)) return;
                TradeService.trade(player,shop.id,request.tabIndex(),request.entryIndex(),request.units(),marketToken);
            } else {
                TradeService.trade(player,shop.id,request.tabIndex(),request.entryIndex(),request.units());
            }
        });
    }
    @Override
    public CustomPacketPayload.Type<TradePacket> type() {
        return TYPE;
    }

}
