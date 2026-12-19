package com.qshop.net;

import io.netty.buffer.Unpooled;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Native Fabric packet bodies and channel registration descriptors; not a live client substitute. */
public final class FabricProtocolFixtures {
    private static int checks;

    private FabricProtocolFixtures() {}

    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Expected historical Forge 1.20.1 body fixture path");
        // The six Mojmap-1.20.1 bodies are comparable; Fabric has its own transport envelope.
        Protocol6Fixtures.main(new String[]{"forge-1.20.1", args[0]});
        checkProtocol();
        checkDescriptors();
        checkTaggedEdit();
        checkCloseHandshake();
        checkWallet();
        checkWalletReadiness();
        System.out.println("QSHOP_FABRIC_PROTOCOL PASS target=fabric-1.20.1 checks=" + checks);
    }

    private static void checkProtocol() {
        check(QShopNetwork.LOGIN_CHANNEL.toString().equals("qshop:fabric_protocol"), "stable login channel");
        var version = QShopNetwork.protocolPayload();
        try {
            check(version.readableBytes() == Integer.BYTES && version.getInt(version.readerIndex()) == 8, "login v8");
            int before = version.readerIndex();
            check(QShopNetwork.isCompatibleProtocol(version) && version.readerIndex() == before, "valid login without consuming query");
        } finally {
            version.release();
        }

        var invalid = new FriendlyByteBuf(Unpooled.buffer());
        try {
            invalid.writeInt(6);
            check(!QShopNetwork.isCompatibleProtocol(invalid), "wrong login version");
            invalid.clear();
            invalid.writeByte(8);
            check(!QShopNetwork.isCompatibleProtocol(invalid), "incomplete login version");
            invalid.clear();
            invalid.writeInt(7);
            check(!QShopNetwork.isCompatibleProtocol(invalid), "previous v7 rejected");
            invalid.clear();
            invalid.writeInt(8);
            invalid.writeByte(0);
            check(!QShopNetwork.isCompatibleProtocol(invalid), "overlong login version");
        } finally {
            invalid.release();
        }
    }

    private static void checkDescriptors() throws Exception {
        Map<Integer, Class<?>> expected = Map.ofEntries(
                Map.entry(0, OpenShopPacket.class), Map.entry(1, TradePacket.class), Map.entry(2, EditShopPacket.class),
                Map.entry(3, SyncWalletPacket.class), Map.entry(4, TradeSuccessPacket.class), Map.entry(5, AddEntryPacket.class),
                Map.entry(6, RemoveEntryPacket.class), Map.entry(7, ReorderEntryPacket.class), Map.entry(8, CopyEntryPacket.class),
                Map.entry(9, SwapEntryPacket.class), Map.entry(10, AddTabPacket.class), Map.entry(11, EditTabPacket.class),
                Map.entry(12, RemoveTabPacket.class), Map.entry(13, MoveTabPacket.class), Map.entry(14, EditShopInfoPacket.class),
                Map.entry(15, ResetDynamicVolumePacket.class), Map.entry(16, LinkedMarketViewClosedPacket.class));
        var oldClientSlots = Set.of(0, 3, 4);
        var observed = new HashSet<Integer>();
        var fromServer = QShopNetwork.clientboundPayloads();
        var fromClient = QShopNetwork.serverboundPayloads();
        check(fromServer.size() == 3 && fromClient.size() == 14, "exact supported client/server counts");
        for (var descriptors : List.of(fromServer, fromClient)) {
            for (var descriptor : descriptors) {
                int id = Integer.parseInt(descriptor.id().getPath().split("/")[2]);
                check(descriptor.id().toString().equals("qshop:fabric/v8/" + id) && observed.add(id), "stable unique channel " + id);
                check(descriptor.type() == expected.get(id) && oldClientSlots.contains(id) == (descriptors == fromServer),
                        "packet type and direction " + id);
                Object packet = id == 16 ? new LinkedMarketViewClosedPacket("fixture") : descriptor.type().getConstructor().newInstance();
                assertRoundTrip(descriptor, packet);
                if (descriptors == fromClient) {
                    check(QShopNetwork.serverboundPayload(packet) == descriptor, "client route " + id);
                }
            }
        }
        check(observed.equals(expected.keySet()), "all expected slots registered");
    }

    private static void assertRoundTrip(QShopNetwork.Payload<?> descriptor, Object packet) {
        var original = descriptor.encode(packet);
        var bytes = Protocol6Fixtures.bytes(original);
        try {
            var again = descriptor.encode(descriptor.decode(original));
            try {
                check(java.util.Arrays.equals(bytes, Protocol6Fixtures.bytes(again)), "default round-trip " + descriptor.id());
            } finally {
                again.release();
            }
        } finally {
            original.release();
        }
    }

    private static void checkCloseHandshake() {
        var b = new FriendlyByteBuf(Unpooled.buffer());
        try {
            TradeSuccessPacket.encode(new TradeSuccessPacket("example", 42L), b);
            var p = TradeSuccessPacket.decode(b);
            check(p.closeToken == 42L && p.shopToClose.equals("example") && !b.isReadable(), "close request round-trip");
            b.clear();
            TradeSuccessPacket.encode(new TradeSuccessPacket(), b);
            check(!b.isReadable() && TradeSuccessPacket.decode(b).closeToken == 0L, "legacy success remains empty");
            b.clear();
            var on = new EditShopPacket().withCloseBeforeCommands(true);
            EditShopPacket.encode(on, b);
            check(EditShopPacket.decode(b).closeBeforeCommands && !b.isReadable(), "checked toggle edit round-trip");
            b.clear();
            EditShopPacket.encode(new EditShopPacket(), b);
            check(!EditShopPacket.decode(b).closeBeforeCommands && !b.isReadable(), "default toggle edit round-trip");
        } finally { b.release(); }
    }
    private static void checkTaggedEdit() {
        var edit = new EditShopPacket();
        var stack = new ItemStack(Items.ENCHANTED_BOOK, 4);
        var inner = new CompoundTag();
        inner.putString("label", "registered Mojmap item");
        stack.getOrCreateTag().put("fixture", inner);
        edit.payItems.add(stack);
        var codec = QShopNetwork.serverboundPayload(edit);
        var bytes = codec.encode(edit);
        try {
            var decoded = (EditShopPacket) codec.decode(bytes);
            var offer = decoded.payItems.get(0);
            check(offer.is(Items.ENCHANTED_BOOK) && offer.getCount() == 4 && inner.equals(offer.getTag().getCompound("fixture")),
                    "vanilla item registry/count/typed NBT");
        } finally {
            bytes.release();
        }
    }

    private static void checkWallet() {
        var balances = Map.of("coins", 1_100d, "tokens", 13.25d);
        var buf = QShopNetwork.SYNC_WALLET.encode(new SyncWalletPacket(balances));
        try {
            check(QShopNetwork.SYNC_WALLET.decode(buf).balances.equals(balances), "wallet preserves exact synchronized amounts");
        } finally {
            buf.release();
        }
        var receipt = QShopNetwork.TRADE_SUCCESS.encode(new TradeSuccessPacket());
        try {
            check(!receipt.isReadable(), "trade receipt keeps empty body");
            receipt.writeByte(0);
            boolean refused = false;
            try {
                QShopNetwork.TRADE_SUCCESS.decode(receipt);
            } catch (IllegalArgumentException expected) {
                refused = true;
            }
            check(refused, "codec refuses extra bytes before dispatch");
        } finally {
            receipt.release();
        }
    }

    private static void checkWalletReadiness() {
        record Profile(String name) {}
        var readiness = new WalletSyncReadiness<Profile>();
        var first = new Profile("same-player");
        var reconnected = new Profile("same-player");
        check(!readiness.advertised(first), "ignore native constructor-time channel registration");
        check(!readiness.joined(first, false), "JOIN without wallet channel waits");
        check(!readiness.advertised(reconnected), "same profile with new connection must reach JOIN");
        check(readiness.advertised(first), "late wallet channel claims initial sync");
        check(!readiness.advertised(first), "duplicate channel advertisement cannot resend initial wallet");
        check(!readiness.joined(first, true), "duplicate JOIN cannot resend initial wallet");
        check(readiness.joined(reconnected, true), "JOIN handles a channel advertised during construction");
        readiness.disconnected(first);
        check(!readiness.advertised(first), "drop advertisement for disconnected connection");
        readiness.stopped();
        check(!readiness.advertised(reconnected), "no post-stop registration before JOIN");
        check(readiness.joined(reconnected, true), "new lifecycle does not inherit prior claim");
    }
    private static void check(boolean passed, String label) {
        if (!passed) throw new AssertionError(label);
        checks++;
    }
}
