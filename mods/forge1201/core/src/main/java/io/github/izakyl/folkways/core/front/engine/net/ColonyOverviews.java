package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.card.api.notice.Line;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.ColonyView;
import io.github.izakyl.folkways.core.front.api.Ghost;
import io.github.izakyl.folkways.core.front.engine.Enrollments;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyLooks;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.world.api.Fields;
import io.github.izakyl.folkways.core.world.api.HousingRooms;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.TickEvent.ServerTickEvent;

/** Shared short-lived snapshots; player-relative selection stays outside the shared cache. */
@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID)
public final class ColonyOverviews {

    private static final Map<ServerLevel, Map<UUID, Cached>> BY_LEVEL = new HashMap<>();
    private static final Map<ServerPlayer, Map<UUID, CompoundTag>> SENT = new WeakHashMap<>();
    private static final Map<ServerPlayer, Set<UUID>> UNAVAILABLE = new WeakHashMap<>();
    private static final long OVERVIEW_TICKS = 20;
    private static final long LOOK_TICKS = 10;
    private static final int CLEANUP_INTERVAL_TICKS = 20;
    private static final long CACHE_RETENTION_TICKS = 100;
    /** A field's samples: the least step between them, and how many steps out from the centre they reach at most. */
    private static final int FIELD_STEP = 2;
    private static final int FIELD_SIDE = 12;
    /** How far out a field is sampled: about the player from their own eyes, and the most from above. */
    private static final int FIELD_REACH_MIN = 8;
    private static final int FIELD_REACH_MAX = 64;
    /** How far from the player the view from above can look, as its camera's own ray reaches. */
    private static final int FOCUS_RANGE = 160;

    private static final class Cached {
        long overviewAt = Long.MIN_VALUE;
        ColonyOverviewPacket overview;
        long looksAt = Long.MIN_VALUE;
        List<ColonyView> views;
        final Map<UUID, LookLines> looks = new HashMap<>();
    }

    private ColonyOverviews() {
    }

    private static Cached cached(ServerLevel level, Colony colony) {
        var colonies = BY_LEVEL.computeIfAbsent(level, ignored -> new HashMap<>());
        return colonies.computeIfAbsent(colony.id(), ignored -> new Cached());
    }

    static ColonyOverviewPacket requested(ServerPlayer player, Colony colony, boolean recipesNeeded,
            List<UUID> unavailable) {
        UNAVAILABLE.put(player, Set.copyOf(unavailable));
        if (recipesNeeded) {
            SENT.remove(player);
        }
        return of(player, colony);
    }

    static ColonyOverviewPacket of(ServerPlayer player, Colony colony) {
        ServerLevel level = player.serverLevel();
        Cached cached = cached(level, colony);
        long now = level.getGameTime();
        if (cached.overview == null || now < cached.overviewAt || now - cached.overviewAt >= OVERVIEW_TICKS) {
            cached.overview = FolkwaysUiNetworkEvents.buildOverview(level, colony);
            cached.overviewAt = now;
        }
        var common = cached.overview;
        var near = player.blockPosition();
        var unavailable = UNAVAILABLE.getOrDefault(player, Set.of());
        var ghosts = new ArrayList<>(common.ghosts().stream()
            .filter(ghost -> ghost.order().filter(unavailable::contains).isEmpty()).toList());
        if (!unavailable.isEmpty()) {
            for (var source : Enrollments.ghostSource(colony).values()) {
                ghosts.addAll(source.payloadGhosts(colony.view(level), unavailable,
                    ColonyOverviewPacket.MAX_GHOSTS, near));
            }
            ghosts = new ArrayList<>(Ghost.limited(ghosts,
                ColonyOverviewPacket.MAX_GHOSTS, near));
        }
        if (ghosts.size() > ColonyOverviewPacket.MAX_GHOSTS) {
            ghosts.sort(Comparator.comparingDouble(ghost -> ghost.pos().distSqr(near)));
            ghosts.subList(ColonyOverviewPacket.MAX_GHOSTS, ghosts.size()).clear();
        }
        var placards = new ArrayList<>(common.placards());
        placards.sort(Comparator.comparingDouble(placard ->
            FolkwaysUiNetworkEvents.corner(placard.outline()).distSqr(near)));
        return new ColonyOverviewPacket(common.members(), common.zones(), List.copyOf(ghosts), common.paths(),
            common.notes(), placards, changed(player, common.recipes()));
    }

    private static List<CompoundTag> changed(ServerPlayer player, List<CompoundTag> recipes) {
        var before = SENT.getOrDefault(player, Map.of());
        Map<UUID, CompoundTag> now = new HashMap<>();
        var changed = new ArrayList<CompoundTag>();
        for (var recipe : recipes) {
            UUID order = recipe.getUUID("order");
            now.put(order, recipe);
            if (!recipe.equals(before.get(order))) {
                changed.add(recipe);
            }
        }
        SENT.put(player, now);
        return List.copyOf(changed);
    }

    // Explicit edits must be visible immediately, including to other viewers of this colony.
    static ColonyOverviewPacket fresh(ServerPlayer player, Colony colony) {
        forget(colony.id());
        return of(player, colony);
    }

    public static void forget(UUID colony) {
        for (var colonies : BY_LEVEL.values()) {
            colonies.remove(colony);
        }
    }

    static LookAtSnapshotPacket looks(ServerPlayer player, Colony colony, Optional<BlockPos> cell, int field,
            Optional<BlockPos> focus, int reach) {
        ServerLevel level = player.serverLevel();
        Cached cached = cached(level, colony);
        refreshViews(cached, colony, level);
        List<LookLines> selected = new ArrayList<>();
        for (var body : ColonyLooks.nearest(level, colony, player, LookLines.MAX_RESIDENTS)) {
            selected.add(cached.looks.computeIfAbsent(body.id(), ignored ->
                new LookLines(body.mob().getId(), ColonyLooks.of(colony, body, cached.views))));
        }
        List<Line> lines = List.of();
        var room = cell.flatMap(pos -> HousingRooms.card(level, pos));
        if (room.isPresent()) {
            List<Line> details = new ArrayList<>(lines);
            var card = room.get().room();
            details.add(Line.text(card.title()));
            details.add(Line.text(card.scores()));
            details.add(Line.text(card.advice()));
            lines = List.copyOf(details);
        }
        List<LookAtSnapshotPacket.Sample> samples = new ArrayList<>();
        var kinds = Fields.all();
        int step = FIELD_STEP;
        if (field >= 0 && field < kinds.size()) {
            // From above, the samples cover the ground the camera looks at, as far as it takes in; the focus is the
            // client's word, so it is kept within the camera's own reach of the player.
            BlockPos center = focus.map(at -> near(player.blockPosition(), at)).orElseGet(player::blockPosition);
            int radius = focus.isPresent() ? net.minecraft.util.Mth.clamp(reach, FIELD_REACH_MIN, FIELD_REACH_MAX) : FIELD_REACH_MIN;
            // At most 25 by 25 samples: the step grows with the ground covered.
            step = Math.max(FIELD_STEP, -Math.floorDiv(-radius, FIELD_SIDE));
            int across = radius / step;
            for (int x = -across; x <= across; x++) {
                for (int z = -across; z <= across; z++) {
                    BlockPos at = center.offset(x * step, 0, z * step);
                    if (focus.isPresent() && level.isLoaded(at)) {
                        at = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, at);
                    }
                    if (level.isLoaded(at)) {
                        samples.add(new LookAtSnapshotPacket.Sample(at,
                            (float) Fields.value(level, kinds.get(field), at)));
                    }
                }
            }
        }
        return new LookAtSnapshotPacket(List.copyOf(selected), cell, lines, samples, field, step);
    }

    // A focus farther off than the view from above can look is drawn back toward the player, level with them.
    static BlockPos near(BlockPos player, BlockPos focus) {
        double dx = focus.getX() - player.getX();
        double dz = focus.getZ() - player.getZ();
        double off = Math.sqrt(dx * dx + dz * dz);
        BlockPos at = off <= FOCUS_RANGE ? focus : BlockPos.containing(player.getX() + dx * FOCUS_RANGE / off,
            focus.getY(), player.getZ() + dz * FOCUS_RANGE / off);
        return new BlockPos(at.getX(), net.minecraft.util.Mth.clamp(at.getY(), player.getY() - FOCUS_RANGE, player.getY() + FOCUS_RANGE),
            at.getZ());
    }

    static LookLines looks(ServerLevel level, Colony colony, Body body) {
        Cached cached = cached(level, colony);
        refreshViews(cached, colony, level);
        return cached.looks.computeIfAbsent(body.id(), ignored ->
            new LookLines(body.mob().getId(), ColonyLooks.of(colony, body, cached.views)));
    }

    private static void refreshViews(Cached cached, Colony colony, ServerLevel level) {
        long now = level.getGameTime();
        if (cached.views == null || now < cached.looksAt || now - cached.looksAt >= LOOK_TICKS) {
            cached.views = colony.views(level.getServer());
            cached.looks.clear();
            cached.looksAt = now;
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        // Views can also reference other dimensions of this server.
        if (event.getLevel() instanceof ServerLevel) {
            BY_LEVEL.clear();
        }
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent event) {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END || event.getServer().getTickCount() % CLEANUP_INTERVAL_TICKS != 0) {
            return;
        }
        BY_LEVEL.entrySet().removeIf(entry -> {
            long now = entry.getKey().getGameTime();
            entry.getValue().values().removeIf(old -> {
                return (old.overview == null || now - old.overviewAt >= CACHE_RETENTION_TICKS)
                    && (old.views == null || now - old.looksAt >= CACHE_RETENTION_TICKS);
            });
            return entry.getValue().isEmpty();
        });
    }

    public static void forgetServer() {
        BY_LEVEL.clear();
        SENT.clear();
        UNAVAILABLE.clear();
    }
}
