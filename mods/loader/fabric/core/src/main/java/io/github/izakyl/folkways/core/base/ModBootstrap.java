package io.github.izakyl.folkways.core.base;

import java.nio.file.Path;
import java.util.List;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import org.apache.maven.artifact.versioning.ArtifactVersion;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;

/** Called by mixin plugins before it is safe to load game classes. */
public final class ModBootstrap {
    private ModBootstrap() {
    }

    public record Mod(String name, ArtifactVersion version) {
    }

    public static boolean client() {
        return FabricLoader.getInstance().getEnvironmentType() == EnvType.CLIENT;
    }

    public static Path configDir() {
        return FabricLoader.getInstance().getConfigDir();
    }

    public static boolean present(String id) {
        return FabricLoader.getInstance().isModLoaded(id);
    }

    public static Mod find(String id) {
        return FabricLoader.getInstance().getModContainer(id).map(container -> {
            var metadata = container.getMetadata();
            return new Mod(metadata.getName(), new DefaultArtifactVersion(metadata.getVersion().getFriendlyString()));
        }).orElse(null);
    }

    static RuntimeException incompatible(List<String> messages) {
        return new IllegalStateException(String.join(System.lineSeparator(), messages));
    }
}
