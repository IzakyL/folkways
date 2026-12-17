package io.github.izakyl.folkways.core.build.district;

import io.github.izakyl.folkways.core.build.draft.Pattern;
import io.github.izakyl.folkways.core.build.draft.Patterns;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Lot;
import io.github.izakyl.folkways.core.build.district.DistrictKind.Template;
import it.unimi.dsi.fastutil.HashCommon;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

public final class DistrictLayout {

    private DistrictLayout() {
    }

    public static Pattern pattern(DistrictKind kind, String written) {
        var id = patternId(kind, written);
        return id == null ? null : Patterns.find(id).orElse(null);
    }

    private static ResourceLocation patternId(DistrictKind kind, String written) {
        return written.contains(":") ? ResourceLocation.tryParse(written)
            : written.isEmpty() ? null : ResourceLocation.fromNamespaceAndPath(kind.patternNamespace(), written);
    }

    public record Variant(ResourceLocation template, CompoundTag knobs) {
    }

    private static ResourceLocation resolve(DistrictKind kind, String name, String style) {
        var id = ResourceLocation.tryParse(style);
        return patternId(kind, name.replace("{style}", id == null ? style : id.getPath()));
    }

    public static boolean anyFits(DistrictKind kind, String role, String style, Predicate<ResourceLocation> fits) {
        for (Template template : kind.roles().getOrDefault(role, List.of())) {
            var id = resolve(kind, template.name(), style);
            if (id != null && fits.test(id)) {
                return true;
            }
        }
        return false;
    }

    public static ResourceLocation template(DistrictKind kind, String role, String style) {
        return kind.roles().getOrDefault(role, List.of()).stream().max(Comparator.comparingInt(Template::weight))
            .map(template -> resolve(kind, template.name(), style)).orElse(null);
    }

    public static Variant variant(DistrictKind kind, String role, String style, long seed) {
        return variant(kind, role, style, seed, null, id -> true);
    }

    /** Draw once, then try the remaining templates in script order if the lot cannot host the draw. */
    public static Variant variant(DistrictKind kind, String role, String style, long seed,
            ResourceLocation choice, Predicate<ResourceLocation> fits) {
        var table = kind.roles().getOrDefault(role, List.of());
        if (table.isEmpty()) {
            return null;
        }
        // Nearby parcels often differ in just the low bits of the seed.
        var random = new Random(HashCommon.murmurHash3(seed));
        long ticket = random.nextLong(table.stream().mapToLong(Template::weight).sum());
        Template selected = null;
        for (Template template : table) {
            ticket -= template.weight();
            if (choice == null ? ticket < 0 : choice.equals(resolve(kind, template.name(), style))) {
                selected = template;
                break;
            }
        }
        var id = choice == null ? resolve(kind, selected.name(), style) : choice;
        if (id != null && fits.test(id)) {
            return new Variant(id, selected == null ? new CompoundTag() : selected.draw(random));
        }
        for (Template template : table) {
            if (template != selected) {
                var other = resolve(kind, template.name(), style);
                if (other != null && fits.test(other)) {
                    return new Variant(other, template.draw(random));
                }
            }
        }
        return null;
    }

    public static Variant role(DistrictKind kind, Lot lot, String role, String style) {
        Predicate<ResourceLocation> accepts = id -> Patterns.find(id).filter(pattern -> fits(pattern, lot)).isPresent();
        var drawn = variant(kind, role, style, lot.seed(), null, accepts);
        if (drawn != null || lot.normal() == Direction.UP && !lot.local()) {
            return drawn;
        }
        var compact = resolve(kind, kind.mountedRoles().getOrDefault(role, ""), style);
        return compact != null && accepts.test(compact) ? new Variant(compact, new CompoundTag()) : null;
    }

    public static boolean fits(Pattern pattern, Lot lot) {
        if (pattern == null || !pattern.mounts().contains(lot.mount())) {
            return false;
        }
        if (lot.normal() != Direction.UP) {
            var box = lot.box();
            boolean sideways = lot.normal().getAxis() == Direction.Axis.X;
            int width = sideways ? box.getZSpan() : box.getXSpan();
            int depth = sideways ? box.getXSpan() : box.getZSpan();
            return pattern.footprint().filter(foot -> fits(foot.width(), width) && fits(foot.depth(), depth)).isPresent();
        }
        boolean sideways = lot.facing().getAxis() == Direction.Axis.X;
        int width = sideways ? lot.rect().depth() : lot.rect().width();
        int depth = sideways ? lot.rect().width() : lot.rect().depth();
        return pattern.footprint().filter(foot ->
            fits(foot.width(), foot.turns() % 2 == 0 ? width : depth)
                && fits(foot.depth(), foot.turns() % 2 == 0 ? depth : width)).isPresent();
    }

    private static boolean fits(DistrictPlanner.Range range, int value) {
        return value >= range.min() && value <= range.max();
    }

    /** Avoid parcels too small for every ordinary building in the chosen style. */
    public static DistrictPlanner.Parameters parameters(DistrictKind kind, CompoundTag knobs) {
        return parameters(kind, role -> {
            var id = template(kind, role, knobs.getString("style"));
            return id == null ? null : Patterns.find(id).orElse(null);
        });
    }

    public static DistrictPlanner.Parameters parameters(DistrictKind kind, Function<String, Pattern> resolve) {
        var parameters = kind.lots();
        int width = parameters.lotWidth().min();
        int depth = parameters.lotDepth().min();
        int area = Integer.MAX_VALUE;
        for (var entry : kind.layout()) {
            for (String role : entry.weights().keySet()) {
                Pattern pattern = resolve.apply(role);
                if (pattern == null || !pattern.mounts().contains("floor") || pattern.footprint().isEmpty()) {
                    continue;
                }
                var foot = pattern.footprint().orElseThrow();
                var frontage = foot.turns() % 2 == 0 ? foot.width() : foot.depth();
                var length = foot.turns() % 2 == 0 ? foot.depth() : foot.width();
                int w = Math.max(parameters.lotWidth().min(), frontage.min());
                int d = Math.max(parameters.lotDepth().min(), length.min());
                if (w <= Math.min(parameters.lotWidth().max(), frontage.max())
                        && d <= Math.min(parameters.lotDepth().max(), length.max())
                        && w * d <= parameters.lotAreaMax() && (w * d < area || w * d == area && w < width)) {
                    width = w;
                    depth = d;
                    area = w * d;
                }
            }
        }
        return new DistrictPlanner.Parameters(new DistrictPlanner.Range(width, parameters.lotWidth().max()),
            new DistrictPlanner.Range(depth, parameters.lotDepth().max()), parameters.lotAreaMin(),
            parameters.lotAreaMax(), parameters.streetWidth(), parameters.streetSpacing(),
            parameters.irregularity(), parameters.forceStreetAccess());
    }

    public static List<Lot> assign(DistrictKind kind, CompoundTag knobs,
            DistrictPlan previous, List<Lot> lots) {
        String style = knobs.getString("style");
        return assign(kind, previous, lots, (lot, role) -> role(kind, lot, role, style) != null);
    }

    public static List<Lot> assign(DistrictKind kind, DistrictPlan previous, List<Lot> lots,
            BiPredicate<Lot, String> accepts) {
        List<Lot> result = new ArrayList<>(lots);
        Set<Lot> kept = Set.copyOf(previous.lots());
        for (var entry : kind.layout()) {
            if (!entry.role().isEmpty()) {
                long quota = Math.round(lots.size() / (double) entry.per());
                long remaining = quota - result.stream().filter(lot -> lot.role().equals(entry.role())).count();
                var ordered = result.stream().filter(lot -> lot.role().isEmpty() && !kept.contains(lot))
                    .filter(lot -> accepts.test(lot, entry.role()))
                    .sorted(Comparator.comparingInt((Lot lot) -> lot.rect().area()).thenComparing(Lot::entry))
                    .limit(Math.max(0, remaining)).toList();
                for (Lot lot : ordered) {
                    result.set(result.indexOf(lot), lot.withRole(entry.role()));
                }
            } else {
                for (int index = 0; index < result.size(); index++) {
                    Lot lot = result.get(index);
                    if (!lot.role().isEmpty() || kept.contains(lot)) {
                        continue;
                    }
                    var weights = new HashMap<>(entry.weights());
                    Random random = new Random(lot.seed());
                    while (!weights.isEmpty()) {
                        int pick = random.nextInt(weights.values().stream().mapToInt(Integer::intValue).sum());
                        for (String role : weights.keySet().stream().sorted().toList()) {
                            pick -= weights.get(role);
                            if (pick >= 0) {
                                continue;
                            }
                            weights.remove(role);
                            if (accepts.test(lot, role)) {
                                result.set(index, lot.withRole(role));
                                weights.clear();
                            }
                            break;
                        }
                    }
                }
            }
        }
        return List.copyOf(result);
    }
}
