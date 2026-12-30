package com.qshop.client.layout;

import java.util.EnumMap;

/** Geometry and independent, layered F8 anchors for the same trade grid. */
public final class EntryGridLayout {
    private static final int MAX_OFFSET = 512;

    private EntryGridLayout() {
    }

    public enum Mode {
        SCROLLING("grid"),
        FITTED("grid_no_scroll");

        private final String configKey;

        Mode(String configKey) {
            this.configKey = configKey;
        }

        public String configKey() {
            return configKey;
        }
    }

    public static Mode mode(int occupiedRows, int rowsPerPage) {
        return occupiedRows > rowsPerPage ? Mode.SCROLLING : Mode.FITTED;
    }

    public static int maxScroll(int occupiedRows, int rowsPerPage, int rowPitch, int cardHeight, int viewportHeight) {
        if (mode(occupiedRows, rowsPerPage) == Mode.FITTED) {
            return 0;
        }
        return Math.max(1, (occupiedRows - 1) * rowPitch + cardHeight - viewportHeight);
    }

    /** Centers the full-width grid, leaving every partial row aligned to its columns. */
    public static int centeredInset(int panelWidth, int columns, int columnPitch, int cardWidth) {
        return (panelWidth - ((columns - 1) * columnPitch + cardWidth)) / 2;
    }

    public record Anchor(int x, int y) {
        public Anchor {
            x = clamp(x);
            y = clamp(y);
        }
    }

    public static final class Anchors {
        private final EnumMap<Mode, Anchor> local = new EnumMap<>(Mode.class);
        private final EnumMap<Mode, Anchor> pack = new EnumMap<>(Mode.class);

        public void clear() {
            local.clear();
            pack.clear();
        }

        public void load(Mode mode, boolean localFile, Anchor anchor) {
            (localFile ? local : pack).put(mode, anchor);
        }

        public Anchor offset(Mode mode, Anchor fallback) {
            return local.getOrDefault(mode, pack.getOrDefault(mode, fallback));
        }

        public Anchor saved(Mode mode) {
            return local.get(mode);
        }

        public boolean move(Mode mode, Anchor fallback, int dx, int dy) {
            Anchor old = offset(mode, fallback);
            Anchor next = new Anchor(old.x() + dx, old.y() + dy);
            if (old.equals(next)) {
                return false;
            }
            local.put(mode, next);
            return true;
        }

        public boolean reset(Mode mode) {
            return local.remove(mode) != null;
        }
    }

    private static int clamp(int value) {
        return Math.max(-MAX_OFFSET, Math.min(MAX_OFFSET, value));
    }
}
