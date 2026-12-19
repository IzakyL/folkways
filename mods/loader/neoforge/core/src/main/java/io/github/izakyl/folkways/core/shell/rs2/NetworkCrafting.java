package io.github.izakyl.folkways.core.shell.rs2;

import com.refinedmods.refinedstorage.api.network.Network;
import com.refinedmods.refinedstorage.api.network.autocrafting.PatternProvider;
import com.refinedmods.refinedstorage.common.support.resource.ItemResource;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.shell.crafting.CraftQuotes;
import io.github.izakyl.folkways.core.shell.crafting.NetworkDeviceSettings;
import io.github.izakyl.folkways.core.shell.crafting.NetworkExtensions;
import io.github.izakyl.folkways.core.shell.crafting.NetworkSweep;
import io.github.izakyl.folkways.core.shell.crafting.PatternTimes;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.server.MinecraftServer;

final class NetworkCrafting {
    final Optional<NetworkExtensions.Attachment<NetworkPort, Network>> attachment;
    final CraftQuotes<Rs2Devices.NetworkKey> quotes;
    private final Calculations calculations;

    NetworkCrafting(Colony colony, NetworkDeviceSettings settings, PatternTimes times) {
        attachment = Rs2Integration.ACCESS.attach(colony, settings);
        calculations = new Calculations(times);
        quotes = calculations.quotes;
    }

    Tally tick(MinecraftServer server, NetworkSweep<NetworkPort> sweep) {
        attachment.ifPresent(extension -> extension.tick(server, sweep.access(server,
            port -> new NetworkExtensions.Access<>(port, port.node().getNetwork(), port.delivery(), port::cancel))));
        Tally tally = Tally.of(server);
        tally.clean();
        return tally;
    }

    NetworkPresence.Patterns patterns(Rs2Devices.NetworkKey key, String saved, NetworkPort port, Tally tally) {
        var crafting = port.crafting();
        Set<ItemResource> craftables = new HashSet<>();
        for (var item : crafting.getOutputs()) {
            if (item instanceof ItemResource goods) {
                craftables.add(goods);
            }
        }
        Map<PatternProvider, Set<ItemResource>> outputs = new LinkedHashMap<>();
        Map<PatternProvider, Integer> steps = new HashMap<>();
        for (var pattern : crafting.getPatterns()) {
            var provider = crafting.getProviderByPattern(pattern);
            if (provider == null) {
                continue;
            }
            for (var output : pattern.layout().outputs()) {
                if (output.resource() instanceof ItemResource item) {
                    outputs.computeIfAbsent(provider, ignored -> new HashSet<>()).add(item);
                }
            }
            steps.merge(provider, Math.max(1, provider.getSteps(pattern)), Math::min);
        }
        boolean busy = !crafting.getStatuses().isEmpty();
        List<Tally.Executor> executors = outputs.entrySet().stream()
            .map(output -> tally.snapshot(output.getKey(), steps.get(output.getKey()), busy,
                output.getValue().stream().map(item -> Goods.specOf(
                    item.toItemStack())).collect(Collectors.toUnmodifiableSet()))).toList();
        calculations.update(key, saved, port, craftables);
        Set<ItemSpec> items = craftables.stream().map(item -> Goods.specOf(item.toItemStack()))
            .collect(Collectors.toUnmodifiableSet());
        return new NetworkPresence.Patterns(items, executors);
    }

    void retain(Set<Rs2Devices.NetworkKey> seen, Set<String> savedNetworks) {
        calculations.retain(seen, savedNetworks);
    }

    void close() {
        attachment.ifPresent(NetworkExtensions.Attachment::close);
        calculations.close();
    }
}
