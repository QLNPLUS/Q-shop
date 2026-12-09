import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;

/**
 * Standalone, read-only payload check. Run against one exact tag's compiled
 * com.qshop.data classes (plus the V2 engine for 2.2.0) and its mapped Minecraft
 * classpath: java -cp <classpath> LegacyPayloadChecks.java <fixture-dir> <legacy|v2>
 * This calls the tag's real NBT parser and QShopSavedData.load/save callbacks.
 * It does not run a server or test the physical SavedData envelope.
 */
class LegacyPayloadChecks {
    private static final String OAK = "fixture_legacy|00000000-0000-4000-8000-000000000202";
    private static final String DIAMOND = "fixture_legacy|00000000-0000-4000-8000-000000000201";
    private static final String PENDING = "15:fixture_pending00000000-0000-4000-8000-000000000204";
    private static final Class<?> DATA = lookup("com.qshop.data.QShopSavedData");
    private static final Class<?>[] KEY = { String.class };
    private static final Class<?>[] KEY_PERIOD = { String.class, String.class };

    public static void main(String[] args) throws Exception {
        if (args.length != 2 || (!args[1].equals("legacy") && !args[1].equals("v2"))) {
            throw new IllegalArgumentException("Usage: LegacyPayloadChecks.java <fixture-dir> <legacy|v2>");
        }
        Path dir = Path.of(args[0]);
        boolean v2 = args[1].equals("v2");
        CompoundTag legacy = parse(dir.resolve("legacy-world-v2.1.0.snbt"));
        Object data = load(legacy);
        CompoundTag rewritten = save(data);
        for (String section : List.of("global", "dynamic_volumes", "market_prices")) {
            equal(rewritten.get(section), legacy.get(section), section + " retains typed values");
        }
        Object counts = field(data, "globalCounts");
        Object volumes = field(data, "dynamicVolumes");
        Object market = call(field(data, "marketPrices"), "get", KEY, OAK);
        equal(call(counts, "getCount", KEY_PERIOD, OAK, "d-107"), 7, "same-day global count");
        equal(call(volumes, "getVolume", KEY_PERIOD, DIAMOND, "all"), 3000000123L, "64-bit volume");
        equal(field(market, "currentMultiplier"), 1.125d, "market multiplier");
        equal(field(market, "lastBucket"), 107L, "market bucket");
        equal(field(market, "resetEpoch"), 2L, "market epoch");
        equal(field(market, "history"), List.of(1.0d, 1.0625d, 1.125d), "market history");
        equal(call(counts, "getCount", KEY_PERIOD, OAK, "d-108"), 0, "global count starts fresh next day");
        equal(call(volumes, "getVolume", KEY_PERIOD, DIAMOND, "all"), 3000000123L, "NEVER volume retained next day");
        if (v2) {
            equal(rewritten.get("entry_markets_v2"), new CompoundTag(), "legacy input does not create V2 state");
            checkPending(parse(dir.resolve("entry-market-v2.2.0.snbt")));
        } else {
            equal(rewritten.get("entry_markets_v2"), null, "old save writes no V2 state");
        }
        System.out.println("LegacyPayloadChecks PASS (" + args[1] + "): typed SNBT load/save"
                + (v2 ? ", and pending V2 bucket replay" : ""));
    }

    private static void checkPending(CompoundTag fixture) throws Exception {
        Object data = load(fixture);
        CompoundTag stored = save(data);
        equal(stored.get("entry_markets_v2"), fixture.get("entry_markets_v2"), "V2 pending typed roundtrip");
        Object m = call(field(load(stored), "entryMarkets"), "get", KEY, PENDING);
        Object state = field(m, "state");
        equal(field(m, "signature"), "ee8a2ec1-b7d5-32c2-af32-85f5c88a54e4", "V2 rule signature");
        equal(field(state, "bucket"), 107L, "saved bucket");
        equal(field(state, "periodUnits"), 3L, "saved period units");
        equal(field(state, "idlePeriods"), 0, "saved idle periods");
        double[] queue = (double[]) field(state, "pending");
        equal(queue.length, 64, "pending horizon");
        near(queue[0], 0.023088312340838516d, "pending head");
        Class<?> engine = lookup("com.qshop.api.RandomMarketEngine");
        Class<?> config = lookup("com.qshop.api.RandomMarketEngine$Params");
        Object params = config.getMethod("defaults").invoke(null);
        var advance = engine.getMethod("advanceOne", state.getClass(), long.class, double.class,
                int.class, config, double.class, double.class);
        var quote = engine.getMethod("quote", state.getClass(), double.class, double.class);
        equal(advance.invoke(null, state, 107L, 1.25d, 1, params, .5d, 2d), false, "same-bucket replay");
        near((Double) quote.invoke(null, state, .5d, 2d), 1.289078945690609d, "same-bucket V2 quote");
        equal(advance.invoke(null, state, 108L, 1.25d, 1, params, .5d, 2d), true, "following bucket advances");
        near((Double) quote.invoke(null, state, .5d, 2d), 1.3223538982164642d, "following bucket V2 quote");
        equal(field(state, "periodUnits"), 0L, "period units consumed");
        near(queue[0], 0.015392208227225674d, "next pending head");
        near(queue[1], 0.007696104113612837d, "pending tail");
        near(Arrays.stream(queue, 2, queue.length).map(Math::abs).sum(), 0d, "no extra pending impulses");
    }

    private static CompoundTag parse(Path path) throws Exception {
        String text = Files.readString(path);
        try {
            return (CompoundTag) TagParser.class.getMethod("parseTag", String.class).invoke(null, text);
        } catch (NoSuchMethodException newer) {
            return (CompoundTag) TagParser.class.getMethod("parseCompoundFully", String.class).invoke(null, text);
        }
    }

    private static Object load(CompoundTag tag) throws Exception {
        return DATA.getMethod("load", CompoundTag.class).invoke(null, tag);
    }

    private static CompoundTag save(Object data) throws Exception {
        try {
            return (CompoundTag) DATA.getMethod("save", CompoundTag.class).invoke(data, new CompoundTag());
        } catch (NoSuchMethodException newer) {
            return (CompoundTag) DATA.getMethod("save", CompoundTag.class,
                    lookup("net.minecraft.core.HolderLookup$Provider")).invoke(data, new CompoundTag(), null);
        }
    }

    private static Class<?> lookup(String name) {
        try { return Class.forName(name); }
        catch (ClassNotFoundException problem) { throw new AssertionError(problem); }
    }

    private static Object field(Object receiver, String field) throws ReflectiveOperationException {
        return receiver.getClass().getField(field).get(receiver);
    }

    private static Object call(Object receiver, String method, Class<?>[] types, Object... args)
            throws ReflectiveOperationException {
        return receiver.getClass().getMethod(method, types).invoke(receiver, args);
    }

    private static void equal(Object actual, Object expected, String label) {
        if (!java.util.Objects.equals(actual, expected))
            throw new AssertionError(label + ": " + actual + " instead of " + expected);
    }

    private static void near(double actual, double expected, String label) {
        if (!(Math.abs(actual - expected) <= 1e-12)) throw new AssertionError(label + ": " + actual + " instead of " + expected);
    }
}
