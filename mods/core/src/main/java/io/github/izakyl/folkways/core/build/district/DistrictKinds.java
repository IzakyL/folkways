package io.github.izakyl.folkways.core.build.district;

import io.github.izakyl.folkways.core.build.draft.Patterns;
import io.github.izakyl.folkways.core.library.Shelves;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.neoforged.fml.ModList;

public final class DistrictKinds {

    public static final Shelves.Shelf SHELF = new Shelves.Shelf("district");
    private static volatile Map<ResourceLocation, DistrictKind> kinds = Map.of();

    private static volatile Map<ResourceLocation, String> sources = Map.of();

    public static Map<ResourceLocation, String> sources() {
        return sources;
    }

    private DistrictKinds() {
    }

    public static Optional<DistrictKind> find(ResourceLocation id) {
        return Optional.ofNullable(kinds.get(id));
    }

    public static Map<ResourceLocation, DistrictKind> all() {
        return kinds;
    }

    public static void reload(ResourceManager resources) {
        Map<ResourceLocation, DistrictKind> loaded = new LinkedHashMap<>();
        Map<ResourceLocation, String> sources = new LinkedHashMap<>();
        Map<ResourceLocation, String> packs = new LinkedHashMap<>();
        var stock = Shelves.Stock.builder();
        resources.listResources(SHELF.folder(), path -> path.getPath().endsWith(".star"))
            .forEach((file, resource) -> {
                String path = file.getPath();
                var id = ResourceLocation.fromNamespaceAndPath(file.getNamespace(),
                    path.substring(SHELF.folder().length() + 1, path.length() - 5));
                try (var input = resource.open()) {
                    sources.put(id, new String(input.readAllBytes(), StandardCharsets.UTF_8));
                    packs.put(id, resource.sourcePackId());
                } catch (Exception failure) {
                    stock.rejected(id + ": " + failure.getMessage());
                }
            });
        sources.forEach((id, source) -> {
            try {
                DistrictKind kind = DistrictKind.parse(id, source, wanted ->
                    Optional.ofNullable(sources.get(wanted))
                        .or(() -> Optional.ofNullable(Patterns.sources().get(wanted))));
                // A kind that draws with another mod's blocks is offered only where that mod is installed.
                if (kind.requires().stream().allMatch(ModList.get()::isLoaded)) {
                    loaded.put(id, kind);
                    stock.entry(id, packs.get(id));
                }
            } catch (RuntimeException failure) {
                stock.rejected(id + ": " + failure.getMessage());
            }
        });
        DistrictKinds.sources = Map.copyOf(sources);
        kinds = Map.copyOf(loaded);
        SHELF.report(stock.build());
    }
}
