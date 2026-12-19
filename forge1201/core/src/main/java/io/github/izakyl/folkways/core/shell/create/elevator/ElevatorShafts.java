package io.github.izakyl.folkways.core.shell.create.elevator;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.elevator.ElevatorColumn;
import com.simibubi.create.content.contraptions.elevator.ElevatorContactBlock;
import com.simibubi.create.content.contraptions.elevator.ElevatorContraption;
import io.github.izakyl.folkways.core.facility.api.Contribution;
import io.github.izakyl.folkways.core.facility.api.Facilities;
import io.github.izakyl.folkways.core.world.api.Keepouts;
import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.api.Interests;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.TickEvent.LevelTickEvent;
import net.minecraftforge.common.MinecraftForge;

/** Immutable main-thread snapshots keep planner queries from enumerating live world entities. */
public final class ElevatorShafts {
    private record Shaft(UUID vehicle, Set<Long> columns, int bottom, int top) {
        boolean contains(int x, int y, int z) {
            return y >= bottom && y <= top && columns.contains(ChunkPos.asLong(x, z));
        }
    }

    private static final Map<ServerLevel, ShaftKeepout> AREAS = new HashMap<>();

    // Track all contraptions: their elevator data may be assigned after the join event.
    private static final Map<ServerLevel, Set<AbstractContraptionEntity>> VEHICLES = new HashMap<>();

    private static final long CONTACT = Interests.register("elevator_contact",
        state -> state.getBlock() instanceof ElevatorContactBlock);
    private static final Map<AbstractContraptionEntity, Contacts> CONTACTS = new HashMap<>();

    private static final class Contacts {
        final ServerLevel level;
        final Set<BlockPos> members = new HashSet<>();
        final Set<BlockPos> pending = new HashSet<>();
        final Set<BlockPos> valid = new HashSet<>();
        final BlockWatch.Handle watch;
        Object columnKey;

        Contacts(ServerLevel level) {
            this.level = level;
            watch = BlockWatch.immediate(level, BlockWatch.Shape.cells(members), CONTACT, changes -> {
                for (var change : changes) {
                    if (change.rebuild()) {
                        for (BlockPos member : members) {
                            if (change.section() == null || change.section().equals(SectionPos.of(member))) {
                                pending.add(member);
                            }
                        }
                    } else {
                        pending.add(change.cell());
                    }
                }
            });
        }

        List<BlockPos> read(ElevatorColumn column, ElevatorContraption contraption) {
            if (!contraption.getGlobalColumn().equals(columnKey)) {
                columnKey = contraption.getGlobalColumn();
                pending.addAll(members);
            }
            Set<BlockPos> next = new HashSet<>(column.getContacts());
            if (!members.equals(next)) {
                valid.retainAll(next);
                pending.retainAll(next);
                next.removeAll(members);
                pending.addAll(next);
                members.clear();
                members.addAll(column.getContacts());
                watch.reshape(BlockWatch.Shape.cells(members));
            }
            for (BlockPos at : pending) {
                if (level.hasChunkAt(at) && level.getBlockState(at).getBlock() instanceof ElevatorContactBlock
                        && contraption.getGlobalColumn().equals(ElevatorContactBlock.getColumnCoords(level, at))) {
                    valid.add(at);
                } else {
                    valid.remove(at);
                }
            }
            pending.clear();
            return valid.stream().filter(at -> level.hasChunkAt(at)
                && !contraption.isTargetUnreachable(at.getY())).toList();
        }
    }

    private static void closeContacts(AbstractContraptionEntity vehicle) {
        Contacts contacts = CONTACTS.remove(vehicle);
        if (contacts != null) {
            contacts.watch.close();
        }
    }

    private ElevatorShafts() {
    }

    public static void install() {
        var events = MinecraftForge.EVENT_BUS;
        events.addListener(ElevatorShafts::joined);
        events.addListener(ElevatorShafts::left);
        events.addListener(ElevatorShafts::tick);
        events.addListener(ElevatorShafts::unload);
    }

    static void joined(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level
                && event.getEntity() instanceof AbstractContraptionEntity vehicle) {
            VEHICLES.computeIfAbsent(level, ignored -> new HashSet<>()).add(vehicle);
        }
    }

    static void left(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level) {
            var vehicles = VEHICLES.get(level);
            if (vehicles != null) {
                if (event.getEntity() instanceof AbstractContraptionEntity vehicle) {
                    closeContacts(vehicle);
                }
                vehicles.remove(event.getEntity());
                if (vehicles.isEmpty()) {
                    VEHICLES.remove(level);
                }
            }
        }
    }

    static void tick(LevelTickEvent tick) {
        if (tick.phase == net.minecraftforge.event.TickEvent.Phase.END && tick.level instanceof ServerLevel level) {
            refresh(level);
        }
    }

    static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            var vehicles = VEHICLES.remove(level);
            if (vehicles != null) {
                vehicles.forEach(ElevatorShafts::closeContacts);
            }
            AREAS.remove(level);
        }
    }

    static void refresh(ServerLevel level) {
        var vehicles = VEHICLES.get(level);
        if (vehicles == null || vehicles.isEmpty()) {
            publish(level, Map.of());
            return;
        }
        Map<Long, List<Shaft>> byChunk = new HashMap<>();
        for (var vehicle : vehicles) {
            if (!vehicle.isAlive()
                    || !(vehicle.getContraption() instanceof ElevatorContraption contraption)) {
                closeContacts(vehicle);
                continue;
            }
            ElevatorColumn column = ElevatorColumn.get(level, contraption.getGlobalColumn());
            if (column == null) {
                closeContacts(vehicle);
                continue;
            }
            List<BlockPos> contacts = CONTACTS.computeIfAbsent(vehicle, ignored -> new Contacts(level))
                .read(column, contraption);
            if (contacts.isEmpty()) {
                continue;
            }
            var blocks = contraption.getBlocks().keySet();
            if (blocks.isEmpty()) {
                continue;
            }
            int minBlock = blocks.stream().mapToInt(BlockPos::getY).min().orElseThrow();
            int maxBlock = blocks.stream().mapToInt(BlockPos::getY).max().orElseThrow();
            int minFloor = contacts.stream().mapToInt(BlockPos::getY).min().orElseThrow();
            int maxFloor = contacts.stream().mapToInt(BlockPos::getY).max().orElseThrow();
            Set<Long> columns = new HashSet<>();
            Set<Long> chunks = new HashSet<>();
            for (BlockPos local : blocks) {
                Vec3 point = vehicle.toGlobalVector(Vec3.atLowerCornerOf(local), 1.0F);
                int x = net.minecraft.util.Mth.floor(point.x + 0.001D);
                int z = net.minecraft.util.Mth.floor(point.z + 0.001D);
                columns.add(ChunkPos.asLong(x, z));
                chunks.add(ChunkPos.asLong(x >> 4, z >> 4));
            }
            Shaft shaft = new Shaft(vehicle.getUUID(), Set.copyOf(columns),
                minFloor + minBlock - contraption.getContactYOffset(),
                maxFloor + maxBlock + 1 - contraption.getContactYOffset());
            for (long chunk : chunks) {
                byChunk.computeIfAbsent(chunk, ignored -> new ArrayList<>()).add(shaft);
            }
        }
        byChunk.replaceAll((chunk, shafts) -> List.copyOf(shafts));
        publish(level, Map.copyOf(byChunk));
    }

    private static void publish(ServerLevel level, Map<Long, List<Shaft>> snapshot) {
        ShaftKeepout area = AREAS.get(level);
        if (area != null) {
            area.chunks = snapshot;
        } else if (!snapshot.isEmpty()) {
            area = new ShaftKeepout(snapshot);
            Facilities.projectSpatial(level, ElevatorShafts.class, List.of(new Contribution.Keepout(area)));
            AREAS.put(level, area);
        }
    }

    private static final class ShaftKeepout implements Keepouts.Keepout {

        private volatile Map<Long, List<Shaft>> chunks;

        private ShaftKeepout(Map<Long, List<Shaft>> chunks) {
            this.chunks = chunks;
        }

        @Override
        public boolean forbids(Level level, int x, int y, int z) {
            return forbids(level, level, x, y, z);
        }

        @Override
        public boolean forbids(Level level, BlockGetter context, int x, int y, int z) {
            return forbidden(chunks, context, x, y, z, Set.of());
        }

        @Override
        public Keepouts.Keepout blockingEscapeFrom(Level level, BlockGetter context, BlockPos origin) {
            Map<Long, List<Shaft>> snapshot = chunks;
            Set<UUID> occupied = new HashSet<>();
            long chunk = ChunkPos.asLong(origin.getX() >> 4, origin.getZ() >> 4);
            for (Shaft shaft : snapshot.getOrDefault(chunk, List.of())) {
                if (shaft.contains(origin.getX(), origin.getY(), origin.getZ())) {
                    occupied.add(shaft.vehicle());
                }
            }
            Set<UUID> exempt = Set.copyOf(occupied);
            return (host, x, y, z) -> host == level && forbidden(snapshot, context, x, y, z, exempt);
        }
    }

    private static boolean forbidden(Map<Long, List<Shaft>> chunks, BlockGetter context,
                                     int x, int y, int z, Set<UUID> exempt) {
        for (Shaft shaft : chunks.getOrDefault(ChunkPos.asLong(x >> 4, z >> 4), List.of())) {
            if (!exempt.contains(shaft.vehicle()) && shaft.contains(x, y, z)
                    && !(context instanceof CabinPathRegion cabin && cabin.permits(shaft.vehicle(), x, y, z))) {
                return true;
            }
        }
        return false;
    }
}
