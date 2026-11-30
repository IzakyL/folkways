package io.github.izakyl.folkways.vanilla.damagecontrol;

import io.github.izakyl.folkways.core.build.MaintenanceOrders;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.front.api.ZoneView;
import io.github.izakyl.folkways.core.work.api.SchematicPrinter;
import io.github.izakyl.folkways.core.world.api.StructureSnapshots;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.state.BlockState;

final class MaintenanceBaseline {
    private static final TagKey<Block> EXCLUDED = TagKey.create(Registries.BLOCK,
        ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "damage_control_excluded"));

    private MaintenanceBaseline() {
    }

    static boolean accepts(BlockState state) {
        // Only ordinary vanilla building blocks in the first format; machines and growing plants stay out.
        return !state.isAir() && !state.is(EXCLUDED) && !state.hasBlockEntity() && state.getFluidState().isEmpty()
            && !(state.getBlock() instanceof BushBlock)
            && BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("minecraft")
            && !FireSurvey.fire(state);
    }

    private static boolean held(Colony colony, WorldPos at) {
        return colony != null && colony.claimAt(at).filter(claim -> claim.what() instanceof Claimed.Block
            || claim.what() instanceof Claimed.Point).isPresent();
    }

    static boolean accepts(BlockState state, Colony colony, ZoneView zone, BlockPos pos) {
        // The state of a held fixture may be restored, but never its block-entity data or contents.
        return accepts(state) || !state.isAir() && state.getFluidState().isEmpty()
            && (held(colony, zone.at(pos)) || SchematicPrinter.partner(state, pos)
                .filter(zone.cells()::contains).filter(part -> held(colony, zone.at(part))).isPresent());
    }

    static StructureSnapshots.Snapshot capture(ServerLevel level, ZoneView zone, WorldPos origin,
            Colony colony, boolean includeAir) {
        Map<BlockPos, BlockState> cells = new LinkedHashMap<>();
        BlockPos anchor = origin.block(level);
        for (BlockPos pos : zone.cells()) {
            if (!level.isLoaded(pos)) {
                throw new IllegalArgumentException("snapshot includes an unloaded cell");
            }
            BlockState state = level.getBlockState(pos);
            if (includeAir && state.isAir() || accepts(state, colony, zone, pos)) {
                cells.put(pos.subtract(anchor), state);
                if (held(colony, zone.at(pos))) {
                    SchematicPrinter.partner(state, pos).filter(zone.cells()::contains)
                        .filter(level::isLoaded).filter(part -> level.getBlockState(part).is(state.getBlock()))
                        .ifPresent(part -> cells.put(part.subtract(anchor), level.getBlockState(part)));
                }
            }
        }
        return new StructureSnapshots.Snapshot(origin, cells, 0);
    }

    static StructureSnapshots.Snapshot record(ServerLevel level, ZoneView zone, Colony colony) {
        var snapshot = capture(level, zone, zone.at(zone.cells().iterator().next()), colony, false);
        return new StructureSnapshots.Snapshot(snapshot.origin(),
            MaintenanceOrders.resolve(level, snapshot.cells()), 0);
    }

    static StructureSnapshots.Snapshot record(ServerLevel level, ZoneView zone) {
        return record(level, zone, null);
    }
}
