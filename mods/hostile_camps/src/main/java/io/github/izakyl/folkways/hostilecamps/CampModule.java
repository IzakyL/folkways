package io.github.izakyl.folkways.hostilecamps;

import io.github.izakyl.folkways.core.build.draft.Commission;
import io.github.izakyl.folkways.core.build.draft.Drawn;
import io.github.izakyl.folkways.core.build.draft.Hint;
import io.github.izakyl.folkways.core.build.draft.Patterns;
import io.github.izakyl.folkways.core.build.draft.World;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.front.api.Settings;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/** A drawn module, with the same local coordinates used for site search and placement. */
public record CampModule(ResourceLocation pattern, Drawn.Ready drawing, int clearance, long seed, boolean shallowWater) {
    public Vec3i size() {
        return drawing.draft().extent().size();
    }

    public static CampModule load(ServerLevel level, ResourceLocation id) {
        return load(level, id, false);
    }

    static CampModule load(ServerLevel level, ResourceLocation id, boolean shallowWater) {
        var pattern = Patterns.find(id).orElseThrow(() -> new IllegalArgumentException("Missing camp pattern: " + id));
        var hint = new Hint.Zone(BlockPos.ZERO, new BlockPos(6, 0, 6));
        World flat = new World() {
            @Override
            public Optional<BlockState> block(BlockPos at) {
                return Optional.of((at.getY() < 0 ? Blocks.STONE : Blocks.AIR).defaultBlockState());
            }

            @Override
            public OptionalInt top(int x, int z) {
                return OptionalInt.of(0);
            }
        };
        long seed = level.getRandom().nextLong();
        Drawn result = pattern.drawOn(new Commission(hint, new Defaults(pattern.knobs()), flat,
            Direction.NORTH, seed));
        if (!(result instanceof Drawn.Ready ready) || !ready.corner().equals(BlockPos.ZERO)
            || !ready.missing().isEmpty()) {
            throw new IllegalArgumentException("Invalid camp drawing: " + id + ": " + result);
        }
        return new CampModule(id, ready, 2, seed, shallowWater);
    }

    /** Take a local terrain snapshot over the already validated site before drawing its footings. */
    Drawn.Ready at(ServerLevel level, CampSites.Site site) {
        var script = Patterns.find(pattern).orElseThrow();
        Map<BlockPos, BlockState> terrain = new HashMap<>();
        for (int x = 0; x < size().getX(); x++) {
            for (int z = 0; z < size().getZ(); z++) {
                for (int y = -CampSites.MAX_FOUNDATION - 1; y < 0; y++) {
                    BlockPos local = new BlockPos(x, y, z);
                    BlockPos pos = transform(local, site);
                    BlockState state = level.getBlockState(pos);
                    terrain.put(local, state.isSolidRender(level, pos)
                        ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState());
                }
            }
        }
        World local = new World() {
            @Override
            public Optional<BlockState> block(BlockPos pos) {
                return Optional.of(terrain.getOrDefault(pos, Blocks.AIR.defaultBlockState()));
            }

            @Override
            public OptionalInt top(int x, int z) {
                for (int y = -1; y >= -CampSites.MAX_FOUNDATION - 1; y--) {
                    if (!terrain.getOrDefault(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState()).isAir()) {
                        return OptionalInt.of(y + 1);
                    }
                }
                return OptionalInt.empty();
            }
        };
        var hint = new Hint.Zone(BlockPos.ZERO, new BlockPos(6, 0, 6));
        Drawn result = script.drawOn(new Commission(hint, new Defaults(script.knobs()), local,
            Direction.NORTH, seed));
        if (!(result instanceof Drawn.Ready ready) || !ready.missing().isEmpty()) {
            throw new IllegalArgumentException("Camp drawing refused the site: " + pattern + ": " + result);
        }
        for (var cell : ready.draft().cells()) {
            BlockPos pos = ready.corner().offset(cell.offset());
            if (pos.getX() < 0 || pos.getX() >= size().getX() || pos.getZ() < 0 || pos.getZ() >= size().getZ()
                || pos.getY() < -CampSites.MAX_FOUNDATION || pos.getY() >= size().getY()) {
                throw new IllegalArgumentException("Camp drawing exceeds its validated site: " + pattern);
            }
            if (pos.getY() < 0 && !terrain.get(pos).isAir()) {
                throw new IllegalArgumentException("Camp drawing would replace solid ground: " + pattern);
            }
        }
        return ready;
    }

    static BlockPos transform(BlockPos local, CampSites.Site site) {
        return StructureTemplate.transform(local, site.mirror(), site.rotation(), BlockPos.ZERO).offset(site.origin());
    }

    BoundingBox bounds(BlockPos origin, Rotation rotation, Mirror mirror) {
        BlockPos far = StructureTemplate.transform(new BlockPos(size()).offset(-1, -1, -1),
            mirror, rotation, BlockPos.ZERO).offset(origin);
        return BoundingBox.fromCorners(origin, far);
    }

    private record Defaults(Schema schema) implements Settings {
        @Override
        public boolean flag(String key) {
            return schema.settings().stream().filter(s -> s.key().equals(key))
                .map(s -> ((Schema.Setting.Flag) s).byDefault()).findFirst().orElse(false);
        }

        @Override
        public int count(String key) {
            return schema.settings().stream().filter(s -> s.key().equals(key))
                .map(s -> ((Schema.Setting.Count) s).byDefault()).findFirst().orElse(0);
        }

        @Override
        public ResourceLocation choice(String key) {
            return schema.settings().stream().filter(s -> s.key().equals(key))
                .map(s -> ((Schema.Setting.Choice) s).byDefault()).findFirst().orElse(null);
        }

        @Override
        public Optional<ItemSpec> items(String key) {
            return schema.settings().stream().filter(s -> s.key().equals(key))
                .map(s -> ItemSpec.anyOf(((Schema.Setting.Items) s).byDefault().stream()
                    .map(filter -> filter.tag() ? ItemSpec.of(TagKey.create(Registries.ITEM, filter.id()))
                        : ItemSpec.of(filter.id())).toList())).findFirst();
        }
    }
}
