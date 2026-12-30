import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { targets } from "../../shared/harness/platform.ts";
import { launchPair } from "@izakyl/blockwright-client";
import { readPanel } from "../../ldlib2/index.ts";
import { defineTask, screen, input, javaTask, minecraft, player, tick, world } from "@izakyl/blockwright-minecraft";

const buttons = defineTask({
  name: "folkways.forge.panel.buttons",
  side: "client",
  source: javaTask({
    imports: [
      "com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen",
      "com.lowdragmc.lowdraglib2.gui.ui.ModularUI",
      "com.lowdragmc.lowdraglib2.gui.ui.elements.Button",
      "net.minecraft.client.Minecraft",
    ],
    body: `
var mc = (Minecraft)ctx.client();
var ui = mc.screen instanceof ModularUIScreen screen ? screen.getModularUI() : ModularUI.of(mc.screen);
if (ui == null) return Map.of("screen", String.valueOf(mc.screen));
var positions = new java.util.HashMap<String, Object>();
for (var button : ui.getElementsByType(Button.class)) {
    if (button.getId() == null || button.getId().isEmpty()) continue;
    var point = new org.joml.Vector3f(
        button.getPositionX() + button.getSizeWidth() / 2,
        button.getPositionY() + button.getSizeHeight() / 2, 0);
    ui.getLastDrawPose().transformPosition(point);
    positions.putIfAbsent(button.getId(), Map.of("x", (int) point.x, "y", (int) point.y));
}
return positions;
`,
  }),
});

const count = defineTask({
  name: "folkways.forge.panel.count",
  side: "server",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.colony.api.Settlements", "net.minecraft.core.BlockPos"],
    body: `
var pos = new BlockPos(1, -60, 1);
var colony = Settlements.get(ctx.server().overworld()).nearest(pos).orElseThrow();
return colony.target(pos).getCount();
`,
  }),
});

const assignments = defineTask({
  name: "folkways.forge.panel.assignments",
  side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.colony.api.Settlements",
      "io.github.izakyl.folkways.core.resident.internal.FolkwaysAttachments",
      "io.github.izakyl.folkways.core.vocation.api.Vocations",
      "net.minecraft.core.BlockPos",
    ],
    body: `
var level = ctx.server().overworld();
var colony = Settlements.get(level).nearest(new BlockPos(1, -60, 1)).orElseThrow();
var licences = FolkwaysAttachments.residents(level, colony.id()).get(0).licences();
int allowed = 0, priorities = 0;
for (var vocation : Vocations.all()) {
    var trade = licences.trade(vocation).orElse(null);
    if (trade == null) continue;
    if (licences.allows(trade)) allowed++;
    priorities += licences.keennessOf(trade).number();
}
return Map.of("allowed", allowed, "priorities", priorities);
`,
  }),
});

export async function runScenario() {
  const agentMod = process.env.FORGE_AGENT;
  const id = randomUUID();
  const pair = await launchPair({
    config: targets.forge1201.config,
    loader: "forge",
    server: { agentMod, instance: `panel-server-${id}` },
    client: { agentMod, instance: `panel-client-${id}` },
  });
  try {
    const mc = minecraft(pair);
    const { server, client } = mc;
    const settle = () => client.settle({ barrier: true, requireNoScreen: false });
    async function open() {
      await input.key(client, { keybind: "key.sneak", action: "press" });
      try {
        await tick.step(server, 5);
        await settle();
        assert.equal((await player.useItem(client)).consumed, true);
      } finally {
        await input.key(client, { keybind: "key.sneak", action: "release" });
      }
      await settle();
    }
    async function click(button) {
      const positions = await client.run(buttons);
      assert.ok(positions[button], `Missing ${button} in ${JSON.stringify(positions)}`);
      // LDLib dispatches mouse-down to the element under the pointer in the last rendered frame.
      await input.move(client, positions[button]);
      await settle();
      await input.click(client, positions[button], { route: "screen" });
      await settle();
    }

    await world.command(server, [
      "fill 0 -61 0 4 -61 5 minecraft:stone",
      "tp @p 1.5 -60 3.5",
      "setblock 1 -60 1 minecraft:barrel",
      "item replace entity @p weapon.mainhand with folkways_core:colony_book",
    ]);
    await tick.sprint(server, 10);
    await settle();
    await open();
    await screen.waitForResourceReload(client);
    const panel = await readPanel(client);
    assert.ok(panel.elements.some(element => element.id === "found"));
    await click("found");
    assert.equal(await server.run(count), 0);
    await click("close");
    await tick.step(server, 5);
    await player.clickBlock(mc, { x: 1, y: -60, z: 1 }, { face: "south", button: "left" });
    await world.command(server, "item replace entity @p weapon.offhand with minecraft:bread 5");
    await settle();
    await open();
    await click("SET");
    assert.equal(await server.run(count), 5);
    await click("MORE");
    assert.equal(await server.run(count), 6);
    await click("LESS");
    assert.equal(await server.run(count), 5);
    await click("CLEAR");
    assert.equal(await server.run(count), 0);
    await world.command(server, "execute positioned 2.5 -60 1.5 run folkways recruit");
    await click("work");
    assert.ok(!(await client.run(buttons)).SET);
    const before = await server.run(assignments);
    await click("priority");
    assert.notEqual((await server.run(assignments)).priorities, before.priorities);
    await click("allow");
    assert.notEqual((await server.run(assignments)).allowed, before.allowed);
    await click("storage");
    await world.command(server, "item replace entity @p weapon.mainhand with minecraft:air");
    await settle();
    await click("SET");
    assert.equal(await server.run(count), 0);
    await world.command(server, "item replace entity @p weapon.mainhand with folkways_core:colony_book");
    await settle();
    await click("panel");
    assert.ok((await client.run(buttons))["folkways.charter.heading"]);
    console.log("Colony Book founding, stock, workforce, held-book checks and main menu passed");
  } finally {
    await pair.close();
  }
}
