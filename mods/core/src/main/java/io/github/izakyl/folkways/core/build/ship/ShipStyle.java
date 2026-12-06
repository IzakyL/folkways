package io.github.izakyl.folkways.core.build.ship;

import io.github.izakyl.folkways.core.build.draft.Pattern;
import io.github.izakyl.folkways.core.script.api.Profile;
import io.github.izakyl.folkways.core.script.api.ScriptRuntime;
import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.resources.ResourceLocation;
import net.starlark.java.eval.EvalException;
import net.starlark.java.eval.Sequence;
import net.starlark.java.eval.Starlark;

/** A ship style declares room patterns and their mod requirements in {@code folkways/ship/}. */
public record ShipStyle(ResourceLocation id, Map<ResourceLocation, List<String>> moduleRequirements,
        List<String> requires) {

    public ShipStyle {
        Map<ResourceLocation, List<String>> copied = new LinkedHashMap<>();
        moduleRequirements.forEach((module, mods) -> copied.put(module, List.copyOf(mods)));
        moduleRequirements = Collections.unmodifiableMap(copied);
        requires = List.copyOf(requires);
    }

    public List<ResourceLocation> modules() {
        return List.copyOf(moduleRequirements.keySet());
    }

    /** Filter the picker without losing the requirements of rooms already in an assembly. */
    public List<ResourceLocation> availableModules(Predicate<String> loaded) {
        if (!requires.stream().allMatch(loaded)) {
            return List.of();
        }
        return moduleRequirements.entrySet().stream()
            .filter(entry -> entry.getValue().stream().allMatch(loaded)).map(Map.Entry::getKey).toList();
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
            return new ShipStyle(id, modules(id, module.getGlobal("modules")),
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
