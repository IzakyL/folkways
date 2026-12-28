package io.github.izakyl.folkways.vanilla.person.look;

import com.google.gson.JsonObject;
import io.github.izakyl.folkways.core.base.GameRuntime;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.SoftReference;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.IoSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// The resource pack the maids are drawn from: nothing on disk, each file made on the spot from the model the
// installed Touhou Little Maid and its installed add-ons hold, including their textures and translated names.
final class ClientMaidModels {
    private static final Logger LOGGER = LoggerFactory.getLogger("folkways-models");
    private static final Set<String> FOLDERS = Set.of("geo", "animations", "textures", "lang");
    private static final String MADE_UNDER = "/resident_models/maid/";

    private static SoftReference<Map<ResourceLocation, byte[]>> kept = new SoftReference<>(null);

    private ClientMaidModels() {
    }

    // Kept only as long as memory allows: the files are asked for at each resource reload and not between.
    private static synchronized Map<ResourceLocation, byte[]> files() {
        Map<ResourceLocation, byte[]> files = kept.get();
        if (files == null) {
            files = make();
            kept = new SoftReference<>(files);
        }
        return files;
    }

    static synchronized void invalidate() {
        MaidLooks.invalidate();
        kept.clear();
    }

    // A maid whose files cannot be made is left out, and is then drawn in its fallback skin.
    private static Map<ResourceLocation, byte[]> make() {
        long began = System.nanoTime();
        JsonObject defaults = MaidLooks.installed(MaidLooks.MAID_DEFAULTS.split("/"))
            .map(ClientMaidModels::readOrEmpty)
            .orElseGet(JsonObject::new);
        var maids = MaidLooks.all();
        Map<ResourceLocation, byte[]> files = MaidModelFiles.make(maids, defaults, GameRuntime.isLoaded("geckolib"));
        LOGGER.info("[folkways-models] made {} files for {} maids in {} ms",
            files.size(), maids.size(), (System.nanoTime() - began) / 1_000_000);
        return files;
    }

    private static JsonObject readOrEmpty(Path file) {
        try {
            return MaidLooks.json(file);
        } catch (IOException | RuntimeException exception) {
            LOGGER.warn("[folkways-models] {} is unreadable ({})", file, exception.toString());
            return new JsonObject();
        }
    }

    private static boolean isMade(String path) {
        if (path.startsWith("lang/")) {
            return path.endsWith(".json");
        }
        if (path.startsWith("textures/entity/resident_models/maid/")) {
            return path.endsWith(".png");
        }
        int slash = path.indexOf('/');
        return slash > 0 && FOLDERS.contains(path.substring(0, slash)) && path.startsWith(MADE_UNDER, slash);
    }

    interface Resources extends PackResources {
        @Override
        default IoSupplier<InputStream> getRootResource(String... elements) {
            return null;
        }

        @Override
        default IoSupplier<InputStream> getResource(PackType type, ResourceLocation location) {
            if (type != PackType.CLIENT_RESOURCES || !location.getNamespace().equals("folkways_vanilla")
                    || !isMade(location.getPath())) {
                return null;
            }
            byte[] file = files().get(location);
            return file == null ? null : () -> new ByteArrayInputStream(file);
        }

        @Override
        default void listResources(PackType type, String namespace, String path, ResourceOutput output) {
            if (type != PackType.CLIENT_RESOURCES || !namespace.equals("folkways_vanilla")
                    || (!path.isEmpty() && !FOLDERS.contains(path.split("/", 2)[0]))) {
                return;
            }
            files().forEach((location, file) -> {
                if (path.isEmpty() || location.getPath().startsWith(path + "/")) {
                    output.accept(location, () -> new ByteArrayInputStream(file));
                }
            });
        }

        @Override
        default Set<String> getNamespaces(PackType type) {
            return type == PackType.CLIENT_RESOURCES ? Set.of("folkways_vanilla") : Set.of();
        }

        @Override
        default void close() {
        }
    }
}
