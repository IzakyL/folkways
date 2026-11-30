package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

public record BuildingScriptSnapshot(String source, Map<ResourceLocation, String> libraries, boolean server) {

    public BuildingScriptSnapshot {
        libraries = Map.copyOf(libraries);
    }

    CompoundTag save() {
        var writer = Writer.of().flag("server", server)
            .children("libraries", libraries.entrySet(), entry -> {
                var library = Writer.of().id("id", entry.getKey()).tag();
                library.putByteArray("source", entry.getValue().getBytes(StandardCharsets.UTF_8));
                return library;
            });
        writer.tag().putByteArray("source", source.getBytes(StandardCharsets.UTF_8));
        return writer.tag();
    }

    static BuildingScriptSnapshot load(Reader reader) {
        Map<ResourceLocation, String> libraries = new LinkedHashMap<>();
        for (Reader library : reader.children("libraries")) {
            libraries.put(library.id("id").orElseThrow(), text(library));
        }
        return new BuildingScriptSnapshot(text(reader), libraries, reader.flag("server").orElse(false));
    }

    private static String text(Reader reader) {
        return new String(reader.byteArray("source").orElseThrow(), StandardCharsets.UTF_8);
    }
}
