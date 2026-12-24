import io.github.izakyl.folkways.core.build.draft.*;
import io.github.izakyl.folkways.core.work.api.Joints;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.front.api.Settings;
import io.github.izakyl.folkways.core.item.api.ItemFilter;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import java.util.*;
import dev.blockwright.api.Context;
import blockwright.minecraft.core.Args;
import blockwright.minecraft.core.Fail;
import blockwright.minecraft.core.Sync;

// Draws patterns from their .star sources at marked zones or paths and lays the cells at once.
// args: sources {id: text}, drawings [{pattern, kind, points [[x,y,z]..], knobs {key: value}, seed,
// lay (false only drafts; laying also joins the drawing's joints), collect [role..] (answers those roles' cells),
// blueprint (answers every cell and state, and each joint as ["joint", from xyz, to xyz])}],
// keep [[x, z]..] columns where the guarded roles may not stand, guard [role..], spare [[x, y, z]..] cells nothing is set in.
public final class Task {
    static ResourceLocation parseId(String name) {
        return Objects.requireNonNull(ResourceLocation.tryParse(name), name);
    }

    static final class Knobs implements Settings {
        final Map<String, Object> values = new HashMap<>();

        Knobs(Schema schema, Map<?, ?> given) {
            for (Schema.Setting setting : schema.settings()) {
                Object set = given.get(setting.key());
                if (setting instanceof Schema.Setting.Flag flag) {
                    values.put(flag.key(), set == null ? flag.byDefault() : (Boolean) set);
                } else if (setting instanceof Schema.Setting.Count count) {
                    values.put(count.key(), set == null ? count.byDefault()
                        : Math.max(count.min(), Math.min(count.max(), ((Number) set).intValue())));
                } else if (setting instanceof Schema.Setting.Hours ignored) {
                    throw new IllegalArgumentException("Colony-only setting");
                } else if (setting instanceof Schema.Setting.Choice choice) {
                    values.put(choice.key(), set == null ? choice.byDefault()
                        : choice.options().stream().filter(o -> o.getPath().equals(set) || o.toString().equals(set))
                            .findFirst().orElseThrow(() -> new IllegalArgumentException(choice.key() + " has no option " + set)));
                } else if (setting instanceof Schema.Setting.Items items) {
                    List<ItemSpec> specs = new ArrayList<>();
                    if (set == null) {
                        for (ItemFilter f : items.byDefault())
                            specs.add(f.tag() ? ItemSpec.of(TagKey.create(Registries.ITEM, f.id())) : ItemSpec.of(f.id()));
                    } else {
                        for (Object value : (List<?>) set) specs.add(ItemSpec.of(parseId((String) value)));
                    }
                    values.put(items.key(), ItemSpec.anyOf(specs));
                } else {
                    throw new IllegalArgumentException("Unknown setting " + setting);
                }
            }
        }

        public boolean flag(String key) { return (Boolean) values.get(key); }
        public int count(String key) { return (Integer) values.get(key); }
        public ResourceLocation choice(String key) { return (ResourceLocation) values.get(key); }
        public Optional<ItemSpec> items(String key) { return Optional.ofNullable((ItemSpec) values.get(key)); }
    }

    static BlockPos pos(Object triple) {
        var p = (List<?>) triple;
        return new BlockPos(((Number) p.get(0)).intValue(), ((Number) p.get(1)).intValue(), ((Number) p.get(2)).intValue());
    }

    public static Object run(Context ctx) throws Exception {
        // ok is false when any drawing was refused; each refusal is in its report, and callers read them.
        Args args = Args.of(ctx);
        ServerLevel level = ctx.server().overworld();
        Map<ResourceLocation, String> sources = new HashMap<>();
        Map<String, String> given = args.stringMap("sources");
        if (given == null) throw Fail.invalid("args.sources is required ({id: .star text})");
        given.forEach((id, text) -> sources.put(parseId(id), text));
        Map<ResourceLocation, Pattern> patterns = new HashMap<>();
        Set<Long> keep = new HashSet<>();
        List<Object> columns = args.list("keep");
        for (Object column : columns == null ? List.of() : columns) {
            var c = (List<?>) column;
            keep.add(BlockPos.asLong(((Number) c.get(0)).intValue(), 0, ((Number) c.get(1)).intValue()));
        }
        // Cells no drawing may set (a railway's track and the room over it, laid before the town).
        Set<Long> spare = new HashSet<>();
        List<Object> spared = args.list("spare");
        for (Object cell : spared == null ? List.of() : spared) {
            var c = (List<?>) cell;
            spare.add(BlockPos.asLong(((Number) c.get(0)).intValue(), ((Number) c.get(1)).intValue(), ((Number) c.get(2)).intValue()));
        }
        Set<String> guard = new HashSet<>();
        List<String> guarded = args.strings("guard");
        if (guarded != null) guard.addAll(guarded);
        List<Object> drawings = args.list("drawings");
        if (drawings == null) throw Fail.invalid("args.drawings is required (an array of drawings)");

        List<Object> reports = new ArrayList<>();
        int laid = 0;
        for (Object one : drawings) {
            @SuppressWarnings("unchecked") var drawing = (Map<String, Object>) one;
            var id = parseId((String) drawing.get("pattern"));
            Pattern pattern = patterns.computeIfAbsent(id, key -> Pattern.parse(key, sources.get(key),
                lib -> Optional.ofNullable(sources.get(lib))).orElseThrow());
            List<BlockPos> points = new ArrayList<>();
            for (Object p : (List<?>) drawing.get("points")) points.add(pos(p));
            Hint hint = "zone".equals(drawing.get("kind")) ? new Hint.Zone(points.get(0), points.get(1)) : new Hint.Path(points);
            // The ground the drawing reads, generated and loaded first: a line can run out past what any player has seen.
            int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
            for (BlockPos p : points) { x0 = Math.min(x0, p.getX()); z0 = Math.min(z0, p.getZ()); x1 = Math.max(x1, p.getX()); z1 = Math.max(z1, p.getZ()); }
            for (int cx = (x0 - 24) >> 4; cx <= (x1 + 24) >> 4; cx++) for (int cz = (z0 - 24) >> 4; cz <= (z1 + 24) >> 4; cz++)
                level.getChunk(cx, cz);
            var knobs = new Knobs(pattern.knobs(), (Map<?, ?>) drawing.getOrDefault("knobs", Map.of()));
            long seed = ((Number) drawing.getOrDefault("seed", 7)).longValue();
            Drawn drawn = pattern.drawOn(new Commission(hint, knobs, World.of(level), Direction.NORTH, seed));
            Map<String, Object> report = new LinkedHashMap<>();
            report.put("name", drawing.containsKey("name") ? drawing.get("name") : id.getPath());
            if (!(drawn instanceof Drawn.Ready ready)) {
                var refused = (Drawn.Refused) drawn;
                report.put("refused", refused.why() + " " + refused.detail());
                reports.add(report);
                continue;
            }
            boolean lay = !Boolean.FALSE.equals(drawing.get("lay"));
            boolean blueprint = Boolean.TRUE.equals(drawing.get("blueprint"));
            Set<String> collect = new HashSet<>();
            for (Object role : (List<?>) drawing.getOrDefault("collect", List.of())) collect.add((String) role);
            Map<String, List<Integer>> collected = new TreeMap<>();
            List<Object> plan = new ArrayList<>();
            int cells = 0, dropped = 0;
            int[] min = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE}, max = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
            for (var cell : ready.draft().cells()) {
                BlockPos at = ready.corner().offset(cell.offset());
                if (spare.contains(at.asLong())
                        || guard.contains(cell.source().role()) && keep.contains(BlockPos.asLong(at.getX(), 0, at.getZ()))) {
                    dropped++;
                    continue;
                }
                min[0] = Math.min(min[0], at.getX()); min[1] = Math.min(min[1], at.getY()); min[2] = Math.min(min[2], at.getZ());
                max[0] = Math.max(max[0], at.getX()); max[1] = Math.max(max[1], at.getY()); max[2] = Math.max(max[2], at.getZ());
                if (collect.contains(cell.source().role()))
                    collected.computeIfAbsent(cell.source().role(), r -> new ArrayList<>()).addAll(List.of(at.getX(), at.getY(), at.getZ()));
                if (blueprint) plan.add(List.of(at.getX(), at.getY(), at.getZ(), BlockStateParser.serialize(cell.state())));
                if (lay) level.setBlock(at, cell.state(), 2 | 16);
                cells++;
            }
            if (lay) laid += cells;
            // What the drawing joins (a railway's curves and climbs), joined the way a builder joins them.
            int joints = ready.draft().joints().size(), joined = 0;
            List<Object> unjoined = new ArrayList<>();
            for (var joint : ready.draft().joints()) {
                BlockPos from = ready.corner().offset(joint.from()), to = ready.corner().offset(joint.to());
                if (lay) {
                    var cost = Joints.joiner().cost(level, from, to);
                    if (cost.isPresent() && Joints.joiner().join(level, from, to, cost.get()).joined()) joined++;
                    else unjoined.add(List.of(from.getX(), from.getY(), from.getZ(), to.getX(), to.getY(), to.getZ()));
                }
                if (blueprint) plan.add(List.of("joint", from.getX(), from.getY(), from.getZ(), to.getX(), to.getY(), to.getZ()));
            }
            if (joints > 0) {
                report.put("joints", joints);
                if (lay) report.put("joined", joined);
                if (!unjoined.isEmpty()) report.put("unjoined", unjoined.subList(0, Math.min(8, unjoined.size())));
            }
            report.put("cells", cells);
            if (cells > 0) report.put("bounds", List.of(min[0], min[1], min[2], max[0], max[1], max[2]));
            if (!collected.isEmpty()) report.put("roles", collected);
            if (blueprint) report.put("blueprint", plan);
            if (dropped > 0) report.put("dropped", dropped);
            reports.add(report);
        }
        return Sync.stamp(Map.of("ok", reports.stream().noneMatch(r -> ((Map<?, ?>) r).containsKey("refused")),
            "laid", laid, "drawings", reports));
    }
}
