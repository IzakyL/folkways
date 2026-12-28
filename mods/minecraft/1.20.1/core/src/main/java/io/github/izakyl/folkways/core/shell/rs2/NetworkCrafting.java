package io.github.izakyl.folkways.core.shell.rs2;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.shell.crafting.CraftQuotes;
import io.github.izakyl.folkways.core.shell.crafting.NetworkDeviceSettings;
import io.github.izakyl.folkways.core.shell.crafting.NetworkSweep;
import io.github.izakyl.folkways.core.shell.crafting.PatternTimes;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.server.MinecraftServer;

final class NetworkCrafting {
    final WorkshopService service;
    final CraftQuotes<Rs2Devices.NetworkKey> quotes = new CraftQuotes<>();
    private final PatternTimes times;
    private final NetworkDeviceSettings settings;

    NetworkCrafting(Colony colony, NetworkDeviceSettings settings, PatternTimes times) {
        this.settings = settings;
        this.times = times;
        service = new WorkshopService(colony);
    }

    Tally tick(MinecraftServer server, NetworkSweep<NetworkPort> sweep) {
        Tally tally = Tally.of(server);
        tally.clean();
        service.tick(server, sweep, settings);
        return tally;
    }

    NetworkPresence.Patterns patterns(Rs2Devices.NetworkKey key, String saved, NetworkPort port, Tally tally) {
        var crafting = port.storage().getCraftingManager();
        Set<ItemSpec> craftables = new HashSet<>();
        for (var pattern : crafting.getPatterns()) {
            if (pattern.isValid() && !(pattern.getContainer() instanceof ColonyCrafter)) {
                for (var result : pattern.getOutputs()) {
                    if (!result.isEmpty()) {
                        craftables.add(Goods.specOf(result));
                    }
                }
            }
        }
        var executor = tally.snapshot(crafting, 1, !crafting.getTasks().isEmpty(), craftables);
        // The planner only sees immutable quotes. RS1 must calculate on the server thread.
        for (var request : quotes.requested(key).stream().limit(4).toList()) {
            var stack = Goods.display(request.item());
            var pattern = crafting.getPattern(stack);
            if (pattern == null || !craftables.contains(request.item())) {
                continue;
            }
            String id = PatternTimes.identity(pattern.getStack().save(new net.minecraft.nbt.CompoundTag()).toString());
            Map<String, Long> runs = Map.of(id, request.count());
            quotes.put(request, new CraftQuotes.Quote(0, times.estimate(saved, runs), runs, true));
        }
        return new NetworkPresence.Patterns(Set.copyOf(craftables), List.of(executor));
    }

    void retain(Set<Rs2Devices.NetworkKey> seen, Set<String> savedNetworks) {
        quotes.retain(seen);
    }

    void close() {
        service.close();
    }
}
