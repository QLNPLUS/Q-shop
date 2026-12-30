package com.qshop.shop;

import net.minecraft.server.MinecraftServer;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Optional FTB Quests adapter. Authoritative team/quest objects are resolved at every
 * access, on the server thread; only the optional API's Java method metadata is cached.
 */
public final class OfflineFtbQuestAccess {
    private static final String TEAMS = "dev.ftb.mods.ftbteams.api.";
    private static final String QUESTS = "dev.ftb.mods.ftbquests.quest.";

    private OfflineFtbQuestAccess() {}

    public static boolean allCompleted(MinecraftServer server, UUID owner, List<String> questIds) {
        if (questIds.isEmpty()) return true;
        if (server == null || owner == null || !server.isSameThread()) return false;
        Api api = OptionalApi.API;
        if (api == null) return false;
        try {
            Object teams = api.teamsApi.invoke(null);
            if (teams == null || !Boolean.TRUE.equals(api.managerLoaded.invoke(teams))) return false;
            Object manager = api.manager.invoke(teams);
            if (manager == null || api.managerServer.invoke(manager) != server) return false;
            Object team = unwrap(api.effectiveTeam.invoke(manager, owner));
            if (team == null || !(api.teamId.invoke(team) instanceof UUID teamId)) return false;

            Object file = api.fileGetter == null ? api.legacyFile.get(null) : unwrap(api.fileGetter.invoke(null));
            if (file == null || api.fileServer.get(file) != server) return false;
            Object data = api.teamData.invoke(file, teamId);
            if (data == null || !teamId.equals(api.dataTeamId.invoke(data)) || api.dataFile.invoke(data) != file) {
                return false;
            }
            for (String raw : questIds) {
                Object quest = null;
                for (long candidate : ids(raw)) {
                    quest = api.quest.invoke(file, candidate);
                    if (quest != null) break; // match native QShop decimal-first then hex lookup
                }
                if (quest == null || !Boolean.TRUE.equals(api.completed.invoke(data, quest))) return false;
            }
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return false;
        }
    }

    private static Object unwrap(Object value) {
        return value instanceof Optional<?> optional ? optional.orElse(null) : value;
    }

    static Iterable<Long> ids(String raw) {
        var ids = new LinkedHashSet<Long>();
        String id = raw == null ? "" : raw.strip().replace("_", "");
        try { ids.add(Long.parseLong(id)); } catch (NumberFormatException malformed) { /* try native hex */ }
        String hex = id.startsWith("0x") || id.startsWith("0X") ? id.substring(2) : id;
        try { ids.add(Long.parseUnsignedLong(hex, 16)); } catch (NumberFormatException malformed) { /* unknown ID */ }
        return ids;
    }

    private static final class OptionalApi {
        static final Api API = load();

        static Api load() {
            try {
                Class<?> teams = Class.forName(TEAMS + "FTBTeamsAPI");
                Class<?> teamsApi = Class.forName(TEAMS + "FTBTeamsAPI$API");
                Class<?> manager = Class.forName(TEAMS + "TeamManager");
                Class<?> team = Class.forName(TEAMS + "Team");

                Class<?> file = Class.forName(QUESTS + "ServerQuestFile");
                Class<?> data = Class.forName(QUESTS + "TeamData");
                Class<?> questObject = Class.forName(QUESTS + "QuestObject");
                Method getter = null;
                Field old = null;
                try {
                    getter = file.getMethod("getInstance");
                } catch (NoSuchMethodException forgeLegacy) {
                    old = file.getField("INSTANCE");
                }
                return new Api(teams.getMethod("api"), teamsApi.getMethod("isManagerLoaded"),
                        teamsApi.getMethod("getManager"), manager.getMethod("getServer"),
                        manager.getMethod("getTeamForPlayerID", UUID.class), team.getMethod("getId"), getter, old,
                        file.getField("server"), file.getMethod("getNullableTeamData", UUID.class),
                        data.getMethod("getTeamId"), data.getMethod("getFile"), file.getMethod("getQuest", long.class),
                        data.getMethod("isCompleted", questObject));
            } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
                return null;
            }
        }
    }

    private record Api(Method teamsApi, Method managerLoaded, Method manager, Method managerServer,
                       Method effectiveTeam, Method teamId, Method fileGetter, Field legacyFile, Field fileServer,
                       Method teamData, Method dataTeamId, Method dataFile, Method quest, Method completed) {}
}
