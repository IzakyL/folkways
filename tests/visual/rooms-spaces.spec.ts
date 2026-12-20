import { expect, test } from "@playwright/test";
import { defineTask, input, javaTask, screen, tick } from "@izakyl/blockwright-minecraft";
import { panelElements, waitForElement } from "../ldlib2";
import { QUIET_TOASTS } from "../shared/capture/ponder";
import { VisualRun } from "../shared/capture/visual-kit";
import { tryCommand, waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { BIND_COLONY, runColonyTask } from "../shared/colony/colony-tasks";
import { DISTRICT_CAMERA, DISTRICT_PROJECT, pressButton } from "../shared/colony/district-tool";
import { layFloor, tapV } from "../shared/combat/overhead";
import { RESIZE } from "../shared/combat/rts-fixtures";
import { BUDGET } from "../shared/harness/budgets";
import { frames } from "../shared/harness/bw-helpers";
import { tracePath } from "../shared/harness/out-paths";
import { launchPair, type E2EPair } from "../shared/harness/pair";
import { newRunId } from "../shared/harness/run-id";
import { textUnder } from "../shared/ui/book-cards";
import { STOCK_COLONY } from "./colony-stock";

const BOOK_ITEM = "folkways_core:colony_book";
const CARD = "folkways.room.card";

type Vec = { x: number; y: number; z: number };
type SeenSpace = { anchor: number[]; tier: number; use: string; region: string; uses: string[]; cells: number;
  criteria: Record<string, number>; title: string; grade: string; advice: string };

// Every room and open space the client was told about, as the Rooms lens draws them.
const SPACES = defineTask<void, SeenSpace[]>({
  name: "folkways.visual.rooms-spaces.seen", side: "client",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.front.engine.net.RoomsPacket"],
    body: `
var field = Class.forName("io.github.izakyl.folkways.core.world.client.ClientRooms").getDeclaredField("shown");
field.setAccessible(true);
var out = new ArrayList<Object>();
for (Object shown : (List<?>) field.get(null)) {
    var method = shown.getClass().getDeclaredMethod("room");
    method.setAccessible(true);
    var room = (RoomsPacket.Room) method.invoke(shown);
    var seen = new LinkedHashMap<String, Object>();
    seen.put("anchor", List.of(room.anchor().getX(), room.anchor().getY(), room.anchor().getZ()));
    seen.put("tier", room.tier());
    seen.put("use", room.useId());
    seen.put("region", room.region());
    seen.put("uses", room.uses());
    seen.put("cells", room.cells().length);
    seen.put("criteria", room.criteria());
    seen.put("title", room.title().getString());
    seen.put("grade", room.grade().getString());
    seen.put("advice", room.advice().getString());
    out.add(seen);
}
return out;
`,
  }),
});

function box(min: Vec, max: Vec): number[][] {
  const cells: number[][] = [];
  for (let x = min.x; x <= max.x; x++) {
    for (let y = min.y; y <= max.y; y++) {
      for (let z = min.z; z <= max.z; z++) cells.push([x, y, z]);
    }
  }
  return cells;
}

test("view from above: the Rooms lens grades farms, a pasture, a mine and vocation rooms, each with its card", async ({}, testInfo) => {
  test.setTimeout(BUDGET.heavy);
  const run = new VisualRun("rooms-spaces");
  const runId = newRunId();
  let pair: E2EPair | undefined;
  try {
    pair = await launchPair({
      server: { trace: tracePath("visual", "rooms-spaces-server"), instance: `visual-rooms-spaces-server-${runId}` },
      client: { trace: tracePath("visual", "rooms-spaces-client"), instance: `visual-rooms-spaces-client-${runId}` },
    });
    const { server, client } = pair;
    await client.run(RESIZE, { width: 1920, height: 1080, scale: 2 });
    const grounded = await waitForGroundedPlayer(server);
    const at = { x: Math.round(grounded.pos.x), y: Math.round(grounded.pos.y), z: Math.round(grounded.pos.z) };
    const y = at.y;
    for (const rule of ["doMobSpawning false", "doDaylightCycle false", "randomTickSpeed 0", "doFireTick false"]) {
      await tryCommand(server, `gamerule ${rule}`);
    }
    await tryCommand(server, "time set noon");
    await layFloor(server, { x: at.x - 30, z: at.z - 34 }, { x: at.x + 30, z: at.z + 6 }, y, "minecraft:grass_block", 8);
    // Everything lies north of the player, about o: a kitchen and a smithy under one roof and a mine (north row),
    // a well-kept farm, a neglected farm and a pasture (south row).
    const o = { x: at.x, y, z: at.z - 16 };
    const p = (dx: number, dy: number, dz: number): Vec => ({ x: o.x + dx, y: y + dy, z: o.z + dz });
    const s = (v: Vec) => `${v.x} ${v.y} ${v.z}`;
    const commands: string[] = [];

    // Kitchen (west) and smithy (east), 4 by 4 each, parted by a wall. The kitchen is bare; the smithy's floor is
    // carpeted and potted flowers stand in its corners, so its comfort and grade read well above the kitchen's.
    const h = p(-17, 0, -10);
    const r = (dx: number, dy: number, dz: number) => s({ x: h.x + dx, y: h.y + dy, z: h.z + dz });
    commands.push(
      `fill ${r(0, 0, 0)} ${r(10, 2, 5)} minecraft:spruce_planks`,
      `fill ${r(1, 0, 1)} ${r(4, 2, 4)} minecraft:air`,
      `fill ${r(6, 0, 1)} ${r(9, 2, 4)} minecraft:air`,
      `fill ${r(-1, 3, -1)} ${r(11, 3, 6)} minecraft:dark_oak_slab`,
      `setblock ${r(2, 0, 5)} minecraft:oak_door[facing=south,half=lower]`,
      `setblock ${r(2, 1, 5)} minecraft:oak_door[facing=south,half=upper]`,
      `setblock ${r(7, 0, 5)} minecraft:oak_door[facing=south,half=lower]`,
      `setblock ${r(7, 1, 5)} minecraft:oak_door[facing=south,half=upper]`,
      `setblock ${r(2, 0, 1)} minecraft:furnace[facing=south]`,
      `setblock ${r(1, 0, 1)} minecraft:chest`,
      `setblock ${r(4, 0, 1)} minecraft:torch`,
      `setblock ${r(1, 0, 4)} minecraft:torch`,
      `setblock ${r(4, 0, 4)} minecraft:torch`,
      `fill ${r(6, 0, 2)} ${r(9, 0, 4)} minecraft:red_carpet`,
      // The cell inside the door stays bare: a carpet there leaves no room for feet, and so no entrance.
      `setblock ${r(7, 0, 4)} minecraft:air`,
      `setblock ${r(7, 0, 1)} minecraft:smithing_table`,
      `setblock ${r(9, 0, 1)} minecraft:chest`,
      `setblock ${r(6, 0, 1)} minecraft:torch`,
      `setblock ${r(6, 0, 4)} minecraft:potted_red_tulip`,
      `setblock ${r(9, 0, 4)} minecraft:potted_blue_orchid`,
      `setblock ${r(9, 0, 2)} minecraft:torch`,
    );

    // A mine cut three deep into a stone mound (the world floor is too near bedrock to dig a pit), open to the
    // sky; a ladder, torches and a chest the colony holds inside.
    const mineMin = p(4, 0, -10);
    const mineMax = p(8, 2, -6);
    commands.push(
      `fill ${s(p(3, 0, -11))} ${s(p(9, 3, -5))} minecraft:stone`,
      `fill ${s(mineMin)} ${s({ ...mineMax, y: mineMax.y + 1 })} minecraft:air`,
      `fill ${s(p(6, 0, -10))} ${s(p(6, 2, -10))} minecraft:ladder[facing=south]`,
      `setblock ${s(p(4, 0, -6))} minecraft:torch`,
      `setblock ${s(p(8, 0, -10))} minecraft:torch`,
      `setblock ${s(p(8, 0, -6))} minecraft:chest[facing=west]`,
    );

    // The well-kept farm: wet farmland under four crops, a beehive by it and flowers about it.
    const goodMin = p(-17, -1, 2);
    const goodMax = p(-13, -1, 6);
    commands.push(`fill ${s(goodMin)} ${s(goodMax)} minecraft:farmland[moisture=7]`);
    const crops = ["minecraft:wheat[age=7]", "minecraft:carrots[age=7]", "minecraft:potatoes[age=7]", "minecraft:beetroots[age=3]",
      "minecraft:wheat[age=5]"];
    for (let dz = 0; dz < 5; dz++) {
      commands.push(`fill ${s({ x: goodMin.x, y, z: goodMin.z + dz })} ${s({ x: goodMax.x, y, z: goodMin.z + dz })} ${crops[dz]}`);
    }
    commands.push(`setblock ${s(p(-18, 0, 4))} minecraft:beehive[facing=west]`);
    for (const [dx, dz] of [[-18, 2], [-18, 6], [-12, 2], [-12, 4], [-12, 6], [-16, 1], [-14, 1], [-16, 7], [-14, 7]]) {
      commands.push(`setblock ${s(p(dx, 0, dz))} minecraft:potted_red_tulip`);
    }
    // The neglected farm: mostly bare dirt, one dry strip of young wheat.
    const poorMin = p(-5, -1, 2);
    const poorMax = p(-1, -1, 6);
    commands.push(
      `fill ${s(poorMin)} ${s(poorMax)} minecraft:coarse_dirt`,
      `fill ${s({ ...poorMin, z: poorMin.z + 2 })} ${s({ ...poorMax, z: poorMin.z + 2 })} minecraft:farmland[moisture=0]`,
      `fill ${s({ x: poorMin.x, y, z: poorMin.z + 2 })} ${s({ x: poorMax.x, y, z: poorMin.z + 2 })} minecraft:wheat[age=2]`,
    );

    // The pasture: a walled grass pen (fences would read as dining tables) with a pond in one corner and a lean-to
    // roof over two of its five rows, two sheep inside.
    const penMin = p(7, -1, 2);
    const penMax = p(11, -1, 6);
    commands.push(
      `fill ${s(p(6, 0, 1))} ${s(p(12, 0, 7))} minecraft:cobblestone_wall`,
      `fill ${s(p(7, 0, 2))} ${s(p(11, 0, 6))} minecraft:air`,
      `setblock ${s(p(11, -1, 6))} minecraft:water`,
      `fill ${s(p(10, 2, 1))} ${s(p(12, 2, 7))} minecraft:dark_oak_slab[type=top]`,
    );
    for (const command of commands) {
      await tryCommand(server, command);
    }
    await tryCommand(server, `summon minecraft:sheep ${p(8, 0, 3).x + 0.5} ${y} ${p(8, 0, 3).z + 0.5} {NoAI:1b}`);
    await tryCommand(server, `summon minecraft:sheep ${p(10, 0, 4).x + 0.5} ${y} ${p(10, 0, 4).z + 0.5} {NoAI:1b,Color:14}`);

    await tryCommand(server, `tp ${grounded.name} ${at.x + 0.5} ${y} ${at.z + 0.5} 180 0`);
    await tryCommand(server, `item replace entity ${grounded.name} weapon.mainhand with ${BOOK_ITEM}`);
    await tick.sprint(server, 5);
    const bound = await runColonyTask(server, BIND_COLONY, { player: grounded.name });
    const colonyId = String(bound.colony_id);
    // The farms and the pasture held as zones, the mine filed as a dig of nothing but air, its chest held.
    const mineBlocks: Array<{ offset: [number, number, number]; state: string }> = [];
    for (let dx = 0; dx <= mineMax.x - mineMin.x; dx++) {
      for (let dy = 0; dy <= mineMax.y - mineMin.y; dy++) {
        for (let dz = 0; dz <= mineMax.z - mineMin.z; dz++) mineBlocks.push({ offset: [dx, dy, dz], state: "minecraft:air" });
      }
    }
    const chest = p(8, 0, -6);
    const stocked = await runColonyTask(server, STOCK_COLONY, {
      player: grounded.name, colony_id: colonyId, members: [[chest.x, chest.y, chest.z]], demands: [],
      zones: [
        { kind: "folkways_vanilla:farm", cells: box(goodMin, goodMax), choice: { crop: "minecraft:wheat" } },
        { kind: "folkways_vanilla:farm", cells: box(poorMin, poorMax), choice: { crop: "minecraft:wheat" } },
        { kind: "folkways_vanilla:pasture", cells: box(penMin, penMax), choice: { animal: "minecraft:sheep" }, count: { target: 4 } },
      ],
      sites: [{ name: "Mine", anchor: [mineMin.x, mineMin.y, mineMin.z], blocks: mineBlocks }],
    });
    run.note("stocked", stocked);

    await tapV(client);
    await screen.waitFor(client, "OverheadScreen", { timeoutMs: 8_000 });
    const overview = { x: o.x - 4, y, z: o.z - 2 };
    await client.run(DISTRICT_CAMERA, { at: overview, yaw: 180, pitch: 62, distance: 42 });
    await client.run(QUIET_TOASTS);
    await pressButton(client, "Rooms");
    const wanted = ["kitchen", "smithy", "farm", "pasture", "mine"];
    let spaces: SeenSpace[] = [];
    const missing = () => wanted.filter(use => !spaces.some(space => space.use === use))
      .concat(spaces.filter(space => space.use === "farm").length < 2 ? ["second farm"] : []);
    for (let attempt = 0; attempt < 40 && missing().length > 0; attempt++) {
      await tick.sprint(server, 40);
      await frames(client, 20);
      spaces = await client.run(SPACES, undefined);
    }
    run.note("spaces", spaces);
    expect(missing(), `every space reached the lens: ${JSON.stringify(spaces)}`).toEqual([]);
    const find = (use: string, near: Vec) => spaces.filter(space => space.use === use)
      .sort((a, b) => Math.hypot(a.anchor[0] - near.x, a.anchor[2] - near.z) - Math.hypot(b.anchor[0] - near.x, b.anchor[2] - near.z))[0];
    const kitchen = find("kitchen", p(-15, 0, -8));
    const smithy = find("smithy", p(-9, 0, -8));
    const goodFarm = find("farm", goodMin);
    const poorFarm = find("farm", poorMin);
    const pasture = find("pasture", penMin);
    const mine = find("mine", mineMin);
    expect(goodFarm.region).toBe("facility");
    // Criteria come in the order the space's data lists them, the same on every space of a kind.
    const keys = (space: SeenSpace) => Object.keys(space.criteria);
    const FARM = ["hydration", "light", "variety", "bees", "farmland", "comfort"];
    expect(keys(goodFarm)).toEqual(FARM);
    expect(keys(poorFarm)).toEqual(FARM);
    expect(keys(pasture)).toEqual(["enclosure", "crowding", "water", "shelter", "grass"]);
    expect(keys(mine)).toEqual(["light", "storage", "access", "safety"]);
    // Every open space, as every room, says what would raise it.
    for (const space of [goodFarm, poorFarm, pasture, mine]) {
      expect(space.advice, `${space.use} at ${space.anchor.join(",")} has advice`).toMatch(/^(Suggestion: |All requirements met)/);
    }
    expect(mine.region).toBe("excavation");
    expect(goodFarm.tier, `the kept farm outgrades the neglected one: ${JSON.stringify([goodFarm, poorFarm])}`)
      .toBeGreaterThanOrEqual(poorFarm.tier + 2);
    expect(smithy.tier, `the comfortable smithy outgrades the bare kitchen: ${JSON.stringify([smithy, kitchen])}`)
      .toBeGreaterThan(kitchen.tier);
    expect(new Set(spaces.map(space => space.tier)).size, "at least three grades on show").toBeGreaterThanOrEqual(3);

    const park = async () => {
      const seen = await client.run(DISTRICT_PROJECT, { points: [] });
      await input.move(client, { x: Math.round(seen.width / 2), y: 4 });
      await frames(client, 5);
    };
    await park();
    await run.shot(client, "01-overview", {
      subject: "Rooms lens over every kind of space: kitchen and smithy, a mine, a kept and a neglected farm, a pasture, tinted by grade",
      worldState: { tiers: Object.fromEntries(spaces.map(space => [`${space.use}@${space.anchor.join(",")}`, space.tier])) }, hard: true,
    });

    // Each space close up: hovered, then clicked for its card; the card must carry its own criteria and bonus line.
    const visits: Array<{ name: string; space: SeenSpace; centre: Vec; words: string[]; subject: string }> = [
      { name: "farm", space: goodFarm, centre: p(-15, 0, 4), words: ["Hydration", "Beehives and bee nests", "Crop variety", "Crop growth ×"],
        subject: "the kept farm: hydration, light, crop variety, pollinators, farmland and comfort, and its crop growth bonus" },
      { name: "farm-poor", space: poorFarm, centre: p(-3, 0, 4), words: ["Hydration", "Farmland", "Crop growth ×"],
        subject: "the neglected farm: low hydration, farmland and variety, a lower grade and no growth bonus" },
      { name: "pasture", space: pasture, centre: p(8, 0, 5), words: ["Enclosure", "Space per animal", "Water source", "Shelter", "Grass", "Breeding cooldown ×"],
        subject: "the pasture: enclosure, space per animal, water, shelter and grass, and its breeding cooldown" },
      { name: "mine", space: mine, centre: p(6, 0, -8), words: ["Light", "Nearby stores", "Access", "Safety", "Digging ×"],
        subject: "the mine: light, storage, access and safety, and its digging speed" },
      { name: "smithy", space: smithy, centre: p(-9, 3, -8), words: ["Completeness", "Comfort", "Craft ×"],
        subject: "the carpeted smithy: completeness, spaciousness and comfort, and the crafting vocation's bonus" },
      { name: "kitchen", space: kitchen, centre: p(-14, 3, -8), words: ["Completeness", "Comfort", "Craft ×"],
        subject: "the bare kitchen beside it: no comfort, a lower grade, a smaller crafting bonus" },
    ];
    const FARM_NAMES = ["Hydration", "Light", "Crop variety", "Beehives and bee nests", "Farmland", "Comfort"];
    for (const [index, visit] of visits.entries()) {
      // The pointer goes to the middle of the space: on its roof for a room, on its floor otherwise.
      const target = { x: visit.centre.x + 0.5, y: visit.space.region === "enclosed" ? y + 3 : visit.centre.y, z: visit.centre.z + 0.5 };
      await client.run(DISTRICT_CAMERA, { at: visit.centre, yaw: 180, pitch: 72, distance: 20 });
      await frames(client, 15);
      const [over] = (await client.run(DISTRICT_PROJECT, { points: [target.x, target.y, target.z] })).at;
      await input.move(client, { x: Math.round(over.x), y: Math.round(over.y) });
      await frames(client, 6);
      const step = String(2 + index * 2).padStart(2, "0");
      await run.shot(client, `${step}-${visit.name}-hover`, {
        subject: `Hovering ${visit.subject.split(":")[0]}: the space lit and its scores beside the pointer`,
        worldState: { space: visit.space }, hard: true,
      });
      // The previous card was closed so it cannot cover this space.
      let text = "";
      for (let click = 0; click < 2 && !visit.words.every(word => text.includes(word)); click++) {
        await input.click(client, { x: Math.round(over.x), y: Math.round(over.y) });
        await tick.sprint(server, 5);
        await frames(client, 10);
        text = (await waitForElement(client, { id: CARD }, { timeoutMs: 3_000 }).catch(() => undefined))
          ? textUnder(await panelElements(client), CARD) : "";
      }
      if (!text) {
        await run.shot(client, `debug-${visit.name}-no-card`, { subject: "debug: no card", worldState: {}, hard: false });
      }
      expect(text, `a click opens the card of ${visit.name}`).not.toBe("");
      for (const word of visit.words) {
        expect(text, `the ${visit.name} card names ${word}`).toContain(word);
      }
      run.note(`card-${visit.name}`, text);
      expect(text, `the ${visit.name} card says what would raise it`)
        .toMatch(visit.space.region === "enclosed"
          ? /Add .+ \(Comfort → \d+, Grade → .+\)|Meets all room requirements/
          : /Suggestion: |All requirements met/);
      if (visit.name.startsWith("farm")) {
        const at = FARM_NAMES.map(name => text.indexOf(name));
        expect(at, `the ${visit.name} card lists its criteria in the data's order: ${text}`)
          .toEqual([...at].sort((a, b) => a - b));
      }
      await park();
      await run.shot(client, `${String(3 + index * 2).padStart(2, "0")}-${visit.name}-card`, {
        subject: `The card of ${visit.subject}`, worldState: { space: visit.space, card: text }, hard: true,
      });
      await input.key(client, { keyCode: 256 });
      await frames(client, 4);
    }

    // The pasture is a zone the colony holds: the Rooms lens opened the space's card on its grass above; the General
    // lens opens the zone's own.
    const pastureVisit = visits.find(visit => visit.name === "pasture")!;
    await pressButton(client, "General");
    await client.run(DISTRICT_CAMERA, { at: pastureVisit.centre, yaw: 180, pitch: 72, distance: 20 });
    await frames(client, 15);
    const [pen] = (await client.run(DISTRICT_PROJECT, { points: [pastureVisit.centre.x + 0.5, pastureVisit.centre.y, pastureVisit.centre.z + 0.5] })).at;
    await input.move(client, { x: Math.round(pen.x), y: Math.round(pen.y) });
    let roomCard = true;
    for (let click = 0; click < 2 && roomCard; click++) {
      await input.click(client, { x: Math.round(pen.x), y: Math.round(pen.y) });
      await tick.sprint(server, 5);
      await frames(client, 10);
      roomCard = (await panelElements(client)).some(element => element.id === CARD);
    }
    run.note("pasture-general-click", { roomCard });
    expect(roomCard, "in the General lens the pasture's grass opens the zone's card, not the space's").toBe(false);
    await park();
    await run.shot(client, "14-pasture-general-click", {
      subject: "A click on the held pasture's grass in the General lens opens the zone's own card",
      worldState: { space: pastureVisit.space }, hard: true,
    });
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    run.write();
    await pair?.teardown(testInfo);
  }
});
