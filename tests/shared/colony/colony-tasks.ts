import { defineTask, javaTask, type MinecraftServer, type TaskTemplate } from "@izakyl/blockwright-minecraft";

// The colony's own entry points, run on the server as Blockwright tasks: each is a module-level template
// (`folkways.colony.*`) and `runColonyTask` runs one, timing the round trip and naming the task on failure.

const IMPORTS = [
  "io.github.izakyl.folkways.core.colony.api.Colony",
  "io.github.izakyl.folkways.core.colony.api.Claimed",
  "io.github.izakyl.folkways.core.front.engine.colony.ColonyGround",
  "io.github.izakyl.folkways.core.front.engine.colony.Endorsements",
  "io.github.izakyl.folkways.core.front.engine.colony.MemberToggle",
  "io.github.izakyl.folkways.core.colony.charter.Charters",
  "io.github.izakyl.folkways.core.colony.charter.CurrentColony",
  "io.github.izakyl.folkways.core.front.engine.item.ColonyBookItem",
  "io.github.izakyl.folkways.core.card.api.notice.Attempt",
  "io.github.izakyl.folkways.core.card.api.notice.Notice",
  "io.github.izakyl.folkways.vanilla.person.PersonBody",
  "io.github.izakyl.folkways.vanilla.person.PersonContent",
  "net.minecraft.core.BlockPos",
  "net.minecraft.server.MinecraftServer",
  "net.minecraft.server.level.ServerLevel",
  "net.minecraft.server.level.ServerPlayer",
  "net.minecraft.world.item.ItemStack",
  "net.minecraft.world.level.block.entity.BlockEntity",
];

const LOOKUPS = `
private static ServerPlayer player(MinecraftServer server, String who) {
    ServerPlayer player = server.getPlayerList().getPlayerByName(who);
    if (player == null) {
        throw Fail.notFound("no online player named " + who);
    }
    return player;
}

private static Colony colony(MinecraftServer server, String colonyId) {
    return ColonyGround.of(server, UUID.fromString(colonyId))
        .orElseThrow(() -> Fail.notFound("no colony " + colonyId + " in the registry"));
}

private static String refusalKey(Attempt attempt) {
    Notice why = attempt.refusal().orElse(null);
    return why == null ? null : why.key();
}
`;

/** Founds a colony for the player and makes it the one they act for (or reports the one they already act for). */
export const BIND_COLONY = defineTask<{ player: string }, ColonyTaskValue>({
  name: "folkways.colony.bind",
  side: "server",
  timeoutMs: 20_000,
  source: javaTask({
    imports: IMPORTS,
    body: `
MinecraftServer server = ctx.server();
Args args = Args.of(ctx);
ServerPlayer player = player(server, args.string("player"));

ItemStack book = player.getMainHandItem();
if (!(book.getItem() instanceof ColonyBookItem)) {
    throw Fail.invalid("main hand holds " + book.getItem() + ", not a folkways_core:colony_book");
}

Optional<UUID> already = CurrentColony.of(player).map(Colony::id);
boolean minted = already.isEmpty();
UUID id = already.orElseGet(() -> {
    Colony founded = Charters.found(player, "");
    CurrentColony.choose(player, founded);
    return founded.id();
});

Map<String, Object> out = new LinkedHashMap<String, Object>();
out.put("ok", Boolean.TRUE);
out.put("minted", Boolean.valueOf(minted));
out.put("colony_id", String.valueOf(id));
out.put("current_colony", CurrentColony.id(player)
    .map(current -> String.valueOf(current)).orElse(null));
out.put("registry_has_colony", Boolean.valueOf(
    ColonyGround.of(server, id).isPresent()));
return Sync.stamp(out);
`,
    members: LOOKUPS,
  }),
});

/** Opts each cell ({@code cells}: flat x, y, z triples) into the colony through MemberToggle, as the panel does. */
export const MARK_MEMBERS = defineTask<{ player: string; colony_id: string; cells: number[] }, ColonyTaskValue>({
  name: "folkways.colony.mark-members",
  side: "server",
  timeoutMs: 20_000,
  source: javaTask({
    imports: IMPORTS,
    body: `
MinecraftServer server = ctx.server();
Args args = Args.of(ctx);
String colonyId = args.string("colony_id");
ServerPlayer player = player(server, args.string("player"));
Colony colony = colony(server, colonyId);
ServerLevel level = (ServerLevel) player.level();
List<Object> flat = args.list("cells");
if (flat == null) {
    throw Fail.invalid("args.cells is required (flat x, y, z triples)");
}

// Read the block entity's stored owner independently of the colony claim index on every loader.
var owner = Class.forName("io.github.izakyl.folkways.core.colony.internal.ColonyMembership")
    .getDeclaredMethod("owner", BlockEntity.class);
owner.setAccessible(true);
List<Object> cells = new ArrayList<Object>();
int members = 0;
for (int i = 0; i + 2 < flat.size(); i += 3) {
    BlockPos at = new BlockPos(
        ((Number) flat.get(i)).intValue(),
        ((Number) flat.get(i + 1)).intValue(),
        ((Number) flat.get(i + 2)).intValue());
    Map<String, Object> one = new LinkedHashMap<String, Object>();
    one.put("cell", flat.get(i) + "," + flat.get(i + 1) + "," + flat.get(i + 2));
    one.put("block", String.valueOf(level.getBlockState(at).getBlock()));

    boolean was = ours(owner, level, at, colony.id());
    one.put("was_member", Boolean.valueOf(was));
    if (was) {
        one.put("action", "already-member");
    } else {
        one.put("action", "toggle");
        one.put("refusal", refusalKey(MemberToggle.toggleAt(level, colony, at, player)));
    }

    boolean now = ours(owner, level, at, colony.id());
    one.put("is_member", Boolean.valueOf(now));
    one.put("colony_holds", Boolean.valueOf(ColonyGround.holds(level, colony, at)));
    if (now) {
        members++;
    }
    cells.add(one);
}

Map<String, Object> out = new LinkedHashMap<String, Object>();
out.put("ok", Boolean.TRUE);
out.put("asked", Integer.valueOf(flat.size() / 3));
out.put("members", Integer.valueOf(members));
out.put("cells", cells);
if (members * 3 != flat.size()) {
    throw new TaskException("refused", members + " of " + (flat.size() / 3) + " cells are colony members", out);
}
return Sync.stamp(out);
`,
    members: `
private static boolean ours(java.lang.reflect.Method owner, ServerLevel level, BlockPos at, UUID colonyId)
        throws ReflectiveOperationException {
    if (!level.getBlockState(at).hasBlockEntity()) {
        return ColonyGround.ofBlock(level, at).filter(colony -> colony.id().equals(colonyId))
            .flatMap(colony -> ColonyGround.heldAt(level, colony, at))
            .filter(claim -> claim.what() instanceof Claimed.Point).isPresent();
    }
    BlockEntity blockEntity = level.getBlockEntity(at);
    return blockEntity != null && Optional.of(colonyId).equals(owner.invoke(null, blockEntity));
}
` + LOOKUPS,
  }),
});

/** Stage a fixed cast through normal creative admission without seeding the survival queue. */
export const ADMIT_CREATIVE = defineTask<{ player: string; colony_id: string; count: number }, ColonyTaskValue>({
  name: "folkways.colony.admit-creative",
  side: "server",
  timeoutMs: 20_000,
  source: javaTask({
    imports: [...IMPORTS, "net.minecraft.world.level.GameType"],
    body: `
var args = Args.of(ctx);
var player = player(ctx.server(), args.string("player"));
var colony = colony(ctx.server(), args.string("colony_id"));
int count = (int) args.integer("count");
int before = colony.residents().size();
GameType previous = player.gameMode.getGameModeForPlayer();
try {
    if (previous != GameType.CREATIVE) player.setGameMode(GameType.CREATIVE);
    if (!player.isCreative()) throw Fail.unavailable("creative admission requires creative mode");
    for (int i = 0; i < count; i++) {
        Attempt attempt = Endorsements.called((ServerLevel) player.level(), colony, player, PersonBody.ID);
        if (colony.residents().size() != before + i + 1) {
            throw new TaskException("refused", "creative admission failed at settler " + (i + 1)
                + ": " + refusalKey(attempt), Map.of("roster", colony.residents().size()));
        }
    }
} finally {
    if (previous != GameType.CREATIVE) player.setGameMode(previous);
}
return Sync.stamp(Map.of("ok", true, "admitted", count, "roster", colony.residents().size()));
`,
    members: LOOKUPS,
  }),
});

/** Seeds the colony's settler queue with {@code count} and admits them through Endorsements, including family arrivals. */
export const ADMIT_SETTLERS = defineTask<{ player: string; colony_id: string; count: number }, ColonyTaskValue>({
  name: "folkways.colony.admit-settlers",
  side: "server",
  timeoutMs: 20_000,
  source: javaTask({
    imports: IMPORTS,
    body: `
MinecraftServer server = ctx.server();
Args args = Args.of(ctx);
String colonyId = args.string("colony_id");
ServerPlayer player = player(server, args.string("player"));
Colony colony = colony(server, colonyId);
ServerLevel level = (ServerLevel) player.level();
int want = (int) args.integer("count");

Object presence = colony.service(PersonContent.ID, Object.class).orElse(null);
if (presence == null) {
    throw Fail.unavailable("colony " + colonyId + " has no folkways_vanilla:person presence settled on it;"
        + " nothing holds a settler queue, so nobody can be admitted");
}

Object queue = open(presence.getClass().getDeclaredField("settlers")).get(presence);
java.lang.reflect.Field waiting = open(queue.getClass().getDeclaredField("waiting"));
int cap = ((Number) open(queue.getClass().getDeclaredMethod("cap")).invoke(queue)).intValue();
boolean creative = player.isCreative();
int target = Math.min(Math.max(0, want), cap);
int seeded = creative ? 0 : target;
if (!creative) {
    waiting.setInt(queue, seeded);
}

var kind = PersonBody.ID;
List<Object> rounds = new ArrayList<Object>();
int admitted = 0;
boolean pending = false;
for (int round = 0; round < target && admitted < target; round++) {
    int before = colony.residents().size();
    Attempt attempt = Endorsements.called(level, colony, player, kind);
    String refusal = refusalKey(attempt);
    Map<String, Object> one = new LinkedHashMap<String, Object>();
    one.put("round", Integer.valueOf(round));
    one.put("refusal", refusal);
    one.put("pending", Boolean.valueOf(attempt instanceof Attempt.Pending));
    one.put("roster", Integer.valueOf(colony.residents().size()));
    rounds.add(one);
    if (attempt instanceof Attempt.Pending) {
        pending = true;
        break;
    }
    if (refusal != null) {
        break;
    }
    admitted += colony.residents().size() - before;
}

Map<String, Object> out = new LinkedHashMap<String, Object>();
out.put("ok", Boolean.TRUE);
out.put("settler_cap", Integer.valueOf(cap));
out.put("seeded", Integer.valueOf(seeded));
out.put("admitted", Integer.valueOf(admitted));
out.put("pending", Boolean.valueOf(pending));
out.put("waiting_left", Integer.valueOf(waiting.getInt(queue)));
out.put("roster", Integer.valueOf(colony.residents().size()));
out.put("rounds", rounds);
if (admitted != target && !pending) {
    throw new TaskException("refused", "admitted " + admitted + " of " + target + " settlers", out);
}
return Sync.stamp(out);
`,
    members: `
private static <T extends java.lang.reflect.AccessibleObject> T open(T member) {
    member.setAccessible(true);
    return member;
}
` + LOOKUPS,
  }),
});

/** What a colony task answered, plus how long the round trip took ({@code $task.runMs}, compile included on a first run). */
export type ColonyTaskValue = Record<string, any>;

/** Runs a server task and answers its (object) value, with `$task: {runMs}`; a failure names the task and says why. */
export async function runColonyTask<A>(
  server: MinecraftServer,
  template: TaskTemplate<A, unknown>,
  args: A,
): Promise<ColonyTaskValue> {
  let value: any;
  const started = performance.now();
  try {
    value = await server.run(template as TaskTemplate<unknown, unknown>, args as unknown, {
      timeoutMs: template.timeoutMs ?? 20_000,
    });
  } catch (error) {
    throw new Error(
      `task ${template.name} failed: ${fullMessage(error)}\n`
        + `-- the task is compiled and run inside the game JVM, so it breaks in one of three ways: it does not compile (javac's output is above; `
        + `tasks reference types directly, so a renamed entry point shows up as a compile error naming the method), `
        + `it threw (the task's own reason and detail are above), `
        + `or a field it looks up by name (the settler queue ADMIT_SETTLERS opens) was renamed.`,
    );
  }
  const runMs = Math.round(performance.now() - started);
  if (value === null || typeof value !== "object" || Array.isArray(value)) {
    throw new Error(`task ${template.name} did not answer an object: ${JSON.stringify(value)}`);
  }
  return { ...value, $task: { runMs } };
}

function fullMessage(error: unknown): string {
  const detail = (error as any)?.detail;
  const suffix = detail === undefined || detail === null ? "" : ` detail=${JSON.stringify(detail)}`;
  if (error instanceof Error) {
    return error.message + suffix;
  }
  const message = (error as any)?.message ?? (error as any)?.reason;
  return (typeof message === "string" ? message : JSON.stringify(error)) + suffix;
}
