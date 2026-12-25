package io.github.izakyl.folkways.core.store;

import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Delegation;
import io.github.izakyl.folkways.core.front.api.Enrollment;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.front.api.Shape;
import io.github.izakyl.folkways.core.front.api.ui.RegisteringUi;
import io.github.izakyl.folkways.core.inventory.api.port.StoreAccess;
import io.github.izakyl.folkways.core.item.api.Containers;
import io.github.izakyl.folkways.core.store.api.ColonyStores;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.neoforged.bus.api.IEventBus;

/** Registers containers as a colony's stores. What is made from their goods is up to the gameplay modules. */
public final class StoreContent {

    private StoreContent() {
    }

    public static void install(IEventBus modBus) {
        modBus.addListener(Declaring.class, StoreContent::declare);
        modBus.addListener(Registering.class, StoreContent::enroll);
        modBus.addListener(RegisteringUi.class, event -> event.outline(StoreContent::otherHalf));
    }

    private static void declare(Declaring declaring) {
        // Works only when a store changes, so it needs no gate to stay idle.
        declaring.colony(ColonyStores.ID, scope -> {
            StorePresence state = new StorePresence(scope.colony(), scope.server());
            scope.share(state);
            scope.watch(ColonyStores.ID, state);
        });
    }

    private static void enroll(Registering registering) {
        registering.ghostSource(ColonyStores.ID,
            colony -> colony.service(ColonyStores.ID, StorePresence.class).map(state -> state));
        registering.holding(ColonyStores.ID,
            colony -> colony.service(ColonyStores.ID, StorePresence.class).map(state -> state));
        registering.enrollment(ColonyStores.ID, new Enrollment(List.of(new Delegation(ColonyStores.ID,
            Shape.Block.fallback(StoreAccess::candidate, Containers::chestAnchor),
            ResourceLocation.withDefaultNamespace("chest")))));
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
