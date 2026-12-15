package io.github.izakyl.folkways.hostilecamps;

import io.github.izakyl.folkways.core.combat.api.CampSites;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;

final class CampResponse implements CampSites.Provider {
    @Override
    public void landed(ServerLevel level, BlockPos pos) {
        alert(level, pos, 32);
    }

    static void attacked(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof Mob mob) || !(mob.level() instanceof ServerLevel level)
                || event.getNewDamage() <= 0 || event.getSource().getEntity() == null) {
            return;
        }
        CampsData data = CampsData.of(level.getServer());
        for (var camp : data.camps.values()) {
            var definition = CampDefinitions.all().get(camp.definition);
            if (camp.dimension.equals(level.dimension()) && definition != null
                    && definition.mobs().contains(mob.getType()) && distanceSquared(camp, mob.blockPosition()) <= 144) {
                data.alert(camp);
            }
        }
    }

    static void bombarded(ExplosionEvent.Detonate event) {
        if (event.getLevel() instanceof ServerLevel level) {
            alert(level, BlockPos.containing(event.getExplosion().center()), 12);
        }
    }

    private static void alert(ServerLevel level, BlockPos pos, int radius) {
        CampsData data = CampsData.of(level.getServer());
        for (var camp : data.camps.values()) {
            if (camp.dimension.equals(level.dimension()) && distanceSquared(camp, pos) <= radius * radius) {
                data.alert(camp);
            }
        }
    }

    private static double distanceSquared(CampsData.Camp camp, BlockPos pos) {
        return camp.modules.stream().mapToDouble(module -> module.box().getCenter().distSqr(pos))
            .min().orElse(camp.core.distSqr(pos));
    }

    @Override
    public List<BlockPos> chests(ServerLevel level, BlockPos pos) {
        return CampsData.of(level.getServer()).camps.values().stream()
            .filter(camp -> camp.dimension.equals(level.dimension()) && distanceSquared(camp, pos) <= 48 * 48)
            .min(Comparator.comparingDouble(camp -> distanceSquared(camp, pos)))
            .map(camp -> camp.chests.stream().filter(camp.blocks::containsKey).filter(level::hasChunkAt)
                .filter(at -> level.getBlockEntity(at) instanceof RandomizableContainerBlockEntity).toList())
            .orElse(List.of());
    }

    static boolean reinforce(ServerLevel level, CampsData.Camp camp, CampDefinitions.Definition definition,
            RandomSource random) {
        var spawners = camp.spawners.stream().filter(camp.blocks::containsKey).filter(level::hasChunkAt)
            .filter(pos -> level.getBlockState(pos).is(Blocks.SPAWNER)).toList();
        if (spawners.isEmpty()) {
            return false;
        }
        BlockPos anchor = spawners.get(random.nextInt(spawners.size()));
        if (level.getEntitiesOfClass(Mob.class, new AABB(anchor).inflate(32),
                mob -> definition.mobs().contains(mob.getType())).size() >= 8) {
            return false;
        }
        var type = definition.mobs().get(random.nextInt(definition.mobs().size()));
        for (int i = 0; i < 16; i++) {
            BlockPos at = anchor.offset(random.nextInt(17) - 8, 0, random.nextInt(17) - 8);
            if (!level.hasChunkAt(at)) {
                continue;
            }
            BlockPos feet = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
            if (Math.abs(feet.getY() - anchor.getY()) <= 3
                    && level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP)
                    && level.noCollision(type.getSpawnAABB(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5))) {
                return type.spawn(level, feet, MobSpawnType.REINFORCEMENT) != null;
            }
        }
        return false;
    }
}
