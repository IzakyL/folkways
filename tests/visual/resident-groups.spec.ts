import { expect, test } from "@playwright/test";
import { defineTask, input, javaTask, tick } from "@izakyl/blockwright-minecraft";
import { ancestorsOf, clickElement, panelElements, scrollElementIntoView, typeIntoElement, visibleBox } from "../ldlib2";
import { foundColonyFast, openColonyPanelViaBook, waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { ADMIT_SETTLERS, MARK_MEMBERS, runColonyTask } from "../shared/colony/colony-tasks";
import { VisualRun } from "../shared/capture/visual-kit";
import { RESIZE } from "../shared/combat/rts-fixtures";
import { setVisualLanguage } from "../shared/capture/ponder";
import { launchPair, type E2EPair } from "../shared/harness/pair";
import { seededOffThreadServer } from "../shared/harness/mod-settings";
import { tracePath } from "../shared/harness/out-paths";
import { BUDGET } from "../shared/harness/budgets";
import { commandPos, frames, tryCommand } from "../shared/harness/bw-helpers";
import { BOOK_TABS, facilityAt, openFacilityInBook, waitForPresent } from "../shared/ui/book-cards";
import { clickTab, openResidentDetail } from "../shared/ui/colony-pages";
import { DRAFT, saveDraft } from "../shared/ui/draft";
import { dragGrip, pickGrip } from "../shared/ui/group-drag";
import { scrollCellIntoView, wheelCell } from "../shared/ui/site-panel";
import { showVocationColumn } from "../shared/ui/vocation-groups";

const EDITOR = "folkways.groups.editor";
const PAGE = "folkways.resident.";
const HELD = "folkways.card.operators.";
const FARMING = "folkways_vanilla:farming";
// The colony as the player's pages show it, with what waits to be saved.
const VIEW = ["io.github.izakyl.folkways.core.front.api.ui.Pages", "io.github.izakyl.folkways.core.front.engine.operation.SettingsDraft"];
const COLONY = `
var player = ctx.server().getPlayerList().getPlayerByName(Args.of(ctx).string("player"));
var kept = Pages.colonyOf(player).orElseThrow();
var colony = SettingsDraft.view(player, kept);`;

const WORDS = {
  en_us: { town: "Riverbend townsfolk", crew: "Smelting crew", night: "Night shift", renamed: "Furnace crew", kit: "Smelter kit" },
  zh_cn: { town: "河湾城居民", crew: "冶炼组", night: "夜班", renamed: "熔炉组", kit: "冶炼装束" },
} as const;

type Resident = { id: string; name: string; group: string };

const RESIDENTS = defineTask<{ player: string }, Resident[]>({
  name: "folkways.resident-groups.residents", side: "server",
  source: javaTask({
    imports: [...VIEW, "io.github.izakyl.folkways.core.facility.api.ResidentGroups",
      "io.github.izakyl.folkways.core.front.engine.colony.Residents"],
    body: COLONY + `
var groups = ResidentGroups.read(colony);
return colony.residents().stream().map(one -> Map.of("id", one.id().toString(),
    "name", Residents.of(colony, ctx.server(), one.id()).map(body -> body.mob().getDisplayName().getString()).orElse(""),
    "group", groups.groupOf(one.id()).map(group -> group.id().toString()).orElse(""))).toList();`,
  }),
});

const ALLOWED = defineTask<{ player: string; resident: string; facility: string }, boolean>({
  name: "folkways.resident-groups.allowed", side: "server",
  source: javaTask({
    imports: [...VIEW, "io.github.izakyl.folkways.core.facility.api.Operators"],
    body: COLONY + `
var a = Args.of(ctx);
return Operators.read(colony).permissions(UUID.fromString(a.string("resident"))).allows(UUID.fromString(a.string("facility")));`,
  }),
});

/** Makes an equipment profile, and tells what holds for a resident. */
const PROFILE = defineTask<{ player: string; name: string }, string>({
  name: "folkways.resident-groups.profile", side: "server",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.front.api.ui.Pages", "io.github.izakyl.folkways.core.equipment.api.EquipmentProfiles"],
    body: `
var a = Args.of(ctx);
var colony = Pages.colonyOf(ctx.server().getPlayerList().getPlayerByName(a.string("player"))).orElseThrow();
return EquipmentProfiles.of(colony).create(a.string("name")).id().toString();`,
  }),
});

const HOLDS = defineTask<{ player: string; resident: string }, { equipment: string; engage: boolean; hours: string; saved: string }>({
  name: "folkways.resident-groups.holds", side: "server",
  source: javaTask({
    imports: [...VIEW, "io.github.izakyl.folkways.core.facility.api.ResidentSettings"],
    body: COLONY + `
var a = Args.of(ctx);
var id = UUID.fromString(a.string("resident"));
var settings = ResidentSettings.read(colony);
return Map.of("equipment", settings.equipment(id).value().map(UUID::toString).orElse(""),
    "engage", settings.engage(id).value(), "hours", settings.hours(id).value().fixed() ? "fixed" : "flexible",
    "saved", ResidentSettings.read(kept).equipment(id).value().map(UUID::toString).orElse(""));`,
  }),
});

/** What every resident's priority for a vocation is, 0 when they may not do it. */
const PRIORITIES = defineTask<{ player: string; vocation: string }, Record<string, number>>({
  name: "folkways.resident-groups.priorities", side: "server",
  source: javaTask({
    imports: [...VIEW, "io.github.izakyl.folkways.core.front.engine.operation.WorkLevel",
      "io.github.izakyl.folkways.core.vocation.api.Vocations", "net.minecraft.resources.ResourceLocation"],
    body: COLONY + `
var vocation = Vocations.required(ResourceLocation.parse(Args.of(ctx).string("vocation")));
var found = new HashMap<String, Integer>();
for (var one : colony.residents()) {
  WorkLevel.of(colony, ctx.server(), one.id()).ifPresent(level ->
      found.put(one.id().toString(), level.allowed(vocation) ? level.priority(vocation).number() : 0));
}
return found;`,
  }),
});

for (const locale of ["zh_cn", "en_us"] as const) test(`residents are grouped and allowed by group (${locale})`, async ({}, testInfo) => {
  test.setTimeout(BUDGET.heavy);
  const words = WORDS[locale];
  const run = new VisualRun(`resident-groups-${locale}`);
  const runId = Date.now();
  let pair: E2EPair | undefined;
  try {
    pair = await launchPair({
      server: { trace: tracePath("visual", `resident-groups-${locale}-server`), instance: seededOffThreadServer(`resident-groups-server-${runId}`) },
      client: { trace: tracePath("visual", `resident-groups-${locale}-client`), instance: `resident-groups-client-${runId}` },
    });
    const { server, client } = pair;
    await setVisualLanguage(client, locale);
    await client.run(RESIZE, { width: 1920, height: 1080, scale: 2 });
    const player = await waitForGroundedPlayer(server);
    const origin = { x: Math.round(player.pos.x) + 4, y: Math.round(player.pos.y), z: Math.round(player.pos.z) + 4 };
    const founding = await foundColonyFast(server, client, player.name, { origin, residentCount: 4 });
    const colony = String(founding.evidence.colonyId);
    const furnaceAt = { x: origin.x, y: origin.y, z: origin.z + 6 };
    await tryCommand(server, `setblock ${commandPos(furnaceAt)} minecraft:furnace`);
    await runColonyTask(server, MARK_MEMBERS, { player: player.name, colony_id: colony, cells: [furnaceAt.x, furnaceAt.y, furnaceAt.z] });
    await tick.sprint(server, 5);
    const furnace = (await facilityAt(server, player.name, furnaceAt))!;
    expect(furnace).toBeTruthy();

    const settle = async () => { await tick.sprint(server, 25); await frames(client, 4); };
    const until = (message: string, check: () => Promise<boolean>) => expect.poll(async () => {
      await settle();
      return check();
    }, { message, timeout: 15_000 }).toBe(true);
    const click = async (id: string) => { await clickElement(client, { id }, { scrollIntoView: true }); await frames(client, 4); };
    const shows = async (id: string) => {
      const all = await panelElements(client);
      const element = all.find(one => one.id === id);
      return !!element && element.displayed !== false && ancestorsOf(all, element).every(parent => parent.displayed !== false);
    };
    const text = async (id: string) => {
      const all = await panelElements(client);
      return all.filter(element => element.id === id || ancestorsOf(all, element).some(parent => parent.id === id))
        .map(element => element.text ?? "").join(" ");
    };
    const shot = async (name: string, subject: string) => {
      await input.move(client, { x: 0, y: 0 });
      await run.shot(client, name, { subject, worldState: { locale }, hard: true });
    };
    const residents = () => server.run(RESIDENTS, { player: player.name });
    const groupOf = async (id: string) => (await residents()).find(one => one.id === id)!.group;
    const allowed = (id: string) => server.run(ALLOWED, { player: player.name, resident: id, facility: furnace });
    const grip = (id: string) => `${PAGE}grip.${id.slice(0, 8)}`;
    const head = (id: string) => `${PAGE}groups.group.${id}`;
    const fold = (id: string) => click(`${PAGE}groups.fold.${id}`);
    // The rows on show from top to bottom, by the resident each says it is.
    const listed = async () => (await panelElements(client))
      .filter(element => /^folkways\.resident\.row\.[0-9a-f]{8}$/.test(element.id ?? "") && element.displayed !== false)
      .sort((one, other) => one.y - other.y).map(element => element.id!.slice((PAGE + "row.").length));
    const groupNamed = async (name: string) => {
      const all = await panelElements(client);
      const label = all.find(element => element.text === name && ancestorsOf(all, element).some(parent => parent.id?.startsWith(head(""))));
      return label && ancestorsOf(all, label).find(parent => parent.id?.startsWith(head("")))!.id!.slice(head("").length);
    };
    const level = (id: string) => `folkways.level.${id}.`;
    const openLevel = async (id: string) => {
      await click(`${PAGE}groups.settings.${id}`);
      await until("its window tells of it", async () => !!(await text(level(id) + "path")).trim());
    };
    const closeLevel = (id: string) => click(`folkways.window.close.level.resident.${id}`);
    const make = async (parent: string | undefined, name: string, icon?: string) => {
      if (parent) await openLevel(parent);
      await click(parent ? level(parent) + "new" : PAGE + "groups.new");
      await typeIntoElement(client, { id: EDITOR + ".name" }, name);
      if (icon) {
        await click(EDITOR + ".icon");
        await typeIntoElement(client, { id: "folkways.selector.search" }, `&minecraft:${icon}`);
        await frames(client, 6);
        await click(`folkways.selector.result.minecraft.${icon}`);
        await click("folkways.selector.confirm");
      }
      await click(EDITOR + ".save");
      await until("the editor closes once it is made", async () => !await shows(EDITOR));
      if (parent) await closeLevel(parent);
      await until(`${name} is listed`, async () => !!await groupNamed(name));
      return (await groupNamed(name))!;
    };
    const admit = async (beds: { x: number; z: number }[]) => {
      const cells = beds.map(({ x, z }) => ({ x: origin.x + x, y: origin.y, z: origin.z + z }));
      for (const at of cells) {
        await tryCommand(server, `setblock ${commandPos(at)} minecraft:red_bed[part=foot,facing=east]`);
        await tryCommand(server, `setblock ${commandPos({ ...at, x: at.x + 1 })} minecraft:red_bed[part=head,facing=east]`);
      }
      await runColonyTask(server, MARK_MEMBERS, { player: player.name, colony_id: colony, cells: cells.flatMap(at => [at.x, at.y, at.z]) });
      const want = (await residents()).length + beds.length;
      for (let call = 0; call < beds.length + 6 && (await residents()).length < want; call++) {
        await runColonyTask(server, ADMIT_SETTLERS, { player: player.name, colony_id: colony, count: want - (await residents()).length });
        await tick.sprint(server, 20);
      }
      expect((await residents()).length).toBe(want);
    };
    // Every row on show stands with its columns under the same headings.
    const aligned = async () => {
      const all = await panelElements(client);
      const columns = new Map<string, number[]>();
      for (const element of all) {
        const column = /^folkways\.resident\.(group|vocation)\.(.+?)\.(?:colony|[0-9a-f]{8}|group\..+)$/.exec(element.id ?? "");
        if (!column || !element.width || element.displayed === false
          || ancestorsOf(all, element).some(parent => parent.displayed === false)) continue;
        columns.set(column[2], [...columns.get(column[2]) ?? [], element.x]);
      }
      expect(columns.size).toBeGreaterThan(2);
      for (const [name, xs] of columns) expect(Math.max(...xs) - Math.min(...xs), `${name} lines up`).toBeLessThanOrEqual(0.5);
    };

    await openColonyPanelViaBook(server, client, player.name, founding.standBlock);
    await clickTab(client, BOOK_TABS.residents);
    await settle();
    const everyone = await listed();
    expect(everyone.length).toBe(4);
    const full = Object.fromEntries((await residents()).map(one => [one.id.slice(0, 8), one.id]));
    const [first, second, third, fourth] = everyone.map(id => full[id]);
    await shot("01-no-groups", "The roster with no groups: as ever, with the dots each resident is dragged by");

    // Nested groups, filled by dragging the dots before a name.
    const town = await make(undefined, words.town, "bell");
    const crew = await make(town, words.crew, "furnace");
    const night = await make(undefined, words.night);
    await scrollElementIntoView(client, { id: grip(fourth) });
    await dragGrip(client, grip(fourth), head(crew), async () => {
      await run.shot(client, "02-dragging", { subject: "Dragging a resident: the group they would join marked", worldState: { locale }, hard: true });
    });
    await until("the resident is in the crew", async () => await groupOf(fourth) === crew);
    await scrollElementIntoView(client, { id: grip(second) });
    await pickGrip(client, grip(second));
    await pickGrip(client, grip(third));
    await shot("03-picked", "Two residents picked with Ctrl, to be dragged together");
    await dragGrip(client, grip(third), head(town));
    await until("both are in the town", async () => await groupOf(second) === town && await groupOf(third) === town);
    await dragGrip(client, `${PAGE}grip.group.${night}`, head(town));
    await until("the night shift stands inside the town", async () =>
      (await panelElements(client)).find(element => element.id === head(night))!.x
        > (await panelElements(client)).find(element => element.id === head(town))!.x);
    expect(await listed(), "groups first, those in none last").toEqual([fourth, second, third, first].map(id => id.slice(0, 8)));
    await aligned();
    await shot("04-groups", "Nested groups of residents, the ungrouped last, every column still in line");

    // A priority turned on a resident inside a group reaches that resident and nobody else.
    const cell = (id: string) => `${PAGE}vocation.${FARMING.replace(":", ".")}.${id.slice(0, 8)}`;
    const priorities = () => server.run(PRIORITIES, { player: player.name, vocation: FARMING });
    const turn = async (id: string) => {
      await scrollCellIntoView(server, client, `${PAGE}row.${id.slice(0, 8)}`, cell(id));
      const before = await priorities();
      await wheelCell(server, client, cell(id), before[id] > 1 ? -1 : 1);
      await until("the priority turned", async () => (await priorities())[id] !== before[id]);
      expect({ ...await priorities(), [id]: before[id] }, "only theirs").toEqual(before);
    };
    await showVocationColumn(server, client, "folkways.resident", FARMING, cell(third));
    await aligned();
    await turn(third);
    await shot("05-open-columns", "A vocation group open over grouped residents, columns in line");
    // What the group sets reaches those who follow it, once it is saved.
    const profile = await server.run(PROFILE, { player: player.name, name: words.kit });
    const holds = (id: string) => server.run(HOLDS, { player: player.name, resident: id });
    const choose = async (key: string) => {
      await click(`folkways.choice.option.${key}`);
      if (await shows("folkways.choice.confirm")) await click("folkways.choice.confirm");
    };
    const chosen = async (id: string) => !!(await panelElements(client)).find(element => element.id === id)?.classes?.includes("folkways_chosen");
    const cellOf = (setting: string, id: string) => `${PAGE}${setting}.${id}`;
    await settle();
    await click(cellOf("equipment", `group.${town}`));
    await shot("05a-equipment-choice", "A group's equipment profile: follow, none or one of the colony's; the book says how much is not saved");
    await choose(profile);
    await until("everyone in the town wears it", async () => (await holds(second)).equipment === profile && (await holds(fourth)).equipment === profile);
    expect((await holds(first)).equipment, "those outside do not").toBe("");
    expect((await holds(second)).saved, "nobody does before it is saved").toBe("");
    await click(cellOf("engage", `group.${crew}`));
    await choose("flee");
    await until("the crew flees", async () => !(await holds(fourth)).engage && (await holds(second)).engage);
    await click(cellOf("equipment", second.slice(0, 8)));
    await choose("none");
    await until("one of them wears none", async () => (await holds(second)).equipment === "");
    await click(cellOf("hours", "colony"));
    await waitForPresent(server, client, `${PAGE}settings.hours.window`);
    await click(`${PAGE}settings.hours.window.mode`);
    await until("the whole colony keeps hours", async () => (await holds(first)).hours !== "flexible");
    await shot("05c-hours", "Working hours set for the whole colony from its line");
    await click(`${PAGE}settings.hours.window.close`);
    // The crew keeps hours of its own, so that its block stands in the town's; one of them stands out of it.
    await click(cellOf("engage", `group.${town}`));
    await choose("engage");
    // Every column draws its blocks alike: hours of the crew's own, and a priority of the town's.
    await click(cellOf("hours", `group.${crew}`));
    await waitForPresent(server, client, `${PAGE}settings.hours.window`);
    await click(`${PAGE}settings.hours.window.own`);
    await click(`${PAGE}settings.hours.window.mode`);
    await until("the crew keeps no hours", async () => (await holds(fourth)).hours === "flexible" && (await holds(second)).hours !== "flexible");
    await click(`${PAGE}settings.hours.window.close`);
    const followed = (await priorities())[second];
    await wheelCell(server, client, `${PAGE}vocation.${FARMING.replace(":", ".")}.group.${town}`, followed > 1 ? -1 : 1);
    await until("the town farms at a priority of its own", async () => (await priorities())[second] !== followed);
    await shot("05d-levels", "Blocks of colour from the group that sets a value down over all who follow it; gaps where one sets their own; empty cells follow the colony");
    await run.hover(client, cellOf("equipment", fourth.slice(0, 8)), 10);
    await run.shot(client, "05d1-source", { subject: "An empty cell in a block pointed at: its value and source told, the source outlined", worldState: { locale }, hard: true });
    await input.move(client, { x: 0, y: 0 });
    await clickElement(client, { id: cellOf("equipment", second.slice(0, 8)) }, { scrollIntoView: true, button: "right" });
    await until("a right click follows the group again", async () => (await holds(second)).equipment === profile);

    // Leaving with something unsaved asks first, and Escape closes what stands foremost before that.
    const escape = async () => { await input.key(client, { keyCode: 256 }); await frames(client, 4); };
    await escape();
    await until("leaving asks first", () => shows(DRAFT + "leaving.stay"));
    await shot("05d2-leaving", "Leaving the book with unsaved changes: keep editing, discard or save");
    await escape();
    await until("Escape keeps editing", async () => !await shows(DRAFT + "leaving"));
    expect(await shows(DRAFT + "bar"), "the draft is still there").toBe(true);
    await saveDraft(server, client, () => shot("05d3-review", "Every change once, from what it was to what it becomes, and what they affect"));
    expect((await holds(fourth)).saved, "saved").toBe(profile);
    await shot("05d4-saved", "The same table with everything saved, no marks left");

    // A group's window is a resident's without what is personal, and a source leads to the level it names.
    await openResidentDetail(server, client, `${PAGE}name.${fourth.slice(0, 8)}`);
    await until("the title tells the groups around", async () => (await text(PAGE + "detail.path")).includes(words.crew));
    await click(PAGE + "detail.settings");
    await waitForPresent(server, client, `${PAGE}settings.equipment.from`);
    await scrollElementIntoView(client, { id: `${PAGE}settings.equipment.from` });
    await shot("05e-following", "A resident who follows: the title is the path to them, each setting says whom it follows and shows the value");
    await click(`${PAGE}settings.equipment.from`);
    await waitForPresent(server, client, level(town) + "settings.equipment.own");
    await until("the source has a window of its own", async () => (await text(level(town) + "path")).includes(words.town));
    expect(await shows("folkways.window.resident"), "over the one it was opened from").toBe(true);
    await click(level(town) + "settings.hours.from");
    await until("the colony's window comes over both", () => shows("folkways.window.level.resident.colony"));
    await until("the colony follows nothing", async () => await shows(level("colony") + "settings.equipment")
      && !await shows(level("colony") + "settings.hours.follow"));
    await shot("05f-stacked", "Windows opened from links lie over one another");
    await click(level("colony") + "settings.equipment");
    await until("a choice opens", () => shows("folkways.choice.option.none"));
    await escape();
    expect(await shows("folkways.choice.option.none"), "Escape closes the choice first").toBe(false);
    expect(await shows("folkways.window.level.resident.colony"), "and leaves the window").toBe(true);
    await escape();
    expect(await shows("folkways.window.level.resident.colony"), "then the window in front").toBe(false);
    expect(await shows(`folkways.window.level.resident.${town}`)).toBe(true);
    await escape();
    expect(await shows(`folkways.window.level.resident.${town}`)).toBe(false);
    expect(await shows("folkways.window.resident")).toBe(true);
    // Setting it here starts from what was followed.
    await click(`${PAGE}settings.equipment.own`);
    await until("it is their own now", () => chosen(`${PAGE}settings.equipment.own`));
    expect((await holds(fourth)).equipment, "with the same value").toBe(profile);
    await shot("05g-own", "The same setting set on its own: the other half of the switch pressed in, the value a button");
    await click(`${PAGE}settings.equipment.follow`);
    await until("following again there is nothing to save", async () => !await shows(DRAFT + "bar"));
    await click("folkways.window.close.resident");

    // Folding moves the residents after a group onto other rows, and they still answer for themselves.
    await fold(crew);
    expect(await listed()).toEqual([second, third, first].map(id => id.slice(0, 8)));
    await turn(second);
    await turn(first);
    await fold(town);
    expect(await listed()).toEqual([first.slice(0, 8)]);
    await turn(first);
    await shot("06-folded", "A folded group keeps its count and its row");
    await openResidentDetail(server, client, `${PAGE}name.${first.slice(0, 8)}`);

    // The resident's own window tells the group and changes it.
    await until("in no group they stand under the colony", async () => (await text(PAGE + "detail.path")).includes("/"));
    const at = PAGE + "detail.group";
    await shot("07-detail-ungrouped", "The resident's window says they are in no group");
    await click(at);
    await shot("08-detail-picker", "Any group can be picked for them, by its whole path");
    await click(`folkways.choice.option.${night}`);
    if (await shows("folkways.choice.confirm")) await click("folkways.choice.confirm");
    await until("they joined the night shift", async () => await groupOf(first) === night);
    await until("the window says so", async () => (await text(PAGE + "detail.path")).includes(words.night));
    await shot("09-detail-grouped", "The resident's window with the group they are in");
    await inside(client, "folkways.window.resident");
    await click("folkways.window.close.resident");
    await fold(town);
    await fold(crew);

    // A search opens the groups it finds someone in, even folded ones, and hides the rest.
    await fold(town);
    const search = async (query: string) => {
      await clickElement(client, { id: PAGE + "search" }, { scrollIntoView: true });
      await input.key(client, { keyCode: 269 });
      for (let count = 0; count < 40; count++) await input.key(client, { keyCode: 259 });
      if (query) await input.key(client, { text: query });
      await settle();
    };
    const names = await residents();
    await search(`"${names.find(one => one.id === fourth)!.name}"`);
    // Two may have come with the same name.
    const sought = names.find(one => one.id === fourth)!.name;
    expect((await listed()).sort()).toEqual(names.filter(one => one.name === sought).map(one => one.id.slice(0, 8)).sort());
    expect(await shows(head(town)) && await shows(head(crew))).toBe(true);
    expect(await shows(head(night)) || await shows(PAGE + "groups.none")).toBe(false);
    await turn(fourth);
    await shot("10-search", "A search opens the groups holding whom it found and hides the others");
    await search("");
    expect(await listed(), "folded again once the search is over").toEqual([]);
    await fold(town);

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

    // A facility limited to a group, on its card, which knows only what is saved.
    await saveDraft(server, client);
    await openFacilityInBook(server, client, furnace);
    await waitForPresent(server, client, HELD + "mode.limited");
    await scrollElementIntoView(client, { id: HELD + "mode.limited" });
    await until("with no limit the card says so", async () => await text(HELD + "limit") !== "");
    const unlimited = await text(HELD + "limit");
    await shot("11-card-any", "A facility's card: any resident may use it, the list folded");
    await click(HELD + "names");
    await shot("12-access-any", "The allowed residents by group, nothing included yet");
    await click(`${HELD}bind.${crew}.allow`);
    await until("the crew is allowed through its group", () => throughGroup(`${HELD}resident.${fourth}`));
    await click(`${HELD}resident.${second}.allow`);
    await click(HELD + "mode.limited");
    await until("the list holds once switched on", async () => !await allowed(third));
    await until("one more by themselves", () => allowed(second));
    expect(await allowed(fourth)).toBe(true);
    expect(await allowed(third)).toBe(false);
    await shot("13-access-limited", "A group and one more resident included; the limit is told at the top");
    await run.hover(client, `${HELD}resident.${fourth}`, 10);
    await run.shot(client, "13a-access-source", { subject: "A resident in the group's block pointed at: told whom it comes from, the group's choice outlined", worldState: { locale }, hard: true });
    await inside(client, HELD + "panel");
    await scrollElementIntoView(client, { id: HELD + "limit" });
    await shot("14-card-limited", "The card tells the limit in the same words");

    // One who comes later is let in by joining the group, with nothing changed on the facility.
    await admit([{ x: 0, z: -4 }]);
    const late = (await residents()).find(one => !full[one.id.slice(0, 8)])!.id;
    expect(await allowed(late)).toBe(false);
    await clickTab(client, BOOK_TABS.residents);
    await until("the newcomer is listed", async () => await shows(grip(late)));
    await scrollElementIntoView(client, { id: grip(late) });
    await dragGrip(client, grip(late), head(crew));
    await until("the newcomer may use the furnace", () => allowed(late));
    await saveDraft(server, client, () => shot("14a-drag-effects", "A resident dragged into a group: the move and what it changes for them"));

    // Lifting the limit takes groups and residents off together.
    await openFacilityInBook(server, client, furnace);
    await until("the newcomer is shown through the group", () => throughGroup(`${HELD}resident.${late}`));
    await shot("15-access-late", "A resident who joined the group later is allowed through it");
    await click(HELD + "mode.limited");
    await until("anyone again", async () => await allowed(third) && await allowed(first));
    await until("the card tells no limit", async () => await text(HELD + "limit") === unlimited);

    // However many residents there are, scrolling reaches every one, with only those near the ones in sight laid out.
    // A creative player lets them in whatever their bedrooms are like.
    await tryCommand(server, `gamemode creative ${player.name}`);
    await admit(Array.from({ length: 56 }, (_, bed) => ({ x: bed % 8 * 2, z: -6 - Math.floor(bed / 8) * 2 })));
    await clickTab(client, BOOK_TABS.residents);
    const all = (await residents()).map(one => one.id.slice(0, 8));
    // The page stands where it was left, which may be past the lines at the top.
    await scrollElementIntoView(client, { id: PAGE + "search" });
    await until("the roster knows everyone", async () => {
      const elements = await panelElements(client);
      return elements.some(element => element.text === String(all.length)
        && ancestorsOf(elements, element).some(parent => parent.id === PAGE + "colony"));
    });
    await scrollElementIntoView(client, { id: PAGE + "colony" });
    await settle();
    const reached = new Set(await listed());
    expect(reached.size, "only some lines are laid out").toBeLessThan(all.length);
    await shot("16-long-roster", "A long roster from its top");
    const port = async () => {
      const elements = await panelElements(client);
      return ancestorsOf(elements, elements.find(element => element.id === PAGE + "search")!)
        .filter(element => element.classes?.some(name => name.includes("view-port")))
        .reduce((outer, element) => element.depth < outer.depth ? element : outer);
    };
    const over = await port();
    const last = async () => {
      const elements = await panelElements(client);
      const rows = elements.filter(element => /^folkways\.resident\.row\.[0-9a-f]{8}$/.test(element.id ?? ""));
      return rows.reduce((low, row) => row.y > low.y ? row : low);
    };
    const middle = { x: Math.round(over.x + over.width / 2), y: Math.round(over.y + over.height / 2) };
    let foot = await last();
    // Wherever the page stands, the headings are in sight with the colony's line under them, and so is every group around a resident who is.
    const byId = Object.fromEntries((await residents()).map(one => [one.id.slice(0, 8), one.group]));
    const inSight = async () => {
      const elements = await panelElements(client);
      const heading = elements.find(element => element.id === "folkways.resident.open.folkways_core.processing")!;
      const box = visibleBox(elements, heading);
      expect(box && box.height >= heading.height - 1, "the headings are in sight").toBeTruthy();
      for (const row of elements.filter(element => /^folkways\.resident\.row\.[0-9a-f]{8}$/.test(element.id ?? ""))) {
        const around = { [crew]: [town, crew], [night]: [town, night], [town]: [town] }[byId[row.id!.slice(-8)]] ?? [];
        if (row.y < heading.y + (heading.height + 1) * (around.length + 2) || !visibleBox(elements, row)) continue;
        for (const group of around) {
          const at = elements.find(element => element.id === head(group));
          expect(at && visibleBox(elements, at) && at.y < row.y, `${group} is in sight above ${row.id}`).toBeTruthy();
        }
      }
      const colony = elements.find(element => element.id === PAGE + "colony");
      expect(colony && visibleBox(elements, colony), "the colony's line is in sight").toBeTruthy();
      const inner = elements.find(element => element.id === head(crew));
      return !!inner && inner.y <= heading.y + (heading.height + 1) * 3 + 2
        && elements.some(element => element.id === `${PAGE}row.${fourth.slice(0, 8)}` && visibleBox(elements, element)
          && element.y < heading.y + (heading.height + 1) * 4);
    };
    let nested = false;
    for (let turn = 0; turn < 90; turn++) {
      // LDLib scrolls what was under the pointer in the last frame drawn.
      await input.move(client, middle);
      await frames(client, 2);
      await input.scroll(client, { at: middle, yOffset: -1, count: turn < 30 ? 1 : 3 });
      await settle();
      if (await inSight() && !nested) {
        nested = true;
        await shot("16a-kept-in-sight", "Scrolled past: the headings, the colony and the groups around the first resident stay, their blocks unbroken");
      }
      (await listed()).forEach(id => reached.add(id));
      const now = await last();
      if (now.id === foot.id && now.y === foot.y) break;
      foot = now;
    }
    expect([...reached].sort(), `scrolling reaches everyone, down to ${JSON.stringify([foot.id, foot.y])}`).toEqual([...all].sort());
    expect(nested, "both groups around a resident were kept in sight").toBe(true);
    expect((await listed()).length, "lines left behind are taken away").toBeLessThan(all.length);
    expect(visibleBox(await panelElements(client), await last()), "the last resident is in sight").toBeTruthy();
    await shot("17-long-roster-foot", "The same roster scrolled to its last resident");
    // A drag from the foot scrolls all the way up to a group that was not laid out when it began.
    const lowest = (await last()).id!.slice((PAGE + "row.").length);
    await dragGrip(client, grip(lowest), head(crew));
    await until("the last resident joined the crew", async () => await groupOf((await residents()).find(one => one.id.startsWith(lowest))!.id) === crew);
    await search(`"${(await residents()).find(one => one.id.startsWith(all.at(-1)!))!.name}"`);
    expect(await listed(), "a search reaches those out of sight").toContain(all.at(-1));
    await search("");

    // Deleting a group sends its residents up a level.
    await scrollElementIntoView(client, { id: PAGE + "colony" });
    await openLevel(crew);
    await clickElement(client, { id: level(crew) + "name" });
    await input.key(client, { keyCode: 65, modifiers: ["ctrl"] });
    await input.key(client, { text: words.renamed });
    await input.key(client, { keyCode: 257 });
    await until("Enter names the group", async () => await groupNamed(words.renamed) === crew);
    await shot("18-group-window", "All there is to do with a group in its window: name, icon, place, a subgroup, deleting it and its settings");
    await inside(client, `folkways.window.level.resident.${crew}`);
    await click(level(crew) + "delete");
    await until("its window goes with it", async () => !await shows(`folkways.window.level.resident.${crew}`));
    await until("the crew's residents are in the town", async () => await groupOf(fourth) === town);
    await saveDraft(server, client, () => shot("18a-delete-group", "A deleted group told by its deletion alone"));
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});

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
