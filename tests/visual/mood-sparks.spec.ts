import { expect, test } from "@playwright/test";
import { defineTask, javaTask, screen, tick, world } from "@izakyl/blockwright-minecraft";
import { foundColonyFast, waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { VisualRun } from "../shared/capture/visual-kit";
import { BUDGET } from "../shared/harness/budgets";
import { frames } from "../shared/harness/bw-helpers";
import { seededOffThreadServer } from "../shared/harness/mod-settings";
import { tracePath } from "../shared/harness/out-paths";
import { launchPair, type E2EPair } from "../shared/harness/pair";
import { newRunId } from "../shared/harness/run-id";
import { rigMove, rigStop } from "../promo/debug-rig";

type Resident = { colony: string; resident: string };

// Change a real mood memory, not the particle engine. The normal living tick notices it and emits the reaction.
const MEMORY = defineTask<Resident & { positive: boolean }, boolean>({
  name: "folkways.visual.mood-sparks.memory", side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.front.engine.colony.ColonyGround",
      "io.github.izakyl.folkways.vanilla.person.living.LivingContent",
    ],
    body: `
var args = Args.of(ctx);
var colony = ColonyGround.of(ctx.server(), UUID.fromString(args.string("colony"))).orElseThrow();
var living = colony.service(LivingContent.ID, Object.class).orElseThrow();
var assign = living.getClass().getDeclaredMethod("assignMood", UUID.class);
assign.setAccessible(true);
var mood = assign.invoke(living, UUID.fromString(args.string("resident")));
var kinds = Class.forName("io.github.izakyl.folkways.vanilla.person.living.Mood$Kind");
var remember = mood.getClass().getDeclaredMethod("remember", kinds, int.class, long.class);
remember.setAccessible(true);
boolean positive = Boolean.TRUE.equals(args.value("positive"));
remember.invoke(mood, Enum.valueOf((Class) kinds, positive ? "DINED" : "ARGUMENT"),
    positive ? 8 : -12, ctx.server().overworld().getGameTime());
return true;
`,
  }),
});

const PREPARE = defineTask<void, boolean>({
  name: "folkways.visual.mood-sparks.prepare", side: "client",
  source: javaTask({
    imports: ["net.minecraft.client.Minecraft", "net.minecraft.client.ParticleStatus", "net.minecraft.client.tutorial.TutorialSteps"],
    body: `
var mc = Minecraft.getInstance();
mc.options.particles().set(ParticleStatus.ALL);
mc.getTutorial().setStep(TutorialSteps.NONE);
mc.getToasts().clear();
mc.gui.getChat().clearMessages(false);
return true;
`,
  }),
});

type Sparks = { positive: number; negative: number };

// Assert the live client has the expected mood face particles near the subject, not simply that a screenshot exists.
const SPARKS = defineTask<{ resident: string }, Sparks>({
  name: "folkways.visual.mood-sparks.particles", side: "client",
  source: javaTask({
    imports: [
      "net.minecraft.client.Minecraft", "net.minecraft.client.particle.Particle",
      "io.github.izakyl.folkways.vanilla.person.living.client.MoodFaceParticle",
    ],
    body: `
var mc = Minecraft.getInstance();
var id = UUID.fromString(Args.of(ctx).string("resident"));
var resident = mc.level.entitiesForRendering().iterator();
net.minecraft.world.entity.Entity subject = null;
while (resident.hasNext()) {
    var entity = resident.next();
    if (entity.getUUID().equals(id)) {
        subject = entity;
        break;
    }
}
if (subject == null) {
    throw new IllegalStateException("Resident is not visible on the client");
}
var centre = subject.position().add(0, subject.getBbHeight(), 0);
var engine = mc.particleEngine;
var field = engine.getClass().getDeclaredField("particles");
field.setAccessible(true);
int positive = 0;
int negative = 0;
for (var queue : ((Map<?, ?>) field.get(engine)).values()) {
    for (var value : (Collection<?>) queue) {
        var particle = (Particle) value;
        if (particle.getBoundingBox().getCenter().distanceToSqr(centre) > 4.0D) {
            continue;
        }
        if (particle instanceof MoodFaceParticle face) {
            if (face.positive()) {
                positive++;
            } else {
                negative++;
            }
        }
    }
}
return Map.of("positive", positive, "negative", negative);
`,
  }),
});

test("positive and negative mood events show a brief reaction without holding the colony book", async ({}, testInfo) => {
  test.setTimeout(BUDGET.heavy);
  const run = new VisualRun("mood-sparks");
  const runId = newRunId();
  let pair: E2EPair | undefined;
  try {
    pair = await launchPair({
      server: { trace: tracePath("visual", "mood-sparks-server"), instance: seededOffThreadServer(`mood-sparks-server-${runId}`) },
      client: { trace: tracePath("visual", "mood-sparks-client"), instance: `mood-sparks-client-${runId}` },
    });
    const { server, client } = pair;
    const grounded = await waitForGroundedPlayer(server);
    const player = grounded.name;
    const origin = { x: Math.round(grounded.pos.x) + 4, y: Math.round(grounded.pos.y), z: Math.round(grounded.pos.z) + 4 };
    await world.command(server, `gamemode creative ${player}`);
    const founding = await foundColonyFast(server, client, player, { origin, residentCount: 1 });
    await world.command(server, `gamemode survival ${player}`);
    await screen.dismiss(client);
    await world.command(server, "weather clear");
    await world.command(server, "time set noon");
    const [resident] = (await world.entities(server, { types: ["folkways_vanilla:resident"], limit: 1 })).entities;
    expect(resident).toBeTruthy();
    const fixture = { colony: founding.evidence.colonyId, resident: resident.uuid };
    const at = { x: origin.x + 4.5, y: origin.y, z: origin.z + 4.5 };
    await world.command(server, `data merge entity ${resident.uuid} {NoAI:1b}`);
    await world.command(server, `tp ${resident.uuid} ${at.x} ${at.y} ${at.z} 0 0`);
    await world.command(server, `tp ${player} ${at.x} ${at.y} ${at.z + 4} 180 0`);
    await world.command(server, `item replace entity ${player} weapon.mainhand with minecraft:air`);
    await world.command(server, `item replace entity ${player} weapon.offhand with minecraft:air`);
    await tick.sprint(server, 20);
    await rigMove(client, { follow: resident.uuid, lookAt: resident.uuid, offset: { x: 0, y: 1.5, z: 4.5 }, fov: 55, carry: true });
    await frames(client, 10);
    await client.run(PREPARE);

    const sparks = () => client.run(SPARKS, { resident: resident.uuid });
    // Keep real client ticks going, so the mood particle lifetimes run and a short reaction can be captured.
    await tick.freeze(server, false);
    const quiet = async () => {
      await expect.poll(sparks, { timeout: 10_000 }).toEqual({ positive: 0, negative: 0 });
    };
    await quiet();

    for (const positive of [true, false]) {
      await server.run(MEMORY, { ...fixture, positive });
      const key = positive ? "positive" : "negative";
      const other = positive ? "negative" : "positive";
      let seen: Sparks = { positive: 0, negative: 0 };
      await expect.poll(async () => {
        seen = await sparks();
        return seen[key];
      }, { timeout: 3_000, intervals: [25, 50] }).toBeGreaterThan(2);
      expect(seen[other]).toBe(0);
      await run.shot(client, key, {
        subject: positive ? "Positive mood event: happy face above the resident"
          : "Negative mood event: sad face above the resident",
        worldState: { resident: resident.uuid, particles: seen }, hard: true,
      });
      await quiet();
      // The memory is still present, but an unchanged reason must not trigger a second burst.
      await frames(client, 40);
      expect(await sparks()).toEqual({ positive: 0, negative: 0 });
    }
    await tick.freeze(server, true);
    await rigStop(client);
    run.expectTaken(["positive", "negative"]);
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});
