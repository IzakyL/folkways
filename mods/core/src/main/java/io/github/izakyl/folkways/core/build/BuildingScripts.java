package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.FolkwaysConfig;
import io.github.izakyl.folkways.core.build.draft.Pattern;
import io.github.izakyl.folkways.core.build.draft.Footprint;
import io.github.izakyl.folkways.core.build.draft.Patterns;
import io.github.izakyl.folkways.core.build.draft.Templates;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.script.api.ColonyScripts;
import io.github.izakyl.folkways.core.script.api.Profile;
import io.github.izakyl.folkways.core.script.api.ScriptRuntime;
import io.github.izakyl.folkways.core.script.api.ScriptFault;
import io.github.izakyl.folkways.core.state.api.Actor;
import io.github.izakyl.folkways.core.state.api.Scope;
import io.github.izakyl.folkways.core.state.api.StateBindings;
import io.github.izakyl.folkways.core.state.api.StateContext;
import io.github.izakyl.folkways.core.state.api.StateDraft;
import io.github.izakyl.folkways.core.state.api.StateRegistry;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.ResourceLocationException;
import net.minecraft.resources.ResourceLocation;
import net.starlark.java.eval.EvalException;
import net.starlark.java.eval.Starlark;
import net.starlark.java.eval.StarlarkThread;
import net.starlark.java.eval.Tuple;
import net.starlark.java.eval.StarlarkCallable;

final class BuildingScripts {

    static final String SNAPSHOT_SIZE = "folkways.building.snapshot_size";
    static final String INLINE_SOURCE = "folkways_core:inline_post_source";

    private BuildingScripts() {
    }

    static void rememberCreation(Building.Entry entry, Set<String> owned) {
        if (!entry.before().isJsonNull() || entry.after().isJsonNull()) {
            return;
        }
        String[] parts = entry.path().split("/");
        if (parts.length == 2 || (parts.length == 3 && parts[0].equals("facilities")
                && parts[2].equals("definition"))) {
            owned.add(parts[0] + "/" + parts[1]);
        }
    }

    static Optional<String> source(Building building) {
        String key = building.source();
        if (building.settings().contains(INLINE_SOURCE, net.minecraft.nbt.Tag.TAG_STRING)) {
            return Optional.of(building.settings().getString(INLINE_SOURCE));
        }
        int separator = key.indexOf(':');
        if (separator < 0) {
            return Optional.empty();
        }
        ResourceLocation id = ResourceLocation.tryParse(key.substring(separator + 1));
        if (id == null) {
            return Optional.empty();
        }
        if (key.startsWith("blueprint:")) {
            return Templates.script(id);
        }
        if (key.startsWith("pattern:")) {
            var installed = Patterns.find(id);
            return installed.isPresent() ? installed.get().postSource()
                : Optional.ofNullable(Patterns.sources().get(id));
        }
        return Optional.empty();
    }

    private record Run(BuildingScriptSnapshot snapshot, boolean oversized, ScriptFault failure) {
    }

    static Building run(Colony colony, Building building, Optional<String> inline, boolean capture) {
        List<Building.Entry> ledger = new ArrayList<>(building.ledger());
        List<String> problems = new ArrayList<>(building.problems());
        boolean pattern = building.source().startsWith("pattern:");
        boolean blueprint = building.source().startsWith("blueprint:");
        if (!pattern && !blueprint) {
            return building;
        }
        ResourceLocation id =
            ResourceLocation.tryParse(building.source().substring(building.source().indexOf(':') + 1));
        if (id == null) {
            return building;
        }
        var permission = FolkwaysConfig.buildingScripts();
        var snapshot = building.script();
        boolean server = snapshot.map(BuildingScriptSnapshot::server).orElseGet(() ->
            inline.isEmpty() && !building.settings().contains(INLINE_SOURCE, net.minecraft.nbt.Tag.TAG_STRING)
                && (pattern ? Patterns.fromDataPack(id) : Templates.scriptFromDataPack(id)));
        if (permission == FolkwaysConfig.BuildingScripts.OFF
                || permission == FolkwaysConfig.BuildingScripts.SERVER && !server) {
            return building;
        }
        Optional<String> source = snapshot.map(BuildingScriptSnapshot::source).or(() -> inline)
            .or(() -> source(building));
        if (source.isEmpty()) {
            return capture ? building.withScript(new BuildingScriptSnapshot("", Map.of(), server)) : building;
        }
        Set<String> owned = new HashSet<>();
        ledger.forEach(entry -> rememberCreation(entry, owned));
        StateContext context =
            new StateContext(colony, new Actor.Building(building.id()), Scope.building(building, owned));
        StateRegistry registry = StateRegistry.STATES;
        Building resultBuilding = building;
        try {
            StateDraft draft = new StateDraft(registry, registry.snapshot(context, true));
            List<String> rejected = new ArrayList<>();
            var profile = Profile.buildingPost();
            var bindings = new LinkedHashMap<String, Object>();
            if (pattern || blueprint) {
                bindings.putAll(Pattern.postVocabulary());
                var resolver = profile.libraryResolver();
                profile = profile.withLibraryResolver(label -> {
                    var resolved = resolver.apply(label);
                    return resolved != null ? resolved : Pattern.libraryId(label);
                });
            }
            bindings.putAll(new StateBindings(context, draft) {
                @Override
                protected Object access(String field, String path, Tuple args,
                        StarlarkThread thread) throws EvalException, InterruptedException {
                    try {
                        return super.access(field, path, args, thread);
                    } catch (IllegalArgumentException | ResourceLocationException refused) {
                        if (!field.equals("set") && !field.equals("delete")) {
                            throw refused;
                        }
                        rejected.add(path + ": " + refused.getMessage());
                        return Starlark.NONE;
                    }
                }
            }.bindings());
            var runtime = new ScriptRuntime(profile.withBindings(bindings));
            var view = new BuildingView(building, building.anchor().level(context.server()).orElseThrow());
            var scripts = snapshot.isPresent() ? Map.<String, String>of() : ColonyScripts.snapshot(colony);
            var run = ScriptRuntime.result(runtime.submit(() -> {
                Map<ResourceLocation, String> libraries = new LinkedHashMap<>();
                boolean[] trusted = {server};
                long[] size = {source.get().length()};
                ScriptFault failure = null;
                try {
                    var compiled = runtime.compile(id, Footprint.prepareSource(source.get()));
                    if (compiled.definesFunction("on_built")) {
                        runtime.evaluate(compiled, runtime.newBudget(), (wanted, standard) -> {
                            if (snapshot.isPresent()) {
                                return Optional.ofNullable(snapshot.get().libraries().get(wanted));
                            }
                            boolean colonyLibrary = wanted.getPath().startsWith("scripts/")
                                && wanted.getNamespace().equals("folkways_core");
                            boolean serverLibrary = standard.isPresent()
                                || !colonyLibrary && Patterns.fromDataPack(wanted);
                            if (permission == FolkwaysConfig.BuildingScripts.SERVER && !serverLibrary) {
                                return Optional.empty();
                            }
                            var resolved = standard.or(() -> colonyLibrary
                                ? Optional.ofNullable(scripts.get(ColonyScripts.name(wanted)))
                                : Optional.ofNullable(Patterns.sources().get(wanted)).map(Footprint::prepareSource));
                            if (capture && resolved.isPresent()) {
                                size[0] += (long) wanted.toString().length() + resolved.get().length();
                                if (size[0] <= Profile.MAX_PATTERN_SOURCE) {
                                    libraries.put(wanted, resolved.get());
                                }
                                trusted[0] &= serverLibrary;
                            }
                            return resolved;
                        }, (module, thread) -> {
                            if (module.getGlobal("on_built") instanceof StarlarkCallable callable) {
                                Starlark.call(thread, callable, List.of(view), Map.of());
                            }
                            return true;
                        });
                    }
                } catch (ScriptFault failed) {
                    failure = failed;
                }
                return new Run(new BuildingScriptSnapshot(source.get(), libraries, trusted[0]),
                    size[0] > Profile.MAX_PATTERN_SOURCE, failure);
            }));
            if (capture) {
                if (!run.oversized()) {
                    resultBuilding = building.withScript(run.snapshot());
                } else {
                    problems.add(SNAPSHOT_SIZE);
                }
            }
            if (run.failure() != null) {
                throw run.failure();
            }
            problems.addAll(rejected);
            for (StateRegistry.Change change : draft.changes()) {
                try {
                    var operation = registry.operation(context, change.path(), change.after());
                    var plan = registry.operations().prepare(context, operation.name(), operation.arguments());
                    var result = plan.apply().get().getNow(null);
                    if (result == null || result.data().has("error")) {
                        problems.add(change.path() + ": " + (result == null ? "unfinished operation" : result.data()));
                        continue;
                    }
                    if (result.data().has("holding_id") && change.before().isJsonNull()) {
                        var cards = building.marks().cells().getOrDefault("label:card", List.of());
                        if (!cards.isEmpty()) {
                            colony.site(java.util.UUID.fromString(result.data().get("holding_id").getAsString()),
                                building.anchor().at(cards.getFirst()));
                        }
                    }
                    String path = result.data().has("holding_id") && change.path().startsWith("facilities/")
                        ? "facilities/" + result.data().get("holding_id").getAsString() : change.path();
                    var written = registry.snapshot(context, false);
                    Building.Entry entry = new Building.Entry(path, change.before(),
                        written.get(written.canonicalPath(path)));
                    ledger.add(entry);
                    rememberCreation(entry, owned);
                } catch (RuntimeException refused) {
                    problems.add(change.path() + ": " + refused.getMessage());
                }
            }
        } catch (ScriptFault failed) {
            problems.add(failed.kind() + ": " + failed.detail());
        } catch (RuntimeException failed) {
            problems.add(String.valueOf(failed.getMessage()));
        }
        return resultBuilding.withLedger(ledger, problems);
    }
}
