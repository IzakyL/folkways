package io.github.izakyl.folkways.core.shell.warfare;

import com.atsuishio.superbwarfare.block.AircraftCatapultBlock;
import com.atsuishio.superbwarfare.block.CatapultControllerBlock;
import com.atsuishio.superbwarfare.config.server.VehicleConfig;
import com.atsuishio.superbwarfare.entity.misc.CatapultShuttleEntity;
import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.atsuishio.superbwarfare.entity.vehicle.utils.VehicleMotionUtils;
import io.github.izakyl.folkways.core.combat.api.LandingSites;
import io.github.izakyl.folkways.core.world.api.Realm;
import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.api.Interests;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.LinkedHashSet;
import net.minecraftforge.event.TickEvent.LevelTickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Native SW rails and towing; no launch impulse is applied to the aircraft here. */
public final class VehicleCatapults {
    private static final Map<ServerLevel, Map<LandingSites.Site, Cached>> SURVEYS = new HashMap<>();

    private static final long TRACK = Interests.register("vehicle_catapult",
        state -> state.getBlock() instanceof AircraftCatapultBlock
            || state.getBlock() instanceof CatapultControllerBlock);

    static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            var surveys = SURVEYS.remove(level);
            if (surveys != null) {
                surveys.values().forEach(Cached::close);
            }
        }
    }

    static void tick(LevelTickEvent tick) {
        if (tick.phase == net.minecraftforge.event.TickEvent.Phase.END && tick.level instanceof ServerLevel level) {
            var surveys = SURVEYS.get(level);
            if (surveys != null) {
                surveys.values().removeIf(cached -> {
                    if (level.getGameTime() - cached.used < 200) {
                        return false;
                    }
                    cached.close();
                    return true;
                });
                if (surveys.isEmpty()) {
                    SURVEYS.remove(level);
                }
            }
        }
    }

    static void retain(ServerLevel level, List<LandingSites.Site> sites) {
        var surveys = SURVEYS.get(level);
        if (surveys != null) {
            var retained = Set.copyOf(sites);
            surveys.entrySet().removeIf(entry -> {
                if (retained.contains(entry.getKey())) {
                    return false;
                }
                entry.getValue().close();
                return true;
            });
        }
    }

    private static final class Cached {
        final BlockPos threshold;
        final Direction forward;
        final Direction side;
        final Map<Integer, List<LandingSites.Catapult>> lanes = new HashMap<>();
        final Set<Integer> dirty = new HashSet<>();
        final BlockWatch.Handle watch;
        List<LandingSites.Catapult> catapults = List.of();
        long bound = Long.MIN_VALUE;
        long used;

        Cached(ServerLevel level, LandingSites.Site runway, BlockPos threshold) {
            this.threshold = threshold;
            forward = Direction.fromYRot(runway.yaw());
            side = forward.getClockWise();
            Map<SectionPos, Set<Integer>> sections = new HashMap<>();
            Set<BlockPos> cells = new LinkedHashSet<>();
            for (int across = -(int) (runway.width() / 2); across <= runway.width() / 2; across++) {
                dirty.add(across);
                for (int along = -1; along < runway.length(); along++) {
                    BlockPos cell = threshold.relative(forward, along).relative(side, across);
                    cells.add(cell);
                    sections.computeIfAbsent(SectionPos.of(cell), ignored -> new HashSet<>()).add(across);
                }
            }
            watch = BlockWatch.immediate(level, BlockWatch.Shape.cells(cells), TRACK, changes -> {
                for (var change : changes) {
                    if (change.rebuild()) {
                        if (change.section() == null) {
                            sections.values().forEach(dirty::addAll);
                        } else {
                            dirty.addAll(sections.getOrDefault(change.section(), Set.of()));
                        }
                    } else {
                        BlockPos offset = change.cell().subtract(threshold);
                        dirty.add(offset.getX() * side.getStepX() + offset.getZ() * side.getStepZ());
                    }
                }
            });
        }

        void close() {
            watch.close();
        }
    }

    private VehicleCatapults() {
    }

    static List<LandingSites.Catapult> scan(ServerLevel level, LandingSites.Site runway) {
        var surveys = SURVEYS.computeIfAbsent(level, ignored -> new HashMap<>());
        var cached = surveys.get(runway);
        BlockPos threshold = WorldSpaces.storage(level, runway.position()).map(BlockPos::below).orElse(null);
        if (cached != null && !cached.threshold.equals(threshold)) {
            cached.close();
            surveys.remove(runway);
            cached = null;
        }
        if (threshold == null) {
            return List.of();
        }
        if (cached == null && surveys.size() >= 512) {
            surveys.values().forEach(Cached::close);
            surveys.clear();
        }
        if (cached == null) {
            cached = new Cached(level, runway, threshold);
            surveys.put(runway, cached);
        }
        cached.used = level.getGameTime();
        if (!cached.dirty.isEmpty()) {
            for (int across : cached.dirty) {
                cached.lanes.put(across, scanLane(level, runway, cached, across));
            }
            cached.dirty.clear();
            Direction forward = cached.forward;
            Direction side = cached.side;
            cached.catapults = cached.lanes.values().stream().flatMap(List::stream)
                .sorted(Comparator.comparingInt((LandingSites.Catapult rail) -> {
                    BlockPos offset = rail.start().block(level).subtract(threshold);
                    return offset.getX() * forward.getStepX() + offset.getZ() * forward.getStepZ();
                }).thenComparingInt(rail -> {
                    BlockPos offset = rail.start().block(level).subtract(threshold);
                    return offset.getX() * side.getStepX() + offset.getZ() * side.getStepZ();
                })).limit(64).toList();
            cached.bound = Long.MIN_VALUE;
        }
        bind(level, cached);
        return cached.catapults;
    }

    private static List<LandingSites.Catapult> scanLane(ServerLevel level, LandingSites.Site runway,
                                                       Cached cached, int across) {
        List<LandingSites.Catapult> found = new ArrayList<>();
        Direction forward = cached.forward;
        for (int along = 0; along < runway.length(); along++) {
            BlockPos start = cached.threshold.relative(forward, along).relative(cached.side, across);
            if (!level.hasChunkAt(start) || !WorldSpaces.at(level, start).sameRealm(runway.position())) {
                continue;
            }
            var state = level.getBlockState(start);
            if (!(state.getBlock() instanceof AircraftCatapultBlock)
                    || state.getValue(AircraftCatapultBlock.FACING) != forward) {
                continue;
            }
            BlockPos controller = start.relative(forward.getOpposite());
            if (!level.hasChunkAt(controller)) {
                continue;
            }
            var control = level.getBlockState(controller);
            if (!(control.getBlock() instanceof CatapultControllerBlock)
                    || control.getValue(CatapultControllerBlock.FACING) != forward) {
                continue;
            }
            int length = 0;
            while (along + length < runway.length()) {
                BlockPos at = start.relative(forward, length);
                if (!level.hasChunkAt(at)) {
                    break;
                }
                var rail = level.getBlockState(at);
                if (!(rail.getBlock() instanceof AircraftCatapultBlock)
                        || rail.getValue(AircraftCatapultBlock.FACING) != forward
                        || !WorldSpaces.at(level, at).sameRealm(runway.position())) {
                    break;
                }
                length++;
            }
            int power = control.getValue(CatapultControllerBlock.LAUNCH_POWER);
            found.add(new LandingSites.Catapult(WorldSpaces.at(level, start),
                WorldSpaces.at(level, controller), forward.toYRot(), length, power, exitSpeed(length, power)));
        }
        return List.copyOf(found);
    }

    private static void bind(ServerLevel level, Cached cached) {
        if (cached.bound != Long.MIN_VALUE && level.getGameTime() - cached.bound < 40) {
            return;
        }
        cached.bound = level.getGameTime();
        for (var catapult : cached.catapults) {
            var shuttle = shuttle(level, catapult);
            if (shuttle != null) {
                FrameCatapultMotion.bind(shuttle, catapult);
            }
        }
    }

    static double exitSpeed(int length, int power) {
        double speed = 0;
        double position = .5;
        if (power <= 0 || length <= 0) {
            return 0;
        }
        // tick: multiply horizontal velocity by .8, move, then entityInside adds power/50.
        for (int tick = 0; tick < 10000; tick++) {
            speed *= .8;
            position += speed;
            if (position >= length) {
                return speed;
            }
            if (speed < .6 * power) {
                speed += power / 50.0;
            }
        }
        return 0;
    }

    public static double slack(VehicleEntity vehicle) {
        return VehicleMotionUtils.calculateLongestSide(vehicle) + VehicleConfig.TOW_BAR_EXTRA_LENGTH.get() + 1.5;
    }

    static double aircraftExitSpeed(VehicleEntity vehicle, LandingSites.Catapult catapult) {
        return DirectVehicleMotion.runway(vehicle).orElseThrow().launchSpeed(catapult);
    }

    public static double requiredLength(VehicleEntity vehicle, LandingSites.Site site, LandingSites.Catapult catapult) {
        var needs = DirectVehicleMotion.runway(vehicle).orElseThrow();
        double offset = catapult.start().cell().getCenter().subtract(site.position().cell().getCenter())
            .dot(Vec3.directionFromRotation(0, site.yaw()));
        return offset + catapult.length() + needs.takeoff(aircraftExitSpeed(vehicle, catapult));
    }

    static CatapultShuttleEntity shuttle(ServerLevel level, LandingSites.Catapult catapult) {
        Vec3 start = WorldSpaces.world(level, catapult.start()).orElse(null);
        if (start == null) {
            return null;
        }
        var bounds = new AABB(start, start).inflate(catapult.length() + 2);
        return level.getEntitiesOfClass(CatapultShuttleEntity.class, bounds).stream()
            .filter(entity -> {
                Vec3 relative = entity.position().subtract(start);
                Vec3 forward = Vec3.directionFromRotation(0, catapult.yaw());
                if (catapult.start().realm() instanceof Realm.Frame frame) {
                    var space = WorldSpaces.frame(level, frame.structure()).orElseThrow();
                    relative = space.toLocal(entity.position()).subtract(Vec3.atBottomCenterOf(catapult.start().cell()));
                }
                double along = relative.dot(forward);
                return entity.getTowingEntity() == null && Math.abs(relative.y) < 2
                    && relative.subtract(forward.scale(along)).horizontalDistance() < 2;
            }).findFirst().orElse(null);
    }

    public static boolean available(ServerLevel level, LandingSites.Catapult catapult) {
        if (catapult.power() <= 0 || catapult.shuttleExitSpeed() <= 0 || shuttle(level, catapult) == null) {
            return false;
        }
        BlockPos controller = catapult.controller().block(level);
        for (Direction side : Direction.values()) {
            if (level.getBlockState(controller.relative(side)).getBlock() instanceof LeverBlock) {
                return true;
            }
        }
        return false;
    }

    static boolean powered(ServerLevel level, LandingSites.Catapult catapult) {
        var at = WorldSpaces.storage(level, catapult.controller());
        if (at.isEmpty()) {
            return false;
        }
        var controller = level.getBlockState(at.get());
        if (controller.hasProperty(CatapultControllerBlock.POWERED)
            && controller.getValue(CatapultControllerBlock.POWERED)) {
            return true;
        }
        for (Direction side : Direction.values()) {
            var state = level.getBlockState(at.get().relative(side));
            if (state.getBlock() instanceof LeverBlock && state.getValue(BlockStateProperties.POWERED)) {
                return true;
            }
        }
        return false;
    }

    public static boolean trigger(ServerLevel level, LandingSites.Catapult catapult, boolean powered) {
        var resolved = WorldSpaces.storage(level, catapult.controller());
        if (resolved.isEmpty()) {
            return false;
        }
        BlockPos controller = resolved.get();
        boolean found = false;
        // Operate an existing adjacent lever: the native controller observes an actual redstone transition.
        for (Direction side : Direction.values()) {
            BlockPos at = controller.relative(side);
            var state = level.getBlockState(at);
            if (state.getBlock() instanceof LeverBlock) {
                level.setBlockAndUpdate(at, state.setValue(BlockStateProperties.POWERED, powered));
                level.updateNeighborsAt(at, state.getBlock());
                level.updateNeighborsAt(controller, state.getBlock());
                found = true;
            }
        }
        return found;
    }
}
