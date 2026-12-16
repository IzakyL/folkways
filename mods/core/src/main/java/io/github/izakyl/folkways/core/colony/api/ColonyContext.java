package io.github.izakyl.folkways.core.colony.api;

import io.github.izakyl.folkways.core.work.api.Urge;
import io.github.izakyl.folkways.core.work.api.Worker;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

public interface ColonyContext {
    ResourceLocation owner();
    Colony colony();
    MinecraftServer server();
    void urges(BiFunction<Worker, ColonyView, List<Urge>> source);
    void tick(Consumer<MinecraftServer> callback);
    void closed(Consumer<Closing> callback);

    // Called once when a dormant scope starts, before replaying held claims.
    void activated(Runnable callback);

    // Hears what the colony takes up and lets go under `held`, starting with what it already holds.
    void watch(ResourceLocation held, Claim.Watch watch);

    // The scope is active while at least one of its declared activation conditions holds.
    // No conditions means always active. Setup and shared state remain available when inactive.
    void activeWhileHeld(ResourceLocation... kinds);

    // Re-evaluated when this kept bag changes, e.g. when an order or a train is registered.
    void activeWhileKept(ResourceLocation owner, Predicate<CompoundTag> condition);

    // Re-evaluated when a store publication changes.
    void activeWhileStores();

    // Re-evaluated when a resident joins, leaves, loads, unloads or changes licences.
    void activeWhileLicensed(ResourceLocation vocation);

    void share(Object state);
}
