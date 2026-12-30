package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.build.api.StandingBuildings.Result;
import io.github.izakyl.folkways.core.build.api.StandingBuildings.Status;
import io.github.izakyl.folkways.core.build.draft.Templates;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.library.FileNames;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

/** Completes a building whose blocks stand already; reached through {@code StandingBuildings}. */
public final class Adoption {

    private Adoption() {
    }

    public static Result apply(Colony colony, ServerLevel level, ResourceLocation id, BlockPos anchor,
            Rotation rotation, String name, boolean record) {
        if (!level.getServer().isSameThread()) {
            throw new IllegalStateException("Standing structures must be checked on the server thread");
        }
        if (Colonies.of(level.getServer(), colony.id()).filter(current -> current == colony).isEmpty()) {
            return refused(Status.ENDED, 0);
        }
        WorldPos at = WorldPos.of(level, anchor);
        if (!at.in(level.dimension())) {
            return refused(Status.MOVING_STRUCTURE, 0);
        }
        String source = "blueprint:" + id;
        if (record) {
            Optional<Building> recorded = Buildings.all(colony).stream()
                .filter(building -> building.source().equals(source) && building.anchor().equals(at)).findFirst();
            if (recorded.isPresent()) {
                return new Result(Status.ALREADY_RECORDED, Optional.of(recorded.get().id()), 0,
                    recorded.get().problems());
            }
        }
        Optional<CompoundTag> file = Templates.blueprint(id);
        if (file.isEmpty()) {
            return refused(Status.UNKNOWN_BLUEPRINT, 0);
        }
        String path = id.getPath();
        String title = FileNames.decodePath(path.substring(path.lastIndexOf('/') + 1));
        Optional<Blueprint> drawn = StructureNbt.toBlueprint(file.get(), level.registryAccess(), UUID.randomUUID(),
                title, level.getGameTime(), StructureNbt.AirMeaning.UNCONSTRAINED, BlueprintBook.maxCaptureBlocks())
            .flatMap(blueprint -> blueprint.transformed(rotation, Mirror.NONE))
            .filter(blueprint -> !blueprint.blocks().isEmpty());
        if (drawn.isEmpty()) {
            return refused(Status.UNUSABLE_BLUEPRINT, 0);
        }
        Blueprint blueprint = drawn.get();
        if (!Stream.concat(blueprint.blocks().stream().map(BlueprintBlock::offset),
                blueprint.unloaded().stream().map(cell -> cell.offset()))
                .allMatch(offset -> level.hasChunkAt(anchor.offset(offset)))) {
            return refused(Status.UNLOADED, 0);
        }
        List<BlueprintBlock> standing = new ArrayList<>();
        for (BlueprintBlock block : blueprint.blocks()) {
            BlockState state = level.getBlockState(block.worldPos(anchor));
            if (state.is(block.state().getBlock())) {
                standing.add(new BlueprintBlock(block.offset(), state, block.data()));
            }
        }
        int missing = blueprint.blocks().size() - standing.size() + blueprint.unloaded().size();
        if (standing.size() * 2L < blueprint.blocks().size()) {
            return refused(Status.MISMATCHED, missing);
        }
        CompoundTag settings = new CompoundTag();
        if (record) {
            // Demolition compares exact states, so keep the ones that stand rather than the drawn ones.
            Blueprint found = new Blueprint(blueprint.id(), blueprint.name(), standing, blueprint.volume(),
                blueprint.createdGameTime());
            settings = DistrictDemolition.placed(Commissions.maintenance(settings, false), found);
        }
        String typed = SiteNames.typed(name);
        Building structure = new Building(UUID.randomUUID(), source, settings,
            typed.isEmpty() ? blueprint.name() : typed, at, rotation.rotate(Direction.NORTH),
            standing.stream().map(block -> block.worldPos(anchor)).toList(), Marks.EMPTY, level.getGameTime());
        if (record) {
            Building building = Buildings.completed(colony, structure);
            return new Result(Status.ADOPTED, Optional.of(building.id()), missing, building.problems(),
                building.ledger().stream().map(Building.Entry::path).toList());
        }
        var execution = BuildingScripts.runOnce(colony, structure);
        Status status = switch (execution.outcome()) {
            case APPLIED -> Status.APPLIED;
            case DISABLED -> Status.DISABLED;
            case NO_HOOK -> Status.NO_HOOK;
            case PROBLEMS -> Status.PROBLEMS;
        };
        return new Result(status, Optional.empty(), missing, execution.building().problems(),
            execution.building().ledger().stream().map(Building.Entry::path).toList());
    }

    private static Result refused(Status status, int missing) {
        return new Result(status, Optional.empty(), missing, List.of());
    }
}
