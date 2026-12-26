import { expect, test } from "@playwright/test";
import { defineTask, input, javaTask, tick } from "@izakyl/blockwright-minecraft";
import { ancestorsOf, clickElement, panelElements, scrollElementIntoView, visibleBox, waitForElement } from "../ldlib2";
import { foundColonyFast, openColonyPanelViaBook, waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { VisualRun } from "../shared/capture/visual-kit";
import { launchPair, type E2EPair } from "../shared/harness/pair";
import { seededOffThreadServer } from "../shared/harness/mod-settings";
import { tracePath } from "../shared/harness/out-paths";
import { BUDGET } from "../shared/harness/budgets";
import { frames } from "../shared/harness/bw-helpers";
import { setVisualLanguage } from "../shared/capture/ponder";
import { waitForPresent } from "../shared/ui/book-cards";
import { clickTab, openResidentDetail } from "../shared/ui/colony-pages";

// How wide the game's font draws these words, in GUI pixels.
const TEXT_WIDTH = defineTask<{ text: string }, number>({
  name: "folkways.resident-detail.text-width", side: "client",
  source: javaTask({
    imports: ["net.minecraft.client.Minecraft"],
    body: `return Minecraft.getInstance().font.width(Args.of(ctx).string("text"));`,
  }),
});

const GROW = defineTask<{ uuid: string }, { ok: boolean }>({
  name: "folkways.resident-detail.grow",
  side: "server",
  source: javaTask({
    imports: ["net.minecraft.server.MinecraftServer", "net.minecraft.resources.ResourceLocation", "net.minecraft.util.RandomSource",
      "io.github.izakyl.folkways.core.resident.api.Body", "io.github.izakyl.folkways.core.colony.api.Colonies",
      "io.github.izakyl.folkways.core.world.api.HousingRooms", "io.github.izakyl.folkways.vanilla.person.living.LivingContent"],
    body: `
var level = ((MinecraftServer)ctx.server()).overworld();
var body = (Body)level.getEntity(UUID.fromString(Args.of(ctx).string("uuid")));
var perks = body.perks();
var add = perks.getClass().getDeclaredMethod("addXp", ResourceLocation.class, int.class, RandomSource.class);
add.setAccessible(true);
add.invoke(perks, ResourceLocation.parse("folkways_core:building"), 1120, RandomSource.create(17));
add.invoke(perks, ResourceLocation.parse("folkways_vanilla:farming"), 200, RandomSource.create(19));
var colony = Colonies.of(level.getServer(), body.colonyId().orElseThrow()).orElseThrow();
var living = colony.service(LivingContent.ID, Object.class).orElseThrow();
var find = living.getClass().getDeclaredMethod("mood", UUID.class);
find.setAccessible(true);
var mood = find.invoke(living, body.id());
long now = level.getGameTime();
var step = mood.getClass().getDeclaredMethod("step", long.class, int.class, int.class, int.class, double.class, boolean.class);
step.setAccessible(true);
step.invoke(mood, now - 12001, 20, 0, -6, 0.0, false);
var dined = living.getClass().getDeclaredMethod("dined", UUID.class, long.class, int.class);
dined.setAccessible(true);
dined.invoke(living, body.id(), now - 12000, 4);
step.invoke(mood, now - 12000, 20, 0, -6, 0.0, false);
var attacked = mood.getClass().getDeclaredMethod("attacked", long.class);
attacked.setAccessible(true);
attacked.invoke(mood, now);
var value = mood.getClass().getDeclaredField("value");
value.setAccessible(true);
value.setDouble(mood, 72);
// Later vitals judge the housing by the last sleep.
var lodgingClass = Class.forName("io.github.izakyl.folkways.vanilla.person.living.Mood$Lodging");
var lodging = lodgingClass.getDeclaredConstructor(Optional.class, double.class);
lodging.setAccessible(true);
var last = mood.getClass().getDeclaredField("lodging");
last.setAccessible(true);
last.set(mood, Optional.of(lodging.newInstance(Optional.of(HousingRooms.Grade.FINE), 0.0)));
step.invoke(mood, now, 20, 0, 6, 0.0, false);
return Map.of("ok", LivingContent.reading(body).getCompound("reasons").getInt("housing") == 6);
`,
  }),
});

for (const locale of ["en_us", "zh_cn"]) test(`resident detail fits mood, recent events and vocation perks (${locale})`, async ({}, testInfo) => {
  test.setTimeout(BUDGET.heavy);
  const run = new VisualRun(`resident-detail-${locale}`);
  const runId = Date.now();
  let pair: E2EPair | undefined;
  try {
    pair = await launchPair({
      server: { trace: tracePath("visual", `resident-detail-${locale}-server`), instance: seededOffThreadServer(`resident-detail-server-${runId}`) },
      client: { trace: tracePath("visual", `resident-detail-${locale}-client`), instance: `resident-detail-client-${runId}` },
    });
    const { server, client } = pair;
    await setVisualLanguage(client, locale);
    const grounded = await waitForGroundedPlayer(server);
    const origin = { x: Math.round(grounded.pos.x) + 4, y: Math.round(grounded.pos.y), z: Math.round(grounded.pos.z) + 4 };
    const founding = await foundColonyFast(server, client, grounded.name, { origin, residentCount: 2, withBeds: true });
    await tick.sprint(server, 20);
    await openColonyPanelViaBook(server, client, grounded.name, founding.standBlock);
    await clickTab(client, "folkways.tab.residents");
    const resident = (await panelElements(client)).find(element => element.id?.startsWith("folkways.resident.name."));
    expect(resident?.id).toBeTruthy();
    const row = resident!.id!;
    const uuid = (await server.run(defineTask<{ prefix: string }, { uuid: string }>({
      name: "folkways.resident-detail.resident",
      side: "server",
      source: javaTask({
        imports: ["net.minecraft.server.MinecraftServer"],
        body: `
for (var entity : ((MinecraftServer)ctx.server()).overworld().getAllEntities()) {
    if (entity.getUUID().toString().startsWith(Args.of(ctx).string("prefix"))) {
        return Map.of("uuid", entity.getUUID().toString());
    }
}
throw new IllegalStateException("resident missing");
`,
      }),
    }), { prefix: row.slice("folkways.resident.name.".length) })).uuid;
    expect((await server.run(GROW, { uuid })).ok).toBe(true);
    await openResidentDetail(server, client, row);
    await waitForPresent(server, client, "folkways.resident.mood");
    await frames(client, 10);
    await run.shot(client, "01-mood-and-recent", {
      subject: "Resident detail: mood and fatigue meters, colored reasons, recent events on the Profile tab",
      worldState: { uuid }, hard: true,
    });
    await fits(client, run);
    const fatigue = await waitForElement(client, { id: "folkways.resident.fatigue" });
    expect(fatigue.width).toBeGreaterThan(50);
    expect((await panelElements(client)).some(element => element.text === (locale === "zh_cn" ? "疲劳" : "Fatigue"))).toBe(true);
    expect(await run.hover(client, "folkways.resident.fatigue")).toBeTruthy();
    await run.shot(client, "01-fatigue-tooltip", {
      subject: "The fatigue meter explains the direction and negative values",
      worldState: { uuid }, hard: true,
    });
    for (const gone of ["fullness", "leisure"]) {
      expect((await panelElements(client)).some(element => element.id === `folkways.resident.${gone}`)).toBe(false);
    }
    expect(await run.hover(client, "folkways.resident.reason.housing")).toBeTruthy();
    await run.shot(client, "02-housing-tooltip", {
      subject: "Housing reason: room grade and improvement advice stay translated in the tooltip",
      worldState: { uuid }, hard: true,
    });
    await clickElement(client, { id: "folkways.resident.detail.settings" });
    const shift = "folkways.resident.settings.hours";
    await waitForElement(client, { id: shift + ".follow" });
    await scrollElementIntoView(client, { id: shift + ".follow" });
    expect((await waitForElement(client, { id: shift + ".follow" }))?.classes).toContain("folkways_chosen");
    await server.run(defineTask<{ uuid: string }, boolean>({
      name: "folkways.resident-detail.assign-hours", side: "server",
      source: javaTask({
        imports: ["io.github.izakyl.folkways.core.colony.api.Colonies",
          "io.github.izakyl.folkways.core.facility.api.GroupTree",
          "io.github.izakyl.folkways.core.facility.api.ResidentSettings",
          "io.github.izakyl.folkways.core.resident.api.WorkingHours"],
        body: `
return ResidentSettings.edit(Colonies.all(ctx.server()).getFirst(), GroupTree.COLONY,
    level -> level.hours(Optional.of(new WorkingHours(12500, 23500))));`,
      }),
    }), { uuid });
    const checkHours = async (follows: boolean, range?: string) => {
      await expect.poll(async () => {
        await tick.sprint(server, 3);
        await frames(client, 3);
        const all = await panelElements(client);
        const told = all.find(element => element.id === shift + ".range");
        const following = !!all.find(element => element.id === shift + ".follow")?.classes?.includes("folkways_chosen");
        return following === follows && (range ? !!told?.text?.includes(range) : !told || told.displayed === false);
      }, { message: `resident detail shows ${follows ? "followed" : "own"} hours ${range ?? "flexible"}` }).toBe(true);
    };
    await checkHours(true, "18:30–05:30");
    // From the followed hours to flexible, and from there to hours of their own.
    // What is followed is only shown; setting it here starts from it.
    await clickElement(client, { id: shift + ".own" });
    await checkHours(false, "18:30–05:30");
    await clickElement(client, { id: shift + ".mode" });
    await checkHours(false);
    await clickElement(client, { id: shift + ".mode" });
    await checkHours(false, "05:30–18:30");
    await scrollElementIntoView(client, { id: shift + ".bar" });
    await input.move(client, { x: 0, y: 0 });
    await run.shot(client, "02-fixed-hours", {
      subject: "Resident working hours with start and end handles in the narrow profile",
      worldState: { uuid }, hard: true,
    });
    await fits(client, run);
    await clickElement(client, { id: shift + ".follow" }, { scrollIntoView: true });
    await checkHours(true, "18:30–05:30");
    await scrollElementIntoView(client, { id: shift + ".bar" });
    await input.move(client, { x: 0, y: 0 });
    await run.shot(client, "02-inherited-hours", {
      subject: "Working hours followed from the whole colony, crossing midnight",
      worldState: { uuid }, hard: true,
    });
    await clickElement(client, { id: "folkways.resident.detail.skills" });
    await scrollElementIntoView(client, { id: "folkways.resident.vocations" });
    await frames(client, 3);
    await run.shot(client, "03-vocations", {
      subject: "Resident detail: separate vocation levels out of ten, XP meters, perk rank pips and shared perks",
      worldState: { uuid }, hard: true,
    });
    await fits(client, run);
    expect((await panelElements(client)).some(element => element.id === "folkways.resident.untrained")).toBe(false);
    const perks = (await panelElements(client)).filter(element => element.id?.startsWith("folkways.resident.perk."));
    expect(perks.length).toBeGreaterThanOrEqual(3);
    for (const perk of perks) {
      expect(perk.width).toBeGreaterThan(50);
      expect(perk.height).toBeLessThanOrEqual(40);
    }
    expect(await run.hover(client, perks[0].id!)).toBeTruthy();
    await run.shot(client, "04-perk-tooltip", {
      subject: "Perk names show held rank pips, and hovering explains the perk",
      worldState: { uuid }, hard: true,
    });
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});

async function fits(client: E2EPair["client"], run: VisualRun) {
  const all = await panelElements(client);
  const window = all.find(element => element.id === "folkways.window.resident")!;
  const content = all.filter(element => ancestorsOf(all, element).some(parent => parent.id === window.id)
    && visibleBox(all, element) && [element, ...ancestorsOf(all, element)].every(parent => parent.displayed && parent.visible));
  run.note("resident-geometry", content);
  for (const element of content) {
    expect(element.x, element.id ?? element.text).toBeGreaterThanOrEqual(window.x - 1);
    expect(element.x + element.width, element.id ?? element.text).toBeLessThanOrEqual(window.x + window.width + 1);
  }
  const mood = all.find(element => element.id === "folkways.resident.living")!;
  if (!mood?.displayed || !visibleBox(all, mood)) return;
  expect(mood.width).toBeLessThanOrEqual(256);
  // Each name field's caption holds its whole word and ends before the field begins, so "Surname" never runs under
  // the surname typed beside it.
  for (const field of ["folkways.resident.given", "folkways.resident.surname"]) {
    const box = all.find(element => element.id === field);
    if (!box) continue;
    const caption = all.filter(element => element.text && element.x < box.x
      && element.y < box.y + box.height && element.y + element.height > box.y)
      .sort((a, b) => b.x - a.x)[0];
    expect(caption, `a caption beside ${field}`).toBeTruthy();
    const word = await client.run(TEXT_WIDTH, { text: caption!.text! });
    expect(caption!.width, `${field}'s caption is as wide as "${caption!.text}"`).toBeGreaterThanOrEqual(word - 0.5);
    expect(caption!.x + caption!.width, `${field}'s caption ends before its field`).toBeLessThanOrEqual(box.x + 0.5);
  }
}
