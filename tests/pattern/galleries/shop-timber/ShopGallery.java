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
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BedPart;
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
        var pattern = Pattern.inline(ResourceLocation.parse("folkways_vanilla:timber/shop"), Args.of(ctx).string("source"));
        ServerLevel level = ctx.server().overworld();
        List<Object> reports = new ArrayList<>();
        boolean ok = true;
        for (int x = -64; x <= 64; x++) {
            for (int z = -24; z <= 32; z++) {
                for (int y = -4; y <= 25; y++) {
                    level.setBlock(new BlockPos(x, y, z),
                        (y < 0 ? Blocks.STONE : y == 0 ? Blocks.GRASS_BLOCK : Blocks.AIR).defaultBlockState(), 2);
                }
            }
        }
        for (int occupants : new int[] {1, 2}) {
            int center = occupants == 1 ? -48 : 0;
            var settings = new Knobs(pattern.knobs(), Map.of("occupants",
                ResourceLocation.fromNamespaceAndPath("pattern", Integer.toString(occupants))));
            var hint = new Hint.Zone(new BlockPos(center - 9, 1, -6), new BlockPos(center + 9, 1, 6));
            Drawn drawn = pattern.drawOn(new Commission(hint, settings, World.of(level), Direction.NORTH, 7L));
            if (!(drawn instanceof Drawn.Ready ready)) {
                ok = false;
                reports.add(Map.of("occupants", occupants, "refused", drawn.toString()));
                continue;
            }
            int beds = 0;
            int displayPanes = 0;
            int counters = 0;
            List<List<Integer>> feet = new ArrayList<>();
            for (var cell : ready.draft().cells()) {
                BlockPos at = ready.corner().offset(cell.offset());
                level.setBlock(at, cell.state(), 2);
                if (cell.state().is(Blocks.GLASS_PANE) && at.getY() >= 3 && at.getY() <= 5
                        && at.getZ() == 4) {
                    displayPanes++;
                }
                if (cell.state().is(Blocks.BARREL) && at.getY() == 2) {
                    counters++;
                }
                if (cell.state().is(Blocks.RED_BED) && cell.state().getValue(BedBlock.PART)
                        == BedPart.FOOT) {
                    beds++;
                    feet.add(List.of(at.getX(), at.getY(), at.getZ()));
                }
            }
            GalleryBuilding.check(level, pattern, settings, ready, true);
            ok &= beds == occupants && displayPanes >= 36 && counters >= 12;
            reports.add(Map.of("occupants", occupants, "beds", beds, "feet", feet,
                "displayPanes", displayPanes, "counters", counters, "cells", ready.draft().cells().size()));
        }
        var slope = GalleryBuilding.drawSlope(level, pattern, new Knobs(pattern.knobs(), Map.of()));
        return Map.of("ok", ok, "houses", reports, "slope", slope);
    }
}
