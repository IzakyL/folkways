package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.vanilla.person.ForgeImmigration;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;

final class LivingPlatform {
    private LivingPlatform() {
    }

    static String writeSign(ServerLevel level, Component line) {
        return Component.Serializer.toJson(line);
    }

    static Component readSign(ServerLevel level, String json) {
        return Component.Serializer.fromJson(json);
    }

    static void finalizePetSpawn(ServerLevel level, Mob pet, BlockPos at) {
        pet.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.EVENT, null, null);
    }

    static boolean busyWithImmigration(ServerLevel level, Colony colony, ResidentEntity resident) {
        return ForgeImmigration.busy(level, colony, resident);
    }
}
