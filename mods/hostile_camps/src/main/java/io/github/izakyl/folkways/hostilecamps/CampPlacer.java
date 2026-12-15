package io.github.izakyl.folkways.hostilecamps;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

public final class CampPlacer {
    private CampPlacer() {
    }

    /** Bounds cover the placed module; positions are absolute and loot tables remain unopened. */
    public record Placed(BoundingBox boundingBox, List<BlockPos> spawners, List<BlockPos> lootContainers) {
        public Placed {
            spawners = List.copyOf(spawners);
            lootContainers = List.copyOf(lootContainers);
        }
    }

    /** Place immediately after finding a site, while its terrain and claims are unchanged. */
    public static Placed place(ServerLevel level, CampModule module, CampSites.Site site) {
        return place(level, module, site, new CampDefinitions.Definition(module.pattern(), 0, 0, List.of()));
    }

    static Placed place(ServerLevel level, CampModule module, CampSites.Site site,
            CampDefinitions.Definition definition) {
        return place(level, module, site, definition, new HashMap<>());
    }

    static Placed place(ServerLevel level, CampModule module, CampSites.Site site,
            CampDefinitions.Definition definition, Map<BlockPos, CampsData.Cell> blocks) {
        var drawing = module.at(level, site);
        // Record only drawn cells, including footings, before clearing vegetation and inlaid floors.
        for (var cell : drawing.draft().cells()) {
            if (cell.state().isAir()) {
                continue;
            }
            BlockPos pos = CampModule.transform(drawing.corner().offset(cell.offset()), site);
            var before = level.getBlockState(pos);
            var terrain = CampSites.vegetation(before) ? Blocks.AIR.defaultBlockState() : before;
            blocks.put(pos, new CampsData.Cell(cell.state().getBlock(), terrain));
        }
        BoundingBox box = site.boundingBox();
        for (BlockPos pos : BlockPos.betweenClosed(box.minX(), site.floorY(), box.minZ(),
            box.maxX(), box.maxY(), box.maxZ())) {
            if (!module.shallowWater() || !level.getBlockState(pos).is(Blocks.WATER)) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        // A tree taller than the box is cut down whole instead of left hanging over the camp.
        for (int x = box.minX(); x <= box.maxX(); x++) {
            for (int z = box.minZ(); z <= box.maxZ(); z++) {
                BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, box.maxY() + 1, z);
                for (int up = 0; up < CampSites.MAX_CANOPY && pos.getY() < level.getMaxBuildHeight()
                    && CampSites.vegetation(level.getBlockState(pos)); up++) {
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    pos.move(0, 1, 0);
                }
            }
        }
        for (var cell : drawing.draft().cells()) {
            BlockPos pos = CampModule.transform(drawing.corner().offset(cell.offset()), site);
            level.setBlock(pos, cell.state().mirror(site.mirror()).rotate(site.rotation()), Block.UPDATE_CLIENTS);
        }
        BoundingBox placed = module.bounds(site.origin(), site.rotation(), site.mirror());
        List<BlockPos> spawners = new ArrayList<>();
        List<BlockPos> containers = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(placed.minX(), placed.minY(), placed.minZ(),
            placed.maxX(), placed.maxY(), placed.maxZ())) {
            var entity = level.getBlockEntity(pos);
            if (entity instanceof SpawnerBlockEntity spawner) {
                spawner.setEntityId(definition.mobs().get(level.getRandom().nextInt(definition.mobs().size())),
                    level.getRandom());
                spawners.add(pos.immutable());
            }
            if (entity instanceof RandomizableContainerBlockEntity container) {
                container.setLootTable(ResourceKey.create(Registries.LOOT_TABLE,
                    definition.loot()), level.getRandom().nextLong());
                containers.add(pos.immutable());
            }
        }
        return new Placed(placed, spawners, containers);
    }
}
