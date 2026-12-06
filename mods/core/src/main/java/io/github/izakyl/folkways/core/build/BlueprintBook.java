package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.base.persist.Entries;
import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.FolkwaysConfig;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

public final class BlueprintBook {

    private static final String TAG_BLUEPRINTS = "blueprints";
    private static final String TAG_BUILD_ORDERS = "buildOrders";
    private static final String TAG_SINGLE_USE = "singleUse";

    static int maxCaptureBlocks() {
        return FolkwaysConfig.maxBuildCells();
    }

    static final int MAX_FILED_BLUEPRINTS = 64;

    static final int MAX_BUILD_ORDERS = 64;

    private final Map<UUID, Blueprint> blueprints = new LinkedHashMap<>();
    // Drawings made for one order stay only until that order ends.
    private final Set<UUID> singleUse = new HashSet<>();

    private final Map<UUID, BlueprintBuildOrder> orders = new LinkedHashMap<>();
    private Runnable dirty = () -> {
    };

    void reportChangesTo(Runnable listener) {
        this.dirty = listener;
    }

    void add(ServerLevel level, Blueprint blueprint) {
        file(blueprint.confirm(level));
    }

    // A synthetic drawing is agreed by its caller, without a schematic printer pass.
    void addConfirmed(Blueprint blueprint) {
        if (!blueprint.confirmed()) {
            throw new IllegalArgumentException("a synthetic drawing must already be confirmed");
        }
        file(blueprint);
    }

    private void file(Blueprint blueprint) {
        blueprints.put(blueprint.id(), blueprint);
        forgetOldestUnused();
        dirty.run();
    }

    boolean full() {
        return orders.size() >= MAX_BUILD_ORDERS;
    }

    boolean isSingleUse(UUID blueprint) {
        return singleUse.contains(blueprint);
    }

    void singleUse(UUID blueprint) {
        singleUse.add(blueprint);
    }

    private void forgetOldestUnused() {
        if (blueprints.size() - singleUse.size() <= MAX_FILED_BLUEPRINTS) {
            return;
        }
        Set<UUID> building = new HashSet<>();
        for (BlueprintBuildOrder order : orders.values()) {
            building.add(order.blueprintId());
        }
        List<Blueprint> droppable = blueprints.values().stream()
            .filter(blueprint -> !singleUse.contains(blueprint.id()) && !building.contains(blueprint.id()))
            .sorted(Comparator.comparingLong(Blueprint::createdGameTime))
            .toList();
        for (Blueprint oldest : droppable) {
            if (blueprints.size() - singleUse.size() <= MAX_FILED_BLUEPRINTS) {
                return;
            }
            blueprints.remove(oldest.id());
        }
    }

    Optional<BlueprintBuildOrder> place(ServerLevel level, UUID blueprintId, String name, BlockPos anchor,
            Optional<UUID> playerId, String playerName, long createdGameTime) {
        Blueprint chosen = blueprints.get(blueprintId);
        if (chosen == null || full()) {
            return Optional.empty();
        }
        return Optional.of(record(BlueprintBuildOrder.create(chosen.id(), name,
            WorldPos.of(level, anchor), playerId, playerName, createdGameTime)));
    }

    BlueprintBuildOrder placeDistrict(Blueprint blueprint, String name, WorldPos anchor, long now) {
        return placeOnce(blueprint, name, anchor, Optional.empty(), "", now);
    }

    BlueprintBuildOrder placeOnce(Blueprint blueprint, String name, WorldPos anchor, Optional<UUID> player,
            String playerName, long now) {
        singleUse(blueprint.id());
        addConfirmed(blueprint);
        return record(BlueprintBuildOrder.create(blueprint.id(), name, anchor, player, playerName, now));
    }

    BlueprintBuildOrder following(UUID id, Set<UUID> dependencies) {
        BlueprintBuildOrder updated = orders.computeIfPresent(id, (key, order) -> order.following(dependencies));
        dirty.run();
        return updated;
    }

    private BlueprintBuildOrder record(BlueprintBuildOrder order) {
        orders.put(order.id(), order);
        dirty.run();
        return order;
    }

    void prepared(Blueprint source, Blueprint ready) {
        if (blueprints.get(source.id()) == source) {
            blueprints.put(source.id(), ready);
        }
    }

    // Explicit build preparation resolves an old target; lookup itself only returns the filed drawing.
    Optional<Blueprint> confirmTarget(ServerLevel level, UUID id) {
        Blueprint found = blueprints.get(id);
        if (found == null) {
            return Optional.empty();
        }
        found.compatible();
        if (found.confirmed()) {
            return Optional.of(found);
        }
        Blueprint resolved = found.confirm(level);
        blueprints.put(id, resolved);
        dirty.run();
        return Optional.of(resolved);
    }

    Optional<Blueprint> blueprint(UUID id) {
        return Optional.ofNullable(blueprints.get(id));
    }

    List<BlueprintBuildOrder> allBuildOrders() {
        return List.copyOf(orders.values());
    }

    BlueprintBuildOrder source(UUID orderId, String source, Direction facing) {
        BlueprintBuildOrder updated = orders.computeIfPresent(orderId, (id, order) -> order.sourced(source, facing));
        dirty.run();
        return updated;
    }

    BlueprintBuildOrder maintaining(UUID orderId, boolean enabled) {
        BlueprintBuildOrder updated = orders.computeIfPresent(orderId, (id, order) -> order.maintaining(enabled));
        dirty.run();
        return updated;
    }

    void rename(UUID orderId, String name) {
        orders.computeIfPresent(orderId, (id, order) -> order.named(name));
        dirty.run();
    }

    boolean removeBuildOrder(UUID orderId) {
        BlueprintBuildOrder order = orders.remove(orderId);
        boolean removed = order != null;
        if (removed && singleUse.remove(order.blueprintId())) {
            blueprints.remove(order.blueprintId());
        }
        if (removed) {
            dirty.run();
        }
        return removed;
    }

    CompoundTag save(HolderLookup.Provider provider) {
        return Writer.of()
            .children(TAG_BLUEPRINTS, blueprints.values(), blueprint -> Writer.of(blueprint.save(provider))
                .flag(TAG_SINGLE_USE, singleUse.contains(blueprint.id())).tag())
            .children(TAG_BUILD_ORDERS, orders.values(), order -> order.save(provider))
            .tag();
    }

    static BlueprintBook load(Reader reader, HolderLookup.Provider provider) {
        BlueprintBook book = new BlueprintBook();
        for (Reader entry : reader.requiredChildren(TAG_BLUEPRINTS)) {
            Blueprint.load(entry, provider).ifPresent(blueprint -> {
                book.blueprints.put(blueprint.id(), blueprint);
                if (entry.flag(TAG_SINGLE_USE).orElseThrow()) {
                    book.singleUse.add(blueprint.id());
                }
            });
        }
        for (BlueprintBuildOrder order
            : Entries.of(reader, TAG_BUILD_ORDERS, entry -> BlueprintBuildOrder.load(entry, provider))) {
            if (book.blueprints.containsKey(order.blueprintId())) {
                book.orders.put(order.id(), order);
            }
        }
        return book;
    }

    void loadInto(Reader reader, HolderLookup.Provider provider) {
        BlueprintBook read = load(reader, provider);
        blueprints.putAll(read.blueprints);
        orders.putAll(read.orders);
        singleUse.addAll(read.singleUse);
    }
}
