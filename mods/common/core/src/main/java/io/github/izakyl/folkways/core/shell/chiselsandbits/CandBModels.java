package io.github.izakyl.folkways.core.shell.chiselsandbits;

import io.github.izakyl.folkways.core.front.api.StructureModels;
import mod.chiselsandbits.block.ChiseledBlock;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;

final class CandBModels {
    private CandBModels() {
    }

    static void setup() {
        BuiltInRegistries.BLOCK.forEach(CandBModels::register);
    }

    static void register(Block block) {
        if (!(block instanceof ChiseledBlock)) {
            return;
        }
        StructureModels.register(block, (view, ghost) -> {
            var decoded = CandBStructureCodec.validated(ghost.payload().tag());
            return CandBModel.build(view, ghost.pos(), decoded);
        });
    }
}
