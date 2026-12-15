package io.github.izakyl.folkways.hostilecamps;

import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.front.engine.authority.ColonyAuthority;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class CampDirector {
    private static final Logger LOGGER = LoggerFactory.getLogger(CampDirector.class);
    private static final int REINFORCEMENT_INTERVAL = 20 * 10;
    private static final int LOOT_TIMEOUT = 20 * 60 * 10;
    private static final int DECAY_BATCH = 64;
    private final MinecraftServer server;
    private final CampsData data;
    private final CampsConfig.Settings config;
    private final Map<ResourceLocation, CampDefinitions.Definition> definitions;
    private final Environment environment;

    interface Environment {
        default boolean active(ServerLevel level, UUID colony) {
            return level.getServer().getPlayerList().getPlayers().stream()
                .anyMatch(player -> player.serverLevel() == level
                    && ColonyAuthority.forColony(player, colony).isPresent());
        }

        default boolean loaded(ServerLevel level, BlockPos pos) {
            return level.hasChunkAt(pos);
        }

        default long time(MinecraftServer server) {
            return server.overworld().getGameTime();
        }

        default RandomSource random(ServerLevel level) {
            return level.getRandom();
        }
    }

    CampDirector(MinecraftServer server, CampsData data, CampsConfig.Settings config,
                 Map<ResourceLocation, CampDefinitions.Definition> definitions,
                 Environment environment) {
        this.server = server;
        this.data = data;
        this.config = config;
        this.definitions = definitions;
        this.environment = environment;
    }

    static CampDirector of(MinecraftServer server) {
        return new CampDirector(server, CampsData.of(server), CampsConfig.current(), CampDefinitions.all(),
            new Environment() { });
    }

    void check(int elapsedTicks) {
        for (CampsData.Camp camp : new ArrayList<>(data.camps.values())) {
            ServerLevel level = server.getLevel(camp.dimension);
            if (level == null) {
                continue;
            }
            if (camp.watch == null) {
                data.watch(level, camp);
            }
            if (camp.status == CampsData.Status.CLEARED) {
                decay(level, camp);
                continue;
            }
            if (Colonies.razed(server, camp.colony) && camp.status != CampsData.Status.DORMANT) {
                camp.status = CampsData.Status.DORMANT;
                data.setDirty();
            }
            boolean gone = !camp.spawners.isEmpty() && camp.spawners.stream().allMatch(pos ->
                environment.loaded(level, pos) && level.hasChunkAt(pos)
                    && (!camp.blocks.containsKey(pos) || !level.getBlockState(pos).is(Blocks.SPAWNER)));
            if (gone) {
                clear(camp);
                continue;
            }
            if (camp.status == CampsData.Status.DORMANT || !permitted(level)) {
                continue;
            }
            CampDefinitions.Definition definition = definitions.get(camp.definition);
            if (definition == null) {
                continue;
            }
            if (camp.status == CampsData.Status.ALERT) {
                long now = environment.time(server);
                if (now >= camp.nextReinforcement && environment.active(level, camp.colony)
                        && CampResponse.reinforce(level, camp, definition, environment.random(level))) {
                    camp.nextReinforcement = now + REINFORCEMENT_INTERVAL;
                    data.setDirty();
                }
                continue;
            }
            if (environment.active(level, camp.colony) && camp.stage < definition.stages().size() - 1) {
                camp.growth += elapsedTicks;
                if (camp.growth >= config.stageTicks()) {
                    long remainder = camp.growth - config.stageTicks();
                    grow(camp);
                    camp.growth = remainder;
                }
                data.setDirty();
            }
            placePending(level, camp, definition);
        }
        if (!config.enabled()) {
            return;
        }
        for (Colony colony : Colonies.all(server)) {
            for (ServerLevel level : server.getAllLevels()) {
                if (spawn(colony, level, false).isPresent()) {
                    break;
                }
            }
        }
    }

    Optional<CampsData.Camp> spawn(Colony colony, ServerLevel level, boolean forced) {
        if (!permitted(level) || Colonies.razed(server, colony.id()) || !environment.active(level, colony.id())
            || (!forced && (colony.residents().size() < config.minResidents()
                || data.cooldowns.getOrDefault(colony.id(), 0L) > environment.time(server)))
            || data.camps.values().stream().filter(camp -> camp.colony.equals(colony.id())
                && (camp.status == CampsData.Status.ACTIVE || camp.status == CampsData.Status.ALERT))
                .count() >= config.campsPerColony()
            || definitions.isEmpty() || config.spawnDistanceMax() < config.spawnDistanceMin()) {
            return Optional.empty();
        }
        Optional<BlockPos> anchor = anchor(level, colony);
        if (anchor.isEmpty()) {
            return Optional.empty();
        }
        RandomSource random = environment.random(level);
        BlockPos at = point(anchor.get(), config.spawnDistanceMin(), config.spawnDistanceMax(), random);
        if (!environment.loaded(level, at) || !level.hasChunkAt(at)) {
            return Optional.empty();
        }
        List<CampDefinitions.Definition> choices = choicesAt(level, at);
        if (choices.isEmpty()) {
            return Optional.empty();
        }
        CampDefinitions.Definition definition = choices.get(random.nextInt(choices.size()));
        List<ResourceLocation> modules = definition.draw(0, random);
        try {
            CampModule module = CampModule.load(level, modules.getFirst(), definition.shallowWater());
            Rotation rotation = Rotation.getRandom(random);
            Optional<CampSites.Site> site = CampSites.find(level, at, module, rotation, Mirror.NONE, 8,
                random, boxes(level), config.minClaimDistance(), pos -> environment.loaded(level, pos),
                box -> {
                    BlockPos origin = origin(module, box, rotation);
                    return inRing(anchor.get(), origin, config.spawnDistanceMin(), config.spawnDistanceMax())
                        && environment.loaded(level, origin) && level.hasChunkAt(origin)
                        && choicesAt(level, origin).contains(definition);
                });
            if (site.isEmpty()) {
                return Optional.empty();
            }
            CampsData.Camp camp = new CampsData.Camp(UUID.randomUUID(), definition.id(), colony.id(),
                level.dimension(), site.get().origin(), environment.time(server));
            place(level, camp, module, site.get(), definition);
            for (int i = 1; i < modules.size(); i++) {
                camp.pending.add(new CampsData.Pending(modules.get(i), 0));
            }
            data.camps.put(camp.id, camp);
            data.setDirty();
            return Optional.of(camp);
        } catch (IllegalArgumentException invalid) {
            LOGGER.warn("Could not spawn camp {}: {}", definition.id(), invalid.getMessage());
            return Optional.empty();
        }
    }

    boolean grow(CampsData.Camp camp) {
        CampDefinitions.Definition definition = definitions.get(camp.definition);
        if (camp.status != CampsData.Status.ACTIVE || definition == null
            || camp.stage >= definition.stages().size() - 1) {
            return false;
        }
        ServerLevel level = server.getLevel(camp.dimension);
        if (level == null || !permitted(level)) {
            return false;
        }
        camp.stage++;
        camp.growth = 0;
        for (var pattern : definition.draw(camp.stage, environment.random(level))) {
            camp.pending.add(new CampsData.Pending(pattern, 0));
        }
        data.setDirty();
        return true;
    }

    boolean clear(CampsData.Camp camp) {
        if (camp.status == CampsData.Status.CLEARED) {
            return false;
        }
        camp.status = CampsData.Status.CLEARED;
        camp.cleared = environment.time(server);
        data.cooldowns.merge(camp.colony, camp.cleared + config.cooldownTicks(), Math::max);
        data.setDirty();
        return true;
    }

    private void decay(ServerLevel level, CampsData.Camp camp) {
        if (environment.time(server) - camp.cleared < LOOT_TIMEOUT) {
            for (var pos : camp.chests) {
                if (!camp.blocks.containsKey(pos)) {
                    continue;
                }
                if (!environment.loaded(level, pos) || !level.hasChunkAt(pos)) {
                    return;
                }
                if (level.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity container
                        && (container.getLootTable() != null || !container.isEmpty())) {
                    return;
                }
            }
        }
        // Take containers first, then dismantle from the roof down. Defer unloaded cells.
        var batch = camp.blocks.keySet().stream()
            .filter(pos -> environment.loaded(level, pos) && level.hasChunkAt(pos))
            .sorted(Comparator.comparing((BlockPos pos) -> camp.chests.contains(pos))
                .thenComparingInt(BlockPos::getY).reversed())
            .limit(DECAY_BATCH).toList();
        for (var pos : batch) {
            var cell = camp.blocks.remove(pos);
            if (cell == null || !level.getBlockState(pos).is(cell.block())) {
                continue;
            }
            if (level.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity container) {
                container.setLootTable(null);
                container.clearContent();
            }
            level.setBlock(pos, cell.terrain(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
        }
        if (camp.blocks.isEmpty()) {
            camp.watch.close();
            data.camps.remove(camp.id);
        }
        if (!batch.isEmpty() || camp.blocks.isEmpty()) {
            data.setDirty();
        }
    }

    private void placePending(ServerLevel level, CampsData.Camp camp, CampDefinitions.Definition definition) {
        if (camp.pending.isEmpty()) {
            return;
        }
        CampsData.Pending pending = camp.pending.getFirst();
        RandomSource random = environment.random(level);
        BlockPos at = point(camp.core, definition.minRadius(), definition.maxRadius(), random);
        boolean[] unloaded = {false};
        Predicate<BlockPos> loaded = pos -> {
            boolean present = environment.loaded(level, pos) && level.hasChunkAt(pos);
            unloaded[0] |= !present;
            return present;
        };
        if (!loaded.test(at)) {
            return;
        }
        try {
            CampModule module = CampModule.load(level, pending.pattern(), definition.shallowWater());
            Rotation rotation = Rotation.getRandom(random);
            Optional<CampSites.Site> site = CampSites.find(level, at, module, rotation, Mirror.NONE, 6,
                random, boxes(level), config.minClaimDistance(), loaded,
                box -> inRing(camp.core, origin(module, box, rotation), definition.minRadius(), definition.maxRadius()));
            if (site.isPresent()) {
                place(level, camp, module, site.get(), definition);
                camp.pending.removeFirst();
                data.setDirty();
                return;
            }
        } catch (IllegalArgumentException invalid) {
            LOGGER.warn("Could not load pending camp module {}: {}", pending.pattern(), invalid.getMessage());
        }
        if (unloaded[0]) {
            return;
        }
        int failures = pending.failures() + 1;
        if (failures > config.maxPendingAttempts()) {
            camp.pending.removeFirst();
            LOGGER.warn("Discarded camp {} module {} after {} failed attempts", camp.id, pending.pattern(), failures);
        } else {
            camp.pending.set(0, new CampsData.Pending(pending.pattern(), failures));
        }
        data.setDirty();
    }

    void place(ServerLevel level, CampsData.Camp camp, CampModule module, CampSites.Site site,
            CampDefinitions.Definition definition) {
        CampPlacer.Placed placed = CampPlacer.place(level, module, site, definition, camp.blocks);
        camp.modules.add(new CampsData.Module(module.pattern(), site.origin(), site.rotation(), site.mirror(),
            placed.boundingBox()));
        camp.spawners.addAll(placed.spawners());
        camp.chests.addAll(placed.lootContainers());
        data.watch(level, camp);
    }

    private List<BoundingBox> boxes(ServerLevel level) {
        return data.camps.values().stream().filter(camp -> camp.dimension.equals(level.dimension()))
            .flatMap(camp -> camp.modules.stream()).map(CampsData.Module::box).toList();
    }

    private boolean permitted(ServerLevel level) {
        return config.enabled() && level.getDifficulty() != Difficulty.PEACEFUL
            && level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING);
    }

    private static Optional<BlockPos> anchor(ServerLevel level, Colony colony) {
        Set<BlockPos> cells = new HashSet<>();
        for (var claim : colony.claims()) {
            var positions = claim.what() instanceof Claimed.Area area ? area.covered() : claim.what().cells();
            for (var cell : positions) {
                WorldSpaces.storage(level, cell).ifPresent(cells::add);
            }
        }
        if (cells.isEmpty()) {
            return Optional.empty();
        }
        double x = 0;
        double z = 0;
        for (BlockPos cell : cells) {
            x += cell.getX();
            z += cell.getZ();
        }
        return Optional.of(BlockPos.containing(x / cells.size(), 0, z / cells.size()));
    }

    private static BlockPos point(BlockPos center, int min, int max, RandomSource random) {
        double angle = random.nextDouble() * Math.PI * 2;
        double distance = min + random.nextDouble() * (max - min);
        return center.offset((int) Math.round(Math.cos(angle) * distance), 0,
            (int) Math.round(Math.sin(angle) * distance));
    }

    private List<CampDefinitions.Definition> choicesAt(ServerLevel level, BlockPos pos) {
        return CampDefinitions.forBiome(definitions,
            level.getBiome(pos.atY(CampSites.groundY(level, pos.getX(), pos.getZ()))));
    }

    private static BlockPos origin(CampModule module, BoundingBox box, Rotation rotation) {
        BoundingBox local = module.bounds(BlockPos.ZERO, rotation, Mirror.NONE);
        return new BlockPos(box.minX() - local.minX(), box.minY(), box.minZ() - local.minZ());
    }

    private static boolean inRing(BlockPos center, BlockPos origin, int min, int max) {
        double dx = (double) origin.getX() - center.getX();
        double dz = (double) origin.getZ() - center.getZ();
        double distance = dx * dx + dz * dz;
        return distance >= (double) min * min && distance <= (double) max * max;
    }
}
