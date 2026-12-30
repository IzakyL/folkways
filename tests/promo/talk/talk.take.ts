import { randomBytes } from "node:crypto";
import { readFileSync, writeFileSync } from "node:fs";
import { expect, test } from "@playwright/test";
import { screen, tick, world } from "@izakyl/blockwright-minecraft";
import { cameraLookingAt } from "@izakyl/blockwright-minecraft/internal";
import type { Vec } from "../../shared/colony/colony-founding";
import { tryCommand } from "../../shared/harness/bw-helpers";
import { recordingPath } from "../assistant/assistant-provider";
import { layDiningTable, preferCrafting, rollUntil, setVitals, stageDining, SUPPLY_BOX, tableGroup } from "../cookery/cookery-scene";
import { licenseCrewFast, setMaintainDemandsFast, storeCount } from "../kit/fast-setup";
import { promoClip, setTickRate, sleepMs, take } from "../kit/promo-kit";
import { followCamera, releaseFollow } from "../kit/smooth-camera";
import {
  armCrew, castColony, drawZone, eraseZone, postGuard, worn, dressCrew, laborOf, drift, exchanges, frame, ground, hands, heard, K, openStage, openTalkSettings,
  pinResidents, press, recordStageTopics, routeToLoopback, seen, startTalk, startWork, typeInto, WINE_FOX, type Beat, type Exchange, type Hand,
  type Pin, type Pose, type Stage, type StageTopic,
} from "./talk-stage";

// Resident life. First the player sets up an LLM profile for Resident Talk in its own settings screen; closed, six
// residents round a campfire hold three conversations at once while they warm themselves, eat, drink and pet a dog.
// Then one small set after another, residents at real colony work talking as they go, mostly two in one exchange. Each
// set is a facility of the colony's own: a farm of grass and ripe wheat, a wood lot round two oaks, a sheep pasture, two
// fisheries on a pond bank, a Cookery kitchen with a dining table to fill, a workshop with a standing order of planks
// and a dining area set from a larder. A scene licenses its crew for the trade, puts the tools of it in their packs and lets
// them go; the colony's planner sends them to the work, and the camera rolls once they are at it, following them. What
// shows is the work's own: grass tilled, wheat reaped and sown, trees felled and saplings set, sheep shorn, fish caught,
// dishes cooked and set on the table, planks made, a meal eaten, oranges picked overhead and blueberries low, the one
// gathering motion turned up and down. Last a husk hunts a resident across a field and the
// colony's fear sends her running. Every line is the model's, and every resident wears the Wine Fox model.

type Talk = { first: string; second: string; trigger?: { key: string; amount: number }; interaction?: string };
/** How a work scene is framed: from the north (-1) or the south (1), `dist` blocks off at the least, the eye `height`
 * up, looking `lookY` up. */
type Look = { side: 1 | -1; dist: number; height: number; lookY: number; fov: number };
type Work = {
  name: string; subject: string; crew: Role[]; trades: string[]; talks: Array<[Role, Role]>;
  /** The work the colony is seen at once the scene's crew is on it, and how many of the crew must be at it. */
  doings: string[]; need: number; look: Look;
  /** An optional check that the expected work, not another job with the same Doing, is in progress. */
  ready?: (hand: Hand) => boolean;
  /** The scene's preconditions beyond the crew's trade, tools and post: an order, a dining area, hunger. */
  arm?: () => Promise<unknown>;
  /** Optional off-camera completion of the real work before its crew is parked. */
  finish?: () => Promise<{ ready: boolean; state: unknown }>;
  /** Whether the talkers stand where the camera can see them, when walls may hide them. */
  visible?: (talkers: Hand[]) => boolean;
  /** A fixed shot held for the whole scene, for a place whose work moves about inside one frame. */
  still?: Pose;
  /** The crew is already at work from the scene before. */
  continues?: boolean;
  /** The crew goes on to the next scene. */
  keeps?: boolean;
};

const X = { campfire: 0, kitchen: 48, workshop: 96, farm: 240, field: 300, woods: 360, pasture: 408, pond: 456, hall: 552,
  orchard: 600 };
const O = "kaleidoscope_orchard:";
// The residents, in the order they are cast, with the scene each belongs to: every one of them a Wine Fox.
const SCENE_OF = {
  warm: "setup", eat: "setup", drink: "setup", pet: "setup", rest: "setup", snack: "setup", hoe: "farm", reap: "farm",
  fellA: "woods", fellB: "woods", shearA: "pasture", shearB: "pasture", fishA: "pond", fishB: "pond", chop: "kitchen",
  cook: "kitchen", prep: "serving", serve: "serving", craft: "crafting", dineA: "hall", dineB: "hall", pickUp: "orchard",
  pickDown: "orchard", flee: "fleeing", guard: "fleeing",
} as const;
type Role = keyof typeof SCENE_OF;
const ROLES = Object.keys(SCENE_OF) as Role[];
const SETUP = ROLES.filter(role => SCENE_OF[role] === "setup");
const FLOWERS = ["minecraft:poppy", "minecraft:dandelion", "minecraft:cornflower", "minecraft:oxeye_daisy",
  "minecraft:azure_bluet", "minecraft:short_grass", "minecraft:short_grass", "minecraft:short_grass"];
const LINE_MS = 5000;
// The Cookery kitchen's menu and pantry, as the kitchen promo works them: pork on the pots and chopping board, bone soup
// in the stockpot, wheat ground for bun dough and the buns steamed.
const MENU = [K + "dongpo_pork", K + "pork_bone_soup", K + "baozi"];
const PANTRY = ["minecraft:porkchop", "minecraft:chicken", K + "green_chili", "minecraft:bowl",
  "minecraft:wheat", "minecraft:water_bucket", "minecraft:bone",
  // Supply a different wood for kitchen recipes; the workshop must actually make its ordered oak planks.
  "minecraft:spruce_planks", "minecraft:bamboo", "minecraft:iron_ingot", "minecraft:brick", K + "oil", K + "stockpot_lid"];
const MILL_PARTS = [[-1, -1, "left_up"], [0, -1, "up"], [1, -1, "right_up"], [-1, 0, "left_center"], [0, 0, "center"],
  [1, 0, "right_center"], [-1, 1, "left_down"], [0, 1, "down"], [1, 1, "right_down"]] as const;
// How long a scene's crew is given to get to its work, at twice the speed, before the scene is given up as stuck.
const PREROLL_MS = Number(process.env.FOLKWAYS_TALK_PREROLL_MS ?? 150_000);

/** The resident ids a talk request names, read from the prompt's JSON. */
function residentsAsked(request: any): string[] {
  for (const message of [...(request?.messages ?? [])].reverse()) {
    if (message.role !== "user" || typeof message.content !== "string") continue;
    try {
      return (JSON.parse(message.content).residents ?? []).map((one: any) => String(one.id));
    } catch { /* not the talk prompt */ }
  }
  return [];
}

/** The placeholder speakers a recorded turn's lines name. */
function speakersOf(content: string | undefined): string[] {
  try {
    return (JSON.parse(content ?? "").lines ?? []).map((line: any) => String(line.speaker).replace(/^\{\{|\}\}$/g, ""));
  } catch {
    return [];
  }
}

test("talk: residents say what the model writes, at work and at leisure", async ({}, testInfo) => {
  test.setTimeout(75 * 60_000);
  const run = take("talk");
  let stage: Stage | undefined;
  try {
    stage = await openStage("talk");
    const s = stage;
    const { server, client, at, set, fill } = s;
    const y = s.o.y;
    await heard(client);
    run.note("provider", { mode: s.provider.mode });

    // Keep all sets and the staging area ticking however far the camera is.
    for (const x of [...Object.values(X), -12, 12]) {
      await tryCommand(server, `forceload add ${at(x - 32, -48).x} ${at(x - 32, -48).z} ${at(x + 16, 16).x} ${at(x + 16, 16).z}`);
    }
    await tick.sprint(server, 40);

    // --- the sets --------------------------------------------------------------------------------------------------
    const scatter = async (x1: number, z1: number, x2: number, z2: number, keep: Array<[number, number]>, seed: number) => {
      let n = seed;
      for (let x = x1; x <= x2; x++) for (let z = z1; z <= z2; z++) {
        n = (n * 1103515245 + 12345) & 0x7fffffff;
        if (keep.some(([kx, kz]) => Math.abs(kx - x) <= 1 && Math.abs(kz - z) <= 1)) continue;
        const r = n >> 16;
        if (r % 100 < 30) await set(at(x, z), FLOWERS[(r >> 7) % FLOWERS.length]);
      }
    };
    const tree = async (x: number, z: number, h = 5) => {
      await fill(at(x - 2, z - 2, h - 2), at(x + 2, z + 2, h - 1), "minecraft:oak_leaves[persistent=true]");
      await fill(at(x - 1, z - 1, h), at(x + 1, z + 1, h), "minecraft:oak_leaves[persistent=true]");
      await fill(at(x, z, 0), at(x, z, h - 1), "minecraft:oak_log");
    };
    /** A point on a set, in blocks from the stage origin, at ground level: 2.5 is the middle of block 2. */
    const pt = (x: number, z: number, up = 0): Vec => ({ x: s.o.x + x, y: y + up, z: s.o.z + z });
    /** The yaw that faces from one point toward another. */
    const toward = (from: Vec, to: Vec) => Math.atan2(-(to.x - from.x), to.z - from.z) * 180 / Math.PI;
    /** A shot from the north (every set faces it) `dist` blocks off, the eye `height` up, looking `lookY` up over (cx, cz). */
    const view = (cx: number, cz: number, dist: number, height: number, lookY: number, fov = 62): Pose => ({
      eye: pt(cx, cz - dist, height), target: pt(cx, cz, lookY), fov,
    });
    const clearItems = (x: number, z: number, r: number) =>
      tryCommand(server, `kill @e[type=item,x=${s.o.x + x},y=${y},z=${s.o.z + z},distance=..${r}]`);
    // Stores and stations the colony takes in as its members when it is founded.
    const held: Vec[] = [];

    // Campfire: six residents round a fire, a bench and a stump behind, barrels to either side, trees behind.
    const C = X.campfire;
    const fireAt = at(C, 2);
    const eatCake = at(C + 5, 3, 1), snackCake = at(C + 2, 5, 1);
    const empties = [at(C - 4, 1, 1), at(C - 4, 0, 1)];
    await set(fireAt, "minecraft:campfire[lit=true]");
    await fill(at(C - 2, 6), at(C + 2, 6), "minecraft:stripped_spruce_log[axis=x]");
    await set(at(C + 5, 3), "minecraft:barrel[facing=up]");
    await set(at(C + 2, 5), "minecraft:oak_log");
    await set(at(C - 4, 1), "minecraft:barrel[facing=up]");
    await set(at(C - 4, 0), "minecraft:barrel[facing=up]");
    await set(at(C + 6, 5), "minecraft:spruce_fence");
    await set(at(C + 6, 5, 1), "minecraft:lantern");
    await set(at(C - 5, 5), "minecraft:hay_block");
    await scatter(C - 7, -3, C + 7, 7, [[C, 2], [C + 3, 1], [C + 4, 3], [C - 2, 1], [C - 3, 3], [C - 4, 4], [C, 5], [C + 1, 5],
      [C + 5, 3], [C - 4, 1], [C - 4, 0], [C + 2, 5]], 11);
    for (const [x, z] of [[C - 6, 10], [C + 1, 11], [C + 7, 9]]) await tree(x, z);
    const resetCampfire = async () => {
      await set(fireAt, "minecraft:air");
      await set(fireAt, "minecraft:campfire[lit=true]");
      await set(eatCake, "minecraft:cake");
      await set(snackCake, "minecraft:cake");
      await clearItems(C, 2, 10);
    };

    // Kitchen: the open kitchen of the Cookery kitchen promo, worked from its south side: a millstone, a steamer, a
    // stockpot, two pots and a chopping board along a brick wall, the pantry and the bench at its end, and a dining table
    // beside it that the kitchen fills.
    const Kx = X.kitchen;
    const ka = (x: number, z: number, up = 0) => at(Kx + x, z, up);
    await fill(ka(-13, -6, -1), ka(4, 0, -1), "minecraft:polished_andesite");
    await fill(ka(5, -6, -1), ka(10, 0, -1), "minecraft:spruce_planks");
    await fill(ka(-13, -6, 0), ka(4, -6, 3), "minecraft:bricks");
    await fill(ka(-7, -5, 0), ka(3, -5, 0), "minecraft:bricks");
    for (const x of [-7, -5, -3, -1, 1, 3]) await set(ka(x, -5, 1), "minecraft:smooth_stone_slab[type=bottom]");
    const stations = { steamer: ka(-6, -5, 1), stockpot: ka(-4, -5, 1), pot: ka(-2, -5, 1), potSecond: ka(0, -5, 1),
      board: ka(2, -5, 1), mill: ka(-10, -2) };
    for (const key of ["steamer", "stockpot", "pot", "potSecond"] as const) {
      await set({ ...stations[key], y: stations[key].y - 1 }, K + "stove[facing=south,lit=true]");
    }
    // Stockpot and steamer are worked from the side clockwise of their facing: east puts it on the south aisle.
    await set(stations.steamer, K + "steamer[facing=east]");
    await set(stations.stockpot, K + "stockpot[facing=east]");
    for (const key of ["pot", "potSecond"] as const) await set(stations[key], K + "pot[facing=south]");
    await set({ ...stations.board, y: stations.board.y - 1 }, "minecraft:stripped_spruce_log[axis=x]");
    await set(stations.board, K + "chopping_board[facing=south]");
    for (const [dx, dz, part] of MILL_PARTS) {
      await set({ ...stations.mill, x: stations.mill.x + dx, z: stations.mill.z + dz }, K + `millstone[part=${part},facing=north]`);
    }
    for (const x of [-13, -9, -5, -1, 3]) await set(ka(x, -6, 4), "minecraft:lantern");
    const pantry = ka(-7, -4), utensils = ka(-7, -3), workbench = ka(-7, -2);
    await set(pantry, `${SUPPLY_BOX}{all:0b,whitelist:${JSON.stringify(PANTRY.map(id => "i" + id))}}`);
    await set(utensils, `minecraft:chest[facing=east]{Items:[${[
      ...[0, 1, 2, 3].map(slot => `{Slot:${slot}b,id:"${K}kitchen_shovel",count:1}`),
      ...[4, 5].map(slot => `{Slot:${slot}b,id:"${K}iron_kitchen_knife",count:1}`)].join(",")}]}`);
    await set(workbench, "minecraft:crafting_table");
    await tableGroup(s as any, Kx + 7, -4, Kx + 8, -2);
    held.push(...Object.values(stations), pantry, utensils, workbench);

    // Workshop: a crafting table before a log wall hung with tools of the trade, a barrel of logs beside it and the
    // chest the planks are ordered into.
    const W = X.workshop;
    await fill(at(W - 4, -3, -1), at(W + 4, 1, -1), "minecraft:stone_bricks");
    await fill(at(W - 4, 2, 0), at(W + 4, 2, 1), "minecraft:stripped_spruce_log[axis=x]");
    await fill(at(W - 4, 2, 2), at(W + 4, 2, 2), "minecraft:spruce_slab[type=bottom]");
    for (const x of [W - 4, W + 4]) await set(at(x, 2, 2), "minecraft:lantern");
    for (const [x, z] of [[W - 5, 8], [W + 2, 9], [W + 8, 7]]) await tree(x, z);
    await set(at(W - 3, 1), "minecraft:smithing_table");
    await set(at(W - 2, 1), "minecraft:anvil[facing=east]");
    const logs = at(W + 2, 1), planks = at(W - 3, -1);
    await set(logs, `minecraft:barrel[facing=up]{Items:[${[0, 1, 2].map(slot => `{Slot:${slot}b,id:"minecraft:oak_log",count:64}`).join(",")}]}`);
    await set(at(W + 2, 1, 1), "minecraft:lantern");
    await set(at(W + 3, 1), "minecraft:grindstone[face=floor,facing=north]");
    const bench = at(W, -1);
    await set(bench, "minecraft:crafting_table");
    await set(at(W + 1, -1), "minecraft:oak_log");
    await set(planks, "minecraft:chest[facing=south]");
    await scatter(W - 7, -4, W + 7, -2, [[W, 0]], 23);
    held.push(bench, logs, planks);

    // Farm: one plot of grass to till and sow and of ripe wheat to reap, young wheat beyond it, a fence behind.
    const Fm = X.farm;
    await fill(at(Fm - 10, -7, -1), at(Fm + 10, -1, -1), "minecraft:grass_block");
    await fill(at(Fm - 10, -7), at(Fm + 10, -1, 2), "minecraft:air");
    await fill(at(Fm - 10, -5, -1), at(Fm - 8, -1, -1), "minecraft:farmland[moisture=7]");
    await fill(at(Fm - 10, -5), at(Fm - 8, -1), "minecraft:wheat[age=3]");
    await fill(at(Fm, -5, -1), at(Fm + 5, -1, -1), "minecraft:farmland[moisture=7]");
    await fill(at(Fm, -5), at(Fm + 5, -1), "minecraft:wheat[age=7]");
    const farmPlot: [Vec, Vec] = [at(Fm - 5, -5, -1), at(Fm + 5, -1, -1)];
    await fill(at(Fm - 11, 3), at(Fm + 11, 3), "minecraft:oak_fence");
    await set(at(Fm - 5, 2), "minecraft:composter");
    await set(at(Fm + 8, 2), "minecraft:hay_block");
    await set(at(Fm + 9, 2), "minecraft:hay_block");
    for (const [x, z] of [[Fm - 6, 9], [Fm + 3, 10], [Fm + 11, 8]]) await tree(x, z);

    // Woods: a wood lot of oak saplings round two grown oaks, a stand of trees behind it.
    const Wd = X.woods;
    const trunks = [[Wd - 8, 10], [Wd + 7, 11], [Wd - 3, 10], [Wd + 3, 9], [Wd - 10, 4], [Wd + 10, 3]] as Array<[number, number]>;
    await scatter(Wd - 10, 7, Wd + 10, 9, trunks, 61);
    for (const [x, z] of trunks) await tree(x, z, 6);
    await fill(at(Wd - 9, -3), at(Wd - 8, -3), "minecraft:oak_log[axis=x]");
    // Enough grown oaks that the felling goes on through the scene: a crown comes down in a few seconds.
    const oaks = [at(Wd - 4, 1), at(Wd + 4, 1), at(Wd, 4), at(Wd - 1, -1), at(Wd + 6, 4)];
    for (const oak of oaks) await tryCommand(server, `place feature minecraft:fancy_oak ${oak.x} ${oak.y} ${oak.z}`);
    const woodlot: [Vec, Vec] = [at(Wd - 6, -2, -1), at(Wd + 7, 5, -1)];
    // A barrel at the lot's edge takes the logs, so the fellers stay among the trees rather than carrying them off.
    const logPile = at(Wd + 9, 0);
    await set(logPile, "minecraft:barrel[facing=up]");
    held.push(logPile);

    // Pasture: a fenced pen with a gate, eight sheep in wool.
    const P = X.pasture;
    for (const [a, b] of [[at(P - 6, -6), at(P + 6, -6)], [at(P - 6, 5), at(P + 6, 5)], [at(P - 6, -6), at(P - 6, 5)],
      [at(P + 6, -6), at(P + 6, 5)]] as Array<[Vec, Vec]>) await fill(a, b, "minecraft:oak_fence");
    await set(at(P + 6, 0), "minecraft:oak_fence_gate[facing=east]");
    await scatter(P - 5, -5, P + 5, 4, [[P - 1, 0], [P + 1, 0]], 71);
    // Hay stands outside the pen: a sheep steps onto a bale against the fence and jumps it.
    await set(at(P + 8, 3), "minecraft:hay_block");
    await set(at(P + 8, 4), "minecraft:hay_block");
    for (const [x, z] of [[P - 8, 9], [P + 2, 10], [P + 9, 8]]) await tree(x, z);
    const flock = [[-3, -2, 0], [-1, -3, 0], [2, -2, 0], [4, -1, 6], [-4, 1, 0], [-2, 2, 12], [1, 2, 0], [3, 1, 0]];
    for (const [dx, dz, color] of flock) {
      await tryCommand(server, `summon minecraft:sheep ${s.o.x + P + dx + 0.5} ${y} ${s.o.z + dz + 0.5} `
        + `{Invulnerable:1b,PersistenceRequired:1b,Color:${color}b,Tags:["folkways_promo_prop"]}`);
    }
    const pen: [Vec, Vec] = [at(P - 5, -5, -1), at(P + 5, 4, -1)];

    // Pond: open water north of a grassy bank, reeds and lily pads, two fisheries marked on the bank.
    const Pd = X.pond;
    await fill(at(Pd - 12, -14, -3), at(Pd + 14, -1, -1), "minecraft:water");
    await fill(at(Pd - 12, -14, -4), at(Pd + 14, -1, -4), "minecraft:sand");
    for (const [x, z] of [[Pd - 5, -7], [Pd + 6, -9], [Pd + 7, -3], [Pd - 8, -11]]) await set(at(x, z), "minecraft:lily_pad");
    for (const x of [Pd - 7, Pd - 6, Pd + 7]) await set(at(x, 0), "minecraft:sugar_cane");
    await set(at(Pd + 6, 1), "minecraft:barrel[facing=up]");
    await scatter(Pd - 8, 2, Pd + 8, 5, [[Pd + 6, 1]], 79);
    for (const [x, z] of [[Pd - 6, 8], [Pd + 5, 9]]) await tree(x, z);
    const banks: Array<[Vec, Vec]> = [[at(Pd - 1, 0, -1), at(Pd, 0, -1)], [at(Pd + 3, 0, -1), at(Pd + 4, 0, -1)]];

    // Hall: a long Cookery table with two chairs on its south side, lanterns at its ends, the dishes for it in a chest.
    // (A cake needs a table with no storage of its own, and the only such tables are bottom slabs and fences, which
    // leave a cake standing half a block clear of the top or on a post.)
    const H = X.hall;
    await fill(at(H - 5, -3, -1), at(H + 5, 2, -1), "minecraft:spruce_planks");
    await fill(at(H - 5, 3, 0), at(H + 5, 3, 3), "minecraft:spruce_planks");
    for (let x = H - 1; x <= H + 1; x++) await set(at(x, -1), `${K}table_spruce`);
    for (const x of [H - 1, H + 1]) await set(at(x, 0), `${K}chair_spruce[facing=north]`);
    for (const x of [H - 3, H + 3]) {
      await set(at(x, -1), "minecraft:spruce_fence");
      await set(at(x, -1, 1), "minecraft:lantern");
    }
    const larder = at(H + 4, 1);
    await set(larder, `minecraft:chest[facing=west]{Items:[{Slot:0b,id:"${K}dongpo_pork",count:3},`
      + `{Slot:1b,id:"${K}pork_bone_soup",count:3}]}`);
    held.push(larder);
    const hall: [Vec, Vec] = [at(H - 2, -2, -1), at(H + 2, 1, 0)];

    // Orchard: three orange trees grown on their roots, ripe oranges hanging at the rim of each crown, and a row of
    // blueberry bushes heavy with fruit in front of them: the one picker reaches up into the crowns, the other stoops
    // to the bushes.
    const Or = X.orchard;
    const fruitTree = async (x: number, z: number) => {
      await set(at(x, z, -1), O + "fruit_tree_root");
      await fill(at(x, z, 0), at(x, z, 2), O + "fruit_tree_log");
      for (let dx = -1; dx <= 1; dx++) for (let dz = -1; dz <= 1; dz++) {
        if (!dx && !dz) continue;
        // Orchard's fruit leaves default to waterlogged: without the explicit dry state they flood the entire set.
        const distance = Math.abs(dx) + Math.abs(dz);
        await set(at(x + dx, z + dz, 2), `${O}orange_leaves[age=7,distance=${distance},persistent=false,waterlogged=false]`);
      }
      await set(at(x, z, 3), `${O}fruit_tree_leaves[distance=1,persistent=false,waterlogged=false]`);
      for (const [dx, dz] of [[1, 0], [-1, 0], [0, 1], [0, -1]]) {
        await set(at(x + dx, z + dz, 3), `${O}fruit_tree_leaves[distance=2,persistent=false,waterlogged=false]`);
      }
    };
    const orchardTrees = [[Or - 4, 2], [Or, 2], [Or + 4, 2]] as Array<[number, number]>;
    for (const [x, z] of orchardTrees) await fruitTree(x, z);
    // A passage through the row lets the picker reach either side without walking round the whole hedge.
    const bushes = [-6, -5, -4, -3, -2, -1, 2, 3, 4, 5, 6].map(dx => at(Or + dx, -3));
    for (const bush of bushes) await set(bush, `${O}blueberry_bush[age=3]`);
    await scatter(Or - 8, -6, Or + 8, 6, [...orchardTrees, ...bushes.map(b => [b.x - s.o.x, b.z - s.o.z] as [number, number])],
      89);
    for (const [x, z] of [[Or - 9, 9], [Or + 1, 10], [Or + 9, 8]]) await tree(x, z);
    const grove: [Vec, Vec] = [at(Or - 4, 2, -1), at(Or + 4, 2, -1)];
    const berryRow: [Vec, Vec] = [at(Or - 6, -3, -1), at(Or + 6, -3, -1)];
    // A barrel by the bushes takes the fruit, so the pickers stay in the orchard rather than carrying it off.
    const baskets = at(Or + 8, -1);
    await set(baskets, "minecraft:barrel[facing=up]");
    held.push(baskets);

    // Field: a patch of ripe wheat in open grass with a few trees, worked by one resident, and a guard's beat along
    // its near side; the husk comes in from the north-east. A barrel by the patch takes the sheaves, so the reaper
    // stays at the field rather than carrying them across the stage.
    const F = X.field;
    await scatter(F - 30, -10, F + 10, 12, [[F, 0], [F + 5, 0], [F, 3], [F - 2, 3], [F + 2, 3], [F - 5, 3]], 53);
    await fill(at(F - 3, 2, -1), at(F + 3, 4, -1), "minecraft:farmland[moisture=7]");
    await fill(at(F - 3, 2), at(F + 3, 4), "minecraft:wheat[age=7]");
    const patch: [Vec, Vec] = [at(F - 3, 2, -1), at(F + 3, 4, -1)];
    const sheaves = at(F - 5, 3);
    await set(sheaves, "minecraft:barrel[facing=up]");
    held.push(sheaves);
    const guardBeat = [at(F - 16, -8), at(F + 2, -8)];
    for (const [x, z] of [[F - 8, 9], [F - 20, 10], [F - 30, 8], [F + 4, 10]]) await tree(x, z);
    run.note("sets", X);

    // --- the cast ----------------------------------------------------------------------------------------------------
    const cast = await castColony(s, ROLES.map(() => WINE_FOX), at(-12, -40), held);
    const uuid = Object.fromEntries(ROLES.map((role, i) => [role, cast.residents[i]])) as Record<Role, string>;
    const roleOf = Object.fromEntries(ROLES.map(role => [uuid[role], role])) as Record<string, Role>;
    // Every resident id is written into a recording as its role, and a replayed request is answered with the turn
    // recorded for the same residents, whatever order the concurrent requests come in.
    for (const role of ROLES) s.provider.values[role] = uuid[role];
    // Talk asks for at most 300 tokens, and DeepSeek's reasoning spends most of them before the lines: most answers are
    // cut short and dropped. The take lets the live model finish; the lines it writes are its own.
    s.provider.rewrite = request => {
      const key = "max_completion_tokens" in request ? "max_completion_tokens" : "max_tokens";
      return { ...request, [key]: Math.max(request[key] ?? 0, 1500) };
    };
    const used = new Set<number>();
    s.provider.pick = (request, turns) => {
      const want = new Set(residentsAsked(request).map(id => roleOf[id]).filter(Boolean));
      const fits = (i: number, exact: boolean) => {
        const speakers = new Set(speakersOf(turns[i].turn.content));
        return !used.has(i) && speakers.size > 0 && [...speakers].every(one => want.has(one as Role))
          && (!exact || speakers.size === want.size);
      };
      const index = [true, false].map(exact => turns.findIndex((_, i) => fits(i, exact))).find(i => i >= 0);
      if (index !== undefined) used.add(index);
      return index;
    };

    const pin = (role: Role, p: Vec, yaw: number, extra: Partial<Pin> = {}): Pin =>
      ({ uuid: uuid[role], look: WINE_FOX, ...p, yaw, ...extra });
    const beat = (kind: Beat["kind"], every: number, offset: number, more: Partial<Beat> = {}): Beat =>
      ({ kind, every, offset, ...more });
    const spots: Record<Role, Vec> = {
      warm: pt(C + 3.0, 1.2), eat: pt(C + 4.1, 3.0), drink: pt(C - 1.9, 1.2), pet: pt(C - 2.9, 3.0),
      rest: pt(C - 0.5, 4.5), snack: pt(C + 1.6, 4.6),
      hoe: pt(Fm - 2.5, 0.5), reap: pt(Fm + 2.5, 0.5), fellA: pt(Wd - 3.5, -0.5), fellB: pt(Wd + 4.5, -0.5),
      shearA: pt(P - 1.5, 0.5), shearB: pt(P + 1.5, 0.5), fishA: pt(Pd - 0.5, 1.5), fishB: pt(Pd + 3.5, 1.5),
      chop: pt(Kx - 5.5, -1.5), cook: pt(Kx - 2.5, -1.5), prep: pt(Kx + 0.5, -1.5), serve: pt(Kx + 3.5, -1.5),
      craft: pt(W + 0.5, 0.5), dineA: pt(H - 0.5, 1.5), dineB: pt(H + 1.5, 1.5), pickUp: pt(Or + 0.5, 0.5),
      pickDown: pt(Or + 0.5, -1.5), flee: pt(F + 0.5, 0.5), guard: pt(F - 7.5, -7.5),
    };
    const facing = (role: Role, other: Role) => toward(spots[role], spots[other]);
    // The opening's six are held round the fire at their leisure, as the opening always was.
    const pins: Pin[] = [
      pin("warm", spots.warm, facing("warm", "eat") - 40, { doing: "folkways_vanilla:relaxing", leisure: "relaxing", leisureIndex: 0,
        beats: [beat("roast", 50, 10, { cells: [fireAt], items: ["minecraft:beef", "minecraft:porkchop", "minecraft:mutton",
          "minecraft:cod"], strikes: 160 })] }),
      pin("eat", spots.eat, facing("eat", "warm") + 30, { doing: "folkways_vanilla:dining_eating", leisure: "dining",
        beats: [beat("bite", 64, 20, { cells: [eatCake] })] }),
      pin("drink", spots.drink, facing("drink", "pet") + 40, { doing: "folkways_vanilla:dining_drinking", leisure: "drinking",
        held: "minecraft:honey_bottle", beats: [beat("drink", 72, 30, { cells: empties })] }),
      pin("pet", spots.pet, toward(spots.pet, pt(C - 3.9, 3.6)), { doing: "folkways_vanilla:petting", leisure: "petting",
        animal: { type: "minecraft:wolf", at: pt(C - 4.0, 3.7), sitting: true } }),
      pin("rest", spots.rest, facing("rest", "snack") + 50, { doing: "folkways_vanilla:relaxing", leisure: "relaxing", leisureIndex: 1 }),
      pin("snack", spots.snack, facing("snack", "rest") - 40, { doing: "folkways_vanilla:dining_eating", leisure: "dining",
        beats: [beat("bite", 64, 45, { cells: [snackCake] })] }),
    ];
    run.note("cast", await pinResidents(server, pins));
    // Everyone else waits, still, at the post of the scene they work in, until it comes.
    const workers = ROLES.filter(role => !SETUP.includes(role));
    run.note("posted", await dressCrew(server, workers.map(role => ({ uuid: uuid[role], look: WINE_FOX, at: spots[role],
      yaw: 0 }))));
    const everyone = ROLES.map(role => uuid[role]);
    const crewOf = (roles: Role[]) => roles.map(role => uuid[role]);

    // The facilities, drawn as a player draws them, each worked only by its own scene's crew.
    const zones = {
      farm: await drawZone(server, cast.colony, "folkways_vanilla:farm", ...farmPlot,
        [{ key: "crop", choice: "minecraft:wheat" }], crewOf(["hoe", "reap"])),
      woodlot: await drawZone(server, cast.colony, "folkways_vanilla:farm", ...woodlot,
        [{ key: "crop", choice: "minecraft:oak_sapling" }], crewOf(["fellA", "fellB"])),
      pasture: await drawZone(server, cast.colony, "folkways_vanilla:pasture", ...pen,
        [{ key: "animal", choice: "minecraft:sheep" }, { key: "target", count: flock.length }, { key: "shear", flag: true }],
        crewOf(["shearA", "shearB"])),
      fisheries: await Promise.all(banks.map(bank => drawZone(server, cast.colony, "folkways_vanilla:fish", ...bank, [],
        crewOf(["fishA", "fishB"])))),
      // The orange trees chosen to pick rather than fell, and the bushes beside them.
      grove: await drawZone(server, cast.colony, "folkways_vanilla:farm", ...grove,
        [{ key: "crop", choice: O + "orange_sapling/fruit" }], crewOf(["pickUp"])),
      berries: await drawZone(server, cast.colony, "folkways_vanilla:farm", ...berryRow,
        [{ key: "crop", choice: O + "blueberry_bush" }], crewOf(["pickDown"])),
    };
    run.note("zones", zones);
    // A dining area's meal lasts ten seconds, so a seated diner takes its bites in the shot.
    run.note("meals", await stageDining(server, cast.colony, [], 200));

    // --- helpers -------------------------------------------------------------------------------------------------
    const back = (pose: Pose, by: number): Pose => {
      const dx = pose.eye.x - pose.target.x, dz = pose.eye.z - pose.target.z, d = Math.hypot(dx, dz);
      return { ...pose, eye: { ...pose.eye, x: pose.eye.x + dx / d * by, z: pose.eye.z + dz / d * by } };
    };
    /**
     * Starts every talk at once and waits until each has the model's lines in its bubble, asking again for one that talk
     * gave up on. The pinned leisure of `pinned` starts with the first lines; `marks` holds when each talk was asked for
     * and spoke, and when the last line of the last talk is done.
     */
    const converse = async (scene: string, talks: Talk[], pinned: string[], marks: Record<string, number>, t0: number,
      inView: () => Promise<boolean> = async () => true) => {
      const facts: Record<string, { x: number; z: number; place: string; topics: StageTopic[] }> = {
        setup: { x: X.campfire, z: 0, place: "营火旁", topics: [
          { kind: "monster_seen", content: "minecraft:zombie", count: 2, age: 15000, entity: true },
          { kind: "monster_slain", content: "minecraft:zombie", count: 1, age: 14000, entity: true }] },
        farm: { x: X.farm, z: -3, place: "麦田", topics: [
          { kind: "harvest", content: "minecraft:wheat", count: 24, age: 2500 },
          { kind: "planted", content: "minecraft:wheat_seeds", count: 12, age: 4800 }] },
        woods: { x: X.woods, z: -3, place: "橡树林", topics: [
          { kind: "felled", content: "minecraft:oak_log", count: 18, age: 2000 },
          { kind: "planted", content: "minecraft:oak_sapling", count: 3, age: 2500 }] },
        pasture: { x: X.pasture, z: -3, place: "羊圈", topics: [
          { kind: "sheared", content: "minecraft:white_wool", count: 16, age: 25000 },
          { kind: "fed", content: "minecraft:sheep", count: 6, age: 28000, entity: true }] },
        pond: { x: X.pond, z: -2, place: "鱼塘", topics: [
          { kind: "catch", content: "minecraft:cod", count: 8, age: 3300 },
          { kind: "catch", content: "minecraft:salmon", count: 3, age: 4000 }] },
        kitchen: { x: X.kitchen - 4, z: -2, place: "厨房", topics: [
          { kind: "cooked", content: K + "dongpo_pork", count: 4, age: 1200 },
          { kind: "cooked", content: K + "pork_bone_soup", count: 3, age: 2200 }] },
        serving: { x: X.kitchen - 4, z: -2, place: "厨房", topics: [
          { kind: "served", content: K + "dongpo_pork", count: 4, age: 100 },
          { kind: "cooked", content: K + "pork_bone_soup", count: 3, age: 1000 }] },
        crafting: { x: X.workshop, z: 0, place: "工坊", topics: [
          { kind: "crafted", content: "minecraft:oak_planks", count: 32, age: 1200 },
          { kind: "delivered", content: "minecraft:oak_log", count: 8, age: 3000 }] },
        hall: { x: X.hall, z: -1, place: "餐厅", topics: [
          { kind: "served", content: K + "dongpo_pork", count: 3, age: 120 },
          { kind: "served", content: K + "pork_bone_soup", count: 3, age: 250 }] },
        orchard: { x: X.orchard, z: -3, place: "果园", topics: [
          { kind: "harvest", content: O + "orange", count: 16, age: 25000 },
          { kind: "harvest", content: O + "blueberry", count: 10, age: 26000 }] },
        fleeing: { x: X.field, z: 0, place: "田边", topics: [
          { kind: "monster_seen", content: "minecraft:husk", count: 1, age: 300, entity: true },
          { kind: "monster_attack", content: "minecraft:husk", count: 1, age: 100, entity: true }] },
      };
      const fact = facts[scene];
      if (fact) await recordStageTopics(server, cast.colony, s.at(fact.x, fact.z), fact.place, fact.topics,
        [...new Set(talks.flatMap(talk => [talk.first, talk.second]))]);
      // The client must hold the speakers before talk reaches them: a packet for an entity it has not loaded is dropped.
      for (const one of new Set(talks.flatMap(talk => [talk.first, talk.second]))) {
        const waitFrom = Date.now();
        while (Date.now() - waitFrom < 20_000 && !(await seen(client, [one])).length) await sleepMs(200);
      }
      const known = new Set<string>();
      const state = talks.map(() => ({ attempt: 0, sentAt: 0, noticed: false, row: undefined as Exchange | undefined }));
      const ask = async (i: number) => {
        const talk = talks[i], one = state[i];
        one.attempt++;
        if (one.attempt > 12) throw new Error(`No model line arrived in ${scene} for ${roleOf[talk.first]}`);
        for (const row of await exchanges(client)) {
          if (row.first === talk.first && row.second === talk.second) known.add(row.session);
        }
        // Talk is only asked of residents the camera sees: one gone round behind a wall is waited for.
        for (const from = Date.now(); Date.now() - from < 30_000 && !(await inView());) await sleepMs(250);
        one.sentAt = Date.now();
        one.noticed = false;
        const sent = await startTalk(server, cast.colony, talk.first, talk.second, talk.trigger, talk.interaction ?? "");
        marks[`asked-${roleOf[talk.first]}-${one.attempt}`] = (Date.now() - t0) / 1000;
        if (one.attempt > 1) run.note(`retry-${scene}-${roleOf[talk.first]}-${one.attempt}`, { sent, heard: (await heard(client)).slice(-3) });
      };
      for (let i = 0; i < talks.length; i++) await ask(i);
      let started = false;
      while (state.some(one => !one.row)) {
        await ground(client);
        const rows = await exchanges(client);
        for (let i = 0; i < talks.length; i++) {
          const talk = talks[i], one = state[i];
          if (one.row) continue;
          const row = rows.filter(r => r.first === talk.first && r.second === talk.second && !known.has(r.session)).at(-1);
          const vanished = !row && one.noticed;
          if (row) one.noticed = true;
          if (row?.lines?.length) {
            one.row = row;
            const now = (Date.now() - t0) / 1000;
            marks[`spoke-${roleOf[talk.first]}`] = now;
            marks.spoke ??= now;
            marks.end = Math.max(marks.end ?? 0, now + row.lines.length * LINE_MS / 1000);
            if (!started && pinned.length) {
              started = true;
              run.note(`work-${scene}`, await startWork(server, pinned, everyone));
            }
            continue;
          }
          // Talk drops an exchange whose answer it could not use (a reply cut short, say): ask again at once.
          const waited = Date.now() - one.sentAt;
          const failed = vanished || (row && (row.discarded || (row.attempted && !row.pending && !row.lines)));
          if (failed || (!one.noticed && waited > 4_000) || waited > 40_000) await ask(i);
        }
        await sleepMs(120);
      }
      return state.map(one => one.row!);
    };
    /** Waits until the last line of the scene's talk has been up its full time, and a moment more. */
    const untilDone = async (marks: Record<string, number>, t0: number, after = 1200) => {
      const left = t0 + marks.end * 1000 + after - Date.now();
      if (left > 0) await sleepMs(left);
      marks.done = (Date.now() - t0) / 1000;
    };
    const linesOf = (rows: Exchange[]) => rows.map(row => ({ first: roleOf[row.first], second: roleOf[row.second],
      lines: row.lines?.map(line => ({ speaker: roleOf[line.speaker] ?? line.speaker, text: line.text })) }));
    /** The shot of the residents given, wherever the colony has them: over their middle from the look's side, backed off
     * as far as they are spread. */
    const shotOf = (points: Array<{ x: number; z: number }>, look: Look): Pose => {
      const cx = points.reduce((sum, p) => sum + p.x, 0) / points.length;
      const cz = points.reduce((sum, p) => sum + p.z, 0) / points.length;
      const spread = Math.max(0, ...points.flatMap(a => points.map(b => Math.hypot(a.x - b.x, a.z - b.z))));
      // Wider for a crew spread out, but never so far back that the work is lost in the field.
      const wide = Math.min(6, Math.max(0, spread - 2));
      const dist = look.dist + wide * 0.6;
      return { eye: { x: cx, y: y + look.height + wide * 0.12, z: cz + look.side * dist },
        target: { x: cx, y: y + look.lookY, z: cz }, fov: look.fov };
    };
    const brief = (rows: Hand[]) => rows.map(one => ({ role: roleOf[one.uuid], doing: one.doing, toward: one.toward, frozen: one.frozen, players: one.players,
      at: [+one.x.toFixed(1), +one.y.toFixed(1), +one.z.toFixed(1)], held: one.held, pack: one.pack }));

    const only = (process.env.FOLKWAYS_TALK_SCENES ?? "").split(",").filter(Boolean);
    const wanted = (name: string) => !only.length || only.some(one => name.includes(one));

    // --- act one: the profile, then the talk round the campfire -------------------------------------------------
    const fire = view(C + 0.5, 2.6, 6.4, 2.9, 1.4, 70);
    if (wanted("setup")) {
      await resetCampfire();
      await frame(s, back(fire, 1.2));
      await ground(client);
      await sleepMs(1500);
      const marks: Record<string, number> = {};
      let rows: Exchange[] = [];
      await promoClip(run, client, server, "01-setup", {
        subject: "The Resident Talk settings: an LLM profile added for DeepSeek, its key typed masked and saved, chosen for "
          + "resident talk; closed, six residents round a campfire hold three conversations at once in lines the model "
          + "writes, while meat roasts on the fire, cakes are eaten down and empty bottles gather on a barrel",
        worldState: { sets: X }, seconds: 1,
        during: async () => {
          const t0 = Date.now();
          const mark = (key: string) => { marks[key] = (Date.now() - t0) / 1000; };
          await drift(s, back(fire, 1.2), fire, 60_000);
          await sleepMs(1800);
          await openTalkSettings(client);
          mark("open");
          await sleepMs(1400);
          await press(client, { label: "管理 AI 配置" });
          await screen.waitFor(client, "TalkProfilesScreen", { timeoutMs: 10_000 });
          mark("profiles");
          await sleepMs(1200);
          await press(client, { label: "添加" });
          await screen.waitForWidget(client, { label: "保存" }, { timeoutMs: 10_000 });
          mark("added");
          await sleepMs(900);
          await typeInto(client, { label: "名称" }, "居民聊天", 1);
          mark("named");
          // A made-up key: the field shows only stars, and the loopback answers with the real key it alone holds.
          await typeInto(client, { label: "API 密钥" }, `sk-${randomBytes(16).toString("hex")}`, 3);
          mark("keyed");
          await sleepMs(500);
          await press(client, { label: "保存" });
          mark("saved");
          await sleepMs(1300);
          await press(client, { label: "完成" });
          await screen.waitFor(client, "TalkSettingsScreen", { timeoutMs: 10_000 });
          await sleepMs(1500);
          const widgets = await screen.widgets(client);
          run.note("settings-widgets", widgets);
          await chooseProfile(widgets);
          mark("chosen");
          await sleepMs(1400);
          await press(client, { label: "完成" });
          mark("closed");
          run.note("route", await routeToLoopback(client, s.provider));
          await sleepMs(1500);
          rows = await converse("setup", [
            { first: uuid.warm, second: uuid.eat, interaction: "chitchat" },
            { first: uuid.drink, second: uuid.pet, interaction: "chitchat" },
            { first: uuid.rest, second: uuid.snack, interaction: "chitchat" },
          ], [uuid.warm, uuid.eat, uuid.drink, uuid.snack], marks, t0);
          await untilDone(marks, t0);
        },
      });
      run.note("marks-01-setup", marks);
      run.note("lines-01-setup", linesOf(rows));
    } else {
      // A take without the opening makes its profile off camera.
      await openTalkSettings(client);
      await press(client, { label: "管理 AI 配置" }, 50);
      await screen.waitFor(client, "TalkProfilesScreen", { timeoutMs: 10_000 });
      await press(client, { label: "添加" }, 50);
      await screen.waitForWidget(client, { label: "保存" }, { timeoutMs: 10_000 });
      await typeInto(client, { label: "名称" }, "居民聊天", 8);
      await typeInto(client, { label: "API 密钥" }, "sk-promo", 8);
      await press(client, { label: "保存" }, 50);
      await sleepMs(500);
      await press(client, { label: "完成" }, 50);
      await screen.waitFor(client, "TalkSettingsScreen", { timeoutMs: 10_000 });
      await chooseProfile(await screen.widgets(client));
      await press(client, { label: "完成" }, 50);
      run.note("route", await routeToLoopback(client, s.provider));
    }

    // --- the work scenes: each crew licensed, kitted and let go, filmed once the colony has it at the work -------------
    const north = (dist: number, height: number, lookY: number, fov: number): Look => ({ side: -1, dist, height, lookY, fov });
    const KITCHEN_WORK = ["preparing_food", "chopping_food", "cooking_food", "serving_food", "crafting", "setting_table"];
    const packs: Partial<Record<Role, Array<[string, number]>>> = {
      hoe: [["minecraft:wooden_hoe", 1], ["minecraft:wheat_seeds", 32]],
      reap: [["minecraft:wooden_hoe", 1], ["minecraft:wheat_seeds", 32]],
      fellA: [["minecraft:iron_axe", 1], ["minecraft:oak_sapling", 8]],
      fellB: [["minecraft:iron_axe", 1], ["minecraft:oak_sapling", 8]],
      // The pen is at its number: the herders may breed it one lamb over, and bring the wheat for it with them.
      shearA: [["minecraft:shears", 1], ["minecraft:wheat", 2]],
      shearB: [["minecraft:shears", 1], ["minecraft:wheat", 2]],
      fishA: [["minecraft:fishing_rod", 1]],
      fishB: [["minecraft:fishing_rod", 1]],
    };
    const cooks: Role[] = ["chop", "cook", "prep", "serve"];
    let kitchenZone: string | undefined;
    // The kitchen is filmed from its open south side: a cook gone round behind the back wall is out of sight.
    const inKitchen = (talkers: Hand[]) => talkers.every(one => one.z > s.o.z - 5.5 && one.x > s.o.x + Kx - 14
      && one.x < s.o.x + Kx + 11);
    // The whole kitchen and its table from the open south side, held still: the cooks cross it from station to station.
    const kitchenShot: Pose = { eye: pt(Kx - 1, 6.5, 4.2), target: pt(Kx - 1, -3.5, 0.8), fov: 70 };
    const works: Work[] = [
      { name: "02-farm", subject: "Two Wine Fox residents work a farm plot and talk: hoeing grass into farmland, sowing wheat "
        + "and reaping the ripe wheat, the colony sending each to the next tile",
        crew: ["hoe", "reap"], trades: ["farming"], talks: [["hoe", "reap"]],
        doings: ["tilling", "planting", "harvesting", "weeding"], need: 2, look: north(5.0, 2.6, 0.9, 66) },
      { name: "03-woods", subject: "Two Wine Fox residents work a wood lot and talk: felling grown oaks, crown and all, and "
        + "setting saplings in the open ground",
        crew: ["fellA", "fellB"], trades: ["farming"], talks: [["fellA", "fellB"]],
        doings: ["felling", "planting"], need: 2, look: north(7.5, 2.6, 2.4, 72) },
      { name: "04-pasture", subject: "Two Wine Fox residents work a sheep pasture and talk: going from sheep to sheep and "
        + "shearing each bare",
        crew: ["shearA", "shearB"], trades: ["herding"], talks: [["shearA", "shearB"]],
        doings: ["shearing", "feeding", "gleaning"], need: 2, look: north(5.5, 2.6, 0.9, 68) },
      { name: "05-pond", subject: "Two Wine Fox residents fish a pond from its bank and talk, lines cast out over the water",
        crew: ["fishA", "fishB"], trades: ["fishing"], talks: [["fishA", "fishB"]],
        doings: ["fishing"], need: 2, look: north(4.6, 2.3, 1.0, 66) },
      { name: "06-kitchen", subject: "Wine Fox cooks work a Cookery kitchen and two of them talk: grinding wheat, cutting on "
        + "the chopping board and cooking in the steamer, stockpot and pots",
        crew: cooks, trades: ["crafting", "hauling"], talks: [["chop", "cook"]],
        doings: KITCHEN_WORK, need: 2, look: { side: 1, dist: 5.0, height: 3.0, lookY: 1.2, fov: 68 }, keeps: true,
        visible: inKitchen, still: kitchenShot,
        arm: async () => ({
          vitals: await setVitals(server, cast.colony, crewOf(cooks).map(id => ({ uuid: id, food: 20, tired: 0 }))),
          // Crafting first, hauling after; a meal in the pack so no cook leaves the kitchen to eat.
          roles: await preferCrafting(server, crewOf(cooks), [["minecraft:cooked_beef", 24]]),
          dining: await drawZone(server, cast.colony, "folkways_vanilla:dining", ka(5, -6, -1), ka(10, 0),
            [{ key: "food", items: MENU }, { key: "servings", count: 2 }], crewOf(cooks))
            .then(one => { kitchenZone = one.zone; return one; }),
        }) },
      { name: "07-serving", subject: "The same kitchen a little later: two Wine Fox cooks talk while the dishes they made are "
        + "carried out and set on the dining table beside it",
        crew: cooks, trades: ["crafting", "hauling"], talks: [["prep", "serve"]],
        doings: KITCHEN_WORK, need: 2, look: { side: 1, dist: 5.0, height: 3.0, lookY: 1.2, fov: 68 }, continues: true,
        visible: inKitchen, still: kitchenShot },
      { name: "08-crafting", subject: "A Wine Fox resident fills a standing order for planks at a crafting table, sawing logs "
        + "from the barrel beside it, and says a line of her own about it",
        crew: ["craft"], trades: ["crafting", "hauling"], talks: [["craft", "craft"]],
        doings: ["crafting"], need: 1, look: north(4.2, 2.6, 1.0, 62),
        ready: one => one.held === "oak_log" && Math.abs(one.x - bench.x) <= 3 && Math.abs(one.z - bench.z) <= 3,
        arm: async () => ({
          // Off-camera residents were parked with empty packs: their ration orders otherwise compete with the plank order.
          rations: await armCrew(server, everyone.filter(id => id !== uuid.craft).map(id => ({
            uuid: id, pack: [["minecraft:cooked_beef", 8]],
          })), true),
          roles: await preferCrafting(server, crewOf(["craft"]), [["minecraft:cooked_beef", 8]]),
          order: await setMaintainDemandsFast(server, s.player, [{ at: planks, item: "minecraft:oak_planks", count: 192 }]),
        }),
        finish: () => rollUntil(server, 40, PREROLL_MS, () => storeCount(server, planks, "minecraft:oak_planks"),
          state => state.count >= 192) },
      { name: "09-hall", subject: "Two hungry Wine Fox residents sit down to dishes on a long table and "
        + "eat side by side, talking as they go",
        crew: ["dineA", "dineB"], trades: [], talks: [["dineA", "dineB"]],
        doings: ["dining_eating"], need: 2, look: north(4.2, 2.4, 0.9, 60),
        arm: async () => {
          // The kitchen scene shows service; the hall opens on a fully laid table, not on pocket rations.
          const diners = crewOf(["dineA", "dineB"]);
          await tick.freeze(server, true);
          await armCrew(server, diners.map(id => ({ uuid: id, pack: [] })), true);
          await setVitals(server, cast.colony, diners.map(id => ({ uuid: id, food: 20, tired: 0 })));
          const laid = await layDiningTable(server, larder, [
            { at: at(H - 1, -1), item: K + "dongpo_pork" },
            { at: at(H, -1), item: K + "pork_bone_soup" },
            { at: at(H + 1, -1), item: K + "dongpo_pork" },
          ]);
          const area = await drawZone(server, cast.colony, "folkways_vanilla:dining", ...hall,
            [{ key: "food", items: [K + "dongpo_pork", K + "pork_bone_soup"] }, { key: "servings", count: 1 }], diners);
          drawn.push(area.zone);
          // Let the normal dining sweep and inventory observations see the laid dishes before anyone is hungry.
          await tick.sprint(server, 120);
          const hunger = await setVitals(server, cast.colony, diners.map(id => ({ uuid: id, food: 0, tired: 0 })));
          await armCrew(server, (["dineA", "dineB"] as const).map(role => ({ uuid: uuid[role], at: spots[role], pack: [] })));
          return { laid, area, hunger };
        } },
      { name: "10-orchard", subject: "Two Wine Fox residents pick an orchard by hand and talk: one reaching up into the "
        + "crowns of orange trees for the ripe oranges, the other stooping to a row of blueberry bushes, the same "
        + "gathering motion turned up and down",
        crew: ["pickUp", "pickDown"], trades: ["farming"], talks: [["pickUp", "pickDown"]],
        doings: ["harvesting"], need: 2, look: north(6.0, 2.4, 1.6, 66) },
    ];
    /** Runs the world at twice the speed until enough of the crew is at its work, sampling twice a second. */
    const preRoll = async (work: Work) => {
      const log: Array<{ t: number; crew: ReturnType<typeof brief> }> = [];
      const started = Date.now();
      await tick.freeze(server, false);
      await setTickRate(server, 40);
      try {
        while (Date.now() - started < PREROLL_MS) {
          const rows = await hands(server, crewOf(work.crew));
          if (log.length < 400) log.push({ t: (Date.now() - started) / 1000, crew: brief(rows) });
          if (rows.filter(one => work.doings.includes(one.doing) && (!work.ready || work.ready(one))).length >= work.need) return { ready: true, rows, log };
          await sleepMs(500);
        }
        return { ready: false, rows: await hands(server, crewOf(work.crew)), log };
      } finally {
        await setTickRate(server, 20);
      }
    };
    // The opening's leisure stops with the opening, and from here the world runs on its own: the colony plans and
    // works only while it ticks.
    await startWork(server, [], everyone);
    await tick.freeze(server, false);
    // The player only carries the camera from here: a spectator neither falls nor is hurt as it is moved along, and
    // stays in the world for talk to reach.
    await tryCommand(server, `gamemode spectator ${s.player}`);
    const stuck: Array<{ scene: string; last: unknown }> = [];
    // Facilities a scene draws as it starts, for the diagnosis of a scene that never gets going.
    const drawn: string[] = [];
    for (const [index, work] of works.entries()) {
      if (!wanted(work.name)) continue;
      const crew = crewOf(work.crew);
      if (work.name === "10-orchard") {
        await frame(s, view(Or, 0, 6, 2.4, 1.6, 66));
      }
      if (!work.continues || !wanted(works[index - 1]?.name ?? "")) {
        await licenseCrewFast(server, crew.map(id => ({ uuid: id, trades: work.trades })));
        run.note(`armed-${work.name}`, await armCrew(server, work.crew.map(role => ({ uuid: uuid[role], at: spots[role],
          pack: packs[role] }))));
        if (work.arm) run.note(`preset-${work.name}`, await work.arm());
      }
      const pre = await preRoll(work);
      run.note(`preroll-${work.name}`, pre.log);
      if (!pre.ready) {
        stuck.push({ scene: work.name, last: brief(pre.rows) });
        run.note(`stuck-${work.name}`, brief(pre.rows));
        run.note(`labor-${work.name}`, await laborOf(server, cast.colony, [zones.farm, zones.woodlot, zones.pasture,
          ...zones.fisheries, zones.grove, zones.berries].map(one => one.zone).concat(drawn)));
      } else {
        const talkers = [...new Set(work.talks.flat())].map(role => uuid[role]);
        const first = work.still ?? shotOf((await hands(server, talkers)).map(one => ({ x: one.x, z: one.z })), work.look);
        await frame(s, first);
        await ground(client);
        const marks: Record<string, number> = {};
        const trail: Array<{ t: number; crew: ReturnType<typeof brief> }> = [];
        let rows: Exchange[] = [];
        // A talk the model never delivers is noted as stuck, and the take goes on to the next scene.
        await promoClip(run, client, server, work.name, { subject: work.subject, worldState: { crew: work.crew }, seconds: 1,
          during: async () => {
            const t0 = Date.now();
            let over = false, sampled = 0;
            const follow = followCamera({ client } as any, {
              from: { position: first.eye, ...cameraLookingAt(first.eye, first.target) },
              until: () => over,
              sample: async () => {
                const now = await hands(server, crew);
                if (sampled++ % 4 === 0) trail.push({ t: (Date.now() - t0) / 1000, crew: brief(now) });
                // A talker gone off to stow what was made would pull the camera far back to keep both: once they
                // are apart, the shot holds on whoever is still at the work.
                let points = now.filter(one => talkers.includes(one.uuid));
                const apart = Math.max(0, ...points.flatMap(a => points.map(b => Math.hypot(a.x - b.x, a.z - b.z))));
                const working = points.filter(one => work.doings.includes(one.toward));
                if (apart > 6 && working.length && working.length < points.length) points = working;
                if (!points.length) return null;
                const pose = work.still ?? shotOf(points, work.look);
                await tryCommand(server, `tp ${s.player} ${pose.eye.x.toFixed(1)} ${(pose.eye.y + 1).toFixed(1)} `
                  + `${(pose.eye.z + work.look.side * 4).toFixed(1)}`);
                return pose;
              },
            }).catch(error => run.note(`follow-error-${work.name}`, String(error)));
            try {
              await sleepMs(1500);
              rows = await converse(work.name.slice(3), work.talks.map(([a, b]) => ({ first: uuid[a], second: uuid[b],
                interaction: a === b ? undefined : "chitchat" })), [], marks, t0,
                async () => !work.visible || work.visible(await hands(server, talkers)));
              await untilDone(marks, t0);
            } finally {
              over = true;
              await follow;
            }
          } }).catch(error => {
          stuck.push({ scene: work.name, last: String(error) });
          run.note(`talk-failed-${work.name}`, String(error));
        });
        await releaseFollow(client);
        run.note(`marks-${work.name}`, marks);
        run.note(`lines-${work.name}`, linesOf(rows));
        run.note(`crew-${work.name}`, trail);
        if (work.finish) {
          const finished = await work.finish();
          run.note(`settled-${work.name}`, finished);
          if (!finished.ready) stuck.push({ scene: work.name, last: finished.state });
        }
      }
      if (!work.keeps || !wanted(works[index + 1]?.name ?? "")) {
        // The scene over, its crew lays down its trade and waits where it stands, out of the next scenes' way.
        await licenseCrewFast(server, crew.map(id => ({ uuid: id, trades: [] })));
        await armCrew(server, crew.map(id => ({ uuid: id })), true);
        if ((work.name === "06-kitchen" || work.name === "07-serving") && kitchenZone) {
          // The dishes stay; new kitchen menu orders should not follow the next scene's crew across the set.
          run.note("kitchen-retired", await eraseZone(server, cast.colony, kitchenZone));
          kitchenZone = undefined;
        }
      }
    }
    if (stuck.length) run.note("stuck", stuck);

    // --- the guard: a husk hunts a resident at her work, her fear sends her running, and a guard on the
    // beat comes over and cuts it down, all of it the colony's own doing, followed ---------------------------------
    if (wanted("fleeing")) {
      const name = "11-fleeing";
      const runner = uuid.flee, guard = uuid.guard;
      type Point = { x: number; y: number; z: number };
      // From the west-south-west, across the line from the guard's beat to the wheat, so the guard never stands
      // between the camera and the chase; wide enough to hold everyone in it.
      const pose = (points: Point[]): Pose => {
        const cx = points.reduce((sum, p) => sum + p.x, 0) / points.length;
        const cz = points.reduce((sum, p) => sum + p.z, 0) / points.length;
        const spread = Math.min(14, Math.max(0, ...points.flatMap(p => points.map(q => Math.hypot(p.x - q.x, p.z - q.z)))));
        const back = 6 + spread * 0.55;
        return { eye: { x: cx - back * 0.85, y: y + 2.8 + spread * 0.18, z: cz - back * 0.53 },
          target: { x: cx, y: y + 1.1, z: cz }, fov: 66 };
      };
      await tick.freeze(server, false);
      await tryCommand(server, "difficulty easy");
      // The runner works the patch; the guard walks the beat. Both can be struck, as any resident can; strong
      // resistance and regeneration keep the blows from killing them.
      await licenseCrewFast(server, [{ uuid: runner, trades: ["farming"] }, { uuid: guard, trades: ["patrolling"] }]);
      run.note("guard-armed", await armCrew(server, [
        { uuid: runner, at: spots.flee, pack: [["minecraft:wooden_hoe", 1], ["minecraft:wheat_seeds", 16]] },
        { uuid: guard, at: spots.guard }]));
      for (const one of [runner, guard]) {
        await tryCommand(server, `data merge entity ${one} {Invulnerable:0b}`);
        await tryCommand(server, `effect give ${one} minecraft:resistance infinite 3 true`);
        await tryCommand(server, `effect give ${one} minecraft:regeneration infinite 2 true`);
      }
      run.note("guard-zone", await drawZone(server, cast.colony, "folkways_vanilla:farm", ...patch,
        [{ key: "crop", choice: "minecraft:wheat" }], [runner]));
      run.note("guard-post", await postGuard(server, cast.colony, guard, guardBeat));
      run.note("guard-worn-before", await worn(server, guard));
      // Both at it before the husk comes: the runner reaping, the guard walking the beat. The camera waits over the
      // field, so its ground keeps ticking.
      await tryCommand(server, `tp ${s.player} ${s.o.x + F} ${y + 12} ${s.o.z - 12}`);
      const settled = Date.now();
      let rows = await hands(server, [runner, guard]);
      const row = (id: string) => rows.find(one => one.uuid === id);
      const preroll: unknown[] = [];
      await setTickRate(server, 40);
      // The runner at the wheat itself, not off stowing a load, and the guard on the beat.
      const reaping = () => {
        const one = row(runner);
        return !!one && ["harvesting", "tilling", "planting"].includes(one.toward)
          && Math.hypot(one.x - s.o.x - F - 0.5, one.z - s.o.z - 3.5) < 6;
      };
      while (Date.now() - settled < 90_000 && !(reaping() && row(guard)?.toward === "patrolling")) {
        await sleepMs(400);
        rows = await hands(server, [runner, guard]);
        preroll.push(brief(rows));
      }
      await setTickRate(server, 20);
      run.note("guard-preroll", { seconds: (Date.now() - settled) / 1000, log: preroll.slice(-60) });
      // An ordinary husk on its own AI, east of the patch: like every monster the colony fears, it hunts the nearest
      // resident, and the guard goes for it as a patroller goes for any monster in sight.
      const from = at(F + 8, 10);
      await tryCommand(server, `summon minecraft:husk ${from.x + 0.5} ${y} ${from.z + 0.5} `
        + `{PersistenceRequired:1b,Tags:["folkways_promo_prop","folkways_promo_husk"]}`);
      const husk = (await world.entities(server, { types: ["minecraft:husk"], limit: 4 })).entities[0]?.uuid;
      if (!husk) throw new Error("The husk was not summoned");
      const everyone = async () => {
        rows = await hands(server, [runner, guard]);
        const chaser = (await world.entities(server, { types: ["minecraft:husk"], limit: 4 })).entities
          .find(e => e.uuid === husk);
        return { runner: row(runner), guard: row(guard), husk: chaser?.position as Point | undefined };
      };
      // While the runner flees, all three are held; once she is back at the wheat and the fight has moved off,
      // the shot stays on the guard and the husk.
      // Once the guard is at the husk, the shot closes on the two of them, the runner kept in only while she is near.
      const framed = (now: Awaited<ReturnType<typeof everyone>>) => {
        const fight = [now.guard, now.husk].filter(Boolean) as Point[];
        const engaged = now.guard?.toward === "fighting" && now.husk
          && Math.hypot(now.guard.x - now.husk.x, now.guard.z - now.husk.z) < 6;
        const near = now.husk && now.runner && Math.hypot(now.runner.x - now.husk.x, now.runner.z - now.husk.z) < 5;
        const away = now.husk && now.runner && now.runner.toward !== "fleeing" && !near;
        return pose(engaged && !near || away ? fight : [now.runner, ...fight].filter(Boolean) as Point[]);
      };
      let first = framed(await everyone());
      await frame(s, first);
      await ground(client);
      const marks: Record<string, number> = {};
      let lines: Exchange[] = [];
      const trail: Array<{ t: number; runner: unknown; guard: unknown; husk?: Point }> = [];
      await promoClip(run, client, server, name, {
        subject: "A Wine Fox resident reaping wheat is hunted by a husk and runs in fright, saying so, while a guard "
          + "on patrol comes off the beat with a sword and cuts the husk down",
        worldState: { runner, guard }, seconds: 1,
        during: async () => {
          const t0 = Date.now();
          let over = false, slain = 0;
          const follow = followCamera({ client } as any, {
            from: { position: first.eye, ...cameraLookingAt(first.eye, first.target) },
            until: () => over,
            sample: async () => {
              const now = await everyone();
              if (!now.runner) return null;
              trail.push({ t: (Date.now() - t0) / 1000, runner: brief([now.runner])[0],
                guard: now.guard ? brief([now.guard])[0] : undefined, husk: now.husk });
              if (!now.husk && !slain) slain = Date.now();
              await tryCommand(server, `tp ${s.player} ${now.runner.x.toFixed(1)} ${(now.runner.y + 12).toFixed(1)} `
                + `${(now.runner.z - 10).toFixed(1)}`);
              return framed(now);
            },
          }).catch(error => run.note("follow-error", String(error)));
          try {
            await sleepMs(800);
            lines = await converse("fleeing", [{ first: runner, second: runner, trigger: { key: "attacked", amount: -6 } }],
              [], marks, t0);
            await untilDone(marks, t0, 600);
            // The fight is seen to its end: the husk down, and a beat after.
            for (const until = Date.now() + 25_000; Date.now() < until && !slain;) await sleepMs(250);
            if (slain) await sleepMs(Math.max(0, slain + 2500 - Date.now()));
            marks.slain = slain ? (slain - t0) / 1000 : -1;
            marks.done = (Date.now() - t0) / 1000;
          } finally {
            over = true;
            await follow;
          }
        } });
      await releaseFollow(client);
      run.note("guard-worn-after", await worn(server, guard));
      run.note(`marks-${name}`, marks);
      run.note(`lines-${name}`, linesOf(lines));
      run.note("flee-trail", trail);
      const fled = trail.some(one => (one.runner as any)?.toward === "fleeing");
      const fought = trail.some(one => ["fighting", "patrolling"].includes((one.guard as any)?.doing)
        && (one.guard as any)?.toward === "fighting" || (one.guard as any)?.doing === "fighting");
      if (!fled || !fought || marks.slain < 0) stuck.push({ scene: name, last: { fled, fought, slain: marks.slain } });
      run.note("stuck", stuck);
      expect(fled, "the resident runs in fright").toBe(true);
    }

    // A whole live take keeps its lines, each turn marked with the scene its residents belong to.
    if (!only.length) {
      const saved = s.provider.save({ note: "Every turn is DeepSeek's own answer from a live take. A replayed request is "
        + "answered with the turn recorded for the same residents, whatever order the concurrent requests come in." });
      if (saved) {
        const recording = JSON.parse(readFileSync(recordingPath("talk"), "utf8"));
        // Replies the model cut short were never shown; only the turns the take used are kept.
        recording.turns = recording.turns.filter((turn: any) => speakersOf(turn.turn.content).length).map((turn: any) => ({
          scene: speakersOf(turn.turn.content).map(one => SCENE_OF[one as Role]).find(Boolean) ?? "", ...turn }));
        writeFileSync(recordingPath("talk"), JSON.stringify(recording, null, 2) + "\n");
        run.note("recorded", saved);
      }
    }

    async function chooseProfile(widgets: Awaited<ReturnType<typeof screen.widgets>>) {
      const chooser = widgets.find(one => (one.label ?? "").includes("对话使用的配置") || one.className.includes("Cycle"));
      if (!chooser) throw new Error(`No profile chooser among ${JSON.stringify(widgets)}`);
      await press(client, chooser.label ? { label: chooser.label } : { className: chooser.className, index: chooser.index });
    }
  } catch (error) {
    stage?.pair?.failing(error);
    throw error;
  } finally {
    await stage?.provider.close();
    await stage?.pair?.teardown(testInfo);
  }
});
