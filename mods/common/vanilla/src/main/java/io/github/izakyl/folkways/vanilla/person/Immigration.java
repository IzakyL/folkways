package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.front.api.Admission;
import io.github.izakyl.folkways.core.front.api.Endorsed;
import io.github.izakyl.folkways.core.front.api.Endorsement;
import io.github.izakyl.folkways.core.card.api.notice.Notice;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaConfig;
import io.github.izakyl.folkways.vanilla.person.living.LivingContent;
import io.github.izakyl.folkways.vanilla.person.living.SettlerNeed;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

final class Immigration implements Admission {

    @Override
    public Optional<Endorsed> answer(Endorsement asked) {
        return Optional.of(asked instanceof Endorsement.Called called
            ? admit(called) : dismiss((Endorsement.Pointed) asked));
    }

    private static Endorsed dismiss(Endorsement.Pointed pointed) {
        if (!pointed.enrolled()) {
            return new Endorsed.Refused(Notice.of(ImmigrationRefusal.NOT_ON_THE_ROSTER));
        }
        // A person who has settled stays: the book strikes no one off the roster.
        return new Endorsed.Refused(Notice.of(ImmigrationRefusal.SETTLED_FOR_GOOD));
    }

    private static Endorsed admit(Endorsement.Called called) {
        if (called.by().isCreative()) {
            ResidentEntity person = spawn(called.view().level(), called.at());
            return person == null ? new Endorsed.Refused(Notice.of(ImmigrationRefusal.NO_ROOM_IN_THE_WORLD))
                : new Endorsed.Joins(person);
        }
        return admit(called.colony(), called.view().level(), called.at(), () -> PersonPresence.retry(called));
    }

    static Endorsed admit(Colony colony, ServerLevel level, BlockPos at, Runnable retry) {
        if (!FolkwaysVanillaConfig.immigrationEnabled()) {
            return new Endorsed.Refused(Notice.of(ImmigrationRefusal.SWITCHED_OFF));
        }
        PersonPresence people = colony.service(PersonContent.ID, PersonPresence.class).orElse(null);
        if (people == null || people.waiting() <= 0) {
            return new Endorsed.Refused(Notice.of(ImmigrationRefusal.NOBODY_WAITING));
        }
        LivingContent.reconcileBeds(colony, level.getServer());
        int heads = PersonPresence.heads(colony);
        for (SettlerNeed need : LivingContent.settlerNeeds(colony, level.getServer(), heads)) {
            if (!need.complete()) {
                colony.inventory().ensureObserved();
                people.retry(retry);
                return new Endorsed.Pending();
            }
            if (!need.met(heads)) {
                return new Endorsed.Refused(need.asRefusal(heads));
            }
        }
        boolean pair = people.waiting() >= 2
            && LivingContent.settlerNeeds(colony, level.getServer(), heads + 1).stream()
                .allMatch(need -> need.met(heads, 2))
            && level.random.nextDouble() < FolkwaysVanillaConfig.familyArrivalChance();
        List<WorldPos> beds = LivingContent.arrivalBeds(colony, level.getServer());
        ResidentEntity person = spawn(level, at);
        if (person == null) {
            return new Endorsed.Refused(Notice.of(ImmigrationRefusal.NO_ROOM_IN_THE_WORLD));
        }
        ResidentEntity relative = pair ? spawn(level, at) : null;
        people.take();
        if (!beds.isEmpty()) {
            LivingContent.arrivalBed(colony, person.id(), beds.get(0));
        }
        if (relative == null) {
            return new Endorsed.Joins(person);
        }
        people.take();
        if (beds.size() >= 2) {
            LivingContent.arrivalBed(colony, relative.id(), beds.get(1));
        }
        ResidentEntity.Family relation = level.random.nextDouble() < FolkwaysVanillaConfig.cousinChance()
            ? ResidentEntity.Family.COUSIN : ResidentEntity.Family.SIBLING;
        person.family(relative.id(), relation);
        relative.family(person.id(), relation);
        return new Endorsed.Joins(List.<Body>of(person, relative));
    }

    private static ResidentEntity spawn(ServerLevel level, BlockPos at) {
        ResidentEntity person = PersonBody.RESIDENT.get().create(level);
        if (person == null) {
            return null;
        }
        person.traits();
        person.moveTo(at.getX() + 0.5D, at.getY(), at.getZ() + 0.5D, 0.0F, 0.0F);
        if (!level.addFreshEntity(person)) {
            person.discard();
            return null;
        }
        return person;
    }
}
