import { expect, test } from "@playwright/test";
import { defineTask, input, javaTask, tick } from "@izakyl/blockwright-minecraft";
import { ancestorsOf, childrenOf, clickElement, panelElements, scrollElementIntoView, typeIntoElement, visibleBox } from "../ldlib2";
import { foundColonyFast, openColonyPanelViaBook, waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { MARK_MEMBERS, runColonyTask } from "../shared/colony/colony-tasks";
import { VisualRun } from "../shared/capture/visual-kit";
import { RESIZE } from "../shared/combat/rts-fixtures";
import { setVisualLanguage } from "../shared/capture/ponder";
import { launchPair, type E2EPair } from "../shared/harness/pair";
import { seededOffThreadServer } from "../shared/harness/mod-settings";
import { tracePath } from "../shared/harness/out-paths";
import { BUDGET } from "../shared/harness/budgets";
import { clickUnverified, commandPos, frames, tryCommand } from "../shared/harness/bw-helpers";
import { BOOK_TABS, facilityAt, openFacilityInBook, waitForPresent } from "../shared/ui/book-cards";
import { clickTab, openResidentDetail } from "../shared/ui/colony-pages";
import { onShow, saveDraft } from "../shared/ui/draft";
import { dragGrip, pickGrip } from "../shared/ui/group-drag";
import { ZONE_FIXTURES } from "./ui-catalog";

const EDITOR = "folkways.groups.editor";
const PAGE = "folkways.book.facilities.";
const HELD = "folkways.resident.facilities.";

const WORDS = {
  en_us: { farm: "Wheat farm", trees: "Tree farm", city: "Riverbend", district: "East side", house: "House 1", spare: "House 2", renamed: "Corner house", byName: "name:wheat", inHouse: "type:bed group:\"house 1\"", empty: "No resident allowed" },
  zh_cn: { farm: "小麦农场", trees: "树场", city: "河湾城", district: "东区", house: "1 号居民楼", spare: "2 号居民楼", renamed: "转角楼", byName: "name:小麦", inHouse: "type:床 group:\"1 号居民楼\"", empty: "没有居民被允许操作" },
} as const;

// The colony as the player's pages show it, with what waits to be saved.
const VIEW = "io.github.izakyl.folkways.core.front.engine.operation.SettingsDraft";

const ALLOWED = defineTask<{ player: string; resident: string; facility: string }, boolean>({
  name: "folkways.facility-groups.allowed", side: "server",
  source: javaTask({
    imports: [VIEW, "io.github.izakyl.folkways.core.front.api.ui.Pages", "io.github.izakyl.folkways.core.facility.api.Operators"],
    body: `
var a = Args.of(ctx);
var player = ctx.server().getPlayerList().getPlayerByName(a.string("player"));
var colony = SettingsDraft.view(player, Pages.colonyOf(player).orElseThrow());
var resident = colony.residents().stream().filter(one -> one.id().toString().startsWith(a.string("resident"))).findFirst().orElseThrow();
return Operators.read(colony).permissions(resident.id()).allows(UUID.fromString(a.string("facility")));`,
  }),
});

/** The group a facility or a group is in, or nothing. */
const PARENT = defineTask<{ player: string; id: string }, string>({
  name: "folkways.facility-groups.parent", side: "server",
  source: javaTask({
    imports: [VIEW, "io.github.izakyl.folkways.core.front.api.ui.Pages", "io.github.izakyl.folkways.core.facility.api.FacilityGroups"],
    body: `
var a = Args.of(ctx);
var player = ctx.server().getPlayerList().getPlayerByName(a.string("player"));
var groups = FacilityGroups.read(SettingsDraft.view(player, Pages.colonyOf(player).orElseThrow()));
var id = UUID.fromString(a.string("id"));
var group = groups.groups().get(id);
return (group != null ? group.parent() : groups.groupOf(id).map(FacilityGroups.Group::id)).map(UUID::toString).orElse("");`,
  }),
});

for (const locale of ["zh_cn", "en_us"] as const) test(`facilities are named, grouped and allowed by group (${locale})`, async ({}, testInfo) => {
  test.setTimeout(BUDGET.heavy);
  const words = WORDS[locale];
  const run = new VisualRun(`facility-groups-${locale}`);
  const runId = Date.now();
  let pair: E2EPair | undefined;
  try {
    pair = await launchPair({
      server: { trace: tracePath("visual", `facility-groups-${locale}-server`), instance: seededOffThreadServer(`facility-groups-server-${runId}`) },
      client: { trace: tracePath("visual", `facility-groups-${locale}-client`), instance: `facility-groups-client-${runId}` },
    });
    const { server, client } = pair;
    await setVisualLanguage(client, locale);
    await client.run(RESIZE, { width: 1920, height: 1080, scale: 2 });
    const player = await waitForGroundedPlayer(server);
    const origin = { x: Math.round(player.pos.x) + 4, y: Math.round(player.pos.y), z: Math.round(player.pos.z) + 4 };
    const founding = await foundColonyFast(server, client, player.name, { origin, residentCount: 3 });
    const at = (x: number, z: number) => ({ x: origin.x + x, y: origin.y, z: origin.z + z });
    const blocks = { chest: at(0, 3), larder: at(2, 3), furnace: at(0, 6), table: at(2, 6) };
    for (const [block, state] of [
      [blocks.chest, "chest"], [blocks.larder, "chest"], [blocks.furnace, "furnace"], [blocks.table, "crafting_table"],
    ] as const) await tryCommand(server, `setblock ${commandPos(block)} minecraft:${state}`);
    await runColonyTask(server, MARK_MEMBERS, {
      player: player.name, colony_id: String(founding.evidence.colonyId),
      cells: Object.values(blocks).flatMap(block => [block.x, block.y, block.z]),
    });
    const farms: string[] = [];
    for (const [x, z] of [[-12, -10], [-40, -10]]) {
      await tryCommand(server, `tp ${player.name} ${commandPos(at(x, z))}`);
      await tick.sprint(server, 5);
      const { zones } = await runColonyTask(server, ZONE_FIXTURES, { player: player.name });
      farms.push(zones.find(zone => zone.type.includes("farm"))!.id);
    }
    const ids = Object.fromEntries(await Promise.all(Object.entries({ ...blocks, bed: founding.bedFeet[0] }).map(async ([name, block]) =>
      [name, (await facilityAt(server, player.name, block))!]))) as Record<keyof typeof blocks | "bed", string>;
    expect(Object.values(ids).every(Boolean), JSON.stringify(ids)).toBe(true);

    const settle = async () => { await tick.sprint(server, 25); await frames(client, 4); };
    const until = (message: string, check: () => Promise<boolean>) => expect.poll(async () => {
      await settle();
      return check();
    }, { message, timeout: 15_000 }).toBe(true);
    const click = async (id: string) => { await clickElement(client, { id }, { scrollIntoView: true }); await frames(client, 4); };
    const has = async (id: string) => (await panelElements(client)).some(element => element.id === id && element.displayed !== false);
    const text = async (id: string) => {
      const all = await panelElements(client);
      return all.filter(element => element.id === id || ancestorsOf(all, element).some(parent => parent.id === id))
        .map(element => element.text ?? "").join(" ");
    };
    const shot = async (name: string, subject: string) => {
      await input.move(client, { x: 0, y: 0 });
      await run.shot(client, name, { subject, worldState: { locale }, hard: true });
    };
    /** Whether a line of an access list is shown allowed, and whether it can be denied here. */
    const choice = async (line: string) => {
      const all = await panelElements(client);
      const of = (key: string) => all.find(element => element.id === `${line}.${key}`);
      return { allowed: !!of("allow")?.classes?.includes("folkways_chosen"), denied: !!of("deny")?.classes?.includes("folkways_chosen"),
        fixed: of("deny")?.active === false };
    };
    /** Whether a line only stands in the block of a group that allows it, with nothing to press. */
    const throughGroup = async (line: string) => (await panelElements(client))
      .some(element => element.id === line && !!element.classes?.includes("folkways_through"));
    const save = async () => { await click(EDITOR + ".save"); await until("the editor closes once saved", async () => !await has(EDITOR)); };
    const pick = async (item: string) => {
      await click(EDITOR + ".icon");
      await typeIntoElement(client, { id: "folkways.selector.search" }, `&minecraft:${item}`);
      await frames(client, 6);
      await click(`folkways.selector.result.minecraft.${item}`);
    };
    const group = async (name: string) => {
      const all = await panelElements(client);
      const label = all.find(element => element.text === name && ancestorsOf(all, element).some(parent => parent.id?.startsWith(PAGE + "groups.group.")));
      return label && ancestorsOf(all, label).find(parent => parent.id?.startsWith(PAGE + "groups.group."))!.id!.slice((PAGE + "groups.group.").length);
    };
    const level = (id: string) => `folkways.level.${id}.`;
    const openLevel = async (id: string) => {
      await click(`${PAGE}groups.settings.${id}`);
      await until("its window tells of it", async () => !!(await text(level(id) + "path")).trim());
    };
    const closeLevel = (id: string) => click(`folkways.window.close.level.facility.${id}`);
    const make = async (parent: string | undefined, name: string, icon?: string, photo?: string) => {
      if (parent) await openLevel(parent);
      await click(parent ? level(parent) + "new" : PAGE + "groups.new");
      await typeIntoElement(client, { id: EDITOR + ".name" }, name);
      if (icon) { await pick(icon); await click("folkways.selector.confirm"); }
      if (photo) await shot(photo, "Naming a group: icon, name and the group it goes inside");
      await save();
      if (parent) await closeLevel(parent);
      await until(`${name} is listed`, async () => !!await group(name));
      return (await group(name))!;
    };

    const drag = (from: string, to: string, during?: () => Promise<void>) => dragGrip(client, from, to, during);
    const groupsOf = (id: string) => server.run(PARENT, { player: player.name, id });
    const holds = async (group: string, facility: string) => (await groupsOf(facility)) === group;

    await openColonyPanelViaBook(server, client, player.name, founding.standBlock);
    await clickTab(client, BOOK_TABS.facilities);
    await settle();
    await shot("01-by-kind", "The Facilities page before anything is named");

    // A name and an icon from the facility's card.
    await openFacilityInBook(server, client, farms[0]);
    await shot("02-card", "A facility's card says what it is, its group, and offers the editor");
    await click("folkways.card.identity.edit");
    await typeIntoElement(client, { id: EDITOR + ".name" }, words.farm);
    await pick("bread");
    await shot("03-icon-picker", "Any registered item can be picked as the icon");
    await click("folkways.selector.confirm");
    await shot("04-facility-editor", "A facility's name, icon and group in one small window");
    await save();
    await until("the farm wears its name", async () => (await text(`folkways.book.facility.${farms[0]}`)).includes(words.farm));
    await openFacilityInBook(server, client, farms[1]);
    await click("folkways.card.identity.edit");
    await typeIntoElement(client, { id: EDITOR + ".name" }, words.trees);
    await pick("oak_sapling");
    await click("folkways.selector.confirm");
    await save();
    await settle();
    await shot("05-named", "Two farms told apart by name and icon, on the page and in the card's caption");
    await clickUnverified(client, { id: "folkways.window.close.book_card" });
    await frames(client, 4);

    // Nested groups, filled by dragging the dots before a line.
    await shot("06-no-groups", "No groups yet: facilities by kind, each line with the dots it is dragged by");
    const city = await make(undefined, words.city, "bell");
    const district = await make(city, words.district);
    const house = await make(district, words.house, "red_bed", "07-group-editor");
    const spare = await make(undefined, words.spare);
    await scrollElementIntoView(client, { id: `${PAGE}grip.${ids.furnace}` });
    await drag(`${PAGE}grip.${ids.furnace}`, `${PAGE}groups.group.${house}`, async () => {
      await run.shot(client, "08-dragging", {
        subject: "Dragging a station: its name beside the pointer, the group it would go into marked",
        worldState: { locale }, hard: true,
      });
    });
    await until("the furnace is in the house", () => holds(house, ids.furnace));
    // Several picked with Ctrl go together.
    for (const id of [ids.table, ids.bed]) {
      await scrollElementIntoView(client, { id: `${PAGE}grip.${id}` });
      await pickGrip(client, `${PAGE}grip.${id}`);
    }
    await shot("09-picked", "Two facilities picked with Ctrl, to be dragged together");
    await drag(`${PAGE}grip.${ids.bed}`, `${PAGE}groups.group.${house}`);
    await until("the picked two are in the house", async () => await holds(house, ids.table) && await holds(house, ids.bed));
    // A whole group goes inside another, and never inside itself.
    await scrollElementIntoView(client, { id: `${PAGE}grip.group.${spare}` });
    await drag(`${PAGE}grip.group.${spare}`, `${PAGE}groups.group.${district}`);
    await until("the spare group is in the district", async () => (await groupsOf(spare)) === district);
    await scrollElementIntoView(client, { id: `${PAGE}grip.group.${city}` });
    await drag(`${PAGE}grip.group.${city}`, `${PAGE}groups.group.${house}`);
    await settle();
    expect(await groupsOf(city), "a group cannot go inside itself").toBe("");
    await scrollElementIntoView(client, { id: `${PAGE}groups.group.${city}` });
    await shot("10-groups", "Nested groups over facilities of different kinds, the ungrouped below by kind");
    await inside(client, "folkways.book.facilities.list");
    await saveDraft(server, client, () => shot("10a-review", "Groups made, nested and filled, told once each before they are saved"));

    // A resident held to the group follows it.
    await clickTab(client, BOOK_TABS.residents);
    const row = (await panelElements(client)).find(element => element.id?.startsWith("folkways.resident.name."))!.id!;
    const resident = row.slice("folkways.resident.name.".length);
    await openResidentDetail(server, client, row);
    await click("folkways.resident.detail.facilities");
    await waitForPresent(server, client, HELD + "mode.limited");
    await shot("11-resident-any", "A resident with nothing included may use any facility");
    expect(await has(`${HELD}bind.${city}`), "a group around other groups takes in what they hold").toBe(true);
    expect(await server.run(ALLOWED, { player: player.name, resident, facility: ids.larder })).toBe(true);
    expect(await has(HELD + "limit"), "with the list out of force the page says that nothing is limited").toBe(true);
    expect(await choice(`folkways.resident.facility.${ids.larder}`), "nothing is denied while the list is out of force").toEqual({ allowed: false, denied: false, fixed: true });
    // What is followed is only shown, until it is set for this resident alone.
    await click(HELD + "own");
    await settle();
    await click(`${HELD}bind.${house}.allow`);
    await until("the group is on the list", () => throughGroup(`folkways.resident.facility.${ids.bed}`));
    expect(await server.run(ALLOWED, { player: player.name, resident, facility: ids.larder }), "a list that is off limits nothing").toBe(true);
    await shot("11b-resident-listed-off", "A group listed while the switch is off: any facility yet");
    await click(HELD + "mode.limited");
    await until("the list holds once switched on", async () => !await server.run(ALLOWED, { player: player.name, resident, facility: ids.larder }));
    await until("the bed is allowed through its group", () => throughGroup(`folkways.resident.facility.${ids.bed}`));
    expect(await choice(`folkways.resident.facility.${ids.larder}`)).toEqual({ allowed: false, denied: true, fixed: false });
    await shot("12-resident-group", "The group included: its facilities follow it, the limit is told at the top");
    expect(await server.run(ALLOWED, { player: player.name, resident, facility: ids.bed })).toBe(true);
    expect(await server.run(ALLOWED, { player: player.name, resident, facility: ids.larder })).toBe(false);
    await inside(client, "folkways.window.resident");

    // Filing one more chest in the group opens it to the resident without touching them.
    await clickTab(client, BOOK_TABS.facilities);
    await scrollElementIntoView(client, { id: `${PAGE}grip.${ids.larder}` });
    await drag(`${PAGE}grip.${ids.larder}`, `${PAGE}groups.group.${house}`);
    await until("a chest filed later is allowed at once", () => server.run(ALLOWED, { player: player.name, resident, facility: ids.larder }));
    await until("the resident's list follows", () => throughGroup(`folkways.resident.facility.${ids.larder}`));
    await scrollElementIntoView(client, { id: `folkways.resident.facility.${ids.larder}` });
    await shot("13-resident-follows", "A chest filed in the group later is allowed through it");

    const search = async (query: string) => {
      await clickElement(client, { id: PAGE + "search" });
      await input.key(client, { keyCode: 269 });
      for (let count = 0; count < 40; count++) await input.key(client, { keyCode: 259 });
      if (query) await input.key(client, { text: query });
      await settle();
      const all = await panelElements(client);
      return all.filter(element => element.id?.startsWith("folkways.book.facility.") && !element.id.includes(".show.")
        && ancestorsOf(all, element).some(parent => parent.id === PAGE + "list"))
        .map(element => element.id!.slice("folkways.book.facility.".length)).sort();
    };
    expect(await search(words.byName), "a field finds part of the name").toEqual([farms[0]]);
    await run.hover(client, PAGE + "search", 12);
    await run.shot(client, "14-search", { subject: "The search finds the farm by name", worldState: { locale }, hard: true });
    expect(await search(words.inHouse), "fields join").toEqual([ids.bed]);
    expect(await search(`${words.inHouse} OR ${words.byName}`)).toEqual([ids.bed, farms[0]].sort());
    await search("");
    // A group of facilities takes residents by a list of its own, and each side says what the other turns away.
    const TAKES = level(city) + "access.";
    await openLevel(city);
    await waitForPresent(server, client, TAKES + "mode.limited");
    expect(await onShow(client, TAKES + "follow"), "nothing stands over the topmost group").toBe(false);
    await shot("14a-group-access", "A group's window: name, icon, place, and whom its facilities take, anyone yet");
    await click(TAKES + "mode.limited");
    await until("nobody may use the house", async () => !await server.run(ALLOWED, { player: player.name, resident, facility: ids.bed }));
    await until("the line says so without unfolding", async () => (await text(`${PAGE}groups.shut.${city}`)).includes(words.empty));
    expect(await text(`folkways.book.facility.shut.${ids.bed}`), "so do its facilities").toContain(words.empty);
    await shot("14c-group-access-nobody", "A list switched on with nothing on it takes nobody: said after every name it holds for");
    await inside(client, `folkways.window.level.facility.${city}`);
    await click(level(city) + "name");
    await closeLevel(city);
    await shot("14c1-warnings", "The warnings on the page, with the marks of what is not saved");
    await inside(client, "folkways.book.facilities.list");
    await until("the resident's window says why", () => has(`${HELD}refused.${ids.bed}`));
    await clickTab(client, BOOK_TABS.residents);
    await click("folkways.window.close.resident");
    await openResidentDetail(server, client, row);
    await click("folkways.resident.detail.facilities");
    await until("the window tells it again", () => has(`${HELD}refused.${ids.bed}`));
    await scrollElementIntoView(client, { id: `${HELD}refused.${ids.bed}` });
    await shot("14d-turned-away", "A facility the resident may use on their side but that does not take them");
    await inside(client, "folkways.window.resident");
    await apart(client, "folkways.resident.facility.");
    await click("folkways.window.close.resident");
    await saveDraft(server, client, () => shot("14e-review", "Facilities left with nobody and residents left with none are told in red"));
    await clickTab(client, BOOK_TABS.facilities);
    await openLevel(house);
    await waitForPresent(server, client, level(house) + "access.follow");
    await shot("15-inner-group", "A group inside another follows its list, and its title is the path to it");
    await clickElement(client, { id: level(house) + "name" });
    await input.key(client, { keyCode: 65, modifiers: ["ctrl"] });
    await input.key(client, { text: words.renamed });
    await input.key(client, { keyCode: 257 });
    await until("the group wears its new name", async () => await group(words.renamed) === house);
    await click(level(house) + "icon");
    await typeIntoElement(client, { id: "folkways.selector.search" }, "&minecraft:oak_door");
    await frames(client, 6);
    await click("folkways.selector.result.minecraft.oak_door");
    await click("folkways.selector.confirm");
    await settle();
    await shot("15a-group-icon", "The group renamed and with another icon, from its window");
    await click(level(house) + "delete");
    await until("the group is gone", async () => !await has(`${PAGE}groups.group.${house}`));
    await saveDraft(server, client, () => shot("15b-delete-group", "Deleting a group is told before it is saved"));
    // With nothing over the outermost group there is nothing to follow: its limit is lifted by the box.
    await openLevel(city);
    await click(TAKES + "mode.limited");
    await until("the group takes anyone again", async () => !await has(`${PAGE}groups.shut.${city}`));
    await saveDraft(server, client);
    expect(await server.run(ALLOWED, { player: player.name, resident, facility: ids.chest }), "an emptied list lets nothing in").toBe(false);
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});

// What stands on one line of an access list keeps clear of its neighbours, the name with room to be read.
async function apart(client: E2EPair["client"], member: string) {
  const all = await panelElements(client);
  const lines = all.filter(element => element.id?.startsWith(member) && /[0-9a-f]{12}$/.test(element.id) && visibleBox(all, element));
  expect(lines.length).toBeGreaterThan(0);
  for (const line of lines) {
    const beside = childrenOf(all, ancestorsOf(all, line).at(-1)!).filter(element => element.width > 0 && visibleBox(all, element))
      .sort((left, right) => left.x - right.x);
    beside.slice(1).forEach((next, index) => {
      const before = beside[index];
      expect(before.x + before.width, `${before.id ?? before.text} runs into ${next.id ?? next.text}`).toBeLessThanOrEqual(next.x + 0.5);
    });
    const name = all.find(element => element.text && element.index > beside[0].index && ancestorsOf(all, element).includes(ancestorsOf(all, line).at(-1)!))!;
    // A short name needs no more than itself; how much is left depends on how long the position beside it is.
    expect(name.width, `${name.text} has room to be told from its likes`).toBeGreaterThanOrEqual(Math.min(60, name.text!.length * 9));
  }
}

// Nothing drawn in this element runs past its sides.
async function inside(client: E2EPair["client"], id: string) {
  const all = await panelElements(client);
  const frame = all.find(element => element.id === id)!;
  for (const element of all) {
    if (!visibleBox(all, element) || !ancestorsOf(all, element).some(parent => parent.id === id)) continue;
    expect(element.x, element.id ?? element.text).toBeGreaterThanOrEqual(frame.x - 1);
    expect(element.x + element.width, element.id ?? element.text).toBeLessThanOrEqual(frame.x + frame.width + 1);
  }
}
