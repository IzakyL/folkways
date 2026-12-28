import { expect, test } from "@playwright/test";
import { input, screen, tick, world, type MinecraftClient } from "@izakyl/blockwright-minecraft";
import { VisualRun } from "../shared/capture/visual-kit";
import { QUIET_TOASTS } from "../shared/capture/ponder";
import { foundColonyFast, waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { RESIZE } from "../shared/combat/rts-fixtures";
import { BUDGET } from "../shared/harness/budgets";
import { frames } from "../shared/harness/bw-helpers";
import { seededServer } from "../shared/harness/mod-settings";
import { tracePath } from "../shared/harness/out-paths";
import { launchPair, type E2EPair } from "../shared/harness/pair";
import { waitForResourceReload } from "../shared/harness/resource-reload";
import { newRunId } from "../shared/harness/run-id";
import { ENABLE, EXCHANGE, LANGUAGE, PLACE, SCENE, START } from "../shared/talk/talk-tasks";

const KEY_ESCAPE = 256;

async function labels(client: MinecraftClient) {
  return (await screen.widgets(client)).map(widget => widget.label ?? "");
}

async function waitForLabel(client: MinecraftClient, pattern: RegExp, message: string) {
  await expect.poll(async () => {
    await frames(client, 3);
    return (await labels(client)).some(label => pattern.test(label));
  }, { timeout: 8_000, message }).toBe(true);
}

async function press(client: MinecraftClient, pattern: RegExp, backwards = false) {
  const widget = (await screen.widgets(client)).find(one => pattern.test(one.label ?? ""));
  expect(widget, `a button matching ${pattern} among ${JSON.stringify(await labels(client))}`).toBeTruthy();
  await input.click(client, { x: Math.round(widget!.x + widget!.width / 2), y: Math.round(widget!.y + widget!.height / 2) },
    backwards ? { modifiers: ["shift"] } : {});
  await frames(client, 5);
}

// Clicks a text field (the index-th one on the screen) and types into it.
async function fill(client: MinecraftClient, index: number, text: string) {
  const boxes = (await screen.widgets(client)).filter(widget => /EditBox/.test(widget.className + (widget.superClassName ?? "")));
  expect(boxes.length, "the profile's text fields").toBeGreaterThan(index);
  const box = boxes[index];
  await input.click(client, { x: Math.round(box.x + box.width / 2), y: Math.round(box.y + box.height / 2) });
  await input.key(client, { text });
  await frames(client, 3);
}

test("resident talk: speech bubbles in the world, then its settings and AI profiles through the mod list", async ({}, testInfo) => {
  test.setTimeout(BUDGET.heavy);
  const run = new VisualRun("talk");
  const runId = newRunId();
  let pair: E2EPair | undefined;
  try {
    pair = await launchPair({
      config: "blockwright.toml#talk",
      server: { instance: seededServer(`visual-talk-server-${runId}`), trace: tracePath("visual", "talk-server") },
      client: { instance: `visual-talk-client-${runId}`, trace: tracePath("visual", "talk-client") },
    });
    const { server, client } = pair;
    await client.run(RESIZE, { width: 1920, height: 1080, scale: 2 });
    expect(await client.run(ENABLE, { enabled: false }), "no conversation but the staged ones").toBe(false);
    const player = await waitForGroundedPlayer(server);
    const origin = { x: Math.round(player.pos.x) + 4, y: Math.round(player.pos.y), z: Math.round(player.pos.z) + 4 };
    const colony = await foundColonyFast(server, client, player.name, { origin, residentCount: 2 });
    await client.run(QUIET_TOASTS);
    const residents = (await world.entities(server, { dimension: "minecraft:overworld", types: ["folkways_vanilla:resident"], limit: 10 })).entities;
    expect(residents).toHaveLength(2);

    // The same deterministic conversation as the talk e2e: two residents side by side, facing the player.
    const scene = { first: residents[0].uuid, second: residents[1].uuid, x: origin.x + 2, y: origin.y, z: origin.z + 5, half: 1.25 };
    await world.command(server, `tp ${player.name} ${scene.x} ${origin.y} ${scene.z - 4.5} 0 0`);
    await world.command(server, `item replace entity ${player.name} weapon.mainhand with minecraft:air`);
    expect(await server.run(PLACE, scene)).toBe(true);
    await expect.poll(async () => { await tick.step(server, 5); await frames(client, 2); return client.run(SCENE, scene); },
      { timeout: 30_000, intervals: [100] }).toBe(true);
    const start = { colony: String(colony.evidence.colonyId), first: scene.first, second: scene.second };
    expect(await client.run(ENABLE, { enabled: true })).toBe(true);
    expect(await server.run(START, start)).toBe(true);
    for (let line = 0; line < 2; line++) {
      if (line > 0) {
        await expect.poll(async () => { await tick.step(server, 10); await frames(client, 2); return (await client.run(EXCHANGE, undefined)).line; },
          { timeout: 30_000, intervals: [100] }).toBe(line);
      }
      await expect.poll(async () => { await frames(client, 2); const state = await client.run(EXCHANGE, undefined);
        return state.line === line && state.rendered; }, { timeout: 20_000, intervals: [100] }).toBe(true);
      const state = await client.run(EXCHANGE, undefined);
      expect(state.anchor, "the bubble hangs over the speaker").toBe(state.speaker);
      expect(state.text).not.toContain("folkways.talk.");
      await run.shot(client, `0${line + 1}-bubble-line-${line + 1}`, {
        subject: `Speech bubble, line ${line + 1}: "${state.text}" over ${line === 0 ? "the first" : "the other"} speaker`,
        worldState: state, hard: true,
      });
    }
    const close = { ...scene, half: 0.4 };
    expect(await server.run(PLACE, close)).toBe(true);
    await expect.poll(async () => { await tick.step(server, 5); await frames(client, 2); return client.run(SCENE, close); },
      { timeout: 30_000, intervals: [100] }).toBe(true);
    await expect.poll(async () => { await frames(client, 2); return (await client.run(EXCHANGE, undefined)).rendered; }).toBe(true);
    await run.shot(client, "03-bubble-close", {
      subject: "Two speakers almost shoulder to shoulder: the bubble keeps clear of its neighbour",
      worldState: await client.run(EXCHANGE, undefined), hard: true,
    });
    await client.run(LANGUAGE, { locale: "zh_cn" });
    await waitForResourceReload(client);
    // Expire the English exchange before starting a fresh one in Chinese.
    await expect.poll(async () => { await tick.step(server, 50); await frames(client, 2); return (await client.run(EXCHANGE, undefined)).count; },
      { timeout: 30_000 }).toBe(0);
    expect(await server.run(PLACE, scene)).toBe(true);
    await expect.poll(async () => { await tick.step(server, 5); await frames(client, 2); return client.run(SCENE, scene); }).toBe(true);
    expect(await server.run(START, start)).toBe(true);
    await expect.poll(async () => { await frames(client, 2); const state = await client.run(EXCHANGE, undefined);
      return state.count === 1 && state.rendered; }, { timeout: 30_000 }).toBe(true);
    const chinese = await client.run(EXCHANGE, undefined);
    expect(chinese.text).toMatch(/[㐀-鿿]/);
    await run.shot(client, "04-bubble-zh-cn", {
      subject: "A speech bubble in Chinese: CJK glyphs fit the plate", worldState: chinese, hard: true,
    });
    await client.run(LANGUAGE, { locale: "en_us" });
    await waitForResourceReload(client);
    await tick.step(server, 400);

    // Settings through the game's own way in: the pause menu, Mods, the talk mod, Config.
    await input.key(client, { keyCode: KEY_ESCAPE });
    await waitForLabel(client, /^Mods$/, "the pause menu offers the mod list");
    await press(client, /^Mods$/);
    await screen.waitFor(client, "ModListScreen", { timeoutMs: 8_000 });
    const search = (await screen.widgets(client)).find(widget => /EditBox/.test(widget.className + (widget.superClassName ?? "")));
    expect(search, "the mod list's search field").toBeTruthy();
    await input.click(client, { x: Math.round(search!.x + search!.width / 2), y: Math.round(search!.y + search!.height / 2) });
    await input.key(client, { text: "Talk" });
    await frames(client, 5);
    // The one mod left is the first row of the list down the left side.
    const view = await screen.current(client);
    let configured = false;
    for (let y = 14; y < 70 && !configured; y += 6) {
      await input.click(client, { x: 30, y });
      await frames(client, 4);
      configured = (await screen.widgets(client)).some(widget => widget.label === "Config" && widget.enabled);
    }
    expect(configured, `the talk mod's Config button (screen ${view?.width}x${view?.height})`).toBe(true);
    await run.shot(client, "05-mod-list", {
      subject: "The mod list filtered to the talk mod, its Config button ready", worldState: {}, hard: true,
    });
    await press(client, /^Config$/);
    await screen.waitFor(client, "TalkSettingsScreen", { timeoutMs: 8_000 });
    await waitForLabel(client, /^Conversation profile: None \(templates only\)$/, "no profile is chosen yet");
    await input.move(client, { x: 0, y: 0 });
    await run.shot(client, "06-settings-empty", {
      subject: "Resident talk settings with no AI profile: the data notice, Settings, the profile (None, templates only) and Manage",
      worldState: { labels: await labels(client) }, hard: true,
    });

    await press(client, /^Manage AI profiles$/);
    await screen.waitFor(client, "TalkProfilesScreen", { timeoutMs: 8_000 });
    await waitForLabel(client, /^Add$/, "the profile screen offers Add");
    expect(await labels(client), "nothing to edit while there are no profiles").not.toContain("Save");
    await input.move(client, { x: 0, y: 0 });
    await run.shot(client, "07-profiles-empty", {
      subject: "AI profiles, none yet: the sharing notice, No profiles yet, a provider to add and Done",
      worldState: { labels: await labels(client) }, hard: true,
    });

    await waitForLabel(client, /^Provider: DeepSeek$/, "DeepSeek is the initial preset");
    await press(client, /^Add$/);
    await waitForLabel(client, /^Profile: DeepSeek/, "a new DeepSeek profile opens for editing");
    await waitForLabel(client, /^API protocol: OpenAI Chat Completions$/, "DeepSeek uses the completions protocol");
    // Presets are ordered OpenAI, Anthropic, Google Gemini, DeepSeek, OpenRouter, ...
    // Shift-click cycles backwards to keep the second profile on a different protocol.
    await press(client, /^Provider: DeepSeek$/, true);
    await waitForLabel(client, /^Provider: Google Gemini$/, "the previous preset is Google Gemini");
    await press(client, /^Provider: Google Gemini$/, true);
    await waitForLabel(client, /^Provider: Anthropic$/, "the previous preset is Anthropic");
    await press(client, /^Add$/);
    await waitForLabel(client, /^Profile: Anthropic/, "the Anthropic profile is the one edited");
    await waitForLabel(client, /^API protocol: Anthropic Messages$/, "Anthropic uses the messages protocol");
    await fill(client, 0, "Village scribe");
    await fill(client, 3, "sk-visual-test");
    await press(client, /^Save$/);
    await waitForLabel(client, /^Profile: Village scribe$/, "the named profile was saved");
    await expect.poll(async () => {
      await frames(client, 3);
      return (await screen.widgets(client)).some(widget => widget.label === "Leave blank to keep the saved key"
        || widget.tooltip === "Leave blank to keep the saved key");
    }, { timeout: 8_000 }).toBe(true);
    await input.move(client, { x: 0, y: 0 });
    await run.shot(client, "08-profiles-editing", {
      subject: "Editing the second of two profiles: protocol, name, base URL, model, a saved key kept as a hint, image input, Save and Delete",
      worldState: { labels: await labels(client) }, hard: true,
    });
    await press(client, /^Profile: /);
    await waitForLabel(client, /^Profile: DeepSeek/, "the other profile can be picked to edit");
    await input.move(client, { x: 0, y: 0 });
    await run.shot(client, "09-profiles-other", {
      subject: "The first profile (DeepSeek) picked from the two to edit",
      worldState: { labels: await labels(client) }, hard: true,
    });

    await press(client, /^Done$/);
    await screen.waitFor(client, "TalkSettingsScreen", { timeoutMs: 8_000 });
    await waitForLabel(client, /^Conversation profile: /, "the profile choice is back");
    await press(client, /^Conversation profile: /);
    await waitForLabel(client, /^Conversation profile: (DeepSeek|Village scribe)/, "a profile is chosen for conversations");
    await input.move(client, { x: 0, y: 0 });
    await run.shot(client, "10-settings-chosen", {
      subject: "Resident talk settings with a profile chosen for conversations",
      worldState: { labels: await labels(client) }, hard: true,
    });
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    run.write();
    await pair?.teardown(testInfo);
  }
});
