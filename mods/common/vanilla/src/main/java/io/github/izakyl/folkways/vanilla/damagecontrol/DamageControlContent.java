package io.github.izakyl.folkways.vanilla.damagecontrol;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.build.api.BuildingCompletion;
import io.github.izakyl.folkways.core.colony.api.ClaimProtection;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Category;
import io.github.izakyl.folkways.core.front.api.Delegation;
import io.github.izakyl.folkways.core.front.api.Enrollment;
import io.github.izakyl.folkways.core.front.api.HoldingKind;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.front.api.Shape;
import io.github.izakyl.folkways.core.vocation.api.Vocation;
import io.github.izakyl.folkways.core.vocation.api.VocationGroup;
import io.github.izakyl.folkways.core.vocation.api.VocationSpec;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import io.github.izakyl.folkways.core.work.support.walk.Legwork;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaConfig;
import java.util.List;
import net.minecraft.resources.ResourceLocation;

public final class DamageControlContent {
    public static final ResourceLocation ID = id("damage_control");
    public static final ResourceLocation EXTINGUISHING = id("extinguishing");
    public static final ResourceLocation REPAIRING = id("repairing");
    public static final ResourceLocation REFILLING = id("refilling");

    private DamageControlContent() {
    }

    private static ResourceLocation id(String path) {
        return PlatformIds.of("folkways_vanilla", path);
    }

    public static Vocation trade() {
        return Vocations.required(ID);
    }

    static void install() {
        ClaimProtection.register((server, colony, cell, block) ->
            colony.service(DamageControlContent.ID, DamageControlPresence.class)
                .filter(presence -> presence.restores(cell, block)).isPresent());
        BuildingCompletion.listen(DamageControlPresence::built);
    }

    public static void declare(Declaring event) {
        // Suppression includes picking up and carrying a connected hose; both legs must be walked.
        Legwork.walkThroughout(EXTINGUISHING);
        event.vocation(new VocationSpec(ID, List.of(), List.of())
            .ordered(200).grouped(VocationGroup.DEFENCE));
        event.colony(ID, scope -> {
            scope.activeWhileHeld(ID);
            DamageControlPresence presence = new DamageControlPresence(scope.colony(), false);
            scope.activated(presence::listen);
            scope.watch(ID, presence);
            scope.share(presence);
            scope.tick(presence::tick);
            scope.closed(presence::closed);
        });
    }

    public static void enroll(Registering event) {
        event.holding(ID, colony -> colony.service(ID, DamageControlPresence.class).map(HoldingKind.class::cast));
        List<Schema.Setting> settings = List.of(flag("extinguish", true),
            flag("repair", true), flag("refill", true));
        event.enrollment(ID, new Enrollment(List.of(new Delegation(ID,
            new Shape.Volume(FolkwaysVanillaConfig.maxDamageControlCells()), new Schema(settings),
            PlatformIds.vanilla("water_bucket")).in(Category.DEFENSE)),
            Schema.none()));
    }

    private static Schema.Setting flag(String key, boolean value) {
        return new Schema.Setting.Flag(key, "folkways.settings.damage_control." + key,
            PlatformIds.vanilla("water_bucket"), value);
    }
}
