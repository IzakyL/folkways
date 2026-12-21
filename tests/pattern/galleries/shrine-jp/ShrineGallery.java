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
                    case Schema.Setting.Hours ignored -> throw new IllegalArgumentException("Colony-only setting");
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
        return Sync.stamp(build(ctx));
    }

    private static Object build(Context ctx) {
        var pattern = Pattern.inline(ResourceLocation.parse("folkways_vanilla:jp/shrine"), Args.of(ctx).string("source"));
        ServerLevel level = ctx.server().overworld();
        for (int x = -64; x <= 64; x++) {
            for (int z = -24; z <= 32; z++) {
                for (int y = -4; y <= 35; y++) {
                    level.setBlock(new BlockPos(x, y, z),
                        (y < 0 ? Blocks.STONE : y == 0 ? Blocks.GRASS_BLOCK : Blocks.AIR).defaultBlockState(), 2);
                }
            }
        }
        var settings = new Knobs(pattern.knobs(), Map.of());
        var hint = new Hint.Zone(new BlockPos(-6, 1, -11), new BlockPos(6, 1, 11));
        Drawn drawn = pattern.drawOn(new Commission(hint, settings, World.of(level), Direction.NORTH, 7L));
        if (!(drawn instanceof Drawn.Ready ready)) {
            return Map.of("ok", false, "refused", drawn.toString());
        }
        for (var cell : ready.draft().cells()) {
            level.setBlock(ready.corner().offset(cell.offset()), cell.state(), 2);
        }
        GalleryBuilding.check(level, pattern, settings, ready, false);
        var counts = new HashMap<String, Integer>();
        for (var cell : ready.draft().cells()) {
            String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK
                .getKey(cell.state().getBlock()).getPath();
            counts.merge(id, 1, Integer::sum);
        }
        boolean bell = ready.draft().cells().stream()
            .filter(cell -> cell.state().is(Blocks.BELL))
            .map(cell -> ready.corner().offset(cell.offset()))
            .anyMatch(at -> level.getBlockState(at).is(Blocks.BELL) && level.getBlockEntity(at) != null);
        var slope = GalleryBuilding.drawSlope(level, pattern, new Knobs(pattern.knobs(), Map.of()));
        return Map.of("ok", bell && counts.getOrDefault("bell", 0) == 1
                && counts.getOrDefault("red_bed", 0) == 0
                && counts.getOrDefault("spruce_stairs", 0) >= 18
                && counts.getOrDefault("lantern", 0) >= 12
                && counts.getOrDefault("stripped_mangrove_log", 0) >= 30,
            "counts", counts, "slope", slope);
    }
}
