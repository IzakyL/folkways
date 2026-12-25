package io.github.izakyl.folkways.vanilla.groundwork;

import io.github.izakyl.folkways.core.build.DistrictPreparation;
import io.github.izakyl.folkways.core.front.engine.colony.ZoneDrafts;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.vocation.api.Vocation;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.front.api.Category;
import io.github.izakyl.folkways.core.front.api.Delegation;
import io.github.izakyl.folkways.core.front.api.Enrollment;
import io.github.izakyl.folkways.core.front.api.HoldingKind;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.front.api.Shape;
import io.github.izakyl.folkways.core.work.support.walk.Legwork;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaConfig;
import java.util.List;
import net.minecraft.resources.ResourceLocation;

// Clearing and filling become build orders; the other settings ask farmers and haulers to tend the zone.
public final class GroundworkContent {

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "groundwork");

    public static final ResourceLocation ZONE = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "ground");

    // Which work the zone does, a switch for each, and what a fill lays. A new zone clears.
    public static final String CLEAR = "clear";
    public static final String FILL = "fill";
    public static final String WEED = "weed";
    // Weeding pulls the grass; the flowers, often planted on purpose, only when the zone says so.
    public static final String FLOWERS = "flowers";
    public static final String FELL = "fell";
    public static final String HAUL = "haul";
    public static final String FORAGE = "forage";
    public static final String BLOCK = "block";

    public static final ResourceLocation WEEDING = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "weeding");
    public static final ResourceLocation FELLING = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "felling");
    public static final ResourceLocation PICKING_UP = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "picking_up");
    public static final ResourceLocation FORAGING = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "foraging");

    static final int CELL_TICKS = 10;
    static final int BREAK_TICKS = 10;
    static final int TICKS_PER_HARDNESS = 6;
    static final int MOST_BREAK_TICKS = 80;

    static final int FELL_TICKS_PER_LOG = 12;
    static final int FELL_TICKS_PER_LEAF = 2;

    private GroundworkContent() {
    }

    public static void declare(Declaring declaring) {
        Legwork.practises(PICKING_UP, Vocations.HAULING);
        declaring.colony(ID, scope -> {
            scope.activeWhileHeld(ZONE);
            DistrictPreparation.activate(scope);
            GroundPresence state = new GroundPresence(scope.colony());
            scope.share(state);
            scope.tick(state::tick);
            scope.closed(state::closed);
        });
    }

    public static void enroll(Registering registering) {
        ZoneDrafts.demolition(ZONE, settings -> settings.flag(CLEAR) && !settings.flag(FILL));
        registering.holding(ZONE,
            colony -> colony.service(ID, GroundPresence.class).map(HoldingKind.class::cast));
        registering.enrollment(ID, new Enrollment(List.of(new Delegation(ZONE,
            new Shape.Volume(FolkwaysVanillaConfig.maxGroundworkCells()),
            new Schema(List.of(
                work(CLEAR, "iron_pickaxe", true),
                work(FILL, "dirt", false),
                work(WEED, "short_grass", false),
                work(FLOWERS, "poppy", false),
                work(FELL, "iron_axe", false),
                work(HAUL, "chest", false),
                work(FORAGE, "sweet_berries", false),
                Schema.Setting.Items.oneBlock(BLOCK, "folkways.settings.fill_block", icon("dirt"), icon("dirt")))),
            icon("iron_shovel")).in(Category.CONSTRUCTION))));
    }

    private static final Workload.Haste HAULING_HASTE = Workload.Haste.of(Vocations.HAULING);

    static double haulingHaste(Worker who) {
        return HAULING_HASTE.of(who);
    }

    static Vocation hauling() {
        return Vocations.required(Vocations.HAULING);
    }

    // Work done in one go takes longer the more of it there is, but less and less so.
    static int ticksFor(int unit, double amount) {
        return Math.max(1, (int) Math.round(unit * Math.log1p(amount) / Math.log(2)));
    }

    private static Schema.Setting work(String key, String icon, boolean byDefault) {
        return new Schema.Setting.Flag(key, "folkways.settings.ground." + key, icon(icon), byDefault);
    }

    private static ResourceLocation icon(String item) {
        return ResourceLocation.withDefaultNamespace(item);
    }
}
