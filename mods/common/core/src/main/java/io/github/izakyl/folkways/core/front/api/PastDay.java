package io.github.izakyl.folkways.core.front.api;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.ColonyView;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.card.api.notice.Line;
import io.github.izakyl.folkways.core.card.api.notice.Notice;
import io.github.izakyl.folkways.core.card.api.notice.Sentence;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

// What one plugin's own work made over the past day, counted where it was made, for the cards of the zones it
// works. The plugin records its outcomes into it and keeps it with its own state; the core counts nothing.
public final class PastDay {

    public static final long TICKS = 24_000L;

    private static final long BUCKET_TICKS = 1_200L;

    private static final int MOST_ENTRIES = 4_096;

    private static final int REACH_Y = 2;

    private static final String MADE = "folkways.card.made";
    private static final String NOTHING = "folkways.card.made.none";

    private static final String TAG_ENTRIES = "entries";
    private static final String TAG_AT = "at";
    private static final String TAG_ITEM = "item";
    private static final String TAG_BUCKET = "bucket";
    private static final String TAG_COUNT = "count";

    private record Key(WorldPos at, ResourceLocation item, long bucket) {
    }

    // Each colony's tallies, so what was made over an area can be summed across plugins. Held weakly and never kept:
    // a tally goes with the plugin that keeps it.
    private static final Map<PastDay, WeakReference<Colony>> TALLIES =
        Collections.synchronizedMap(new WeakHashMap<>());

    private final Map<Key, Long> counts = new LinkedHashMap<>();

    private boolean changed;

    // Tells the colony's readers of this tally, such as a district's card, that it counts the colony's work.
    public static PastDay tally(Colony colony, PastDay made) {
        TALLIES.put(made, new WeakReference<>(colony));
        return made;
    }

    public void untally() {
        TALLIES.remove(this);
    }

    // What the colony's work made over the cells that pass since then, across every plugin's tally, most first.
    public static Map<ResourceLocation, Long> madeWithin(Colony colony, Predicate<WorldPos> where, long since) {
        List<PastDay> tallies;
        synchronized (TALLIES) {
            tallies = TALLIES.entrySet().stream().filter(entry -> entry.getValue().get() == colony)
                .map(Map.Entry::getKey).toList();
        }
        Map<ResourceLocation, Long> summed = new LinkedHashMap<>();
        tallies.forEach(made -> made.within(where, since).forEach((item, count) -> summed.merge(item, count, Long::sum)));
        List<Map.Entry<ResourceLocation, Long>> sorted = new ArrayList<>(summed.entrySet());
        sorted.sort(Map.Entry.<ResourceLocation, Long>comparingByValue(Comparator.reverseOrder()));
        Map<ResourceLocation, Long> ranked = new LinkedHashMap<>();
        sorted.forEach(entry -> ranked.put(entry.getKey(), entry.getValue()));
        return ranked;
    }

    // What a node's work made, counted at the cell it works on.
    public void record(NodeSpec spec, Outcome outcome, long now) {
        if (outcome instanceof Outcome.Done done) {
            record(at(spec), done.made(), now);
        }
    }

    public void record(WorldPos at, List<ItemStack> made, long now) {
        count(at, made, 1, now);
    }

    // What a node's work used up, taken off what was made at the cell it works on, so the card tells what the
    // work gave over what it cost.
    public void spent(NodeSpec spec, List<ItemStack> spent, long now) {
        spent(at(spec), spent, now);
    }

    public void spent(WorldPos at, List<ItemStack> spent, long now) {
        count(at, spent, -1, now);
    }

    private static WorldPos at(NodeSpec spec) {
        WorldPos site = spec.site().where();
        return spec.focus().map(site::at).orElse(site);
    }

    private synchronized void count(WorldPos at, List<ItemStack> stacks, int sign, long now) {
        boolean counted = false;
        for (ItemStack stack : stacks) {
            if (stack.isEmpty()) {
                continue;
            }
            Key key = new Key(at, BuiltInRegistries.ITEM.getKey(stack.getItem()), now / BUCKET_TICKS);
            counts.merge(key, (long) sign * stack.getCount(), Long::sum);
            counted = true;
        }
        if (counted) {
            forget(now);
            changed = true;
        }
    }

    public synchronized Map<ResourceLocation, Long> within(Predicate<WorldPos> where, long since) {
        long first = Math.floorDiv(since, BUCKET_TICKS);
        Map<ResourceLocation, Long> summed = new LinkedHashMap<>();
        counts.forEach((key, count) -> {
            if (key.bucket() >= first && where.test(key.at())) {
                summed.merge(key.item(), count, Long::sum);
            }
        });
        // What was used up more than made over the window is no output at all.
        summed.values().removeIf(count -> count <= 0);
        List<Map.Entry<ResourceLocation, Long>> sorted = new ArrayList<>(summed.entrySet());
        sorted.sort(Map.Entry.<ResourceLocation, Long>comparingByValue(Comparator.reverseOrder()));
        Map<ResourceLocation, Long> ranked = new LinkedHashMap<>();
        sorted.forEach(entry -> ranked.put(entry.getKey(), entry.getValue()));
        return ranked;
    }

    // The card lines for a zone: what was made on it over the past day, as told.
    public List<Line> lines(ZoneView zone, ColonyView view) {
        Sentence told = told(zone, view);
        return told.isEmpty() ? List.of() : List.of(Line.told(told));
    }

    // What was made on a zone, or a little above or below it, over the past day, most first.
    public Map<ResourceLocation, Long> madeOn(ZoneView zone, ColonyView view) {
        Set<BlockPos> cells = zone.cells();
        if (cells.isEmpty()) {
            return Map.of();
        }
        BoundingBox area = BoundingBox.encapsulatingPositions(cells).orElseThrow();
        BoundingBox box = new BoundingBox(area.minX(), area.minY() - REACH_Y, area.minZ(),
            area.maxX(), area.maxY() + REACH_Y, area.maxZ());
        WorldPos sample = zone.at(cells.iterator().next());
        return within(pos -> pos.sameRealm(sample) && box.isInside(pos.cell()), view.level().getGameTime() - TICKS);
    }

    // What was made on a zone over the past day, told after the zone's own glyph, and a neutral dash when
    // nothing was; nothing at all for a zone of no cells.
    public Sentence told(ZoneView zone, ColonyView view) {
        if (zone.cells().isEmpty()) {
            return Sentence.EMPTY;
        }
        Map<ResourceLocation, Long> made = madeOn(zone, view);
        ResourceLocation glyph = PlatformIds.of(zone.delegation().getNamespace(),
            "delegation/" + zone.delegation().getPath());
        if (made.isEmpty()) {
            return Sentence.of(Sentence.glyph(glyph, new Notice(NOTHING, List.of())),
                Sentence.word(new Notice("folkways.card.made.dash", List.of())));
        }
        return Sentence.wares(Sentence.glyph(glyph, new Notice(MADE, List.of())),
            made.entrySet().stream()
                .limit(Line.Goods.MOST_STACKS)
                .map(entry -> new Sentence.Token.Ware(entry.getKey(), entry.getValue()))
                .toList());
    }

    // Whether anything was counted since the last consumption: the plugin keeps the tally again when it was.
    public synchronized boolean consumeChanged() {
        boolean was = changed;
        changed = false;
        return was;
    }

    private void forget(long now) {
        long oldest = (now - TICKS) / BUCKET_TICKS;
        counts.keySet().removeIf(key -> key.bucket() < oldest);
        while (counts.size() > MOST_ENTRIES) {
            counts.keySet().stream().min(Comparator.comparingLong(Key::bucket)).ifPresent(counts::remove);
        }
    }

    public synchronized CompoundTag save() {
        return Writer.of()
            .children(TAG_ENTRIES, counts.entrySet(), entry -> Writer.of()
                .blob(TAG_AT, entry.getKey().at().save())
                .id(TAG_ITEM, entry.getKey().item())
                .longValue(TAG_BUCKET, entry.getKey().bucket())
                .longValue(TAG_COUNT, entry.getValue())
                .tag())
            .tag();
    }

    public synchronized void load(Reader reader) {
        counts.clear();
        for (Reader entry : reader.requiredChildren(TAG_ENTRIES)) {
            Optional<WorldPos> at = entry.child(TAG_AT).flatMap(WorldPos::load);
            Optional<ResourceLocation> item = entry.id(TAG_ITEM);
            Optional<Long> bucket = entry.longValue(TAG_BUCKET);
            Optional<Long> count = entry.longValue(TAG_COUNT);
            if (at.isPresent() && item.isPresent() && bucket.isPresent() && count.isPresent()) {
                counts.merge(new Key(at.get(), item.get(), bucket.get()), count.get(), Long::sum);
            }
        }
    }
}
