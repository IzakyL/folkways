package io.github.izakyl.folkways.vanilla.person.living;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

// A new mood event gives nearby players a brief, readable face over the resident's head.
final class MoodSparks {
    private static final double RANGE_SQR = 32.0D * 32.0D;

    private MoodSparks() {
    }

    static void show(ServerLevel level, LivingEntity resident, boolean better) {
        double y = resident.getY() + resident.getBbHeight() + 0.4D;
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(resident) <= RANGE_SQR) {
                level.sendParticles(player, (better ? MoodParticles.HAPPY : MoodParticles.SAD).get(), false,
                    resident.getX(), y, resident.getZ(), 2, 0.20D, 0.08D, 0.20D, 0);
                level.sendParticles(player, (better ? MoodParticles.PLUS : MoodParticles.MINUS).get(), false,
                    resident.getX(), y + 0.10D, resident.getZ(), 3, 0.24D, 0.12D, 0.24D, 0);
            }
        }
    }
}
