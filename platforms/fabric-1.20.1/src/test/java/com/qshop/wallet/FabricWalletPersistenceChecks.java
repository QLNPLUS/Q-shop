package com.qshop.wallet;

import com.qshop.api.CurrencyChangedEvent;
import com.qshop.config.QShopCommonConfig;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.UUID;

/** Standalone native Minecraft NBT checks, no game, players or on-disk worlds required. */
public final class FabricWalletPersistenceChecks {
    private static final UUID ONE = UUID.fromString("00000000-0000-4000-8000-000000000301");
    private static final UUID TWO = UUID.fromString("00000000-0000-4000-8000-000000000302");
    private static final String ENTRY = "test-shop|00000000-0000-4000-8000-000000000303";
    private static int checks;

    public static void main(String[] args) throws Exception {
        check(!QShopCommonConfig.loseCurrencyOnDeath(), "fresh config defaults to no death loss");
        WalletSavedData data = new WalletSavedData();
        check(data.find(ONE) == null, "an unknown offline read has no account");
        check(!data.isDirty(), "empty ledger is initially clean");
        WalletImpl wallet = data.getOrCreate(ONE);
        check(wallet == data.getOrCreate(ONE), "the same UUID reuses the account across live player objects");
        check(wallet != data.getOrCreate(TWO), "two UUIDs have isolated accounts");
        check(wallet != new WalletSavedData().getOrCreate(ONE), "the ledger is isolated by world");
        check(!data.isDirty(), "creation of an empty account is not persisted");
        check(accounts(data).isEmpty(), "empty wallet does not enlarge the file");
        check(!wallet.take("coins", 1), "insufficient funds are rejected");
        check(!data.isDirty(), "a refused debit does not mark dirty");

        wallet.add("coins", 120);
        check(data.isDirty(), "a direct balance write marks native SavedData dirty");
        check(wallet.take("coins", 20), "an exact debit succeeds");
        check(wallet.getBalance("coins") == 100D, "effective currency balance");
        check(data.find(TWO).getBalance("coins") == 0D, "another UUID does not borrow the balance");
        data.setDirty(false);
        wallet.setBalance("coins", 100);
        check(!data.isDirty(), "an unchanged value does not dirty the ledger");
        wallet.copyFrom(wallet);
        check(wallet.getBalance("coins") == 100D, "self-copy cannot clear the canonical wallet");
        check(!data.isDirty(), "self-copy is not a mutation");

        wallet.addLimitCount(ENTRY, 7, "d-107");
        wallet.addDynamicVolume(ENTRY, 3_000_000_123L, "d-107");
        check(data.isDirty(), "personal counter writes mark SavedData dirty");
        CompoundTag input = data.save(new CompoundTag());
        CompoundTag record = input.getCompound("wallets").getCompound(ONE.toString());
        check(record.getCompound("currencies").contains("coins", Tag.TAG_DOUBLE), "native double balance");
        check(record.getCompound("limits").getCompound(ENTRY).contains("count", Tag.TAG_INT), "native int limit");
        check(record.getCompound("dynamic_volumes").getCompound(ENTRY).contains("volume", Tag.TAG_LONG),
                "native long traded volume");
        check(!input.getCompound("wallets").contains(TWO.toString()), "second default account not serialized");

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        NbtIo.writeCompressed(input, bytes);
        CompoundTag read = NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray()));
        WalletSavedData restarted = WalletSavedData.load(read);
        check(!restarted.isDirty(), "loading records does not mark dirty");
        check(input.equals(restarted.save(new CompoundTag())), "native compressed roundtrip keeps all typed records");
        WalletImpl restored = restarted.find(ONE);
        check(restored == restarted.getOrCreate(ONE), "offline lookup and join resolve the same loaded record");
        check(restored.getBalance("coins") == 100D, "balance survives restart");
        check(restored.getLimitCount(ENTRY, "d-107") == 7, "limit survives restart");
        check(restored.getDynamicVolume(ENTRY, "d-107") == 3_000_000_123L, "64-bit volume survives restart");
        check(!restarted.isDirty(), "a same-period read is clean");
        check(restored.getLimitCount(ENTRY, "d-108") == 0, "limit rolls over");
        check(restarted.isDirty(), "lazy limit rollover is saved");
        restarted.setDirty(false);
        check(restored.getDynamicVolume(ENTRY, "d-108") == 0, "volume rolls over");
        check(restarted.isDirty(), "lazy volume rollover is saved");

        WalletSavedData rolled = WalletSavedData.load(restarted.save(new CompoundTag()));
        check(rolled.find(ONE).getLimitCount(ENTRY, "d-107") == 0, "rewind cannot restore a rolled-over limit");
        check(rolled.find(ONE).getDynamicVolume(ENTRY, "d-107") == 0, "rewind cannot restore stale volume");
        rolled.setDirty(false);
        rolled.find(ONE).clearLimitCount(ENTRY);
        check(rolled.isDirty(), "clear limit writes through");
        rolled.setDirty(false);
        rolled.find(ONE).clearDynamicVolumesWithPrefix("test-shop|");
        check(rolled.isDirty(), "clear volume prefix writes through");
        rolled.setDirty(false);
        rolled.find(ONE).clearDynamicVolume("missing");
        check(!rolled.isDirty(), "clear of a missing counter stays clean");
        rolled.find(ONE).setBalance("coins", 0);
        check(accounts(rolled).isEmpty(), "zero balance plus no counters is not persisted");

        CompoundTag unrelated = new CompoundTag();
        unrelated.put("ForgeCaps", input.getCompound("wallets"));
        check(WalletSavedData.load(unrelated).find(ONE) == null, "no import of another loader's playerdata");
        record.getCompound("currencies").putDouble("fraction_fixture", .125);
        record.getCompound("currencies").putDouble("corrupt", Double.NaN);
        input.getCompound("wallets").put("not-a-uuid", record.copy());
        WalletSavedData tolerant = WalletSavedData.load(input);
        check(tolerant.find(ONE).getBalance("fraction_fixture") == .125, "persisted precision does not depend on live scale");
        check(tolerant.find(ONE).getBalance("corrupt") == 0D, "non-finite balance rejected");
        check(accounts(tolerant).getAllKeys().size() == 1, "invalid account key is ignored");
        var observed = new java.util.concurrent.atomic.AtomicReference<CurrencyChangedEvent>();
        CurrencyChangedEvent.EVENT.register(observed::set);
        var offline = new CurrencyChangedEvent(null, ONE, "coins", 5, 8,
                new ResourceLocation("qshop", "synthetic"), null);
        CurrencyChangedEvent.EVENT.invoker().onCurrencyChanged(offline);
        check(observed.get() == offline && observed.get().getPlayer() == null, "Fabric callback supports offline changes");
        check(observed.get().getPlayerUuid().equals(ONE) && observed.get().getDelta() == 3,
                "Fabric callback preserves UUID and delta");
        System.out.println("FabricWalletPersistenceChecks: " + checks + " checks passed");
    }

    private static CompoundTag accounts(WalletSavedData data) {
        return data.save(new CompoundTag()).getCompound("wallets");
    }

    private static void check(boolean value, String label) {
        if (!value) throw new AssertionError(label);
        checks++;
    }
}
