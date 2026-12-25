package io.github.izakyl.folkways.core.store;

import io.github.izakyl.folkways.core.card.api.notice.Line;
import io.github.izakyl.folkways.core.colony.api.Claim;
import io.github.izakyl.folkways.core.colony.api.ClaimRelease;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.ColonyView;
import io.github.izakyl.folkways.core.facility.api.Operations;
import io.github.izakyl.folkways.core.front.api.GhostSource;
import io.github.izakyl.folkways.core.front.api.HoldingKind;
import io.github.izakyl.folkways.core.front.api.Placard;
import io.github.izakyl.folkways.core.inventory.api.InventorySnapshot;
import io.github.izakyl.folkways.core.inventory.api.Stash;
import io.github.izakyl.folkways.core.inventory.api.StoreWorkstations;
import io.github.izakyl.folkways.core.inventory.api.port.StoreAccess;
import io.github.izakyl.folkways.core.inventory.api.port.Usability;
import io.github.izakyl.folkways.core.item.api.BlockNames;
import io.github.izakyl.folkways.core.item.api.Containers;
import io.github.izakyl.folkways.core.store.api.ColonyStores;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

// Offers the colony's work every active store, again whenever one is taken up, suspended, restored or let go.
final class StorePresence implements Claim.Watch, HoldingKind, GhostSource {

    private final Colony colony;

    private final MinecraftServer server;

    private final Set<ResourceKey<Level>> offeredIn = new LinkedHashSet<>();

    StorePresence(Colony colony, MinecraftServer server) {
        this.colony = colony;
        this.server = server;
    }

    @Override
    public void held(Claim holding) {
        offer();
    }

    @Override
    public void released(Claim holding, ClaimRelease why) {
        offer();
    }

    @Override
    public void validityChanged(Claim holding) {
        offer();
    }

    private void offer() {
        Map<ResourceKey<Level>, List<WorldPos>> byDimension = new LinkedHashMap<>();
        for (Claim holding : colony.claims(ColonyStores.ID)) {
            holding.what().singleCell().ifPresent(cell -> cell.level(server).ifPresent(level -> {
                if (!colony.view(level).suspended(holding.id())) {
                    byDimension.computeIfAbsent(level.dimension(), key -> new ArrayList<>()).add(cell);
                }
            }));
        }
        for (ResourceKey<Level> gone : offeredIn) {
            if (!byDimension.containsKey(gone)) {
                colony.stores(ColonyStores.ID, gone, List.of());
            }
        }
        byDimension.forEach((dimension, stores) -> colony.stores(ColonyStores.ID, dimension, stores));
        offeredIn.clear();
        offeredIn.addAll(byDimension.keySet());
    }

    // A store looked at tells what it holds most of.
    @Override
    public List<Line> lines(Held held, ColonyView view) {
        return statusLines(held.site().block(view.level()), view);
    }

    private List<Line> statusLines(BlockPos at, ColonyView view) {
        ServerLevel level = view.level();
        BlockPos anchor = Containers.anchor(level, at);
        if (!view.blocks(ColonyStores.ID).contains(anchor) || StoreAccess.attached(level, anchor)) {
            return List.of();
        }
        Optional<Component> part = usedBy(level, anchor);
        if (part.isPresent()) {
            return List.of(Line.text(part.get()));
        }
        WorldPos where = WorldPos.of(level, anchor);
        var port = StoreAccess.at(level, anchor);
        InventorySnapshot snapshot = colony.inventory().snapshot();
        List<Line> lines = new ArrayList<>();
        Optional<List<WorldPos>> members = port.flatMap(value -> value.proxyMembers());
        if (members.isPresent()) {
            // An access point holds nothing itself: it tells what its members hold together, each counted once.
            if (StoreAccess.usability(level, port.get()) instanceof Usability.Unusable unusable) {
                lines.add(unusable(unusable));
            } else {
                lines.add(Line.text(Component.translatable("folkways.store.proxy.members", members.get().size())));
            }
            Map<Stash, InventorySnapshot.Store> held = new LinkedHashMap<>();
            boolean pending = false;
            for (WorldPos member : members.get()) {
                var store = snapshot.store(member);
                if (store.isPresent() && StoreContents.known(store.get())) {
                    held.putIfAbsent(store.get().stash(), store.get());
                } else {
                    pending = true;
                }
            }
            if (!held.isEmpty() || !pending && StoreAccess.usability(level, port.get()).usable()) {
                lines.add(StoreContents.of(held.values()));
            } else if (pending && StoreAccess.usability(level, port.get()).usable()) {
                lines.add(Line.text(Component.translatable("folkways.settlers.checking_stock")));
            }
            return List.copyOf(lines);
        }
        var observed = snapshot.store(where);
        if (observed.isEmpty() || observed.get().state() != InventorySnapshot.State.OBSERVED) {
            colony.inventory().ensureObserved(Stash.at(where));
        }
        Usability usability = observed.map(InventorySnapshot.Store::usability)
            .or(() -> port.map(value -> StoreAccess.usability(level, value))).orElse(Usability.USABLE);
        if (usability instanceof Usability.Unusable unusable) {
            lines.add(unusable(unusable));
        }
        boolean known = observed.filter(StoreContents::known).isPresent();
        if (known && (usability.usable() || !observed.get().entries().isEmpty())) {
            lines.add(StoreContents.of(List.of(observed.get())));
        } else if (!known && usability.usable()) {
            lines.add(Line.text(Component.translatable("folkways.settlers.checking_stock")));
        }
        for (StoreWorkstations.Capability capability : StoreWorkstations.at(level, anchor)) {
            lines.add(Line.text(Component.translatable("folkways.wares.store_workstation",
                capability.station().getName())));
        }
        return List.copyOf(lines);
    }

    private Optional<Component> usedBy(ServerLevel level, BlockPos at) {
        return StoreAccess.owningPart(level, at).map(id -> {
            Component name = Operations.find(colony, id).map(facility -> facility.shownTitle(colony))
                .orElseGet(() -> Component.translatable("folkways.store.facility"));
            return Component.translatable("folkways.store.used_by", name);
        });
    }

    private static Line unusable(Usability.Unusable unusable) {
        return Line.text(Component.translatable("folkways.store.unusable", unusable.reason())
            .withStyle(ChatFormatting.GRAY));
    }

    // Over every store, a card naming it with what its own look card tells, its box taking in both halves of a double
    // chest.
    @Override
    public List<Placard> placards(ColonyView view) {
        ServerLevel level = view.level();
        List<Placard> placards = new ArrayList<>();
        for (BlockPos anchor : view.blocks(ColonyStores.ID)) {
            if (!level.isLoaded(anchor) || StoreAccess.attached(level, anchor)) {
                continue;
            }
            List<Line> lines = new ArrayList<>();
            lines.add(Line.text(BlockNames.at(level, anchor)));
            lines.addAll(statusLines(anchor, view));
            UUID id = UUID.nameUUIDFromBytes((ColonyStores.ID + "/" + level.dimension().location() + "/"
                + anchor.asLong()).getBytes(StandardCharsets.UTF_8));
            BlockPos other = StoreContent.otherHalf(level, anchor, level.getBlockState(anchor)).orElse(anchor);
            placards.add(new Placard(id, new Placard.Outline.Box(anchor, other), lines));
        }
        return List.copyOf(placards);
    }
}
