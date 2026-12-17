import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { defineTask, input, javaTask, launchPair, minecraft, player, screen, tick, world } from "./blockwright.mjs";

const offers = defineTask({
  name: "folkways.forge.construction",
  side: "client",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.front.api.ui.BoxOffers",
      "io.github.izakyl.folkways.core.front.api.ui.PathOffers",
      "io.github.izakyl.folkways.core.front.api.ui.Placing",
    ],
    body: `
return Map.of(
    "box", BoxOffers.all().stream().map(o -> o.id().toString()).toList(),
    "path", PathOffers.all().stream().map(o -> o.id().toString()).toList(),
    "shelves", Placing.shelves().size());
`,
  }),
});

const terminalScreen = defineTask({
  name: "folkways.forge.terminalScreen",
  side: "client",
  source: javaTask({
    body: `
var screen = Class.forName("appeng.client.gui.me.common.MEStorageScreen");
return java.util.Arrays.stream(screen.getDeclaredFields())
    .anyMatch(field -> field.getName().contains("folkways$recipes"));
`,
  }),
});

async function run(profile) {
  const id = randomUUID();
  const agentMod = process.env.FORGE_AGENT;
  const pair = await launchPair({
    config: "blockwright-forge.toml" + (profile ? "#" + profile : ""),
    loader: "forge",
    server: { agentMod, instance: `ui-server-${id}` },
    client: { agentMod, instance: `ui-client-${id}` },
  });
  try {
    const { server, client } = minecraft(pair);
    if (profile === "storage_ae2") assert.equal(await client.run(terminalScreen), true);
    const registered = await client.run(offers);
    assert.ok(registered.box.includes("folkways_core:capture_blueprint"));
    assert.ok(registered.box.includes("folkways_core:draft"));
    assert.ok(registered.path.includes("folkways_core:draft_path"));
    assert.ok(registered.shelves > 0);

    await world.command(server, [
      "tp @p 1.5 -60 3.5 0 0",
      "item replace entity @p weapon.mainhand with folkways_core:colony_book",
    ]);
    await tick.sprint(server, 10);
    await client.settle({ barrier: true });
    assert.equal((await player.useItem(client)).consumed, true);
    await tick.sprint(server, 10);
    await client.settle({ barrier: true });
    await input.key(client, { keybind: "key.folkways.overhead" });
    await screen.waitFor(client, "OverheadScreen");

    // The layer toggle at the right edge carries the same name as the tool on the left.
    const buttons = await screen.widgets(client);
    const tool = buttons.filter(button => button.label === "Districts").sort((a, b) => a.x - b.x)[0];
    assert.ok(tool, "The view from above must offer the district tool");
    await input.click(client, { x: Math.round(tool.x + tool.width / 2), y: Math.round(tool.y + tool.height / 2) });
    await tick.sprint(server, 20);
    await client.settle({ barrier: true, requireNoScreen: false });
    const labels = (await screen.widgets(client)).map(button => button.label);
    for (const label of ["Residential", "Farm", "Forestry", "Road", "Paint", "Erase", "Auto damage control"]) {
      assert.ok(labels.includes(label), `Missing ${label} in ${JSON.stringify(labels)}`);
    }
    assert.ok(!labels.includes("Complete immediately"), "Survival cannot complete construction instantly");
    console.log("Forge construction tools and district palette passed", profile || "default");
  } finally {
    await pair.close();
  }
}

const profiles = process.argv.slice(2);
for (const profile of profiles.length ? profiles : [""]) await run(profile);
