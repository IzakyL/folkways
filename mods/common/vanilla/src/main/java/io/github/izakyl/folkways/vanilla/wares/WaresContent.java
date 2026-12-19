package io.github.izakyl.folkways.vanilla.wares;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.effect.Stat;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.facility.api.DefinedFacilities;
import io.github.izakyl.folkways.core.front.api.Delegation;
import io.github.izakyl.folkways.core.front.api.Enrollment;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.front.api.Shape;
import io.github.izakyl.folkways.core.inventory.api.port.StoreAccess;
import io.github.izakyl.folkways.core.item.api.Containers;
import io.github.izakyl.folkways.core.item.api.ItemFilter;
import io.github.izakyl.folkways.core.vocation.api.Vocation;
import io.github.izakyl.folkways.core.vocation.api.VocationGroup;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Workload;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;

public final class WaresContent {

    public static final ResourceLocation LOADING = PlatformIds.of("folkways_vanilla", "loading");

    public static final ResourceLocation UNLOADING = PlatformIds.of("folkways_vanilla", "unloading");

    public static final ResourceLocation CLEARING_STATION = PlatformIds.of("folkways_vanilla", "clearing_station");

    public static final ResourceLocation FUELING = PlatformIds.of("folkways_vanilla", "fueling");

    public static final ResourceLocation ID =
        PlatformIds.of("folkways_vanilla", "wares");

    public static final ResourceLocation STORE =
        PlatformIds.of("folkways_vanilla", "store");

    public static final ResourceLocation STATION =
        PlatformIds.of("folkways_vanilla", "station");

    public static final ResourceLocation CRAFTING = CraftingTrade.CRAFTING;
    public static final String QUICK_HANDS = CraftingTrade.QUICK_HANDS;

    public static final Schema.Setting FUEL = new Schema.Setting.Items(
        "fuel",
        "folkways.settings.fuel",
        PlatformIds.vanilla("coal"),
        List.of(ItemFilter.item(PlatformIds.vanilla("coal")),
            ItemFilter.item(PlatformIds.vanilla("charcoal"))));

    public static final Stat BATCH = CraftingTrade.BATCH;
    public static final Stat REFUND = CraftingTrade.REFUND;
    public static final Stat BYPRODUCT = CraftingTrade.BYPRODUCT;
    public static final Stat FURNACE = CraftingTrade.FURNACE;

    private static final Workload.Haste HASTE = Workload.Haste.of(CRAFTING);

    public static double haste(Worker who) {
        return HASTE.of(who);
    }

    public static void declare(Declaring declaring) {
        declaring.vocation(CraftingTrade.SPEC.ordered(100).grouped(VocationGroup.PROCESSING));
        Stations.declare();
        declaring.refinement(Smelt.SMELTING);
        declaring.colony(ID, scope -> {
            scope.activeWhileHeld(STORE, STATION);
            CraftRecipes recipes = new CraftRecipes(scope.server());
            scope.closed(why -> recipes.closed());
            WaresPresence state = new WaresPresence(scope.colony(), recipes);
            scope.share(state);
            scope.tick(state::tick);
            scope.closed(state::closed);
            scope.watch(STORE, new StorePresence(scope.colony(), scope.server()));
        });
    }

    public static void enroll(Registering registering) {
        registering.ghostSource(ID, colony -> colony.service(ID, WaresPresence.class).map(value -> value));
        for (ResourceLocation delegation : List.of(STORE, STATION)) {
            registering.holding(delegation, colony -> colony.service(ID, WaresPresence.class).map(state -> state));
        }
        registering.enrollment(ID, new Enrollment(
            List.of(new Delegation(STATION, new Shape.Block(Stations::isStation),
                PlatformIds.vanilla("crafting_table")),
                new Delegation(STORE, Shape.Block.fallback(
                    StoreAccess::candidate, Containers::chestAnchor), PlatformIds.vanilla("chest"))),
            new Schema(List.of(FUEL))));
    }

    public static Vocation trade() {
        return Vocations.required(CRAFTING);
    }


    static void coverageChanged(DefinedFacilities.CoverageChanged change) {
        Colonies.all(change.server()).forEach(colony -> colony.service(ID, WaresPresence.class)
            .ifPresent(presence -> presence.refresh(change.server())));
    }

    // A marked double chest is kept at one half and outlined with the other.
    static Optional<BlockPos> otherHalf(BlockGetter level, BlockPos pos, BlockState state) {
        if (!(state.getBlock() instanceof ChestBlock) || state.getValue(ChestBlock.TYPE) == ChestType.SINGLE) {
            return Optional.empty();
        }
        BlockPos other = pos.relative(ChestBlock.getConnectedDirection(state));
        if (level instanceof Level world && !world.isLoaded(other)) {
            return Optional.empty();
        }
        return level.getBlockState(other).is(state.getBlock()) ? Optional.of(other) : Optional.empty();
    }
}
