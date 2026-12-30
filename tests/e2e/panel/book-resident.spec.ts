import { expect, test } from "@playwright/test";
import { defineTask, input, javaTask, screen, tick } from "@izakyl/blockwright-minecraft";
import { ancestorsOf, panelElements } from "../../ldlib2";
import { foundColonyFast, waitForGroundedPlayer } from "../../shared/colony/colony-founding";
import { launchPair, type E2EPair } from "../../shared/harness/pair";
import { tracePath } from "../../shared/harness/out-paths";
import { seededServer } from "../../shared/harness/mod-settings";
import { BUDGET } from "../../shared/harness/budgets";
import { frames } from "../../shared/harness/bw-helpers";
import { newRunId } from "../../shared/harness/run-id";
import { mustCommand } from "../../shared/ui/world-ui";
import { entityNameNbt } from "../../platforms/items";

const WINDOW = "folkways.window.resident";
const RESIDENT = "folkways_vanilla:resident";

/** The name of the creature under the crosshair, as the client has it, or none. */
const AIMED_AT = defineTask<void, string>({
  name: "folkways.book-resident.aimed", side: "client",
  source: javaTask({ imports: ["net.minecraft.client.Minecraft", "net.minecraft.world.phys.EntityHitResult"], body: `
return ((Minecraft)ctx.client()).hitResult instanceof EntityHitResult hit ? hit.getEntity().getName().getString() : "";
` }),
});

test("the book used on a resident opens that resident's window, and on any other creature the colony's panel", async ({}, testInfo) => {
  test.setTimeout(BUDGET.heavy);
  const run = newRunId();
  let pair: E2EPair | undefined;
  try {
    pair = await launchPair({
      server: { trace: tracePath("e2e", `book-resident-server-${run}`), instance: seededServer(`book-resident-server-${run}`) },
      client: { trace: tracePath("e2e", `book-resident-client-${run}`), instance: `book-resident-client-${run}` },
    });
    const { server, client } = pair;
    const player = await waitForGroundedPlayer(server);
    const origin = { x: Math.round(player.pos.x) + 4, y: Math.round(player.pos.y), z: Math.round(player.pos.z) + 4 };
    await foundColonyFast(server, client, player.name, { origin, residentCount: 2 });
    const [x, y, z] = [origin.x + 0.5, origin.y, origin.z + 5.5];
    await mustCommand(server, `execute as @e[type=${RESIDENT}] run data merge entity @s {NoAI:1b}`);
    await mustCommand(server, `tag @e[type=${RESIDENT},limit=1] add aimed`);
    await mustCommand(server, `data merge entity @e[tag=aimed,limit=1] {CustomName:${entityNameNbt("Aimed At")}}`);
    await mustCommand(server, `data merge entity @e[type=${RESIDENT},tag=!aimed,limit=1] {CustomName:${entityNameNbt("Someone Else")}}`);
    // Out of the line of sight, wherever the founding left it.
    await mustCommand(server, `tp @e[type=${RESIDENT},tag=!aimed,limit=1] ${x + 5} ${y} ${z - 4}`);

    // The creature stands right before the player, who looks level at its chest.
    const use = async (target: string, name: string) => {
      await screen.dismiss(client);
      await mustCommand(server, `tp ${target} ${x} ${y} ${z}`);
      await mustCommand(server, `tp ${player.name} ${x} ${y} ${z + 2} 180 15`);
      // The client moves a teleported creature over several of its own ticks, and a short sprint may give it none.
      await expect.poll(async () => {
        await tick.sprint(server, 5);
        await frames(client, 5);
        return client.run(AIMED_AT, undefined);
      }, { message: `the player looks at ${target}`, intervals: [50], timeout: 20_000 }).toBe(name);
      await input.button(client, { button: "right", action: "press" });
      await input.button(client, { button: "right", action: "release" });
    };
    const shown = async () => {
      const all = await panelElements(client);
      const open = all.some(element => element.id === "folkways.window.close.resident" && element.displayed !== false && element.width > 0);
      return {
        book: all.some(element => element.id === "folkways.tab.residents"),
        resident: open ? all.filter(element => element.id === WINDOW || ancestorsOf(all, element).some(parent => parent.id === WINDOW))
          .map(element => element.text ?? "").join(" ") : "",
      };
    };
    const settled = async (check: (now: Awaited<ReturnType<typeof shown>>) => boolean, message: string) => expect.poll(async () => {
      await tick.sprint(server, 3);
      await frames(client, 3);
      return check(await shown().catch(() => ({ book: false, resident: "" })));
    }, { message, timeout: 10_000 }).toBe(true);

    await use("@e[tag=aimed,limit=1]", "Aimed At");
    await settled(now => now.resident.includes("Aimed At"), "the window of the resident aimed at opens");

    await screen.dismiss(client);
    await mustCommand(server, `tp @e[tag=aimed,limit=1] ${x + 5} ${y} ${z}`);
    await mustCommand(server, `summon minecraft:cow ${x} ${y} ${z} {NoAI:1b,Tags:["stranger"]}`);
    await use("@e[tag=stranger,limit=1]", "Cow");
    await settled(now => now.book, "the book opens");
    expect((await shown()).resident, "nobody's window stands open").toBe("");
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});
