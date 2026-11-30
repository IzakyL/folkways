package io.github.izakyl.folkways.assistant.tool.api;

import com.google.gson.JsonObject;
import io.github.izakyl.folkways.core.state.api.QueryRegistry;
import io.github.izakyl.folkways.core.state.api.ToolReply;
import io.github.izakyl.folkways.core.state.api.ToolSpec;
import io.github.izakyl.jpi.ai.SchemaValidator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiFunction;
import net.minecraft.server.level.ServerPlayer;

public final class ToolRegistry extends QueryRegistry {

    public static final ToolRegistry READS = new ToolRegistry(QueryRegistry.READS);

    // These tools implement their own access rules and response format.
    public static final class DirectReads {

        private record Entry(ToolSpec spec, BiFunction<ServerPlayer, JsonObject, CompletableFuture<ToolReply>> read) {
        }

        private final Map<String, Entry> entries = new LinkedHashMap<>();

        public void register(ToolSpec spec, BiFunction<ServerPlayer, JsonObject, CompletableFuture<ToolReply>> read) {
            if (entries.putIfAbsent(spec.id(), new Entry(spec, read)) != null) {
                throw new IllegalArgumentException("Duplicate tool " + spec.id());
            }
        }

        public List<ToolSpec> specs() {
            return entries.values().stream().map(Entry::spec).toList();
        }

        public CompletableFuture<ToolReply> execute(ServerPlayer player, String name, JsonObject args) {
            requireServerThread(player);
            Entry entry = entries.get(name);
            if (entry == null) {
                return CompletableFuture.completedFuture(ToolReply.error("unknown_tool"));
            }
            var errors = SchemaValidator.validate(entry.spec().schema(), args);
            if (!errors.isEmpty()) {
                return CompletableFuture.completedFuture(ToolReply.invalid(describeSchemaErrors(errors)));
            }
            return entry.read().apply(player, args);
        }
    }

    public static final DirectReads DIRECT_READS = new DirectReads();

    private final Map<ServerPlayer, Window> windows = new WeakHashMap<>();

    private record Window(long from, int count) {
    }

    public ToolRegistry() {
    }

    private ToolRegistry(QueryRegistry shared) {
        super(shared);
    }

    private static void requireServerThread(ServerPlayer player) {
        if (!player.getServer().isSameThread()) {
            throw new IllegalStateException("Tools must run on the server thread");
        }
    }

    public boolean admit(ServerPlayer player) {
        long now = System.nanoTime();
        Window window = windows.get(player);
        if (window == null || now - window.from() >= 10_000_000_000L) {
            window = new Window(now, 0);
        }
        if (window.count() >= 24) {
            return false;
        }
        windows.put(player, new Window(window.from(), window.count() + 1));
        return true;
    }

}
