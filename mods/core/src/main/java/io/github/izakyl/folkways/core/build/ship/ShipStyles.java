package io.github.izakyl.folkways.core.build.ship;

import io.github.izakyl.folkways.core.library.Shelves;
import io.github.izakyl.folkways.core.shell.api.OptionalIntegrations;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

/** The ship styles the server's data packs and folder hold, under {@code folkways/ship/}. */
public final class ShipStyles {

    public static final Shelves.Shelf SHELF = new Shelves.Shelf("ship");
    private static volatile Map<ResourceLocation, ShipStyle> styles = Map.of();
    private static volatile Set<ResourceLocation> unavailable = Set.of();

    private ShipStyles() {
    }

    public static Map<ResourceLocation, ShipStyle> all() {
        return styles;
    }

    public static Optional<ShipStyle> find(ResourceLocation id) {
        return Optional.ofNullable(styles.get(id));
    }

    /** The style a module pattern belongs to: the first that lists it. */
    public static Optional<ShipStyle> of(ResourceLocation module) {
        return styles.values().stream().filter(style -> style.modules().contains(module)).findFirst();
    }

    /** Declared modules for which no style is available. Unlisted socket patterns remain usable. */
    public static Set<ResourceLocation> unavailable() {
        return unavailable;
    }

    /** Installs styles directly, as a test or a script does; returns how to put back what was there. */
    public static Runnable install(ShipStyle style) {
        Map<ResourceLocation, ShipStyle> before = styles;
        Map<ResourceLocation, ShipStyle> changed = new LinkedHashMap<>(before);
        changed.put(style.id(), style);
        styles = Map.copyOf(changed);
        return () -> styles = before;
    }

    public static void reload(ResourceManager resources) {
        Map<ResourceLocation, ShipStyle> loaded = new LinkedHashMap<>();
        Set<ResourceLocation> declared = new LinkedHashSet<>();
        var stock = Shelves.Stock.builder();
        resources.listResources(SHELF.folder(), path -> path.getPath().endsWith(".star"))
            .forEach((file, resource) -> {
                String path = file.getPath();
                var id = ResourceLocation.fromNamespaceAndPath(file.getNamespace(),
                    path.substring(SHELF.folder().length() + 1, path.length() - 5));
                try (var input = resource.open()) {
                    ShipStyle style = ShipStyle.parse(id, new String(input.readAllBytes(), StandardCharsets.UTF_8));
                    declared.addAll(style.modules());
                    style.available(OptionalIntegrations::modEnabled).ifPresent(available -> {
                        loaded.put(id, available);
                        stock.entry(id, resource.sourcePackId());
                    });
                } catch (Exception failure) {
                    stock.rejected(id + ": " + failure.getMessage());
                }
            });
        loaded.values().forEach(style -> declared.removeAll(style.modules()));
        unavailable = Set.copyOf(declared);
        styles = Map.copyOf(loaded);
        SHELF.report(stock.build());
    }
}
