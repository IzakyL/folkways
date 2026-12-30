import { rules } from "../../platforms/game-rules";
import { java } from "../../platforms/java";
import { expect, test } from "@playwright/test";
import { defineTask, input, javaTask, screen, tick, type MinecraftClient, type MinecraftServer } from "@izakyl/blockwright-minecraft";
import { waitForGroundedPlayer } from "../../shared/colony/colony-founding";
import { BUDGET } from "../../shared/harness/budgets";
import { launchPair, type E2EPair } from "../../shared/harness/pair";
import { newRunId } from "../../shared/harness/run-id";
import { frames } from "../../shared/harness/bw-helpers";
import { mustCommand } from "../../shared/ui/world-ui";
import { foundBookColony, layFloor, pickRtsTool, tapV } from "../../shared/combat/overhead";

type Vec = { x: number; y: number; z: number };
type CameraReading = {
  active: boolean;
  tool: string;
  x: number;
  y: number;
  z: number;
  focusPresent: boolean;
  focusX: number;
  focusY: number;
  focusZ: number;
  yaw: number;
  pitch: number;
};

const COMBAT_TOOL = "folkways_core:combat";

test("ordinary and RTS overhead tools share pan and orbit gestures", async ({}, testInfo) => {
  test.setTimeout(BUDGET.quick);
  const run = newRunId();
  let pair: E2EPair | undefined;

  try {
    pair = await launchPair({
      config: "blockwright.toml#rts",
      server: { instance: `combat-camera-input-server-${run}` },
      client: { instance: `combat-camera-input-client-${run}` },
      snapshot: { entityTypes: ["folkways_vanilla:resident"] },
    });
    const { server, client } = pair;
    const player = await waitForGroundedPlayer(server);
    const origin: Vec = { x: Math.round(player.pos.x) + 4, y: Math.round(player.pos.y), z: Math.round(player.pos.z) + 4 };
    await prepareGround(server, origin);
    const { colony: colonyId } = await foundBookColony(server, client, player.name, origin, 2);
    const residents = await residentIds(server, colonyId);
    expect(residents).toHaveLength(2);

    await tapV(client);
    await frames(client, 4);
    const initial = await camera(client);
    expect(initial.active).toBe(true);
    expect(initial.tool).toBe("");

    const viewport = await screen.waitFor(client, "OverheadScreen", { timeoutMs: 5_000 });
    const middle = { x: Math.floor(viewport.width / 2), y: Math.floor(viewport.height / 2) };
    const ordinaryPan = await dragMiddle(client, middle, false);
    await frames(client, 3);
    const panned = await camera(client);
    expect(ordinaryPan.pressArmed).toBe(true);
    expect(distance3(panned, initial)).toBeGreaterThan(0.2);
    expect(Math.abs(angleDelta(panned.yaw, initial.yaw)) + Math.abs(panned.pitch - initial.pitch)).toBeLessThan(0.25);

    const ordinaryOrbit = await dragMiddle(client, middle, true);
    await frames(client, 3);
    const orbited = await camera(client);
    expect(ordinaryOrbit.pressArmed).toBe(true);
    expect(distance3(orbited, panned)).toBeGreaterThan(0.2);
    expect(Math.abs(angleDelta(orbited.yaw, panned.yaw)) + Math.abs(orbited.pitch - panned.pitch)).toBeGreaterThan(8);

    await pickRtsTool(client);
    await frames(client, 3);
    expect((await camera(client)).tool).toBe(COMBAT_TOOL);

    // The removed combat page and forged colony requests must leave the RTS overhead screen intact.
    for (const request of [{ colony: colonyId, page: COMBAT_TOOL },
      { colony: "00000000-0000-0000-0000-000000000001", page: COMBAT_TOOL }]) {
      await client.run(ATTEMPT_OPEN_PAGE, request);
      await tick.sprint(server, 2);
      await frames(client, 4);
      expect((await screen.current(client))?.className, `${JSON.stringify(request)} must be refused`).toContain("OverheadScreen");
      expect((await camera(client)).tool).toBe(COMBAT_TOOL);
    }

    const beforePan = await camera(client);
    const pan = await dragMiddle(client, middle, false);
    await frames(client, 3);
    const afterPan = await camera(client);
    expect(pan.pressArmed).toBe(true);
    expect(distance3(afterPan, beforePan), "combat MMB must translate the overhead camera").toBeGreaterThan(0.2);
    expect(Math.abs(angleDelta(afterPan.yaw, beforePan.yaw)) + Math.abs(afterPan.pitch - beforePan.pitch),
      "plain combat MMB pan must keep the camera orientation").toBeLessThan(0.25);
    expect(afterPan.focusPresent, "orbit drag must acquire a real world focus").toBe(true);

    const orbitStart = await camera(client);
    const orbit = await dragMiddle(client, middle, true);
    await frames(client, 3);
    const orbitEnd = await camera(client);
    expect(orbit.pressArmed).toBe(true);
    expect(Math.abs(angleDelta(orbitEnd.yaw, orbitStart.yaw)) + Math.abs(orbitEnd.pitch - orbitStart.pitch),
      "Alt+MMB must orbit the camera around its acquired focus").toBeGreaterThan(8);
    expect(distance3(orbitEnd, orbitStart), "orbiting changes the camera position").toBeGreaterThan(0.2);
    expect(focusDistance(orbitEnd, orbitStart), "the actual world focus stays fixed while orbiting").toBeLessThan(0.35);
    expect(Math.abs(focusRadius(orbitEnd) - focusRadius(orbitStart)),
      "orbiting preserves the camera's radius around its real focus").toBeLessThan(0.35);

    // No overhead camera gesture may become a colony click: the same two real resident IDs remain registered.
    expect(await residentIds(server, colonyId)).toEqual(residents);

    await mustCommand(server, `item replace entity ${player.name} weapon.mainhand with minecraft:air`);
    await tick.sprint(server, 2);
    await expect.poll(async () => (await camera(client)).active, {
      timeout: 10_000,
      message: "losing the held colony book must end the overhead camera",
    }).toBe(false);
    await frames(client, 3);
    expect(await screen.current(client)).toBeNull();
    expect(await residentIds(server, colonyId)).toEqual(residents);
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});

async function prepareGround(server: MinecraftServer, origin: Vec) {
  await mustCommand(server, "difficulty peaceful");
  await mustCommand(server, rules.noMobSpawning);
  await layFloor(server, { x: origin.x - 12, z: origin.z - 8 }, { x: origin.x + 14, z: origin.z + 18 }, origin.y,
    "minecraft:smooth_stone");
}

async function camera(client: MinecraftClient): Promise<CameraReading> {
  return client.run(READ_CAMERA);
}

async function dragMiddle(client: MinecraftClient, center: { x: number; y: number }, alt: boolean) {
  return input.drag(client, {
    from: { x: center.x - 38, y: center.y - 20 },
    to: { x: center.x + 38, y: center.y + 20 },
    steps: 8,
    button: "middle",
    ...(alt ? { modifiers: ["alt"] as const } : {}),
  });
}

async function residentIds(server: MinecraftServer, colony: string): Promise<string[]> {
  return server.run(RESIDENT_IDS, { colony });
}

function distance3(a: Pick<CameraReading, "x" | "y" | "z">, b: Pick<CameraReading, "x" | "y" | "z">) {
  return Math.hypot(a.x - b.x, a.y - b.y, a.z - b.z);
}

function focusDistance(a: CameraReading, b: CameraReading) {
  if (!a.focusPresent || !b.focusPresent) return Number.POSITIVE_INFINITY;
  return Math.hypot(a.focusX - b.focusX, a.focusY - b.focusY, a.focusZ - b.focusZ);
}

function focusRadius(reading: CameraReading) {
  if (!reading.focusPresent) return Number.POSITIVE_INFINITY;
  return Math.hypot(reading.x - reading.focusX, reading.y - reading.focusY, reading.z - reading.focusZ);
}

function angleDelta(a: number, b: number) {
  return ((a - b + 540) % 360) - 180;
}

const READ_CAMERA = defineTask<void, CameraReading>({
  name: "folkways.combat-camera.read-public-state",
  side: "client",
  source: javaTask({
    imports: [
      "java.util.LinkedHashMap",
      "io.github.izakyl.folkways.core.front.client.Overhead",
    ],
    body: `
var state=Overhead.camera().orElse(null);var result=new LinkedHashMap<String,Object>();
result.put("active",state!=null);
if(state==null){result.put("tool","");result.put("x",0.0);result.put("y",0.0);result.put("z",0.0);
result.put("focusPresent",false);result.put("focusX",0.0);result.put("focusY",0.0);result.put("focusZ",0.0);result.put("yaw",0.0);result.put("pitch",0.0);}
else{var p=state.position();result.put("tool",state.tool().map(Object::toString).orElse(""));
result.put("x",p.x);result.put("y",p.y);result.put("z",p.z);result.put("yaw",state.yaw());result.put("pitch",state.pitch());
var focus=state.focus().orElse(null);result.put("focusPresent",focus!=null);
result.put("focusX",focus==null?0.0:focus.x);result.put("focusY",focus==null?0.0:focus.y);result.put("focusZ",focus==null?0.0:focus.z);}
return result;`,
  }),
});

const ATTEMPT_OPEN_PAGE = defineTask<{ colony: string; page: string }, { sent: true }>({
  name: "folkways.combat-camera.send-page-request",
  side: "client",
  source: javaTask({
    imports: [
      "java.util.UUID",
      "java.util.Map",
      java.packets,
      "io.github.izakyl.folkways.core.base.PlatformIds",
      "io.github.izakyl.folkways.core.front.engine.net.OpenBookPagePacket",
    ],
    body: `var a=Args.of(ctx);Packets.sendToServer(new OpenBookPagePacket(UUID.fromString(a.string("colony")),PlatformIds.parse(a.string("page")), java.util.Optional.empty()));return Map.of("sent",true);`,
  }),
});

const RESIDENT_IDS = defineTask<{ colony: string }, string[]>({
  name: "folkways.combat-camera.read-residents",
  side: "server",
  source: javaTask({
    imports: ["java.util.UUID", "net.minecraft.server.MinecraftServer", "io.github.izakyl.folkways.core.colony.api.Colonies", "io.github.izakyl.folkways.vanilla.person.PersonBody"],
    body: `
var server=(MinecraftServer)ctx.server();var colony=Colonies.of(server,UUID.fromString(Args.of(ctx).string("colony"))).orElseThrow();
return colony.residents().stream().filter(r->r.kind().equals(PersonBody.ID)).map(r->r.id().toString()).sorted().toList();`,
  }),
});

