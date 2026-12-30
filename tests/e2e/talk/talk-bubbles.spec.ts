import { target } from "../../shared/harness/platform";
import { entityNameNbt } from "../../platforms/items";
import { expect, test } from "@playwright/test";
import { seedInstance } from "@izakyl/blockwright-client";
import { createServer } from "node:http";
import { media, tick, world } from "@izakyl/blockwright-minecraft";
import { mkdirSync } from "node:fs";
import { AI_ENABLE, ENABLE, EXCHANGE, LANGUAGE, NAME_VISIBLE, PLACE, SCENE, START } from "../../shared/talk/talk-tasks";
import { foundColonyFast, waitForGroundedPlayer } from "../../shared/colony/colony-founding";
import { launchPair, type E2EPair } from "../../shared/harness/pair";
import { markSeeded, seededServer } from "../../shared/harness/mod-settings";
import { newRunId } from "../../shared/harness/run-id";
import { BUDGET } from "../../shared/harness/budgets";
import { REPO_ROOT, tracePath, outAbs } from "../../shared/harness/out-paths";
import { frames } from "../../shared/harness/bw-helpers";
import { waitForResourceReload } from "../../shared/harness/resource-reload";

const SHOTS = outAbs("e2e", "shots", "talk");

test("resident conversations render alternating localized speech bubbles", async ({}, testInfo) => {
  test.setTimeout(BUDGET.standard);
  mkdirSync(SHOTS, { recursive: true });
  const run = newRunId(); let pair: E2EPair | undefined;
  try {
    pair = await launchPair({ config: "blockwright.toml#talk", server: { instance: seededServer(`talk-server-${run}`), trace: tracePath("e2e", "talk-server") },
      client: { instance: `talk-client-${run}`, trace: tracePath("e2e", "talk-client") },
      snapshot: { entityTypes: ["folkways_vanilla:resident"] } });
    const { server, client } = pair;
    // Residents side by side may strike up a conversation of their own in any tick. The client takes none until the
    // staged one starts, which then keeps the pair from another for longer than the test runs.
    expect(await client.run(ENABLE, { enabled: false })).toBe(false);
    const player = await waitForGroundedPlayer(server);
    const origin = { x: Math.round(player.pos.x) + 4, y: Math.round(player.pos.y), z: Math.round(player.pos.z) + 4 };
    const colony = await foundColonyFast(server, client, player.name, { origin, residentCount: 2 });
    const residents = (await world.entities(server, { dimension: "minecraft:overworld", types: ["folkways_vanilla:resident"], limit: 10 })).entities;
    expect(residents).toHaveLength(2);
    const scene = { first: residents[0].uuid, second: residents[1].uuid, x: origin.x + 2, y: origin.y, z: origin.z + 5, half: 1.25 };
    await world.command(server, `tp ${player.name} ${scene.x} ${origin.y} ${scene.z - 7} 0 0`);
    await world.command(server, `item replace entity ${player.name} weapon.mainhand with minecraft:air`);
    expect(await server.run(PLACE, scene)).toBe(true);
    // Entity tracking packets and the camera teleport must reach the client before the announcement.
    await expect.poll(async () => { await tick.step(server, 5); await frames(client, 2); return client.run(SCENE, scene); },
      { timeout: 30_000, intervals: [100] }).toBe(true);
    const start = { colony: String(colony.evidence.colonyId), first: scene.first, second: scene.second };
    expect(await client.run(ENABLE, { enabled: true })).toBe(true);
    expect(await server.run(START, start)).toBe(true);
    await expect.poll(async () => { await frames(client, 2); return (await client.run(EXCHANGE, undefined)).count; },
      { timeout: 30_000, intervals: [100] }).toBe(1);
    const seen: string[] = [];
    let interaction: string | undefined;
    for (let index = 0; index < 4; index++) {
      if (index > 0) {
        await expect.poll(async () => { await tick.step(server, 10); await frames(client, 2); return (await client.run(EXCHANGE, undefined)).line; },
          { timeout: 30_000, intervals: [100] }).toBe(index);
      }
      await expect.poll(async () => { await frames(client, 2); const state = await client.run(EXCHANGE, undefined);
        return state.line === index && state.rendered; }, { timeout: 20_000, intervals: [100] }).toBe(true);
      const state = await client.run(EXCHANGE, undefined);
      expect(state.speaker).toBe(index === 0 || index === 3 ? state.first : state.second);
      expect(state.anchor, "renderer resolves the selected speaker to the tracked entity").toBe(state.speaker);
      expect(state.rendered, "WorldCards drew the localized plate").toBe(true);
      if (index === 0) {
        interaction = /^folkways\.talk\.interaction\.(deep_talk|slight|chitchat)\.1$/.exec(state.key)?.[1];
      }
      if (interaction) {
        expect(state.key).toBe(`folkways.talk.interaction.${interaction}.${index + 1}`);
      } else {
        expect(state.key).toMatch(index % 2 === 0 ? /^folkways\.talk\.topic\./ : /^folkways\.talk\.(reply|persona)\./);
      }
      expect(state.text).not.toContain("folkways.talk.");
      seen.push(state.speaker);
      await media.screenshot(client, { path: `${SHOTS}/en-us-${index + 1}.png`, settleTerrain: false });
    }
    expect(seen[0]).toBe(seen[3]); expect(seen[1]).toBe(seen[2]); expect(seen[0]).not.toBe(seen[1]);
    // A visible custom name exercises the gap between the vanilla nameplate and the bubble.
    await world.command(server, `data merge entity ${seen[3]} {CustomName:${entityNameNbt("Speaker")},CustomNameVisible:1b}`);
    await expect.poll(async () => { await tick.step(server, 5); await frames(client, 2);
      return client.run(NAME_VISIBLE, { uuid: seen[3] }); }, { timeout: 30_000 }).toBe(true);
    await media.screenshot(client, { path: `${SHOTS}/nameplate.png`, settleTerrain: false });
    await world.command(server, `data merge entity ${seen[3]} {CustomNameVisible:0b}`);
    const close = { ...scene, half: 0.4 };
    expect(await server.run(PLACE, close)).toBe(true);
    await expect.poll(async () => { await tick.step(server, 5); await frames(client, 2); return client.run(SCENE, close); },
      { timeout: 30_000, intervals: [100] }).toBe(true);
    await expect.poll(async () => { await frames(client, 2); return (await client.run(EXCHANGE, undefined)).rendered; }).toBe(true);
    await media.screenshot(client, { path: `${SHOTS}/close.png`, settleTerrain: false });
    await client.run(LANGUAGE, { locale: "zh_cn" }); await waitForResourceReload(client);
    // Expire the English exchange before starting a fresh one in Chinese.
    await tick.step(server, 100);
    await expect.poll(async () => { await frames(client, 2); return (await client.run(EXCHANGE, undefined)).count; }).toBe(0);
    expect(await server.run(PLACE, scene)).toBe(true);
    await expect.poll(async () => { await tick.step(server, 5); await frames(client, 2); return client.run(SCENE, scene); }).toBe(true);
    expect(await server.run(START, start)).toBe(true);
    await expect.poll(async () => { await frames(client, 2); const state = await client.run(EXCHANGE, undefined);
      return state.count === 1 && state.rendered; }, { timeout: 30_000 }).toBe(true);
    const chinese = await client.run(EXCHANGE, undefined);
    expect(chinese.text).not.toContain("folkways.talk."); expect(chinese.text).toMatch(/[\u3400-\u9fff]/);
    await media.screenshot(client, { path: `${SHOTS}/zh-cn.png`, settleTerrain: false });
    expect(await client.run(ENABLE, { enabled: false })).toBe(false);
    await expect.poll(async () => (await client.run(EXCHANGE, undefined)).count).toBe(0);
    await media.screenshot(client, { path: `${SHOTS}/disabled.png`, settleTerrain: false });
  } catch (error) { pair?.failing(error); throw error; }
  finally { await pair?.teardown(testInfo); }
});

test("AI conversations use generated bubbles and fall back safely", async ({}, testInfo) => {
  test.setTimeout(BUDGET.standard);
  mkdirSync(SHOTS, { recursive: true });
  const requests: string[] = [];
  let first = ""; let second = ""; let malformed = false;
  const provider = createServer(async (request, response) => {
    const chunks: Buffer[] = [];
    for await (const chunk of request) { chunks.push(Buffer.from(chunk)); }
    requests.push(Buffer.concat(chunks).toString("utf8"));
    const content = malformed ? "not JSON" : JSON.stringify({ lines: [
      { speaker: second, text: "Hello from the model." }, { speaker: first, text: "A fine day indeed." },
    ] });
    response.writeHead(200, { "Content-Type": "text/event-stream" });
    response.end(`data: ${JSON.stringify({ choices: [{ index: 0, delta: { content }, finish_reason: null }] })}\n\n`
      + `data: ${JSON.stringify({ choices: [{ index: 0, delta: {}, finish_reason: "stop" }] })}\n\ndata: [DONE]\n\n`);
  });
  await new Promise<void>(resolve => provider.listen(0, "127.0.0.1", resolve));
  const address = provider.address();
  if (!address || typeof address === "string") { throw new Error("Missing provider address"); }
  const run = newRunId(); const clientName = `talk-ai-client-${run}`;
  const seed = seedInstance(clientName, { cwd: REPO_ROOT });
  if (target().loader === "fabric") {
    seed.write("config/folkways/TalkSettings.json", JSON.stringify({
      residentTalk: true, generateWithAi: true, maxConcurrentRequests: 8,
    }));
  } else {
    seed.write("config/folkways_talk-client.toml", "residentTalk = true\ngenerateWithAi = true\nmaxConcurrentRequests = 8\n");
  }
  // Talk reads the shared jpi-mini profile chosen for it, with the key stored under profile.<id>.
  seed.write("config/jpi-mini/profiles.json", JSON.stringify({ version: 1, profiles: [{ id: "talk-test", provider: "openai-compatible",
    name: "", baseUrl: `http://127.0.0.1:${address.port}/v1`, model: "test-model", imageInput: false }], selections: { folkways_talk: "talk-test" } }));
  seed.write("config/jpi-mini/credentials.json", JSON.stringify({ "profile.talk-test": { apiKey: "talk-secret-key" } }));
  markSeeded(clientName);
  let pair: E2EPair | undefined;
  try {
    pair = await launchPair({ config: "blockwright.toml#talk", server: { instance: seededServer(`talk-ai-server-${run}`), trace: tracePath("e2e", "talk-ai-server") },
      client: { instance: clientName, trace: tracePath("e2e", "talk-ai-client") },
      snapshot: { entityTypes: ["folkways_vanilla:resident"] } });
    const { server, client } = pair;
    expect(await client.run(ENABLE, { enabled: false }), "no conversation but the staged ones").toBe(false);
    const player = await waitForGroundedPlayer(server);
    const origin = { x: Math.round(player.pos.x) + 4, y: Math.round(player.pos.y), z: Math.round(player.pos.z) + 4 };
    const colony = await foundColonyFast(server, client, player.name, { origin, residentCount: 2 });
    const residents = (await world.entities(server, { dimension: "minecraft:overworld", types: ["folkways_vanilla:resident"], limit: 10 })).entities;
    expect(residents).toHaveLength(2); first = residents[0].uuid; second = residents[1].uuid;
    const scene = { first, second, x: origin.x + 2, y: origin.y, z: origin.z + 5, half: 1.25 };
    const start = { colony: String(colony.evidence.colonyId), first, second };
    await world.command(server, `tp ${player.name} ${scene.x} ${origin.y} ${scene.z - 7} 0 0`);
    await world.command(server, `item replace entity ${player.name} weapon.mainhand with minecraft:air`);
    expect(await server.run(PLACE, scene)).toBe(true);
    await expect.poll(async () => { await tick.step(server, 5); await frames(client, 2); return client.run(SCENE, scene); },
      { timeout: 30_000 }).toBe(true);
    // The first frames are off-screen: the exchange must wait rather than ask AI or choose templates.
    await world.command(server, `tp ${player.name} ${scene.x} ${origin.y} ${scene.z - 7} 180 0`);
    await tick.step(server, 5); await frames(client, 4);
    expect(await client.run(ENABLE, { enabled: true })).toBe(true);
    expect(await server.run(START, start)).toBe(true);
    await expect.poll(async () => { await frames(client, 2); return (await client.run(EXCHANGE, undefined)).mode; }).toBe("pending");
    expect(requests).toHaveLength(0);
    await world.command(server, `tp ${player.name} ${scene.x} ${origin.y} ${scene.z - 7} 0 0`);
    await expect.poll(async () => { await tick.step(server, 5); await frames(client, 2); return client.run(SCENE, scene); }).toBe(true);
    await expect.poll(async () => { await frames(client, 2); return requests.length; }, { timeout: 30_000 }).toBe(1);
    expect(requests[0]).toContain(first); expect(requests[0]).toContain(second);
    expect(requests[0]).not.toContain("talk-secret-key");
    await expect.poll(async () => { await frames(client, 2); const state = await client.run(EXCHANGE, undefined);
      return state.mode === "ai" && state.line === 0 && state.rendered && state.speaker === second
        && state.text === "Hello from the model."; }, { timeout: 30_000 }).toBe(true);
    await media.screenshot(client, { path: `${SHOTS}/ai-line.png`, settleTerrain: false });
    await expect.poll(async () => { await tick.step(server, 10); await frames(client, 2);
      const state = await client.run(EXCHANGE, undefined);
      return state.mode === "ai" && state.line === 1 && state.rendered && state.speaker === first
        && state.text === "A fine day indeed."; }, { timeout: 30_000 }).toBe(true);
    await tick.step(server, 250); await frames(client, 2);
    await expect.poll(async () => (await client.run(EXCHANGE, undefined)).count).toBe(0);
    malformed = true;
    expect(await server.run(START, start)).toBe(true);
    await expect.poll(async () => { await frames(client, 2); return requests.length; }, { timeout: 30_000 }).toBe(2);
    await expect.poll(async () => { await frames(client, 2); const state = await client.run(EXCHANGE, undefined);
      return state.mode === "template" && state.line === 0 && state.rendered; }, { timeout: 30_000 }).toBe(true);
    await tick.step(server, 420); await frames(client, 2);
    await expect.poll(async () => (await client.run(EXCHANGE, undefined)).count).toBe(0);
    expect(await client.run(AI_ENABLE, { enabled: false })).toBe(false);
    expect(await server.run(START, start)).toBe(true);
    await expect.poll(async () => { await frames(client, 2); const state = await client.run(EXCHANGE, undefined);
      return state.mode === "template" && state.line === 0 && state.rendered; }, { timeout: 30_000 }).toBe(true);
    expect(requests).toHaveLength(2);
  } catch (error) { pair?.failing(error); throw error; }
  finally { await pair?.teardown(testInfo); await new Promise<void>(resolve => provider.close(() => resolve())); }
});
