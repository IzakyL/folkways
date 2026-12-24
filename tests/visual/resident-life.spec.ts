import { expect, test } from "@playwright/test";
import { defineTask, input, javaTask, screen, tick, world } from "@izakyl/blockwright-minecraft";
import { clickElement, panelElements, scrollElementIntoView, waitForElement } from "../ldlib2";
import { QUIET_TOASTS } from "../shared/capture/ponder";
import { VisualRun } from "../shared/capture/visual-kit";
import { foundColonyFast, openColonyPanelViaBook, waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { BUDGET } from "../shared/harness/budgets";
import { frames } from "../shared/harness/bw-helpers";
import { seedModSettings } from "../shared/harness/mod-settings";
import { tracePath } from "../shared/harness/out-paths";
import { launchPair, type E2EPair } from "../shared/harness/pair";
import { newRunId } from "../shared/harness/run-id";
import { saveDraft } from "../shared/ui/draft";
import { openCardOf, textUnder } from "../shared/ui/book-cards";
import { clickTab, openResidentDetail } from "../shared/ui/colony-pages";

type Life = { residents: string[]; facilities: Record<string, string>; names: string[] };

// Fixed lives for three residents, so the detail and the world card never depend on the dice: traits set by
// hand, and the first resident's memories of the other two (warm talks and help with the second, a slight and an
// argument with the third), plus a fine meal and a good rest. The second and third remember nobody. All three stand
// still. Three stations join the colony for the operator lists.
const LIFE = defineTask<{ colony: string; residents: string[]; stations: number[][] }, Life>({
  name: "folkways.visual.resident-life.fixture", side: "server", timeoutMs: 20_000,
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.front.engine.colony.ColonyGround",
      "io.github.izakyl.folkways.core.front.engine.colony.HeldFacilities",
      "io.github.izakyl.folkways.core.front.engine.colony.MemberToggle",
      "io.github.izakyl.folkways.vanilla.person.ResidentEntity",
      "io.github.izakyl.folkways.vanilla.person.living.LivingContent",
      "net.minecraft.core.BlockPos",
      "net.minecraft.resources.ResourceLocation",
      "net.minecraft.world.phys.Vec3",
    ],
    body: `
var server = ctx.server();
var level = server.overworld();
var args = Args.of(ctx);
var colony = ColonyGround.of(server, UUID.fromString(args.string("colony"))).orElseThrow();
var people = new ArrayList<ResidentEntity>();
for (String id : args.strings("residents")) people.add((ResidentEntity) level.getEntity(UUID.fromString(id)));
var traits = ResidentEntity.class.getDeclaredField("innateTraits");
traits.setAccessible(true);
var drawn = List.of(
    List.of("diligent", "cheerful", "chatty"),
    List.of("gloomy", "timid"),
    List.of("studious"));
for (int i = 0; i < people.size(); i++) {
    var ids = new ArrayList<ResourceLocation>();
    for (String trait : drawn.get(i)) ids.add(ResourceLocation.fromNamespaceAndPath("folkways_vanilla", trait));
    traits.set(people.get(i), List.copyOf(ids));
    var person = people.get(i);
    if (!person.family().isEmpty()) {
        throw new IllegalStateException("the fixture requires unrelated residents");
    }
    person.setNoAi(true);
    person.getNavigation().stop();
    person.setDeltaMovement(Vec3.ZERO);
}
var living = colony.service(LivingContent.ID, Object.class).orElseThrow();
var assign = living.getClass().getDeclaredMethod("assignMood", UUID.class);
assign.setAccessible(true);
var kinds = Class.forName("io.github.izakyl.folkways.vanilla.person.living.Mood$Kind");
var moodClass = Class.forName("io.github.izakyl.folkways.vanilla.person.living.Mood");
var about = moodClass.getDeclaredMethod("remember", kinds, UUID.class, int.class, long.class);
about.setAccessible(true);
var alone = moodClass.getDeclaredMethod("remember", kinds, int.class, long.class);
alone.setAccessible(true);
long now = level.getGameTime();
// They may have struck up a chat while the colony was founded.
var memories = moodClass.getDeclaredField("memories");
memories.setAccessible(true);
for (var person : people) ((List<?>) memories.get(assign.invoke(living, person.getUUID()))).clear();
var first = assign.invoke(living, people.get(0).getUUID());
UUID friend = people.get(1).getUUID();
UUID rival = people.get(2).getUUID();
about.invoke(first, Enum.valueOf((Class) kinds, "DEEP_TALK"), friend, 12, now - 2400);
about.invoke(first, Enum.valueOf((Class) kinds, "HELPED"), friend, 10, now - 1200);
about.invoke(first, Enum.valueOf((Class) kinds, "WORKED_TOGETHER"), friend, 4, now - 600);
about.invoke(first, Enum.valueOf((Class) kinds, "SLIGHT"), rival, -20, now - 1800);
about.invoke(first, Enum.valueOf((Class) kinds, "ARGUMENT"), rival, -5, now - 900);
alone.invoke(first, Enum.valueOf((Class) kinds, "FINE_MEAL"), 6, now - 1500);
alone.invoke(first, Enum.valueOf((Class) kinds, "RESTED"), 4, now - 300);
var changed = living.getClass().getDeclaredMethod("changed");
changed.setAccessible(true);
changed.invoke(living);

var player = server.getPlayerList().getPlayers().getFirst();
var facilities = new LinkedHashMap<String, String>();
for (Object raw : args.list("stations")) {
    var p = (List<?>) raw;
    var at = new BlockPos(((Number) p.get(0)).intValue(), ((Number) p.get(1)).intValue(), ((Number) p.get(2)).intValue());
    var attempt = MemberToggle.toggleAt(level, colony, at, player);
    if (attempt.refusal().isPresent()) throw new IllegalStateException(at + ": " + attempt.refusal().get().key());
    var held = HeldFacilities.at(level, colony, at).orElseThrow();
    facilities.put(level.getBlockState(at).getBlock().builtInRegistryHolder().key().location().getPath(), held.id().toString());
}
var names = people.stream().map(person -> person.getDisplayName().getString()).toList();
return Map.of("residents", args.strings("residents"), "facilities", facilities, "names", names);
`,
  }),
});

// Who each facility admits and which facilities each resident is kept to, as the colony keeps them.
const OPERATORS = defineTask<{ colony: string; facility: string; resident: string }, { facility: string[]; resident: string[] }>({
  name: "folkways.visual.resident-life.operators", side: "server",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.front.engine.colony.ColonyGround", "io.github.izakyl.folkways.core.facility.api.Operators"],
    body: `
var args = Args.of(ctx);
var colony = ColonyGround.of(ctx.server(), UUID.fromString(args.string("colony"))).orElseThrow();
var operators = Operators.read(colony);
return Map.of(
    "facility", operators.own(UUID.fromString(args.string("facility")), true).map(access -> access.members()).orElse(Set.of()).stream().map(UUID::toString).sorted().toList(),
    "resident", operators.own(UUID.fromString(args.string("resident")), false).map(access -> access.members()).orElse(Set.of()).stream().map(UUID::toString).sorted().toList());
`,
  }),
});

// The lines of a resident's world card as the client holds them, each as "Kind: words", or [] with no card.
const CARD_LINES = defineTask<{ resident: string }, string[]>({
  name: "folkways.visual.resident-life.card-lines", side: "client",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.card.client.CardLines",
      "io.github.izakyl.folkways.core.front.client.ColonyLookState",
      "net.minecraft.client.Minecraft",
    ],
    body: `
var level = Minecraft.getInstance().level;
var id = UUID.fromString(Args.of(ctx).string("resident"));
for (var look : ColonyLookState.residents()) {
    var entity = level.getEntity(look.entityId());
    if (entity != null && entity.getUUID().equals(id)) {
        return look.lines().stream().map(line -> line.getClass().getSimpleName() + ": " + CardLines.words(line).getString()).toList();
    }
}
return List.of();
`,
  }),
});

const OPERATORS_PICKER = "folkways.card.operators";
const act = (resident: string) => `${OPERATORS_PICKER}.resident.${resident}`;

test("resident life: traits, relationships, effects and memories; operators from the facility and from the resident", async ({}, testInfo) => {
  test.setTimeout(BUDGET.heavy);
  const run = new VisualRun("resident-life");
  const runId = newRunId();
  let pair: E2EPair | undefined;
  try {
    const instance = `visual-resident-life-server-${runId}`;
    seedModSettings(instance, { mode: "DEFAULT", familyArrivalChance: 0 });
    pair = await launchPair({
      server: { trace: tracePath("visual", "resident-life-server"), instance },
      client: { trace: tracePath("visual", "resident-life-client"), instance: `visual-resident-life-client-${runId}` },
    });
    const { server, client } = pair;
    const grounded = await waitForGroundedPlayer(server);
    const player = grounded.name;
    const origin = { x: Math.round(grounded.pos.x) + 4, y: Math.round(grounded.pos.y), z: Math.round(grounded.pos.z) + 4 };
    const founding = await foundColonyFast(server, client, player, { origin, residentCount: 3 });
    const colony = String(founding.evidence.colonyId);
    await world.command(server, "gamerule doDaylightCycle false");
    await world.command(server, "time set noon");
    await client.run(QUIET_TOASTS);
    const residents = (await world.entities(server, { dimension: "minecraft:overworld", types: ["folkways_vanilla:resident"], limit: 10 }))
      .entities.map((entity: any) => String(entity.uuid)).sort();
    expect(residents).toHaveLength(3);
    const stations = [
      { block: "minecraft:furnace", at: { x: origin.x, y: origin.y, z: origin.z + 4 } },
      { block: "minecraft:smoker", at: { x: origin.x + 2, y: origin.y, z: origin.z + 4 } },
      { block: "minecraft:blast_furnace", at: { x: origin.x + 4, y: origin.y, z: origin.z + 4 } },
    ];
    for (const station of stations) {
      await world.command(server, `setblock ${station.at.x} ${station.at.y} ${station.at.z} ${station.block}`);
    }
    // Keep the second resident out of chatting range so the empty relationship list stays empty.
    for (const [index, uuid] of residents.entries()) {
      const offset = index === 1 ? 24 : index * 2;
      await world.command(server, `tp ${uuid} ${origin.x + offset + 0.5} ${origin.y} ${origin.z + 6.5} 0 0`);
    }
    await tick.sprint(server, 3);
    const life = await server.run(LIFE, { colony, residents, stations: stations.map(station => [station.at.x, station.at.y, station.at.z]) });
    run.note("life", life);
    const [first, second, third] = residents;
    const furnace = life.facilities.furnace;
    const smoker = life.facilities.smoker;
    // Let the mood step take the memories in.
    await tick.sprint(server, 200);

    // The world card of the first resident, looked at with the book in hand.
    await world.command(server, `tp ${player} ${origin.x + 0.5} ${origin.y} ${origin.z + 10.5} 180 8`);
    await tick.sprint(server, 10);
    await frames(client, 30);
    // A glance, not the detail: name with mood mark, three gauges, and current work.
    let lines: string[] = [];
    await expect.poll(async () => {
      lines = await client.run(CARD_LINES, { resident: first });
      return lines.filter(line => line.startsWith("Gauge:")).length;
    }, { timeout: 8_000, message: "the first resident's world card" }).toBe(3);
    run.note("world-card-lines", lines);
    expect(lines).toHaveLength(5);
    expect(lines[0]).toContain(life.names[0]!);
    expect(lines.at(-1)?.startsWith("Busy:")).toBe(true);
    await run.shot(client, "01-world-card-near", {
      subject: "The first resident's world card from four blocks off: smaller and lowered to stay whole on screen",
      worldState: { resident: first, names: life.names }, hard: true,
    });
    await world.command(server, `tp ${player} ${origin.x + 0.5} ${origin.y} ${origin.z + 17.5} 180 -4`);
    await tick.sprint(server, 10);
    await frames(client, 30);
    await run.shot(client, "01-world-card", {
      subject: "The first resident's world card: name and mood icon, three meters, and what they are doing",
      worldState: { resident: first, names: life.names }, hard: true,
    });

    // The colony book: the first resident's detail, section by section.
    await openColonyPanelViaBook(server, client, player, founding.standBlock);
    await clickTab(client, "folkways.tab.residents");
    const rowOf = async (uuid: string) => {
      const found = (await panelElements(client)).find(element => element.id?.startsWith("folkways.resident.name.")
        && uuid.startsWith(element.id.slice("folkways.resident.name.".length)));
      expect(found?.id, `a Workforce row for ${uuid}`).toBeTruthy();
      return found!.id!;
    };
    await openResidentDetail(server, client, await rowOf(first));
    await waitForElement(client, { id: "folkways.resident.mood" });
    await frames(client, 10);
    const detail = textUnder(await panelElements(client), "folkways.resident.living");
    run.note("detail-first", detail);
    for (const word of ["Traits", "Diligent", "Cheerful", "Chatty", "Relationships", "Friend", "Mocked",
      "100% is the normal rate", "Work speed ", "Diligent +5.0%", "Social recovery speed 120%", "ticks remaining)"]) {
      expect(detail, `the first resident's detail shows ${word}`).toContain(word);
    }
    expect(detail).not.toContain("No relationships yet");
    await scrollElementIntoView(client, { id: "folkways.resident.mood" });
    await input.move(client, { x: 0, y: 0 });
    await frames(client, 5);
    await run.shot(client, "02-detail-traits-mood", {
      subject: "Resident detail: mood and fatigue, then traits on one wrapping line, colored reasons",
      worldState: { resident: first }, hard: true,
    });
    const traitLabel = (await panelElements(client)).find(element => element.text === "Diligent");
    if (traitLabel) {
      await input.move(client, { x: Math.round(traitLabel.x + traitLabel.width / 2), y: Math.round(traitLabel.y + traitLabel.height / 2) });
      await frames(client, 6);
      await run.shot(client, "03-trait-tooltip", {
        subject: "Hovering a trait explains what it changes", worldState: { resident: first }, hard: true,
      });
      await input.move(client, { x: 0, y: 0 });
    }
    await scrollElementIntoView(client, { id: "folkways.resident.event.0" });
    await frames(client, 5);
    await run.shot(client, "04-detail-effects-relationships", {
      subject: "Resident detail, further down: effects with each source and factor, active memories with ticks left, "
        + "a friend and a rival with their reasons, recent events",
      worldState: { resident: first }, hard: true,
    });

    // The resident's own facility list: unrestricted, then kept to the smoker.
    const toggle = (facility: string) => `folkways.resident.facility.${facility}`;
    await clickElement(client, { id: "folkways.resident.detail.facilities" });
    await scrollElementIntoView(client, { id: toggle(furnace) });
    await frames(client, 5);
    const before = textUnder(await panelElements(client), "folkways.window.resident");
    expect(before).not.toContain("Any facility");
    // Each station by its block, not three rows that all read Station.
    for (const name of ["· Furnace", "· Smoker", "· Blast Furnace"]) {
      expect(before, `the facility list names ${name}`).toContain(name);
    }
    await run.shot(client, "05-detail-facilities-unrestricted", {
      subject: "Resident detail, Facilities: the list out of force, so any facility; no row is denied",
      worldState: { resident: first }, hard: true,
    });
    await clickElement(client, { id: "folkways.resident.facilities.own" }, { scrollIntoView: true });
    await tick.sprint(server, 5);
    await frames(client, 5);
    await clickElement(client, { id: toggle(smoker) + ".allow" }, { scrollIntoView: true });
    await saveDraft(server, client);
    await expect.poll(async () => {
      await tick.sprint(server, 3);
      await frames(client, 3);
      return (await server.run(OPERATORS, { colony, facility: smoker, resident: first })).resident;
    }, { timeout: 8_000, message: "the smoker is listed" }).toEqual([smoker]);
    await clickElement(client, { id: "folkways.resident.facilities.mode.limited" }, { scrollIntoView: true });
    await saveDraft(server, client);
    await tick.sprint(server, 3);
    await frames(client, 3);
    await scrollElementIntoView(client, { id: toggle(smoker) });
    await input.move(client, { x: 0, y: 0 });
    await frames(client, 8);
    await run.shot(client, "06-detail-facilities-one", {
      subject: "Resident detail, Facilities: the smoker allowed, the rest denied",
      worldState: { resident: first, selected: [smoker] }, hard: true,
    });

    // The second resident remembers nobody: an empty relationships section.
    await screen.dismiss(client);
    await tick.sprint(server, 3);
    await openColonyPanelViaBook(server, client, player, founding.standBlock);
    await clickTab(client, "folkways.tab.residents");
    await openResidentDetail(server, client, await rowOf(second));
    await waitForElement(client, { id: "folkways.resident.mood" });
    const lonely = textUnder(await panelElements(client), "folkways.resident.living");
    run.note("detail-second", lonely);
    expect(lonely).toContain("Gloomy");
    expect(lonely).toContain("No relationships yet");
    // The profile keeps its own scroll, independent of the facility tab.
    await scrollElementIntoView(client, { id: "folkways.resident.living" });
    await input.move(client, { x: 0, y: 0 });
    await frames(client, 5);
    await run.shot(client, "07-detail-no-relationships", {
      subject: "The second resident's detail: gloomy and timid, and no relationships yet",
      worldState: { resident: second }, hard: true,
    });
    await screen.dismiss(client);
    await tick.sprint(server, 3);

    // The furnace's card: its operators, none, one, then two chosen.
    await openCardOf(server, client, player, furnace);
    await scrollElementIntoView(client, { id: OPERATORS_PICKER + ".mode.limited" });
    await input.move(client, { x: 0, y: 0 });
    await frames(client, 5);
    const card = textUnder(await panelElements(client), "folkways.card.window");
    run.note("card-empty", card);
    expect(card).toContain("Allowed residents");
    expect(card).not.toContain("Any resident");
    expect(card).not.toContain("none selected");
    expect((await server.run(OPERATORS, { colony, facility: furnace, resident: first })).facility, "none chosen").toEqual([]);
    await run.shot(client, "08-card-operators-unrestricted", {
      subject: "The furnace's card, Operators: none selected, so everyone may run it; none chosen",
      worldState: { facility: furnace }, hard: true,
    });
    const pick = async (resident: string, want: number) => {
      if (want === 1) await clickElement(client, { id: OPERATORS_PICKER + ".names" }, { scrollIntoView: true });
      await clickElement(client, { id: act(resident) + ".allow" }, { scrollIntoView: true });
      if (want === 1) await clickElement(client, { id: OPERATORS_PICKER + ".mode.limited" }, { scrollIntoView: true });
      await expect.poll(async () => {
        await tick.sprint(server, 3);
        await frames(client, 3);
        return (await server.run(OPERATORS, { colony, facility: furnace, resident: first })).facility.length;
      }, { timeout: 8_000, message: `the furnace admits ${want}` }).toBe(want);
      await tick.sprint(server, 5);
      await frames(client, 5);
      await scrollElementIntoView(client, { id: OPERATORS_PICKER + ".limit" });
      await input.move(client, { x: 0, y: 0 });
      await frames(client, 5);
    };
    await pick(first, 1);
    await run.shot(client, "09-card-operators-one", {
      subject: "The furnace's card, Operators: one resident selected, the card says how many it is limited to",
      worldState: { facility: furnace }, hard: true,
    });
    await pick(third, 2);
    await run.shot(client, "10-card-operators-two", {
      subject: "The furnace's card, Operators: two residents selected",
      worldState: { facility: furnace }, hard: true,
    });
    run.note("third", third);
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    run.write();
    await pair?.teardown(testInfo);
  }
});
