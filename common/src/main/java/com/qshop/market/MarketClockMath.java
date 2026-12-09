package com.qshop.market;

import com.qshop.shop.DynamicPricing.RandomInterval;

import java.util.function.IntSupplier;
import java.util.function.LongSupplier;

/** Market bucket arithmetic; the platform supplies the same clock used by its client. */
public final class MarketClockMath {
    private MarketClockMath() {}

    public static long gameDay(long worldTicks, long resetTicks) {
        return Math.floorDiv(worldTicks - resetTicks, 24_000L);
    }

    /**
     * Only consult the selected time source. Real intervals use epoch milliseconds and signed
     * integer division; Minecraft intervals use day time, the configured offset, and floor division.
     */
    public static long randomBucket(RandomInterval interval, LongSupplier worldTicks,
                                    IntSupplier resetTicks, LongSupplier epochMillis) {
        RandomInterval selected = interval == null ? RandomInterval.MINECRAFT_DAY : interval;
        return switch (selected) {
            case MINECRAFT_HOUR -> Math.floorDiv(worldTicks.getAsLong() - resetTicks.getAsInt(), 1_000L);
            case MINECRAFT_DAY -> gameDay(worldTicks.getAsLong(), resetTicks.getAsInt());
            case REAL_10M -> epochMillis.getAsLong() / 600_000L;
            case REAL_30M -> epochMillis.getAsLong() / 1_800_000L;
            case REAL_1H -> epochMillis.getAsLong() / 3_600_000L;
            case REAL_6H -> epochMillis.getAsLong() / 21_600_000L;
            case REAL_24H -> epochMillis.getAsLong() / 86_400_000L;
        };
    }
}
