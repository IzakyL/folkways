package io.github.izakyl.folkways.core.front.api;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Block;

/** Models built from configuration in the preview's isolated view. */
public final class StructureModels {
    private static final Map<Block, BiFunction<BlockAndTintGetter, Ghost, StructureModel>> MODELS =
        new IdentityHashMap<>();

    private StructureModels() {
    }

    public static void register(Block block, BiFunction<BlockAndTintGetter, Ghost, StructureModel> factory) {
        MODELS.put(block, factory);
    }

    public static Optional<StructureModel> of(BlockAndTintGetter view, Ghost ghost) {
        return Optional.ofNullable(MODELS.get(ghost.state().getBlock())).map(factory -> factory.apply(view, ghost));
    }
}
