import { expect, test } from "@playwright/test";
import { isForge } from "../../shared/harness/platform";
import { defineTask, javaTask, tick } from "@izakyl/blockwright-minecraft";
import { withServer } from "../../shared/harness/server";

// These exercise Forge's ColonyCommands and stock-target panel. The planner's
// Orders.keep API and shared Colony Book tools have their own cross-version specs.
const commands = [
  ["@haul", "the Forge stock command preserves tagged cargo across a restart", () => import("../../platforms/forge1201/haul.mjs")],
  ["@production", "Forge workshop commands craft and release stock targets", () => import("../../platforms/forge1201/production.mjs")],
  ["@panel", "the Forge stock panel changes targets and workforce assignments", () => import("../../platforms/forge1201/panel.mjs")],
  ["@book", "the Forge book gestures register a store and recruit a resident", () => import("../../platforms/forge1201/book.mjs")],
] as const;

for (const [tag, title, load] of commands) {
  test(title, { tag }, async () => {
    test.skip(!isForge(), "This command and stock-target API is specific to Forge ColonyCommands.");
    await (await load()).runScenario();
  });
}

const laborTicks = defineTask<void, number>({
  name: "folkways.forge.laborTicks",
  side: "server",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.runtime.Labor"],
    body: `
var running = Labor.class.getDeclaredField("running");
running.setAccessible(true);
var counter = Labor.class.getDeclaredField("simulationTicks");
counter.setAccessible(true);
return counter.getInt(running.get(null));
`,
  }),
});

test("Forge labor advances only on simulated world ticks", { tag: "@clock" }, async () => {
  test.skip(!isForge(), "The legacy simulation clock is specific to Forge 1.20.1.");
  await withServer("labor-clock", {}, async server => {
    const initial = await tick.status(server);
    const initialLabor = await server.run(laborTicks);

    async function checkFrozen(elapsed: number) {
      const { tick: loop } = await tick.status(server);
      await expect.poll(async () => (await tick.status(server)).tick).toBeGreaterThan(loop + 2);
      expect(await tick.status(server)).toMatchObject({
        frozen: true, stepping: false, sprinting: false, gameTime: initial.gameTime + elapsed,
      });
      expect(await server.run(laborTicks)).toBe(initialLabor + elapsed);
    }

    await checkFrozen(0);
    await tick.step(server, 1);
    await checkFrozen(1);
    await tick.step(server, 3);
    await checkFrozen(4);
    await tick.sprint(server, 40);
    await checkFrozen(44);
  });
});
