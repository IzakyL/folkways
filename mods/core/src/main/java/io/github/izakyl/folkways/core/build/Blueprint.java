package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.work.api.BlockData;
import io.github.izakyl.folkways.core.work.api.Joint;
import io.github.izakyl.folkways.core.work.api.StructureCompat;
import io.github.izakyl.folkways.core.work.api.UnloadedBlock;
import io.github.izakyl.folkways.core.world.api.StructurePayload;
import io.github.izakyl.folkways.core.build.draft.Drafting;
import io.github.izakyl.folkways.core.build.ship.AssemblyDrawing;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

public record Blueprint(UUID id, String name, List<BlueprintBlock> blocks, List<UnloadedBlock> unloaded,
        List<Joint> joints, BlueprintVolume volume, long createdGameTime, boolean confirmed,
        List<ResourceLocation> missing, Optional<AssemblyDrawing> assembly) {
    private static final String TAG_CONFIRMED = "printed";
    private static final String TAG_ID = "id";
    private static final String TAG_NAME = "name";
    private static final String TAG_BLOCKS = "blocks";
    private static final String TAG_SIZE = "size";
    private static final String TAG_CREATED_GAME_TIME = "createdGameTime";
    private static final String TAG_JOINTS = "joints";
    private static final String TAG_FROM = "from";
    private static final String TAG_TO = "to";
    private static final int MAX_NAME_LENGTH = 64;

    public Blueprint {
        id = Objects.requireNonNull(id);
        name = normalizeName(name);
        blocks = blocks.stream()
            .sorted(Comparator.comparingInt((BlueprintBlock block) -> block.offset().getY())
                .thenComparingInt(block -> block.offset().getX())
                .thenComparingInt(block -> block.offset().getZ()))
            .toList();
        unloaded = List.copyOf(unloaded);
        joints = List.copyOf(joints);
        volume = Objects.requireNonNull(volume);
        missing = Stream.concat(missing.stream(), unloaded.stream()
            .map(cell -> ResourceLocation.tryParse(cell.block())).filter(Objects::nonNull))
            .distinct().sorted().toList();
    }

    public Blueprint(UUID id, String name, List<BlueprintBlock> blocks, List<UnloadedBlock> unloaded,
            List<Joint> joints, BlueprintVolume volume, long createdGameTime, boolean confirmed,
            List<ResourceLocation> missing) {
        this(id, name, blocks, unloaded, joints, volume, createdGameTime, confirmed, missing, Optional.empty());
    }

    public Blueprint withAssembly(AssemblyDrawing drawing) {
        return new Blueprint(id, name, blocks, unloaded, joints, volume, createdGameTime, confirmed, missing,
            Optional.of(drawing));
    }

    public Blueprint(UUID id, String name, List<BlueprintBlock> blocks, List<UnloadedBlock> unloaded,
            List<Joint> joints, BlueprintVolume volume, long createdGameTime, boolean confirmed) {
        this(id, name, blocks, unloaded, joints, volume, createdGameTime, confirmed, List.of());
    }

    public Blueprint(UUID id, String name, List<BlueprintBlock> blocks, List<UnloadedBlock> unloaded,
            List<Joint> joints, BlueprintVolume volume, long createdGameTime) {
        this(id, name, blocks, unloaded, joints, volume, createdGameTime, false);
    }

    /**
     * Freezes the construction target before it becomes an order: the blueprint as the schematicannon would print
     * it. A target is resolved once; reloading, placing or building it never resolves it again.
     */
    public CompletableFuture<Blueprint> prepare() {
        if (blocks.stream().noneMatch(block -> StructureCompat.of(block.state()).isPresent())) {
            compatible();
            return CompletableFuture.completedFuture(this);
        }
        return Drafting.prepare(() -> {
            compatible();
            List<BlueprintBlock> prepared = new ArrayList<>();
            for (BlueprintBlock block : blocks) {
                if (StructureCompat.of(block.state()).isEmpty()) {
                    StructureCompat.validate(new StructurePayload(block.data().tag()));
                    prepared.add(block);
                    continue;
                }
                // Untrusted files are checked on the drafting pool, one bounded cell at a time.
                try (var processing = StructureCompat.processing()) {
                    StructurePayload payload = block.data().payload(block.state());
                    StructureCompat.inspect(block.state(), payload);
                    prepared.add(new BlueprintBlock(block.offset(), block.state(), BlockData.of(payload.tag())));
                }
            }
            return new Blueprint(id, name, prepared, unloaded, joints, volume, createdGameTime, confirmed, missing, assembly);
        });
    }

    public Blueprint confirm(Level level) {
        try (var processing = StructureCompat.processing()) {
            compatible();
            for (BlueprintBlock block : blocks) {
                StructureCompat.inspect(block.state(), new StructurePayload(block.data().tag()));
            }
            return confirmed ? this : SchematicPlacement.resolve(level, this);
        }
    }

    public void compatible() {
        blocks.forEach(block -> StructureCompat.validate(new StructurePayload(block.data().tag())));
        for (UnloadedBlock block : unloaded) {
            StructureCompat.validate(new StructurePayload(block.data().tag()));
            // A configured cell must wait for its missing mod, keeping both its payload and its price.
            if (block.data().present()) {
                throw new StructureCompat.Failure("folkways.refusal.build.missing_integration");
            }
        }
    }

    public Blueprint(UUID id, String name, List<BlueprintBlock> blocks, List<UnloadedBlock> unloaded,
            BlueprintVolume volume, long createdGameTime) {
        this(id, name, blocks, unloaded, List.of(), volume, createdGameTime);
    }

    public Blueprint(UUID id, String name, List<BlueprintBlock> blocks, BlueprintVolume volume, long createdGameTime) {
        this(id, name, blocks, List.of(), List.of(), volume, createdGameTime);
    }

    public Optional<Blueprint> transformed(Rotation rotation, Mirror mirror) {
        if (rotation == Rotation.NONE && mirror == Mirror.NONE) {
            return Optional.of(this);
        }
        if (assembly.isPresent() && mirror != Mirror.NONE) {
            return Optional.empty();
        }
        Vec3i size = volume.size();
        BlockPos near = StructureTemplate.transform(BlockPos.ZERO, mirror, rotation, BlockPos.ZERO);
        BlockPos far = StructureTemplate.transform(
            new BlockPos(size.getX() - 1, size.getY() - 1, size.getZ() - 1), mirror, rotation, BlockPos.ZERO);
        BlockPos corner = BlockPos.min(near, far);
        Function<BlockPos, BlockPos> moved = offset ->
            StructureTemplate.transform(offset, mirror, rotation, BlockPos.ZERO).subtract(corner);
        List<BlueprintBlock> turned = blocks.stream()
            .map(cell -> new BlueprintBlock(moved.apply(cell.offset()), cell.state().mirror(mirror).rotate(rotation),
                cell.data().turned(mirror, rotation)))
            .toList();
        List<UnloadedBlock> turnedUnloaded = unloaded.stream()
            .map(cell -> cell.turned(moved.apply(cell.offset()), mirror, rotation))
            .toList();
        List<Joint> turnedJoints = joints.stream()
            .map(joint -> new Joint(moved.apply(joint.from()), moved.apply(joint.to())))
            .toList();
        boolean swapsAxes = rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90;
        return BlueprintVolume
            .of(swapsAxes ? size.getZ() : size.getX(), size.getY(), swapsAxes ? size.getX() : size.getZ())
            .map(space -> new Blueprint(id, name, turned, turnedUnloaded, turnedJoints, space, createdGameTime,
                false, missing, assembly.map(drawing -> drawing.rotated(rotation, corner))));
    }

    public CompoundTag save(HolderLookup.Provider provider) {
        Vec3i size = volume.size();
        List<CompoundTag> cells = Stream.concat(blocks.stream().map(block -> block.save(provider)),
            unloaded.stream().map(UnloadedBlock::save)).toList();
        Writer writer = Writer.of()
            .flag(TAG_CONFIRMED, confirmed)
            .uuid(TAG_ID, id)
            .string(TAG_NAME, name)
            .longValue(TAG_CREATED_GAME_TIME, createdGameTime)
            .intArray(TAG_SIZE, new int[] {size.getX(), size.getY(), size.getZ()})
            .children(TAG_BLOCKS, cells, Function.identity())
            .children(TAG_JOINTS, joints, joint -> Writer.of()
                .blockPos(TAG_FROM, joint.from())
                .blockPos(TAG_TO, joint.to())
                .tag());
        assembly.ifPresent(drawing -> writer.blob(AssemblyDrawing.TAG, drawing.save()));
        return writer.tag();
    }

    public static Optional<Blueprint> load(Reader reader, HolderLookup.Provider provider) {
        Optional<UUID> id = reader.uuid(TAG_ID);
        if (id.isEmpty() || reader.string(TAG_NAME).isEmpty()
                || reader.longValue(TAG_CREATED_GAME_TIME).isEmpty() || reader.flag(TAG_CONFIRMED).isEmpty()) {
            return Optional.empty();
        }
        HolderGetter<Block> known = provider.lookupOrThrow(Registries.BLOCK);
        List<BlueprintBlock> blocks = new ArrayList<>();
        List<UnloadedBlock> unloaded = new ArrayList<>();
        for (Reader cell : reader.requiredChildren(TAG_BLOCKS)) {
            Optional<BlockPos> offset = cell.blockPos(BlueprintBlock.TAG_OFFSET);
            Optional<CompoundTag> state = cell.blob(BlueprintBlock.TAG_STATE);
            if (offset.isEmpty() || state.isEmpty() || cell.blob(BlueprintBlock.TAG_DATA).isEmpty()) {
                continue;
            }
            UnloadedBlock written = new UnloadedBlock(offset.get(), state.get(), UnloadedBlock.turnsOf(cell),
                BlockData.load(cell.blob(BlueprintBlock.TAG_DATA).orElseThrow()));
            BlueprintBlock.read(known, state.get()).ifPresentOrElse(
                read -> blocks.add(new BlueprintBlock(offset.get(), written.turn(read), written.data())),
                () -> unloaded.add(written));
        }
        if (blocks.isEmpty() && unloaded.isEmpty() && !reader.flag(TAG_CONFIRMED).orElseThrow()) {
            return Optional.empty();
        }
        List<Joint> joints = new ArrayList<>();
        for (Reader joint : reader.requiredChildren(TAG_JOINTS)) {
            Optional<BlockPos> from = joint.blockPos(TAG_FROM);
            Optional<BlockPos> to = joint.blockPos(TAG_TO);
            if (from.isPresent() && to.isPresent() && !from.get().equals(to.get())) {
                joints.add(new Joint(from.get(), to.get()));
            }
        }
        Optional<BlueprintVolume> volume = reader.intArray(TAG_SIZE)
            .filter(stored -> stored.length == 3)
            .flatMap(stored -> BlueprintVolume.of(stored[0], stored[1], stored[2]));
        return volume.map(parsed -> new Blueprint(id.get(), reader.string(TAG_NAME).orElseThrow(), blocks, unloaded,
            joints, parsed, reader.longValue(TAG_CREATED_GAME_TIME).orElseThrow(),
            reader.flag(TAG_CONFIRMED).orElseThrow(), List.of(), reader.child(AssemblyDrawing.TAG).map(AssemblyDrawing::load)));
    }

    private static String normalizeName(String value) {
        String normalized = value == null || value.isBlank() ? "blueprint" : value.trim();
        if (normalized.length() > MAX_NAME_LENGTH) {
            return normalized.substring(0, MAX_NAME_LENGTH);
        }
        return normalized;
    }
}
