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
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;

/**
 * A platform in the air with one of each combat station on it, hand-placed: a drop pod launcher and a bomb rack over
 * openings, a winch with its basket, and a cannon on its mount with the gun director beside it, muzzle to the north
 * over the platform's edge. It is the colony's finished building, so its labelled stations are facilities of Control.
 * The colony's first resident is put behind the gun director, since nobody can climb up to it. Answers where each
 * station stands.
 */
public final class Task {
    public static Object run(Context ctx) {
        var args = Args.of(ctx);
        var level = ctx.server().overworld();
        var base = new BlockPos((int) args.integer("x"), (int) args.integer("y"), (int) args.integer("z"));
        Map<BlockPos, String> blocks = new LinkedHashMap<>();
        for (int x = 0; x <= 20; x++) {
            for (int z = 0; z <= 6; z++) {
                blocks.put(new BlockPos(x, -1, z), "minecraft:spruce_planks");
            }
        }

        BlockPos launcher = new BlockPos(1, -1, 3);
        blocks.put(launcher, "folkways_vanilla:drop_pod_launcher[facing=south,half=lower]");
        blocks.put(launcher.above(), "folkways_vanilla:drop_pod_launcher[facing=south,half=upper]");

        BlockPos rack = new BlockPos(5, 1, 3);
        blocks.put(rack.below(2), "minecraft:air");
        blocks.put(rack.south().below(), "minecraft:spruce_planks");
        blocks.put(rack.south(), "minecraft:spruce_planks");
        blocks.put(rack, "folkways_vanilla:bomb_rack[facing=south]");

        // Like linear chassis attach to one another: the basket's floor and the post up to the pulley.
        BlockPos pulley = new BlockPos(12, 3, 3);
        for (BlockPos cell : BlockPos.betweenClosed(pulley.offset(-1, -4, -1), pulley.offset(1, -4, 1))) {
            blocks.put(cell.immutable(), "create:linear_chassis[axis=x]");
        }
        for (int i = 1; i <= 3; i++) {
            blocks.put(pulley.below(i), "create:linear_chassis[axis=x]");
        }
        BlockPos drum = pulley.west(2).south();
        for (int i = 1; i <= 4; i++) {
            blocks.put(pulley.offset(-4, -i, 1), "minecraft:spruce_planks");
        }
        blocks.put(pulley.offset(-4, 0, 1), "minecraft:spruce_planks");
        blocks.put(pulley.offset(-3, 0, 1), "minecraft:waxed_cut_copper");
        blocks.put(drum, "folkways_vanilla:winch_drum[facing=north]");
        blocks.put(pulley, "create:rope_pulley[axis=x]");
        blocks.put(pulley.west(), "create:shaft[axis=x]");
        blocks.put(pulley.west(2), "create:clutch[axis=x,powered=true]");
        blocks.put(pulley.west(3), "create:gearshift[axis=x,powered=false]");
        blocks.put(pulley.west(4), "create:creative_motor[facing=east]");

        BlockPos mount = new BlockPos(18, 0, 2);
        BlockPos director = mount.offset(1, 0, 1);
        blocks.put(mount.below(), "create:hand_crank[facing=down]");
        blocks.put(mount.west(), "create:hand_crank[facing=west]");
        blocks.put(mount.east(), "minecraft:barrel[facing=up]");
        blocks.put(director, "folkways_vanilla:gun_director[facing=north]");
        blocks.put(director.south(), "create:brown_seat");
        blocks.put(mount, "createbigcannons:cannon_mount[facing=north,vertical_direction=down]");
        List<BlockPos> cannon = new ArrayList<>();
        String[] tube = {"quickfiring_breech", "cannon_chamber", "cannon_barrel", "cannon_barrel"};
        for (int i = 0; i < tube.length; i++) {
            BlockPos at = mount.offset(0, 2, 1 - i);
            blocks.put(at, "createbigcannons:bronze_" + tube[i] + "[facing=north]");
            cannon.add(at);
        }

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
        // A cannon's blocks join one another as each is placed beside the last, and the mount assembles as its
        // redstone comes on with the cannon in place.
        for (var at : cannon) {
            join(level, base.offset(at));
        }
        BlockPos power = base.offset(mount.south());
        level.setBlockAndUpdate(power, net.minecraft.world.level.block.Blocks.REDSTONE_BLOCK.defaultBlockState());
        cells.add(power);

        Map<String, BlockPos> stations = new TreeMap<>(Map.of("drop_pod_launcher", launcher, "bomb_bay", rack,
            "winch", drum, "gun_deck", director));
        Map<String, List<BlockPos>> marks = new TreeMap<>();
        Map<String, Object> answer = new TreeMap<>();
        stations.forEach((label, offset) -> {
            var at = base.offset(offset);
            marks.put("label:" + label, List.of(at));
            answer.put(label, Map.of("x", at.getX(), "y", at.getY(), "z", at.getZ()));
        });
        var owner = Colonies.of(ctx.server(), UUID.fromString(args.string("colony"))).orElseThrow();
        Buildings.completed(owner, new Building(UUID.randomUUID(), "blueprint:stations", new CompoundTag(),
            "Combat stations", WorldPos.of(level, base), Direction.NORTH, cells, new Marks(marks), level.getGameTime()));
        level.getEntity(owner.residents().getFirst().id()).moveTo(base.offset(director.south(2)).getBottomCenter());
        return answer;
    }

    // Create Big Cannons' own joining of a cannon block to its neighbours; the mod is not on the task's class path.
    private static void join(net.minecraft.server.level.ServerLevel level, BlockPos at) {
        try {
            var type = Class.forName("rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlock");
            for (var method : type.getMethods()) {
                if (method.getName().equals("onPlace") && java.lang.reflect.Modifier.isStatic(method.getModifiers())
                        && method.getParameterCount() == 2) {
                    method.invoke(null, level, at);
                    return;
                }
            }
            throw new IllegalStateException("no BigCannonBlock.onPlace");
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException(error);
        }
    }
}
