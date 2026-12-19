package io.github.izakyl.folkways.core.world.api;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.EntityMobGriefingEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;

final class ChangeEvents {
    private ChangeEvents() {
    }

    static void install() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ChangeEvents::explode);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ChangeEvents::broken);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ChangeEvents::placed);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ChangeEvents::grief);
    }

    private static void explode(ExplosionEvent.Detonate event) {
        if (event.getLevel() instanceof ServerLevel level && ChangeCauses.watching(level)) {
            event.getAffectedBlocks().forEach(pos -> ChangeCauses.environmental(level, pos));
        }
    }

    private static void broken(BlockEvent.BreakEvent event) {
        if (!event.isCanceled() && event.getLevel() instanceof ServerLevel level
                && !(event.getPlayer() instanceof FakePlayer)) {
            ChangeCauses.broken(level, event.getPos());
        }
    }

    private static void placed(BlockEvent.EntityPlaceEvent event) {
        if (!event.isCanceled() && event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof Player
                && !(event.getEntity() instanceof FakePlayer) && ChangeCauses.watching(level)) {
            if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
                multi.getReplacedBlockSnapshots().forEach(snapshot -> placement(level, snapshot, event));
            } else {
                placement(level, event.getBlockSnapshot(), event);
            }
        }
    }

    private static void placement(ServerLevel level, BlockSnapshot snapshot, BlockEvent.EntityPlaceEvent event) {
        if (ChangeCauses.interested(level, snapshot.getPos()) && snapshot.getState() != snapshot.getCurrentState()) {
            ChangeCauses.placement(level, snapshot.getPos(), event::isCanceled);
        }
    }

    private static void grief(EntityMobGriefingEvent event) {
        if (event.canGrief() && event.getEntity() instanceof Monster monster
                && monster.level() instanceof ServerLevel level) {
            ChangeCauses.grief(level, monster.blockPosition());
        }
    }
}
