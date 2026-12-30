import { expect, test } from "@playwright/test";
import { defineTask, input, javaTask, screen, tick } from "@izakyl/blockwright-minecraft";
import { waitForGroundedPlayer } from "../../shared/colony/colony-founding";
import { foundBookColony, layFloor, pickRtsTool, tapV } from "../../shared/combat/overhead";
import { PREPARE_RESIDENTS, PROJECT, READ_CLIENT, type Vec } from "../../shared/combat/rts-fixtures";
import { frames } from "../../shared/harness/bw-helpers";
import { BUDGET } from "../../shared/harness/budgets";
import { launchPair, type E2EPair } from "../../shared/harness/pair";
import { target, usesValueInput } from "../../shared/harness/platform";
import { newRunId } from "../../shared/harness/run-id";
import { mustCommand } from "../../shared/ui/world-ui";

type ViewAction = { action: "keep"; from: Vec; focus: Vec } | { action: "release" };

const VIEW = defineTask<ViewAction, boolean>({
  name: "folkways.overhead-kept.view", side: "client",
  source: javaTask({ imports: [
    "io.github.izakyl.folkways.core.front.client.Overhead",
    "net.minecraft.client.Minecraft",
  ], members: "private static Overhead.Session session;", body: `
var minecraft = Minecraft.getInstance();
var a = Args.of(ctx);
if (a.string("action").equals("release")) {
  session.release();
  session.release();
  return !session.active() && !Overhead.kept() && minecraft.getCameraEntity() == minecraft.player
    && minecraft.${target().version === "26.4.1" ? "gui.screen()" : "screen"} == null;
}
var previous = session;
session = Overhead.keep(minecraft, a.vec3("from"), a.vec3("focus")).orElseThrow();
if (previous != null) {
  previous.release();
  if (previous.active()) return false;
}
return session.active() && Overhead.kept();
` }),
});

const CAMERA = defineTask<void, Vec & { kept: boolean }>({
  name: "folkways.overhead-kept.camera", side: "client",
  source: javaTask({ imports: [
    "io.github.izakyl.folkways.core.front.client.Overhead",
    "net.minecraft.client.Minecraft",
  ], body: `
var at = Minecraft.getInstance().gameRenderer.${target().version === "26.4.1" ? "mainCamera" : "getMainCamera"}().${usesValueInput() ? "position" : "getPosition"}();
return Map.of("kept", Overhead.kept(), "x", at.x, "y", at.y, "z", at.z);
` }),
});

const DRAW_WITH = defineTask<{ gesture: "BOX" | "LINE" }, { gesture: string; picked: boolean; book: boolean }>({
  name: "folkways.overhead-kept.draw-with", side: "client",
  source: javaTask({ imports: [
    "io.github.izakyl.folkways.core.front.api.Shape",
    "io.github.izakyl.folkways.core.front.client.BookTools",
    "io.github.izakyl.folkways.core.front.engine.item.HeldBook",
    "net.minecraft.client.Minecraft",
  ], body: `
var gesture = Shape.Gesture.valueOf(Args.of(ctx).string("gesture"));
var entry = BookTools.entries().stream()
  .filter(each -> each.draws(gesture) && each.unavailable().isEmpty()).findFirst().orElseThrow();
BookTools.choose(entry.key());
return Map.of("gesture", BookTools.gesture().name(), "picked", BookTools.picked().isPresent(),
  "book", HeldBook.any(Minecraft.getInstance().player).isPresent());
` }),
});

const GESTURE = defineTask<void, string>({
  name: "folkways.overhead-kept.gesture", side: "client",
  source: javaTask({ imports: ["io.github.izakyl.folkways.core.front.client.BookTools"], body: `
return BookTools.gesture().name();
` }),
});

test("an extension keeps the view from above open over a player with empty hands", async ({}, testInfo) => {
  test.setTimeout(BUDGET.standard);
  let pair: E2EPair | undefined;
  try {
    const run = newRunId();
    pair = await launchPair({
      config: "blockwright.toml#rts",
      server: { instance: `overhead-kept-server-${run}` },
      client: { instance: `overhead-kept-client-${run}` },
      snapshot: { entityTypes: ["folkways_vanilla:resident"] },
    });
    const { server, client } = pair;
    const player = await waitForGroundedPlayer(server);
    const origin = { x: Math.round(player.pos.x) + 4, y: Math.round(player.pos.y), z: Math.round(player.pos.z) + 4 };
    await layFloor(server, { x: origin.x - 12, z: origin.z - 12 }, { x: origin.x + 12, z: origin.z + 12 }, origin.y,
      "minecraft:smooth_stone", 6);
    const { colony } = await foundBookColony(server, client, player.name, origin, 1);
    const [resident] = await server.run(PREPARE_RESIDENTS, { colony, ...origin, count: 1 });
    await mustCommand(server, `item replace entity ${player.name} weapon.mainhand with minecraft:air`);
    await mustCommand(server, `item replace entity ${player.name} weapon.offhand with minecraft:air`);
    await tick.sprint(server, 5);
    await frames(client, 10);

    await tapV(client);
    await frames(client, 5);
    expect((await client.run(CAMERA)).kept, "with empty hands the key opens nothing").toBe(false);

    const from = { x: origin.x, y: origin.y + 14, z: origin.z - 6 };
    const focus = { x: origin.x, y: origin.y, z: origin.z + 6 };
    expect(await client.run(VIEW, { action: "keep", from: { ...from, y: from.y + 4 }, focus })).toBe(true);
    expect(await client.run(VIEW, { action: "keep", from, focus }),
      "the previous extension cannot close a replacement view").toBe(true);
    // The game eases the camera from the player's eye height to that of the view's own, which has none.
    await expect.poll(async () => {
      const camera = await client.run(CAMERA);
      return Math.hypot(camera.x - from.x, camera.y - from.y, camera.z - from.z);
    }, { message: "the camera stands where it was asked to" }).toBeLessThan(0.01);

    await tapV(client);
    await tick.sprint(server, 5);
    await frames(client, 5);
    expect((await client.run(CAMERA)).kept, "its key does not close a kept view").toBe(true);
    await input.key(client, { keyCode: 256 });
    await screen.waitFor(client, "PauseScreen", { timeoutMs: 5_000 });
    await input.key(client, { keyCode: 256 });
    await screen.waitFor(client, "OverheadScreen", { timeoutMs: 5_000 });

    await pickRtsTool(client);
    await expect.poll(async () => (await client.run(READ_CLIENT)).roster).toBeGreaterThan(0);
    const at = await client.run(PROJECT, { ...origin, entity: resident });
    await input.click(client, { x: at.x, y: at.y });
    await expect.poll(async () => {
      await frames(client, 3);
      return (await client.run(READ_CLIENT)).control.selection;
    }, { message: "a click selects the resident" }).toEqual([resident]);

    for (const gesture of ["BOX", "LINE"] as const) {
      expect(await client.run(DRAW_WITH, { gesture }), "a tool draws its own way without a book")
        .toEqual({ gesture, picked: true, book: false });
      await tick.sprint(server, 20);
      await frames(client, 5);
      expect(await client.run(GESTURE), "and goes on doing so").toBe(gesture);
    }

    expect(await client.run(VIEW, { action: "release" }), "releasing it gives the player their own eyes back").toBe(true);
    expect(await client.run(GESTURE), "and leaves no gesture behind").toBe("POINT");
  } finally {
    await pair?.teardown(testInfo);
  }
});
