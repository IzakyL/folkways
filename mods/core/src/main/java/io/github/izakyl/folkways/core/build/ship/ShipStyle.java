package io.github.izakyl.folkways.core.build.ship;

import io.github.izakyl.folkways.core.build.draft.HullSocket;
import io.github.izakyl.folkways.core.build.draft.Pattern;
import io.github.izakyl.folkways.core.script.api.Profile;
import io.github.izakyl.folkways.core.script.api.ScriptRuntime;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.starlark.java.eval.EvalException;
import net.starlark.java.eval.Sequence;
import net.starlark.java.eval.Starlark;

/**
 * A ship style, written in Starlark under a data pack's {@code folkways/ship/}: the module patterns that belong to
 * it, the connector pattern that draws each kind of link between their sockets, and which socket kinds a module
 * must have joined to the ship.
 *
 * <pre>
 * modules = ["ship_cockpit", "ship_engine"]
 * connectors = {"walk": "ship_corridor", "shaft": "ship_shaft", "redstone": "ship_redstone"}
 * required = ["walk", "shaft", "redstone", "control"]
 * requires = ["create"]
 * </pre>
 */
public record ShipStyle(ResourceLocation id, List<ResourceLocation> modules, Map<String, ResourceLocation> connectors,
        Set<String> required, List<String> requires) {

    public ShipStyle {
        modules = List.copyOf(modules);
        connectors = Map.copyOf(connectors);
        required = Set.copyOf(required);
        requires = List.copyOf(requires);
    }

    /** The connector pattern for a socket kind; a control output is joined by the redstone connector. */
    public Optional<ResourceLocation> connector(String type) {
        return Optional.ofNullable(connectors.get(type.equals(HullSocket.CONTROL) ? HullSocket.REDSTONE : type));
    }

    public static ShipStyle parse(ResourceLocation id, String source) {
        var runtime = new ScriptRuntime(Profile.draftPattern(Duration.ofSeconds(5), Pattern.postVocabulary(),
            Pattern::libraryId, (name, message) -> { }));
        var loaded = ScriptRuntime.result(runtime.submit(() -> {
            runtime.checkSource(source);
            return runtime.load(id, source, wanted -> Optional.empty());
        }));
        var module = loaded.module();
        try {
            Map<String, ResourceLocation> connectors = new LinkedHashMap<>();
            Object written = module.getGlobal("connectors");
            if (written != null) {
                if (!(written instanceof Map<?, ?> map)) {
                    throw Starlark.errorf("connectors maps socket kinds to patterns");
                }
                for (var entry : map.entrySet()) {
                    if (!(entry.getKey() instanceof String type) || !(entry.getValue() instanceof String pattern)
                            || !HullSocket.TYPES.contains(type) || type.equals(HullSocket.CONTROL)) {
                        throw Starlark.errorf("connectors maps walk, shaft or redstone to a pattern");
                    }
                    connectors.put(type, named(id, pattern));
                }
            }
            List<String> required = strings(module.getGlobal("required"), "required");
            if (!HullSocket.TYPES.containsAll(required)) {
                throw Starlark.errorf("required lists walk, shaft, redstone or control");
            }
            return new ShipStyle(id, strings(module.getGlobal("modules"), "modules").stream()
                    .map(name -> named(id, name)).toList(), connectors,
                module.getGlobal("required") == null ? HullSocket.TYPES : Set.copyOf(required),
                strings(module.getGlobal("requires"), "requires"));
        } catch (EvalException | RuntimeException invalid) {
            throw new IllegalArgumentException("Invalid ship style " + id + ": " + invalid.getMessage(), invalid);
        }
    }

    // A bare name is a pattern beside the style, in its own namespace.
    private static ResourceLocation named(ResourceLocation style, String name) {
        return name.contains(":") ? ResourceLocation.parse(name)
            : ResourceLocation.fromNamespaceAndPath(style.getNamespace(), name);
    }

    private static List<String> strings(Object value, String name) throws EvalException {
        if (value == null) {
            return List.of();
        }
        if (!(value instanceof Sequence<?> sequence) || sequence.stream().anyMatch(entry -> !(entry instanceof String))) {
            throw Starlark.errorf("%s is a list of strings", name);
        }
        return sequence.stream().map(String.class::cast).toList();
    }
}
