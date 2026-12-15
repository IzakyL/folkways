import blockwright.minecraft.core.Args;
import blockwright.minecraft.core.Sync;
import dev.blockwright.api.Context;
import io.github.izakyl.folkways.core.build.draft.Commission;
import io.github.izakyl.folkways.core.build.draft.Drawn;
import io.github.izakyl.folkways.core.build.draft.Hint;
import io.github.izakyl.folkways.core.build.draft.Pattern;
import io.github.izakyl.folkways.core.build.draft.World;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.front.api.Settings;
import io.github.izakyl.folkways.core.item.api.ItemFilter;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class Task {
    static final class Knobs implements Settings {
        final Map<String, Object> values = new HashMap<>();
        Knobs(Schema schema, Map<String, Object> overrides) {
            for (Schema.Setting setting : schema.settings()) {
                switch (setting) {
                    case Schema.Setting.Flag flag -> values.put(flag.key(), flag.byDefault());
                    case Schema.Setting.Count count -> values.put(count.key(), count.byDefault());
                    case Schema.Setting.Choice choice -> values.put(choice.key(), choice.byDefault());
                    case Schema.Setting.Items items -> values.put(items.key(), spec(items.byDefault()));
                }
            }
            values.putAll(overrides);
        }

        static ItemSpec spec(List<ItemFilter> filters) {
            List<ItemSpec> any = new ArrayList<>();
            for (ItemFilter f : filters) {
                any.add(f.tag() ? ItemSpec.of(TagKey.create(Registries.ITEM, f.id())) : ItemSpec.of(f.id()));
            }
            return ItemSpec.anyOf(any);
        }

        public boolean flag(String key) { return values.get(key) instanceof Boolean b && b; }

        public int count(String key) { return values.get(key) instanceof Integer i ? i : 0; }

        public ResourceLocation choice(String key) { return (ResourceLocation) values.get(key); }

        public Optional<ItemSpec> items(String key) { return Optional.ofNullable((ItemSpec) values.get(key)); }
    }

    public static Object run(Context ctx) throws Exception {
        var args = Args.of(ctx);
        ServerLevel level = ctx.server().overworld();
        String kit = args.string("kit");
        List<Object> reports = new ArrayList<>();
        boolean ok = true;
        int surface = level.getHeight(Heightmap.Types.WORLD_SURFACE, 0, 0);
        for (int row = 0; row < 7; row++) {
            for (int column = 0; column < 4; column++) {
                int x = -28 + column * 16;
                int z = -54 + row * 18;
                var ground = switch (row) {
                    case 1 -> Blocks.SNOW_BLOCK;
                    case 2 -> Blocks.SAND;
                    case 3 -> Blocks.MUD;
                    case 5 -> Blocks.COARSE_DIRT;
                    case 6 -> Blocks.STONE;
                    default -> Blocks.GRASS_BLOCK;
                };
                boolean water = (row == 3 || row == 4) && column == 0;
                for (int dx = -2; dx <= 9; dx++) {
                    for (int dz = -2; dz <= 9; dz++) {
                        int top = water ? surface - 3 : dx >= 2 ? surface - 1 : surface - 2;
                        for (int y = surface - 4; y <= surface + 12; y++) {
                            var material = y < top ? Blocks.STONE : y == top ? ground
                                : water && y < surface ? Blocks.WATER : Blocks.AIR;
                            level.setBlock(new BlockPos(x + dx, y, z + dz), material.defaultBlockState(), 2);
                        }
                    }
                }
                int index = row * 4 + column;
                ResourceLocation id = ResourceLocation.parse(args.string("id" + index));
                var pattern = Pattern.parse(id, args.string("source" + index),
                    wanted -> wanted.equals(ResourceLocation.parse("folkways_hostile_camps:camp/kit"))
                        ? Optional.of(kit) : Optional.empty()).orElseThrow();
                var hint = new Hint.Zone(new BlockPos(x, surface, z), new BlockPos(x + 6, surface, z + 6));
                Drawn drawn = pattern.drawOn(new Commission(hint, new Knobs(pattern.knobs(), Map.of()),
                    World.of(level), Direction.NORTH, 7L));
                if (!(drawn instanceof Drawn.Ready ready)) {
                    ok = false;
                    reports.add(Map.of("pattern", id.toString(), "refused", drawn.toString()));
                    continue;
                }
                int spawners = 0;
                int chests = 0;
                for (var cell : ready.draft().cells()) {
                    BlockPos at = ready.corner().offset(cell.offset());
                    level.setBlock(at, cell.state(), 2);
                    if (cell.state().is(Blocks.SPAWNER)) {
                        spawners++;
                    }
                    if (cell.state().is(Blocks.CHEST)) {
                        chests++;
                    }
                }
                boolean guarded = column == 0 || column == 3;
                ok &= ready.missing().isEmpty() && spawners == (guarded ? 1 : 0) && chests == (guarded ? 1 : 0);
                reports.add(Map.of("pattern", id.toString(), "spawners", spawners, "chests", chests,
                    "missing", ready.missing().stream().map(ResourceLocation::toString).toList()));
            }
        }
        return Sync.stamp(Map.of("ok", ok, "surface", surface, "modules", reports));
    }
}
