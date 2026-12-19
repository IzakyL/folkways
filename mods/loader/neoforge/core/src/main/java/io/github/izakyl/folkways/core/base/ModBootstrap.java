package io.github.izakyl.folkways.core.base;

import java.nio.file.Path;
import java.util.List;
import net.neoforged.fml.ModLoadingException;
import net.neoforged.fml.ModLoadingIssue;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.fml.loading.LoadingModList;
import org.apache.maven.artifact.versioning.ArtifactVersion;

/** Mixin plugins run before the runtime mod list and Minecraft classes are available. */
public final class ModBootstrap {
    private ModBootstrap() {
    }

    public record Mod(String name, ArtifactVersion version) {
    }

    public static boolean client() {
        return FMLEnvironment.dist.isClient();
    }

    public static Path configDir() {
        return FMLPaths.CONFIGDIR.get();
    }

    public static boolean present(String id) {
        return LoadingModList.get().getModFileById(id) != null;
    }

    public static Mod find(String id) {
        var file = LoadingModList.get().getModFileById(id);
        if (file == null) {
            return null;
        }
        return file.getMods().stream().filter(mod -> id.equals(mod.getModId()))
            .map(mod -> new Mod(mod.getDisplayName(), mod.getVersion()))
            .findFirst().orElse(null);
    }

    static RuntimeException incompatible(List<String> messages) {
        return new ModLoadingException(messages.stream().map(text -> ModLoadingIssue.error(text)).toList());
    }
}
