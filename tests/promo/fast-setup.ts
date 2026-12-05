import { defineTask, javaTask, tick, type MinecraftServer } from "@izakyl/blockwright-minecraft";
import { ADMIT_SETTLERS, BIND_COLONY, MARK_MEMBERS, runColonyTask } from "../shared/colony/colony-tasks";
import { countResidents, type Vec } from "../shared/colony/colony-founding";

export async function foundPromoColonyFast(server: MinecraftServer, player: string, cells: Vec[]) {
  const bound = await runColonyTask(server, BIND_COLONY, { player });
  const colony_id = String(bound.colony_id);
  const members = await runColonyTask(server, MARK_MEMBERS, {
    player, colony_id, cells: cells.flatMap(cell => [cell.x, cell.y, cell.z]),
  });
  return { colony_id, bound, members };
}

export async function admitPromoSettlersFast(
  server: MinecraftServer, player: string, colony_id: string, count: number,
) {
  const rounds = [];
  let residents = 0;
  while (residents < count) {
    const result = await runColonyTask(server, ADMIT_SETTLERS, {
      player, colony_id, count: count - residents,
    });
    let roster = Number(result.roster);
    // Endorsements can finish beside the tick; a pending receipt is not a failed admission.
    for (let waited = 0; result.pending && roster <= residents && waited < 200; waited += 20) {
      await tick.sprint(server, 20);
      roster = await countResidents(server);
    }
    if (!(roster > residents)) {
      throw new Error(`Promo admission made no progress: ${JSON.stringify(result)}`);
    }
    residents = roster;
    rounds.push(result);
  }
  return { residents, rounds, via: "task" };
}

export async function setMaintainDemandsFast(
  server: MinecraftServer,
  player: string,
  // `once` files a one-off delivery rather than a standing order: met, it lets go of the goods it brought.
  demands: Array<{ at: Vec; item: string; count: number; low?: number; once?: boolean }>,
) {
  return runColonyTask(server, MAINTAIN_DEMANDS, { player, demands });
}

/** Counts the actual goods in the order's destination, not the planner's promises. */
export async function storeCount(server: MinecraftServer, at: Vec, item: string) {
  return server.run(STORE_COUNT, { at: [at.x, at.y, at.z], item });
}

const STORE_COUNT = defineTask<{ at: number[]; item: string }, { count: number }>({
  name: "folkways.promo.store-count", side: "server", timeoutMs: 20_000,
  source: javaTask({ imports: [
    "io.github.izakyl.folkways.core.item.api.Containers",
    "net.minecraft.core.BlockPos", "net.minecraft.core.registries.BuiltInRegistries", "net.minecraft.resources.ResourceLocation",
  ], body: `
var args = Args.of(ctx);
var pos = args.list("at");
var at = new BlockPos(((Number) pos.get(0)).intValue(), ((Number) pos.get(1)).intValue(), ((Number) pos.get(2)).intValue());
var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(args.string("item")));
var store = Containers.at(ctx.server().overworld(), at).orElseThrow();
int count = 0;
for (int slot = 0; slot < store.getContainerSize(); slot++) {
    var stack = store.getItem(slot);
    if (stack.is(item)) count += stack.getCount();
}
return Map.of("count", count);
` }),
});

const MAINTAIN_DEMANDS = defineTask<Record<string, any>, Record<string, any>>({
  name: "folkways.promo.maintain-demands",
  side: "server",
  timeoutMs: 20_000,
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.item.api.ItemFilter",
      "io.github.izakyl.folkways.vanilla.orders.OrdersContent",
      "io.github.izakyl.folkways.core.front.engine.colony.HeldFacilities",
      "io.github.izakyl.folkways.core.front.engine.colony.ColonyGround",
      "io.github.izakyl.folkways.core.facility.api.control.Value",
      "java.util.ArrayList",
      "java.util.List",
      "java.util.Map",
      "java.util.Optional",
      "net.minecraft.core.BlockPos",
      "net.minecraft.resources.ResourceLocation",
      "net.minecraft.server.MinecraftServer",
    ],
    body: `
var server = ctx.server();
var args = Args.of(ctx);
var player = server.getPlayerList().getPlayerByName(args.string("player"));
if (player == null) throw new IllegalStateException("No online promo player");
var level = player.serverLevel();
var filed = new ArrayList<Object>();
for (var raw : args.list("demands")) {
    var demand = (Map<?, ?>) raw;
    var cell = (Map<?, ?>) demand.get("at");
    var at = new BlockPos(((Number) cell.get("x")).intValue(),
        ((Number) cell.get("y")).intValue(), ((Number) cell.get("z")).intValue());
    var colony = ColonyGround.ofBlock(level, at).orElseThrow(
        () -> new IllegalStateException("Demand container is not a colony member: " + at));
    var item = ResourceLocation.parse(String.valueOf(demand.get("item")));
    int count = ((Number) demand.get("count")).intValue();
    int low = demand.containsKey("low") ? ((Number) demand.get("low")).intValue() : 1;
    var act = Boolean.TRUE.equals(demand.get("once")) ? "deliver" : "maintain";
    var held = HeldFacilities.at(level, colony, at).orElseThrow(
        () -> new IllegalStateException("No held container at " + at));
    for (var entry : Map.of("item", new Value.Items(List.of(ItemFilter.item(item))),
            "low", Value.of(low), "count", Value.of(count)).entrySet()) {
        var rejected = held.setParameter(entry.getKey(), entry.getValue());
        if (!rejected.isEmpty()) {
            throw new IllegalStateException("Order draft refused: " + rejected);
        }
    }
    var problems = held.run(player, act, Map.of());
    if (!problems.isEmpty()) {
        throw new IllegalStateException("Order at " + at + " refused: " + problems);
    }
    filed.add(Map.of("at", cell, "item", item.toString(), "count", count,
        "orders", colony.kept(OrdersContent.ID).getList("orders", 10).size()));
}
return Sync.stamp(Map.of("ok", true, "via", "task", "filed", filed));
`,
  }),
});

// Leaves each resident licensed for its own trades only, so a crew posted somewhere works there rather than
// crossing the colony for whatever any trade has open.
export async function licenseCrewFast(server: MinecraftServer, crew: Array<{ uuid: string; trades: string[] }>) {
  return runColonyTask(server, LICENSE_CREW, { crew });
}

const LICENSE_CREW = defineTask<Record<string, any>, Record<string, any>>({
  name: "folkways.promo.license-crew",
  side: "server",
  timeoutMs: 20_000,
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.resident.api.Bodies",
      "io.github.izakyl.folkways.core.vocation.api.Vocations",
      "java.util.ArrayList",
      "java.util.List",
      "java.util.Map",
      "java.util.UUID",
    ],
    body: `
var level = ctx.server().overworld();
var args = Args.of(ctx);
var licensed = new ArrayList<Object>();
for (var raw : args.list("crew")) {
    var one = (Map<?, ?>) raw;
    var entity = level.getEntity(UUID.fromString(String.valueOf(one.get("uuid"))));
    if (entity == null) throw new IllegalStateException("No resident " + one.get("uuid"));
    var trades = ((List<?>) one.get("trades")).stream().map(String::valueOf).toList();
    var body = Bodies.of(entity).orElseThrow();
    var allowed = new ArrayList<String>();
    for (var vocation : Vocations.all()) body.licences().trade(vocation).ifPresent(trade -> {
        boolean allow = trades.contains(vocation.id().getPath());
        body.licences().allow(trade, allow);
        if (allow) allowed.add(vocation.id().getPath());
    });
    if (allowed.size() != trades.size()) {
        throw new IllegalStateException(one.get("uuid") + " could only be licensed for " + allowed + " of " + trades);
    }
    licensed.add(Map.of("uuid", one.get("uuid"), "trades", allowed));
}
return Sync.stamp(Map.of("ok", true, "licensed", licensed));
`,
  }),
});
