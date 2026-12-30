import { usesValueInput } from "../../shared/harness/platform";
import { expect, test } from "@playwright/test";
import { defineTask, javaTask, reflect, tick, world } from "@izakyl/blockwright-minecraft";
import { foundColonyFast, foundingBox, waitForGroundedPlayer } from "../../shared/colony/colony-founding";
import { mustCommand } from "../../shared/ui/world-ui";
import { launchPair, type E2EPair } from "../../shared/harness/pair";
import { seededServer } from "../../shared/harness/mod-settings";
import { newRunId } from "../../shared/harness/run-id";
import { twins } from "../../shared/harness/stage";
import { commandPos, tryCommand } from "../../shared/harness/bw-helpers";
import { BUDGET } from "../../shared/harness/budgets";
import { ensureOut, tracePath } from "../../shared/harness/out-paths";

// Real colony scheduling and room surveys, beyond the isolated action/geometry game tests.
for (const stage of twins()) test(stage.title("residents use idle activities and report a bedroom's grade and mood sources"), async ({}, testInfo) => {
  test.setTimeout(BUDGET.quick);
  ensureOut("e2e");
  const run = newRunId();
  let pair: E2EPair | undefined;
  try {
    pair = await launchPair({
      config: stage.config,
      server: { instance: seededServer(stage.name(`living-server-${run}`)), trace: tracePath("e2e", stage.name("living-server")) },
      client: { instance: stage.name(`living-client-${run}`), trace: tracePath("e2e", stage.name("living-client")) },
      snapshot: { containers: [], entityTypes: ["folkways_vanilla:resident"] },
    });
    const { server, client } = pair;
    const player = await waitForGroundedPlayer(server);
    const origin = { x: Math.round(player.pos.x) + 4, y: Math.round(player.pos.y), z: Math.round(player.pos.z) + 4 };
    const box = foundingBox(origin);
    await stage.lay(server, box);
    const at = (x: number, y: number, z: number) => commandPos(stage.at({ x, y, z }));
    await tryCommand(server, `fill ${at(box.min.x, origin.y - 1, box.min.z)} ${at(box.max.x, origin.y - 1, box.max.z)} minecraft:stone`);
    await foundColonyFast(server, client, player.name, { origin, residentCount: 2, stage, withBeds: true });
    // Complete a survey before building, so the test exercises the periodic refresh of command changes.
    await tick.sprint(server, 100);
    const residents = await world.entities(server, { dimension: "minecraft:overworld", types: ["folkways_vanilla:resident"], limit: 10 });
    expect(residents.entities.length).toBe(2);
    expect((await details(server, residents.entities[0].uuid)).join("\n")).toContain("Not a room");
    const { x, y, z } = origin;
    // Keep residents off the cells about to become solid walls, furniture and roof.
    const clear = stage.stand({ x: x + 2.5, y, z: z + 2.5 });
    await mustCommand(server, `tp @e[type=folkways_vanilla:resident] ${clear.x} ${clear.y} ${clear.z}`);
    await mustCommand(server, `fill ${at(x - 1, y, z - 1)} ${at(x - 1, y + 2, z + 4)} minecraft:stone`);
    await mustCommand(server, `fill ${at(x + 5, y, z - 1)} ${at(x + 5, y + 2, z + 4)} minecraft:stone`);
    await mustCommand(server, `fill ${at(x, y, z - 1)} ${at(x + 4, y + 2, z - 1)} minecraft:stone`);
    await mustCommand(server, `fill ${at(x, y, z + 4)} ${at(x + 4, y + 2, z + 4)} minecraft:stone`);
    await mustCommand(server, `fill ${at(x - 1, y + 3, z - 1)} ${at(x + 5, y + 3, z + 4)} minecraft:stone`);
    await mustCommand(server, `setblock ${at(x - 1, y, z + 2)} minecraft:oak_door[half=lower,facing=west]`);
    await mustCommand(server, `setblock ${at(x - 1, y + 1, z + 2)} minecraft:oak_door[half=upper,facing=west]`);
    await mustCommand(server, `setblock ${at(x + 4, y, z + 2)} minecraft:chest`);
    await mustCommand(server, `setblock ${at(x + 4, y, z + 3)} minecraft:potted_dandelion`);
    await mustCommand(server, `setblock ${at(x + 1, y, z + 2)} minecraft:red_carpet`);
    await mustCommand(server, `setblock ${at(x + 2, y + 3, z + 1)} minecraft:glowstone`);
    // Commands bypass placement events, so allow the 600-tick cache to expire and the survey to finish.
    await tick.sprint(server, 800);
    const life = await details(server, residents.entities[0].uuid);
    expect(life.join("\n")).toContain("Fine Bedroom · Completeness 4 · Spaciousness 3 · Comfort 4");
    expect(life.join("\n")).toContain("Add 4 floor blocks");
    expect(life.join("\n")).toContain("Mood");
    expect(life.join("\n")).toContain("Recreation");
    expect(life.join("\n")).not.toContain("folkways.");

    const seen = new Set<string>();
    for (let i = 0; i < 25; i++) {
      await tick.sprint(server, 40);
      for (const resident of residents.entities) {
        const state = await reflect.invoke(server, { target: { kind: "entity", uuid: resident.uuid }, method: "leisureMotion", returnType: "java.lang.String" });
        if (typeof state.returned === "string" && state.returned) seen.add(state.returned);
      }
    }
    expect([...seen], "the real scheduler should run visible idle activities").not.toHaveLength(0);
    expect([...seen].every(kind => ["strolling", "petting", "relaxing"].includes(kind))).toBe(true);
    await mustCommand(server, `setblock ${at(x, y + 3, z)} minecraft:air`);
    // Commands bypass player placement events; the bounded periodic survey must notice those changes too.
    await tick.sprint(server, 800);
    expect((await details(server, residents.entities[0].uuid)).join("\n")).toContain("Not a room");
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});

// The resident window's living reading, written out as its lines read.
const READING = defineTask<{ uuid: string }, { lines: string }>({
  name: "folkways.living-effects.reading",
  side: "server",
  source: javaTask({
    imports: ["net.minecraft.server.MinecraftServer", "net.minecraft.network.chat.Component",
      "io.github.izakyl.folkways.core.resident.api.Body", "io.github.izakyl.folkways.core.front.api.ui.Pages",
      "io.github.izakyl.folkways.vanilla.person.living.LivingContent"],
    body: `
var level = ((MinecraftServer)ctx.server()).overworld();
var body = (Body)level.getEntity(UUID.fromString(Args.of(ctx).string("uuid")));
var read = LivingContent.reading(body);
var lines = new ArrayList<String>();
if (read.contains("room")) { lines.add(Pages.readText(level.registryAccess(), read.get("room")).getString()); }
if (read.contains("advice")) { lines.add(Pages.readText(level.registryAccess(), read.get("advice")).getString()); }
if (read.contains("mood")) { lines.add(Component.translatable("folkways.mood.title").getString() + " " + read.${usesValueInput() ? 'getIntOr("mood", 0)' : 'getInt("mood")'}); }
var reasons = read.${usesValueInput() ? "getCompoundOrEmpty" : "getCompound"}("reasons");
for (var reason : new TreeSet<>(reasons.${usesValueInput() ? "keySet" : "getAllKeys"}())) {
  lines.add(Component.translatable("folkways.mood.reason." + reason, String.valueOf(reasons.${usesValueInput() ? 'getIntOr(reason, 0)' : 'getInt(reason)'})).getString());
}
return Map.of("lines", String.join("\\n", lines));
`,
  }),
});

async function details(server: any, uuid: string): Promise<string[]> {
  const { lines } = await server.run(READING, { uuid });
  const result = lines ? lines.split("\n") : [];
  expect(result.length, "life details should contain translated lines").toBeGreaterThan(0);
  return result;
}
