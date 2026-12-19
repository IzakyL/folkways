package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.work.api.StructureCompat;
import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import java.util.ArrayDeque;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.TickEvent.ServerTickEvent;

/** Creative raises spend no materials and share a small placement budget per server tick. */
@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.FORGE)
public final class CreativePrinting {
    private static final int MAX_PENDING = 8;
    private static final long SLICE_NANOS = 8_000_000L;
    private static final Map<MinecraftServer, ArrayDeque<Pending>> PENDING =
        new IdentityHashMap<>();

    private record Pending(SchematicPlacement.Printing printing, BooleanSupplier paused, BooleanSupplier wanted) {
    }

    private CreativePrinting() {
    }

    static CompletableFuture<Void> enqueue(ServerLevel level, Blueprint resolved, BlockPos anchor,
            BooleanSupplier paused, BooleanSupplier wanted) {
        var pending = PENDING.computeIfAbsent(level.getServer(), server -> new ArrayDeque<>());
        if (pending.size() >= MAX_PENDING) {
            throw new StructureCompat.Failure("folkways.refusal.build.structure_budget");
        }
        var printing = new SchematicPlacement.Printing(level, resolved, anchor);
        pending.addLast(new Pending(printing, paused, wanted));
        return printing.done;
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent event) {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END) return; var pending = PENDING.get(event.getServer());
        if (pending == null) {
            return;
        }
        long deadline = System.nanoTime() + SLICE_NANOS;
        while (!pending.isEmpty()) {
            for (var entry : java.util.List.copyOf(pending)) {
                if (!entry.wanted().getAsBoolean()) {
                    pending.remove(entry);
                    entry.printing().done.completeExceptionally(new CancellationException("District changed"));
                }
            }
            var next = pending.stream().filter(entry -> !entry.paused().getAsBoolean()).findFirst().orElse(null);
            if (next == null) {
                break;
            }
            var printing = next.printing();
            try {
                if (!printing.advance(deadline)) {
                    break;
                }
                pending.remove(next);
                printing.complete();
            } catch (RuntimeException failed) {
                pending.remove(next);
                printing.done.completeExceptionally(failed);
            }
            if (System.nanoTime() >= deadline) {
                break;
            }
        }
        if (pending.isEmpty()) {
            PENDING.remove(event.getServer());
        }
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        var pending = PENDING.remove(event.getServer());
        if (pending != null) {
            for (var entry : pending) {
                entry.printing().done.completeExceptionally(
                    new CancellationException("Server stopped during creative printing"));
            }
        }
    }
}
