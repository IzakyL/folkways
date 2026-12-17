package io.github.izakyl.folkways.core.combat.api;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Server-side landing hook for the optional Hostile Camps module. */
public final class CampSites {
    private static Provider provider;

    private CampSites() {
    }

    public interface Provider {
        void landed(ServerLevel level, BlockPos pos);
    }

    public static void register(Provider camps) {
        provider = camps;
    }

    public static void landed(ServerLevel level, BlockPos pos) {
        if (provider != null) {
            provider.landed(level, pos);
        }
    }
}
