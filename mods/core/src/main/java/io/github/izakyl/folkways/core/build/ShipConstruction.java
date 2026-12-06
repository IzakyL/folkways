package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.build.ship.AssemblyDrawing;
import io.github.izakyl.folkways.core.build.ship.ShipAssemblies;
import io.github.izakyl.folkways.core.build.ship.ShipAssembly;
import io.github.izakyl.folkways.core.build.ship.ShipEdits;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.front.api.operation.Commissioning;
import io.github.izakyl.folkways.core.world.api.Realm;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.Shipyards;
import java.util.Map;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;

/** Server-side assembly edit submission. The existing record changes only after construction completes. */
public final class ShipConstruction {

    static final String EDIT = "assembly-edit:";

    private ShipConstruction() {
    }

    public static CompletableFuture<Commissioning.Result> edit(Colony colony, ServerLevel level, UUID building,
            ShipAssembly replacement, boolean creative, Optional<UUID> player) {
        var site = colony.service(BuildContent.ID, BuildPresence.class).orElseThrow();
        Building old = Buildings.all(colony).stream().filter(record -> record.id().equals(building))
            .findFirst().orElseThrow();
        if (!(old.anchor().realm() instanceof Realm.Frame frame) || old.assembly().isEmpty()
                || site.assemblyEditing(building)) {
            return CompletableFuture.completedFuture(new Commissioning.Result(false, Component.empty()));
        }
        var space = WorldSpaces.frame(level, frame.structure()).orElseThrow();
        var previous = old.assembly().orElseThrow();
        BlockPos origin = old.anchor().cell().offset(previous.origin());
        var assemblies = new ShipAssemblies();
        var before = assemblies.compileStored(previous.assembly(), old.name(), level.getGameTime());
        var after = assemblies.compile(ShipEdits.carry(assemblies, previous.assembly(), replacement),
            old.name(), level.getGameTime());
        var changes = assemblies.diff(before, after);
        if (changes.isEmpty()) {
            complete(colony, level, old, after.blueprint().assembly().orElseThrow(), origin.offset(after.corner()));
            return CompletableFuture.completedFuture(new Commissioning.Result(true, Component.empty()));
        }
        BlockPos corner = changes.keySet().stream().reduce(BlockPos::min).orElseThrow();
        // Resolve against the full new ship, not the sparse patch (unchanged blocks may support new fittings).
        Map<BlockPos, BlueprintBlock> confirmed = new HashMap<>();
        after.blueprint().confirm(level).blocks().forEach(block ->
            confirmed.put(after.corner().offset(block.offset()), block));
        List<BlueprintBlock> blocks = changes.keySet().stream().map(at -> {
            BlueprintBlock target = confirmed.getOrDefault(at, new BlueprintBlock(at, Blocks.AIR.defaultBlockState()));
            return new BlueprintBlock(at.subtract(corner), target.state(), target.data());
        }).toList();
        BlueprintVolume volume = BlueprintVolume.around(blocks.stream().map(BlueprintBlock::offset).toList()).orElseThrow();
        var drawing = new AssemblyDrawing(after.blueprint().assembly().orElseThrow().assembly(), BlockPos.ZERO.subtract(corner),
            after.marks().moved(after.corner().subtract(corner)));
        Blueprint patch = new Blueprint(UUID.randomUUID(), old.name(), blocks, List.of(), List.of(), volume,
            level.getGameTime(), true)
            .withAssembly(drawing);
        BlockPos local = origin.offset(corner);
        BlockPos anchor = space.storage(local);
        // Reserve directly in the known frame; the diff corner can be outside the old hull.
        if (!Shipyards.reserve(level, frame.structure(), anchor, volume.size())) {
            return CompletableFuture.completedFuture(new Commissioning.Result(false, Component.empty()));
        }
        String source = EDIT + building;
        if (creative) {
            site.printingAssemblyEdit(building, true);
            return BuildPackets.raised(level, site, patch, anchor, source,
                BuildPackets.maintenance(new CompoundTag(), false), Direction.NORTH, drawing.marks(), player)
                .whenComplete((result, failure) -> site.printingAssemblyEdit(building, false));
        }
        boolean filed = site.fileAssemblyEdit(level, patch, new WorldPos(frame, local), old, player);
        return CompletableFuture.completedFuture(new Commissioning.Result(filed, Component.empty()));
    }

    static void complete(Colony colony, ServerLevel level, Building old, AssemblyDrawing drawing, BlockPos corner) {
        // Keep the original record id and frame anchor so references survive edits.
        BlockPos shift = corner.subtract(old.anchor().cell());
        AssemblyDrawing relative = new AssemblyDrawing(drawing.assembly(), drawing.origin().offset(shift),
            drawing.marks().moved(shift));
        CompoundTag settings = old.settings().copy();
        settings.put(AssemblyDrawing.TAG, relative.save());
        Marks marks = relative.marks().moved(old.anchor().cell());
        List<BlockPos> cells = marks.cells().entrySet().stream().filter(entry -> entry.getKey().startsWith("label:room:") || entry.getKey().startsWith("label:net:"))
            .flatMap(entry -> entry.getValue().stream()).distinct().toList();
        Building updated = new Building(old.id(), old.source(), settings, old.name(), old.anchor(), old.facing(),
            cells, marks, old.builtAt(), old.ledger(), old.problems(), old.script());
        Buildings.replace(colony, updated);
        ShipTerminals.completed(colony, level, updated);
    }

    static boolean completed(Colony colony, ServerLevel level, String source, Blueprint blueprint, BlockPos anchor) {
        if (!source.startsWith(EDIT)) {
            return false;
        }
        UUID id = UUID.fromString(source.substring(EDIT.length()));
        Buildings.all(colony).stream().filter(building -> building.id().equals(id)).findFirst()
            .ifPresent(old -> complete(colony, level, old, blueprint.assembly().orElseThrow(), anchor));
        return true;
    }
}
