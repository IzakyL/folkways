package io.github.izakyl.folkways.core.build.ship;

import io.github.izakyl.folkways.core.build.draft.HullSocket;
import io.github.izakyl.folkways.core.build.draft.Pattern;
import io.github.izakyl.folkways.core.script.api.Profile;
import io.github.izakyl.folkways.core.script.api.ScriptRuntime;
import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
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
public record ShipStyle(ResourceLocation id, Map<ResourceLocation, List<String>> moduleRequirements,
        Map<String, ResourceLocation> connectors,
        Set<String> required, List<String> requires) {

    public ShipStyle {
        Map<ResourceLocation, List<String>> copied = new LinkedHashMap<>();
        moduleRequirements.forEach((module, mods) -> copied.put(module, List.copyOf(mods)));
        moduleRequirements = Collections.unmodifiableMap(copied);
        connectors = Map.copyOf(connectors);
        required = Set.copyOf(required);
        requires = List.copyOf(requires);
    }

    public List<ResourceLocation> modules() {
        return List.copyOf(moduleRequirements.keySet());
    }

    /** A style and its modules offered with all their required mods enabled. */
    Optional<ShipStyle> available(Predicate<String> enabled) {
        if (!requires.stream().allMatch(enabled)) {
            return Optional.empty();
        }
        Map<ResourceLocation, List<String>> offered = new LinkedHashMap<>();
        moduleRequirements.forEach((module, mods) -> {
            if (mods.stream().allMatch(enabled)) {
                offered.put(module, mods);
            }
        });
        return Optional.of(new ShipStyle(id, offered, connectors, required, requires));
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
            return new ShipStyle(id, modules(id, module.getGlobal("modules")), connectors,
                module.getGlobal("required") == null ? HullSocket.TYPES : Set.copyOf(required),
                strings(module.getGlobal("requires"), "requires"));
        } catch (EvalException | RuntimeException invalid) {
            throw new IllegalArgumentException("Invalid ship style " + id + ": " + invalid.getMessage(), invalid);
        }
    }

    private static Map<ResourceLocation, List<String>> modules(ResourceLocation id, Object written)
            throws EvalException {
        Map<ResourceLocation, List<String>> modules = new LinkedHashMap<>();
        if (written instanceof Map<?, ?> map) {
            for (var entry : map.entrySet()) {
                if (!(entry.getKey() instanceof String name)) {
                    throw Starlark.errorf("modules maps patterns to lists of required mods");
                }
                modules.put(named(id, name), strings(entry.getValue(), "modules." + name));
            }
        } else {
            for (String name : strings(written, "modules")) {
                modules.put(named(id, name), List.of());
            }
        }
        return modules;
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
