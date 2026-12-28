package io.github.izakyl.folkways.core.shell.rs2;

import com.refinedmods.refinedstorage.api.network.INetwork;
import com.refinedmods.refinedstorage.api.util.Action;
import io.github.izakyl.folkways.core.card.api.Card;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.ColonyView;
import io.github.izakyl.folkways.core.colony.api.PackPlans;
import io.github.izakyl.folkways.core.front.api.ColonyPanel;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.shell.crafting.ColonyRecipes;
import io.github.izakyl.folkways.core.shell.crafting.CraftedPort;
import io.github.izakyl.folkways.core.shell.crafting.NetworkBuffers;
import io.github.izakyl.folkways.core.shell.crafting.NetworkDeviceSettings;
import io.github.izakyl.folkways.core.shell.crafting.NetworkExtensions;
import io.github.izakyl.folkways.core.shell.crafting.NetworkSweep;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

final class WorkshopService implements ColonyPanel {
    static final ResourceLocation OWNER = new ResourceLocation("folkways_core", "rs2_network_service");
    private static final ResourceLocation BUFFERS = new ResourceLocation("folkways_core", "rs2_network_buffers");

    private record Site(INetwork network, WorldPos location, Object node) {
    }

    private record Offer(Site site, String recipe, long tags) {
    }

    private final Colony colony;
    private final ColonyRecipes recipes;
    private final Map<Offer, ColonyCrafter> offered = new HashMap<>();
    private NetworkBuffers buffers;

    WorkshopService(Colony colony) {
        this.colony = colony;
        recipes = new ColonyRecipes(colony);
    }

    void tick(MinecraftServer server, NetworkSweep<NetworkPort> sweep, NetworkDeviceSettings settings) {
        if (buffers == null) {
            buffers = new NetworkBuffers(colony, BUFFERS, server, recipes);
        }
        var available = sweep.access(server, port -> {
            INetwork network = port.storage();
            var delivery = new CraftedPort(port, (item, count, simulate) -> {
                if (!port.allowsCraft(item) || count > Integer.MAX_VALUE) {
                    return 0;
                }
                if (simulate) {
                    return Transfers.insert(network, Goods.specOf(item), count, Action.SIMULATE);
                }
                return count - network.insertItemTracked(item, (int) count).getCount();
            });
            return new NetworkExtensions.Access<>(port, network, delivery, network.getCraftingManager()::cancel);
        });
        if (server.overworld().getGameTime() % 20 == 0) {
            recipes.refresh(server);
            Map<Offer, NetworkPort> wanted = new HashMap<>();
            for (var access : available) {
                var port = access.port();
                var at = port.anchor();
                var device = settings.at(at);
                if (!device.commission()) {
                    continue;
                }
                var site = new Site(access.grid(), at, port.node());
                for (var entry : recipes.entries()) {
                    if (entry.recipe().outputs().stream().allMatch(output -> device.admits(at, output.spec())
                            && port.allowsCraft(Goods.display(output.spec())))) {
                        wanted.put(new Offer(site, entry.reference(), Goods.tagGeneration()), port);
                    }
                }
            }
            refresh(wanted);
        }
        buffers.tick(available.stream().map(access -> new NetworkBuffers.Access(
            access.port(), access.grid(), access.delivery(), access.cancel())).toList());
    }

    private void refresh(Map<Offer, NetworkPort> wanted) {
        var changed = new java.util.HashSet<INetwork>();
        for (Offer offer : new ArrayList<>(offered.keySet())) {
            if (!wanted.containsKey(offer)) {
                offered.remove(offer).unregister();
                changed.add(offer.site().network());
            }
        }
        wanted.forEach((key, port) -> {
            if (!offered.containsKey(key)) {
                recipes.find(key.recipe()).flatMap(entry -> ColonyCrafter.create(buffers, port, entry))
                    .ifPresent(crafter -> {
                        offered.put(key, crafter);
                        crafter.register();
                        changed.add(key.site().network());
                    });
            }
        });
        changed.forEach(network -> network.getCraftingManager().invalidate());
    }

    List<PackPlans.Planned> planned(UUID resident) {
        return buffers == null ? List.of() : buffers.planned(resident);
    }

    @Override
    public List<Card.Row> rows(Page page, ColonyView view) {
        return buffers == null ? List.of() : buffers.rows(page, view);
    }

    void close() {
        refresh(Map.of());
        if (buffers != null) {
            buffers.close();
        }
    }
}
