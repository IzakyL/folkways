package io.github.izakyl.folkways.vanilla.person.ambient;

import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * Residents who only look alive, for a place an add-on keeps account of by itself. They walk, work, sleep and defend
 * themselves, but belong to no colony and cannot join one, so nothing plans for them, feeds them or counts them.
 *
 * <p>They are never saved: the add-on puts them out when their place loads and discards them when it stops ticking.
 * Only a death is real, reported to the add-on through {@link AmbientLife#died}. They leave nothing behind.
 */
public final class AmbientResidents {

    private AmbientResidents() {
    }

    /**
     * Puts one out. The same id gives the same name and look every time. Whatever weapon it should defend itself with
     * goes into its pack afterwards; without one it runs.
     *
     * @return empty if an entity with that id is there already or the level turns it away
     */
    public static Optional<ResidentEntity> spawn(ServerLevel level, Vec3 at, UUID id, AmbientLife life) {
        ResidentEntity resident = PersonBody.RESIDENT.get().create(level);
        if (resident == null || level.getEntity(id) != null) {
            return Optional.empty();
        }
        resident.setUUID(id);
        resident.moveTo(at.x, at.y, at.z, level.random.nextFloat() * 360, 0);
        resident.ambient(life);
        return level.addFreshEntity(resident) ? Optional.of(resident) : Optional.empty();
    }

    /** Called by the resident once. Returns the action to interrupt a scene when the resident leaves play. */
    public static Runnable install(ResidentEntity resident, AmbientLife life) {
        AmbientRoutine routine = new AmbientRoutine(resident, life);
        resident.goalSelector.addGoal(2, new AmbientDefence(resident));
        resident.goalSelector.addGoal(3, routine);
        return routine::interrupt;
    }
}
