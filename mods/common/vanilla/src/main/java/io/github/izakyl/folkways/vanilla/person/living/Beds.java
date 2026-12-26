package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.base.persist.Entries;
import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.colony.api.ColonyView;
import io.github.izakyl.folkways.core.resident.api.Resident;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.world.GeometryCache;
import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.api.Interests;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

final class Beds {

    private final GeometryCache<WorldPos, Boolean> geometry = new GeometryCache<>();
    private final Map<UUID, WorldPos> bedsByResident = new LinkedHashMap<>();
    private final Map<WorldPos, UUID> residentsByBed = new LinkedHashMap<>();
    // Whom a bed takes. Which facilities the resident may use is about work, and leaves them their bed.
    private final BiPredicate<UUID, WorldPos> admits;

    Beds() {
        this((resident, bed) -> true);
    }

    Beds(BiPredicate<UUID, WorldPos> admits) {
        this.admits = admits;
    }

    boolean claim(UUID resident, WorldPos bed) {
        UUID heldBy = residentsByBed.get(bed);
        WorldPos held = bedsByResident.get(resident);
        if (heldBy != null && !heldBy.equals(resident)) {
            return false;
        }
        if (held != null && !held.equals(bed)) {
            return false;
        }
        bedsByResident.put(resident, bed);
        residentsByBed.put(bed, resident);
        return true;
    }

    Optional<WorldPos> bedFor(UUID resident) {
        return Optional.ofNullable(bedsByResident.get(resident));
    }

    Map<UUID, WorldPos> claims() {
        return Map.copyOf(bedsByResident);
    }

    Optional<UUID> sleeperOf(WorldPos bed) {
        return Optional.ofNullable(residentsByBed.get(bed));
    }

    boolean sweep(ColonyView colony, Set<UUID> belonging) {
        ServerLevel level = colony.level();
        Set<BlockPos> members = colony.blocks(LivingContent.BED);
        boolean moved = false;
        for (WorldPos cell : List.copyOf(residentsByBed.keySet())) {
            if (!belonging.contains(residentsByBed.get(cell))) {
                moved |= forget(cell);
                continue;
            }
            if (!admits.test(residentsByBed.get(cell), cell)) {
                moved |= forget(cell);
                continue;
            }
            if (!cell.in(level) || !level.isLoaded(cell.block(level))) {
                continue;
            }
            boolean stands = members.contains(cell.block(level))
                && geometry.get(cell, level, cell.block(level),
                    () -> BlockWatch.Shape.cells(List.of(cell.block(level))), Interests.BED,
                    () -> Housing.isBed(level.getBlockState(cell.block(level))));
            if (!stands) {
                moved |= forget(cell);
            }
        }
        return house(colony, sleepers(colony)) || moved;
    }

    boolean house(ColonyView colony) {
        return house(colony, sleepers(colony));
    }

    private static Set<UUID> sleepers(ColonyView colony) {
        Set<UUID> sleeping = new LinkedHashSet<>();
        for (Resident resident : colony.residents()) {
            if (LivingContent.looksAfter(resident)) {
                sleeping.add(resident.id());
            }
        }
        return sleeping;
    }

    private boolean house(ColonyView colony, Set<UUID> residents) {
        List<WorldPos> free = null;
        boolean moved = false;
        for (UUID resident : residents) {
            if (bedsByResident.containsKey(resident)) {
                continue;
            }
            if (free == null) {
                free = new ArrayList<>(freeMemberBeds(colony));
            }
            if (free.isEmpty()) {
                break;
            }
            for (WorldPos bed : free) {
                if (admits.test(resident, bed)) {
                    free.remove(bed);
                    moved |= claim(resident, bed);
                    break;
                }
            }
        }
        return moved;
    }

    private boolean forget(WorldPos cell) {
        UUID resident = residentsByBed.remove(cell);
        if (resident == null) {
            return false;
        }
        geometry.remove(cell);
        bedsByResident.remove(resident);
        return true;
    }

    List<WorldPos> freeMemberBeds(ColonyView colony) {
        ServerLevel level = colony.level();
        List<WorldPos> free = new ArrayList<>();
        for (BlockPos pos : colony.blocks(LivingContent.BED)) {
            WorldPos cell = WorldPos.of(level, pos);
            if (residentsByBed.containsKey(cell) || !level.isLoaded(pos)
                    || !Housing.isBed(level.getBlockState(pos))) {
                continue;
            }
            free.add(cell);
        }
        return List.copyOf(free);
    }

    void close() {
        geometry.close();
    }

    void clear() {
        close();
        bedsByResident.clear();
        residentsByBed.clear();
    }

    CompoundTag save() {
        return Writer.of().children("claims", bedsByResident.entrySet(), Beds::saveClaim).tag();
    }

    private static CompoundTag saveClaim(Map.Entry<UUID, WorldPos> claim) {
        return Writer.of()
            .uuid("resident", claim.getKey())
            .blob("bed", claim.getValue().save())
            .tag();
    }

    void load(Reader reader) {
        for (Claim claim : Entries.of(reader, "claims", Beds::claimOf)) {
            claim(claim.resident(), claim.bed());
        }
    }

    private record Claim(UUID resident, WorldPos bed) {
    }

    private static Optional<Claim> claimOf(Reader reader) {
        return reader.uuid("resident")
            .flatMap(resident -> reader.child("bed").flatMap(WorldPos::load)
                .map(bed -> new Claim(resident, bed)));
    }
}
