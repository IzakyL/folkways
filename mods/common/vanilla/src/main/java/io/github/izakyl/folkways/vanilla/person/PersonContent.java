package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.extension.api.Relating;
import io.github.izakyl.folkways.core.front.api.ColonyPanel;
import io.github.izakyl.folkways.core.front.api.Enrollment;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.front.api.ui.Bay;
import io.github.izakyl.folkways.core.front.api.ui.Editor;
import io.github.izakyl.folkways.core.front.api.ui.RegisteringUi;
import io.github.izakyl.folkways.core.resident.api.Participation;
import io.github.izakyl.folkways.core.resident.api.Stake;
import io.github.izakyl.folkways.core.travel.api.Passages;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import io.github.izakyl.folkways.vanilla.person.fear.FearContent;
import io.github.izakyl.folkways.vanilla.person.living.Housing;
import io.github.izakyl.folkways.vanilla.person.living.LivingContent;
import io.github.izakyl.folkways.vanilla.person.living.LivingInlay;
import io.github.izakyl.folkways.vanilla.person.look.LookPool;
import io.github.izakyl.folkways.vanilla.person.look.LooksPage;
import io.github.izakyl.folkways.vanilla.person.name.NamesPage;
import io.github.izakyl.folkways.vanilla.person.ride.Riding;
import io.github.izakyl.folkways.vanilla.person.walk.BreathingPresence;
import io.github.izakyl.folkways.vanilla.person.walk.Walking;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

public final class PersonContent {

    public static final ResourceLocation ID =
        PlatformIds.of("folkways_vanilla", "person");

    private static final ResourceLocation WORK_DEFAULTS =
        PlatformIds.of("folkways_vanilla", "work_defaults");
    private static final ResourceLocation NAMES = PlatformIds.of("folkways_vanilla", "names");
    private static final ResourceLocation LOOKS = PlatformIds.of("folkways_vanilla", "looks");

    public static void declare(Declaring declaring) {
        declaring.locomotion(Walking.INSTANCE);
        declaring.locomotion(Riding.INSTANCE);
        declaring.colony(ID, scope -> {
            PersonPresence state = new PersonPresence(scope.colony());
            scope.share(state);
            scope.tick(state::tick);
        });
        PersonBody.declare(declaring);
        LivingContent.declare(declaring);
        FearContent.declare(declaring);
        BreathingPresence.declare(declaring);
    }

    public static void enroll(Registering registering) {
        registering.panel(ID, colony -> colony.service(ID, PersonPresence.class).map(ColonyPanel.class::cast));
        registering.enrollment(ID,
            new Enrollment(List.of(), Schema.none()));
        registering.admission(ID, PersonBody.ID, new Immigration());
        LivingContent.enroll(registering);
    }

    static void addUrges(Map<Stake, Participation> rows) {
        for (String urge : List.of("living", "fear", "breathing", "patrol", "sentry_posts", "damage_control")) {
            rows.put(Stake.urge(PlatformIds.of("folkways_vanilla", urge)), Participation.ALWAYS);
        }
    }

    public static void relate(Relating relating) {
        for (ResourceLocation trade : Vocations.ids()) {
            relating.defaultParticipation(PersonBody.ID, Stake.vocation(trade), Participation.OPTIONAL);
        }
        for (ResourceLocation way : Passages.ids()) {
            relating.defaultParticipation(PersonBody.ID, Stake.passage(way), Participation.OPTIONAL);
        }
    }

    static void editors(RegisteringUi event) {
        event.inlay(Bay.RESIDENT, LookPool.OWNER, PersonInlay::new);
        event.inlay(Bay.RESIDENT, LivingContent.ID, LivingInlay::new);
        event.outline(Housing::pillow);
        event.editor(ColonyPanel.Page.RESIDENTS, new Editor(WORK_DEFAULTS, "folkways.tab.work_defaults",
            PlatformIds.vanilla("iron_pickaxe"), 420, 260, WorkDefaultsPage::new));
        event.editor(ColonyPanel.Page.RESIDENTS, new Editor(NAMES, "folkways.tab.names",
            PlatformIds.vanilla("name_tag"), NamesPage::new));
        event.editor(ColonyPanel.Page.RESIDENTS, new Editor(LOOKS, "folkways.tab.looks",
            PlatformIds.vanilla("player_head"), LooksPage::new));
    }
}
