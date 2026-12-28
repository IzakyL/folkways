import assert from "node:assert/strict";
import { defineTask, javaTask, tick } from "@izakyl/blockwright-minecraft";

const packets = "io.github.izakyl.folkways.core.command.combat.net.CombatPackets";
const order = defineTask({
  name: "folkways.forge.combat",
  side: "client",
  source: javaTask({
    imports: [
      packets,
      "io.github.izakyl.folkways.core.world.api.WorldPos",
      "java.util.UUID",
      "net.minecraft.client.Minecraft",
      "net.minecraft.core.BlockPos",
    ],
    body: `
var args = Args.of(ctx);
String operation = args.string("operation");
if (operation.equals("roster")) {
    CombatPackets.requestRoster();
    return true;
}
UUID resident = UUID.fromString(args.string("resident"));
var members = List.of(resident);
return switch (operation) {
    case "select" -> CombatPackets.select(List.of(resident, UUID.randomUUID()));
    case "bind" -> CombatPackets.bind(1);
    case "deselect" -> CombatPackets.select(List.of());
    case "recall" -> CombatPackets.recall(1);
    case "move" -> CombatPackets.submit(members,
        List.of(WorldPos.of(((Minecraft) ctx.client()).level, new BlockPos(7, -60, 3))), -1, false);
    case "stop" -> CombatPackets.stop(members);
    case "clear" -> {
        CombatPackets.releaseControl();
        yield true;
    }
    default -> throw new IllegalArgumentException(operation);
};
`,
  }),
});

const ownership = defineTask({
  name: "folkways.forge.combat.ownership",
  side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.colony.charter.CurrentColony",
      "io.github.izakyl.folkways.core.combat.api.DefenseControl",
      "io.github.izakyl.folkways.core.command.combat.control.CombatSelectionOwnership",
      "java.util.UUID",
    ],
    body: `
var player = ctx.server().getPlayerList().getPlayers().get(0);
var colony = CurrentColony.of(player).orElseThrow();
var state = CombatSelectionOwnership.of(colony).snapshot(player);
UUID id = UUID.fromString(Args.of(ctx).string("resident"));
return Map.of("selection", state.selection().stream().map(UUID::toString).toList(),
    "shortcut", state.groups().get(0).stream().map(UUID::toString).toList(),
    "reserved", DefenseControl.of(colony).reserved(id));
`,
  }),
});

/** Exercise the play channel in both directions with the resident just recruited from the book. */
export async function checkCombat({ server, client }) {
  await tick.step(server, 3);
  await client.settle({ barrier: true });
  assert.equal(await client.run(order, { operation: "roster" }), true);
  const { value: resident } = await client.waitUntil({
    imports: [packets],
    check: "return CombatPackets.roster().stream().findFirst().map(Object::toString).orElse(null);",
    timeoutMs: 10_000,
  });
  const selected = [resident];
  const command = async (operation, selection, shortcut) => {
    assert.equal(await client.run(order, { operation, resident }), true, operation);
    const route = operation === "move" || operation === "stop";
    const { value: reply } = await client.waitUntil({
      imports: [packets],
      check: route
        ? "return CombatPackets.routePending() ? null : Map.of(\"accepted\", CombatPackets.route().orElseThrow().accepted());"
        : "return CombatPackets.controlPending() ? null : Map.of(\"accepted\", CombatPackets.controls().orElseThrow().accepted());",
      timeoutMs: 10_000,
    });
    assert.equal(reply.accepted, true, operation);
    assert.deepEqual(await server.run(ownership, { resident }), {
      selection, shortcut, reserved: selection.length + shortcut.length > 0,
    }, operation);
  };
  await command("select", selected, []);
  await command("bind", selected, selected);
  await command("deselect", [], selected);
  await command("recall", selected, selected);
  await command("move", selected, selected);
  await command("stop", selected, selected);
  await command("clear", [], []);
  console.log("RTS roster, server-owned selection, shortcuts, movement, stop and release passed");
}
