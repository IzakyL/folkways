package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.base.GameBounds;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** Already confirmed drawings from other colony work, with no reusable blueprint to keep afterwards. */
public final class BuildOrders {

    private BuildOrders() {
    }

    public static boolean fileOnce(Colony colony, ServerLevel level, Blueprint blueprint, WorldPos anchor) {
        return colony.service(BuildContent.ID, BuildPresence.class)
            .map(presence -> presence.fileOnce(level, blueprint, anchor.block(level)).isPresent())
            .orElse(false);
    }

    static boolean demolish(Colony colony, ServerLevel level, Set<BlockPos> cells, UUID district) {
        if (cells.isEmpty()) {
            return true;
        }
        BlockPos origin = cells.stream().reduce(GameBounds::min).orElseThrow();
        List<BlueprintBlock> blocks = cells.stream()
            .map(at -> new BlueprintBlock(at.subtract(origin), Blocks.AIR.defaultBlockState())).toList();
        return BlueprintVolume.around(blocks.stream().map(BlueprintBlock::offset).toList()).map(volume -> {
            Blueprint blueprint = new Blueprint(UUID.randomUUID(), "District demolition", blocks, List.of(),
                List.of(), volume, level.getGameTime(), true);
            return colony.service(BuildContent.ID, BuildPresence.class)
                .map(presence -> presence.fileOnce(level, blueprint, origin, "demolition:" + district)
                    .map(order -> {
                        presence.expectDemolition(order.id(), cells.stream().collect(java.util.stream.Collectors.toMap(
                            at -> at, level::getBlockState)));
                        return true;
                    }).orElse(false))
                .orElse(false);
        }).orElse(false);
    }

    public static List<Set<BlockPos>> excavations(Colony colony, ServerLevel level) {
        return colony.service(BuildContent.ID, BuildPresence.class)
            .map(presence -> presence.excavations(level)).orElse(List.of());
    }

    /** Whether an order filed for a drawing of that name is still out, anchored inside the box. */
    public static boolean openWithin(Colony colony, ServerLevel level, String name, BoundingBox box) {
        return colony.service(BuildContent.ID, BuildPresence.class)
            .map(presence -> presence.openWithin(level, name, box)).orElse(false);
    }
}
