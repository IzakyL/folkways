package io.github.izakyl.folkways.vanilla.combat;

import io.github.izakyl.folkways.core.combat.api.Combatant;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.GAME)
final class ThreatIndex {
    private static final Map<ServerLevel, ThreatIndex> LEVELS = new IdentityHashMap<>();

    // A cancelled join may never have a matching leave. Only the world should keep a mob alive.
    private final Set<Mob> mobs = Collections.newSetFromMap(new WeakHashMap<>());

    private ThreatIndex(ServerLevel level) {
        level.getAllEntities().forEach(this::add);
    }

    private void add(Entity entity) {
        if (entity instanceof Mob mob && Threats.potential(mob)) {
            mobs.add(mob);
        }
    }

    static Iterable<Mob> candidates(ServerLevel level) {
        return LEVELS.computeIfAbsent(level, ThreatIndex::new).mobs;
    }

    static Iterable<Mob> candidates(Level level, AABB box) {
        // Replacement combatants can regard additional types as enemies.
        if (!(Combatant.get() instanceof VanillaCombatant)) {
            return level.getEntitiesOfClass(Mob.class, box, mob -> true);
        }
        if (!(level instanceof ServerLevel server) || !server.getServer().isSameThread()) {
            return level.getEntitiesOfClass(Mob.class, box, Threats::potential);
        }
        return candidates(server);
    }

    static boolean loaded(Level level, Mob mob) {
        return !mob.isRemoved() && mob.level() == level && level.getEntity(mob.getId()) == mob;
    }

    @SubscribeEvent
    public static void joined(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        ThreatIndex index = LEVELS.get(level);
        if (index != null) {
            index.add(event.getEntity());
        }
    }

    @SubscribeEvent
    public static void left(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        ThreatIndex index = LEVELS.get(level);
        if (index != null) {
            index.mobs.remove(event.getEntity());
        }
    }

    @SubscribeEvent
    public static void unloaded(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            LEVELS.remove(level);
        }
    }

    @SubscribeEvent
    public static void tags(TagsUpdatedEvent event) {
        if (event.getUpdateCause() == TagsUpdatedEvent.UpdateCause.SERVER_DATA_LOAD) {
            LEVELS.clear();
        }
    }
}
