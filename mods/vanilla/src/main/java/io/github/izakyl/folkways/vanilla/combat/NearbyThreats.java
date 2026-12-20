package io.github.izakyl.folkways.vanilla.combat;

import io.github.izakyl.folkways.core.combat.api.Combatant;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.entity.EntityEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * The physical candidates around a section are common to all observers. Hostility, sight and
 * reports to a colony are decided afresh by the caller, even for two observers in the same tick.
 */
@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.GAME)
public final class NearbyThreats {
    private static final int LIFETIME = 10;
    private static final int ENTITY_MARGIN = 4;
    private static final int LOCAL_SECTIONS = 2;
    private static final Map<ServerLevel, Map<SectionPos, Scan>> LEVELS = new IdentityHashMap<>();

    private record Scan(long tick, int reach, AABB bounds, List<Mob> mobs) {
        boolean expired(long now) {
            return now < tick || now - tick >= LIFETIME;
        }
    }

    private NearbyThreats() {
    }

    public static List<Mob> find(Level level, AABB box, Predicate<Mob> matches) {
        List<Mob> found = new ArrayList<>();
        for (Mob mob : candidates(level, box)) {
            if (inside(level, box, mob) && matches.test(mob)) {
                found.add(mob);
            }
        }
        return found;
    }

    public static boolean any(Level level, AABB box, Predicate<Mob> matches) {
        for (Mob mob : candidates(level, box)) {
            if (inside(level, box, mob) && matches.test(mob)) {
                return true;
            }
        }
        return false;
    }

    private static boolean inside(Level level, AABB box, Mob mob) {
        return !mob.isRemoved() && mob.level() == level && box.intersects(mob.getBoundingBox());
    }

    static List<Mob> candidates(Level level, AABB box) {
        // A replacement combatant can regard additional types as enemies.
        if (!(Combatant.get() instanceof VanillaCombatant)) {
            return level.getEntitiesOfClass(Mob.class, box, mob -> true);
        }
        if (!(level instanceof ServerLevel server) || !server.getServer().isSameThread()) {
            return level.getEntitiesOfClass(Mob.class, box, Threats::potential);
        }
        var scans = LEVELS.computeIfAbsent(server, unused -> new HashMap<>());
        SectionPos center = SectionPos.of(box.getCenter());
        long now = level.getGameTime();
        // Cover every possible origin in the section, plus the four-block entity margin used
        // by Minecraft's section search. A wider observation can serve subsequent smaller ones.
        double radius = Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize())) / 2;
        int reach = Math.max(LOCAL_SECTIONS, (int) Math.ceil((radius + ENTITY_MARGIN) / SectionPos.SECTION_SIZE));
        Scan scan = scans.get(center);
        if (scan == null || scan.reach() < reach || scan.expired(now)) {
            AABB bounds = new AABB(center.minBlockX(), center.minBlockY(), center.minBlockZ(),
                center.maxBlockX() + 1, center.maxBlockY() + 1, center.maxBlockZ() + 1)
                .inflate(reach * SectionPos.SECTION_SIZE);
            scan = new Scan(now, reach, bounds, level.getEntitiesOfClass(Mob.class, bounds, Threats::potential));
            scans.put(center, scan);
        }
        return scan.mobs();
    }

    // A mob already in the scanned sections can move freely within them: each read tests live bounds.
    private static void entering(EntityEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || !(mob.level() instanceof ServerLevel level)) {
            return;
        }
        var scans = LEVELS.get(level);
        if (scans != null && Threats.potential(mob)) {
            var old = event instanceof EntityEvent.EnteringSection move ? move.getOldPos().center() : null;
            scans.values().removeIf(scan -> scan.bounds().contains(mob.position())
                && (old == null || !scan.bounds().contains(old.getX(), old.getY(), old.getZ())));
        }
    }

    @SubscribeEvent
    public static void joined(EntityJoinLevelEvent event) {
        entering(event);
    }

    @SubscribeEvent
    public static void moved(EntityEvent.EnteringSection event) {
        entering(event);
    }

    @SubscribeEvent
    public static void tick(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level && level.getGameTime() % LIFETIME == 0) {
            var scans = LEVELS.get(level);
            if (scans != null) {
                scans.values().removeIf(scan -> scan.expired(level.getGameTime()));
                if (scans.isEmpty()) { LEVELS.remove(level); }
            }
        }
    }

    @SubscribeEvent
    public static void unloaded(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) { LEVELS.remove(level); }
    }

    @SubscribeEvent
    public static void tags(TagsUpdatedEvent event) {
        if (event.getUpdateCause() == TagsUpdatedEvent.UpdateCause.SERVER_DATA_LOAD) { LEVELS.clear(); }
    }
}
