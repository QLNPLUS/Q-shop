package com.qshop.shop;

import net.minecraft.server.MinecraftServer;

import java.util.List;
import java.util.UUID;

/** Fabric 1.21.1 reads the same live FTB team authority for an online or an offline owner. */
public final class FabricQuestAccess {
    private FabricQuestAccess() {}

    public static boolean completed(MinecraftServer server, UUID playerId, String quest) {
        return quest != null && !quest.isBlank()
                && OfflineFtbQuestAccess.allCompleted(server, playerId, List.of(quest));
    }
}
