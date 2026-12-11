package com.qshop.trade;

import com.qshop.shop.ShopEntry;
import com.qshop.shop.OfflineFtbQuestAccess;
import net.fabricmc.loader.api.FabricLoader;
import com.qshop.shop.ShopTab;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

/** Resolve live player requirements using the actual loaded providers; unknown is never eligible. */
public final class RequirementCheck {
    private RequirementCheck() {}

    public static List<String> missing(ServerPlayer player, ShopEntry entry) {
        return missing(player, entry.requiredQuests, entry.requiredStages);
    }

    public static List<String> missing(ServerPlayer player, ShopTab tab) {
        return missing(player, tab.requiredQuests, tab.requiredStages);
    }

    public static List<String> missing(ServerPlayer player, List<String> quests, List<String> stages) {
        List<String> missing = new ArrayList<>();
        if (quests != null) for (String quest : quests) {
            if (player == null || quest == null || quest.isBlank() || !OfflineFtbQuestAccess.allCompleted(
                    player.getServer(), player.getUUID(), List.of(quest))) missing.add("quest:" + label(quest));
        }
        if (stages != null) for (String stage : stages) {
            if (!hasStage(player, stage)) missing.add("stage:" + label(stage));
        }
        return missing;
    }

    private static boolean hasStage(ServerPlayer player, String id) {
        if (player == null || id == null || id.isBlank() || !FabricLoader.getInstance().isModLoaded("kubejs")) return false;
        try {
            return KjsStages.has(player, id);
        } catch (LinkageError | RuntimeException unavailable) {
            return false;
        }
    }

    // Nothing links KubeJS until the optional provider is present. Ask the actual stage
    // backend (which a modpack may replace), never a guessed NBT field/cache.
    private static final class KjsStages {
        static boolean has(ServerPlayer player, String id) {
            var stages = dev.latvian.mods.kubejs.stages.Stages.get(player);
            return stages != null && stages.has(id);
        }
    }

    private static String label(String value) {
        return value == null || value.isBlank() ? "?" : value;
    }

    public static boolean satisfied(ServerPlayer player, ShopEntry entry) {
        return missing(player, entry).isEmpty();
    }

    public static boolean satisfied(ServerPlayer player, ShopTab tab) {
        return missing(player, tab).isEmpty();
    }

    public static Component formatMissing(ServerPlayer player, ShopEntry entry) {
        return formatMissing(missing(player, entry));
    }

    public static Component formatMissing(ServerPlayer player, ShopTab tab) {
        return formatMissing(missing(player, tab));
    }

    private static Component formatMissing(List<String> missing) {
        if (missing.isEmpty()) return Component.translatable("qshop.msg.requirements_met");
        StringBuilder display = new StringBuilder();
        for (String id : missing) {
            if (!display.isEmpty()) display.append(", ");
            String key = id.startsWith("quest:") ? "qshop.msg.req_quest" : "qshop.msg.req_stage";
            display.append(Component.translatable(key).getString()).append(' ').append(id.substring(6));
        }
        return Component.translatable("qshop.msg.requirements_missing", display.toString());
    }
}
