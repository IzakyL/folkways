import blockwright.minecraft.core.Args;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.blockwright.api.Context;
import io.github.izakyl.folkways.core.build.Building;
import io.github.izakyl.folkways.core.build.Buildings;
import io.github.izakyl.folkways.core.build.Marks;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;

/** A finished platform carrying a launch tube. Return the position of its labelled lower half. */
public final class Task {
    public static Object run(Context ctx) {
        var args = Args.of(ctx);
        var level = ctx.server().overworld();
        var base = new BlockPos((int) args.integer("x"), (int) args.integer("y"), (int) args.integer("z"));
        Map<BlockPos, String> blocks = new LinkedHashMap<>();
        for (int x = 0; x <= 4; x++) {
            for (int z = 0; z <= 6; z++) {
                blocks.put(new BlockPos(x, -1, z), "minecraft:spruce_planks");
            }
        }

        BlockPos launcher = new BlockPos(1, -1, 3);
        blocks.put(launcher, "folkways_vanilla:drop_pod_launcher[facing=south,half=lower]");
        blocks.put(launcher.above(), "folkways_vanilla:drop_pod_launcher[facing=south,half=upper]");

        List<BlockPos> cells = new ArrayList<>();
        blocks.forEach((offset, text) -> {
            try {
                var state = BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), text, false).blockState();
                level.setBlock(base.offset(offset), state, 2 | 16);
                cells.add(base.offset(offset));
            } catch (CommandSyntaxException malformed) {
                throw new IllegalArgumentException(text, malformed);
            }
        });
        for (var at : cells) {
            level.updateNeighborsAt(at, level.getBlockState(at).getBlock());
        }
        var at = base.offset(launcher);
        var marks = new Marks(Map.of("label:drop_pod_launcher", List.of(at)));
        var owner = Colonies.of(ctx.server(), UUID.fromString(args.string("colony"))).orElseThrow();
        Buildings.completed(owner, new Building(UUID.randomUUID(), "blueprint:launcher", new CompoundTag(),
            "Launch tube", WorldPos.of(level, base), Direction.NORTH, cells, marks, level.getGameTime()));
        return Map.of("x", at.getX(), "y", at.getY(), "z", at.getZ());
    }
}
