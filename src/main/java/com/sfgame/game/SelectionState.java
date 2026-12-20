package com.sfgame.game;

import com.sfgame.data.ArenaPosition;
import com.sfgame.data.SFGameSavedData;
import net.minecraft.server.MinecraftServer;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Per-player temporary block selection shared by the pos1/pos2 commands and
 * the wooden hoe selection tool.
 *
 * <p>Region modes with point selections (domination/breakthrough) read their
 * own selection pair; every other mode falls back to the CTF pair.  The legacy
 * commands updated both pairs at once, so the same behaviour is preserved:
 * switching modes keeps a separate, mode-appropriate selection per player.</p>
 */
public final class SelectionState {
    private static final Map<UUID, ArenaPosition> POINT_POS_1 = new HashMap<>();
    private static final Map<UUID, ArenaPosition> POINT_POS_2 = new HashMap<>();
    private static final Map<UUID, ArenaPosition> CTF_POS_1 = new HashMap<>();
    private static final Map<UUID, ArenaPosition> CTF_POS_2 = new HashMap<>();

    private SelectionState() {
    }

    public static boolean usesPointSelection(String modeId) {
        return GameModeRegistry.DOMINATION.equals(modeId)
                || GameModeRegistry.BREAKTHROUGH.equals(modeId);
    }

    public static void set(MinecraftServer server, UUID playerId, ArenaPosition position, boolean first) {
        (first ? CTF_POS_1 : CTF_POS_2).put(playerId, position);
        if (usesPointSelection(SFGameSavedData.get(server).selectedMode())) {
            (first ? POINT_POS_1 : POINT_POS_2).put(playerId, position);
        }
    }

    @Nullable
    public static ArenaPosition get(MinecraftServer server, UUID playerId, boolean first) {
        if (server == null) return null;
        String mode = SFGameSavedData.get(server).selectedMode();
        return usesPointSelection(mode)
                ? (first ? POINT_POS_1 : POINT_POS_2).get(playerId)
                : (first ? CTF_POS_1 : CTF_POS_2).get(playerId);
    }
}
