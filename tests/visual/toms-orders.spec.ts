import { expect, test } from "@playwright/test";
import { input, screen, tick, world, type MinecraftClient, type MinecraftServer } from "@izakyl/blockwright-minecraft";
import { waitForGroundedPlayer, type Vec } from "../shared/colony/colony-founding";
import { VisualRun } from "../shared/capture/visual-kit";
import { BUDGET } from "../shared/harness/budgets";
import { frames, tryCommand } from "../shared/harness/bw-helpers";
import { seededServer } from "../shared/harness/mod-settings";
import { tracePath } from "../shared/harness/out-paths";
import { launchPair, type E2EPair } from "../shared/harness/pair";
import { newRunId } from "../shared/harness/run-id";
import {
  gridSlot, openTomsRequests, openTomsTerminal, orderAtTomsTerminal, searchTerminal, showColonyGoods,
  stageTomsNetwork, terminalFrame, TOMS_LABELS,
} from "../shared/ui/toms-orders";

const BREAD = "minecraft:bread";

async function labels(client: MinecraftClient) {
  return (await screen.widgets(client)).filter(widget => widget.visible).map(widget => widget.label ?? "");
}

async function settle(client: MinecraftClient, server: MinecraftServer, ticks = 6) {
  for (let i = 0; i < ticks; i++) {
    await tick.sprint(server, 1);
    await frames(client, 2);
  }
}

// A Tom's terminal that is a colony store orders from the colony: a button in the terminal's own column mixes the
// goods the colony can make into the grid at count 0, clicking one asks how many and whether once or kept in stock,
// and a second button lists this network's requests.
test("ordering smelted goods from the colony at a Tom's storage terminal", async ({}, testInfo) => {
  test.setTimeout(BUDGET.heavy);
  const run = new VisualRun("toms-orders");
  const runId = newRunId();
  let pair: E2EPair | undefined;
  let server: MinecraftServer;
  let client: MinecraftClient;
  try {
    pair = await launchPair({
      config: "blockwright.toml#storage_toms",
      server: { trace: tracePath("visual", "toms-orders-server"), instance: seededServer(`visual-toms-orders-server-${runId}`) },
      client: { trace: tracePath("visual", "toms-orders-client"), instance: `visual-toms-orders-client-${runId}` },
    });
    ({ server, client } = pair);
    const grounded = await waitForGroundedPlayer(server);
    const name = grounded.name;
    const origin: Vec = { x: Math.round(grounded.pos.x), y: Math.round(grounded.pos.y), z: Math.round(grounded.pos.z) };
    await tryCommand(server, `op ${name}`);
    await world.command(server, `gamemode creative ${name}`);
    await tryCommand(server, "gamerule doDaylightCycle false");
    await tryCommand(server, "time set day");
    const terminal: Vec = { x: origin.x, y: origin.y, z: origin.z + 3 };
    await tryCommand(server, `fill ${terminal.x - 5} ${terminal.y} ${terminal.z - 3} ${terminal.x + 4} ${terminal.y + 3} ${terminal.z + 3} minecraft:air`);
    await world.command(server, `tp ${name} ${terminal.x + 0.5} ${terminal.y} ${terminal.z - 1.5} 0 35`);
    await tick.sprint(server, 5);
    const staged = await stageTomsNetwork(server, name, terminal, { "minecraft:raw_iron": 32, [BREAD]: 12 });
    run.note("staged", staged);
    expect(staged.enrolled.terminal, "the book enrols the terminal and its network").toBe("Went[]");

    await openTomsTerminal(client, server, terminal);
    const toggle = (await screen.widgets(client)).find(widget => widget.label === TOMS_LABELS.show)!;
    const requestsButton = (await screen.widgets(client)).find(widget => widget.label === TOMS_LABELS.requests)!;
    const frame = await terminalFrame(client);
    run.note("column", { toggle, requestsButton, frame: { left: frame.left, top: frame.top } });
    expect(toggle.x, "the toggle stands in the terminal's left column").toBeLessThan(frame.left);
    expect(requestsButton.x).toBe(toggle.x);
    expect(requestsButton.y).toBe(toggle.y + 18);
    await input.move(client, { x: toggle.x + 8, y: toggle.y + 8 });
    await frames(client, 3);
    await run.shot(client, "01-toggle-button", {
      subject: "The terminal's left column gains a colony-goods toggle and a requests button under Tom's own buttons; the toggle's hint shows",
      worldState: { terminal, colony: staged.colony_id },
      hard: true,
    });

    await showColonyGoods(client, server);
    await input.move(client, gridSlot(frame, 0));
    await frames(client, 3);
    await run.shot(client, "02-colony-goods", {
      subject: "With the toggle on, goods the colony can make (smelted at its furnace) fill the empty grid at count 0; the hovered one's tooltip says it can be ordered",
      worldState: {},
      hard: true,
    });

    const order: Record<string, unknown> = {};
    await orderAtTomsTerminal(client, server, {
      item: "Iron Ingot",
      amount: 16,
      beforeConfirm: async () => {
        order.once = await labels(client);
        order.amount = (await screen.widgets(client)).find(widget => widget.className.includes("EditBox"))?.value;
        await run.shot(client, "03-order-once", {
          subject: "Clicking the count-0 iron ingot opens Tom's-style order window over the terminal: 16 set with the steps, ordered once",
          worldState: { order },
          hard: true,
        });
      },
    });
    expect(order.once).toContain(TOMS_LABELS.once);
    expect(order.amount, "the steps set 16").toBe("16");

    await orderAtTomsTerminal(client, server, {
      item: "Glass",
      amount: 32,
      keep: true,
      button: "middle",
      beforeConfirm: async () => {
        order.keep = await labels(client);
        await run.shot(client, "04-order-keep", {
          subject: "Middle-clicking the count-0 glass, the order window switched to keep 32 in stock with a standing order",
          worldState: { order },
          hard: true,
        });
      },
    });
    expect(order.keep).toContain(TOMS_LABELS.keep);
    run.note("order", order);

    await searchTerminal(client, server, "");
    await openTomsRequests(client, server);
    const listed = await labels(client);
    run.note("requests", listed);
    expect(listed).toContain("16 × Iron Ingot");
    expect(listed).toContain("32 × Glass");
    expect(listed.some(label => label.startsWith("Kept at 32"))).toBe(true);
    expect(listed.some(label => ["Waiting", "In progress", "Stalled"].includes(label))).toBe(true);
    await run.shot(client, "05-requests", {
      subject: "The requests window lists only this network's requests: 16 iron ingots once and 32 glass kept in stock, each with its state and a cancel button",
      worldState: { listed },
      hard: true,
    });

    await screen.clickWidget(client, { label: "Cancel Iron Ingot" });
    let gone = false;
    for (let attempt = 0; attempt < 40 && !gone; attempt++) {
      await settle(client, server, 1);
      gone = !(await labels(client)).includes("16 × Iron Ingot");
    }
    expect(gone, "cancelling withdraws the request").toBe(true);
    expect(await labels(client)).toContain("32 × Glass");
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});
