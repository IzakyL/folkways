package io.github.izakyl.folkways.core.shell.rs2;

import com.refinedmods.refinedstorage.api.util.Action;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.facility.api.control.Port;
import io.github.izakyl.folkways.core.inventory.api.StoreRule;
import io.github.izakyl.folkways.core.inventory.api.port.StoreAccess;
import io.github.izakyl.folkways.core.inventory.internal.Stores;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.plan.api.Workshop;
import io.github.izakyl.folkways.core.shell.crafting.CraftQuotes;
import io.github.izakyl.folkways.core.shell.crafting.NetworkDepot;
import io.github.izakyl.folkways.core.shell.crafting.NetworkDeviceSettings;
import io.github.izakyl.folkways.core.shell.crafting.NetworkPanel;
import io.github.izakyl.folkways.core.shell.crafting.NetworkSweep;
import io.github.izakyl.folkways.core.shell.crafting.OrderedOutputs;
import io.github.izakyl.folkways.core.shell.crafting.PatternTimes;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.world.api.Reach;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

final class NetworkPresence {

    static final ResourceLocation ORDERED_OUTPUTS = new ResourceLocation(
        "folkways_core", "rs2_ordered_outputs");

    private final Colony colony;
    final WorkshopService service;
    private final Map<Rs2Devices.NetworkKey, UUID> keys = new HashMap<>();
    private final NetworkSweep<NetworkPort> sweep;
    private Tally tally;
    private OrderedOutputs orderedOutputs;
    private final PatternTimes times;
    private final CraftQuotes<Rs2Devices.NetworkKey> quotes = new CraftQuotes<>();
    private final Map<Rs2Devices.NetworkKey, String> savedKeys = new HashMap<>();
    final NetworkDeviceSettings settings;
    private final Rs2DevicePanel panel;
    // The last sweep's networks, by each enrolled device; the panel reads them between sweeps.
    Map<WorldPos, NetworkPanel.Network> networks = Map.of();

    NetworkPresence(Colony colony) {
        this.colony = colony;
        service = new WorkshopService(colony);
        settings = new NetworkDeviceSettings(colony, new ResourceLocation("folkways_core",
            "rs2_network_devices"));
        panel = new Rs2DevicePanel(colony, this);
        sweep = new NetworkSweep<>(colony, Rs2Integration.OWNER, settings, Rs2Devices::at);
        times = new PatternTimes(colony,
            new ResourceLocation("folkways_core", "rs2_pattern_times"));
    }

    void tick(MinecraftServer server) {
        tally = Tally.of(server);
        tally.clean();
        service.tick(server, sweep, settings);
        long now = server.overworld().getGameTime();
        if (!sweep.due(now)) {
            return;
        }
        if (orderedOutputs == null) {
            orderedOutputs = new OrderedOutputs(colony, server, ORDERED_OUTPUTS);
        }
        Set<Rs2Devices.NetworkKey> seen = new HashSet<>();
        Map<WorldPos, NetworkPanel.Network> swept = new HashMap<>();
        sweep.publish(server, (view, foundPorts) -> {
            var level = view.level();
            Map<Rs2Devices.NetworkKey, List<NetworkDepot.Device>> devices = new LinkedHashMap<>();
            Map<Rs2Devices.NetworkKey, NetworkPort> ports = new LinkedHashMap<>();
            Map<Rs2Devices.NetworkKey, List<WorldPos>> members = new LinkedHashMap<>();
            for (var entry : foundPorts.entrySet()) {
                WorldPos at = entry.getKey();
                NetworkPort port = entry.getValue();
                if (!StoreAccess.usability(level, port).usable()) {
                    continue;
                }
                orderedOutputs.returnAt(at, stack -> Transfers.insert(port.storage(), Goods.specOf(stack),
                    stack.getCount(), Action.PERFORM));
                Rs2Devices.NetworkKey key = (Rs2Devices.NetworkKey) port.identity().key();
                seen.add(key);
                ports.putIfAbsent(key, port);
                members.computeIfAbsent(key, ignored -> new ArrayList<>()).add(at);
                NetworkDeviceSettings.NetworkDevice device = settings.at(at);
                Stances.of(level, Reach.workableCells(level, at.block(level))).ifPresent(stances ->
                    devices.computeIfAbsent(key, ignored -> new ArrayList<>()).add(new NetworkDepot.Device(at, stances,
                        port.operations().contains(Port.Operation.TAKE) && StoreRule.takes(Stores.rulesAt(at)),
                        port.crafts() && device.order(), port.filter().map(Goods::specOf), port.fuzzy(), device.admit(at))));
            }
            // Refined Storage has no crafting CPUs and runs any number of tasks; the colony's own orders are already one at a
            // time per network, so its allowance is whether it may run that one task (default) or none.
            for (var entry : members.entrySet()) {
                var network = new NetworkPanel.Network(entry.getValue(), 1, 1,
                    tally.crafting(colony.id(), entry.getKey()), true);
                entry.getValue().forEach(at -> swept.put(at, network));
            }
            List<Workshop> workshops = new ArrayList<>();
            for (var entry : devices.entrySet()) {
                Rs2Devices.NetworkKey key = entry.getKey();
                NetworkPort port = ports.get(key);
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
                String saved = PatternTimes.identity(entry.getValue().stream()
                    .map(device -> device.at().toString()).sorted().collect(Collectors.joining(";")));
                savedKeys.put(key, saved);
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
                var first = entry.getValue().get(0).at();
                workshops.add(new Depot(keys.computeIfAbsent(key, ignored -> UUID.randomUUID()),
                    new WorkSite.AtBlock(first), key, tally, colony, orderedOutputs, Set.copyOf(craftables),
                    List.of(executor), List.copyOf(entry.getValue()), quotes.snapshot(),
                    NetworkPanel.limit(settings, swept.get(first))));
            }
            return workshops;
        });
        networks = Map.copyOf(swept);
        keys.keySet().retainAll(seen);
        savedKeys.keySet().retainAll(seen);
        quotes.retain(seen);
    }

    void completed(Rs2Devices.NetworkKey network, Map<String, Long> runs, long elapsed) {
        String saved = savedKeys.get(network);
        if (saved != null) {
            times.completed(saved, runs, elapsed);
            quotes.invalidate(network);
        }
    }

    void changed() {
        sweep.changed();
    }

    NetworkPanel.Side panel() {
        return panel;
    }

    // Checked again when a resident submits: the panel may have changed since the plan was made.
    static boolean orders(Colony colony, WorldPos at, ItemSpec item) {
        return colony.service(Rs2Integration.OWNER, NetworkPresence.class)
            .map(presence -> presence.settings.at(at).order() && presence.settings.at(at).admits(at, item))
            .orElse(true);
    }

    void close() {
        service.close();
        if (tally != null) {
            tally.close(colony.id());
        }
        sweep.close();
        keys.clear();
    }
}
