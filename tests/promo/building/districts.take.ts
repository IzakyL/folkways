import { test } from "@playwright/test";
import { camera, defineTask, input, javaTask, screen, tick, world, type MinecraftClient } from "@izakyl/blockwright-minecraft";
import { cameraPath, orbit } from "@izakyl/blockwright-cinema";
import { clickElement, panelElements } from "../../ldlib2";
import { waitForGroundedPlayer } from "../../shared/colony/colony-founding";
import { runColonyTask } from "../../shared/colony/colony-tasks";
import { DISTRICT_BRUSH } from "../../shared/colony/district-tool";
import { BUDGET } from "../../shared/harness/budgets";
import { frames, safeAction, safeScreen, screenName, softly, tryCommand } from "../../shared/harness/bw-helpers";
import { FILM_LOOK, MINIATURE_LOOK, OVERHEAD_LENS, shaderEvidence } from "../../shared/capture/shaders";
import { foundPromoColonyFast } from "../kit/fast-setup";
import { CURSOR, holdKey, KEY, SAYS, TOPS, View, type Cell, type Px, type Vec } from "../kit/overhead-view";
import { cinematicWorld, hideHud, launchPromoPair, promoClip, sleepMs, take, type PromoPair } from "../kit/promo-kit";

// The district tool from above, in creative with 立即完成 on: what is painted is printed at once. The first shot
// takes its time over one stretch of wooded land: a Clearing readies it, every kind of district is painted on it,
// a road is laid through the town once it stands, and a railway with Create's track runs off to the river.
// The rest are quick, one to a building style, each painted somewhere that suits it and then looked round once it
// stands.

const LAND_CONFIG = "blockwright.toml#promo-land";
const KEY_ENTER = 257;
const KEY_ESCAPE = 256;

type Kind = "residential" | "farm" | "forestry" | "road" | "wall" | "groundwork" | "railway";
type Style = "timber" | "jp" | "med" | "hui" | "nordic" | "desert" | "tropical";
/** What a farm sows, or the saplings a forestry plants: the path of the item, minecraft's own. */
type Crop = "wheat" | "carrots" | "potatoes" | "beetroots" | "oak_sapling" | "spruce_sapling" | "birch_sapling"
  | "jungle_sapling" | "acacia_sapling" | "dark_oak_sapling" | "cherry_sapling" | "mangrove_propagule";

/** One district painted: a brush dragged through cells, or a line clicked out corner by corner. */
type Paint = {
  kind: Kind;
  /** A residential district's style, picked from its list before painting. */
  style?: Style;
  /** A farm's crop or a forestry's trees, picked from the list of the one knob both share. */
  crop?: Crop;
  /** The brush's path, its size; or a line's corners, its width. */
  stroke?: Cell[];
  brush?: number;
  line?: Cell[];
  width?: number;
  /** How long the stroke's drag takes, in seconds. */
  drag?: number;
  /** Seconds to look at it once it stands. */
  hold?: number;
  /** Where the view moves to before this paint, if it moves. */
  camera?: CameraSpot;
  /**
   * Cells the pointer wanders over, the kind picked, before the stroke: the ground the brush would take is marked
   * where it is not ready to build on. Seconds it takes.
   */
  hover?: Cell[];
  wander?: number;
  /** The kind whose brush wanders over the ground, if not this paint's own: a town's, before the ground is cleared. */
  hoverAs?: Kind;
  /**
   * Where a line on ground left as it grew is clicked: a point every few blocks along it, each moved off the trees,
   * for the tool to find its way between them over the wood. Worked out by the take.
   */
  clicks?: Cell[];
  /**
   * A line that must run straight, a railway's: its clicks are only moved along it, and the trees in its band are
   * felled before the take, so the tool's way between them does not wind round the crowns.
   */
  straight?: boolean;
};

type CameraSpot = { centre: Cell; yaw: number; off: number; pitch: number };

type Shot = {
  name: string;
  /** Where the view stands while painting. */
  camera: CameraSpot;
  paints: Paint[];
  /** The look round once all stands: an orbit about a point, out of the player's own eyes. */
  orbit?: { centre: Cell; lift: number; radius: number; height: number; from: number; to: number; seconds: number };
  /** The time of day. */
  time?: number;
  /** The ground left as it grew: no trees felled nor litter lifted before painting, for the Clearing to do. */
  wild?: boolean;
  /** The Clearing readies the painted patch before the film, without changing the surrounding landscape. */
  prepareGround?: boolean;
  /** Give the town an open terrace instead of letting the many little ridges split its lots. */
  terrace?: "grass" | "sand";
  /**
   * Where the player stands with the colony's chest, if not behind the camera: somewhere the world is sent and drawn
   * as far as every paint reaches.
   */
  stand?: Cell;
};

/** A brush dragged back and forth across a block of ground: west to east and back again along each row. */
function rows(west: number, east: number, ...zs: number[]): Cell[] {
  return zs.flatMap((z, index): Cell[] => index % 2 === 0 ? [[west, z], [east, z]] : [[east, z], [west, z]]);
}

// Every site was raised here at least once to see that its ground takes the district and the picture holds it.
const SHOTS: Shot[] = [
  // One stretch of land, taken in one go: the wooded plateau east of the cliff, falling south to a pond, with the
  // river and the mountains beyond it to the east. The ground is left as it grew. The town's brush is carried over
  // the wood for what keeps it from being built on to be read, and one Clearing readies the plateau and the low
  // ground east of the pond's western arm. On it a town and two broad fields of different crops, sharing the
  // town's eastern border and the woodlot's western border;
  // a road out of the town down the slope, over the pond's arm and along the fields; a long wall round the town's
  // west and south; a road straight through the town as it stands; and a railway east to the river. A line is
  // clicked out a corner every fifty blocks or so: the tool finds its way between them.
  {
    name: "land",
    wild: true,
    // Halfway between the wall's west run and the railway's end, in the wood north of the fields: the server only
    // draws a way whose every cell stands in a loaded chunk, and from behind the camera, or nearer either end, the
    // other end lies at the edge of the world that is sent.
    stand: [334, -175],
    camera: { centre: [246, -155], yaw: 180, off: 172, pitch: 65 },
    paints: [
      { kind: "groundwork", hoverAs: "residential", brush: 31, drag: 9, hold: 2.5, wander: 5,
        hover: [[235, -195], [205, -180], [190, -160], [215, -145]],
        stroke: rows(185, 300, -185, -160, -135) },
      { kind: "residential", style: "timber", brush: 29, drag: 4, hold: 2, stroke: rows(188, 222, -178, -155, -135),
        camera: { centre: [208, -152], yaw: 165, off: 120, pitch: 50 } },
      { kind: "farm", brush: 31, drag: 3, hold: 1.8, stroke: rows(240, 268, -178, -169),
        camera: { centre: [252, -146], yaw: 165, off: 145, pitch: 54 } },
      // Sown with another crop beside the wheat, it stays a field of its own.
      { kind: "farm", crop: "carrots", brush: 31, drag: 3, hold: 1.8, stroke: rows(240, 268, -145, -136) },
      { kind: "forestry", crop: "cherry_sapling", brush: 31, drag: 3, hold: 1.8, stroke: rows(286, 298, -178, -156, -135) },
      // Out of the town's east side and down the long slope, past the fields and over the pond beyond them.
      { kind: "road", width: 5, hold: 2,
        line: [[237, -155], [265, -155], [290, -153], [320, -112], [366, -98], [368, -64], [405, -64], [425, -62]],
        camera: { centre: [314, -112], yaw: 165, off: 175, pitch: 52 } },
      // Down the town's west side and along the rim of the plateau to its south, across the road's way out.
      { kind: "wall", width: 3, hold: 2, line: [[158, -240], [158, -175], [158, -110], [240, -100], [335, -108]],
        camera: { centre: [235, -160], yaw: 160, off: 175, pitch: 52 } },
      // Straight through the town as it stands, and out through the wall: only the houses in its way come down.
      { kind: "road", width: 5, hold: 2, line: [[140, -165], [200, -152], [262, -155]],
        camera: { centre: [202, -155], yaw: 165, off: 105, pitch: 50 } },
      // East from the fields, straight across the wood to the river's western bank: past it the valley and the
      // mountains beyond are steeper than track climbs.
      { kind: "railway", width: 3, hold: 2.5, straight: true, camera: { centre: [460, -118], yaw: 180, off: 170, pitch: 45 },
        line: [[365, -118], [548, -118]] },
    ],
    // High enough to see over the wall into the town.
    orbit: { centre: [252, -145], lift: 4, radius: 155, height: 110, from: 125, to: 215, seconds: 14 },
  },
  // South of the lake, looking north over the water to the mountains.
  {
    name: "jp",
    prepareGround: true,
    terrace: "grass",
    camera: { centre: [50, 165], yaw: 180, off: 143, pitch: 50 },
    paints: [{ kind: "residential", style: "jp", brush: 31, drag: 4, stroke: rows(15, 85, 130, 154, 178, 202) }],
    orbit: { centre: [50, 165], lift: 4, radius: 90, height: 45, from: 150, to: 210, seconds: 10 },
  },
  // The lake's northern shore under the mountain, looking south over the water.
  {
    name: "med",
    prepareGround: true,
    camera: { centre: [65, -38], yaw: 0, off: 118, pitch: 50 },
    paints: [{ kind: "residential", style: "med", brush: 31, drag: 4, stroke: rows(25, 120, -60, -36, -12) }],
    orbit: { centre: [62, -40], lift: 4, radius: 80, height: 42, from: -30, to: 30, seconds: 10 },
  },
  // On the low ground west of the eastern ponds. The full four-row stroke over their banks exceeds the
  // tool's exposed-face limit; the smaller patch stays on gentler ground.
  {
    name: "hui",
    prepareGround: true,
    terrace: "grass",
    camera: { centre: [249, 38], yaw: 160, off: 125, pitch: 50 },
    paints: [{ kind: "residential", style: "hui", brush: 31, drag: 4, stroke: rows(221, 277, 14, 38, 62) }],
    orbit: { centre: [249, 38], lift: 4, radius: 80, height: 42, from: 130, to: 190, seconds: 10 },
  },
  // On the mountain shoulder north of the cliff, seen from over the plain. Its shorter stroke takes
  // ordinary floor lots without crossing the exposed-face limit; the Clearing readies those lots.
  {
    name: "nordic",
    prepareGround: true,
    camera: { centre: [38, -310], yaw: 90, off: 140, pitch: 45 },
    paints: [{ kind: "residential", style: "nordic", brush: 31, drag: 4, stroke: rows(12, 64, -334, -310, -286) }],
    orbit: { centre: [38, -310], lift: 4, radius: 85, height: 45, from: 60, to: 120, seconds: 10 },
  },
  // On the dry highland plateau east of the plain, short of the steep drop to the ponds. The drop would
  // make the planner use compact mounted cottages instead of the style's ordinary houses.
  {
    name: "tropical",
    prepareGround: true,
    terrace: "grass",
    camera: { centre: [321, -171], yaw: 210, off: 125, pitch: 50 },
    paints: [{ kind: "residential", style: "tropical", brush: 31, drag: 4, stroke: rows(292, 350, -195, -171, -147) }],
    orbit: { centre: [321, -171], lift: 4, radius: 80, height: 42, from: 180, to: 240, seconds: 10 },
  },
  // The desert by the river, looking north over the water.
  {
    name: "desert",
    prepareGround: true,
    terrace: "sand",
    camera: { centre: [840, -746], yaw: 180, off: 140, pitch: 50 },
    paints: [{ kind: "residential", style: "desert", brush: 31, drag: 4, stroke: rows(800, 880, -770, -746, -722) }],
    orbit: { centre: [840, -746], lift: 4, radius: 85, height: 42, from: 150, to: 210, seconds: 10 },
  },
];

const ONLY = process.env.FOLKWAYS_DISTRICT_SHOTS?.split(",");
// Only the view brought to where it stands and a picture taken from there: for setting the cameras.
const FRAMING = process.env.FOLKWAYS_DISTRICT_FRAMING === "1";

for (const shot of SHOTS.filter(one => !ONLY || ONLY.includes(one.name))) {
  test(`districts from above: ${shot.name}`, async ({}, testInfo) => {
    test.setTimeout(BUDGET.promo);
    const scope = `districts-${shot.name}`;
    const run = take(scope);
    let pair: PromoPair | undefined;
    try {
      pair = await launchPromoPair(scope, { config: LAND_CONFIG,
        look: { options: { ...FILM_LOOK, ...MINIATURE_LOOK }, patches: OVERHEAD_LENS } });
      const { server, client, clientInstance } = pair;
      const player = (await waitForGroundedPlayer(server)).name;
      if (shot.wild) {
        // The cameras span the town and the river, far from the player who keeps the land sent.
        await runColonyTask(server, LAND_DISTANCE, {});
        await client.run(LAND_VIEW, {});
      }
      await tryCommand(server, `op ${player}`);
      await cinematicWorld(server);
      await world.command(server, `time set ${shot.time ?? 6000}`);

      // The player stands behind the camera, under the bottom edge of the picture, with the chest the colony is
      // founded on beside them.
      const { centre, yaw, off, pitch } = shot.camera;
      const heading = yaw * Math.PI / 180, back = Math.cos(pitch * Math.PI / 180) * off + 10;
      const stand = shot.stand ? { x: shot.stand[0], z: shot.stand[1] }
        : { x: Math.round(centre[0] + Math.sin(heading) * back), z: Math.round(centre[1] - Math.cos(heading) * back) };
      const chest = { x: stand.x + 2, z: stand.z };
      // On wild ground a line is clicked every few blocks, off the trees: a long stretch over the wood is more than
      // the tool's search between two clicks reaches, and a click on a crown lands on the leaves.
      if (shot.wild) for (const paint of shot.paints.filter(one => one.line)) {
        paint.clicks = (await runColonyTask(server, OPEN, { cells: dense(paint.line!, 16), along: !!paint.straight })).cells as Cell[];
        if (paint.straight) run.note("railbed", await runColonyTask(server, TIDY, { boxes: paint.line!.slice(1).map((to, at) => {
          const from = paint.line![at], reach = (paint.width ?? 3) / 2 + 4;
          return [Math.min(from[0], to[0]) - reach, Math.min(from[1], to[1]) - reach, Math.max(from[0], to[0]) + reach, Math.max(from[1], to[1]) + reach];
        }) }));
      }
      const along = shot.paints.flatMap(paint => dense(paint.clicks ?? paint.stroke ?? paint.line ?? []));
      const cameraCells = [shot.camera, ...shot.paints.flatMap(paint => paint.camera ? [paint.camera] : [])]
        .map(spot => spot.centre);
      const cells = [stand, chest, ...[...along, ...cameraCells, ...(shot.orbit ? [shot.orbit.centre] : [])]
        .map(([x, z]) => ({ x, z }))];
      await world.command(server, `gamemode creative ${player}`);
      await world.command(server, `tp ${player} ${stand.x + 0.5} 200 ${stand.z + 0.5} ${yaw} 14`);
      await tick.sprint(server, 20);
      // The ground painted is cleared as the brush would want it: its trees felled, and the loose slabs and the
      // like that lie about on this land lifted off it. These shots are about what is painted; readying the ground
      // is the Clearing's, which its own shot leaves to it.
      if (!shot.wild) run.note("tidied", await runColonyTask(server, TIDY, { boxes: shot.paints.map(paint => {
        const points = paint.stroke ?? paint.line ?? [];
        const margin = Math.ceil((paint.stroke ? paint.brush ?? 15 : paint.width ?? 3) / 2)
          + (shot.terrace === "sand" ? 10 : shot.name === "nordic" ? 6 : 3);
        return [Math.min(...points.map(p => p[0])) - margin, Math.min(...points.map(p => p[1])) - margin,
          Math.max(...points.map(p => p[0])) + margin, Math.max(...points.map(p => p[1])) + margin];
      }), prepareGround: !!shot.prepareGround, terrace: shot.terrace ?? "" }));
      const surveyed = await runColonyTask(server, TOPS, { cells, keep: !!shot.wild });
      const tops = new Map(cells.map((cell, index) => [`${cell.x},${cell.z}`, Number((surveyed.tops as number[])[index])]));
      const top = (cell: { x: number; z: number }) => tops.get(`${cell.x},${cell.z}`)!;
      const ground = ([x, z]: Cell): Vec => ({ x: x + 0.5, y: (tops.get(`${x},${z}`) ?? top(stand)) + 1, z: z + 0.5 });
      run.note("ground", { stand, felled: surveyed.felled, tops: Object.fromEntries(tops) });

      await world.command(server, `setblock ${chest.x} ${top(chest) + 1} ${chest.z} minecraft:chest`);
      await world.command(server, `tp ${player} ${stand.x + 0.5} ${top(stand) + 1} ${stand.z + 0.5} ${yaw} 14`);
      await world.command(server, `item replace entity ${player} weapon.mainhand with folkways_core:colony_book`);
      // Standing out in the land, the player is kept out of the picture.
      if (shot.stand) await tryCommand(server, `effect give ${player} minecraft:invisibility infinite 0 true`);
      const founded = await foundPromoColonyFast(server, player, [{ x: chest.x, y: top(chest) + 1, z: chest.z }]);
      await tryCommand(server, "kill @e[type=minecraft:item]");
      await tick.sprint(server, 100);

      await safeAction(() => screen.dismiss(client));
      await client.run(CURSOR, {});
      await safeAction(() => frames(client, 30));
      await sleepMs(3_000);

      // The view is brought to where it stays before the film runs, with the game's time running for its keys.
      const view = new View(client, ground);
      const tool = new DistrictTool(client, view, ground);
      await tick.freeze(server, false);
      await holdKey(client, KEY.V);
      await sleepMs(1_500);
      const open = screenName(await safeScreen(client));
      if (!open.includes("OverheadScreen")) throw new Error(`the view from above did not open (${open})`);
      const place = async (spot: CameraSpot) => {
        const at = ground(spot.centre);
        await view.goTo(at, spot.yaw, spot.off, spot.pitch);
        await view.goTo(at, spot.yaw, spot.off, spot.pitch);
      };
      await place(shot.camera);
      await view.park();
      // Every point painted is to be in the picture from where the view stands for it.
      let standing = shot.camera;
      for (const paint of shot.paints) {
        standing = paint.camera ?? standing;
        if (paint.camera) continue;
        const spots = (paint.stroke ?? paint.line ?? []).map(ground);
        const pose = await view.pose(spots);
        const outside = spots.filter((_, index) => {
          const at = pose.at[index];
          return !(at.x > 12 && at.x < pose.width - 12 && at.y > 44 && at.y < pose.height - 12);
        });
        if (outside.length && !FRAMING) {
          await run.shot(client, `framing-${paint.kind}`, { subject: "framing", worldState: { outside }, hard: false });
          throw new Error(`the picture does not hold ${JSON.stringify(outside)} of the ${paint.kind} from ${JSON.stringify(pose)}`);
        }
      }
      if (FRAMING) {
        await run.shot(client, "framing", { subject: "framing", worldState: { camera: shot.camera }, hard: false });
        // Each place the view moves to, with what of its paints falls outside the picture from there.
        for (const [index, paint] of shot.paints.entries()) {
          if (!paint.camera) continue;
          await place(paint.camera);
          const spots = (paint.clicks ?? paint.stroke ?? paint.line ?? []).map(ground);
          const pose = await view.pose(spots);
          const outside = spots.filter((_, at) => !(pose.at[at].x > 12 && pose.at[at].x < pose.width - 12
            && pose.at[at].y > 44 && pose.at[at].y < pose.height - 12));
          await run.shot(client, `framing-${index + 1}-${paint.kind}`, { subject: "framing", worldState: { outside }, hard: false });
        }
        return;
      }
      await tick.freeze(server, true);
      await sleepMs(1_500);

      const marks: Record<string, number> = {};
      const paints: any[] = [];
      let started = 0;
      const now = () => Math.round((Date.now() - started) / 100) / 10;
      let gates: any;
      try {
        gates = await promoClip(run, client, server, shot.name, {
          subject: `From above, in creative with complete immediately on: ${shot.paints.map(paint => paint.kind).join(", ")} `
            + "painted with the district tool and printed at once" + (shot.orbit ? ", then looked round" : ""),
          worldState: { colony_id: founded.colony_id, shot },
          seconds: 1,
          during: async () => {
            started = Date.now();
            await sleepMs(700);
            await tool.open();
            marks.tool = now();
            for (const [index, paint] of shot.paints.entries()) {
              const stamp: any = { kind: paint.kind, start: now() };
              if (paint.camera) {
                await place(paint.camera);
                stamp.placed = now();
              }
              await tool.paint(paint, async () => {
                stamp.stroke = now();
              });
              stamp.painted = now();
              await tryCommand(server, "tick rate 60");
              stamp.progress = await waitBuilt(server, player);
              const districts = stamp.progress.districts;
              const expected = shot.paints.slice(0, index + 1).filter(one => one.kind !== "groundwork");
              if (districts.length !== expected.length || expected.some(one =>
                  districts.filter((district: any) => district.kind.endsWith(":" + one.kind)).length
                    !== expected.filter(other => other.kind === one.kind).length)) {
                throw new Error(`paint ${paint.kind} was not applied: ${JSON.stringify(districts)}`);
              }
              await tryCommand(server, "tick rate 20");
              stamp.built = now();
              // The Clearing graded the ground it took: what is painted after it is aimed at the ground as it is now.
              if (paint.kind === "groundwork") {
                const again = await runColonyTask(server, TOPS, { cells, keep: true });
                cells.forEach((cell, at) => tops.set(`${cell.x},${cell.z}`, Number((again.tops as number[])[at])));
              }
              // What growth told the player it could not file, as the chat holds it.
              stamp.reports = (await softly(() => client.run(REPORTS, {})) as any)?.lines;
              await view.park();
              await sleepMs((paint.hold ?? 2.5) * 1000);
              stamp.end = now();
              paints.push(stamp);
            }
            if (shot.orbit) {
              await holdKey(client, KEY.V);
              // Out of the view, nothing in hand: the book would outline every building it stood near.
              await world.command(server, `item replace entity ${player} weapon.mainhand with minecraft:air`);
              await sleepMs(800);
              await hideHud(client);
              const o = shot.orbit;
              const at = ground(o.centre);
              const path = cameraPath(orbit({ center: { ...at, y: at.y + o.lift }, radius: o.radius, height: o.height,
                fromYaw: o.from, toYaw: o.to, start: 0, end: o.seconds, fov: 60, density: 3, ease: "inOut" }));
              const poses = Array.from({ length: Math.round(o.seconds * 4) + 1 }, (_, i) => path.at(i / 4));
              marks.orbit = now();
              await camera.fly(client, { poses, durationMs: o.seconds * 1000, fov: 60 });
              await sleepMs(o.seconds * 1000 + 300);
              marks.orbitEnd = now();
            }
            marks.end = now();
          },
        });
      } finally {
        run.note("shot", { name: shot.name, ...gates, marks, paints });
      }
      await safeAction(() => camera.reset(client));
      run.note("shaders", shaderEvidence(clientInstance));
      const finalDistricts = paints.at(-1)?.progress.districts ?? [];
      if (finalDistricts.some((district: any) => district.states.unready || district.states.not_filed)
          || paints.some(paint => paint.reports?.some((line: string) => line.includes("出图失败")))) {
        throw new Error(`the ${shot.name} shot has failed construction: ${JSON.stringify(paints)}`);
      }
      if (shot.wild) {
        const farms = finalDistricts.filter((district: any) => district.kind.endsWith(":farm"));
        if (farms.length !== 2 || farms.some((farm: any) => farm.cells < 1200)) {
          throw new Error(`the land shot lost its broad farm fields: ${JSON.stringify(farms)}`);
        }
      }
      // Every style shot must end with a real town and every lot filed and built.
      if (!shot.wild) {
        const districts = paints[0]?.progress.districts ?? [];
        if (districts.length !== 1 || districts[0].builtHomes < 5 || districts[0].compactLots > 0
            || districts[0].states.unready || districts[0].states.not_filed) {
          throw new Error(`the ${shot.name} shot did not build a town of ordinary houses: ${JSON.stringify(districts)}`);
        }
      }
    } catch (error) {
      pair?.failing(error);
      throw error;
    } finally {
      await pair?.teardown(testInfo);
    }
  });
}

/** The cells of a path every few blocks along it, its corners included. */
function dense(points: Cell[], step = 4): Cell[] {
  const out: Cell[] = [];
  for (let i = 0; i < points.length; i++) {
    out.push(points[i]);
    if (i + 1 === points.length) break;
    const [ax, az] = points[i], [bx, bz] = points[i + 1];
    const n = Math.floor(Math.hypot(bx - ax, bz - az) / step);
    for (let k = 1; k < n; k++) out.push([Math.round(ax + (bx - ax) * k / n), Math.round(az + (bz - az) * k / n)]);
  }
  return out;
}

/** The district tool of the view from above, worked with the mouse as a player works it. */
class DistrictTool {
  constructor(private readonly client: MinecraftClient, private readonly view: View,
    private readonly ground: (cell: Cell) => Vec) {
  }

  private async widgets(): Promise<any[]> {
    return ((await softly(() => screen.widgets(this.client))) as any[] | undefined) ?? [];
  }

  /** The leftmost button whose label matches: the layers down the right edge share some names with tools. */
  private async button(match: (label: string) => boolean): Promise<any> {
    for (let wait = 0; wait < 40; wait++) {
      const found = (await this.widgets()).filter(one => match(String(one.label ?? "")));
      if (found.length) return found.reduce((left, one) => one.x < left.x ? one : left);
      await sleepMs(150);
    }
    throw new Error(`no button matched on the view from above: ${(await this.widgets()).map(one => one.label).join(", ")}`);
  }

  private async press(match: (label: string) => boolean, ms = 380) {
    const widget = await this.button(match);
    await this.view.glide({ x: widget.x + widget.width / 2, y: widget.y + widget.height / 2 }, ms);
    await sleepMs(160);
    await this.tap();
    await sleepMs(260);
  }

  private async tap(button: "left" | "right" = "left") {
    await safeAction(() => input.button(this.client, { button, action: "press" }));
    await sleepMs(80);
    await safeAction(() => input.button(this.client, { button, action: "release" }));
  }

  async open() {
    await this.press(label => label === SAYS["folkways.district.tool"], 500);
    // In creative the tool offers to finish what is painted at once, and starts with it on.
    await this.button(label => label === SAYS["folkways.district.tool.option.complete"]);
    const on = await this.client.run(COMPLETING, {});
    if (!on.completing) await this.press(label => label === SAYS["folkways.district.tool.option.complete"]);
  }

  private async pick(kind: Kind, paint: Paint) {
    await this.press(label => label === SAYS[`folkways.district.kind.folkways_vanilla.${kind}`]);
    if (paint.style) await this.choose("style", paint.style);
    if (paint.crop) await this.choose("crop", paint.crop);
  }

  async paint(paint: Paint, stroking?: () => Promise<void>) {
    const wanders = paint.hover ? paint.hoverAs ?? paint.kind : undefined;
    await this.pick(wanders ?? paint.kind, wanders && wanders !== paint.kind ? { kind: wanders } : paint);
    const points = paint.stroke ?? paint.clicks ?? paint.line ?? [];
    if (paint.hover) {
      // The brush at its size first, then carried slowly over the ground for its marks to be read.
      const first = await this.at(paint.hover[0]);
      await this.view.glide(first, 500);
      await this.size(first, paint.brush ?? 15, true);
      await sleepMs(600);
      await this.drag(paint.hover, paint.wander ?? 3);
      await sleepMs(900);
    }
    await stroking?.();
    if (paint.hover && wanders !== paint.kind) await this.pick(paint.kind, paint);
    const first = await this.at(points[0]);
    await this.view.glide(first, 420);
    await this.size(first, paint.stroke ? paint.brush ?? 15 : paint.width ?? 3, !!paint.stroke);
    if (paint.stroke) {
      await safeAction(() => input.button(this.client, { button: "left", action: "press" }));
      await this.drag(points, paint.drag ?? 2.5);
      await sleepMs(250);
      await safeAction(() => input.button(this.client, { button: "left", action: "release" }));
    } else {
      for (const [index, point] of points.entries()) {
        if (index > 0) await this.view.glide(await this.at(point), points.length > 6 ? 320 : 520);
        await sleepMs(140);
        await this.tap();
        await sleepMs(260);
      }
      await sleepMs(300);
      await safeAction(() => input.key(this.client, { keyCode: KEY_ENTER }));
    }
    await this.settled();
  }

  /**
   * Open the district settings and take a choice from its list.
   */
  private async choose(knob: string, option: string) {
    await this.press(one => one === SAYS["folkways.district.knobs"]);
    const control = `folkways.district.knob.${knob}`;
    await this.point(control);
    await clickElement(this.client, { id: control });
    const picked = await this.element(id => id.startsWith("folkways.choice.option.") && id.endsWith(`.${option}`));
    await this.point(picked);
    await clickElement(this.client, { id: picked }, { scrollIntoView: true });
    await sleepMs(300);
    // Confirm is disabled when this is already the selected option.
    const confirm = (await this.shown()).find(one => one.id === "folkways.choice.confirm");
    const finish = confirm?.active ? "folkways.choice.confirm" : "folkways.choice.cancel";
    await this.point(finish);
    await clickElement(this.client, { id: finish });
    await sleepMs(300);
    await this.point("folkways.district.settings.apply");
    await clickElement(this.client, { id: "folkways.district.settings.apply" });
    await sleepMs(300);
  }

  /** Ctrl and the wheel: each notch grows the brush, or the line, by a cell on each side. */
  private async size(at: Px, wanted: number, brush: boolean) {
    for (let turn = 0; turn < 3; turn++) {
      const held = await this.client.run(DISTRICT_BRUSH, undefined);
      const now = brush ? held.brush : held.width;
      const notches = Math.round((wanted - now) / 2);
      if (notches === 0) return;
      for (let notch = 0; notch < Math.abs(notches); notch++) {
        await safeAction(() => input.scroll(this.client, { at, yOffset: Math.sign(notches), modifiers: ["ctrl"] }));
        await sleepMs(70);
      }
      await sleepMs(150);
    }
  }

  /** The pointer drawn along the cells at an even pace, a little at a time. */
  private async drag(points: Cell[], seconds: number) {
    const path = dense(points);
    const pose = await this.view.pose(path.map(this.ground));
    const at: Px[] = pose.at;
    const lengths = at.slice(1).map((point, index) => Math.hypot(point.x - at[index].x, point.y - at[index].y));
    const total = lengths.reduce((sum, one) => sum + one, 0);
    const steps = Math.max(10, Math.round(seconds * 50));
    let segment = 0, walked = 0;
    for (let step = 1; step <= steps; step++) {
      const goal = total * step / steps;
      while (segment < lengths.length - 1 && walked + lengths[segment] < goal) walked += lengths[segment++];
      const t = lengths[segment] ? Math.min(1, (goal - walked) / lengths[segment]) : 1;
      const a = at[segment], b = at[segment + 1];
      await safeAction(() => input.move(this.client, { x: a.x + (b.x - a.x) * t, y: a.y + (b.y - a.y) * t }));
      await sleepMs(14);
    }
    (this.view as any).mouse = at[at.length - 1];
  }

  /**
   * Waits for the paint to be taken: a conflict is confirmed, the card the district opens with is put away.
   */
  private async settled() {
    for (let wait = 0; wait < 40; wait++) {
      await sleepMs(200);
      const labels = (await this.widgets()).map(one => String(one.label ?? ""));
      if (labels.includes(SAYS["folkways.district.conflict.confirm"])) {
        // Held a moment, for what it asks to take down to be read.
        await sleepMs(2_400);
        await this.press(label => label === SAYS["folkways.district.conflict.confirm"]);
        continue;
      }
      const card = (await this.shown()).some(one => one.id === "folkways.district.card");
      if (card) {
        await sleepMs(900);
        await safeAction(() => input.key(this.client, { keyCode: KEY_ESCAPE }));
        await sleepMs(200);
        return;
      }
    }
  }

  private async at(cell: Cell): Promise<Px> {
    const pose = await this.view.pose([this.ground(cell)]);
    return pose.at[0];
  }

  private async shown(): Promise<any[]> {
    const elements = await softly(() => panelElements(this.client));
    return (Array.isArray(elements) ? elements : [])
      .filter((one: any) => one.id && one.width > 0 && one.height > 0 && one.displayed !== false);
  }

  private async element(match: (id: string) => boolean, timeoutMs = 8_000): Promise<string> {
    const until = Date.now() + timeoutMs;
    let seen: string[] = [];
    while (Date.now() < until) {
      seen = (await this.shown()).map(one => String(one.id));
      const found = seen.find(match);
      if (found) return found;
      await sleepMs(150);
    }
    throw new Error(`no panel element matched; saw ${JSON.stringify(seen)}`);
  }

  private async point(id: string) {
    const element = (await this.shown()).find(one => one.id === id);
    if (element) await this.view.glide({ x: element.x + element.width / 2, y: element.y + element.height / 2 }, 320);
    await sleepMs(160);
  }
}

/**
 * Polls the colony's districts until nothing waits to be printed and what their lots stand at has held for a few
 * polls: a district stays on the books as growing while some lot of it waits for good, so that alone never settles.
 * A lot not filed yet is waited for a while too, since its order is filed on the colony's next round of growth;
 * the paint itself requires ready ground.
 */
async function waitBuilt(server: any, player: string, timeoutMs = 150_000, graceMs = 40_000) {
  const begun = Date.now(), until = begun + timeoutMs;
  let quiet = 0;
  let last: any;
  let before = "";
  await sleepMs(1_500);
  while (Date.now() < until) {
    last = await runColonyTask(server, PROGRESS, { player });
    const districts = last.districts as any[];
    const now = JSON.stringify(districts.map(one => [one.kind, one.lots, one.states]));
    const pending = districts.some(one => one.generating
      || Object.keys(one.states).some(state => state !== "built" && state !== "occupied"));
    // A Clearing goes once its ground is ready.
    const clearing = districts.some(one => String(one.kind).endsWith(":groundwork"));
    const busy = Number(last.printing) > 0 || now !== before || clearing || (pending && Date.now() - begun < graceMs);
    before = now;
    quiet = busy ? 0 : quiet + 1;
    if (quiet >= 4) return last;
    await sleepMs(500);
  }
  return { ...last, timedOut: true };
}

// For each cell, the nearest within a few blocks whose column and the columns round it stand clear of trees.
const OPEN = defineTask<Record<string, any>, Record<string, any>>({
  name: "folkways.promo.districts.open",
  side: "server",
  timeoutMs: 60_000,
  source: javaTask({
    imports: ["net.minecraft.core.BlockPos", "net.minecraft.tags.BlockTags", "net.minecraft.world.level.levelgen.Heightmap"],
    body: `
var level=ctx.server().overworld();var out=new ArrayList<Object>();var cells=Args.of(ctx).list("cells");
boolean along=Args.of(ctx).flag("along",false);
for(int i=0;i<cells.size();i++){var m=(List<?>)cells.get(i);
  int x=((Number)m.get(0)).intValue(),z=((Number)m.get(1)).intValue();int bx=x,bz=z;int best=Integer.MAX_VALUE;
  // Along a straight line a click only slides along it, toward the next or the last.
  var other=(List<?>)cells.get(i+1<cells.size()?i+1:Math.max(0,i-1));
  int sx=Integer.signum(((Number)other.get(0)).intValue()-x),sz=Integer.signum(((Number)other.get(1)).intValue()-z);
  for(int dx=-4;dx<=4;dx++)for(int dz=-4;dz<=4;dz++){boolean open=true;
    if(along&&(dx*sz!=dz*sx))continue;
    for(int ex=-1;ex<=1&&open;ex++)for(int ez=-1;ez<=1&&open;ez++){int cx=x+dx+ex,cz=z+dz+ez;level.getChunk(cx>>4,cz>>4);
      var state=level.getBlockState(new BlockPos(cx,level.getHeight(Heightmap.Types.MOTION_BLOCKING,cx,cz)-1,cz));
      if(state.is(BlockTags.LOGS)||state.is(BlockTags.LEAVES))open=false;}
    if(open&&dx*dx+dz*dz<best){best=dx*dx+dz*dz;bx=x+dx;bz=z+dz;}}
  out.add(List.of(bx,bz));}
return Sync.stamp(Map.of("ok",true,"cells",out));
`,
  }),
});

// The long shot's cameras need a little more landscape beyond the far ends of its ways.
const LAND_DISTANCE = defineTask<Record<string, never>, Record<string, any>>({
  name: "folkways.promo.districts.land_distance",
  side: "server",
  source: javaTask({
    body: `
ctx.server().getPlayerList().setViewDistance(20);
return Map.of("ok",true);
`,
  }),
});

const LAND_VIEW = defineTask<Record<string, never>, Record<string, any>>({
  name: "folkways.promo.districts.land_view",
  side: "client",
  source: javaTask({
    imports: ["net.minecraft.client.Minecraft"],
    body: `
Minecraft.getInstance().options.renderDistance().set(20);
return Map.of("ok",true);
`,
  }),
});

// The chat's lines of district growth, newest first: the reasons a lot was not filed.
const REPORTS = defineTask<Record<string, any>, Record<string, any>>({
  name: "folkways.promo.districts.reports",
  side: "client",
  source: javaTask({
    imports: ["net.minecraft.client.Minecraft", "net.minecraft.client.GuiMessage"],
    body: `
var chat=Minecraft.getInstance().gui.getChat();
var field=chat.getClass().getDeclaredField("allMessages");field.setAccessible(true);
var out=new ArrayList<Object>();
for(var message:(List<GuiMessage>)field.get(chat)){var text=message.content().getString();
  if(text.contains("区划")||text.toLowerCase().contains("district"))out.add(text);if(out.size()>=20)break;}
return Map.of("lines",out);
`,
  }),
});

const COMPLETING = defineTask<Record<string, any>, Record<string, any>>({
  name: "folkways.promo.districts.completing",
  side: "client",
  source: javaTask({
    body: `
var type=Class.forName("io.github.izakyl.folkways.core.build.district.client.DistrictTool");
var field=type.getDeclaredField("TOOL");field.setAccessible(true);var tool=field.get(null);
var completing=type.getDeclaredMethod("completing");completing.setAccessible(true);
return Map.of("completing",completing.invoke(tool));
`,
  }),
});

// Each district of the colony the player acts for: whether it is still being generated, and its lots by state;
// and how many creative prints wait to be placed.
const PROGRESS = defineTask<Record<string, any>, Record<string, any>>({
  name: "folkways.promo.districts.progress",
  side: "server",
  timeoutMs: 20_000,
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.build.Buildings",
      "io.github.izakyl.folkways.core.build.DistrictGrowth",
      "io.github.izakyl.folkways.core.build.district.DistrictReach",
      "io.github.izakyl.folkways.core.build.district.Districts",
      "io.github.izakyl.folkways.core.colony.charter.CurrentColony",
      "io.github.izakyl.folkways.core.world.api.Footing",
    ],
    body: `
var player=ctx.server().getPlayerList().getPlayerByName(Args.of(ctx).string("player"));
var colony=CurrentColony.of(player).orElseThrow();var level=player.serverLevel();
var out=new ArrayList<Object>();
for(var district:Districts.all(colony)){
  var states=new HashMap<String,Object>();var roles=new HashMap<String,Object>();int lots=0,builtHomes=0,compactLots=0;var rects=new ArrayList<Object>();
  for(var lot:district.plan().lots()){var r=lot.rect();rects.add(List.of(r.x(),r.z(),r.width(),r.depth(),lot.role()));
    if(lot.role().isEmpty())continue;lots++;
    roles.merge(lot.role(),1,(a,b)->((Integer)a)+((Integer)b));
    var state=DistrictGrowth.lotState(level,colony,district,lot);
    states.merge(state,1,(a,b)->((Integer)a)+((Integer)b));
    if(lot.local()||!lot.normal().equals(net.minecraft.core.Direction.UP)){
      compactLots++;
    }else if(state.equals("built")&&(lot.role().equals("home")||lot.role().equals("small_home"))){
      builtHomes++;
    }
  }
  var progress=new HashMap<String,Object>(Map.of("kind",district.kind().toString(),"generating",DistrictGrowth.generating(colony,district.id()),
    "builtHomes",builtHomes,"compactLots",compactLots,"lots",lots,"plots",rects,"roles",roles,"states",states,
    "streets",district.plan().streets().size(),"cells",district.cells().size()));
  var approaches=new ArrayList<Object>();var missingApproaches=new ArrayList<Object>();
  for(var building:Buildings.all(colony)){
    if(!building.settings().getString("district:id").equals(district.id().toString())
        || !Set.of("home","small_home").contains(building.settings().getString("district:role"))){
      continue;
    }
    var marks=building.marks().cells();var path=marks.getOrDefault("district:approach",List.of());
    if(path.isEmpty()){
      missingApproaches.add(building.anchor().cell().toShortString());
    }else{
      var start=marks.get("district:approach_street").getFirst();
      long blocked=java.util.stream.Stream.concat(path.stream(),java.util.stream.Stream.of(start))
        .filter(at->!Footing.withFeetAt(level,at)&&!DistrictReach.onHalfStep(level,at)).count();
      approaches.add(List.of(path.getFirst().toShortString(),start.toShortString(),path.size(),blocked));
    }
  }
  progress.put("approaches",approaches);progress.put("missingApproaches",missingApproaches);
  out.add(progress);
}
var field=Class.forName("io.github.izakyl.folkways.core.build.CreativePrinting").getDeclaredField("PENDING");
field.setAccessible(true);var pending=((Map<?,?>)field.get(null)).get(ctx.server());
int printing=pending==null?0:((java.util.Collection<?>)pending).size();
return Map.of("districts",out,"printing",printing);
`,
  }),
});

// Fells the trees on the ground in each box, and lifts off it the slabs, lichen and the like this land leaves lying
// about, which a lot will not take as ground. On the more uneven style sites, also does the Clearing's grading
// and filling before the film, keeping the work to the ground about the stroke.
const TIDY = defineTask<Record<string, any>, Record<string, any>>({
  name: "folkways.promo.districts.tidy",
  side: "server",
  timeoutMs: 120_000,
  source: javaTask({
    imports: ["net.minecraft.core.BlockPos", "net.minecraft.tags.BlockTags", "net.minecraft.world.level.block.Blocks",
      "net.minecraft.world.level.levelgen.Heightmap",
      "io.github.izakyl.folkways.core.build.district.DistrictGroundwork",
      "io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell",
      "io.github.izakyl.folkways.core.build.district.SiteGround"],
    body: `
var level=ctx.server().overworld();int felled=0,lifted=0,cleared=0,filled=0;
boolean prepareGround=Args.of(ctx).flag("prepareGround",false);
String terrace=Args.of(ctx).string("terrace","");
for(var raw:Args.of(ctx).list("boxes")){var box=(List<?>)raw;
  int x0=((Number)box.get(0)).intValue(),z0=((Number)box.get(1)).intValue(),x1=((Number)box.get(2)).intValue(),z1=((Number)box.get(3)).intValue();
  for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++){
    level.getChunk(x>>4,z>>4);
    var at=new BlockPos.MutableBlockPos(x,level.getHeight(Heightmap.Types.MOTION_BLOCKING,x,z)-1,z);
    while(at.getY()>level.getMinBuildHeight()){
      var state=level.getBlockState(at);
      if(state.is(BlockTags.LOGS)||state.is(BlockTags.LEAVES)){level.setBlock(at,Blocks.AIR.defaultBlockState(),2);felled++;}
      else if(state.is(BlockTags.SLABS)||state.is(Blocks.GLOW_LICHEN)||state.is(Blocks.POINTED_DRIPSTONE)){level.setBlock(at,Blocks.AIR.defaultBlockState(),2);lifted++;}
      else break;
      at.move(0,-1,0);
    }
  }
  if(prepareGround){
    // Use the same grading, debris and water plan as the Clearing, restricted to this patch.
    var area=new HashSet<Cell>();
    for(int x=x0;x<=x1;x++){
      for(int z=z0;z<=z1;z++){
        area.add(new Cell(x,z));
      }
    }
    var settings=new DistrictGroundwork.Settings(false,true,true,true,false);
    if(!terrace.isEmpty()){
      // Make a broad terrace with filled foundations and bevelled edges, keeping the surrounding land.
      var surface=terrace.equals("sand")?Blocks.SAND:Blocks.GRASS_BLOCK;
      var soil=terrace.equals("sand")?Blocks.SANDSTONE:Blocks.DIRT;
      int[] heights=area.stream().mapToInt(c->SiteGround.groundY(level,c.x(),c.z())).sorted().toArray();
      int target=heights[heights.length/2];
      for(int x=x0-6;x<=x1+6;x++){
        for(int z=z0-6;z<=z1+6;z++){
          level.getChunk(x>>4,z>>4);
          int distance=Math.max(Math.max(x0-x,x-x1),Math.max(z0-z,z-z1));
          int feet=SiteGround.groundY(level,x,z);
          int y=distance<=0?target:Math.clamp(feet,target-distance,target+distance);
          if(distance>0&&y==feet){continue;}
          for(int up=level.getHeight(Heightmap.Types.MOTION_BLOCKING,x,z)-1;up>=y;up--){
            level.setBlock(new BlockPos(x,up,z),Blocks.AIR.defaultBlockState(),2);
          }
          for(int down=y-1;down>=level.getMinBuildHeight();down--){
            var at=new BlockPos(x,down,z);
            var state=level.getBlockState(at);
            if(down==y-1){
              level.setBlock(at,surface.defaultBlockState(),2);
            }else if(terrace.equals("sand")&&down>=y-4){
              // A sand surface can collapse when a nearby cave updates. Give it a stable sandstone base.
              level.setBlock(at,soil.defaultBlockState(),2);
            }else if(state.isSolidRender(level,at)&&state.getFluidState().isEmpty()
                &&!(state.getBlock() instanceof net.minecraft.world.level.block.FallingBlock)){
              break;
            }else{
              level.setBlock(at,soil.defaultBlockState(),2);filled++;
            }
          }
        }
      }
    }
    for(int round=0;round<12;round++){
      var flaws=DistrictGroundwork.flaws(level,area);
      if(flaws.isEmpty()){
        // A round brush can leave out the fourth neighbour of a lone bump at its edge.
        // Even those three-sided extrema, so its subset is ready as well as the full box.
        var changed=new HashMap<Cell,Integer>();
        for(var c:area){
          int y=SiteGround.groundY(level,c.x(),c.z()),higher=0,lower=0;
          for(var side:net.minecraft.core.Direction.Plane.HORIZONTAL){
            var next=c.move(side);
            if(!area.contains(next)){continue;}
            int other=SiteGround.groundY(level,next.x(),next.z());
            if(other>y){higher++;}
            if(other<y){lower++;}
          }
          if(higher>=3){changed.put(c,y);}
          if(lower>=3){changed.put(c,y-2);}
        }
        if(changed.isEmpty()){
          break;
        }
        for(var entry:changed.entrySet()){
          var c=entry.getKey();
          int y=SiteGround.groundY(level,c.x(),c.z()),wanted=entry.getValue();
          var at=new BlockPos(c.x(),y-1,c.z());
          if(wanted<y-1){
            level.setBlock(at,Blocks.AIR.defaultBlockState(),2);cleared++;
          }else{
            level.setBlock(at.above(),Blocks.DIRT.defaultBlockState(),2);filled++;
          }
        }
      }
      // Modded terrain leaves occasional natural rock stacks and unsupported blocks that the Clearing
      // deliberately does not remove (they could be a player building). These sites are uninhabited.
      for(var entry:flaws.entrySet()){
        if(!Set.of("debris","tree").contains(entry.getValue().key())){continue;}
        var c=entry.getKey();
        int y=SiteGround.groundY(level,c.x(),c.z());
        for(int up=level.getHeight(Heightmap.Types.MOTION_BLOCKING,c.x(),c.z())-1;up>=y;up--){
          level.setBlock(new BlockPos(c.x(),up,c.z()),Blocks.AIR.defaultBlockState(),2);
        }
        var at=new BlockPos(c.x(),y-1,c.z());
        level.setBlock(at,Blocks.DIRT.defaultBlockState(),2);
        for(var under=at.below();under.getY()>level.getMinBuildHeight()
            &&!level.getBlockState(under).isSolidRender(level,under);under=under.below()){
          level.setBlock(under,Blocks.DIRT.defaultBlockState(),2);filled++;
        }
      }
      var plan=DistrictGroundwork.plan(level,area,settings,at->false);
      for(var at:plan.clear()){
        level.setBlock(at,Blocks.AIR.defaultBlockState(),2);cleared++;
      }
      for(var at:plan.fill().stream().sorted(Comparator.comparingInt(BlockPos::getY)).toList()){
        level.setBlock(at,Blocks.DIRT.defaultBlockState(),2);filled++;
      }
    }
  }
}
return Sync.stamp(Map.of("ok",true,"felled",felled,"lifted",lifted,"cleared",cleared,"filled",filled));
`,
  }),
});
