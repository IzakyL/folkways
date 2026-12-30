import { expect, test } from "@playwright/test";
import { defineTask, input, javaTask, player, screen, tick, world } from "@izakyl/blockwright-minecraft";
import { BIND_COLONY, runColonyTask } from "../../shared/colony/colony-tasks";
import { buttonLabels, pressButton } from "../../shared/colony/district-tool";
import { tracePath } from "../../shared/harness/out-paths";
import { launchPair, type E2EPair } from "../../shared/harness/pair";
import { newRunId } from "../../shared/harness/run-id";

const offers = defineTask<undefined, { box: string[]; path: string[]; shelves: number }>({
  name: "folkways.client.construction",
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

const terminalScreen = defineTask<undefined, boolean>({
  name: "folkways.client.terminalScreen",
  side: "client",
  source: javaTask({
    body: `
var screen = Class.forName("appeng.client.gui.me.common.MEStorageScreen");
return java.util.Arrays.stream(screen.getDeclaredFields())
    .anyMatch(field -> field.getName().contains("folkways$recipes"));
`,
  }),
});

const handoff = defineTask<undefined, boolean>({
  name: "folkways.client.createHandoff",
  side: "client",
  source: javaTask({
    imports: ["com.simibubi.create.content.schematics.client.tools.ToolType"],
    body: `
var tools = ToolType.getTools(false);
var handoff = tools.stream().filter(tool -> tool.name().equals("FOLKWAYS_HAND_OFF")).findFirst().orElseThrow();
return !handoff.getDisplayName().getString().isBlank() && !handoff.getDescription().isEmpty();
`,
  }),
});

const profiles = [
  "default", "ae2", "carts", "golems", "carving", "storage_toms", "accessories", "curios",
  "emi", "jei", "jech", "shoulder", "appleskin",
];

async function launch(profile: string) {
  const run = `tools-${profile}-${newRunId()}`;
  return launchPair({
    config: profile === "default" ? undefined : "blockwright.toml#" + profile,
    server: { instance: run + "-server", trace: tracePath("e2e", run + "-server") },
    client: { instance: run + "-client", trace: tracePath("e2e", run + "-client") },
  });
}

for (const profile of profiles) {
  test(`construction offers and survival district tools with ${profile}`, async ({}, testInfo) => {
    const pair = await launch(profile);
    try {
      if (profile === "ae2") {
        expect(await pair.client.run(terminalScreen, undefined), "AE2 terminal recipe toggle was injected").toBe(true);
      }
      await checkTools(pair);
    } catch (error) {
      pair.failing(error);
      throw error;
    } finally {
      await pair.teardown(testInfo);
    }
  });
}

async function checkTools({ server, client }: E2EPair) {
  const registered = await client.run(offers, undefined);
  expect(registered.box).toContain("folkways_core:capture_blueprint");
  expect(registered.box).toContain("folkways_core:draft");
  expect(registered.path).toContain("folkways_core:draft_path");
  expect(registered.shelves).toBeGreaterThan(0);

  await world.command(server, [
    "tp @p 1.5 -60 3.5 0 0",
    "item replace entity @p weapon.mainhand with folkways_core:colony_book",
  ]);
  // An unbound book opens the charter. The overhead tools require an active colony.
  await runColonyTask(server, BIND_COLONY, { player: (await world.players(server))[0].name });
  await tick.sprint(server, 10);
  await client.settle({ barrier: true });
  expect((await player.useItem(client)).consumed).toBe(true);
  await tick.sprint(server, 10);
  await client.settle({ barrier: true, requireNoScreen: false });
  await screen.dismiss(client);
  await input.key(client, { keybind: "key.folkways.overhead" });
  await screen.waitFor(client, "OverheadScreen");
  await pressButton(client, "Districts");
  await tick.sprint(server, 20);
  await client.settle({ barrier: true, requireNoScreen: false });
  const labels = await buttonLabels(client);
  for (const label of ["Residential", "Farm", "Forestry", "Road", "Paint", "Erase", "Auto repair"]) {
    expect(labels).toContain(label);
  }
  expect(labels).not.toContain("Complete immediately");
}

test("Create offers a named and documented schematic handoff tool", async ({}, testInfo) => {
  const pair = await launch("create");
  try {
    expect(await pair.client.run(handoff, undefined)).toBe(true);
  } catch (error) {
    pair.failing(error);
    throw error;
  } finally {
    await pair.teardown(testInfo);
  }
});
