package io.github.izakyl.folkways.core.combat.api;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Server-side landing and loot hooks for the optional Hostile Camps module. */
public final class CampSites {
    private static Provider provider;

    private CampSites() {
    }

    public interface Provider {
        void landed(ServerLevel level, BlockPos pos);

        List<BlockPos> chests(ServerLevel level, BlockPos pos);
    }

    public static void register(Provider camps) {
        provider = camps;
    }

    public static void landed(ServerLevel level, BlockPos pos) {
        if (provider != null) {
            provider.landed(level, pos);
        }
    }

    /** Loaded loot containers of the nearest camp within 48 blocks. */
    public static List<BlockPos> chests(ServerLevel level, BlockPos pos) {
        return provider == null ? List.of() : provider.chests(level, pos);
    }
}
