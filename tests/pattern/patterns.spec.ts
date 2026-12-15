import { launchPair, type E2EPair } from "../shared/harness/pair";
import { expect, test } from "@playwright/test";
import { camera, defineTask, screen, type TaskTemplate } from "@izakyl/blockwright-minecraft";
import { cameraLookingAt } from "@izakyl/blockwright-minecraft/internal";
import { readdirSync, readFileSync } from "node:fs";
import { VisualRun } from "../shared/capture/visual-kit";
import { outPath, tracePath } from "../shared/harness/out-paths";
import { seededOffThreadServer } from "../shared/harness/mod-settings";
import { BUDGET } from "../shared/harness/budgets";
import { frames, tryCommand } from "../shared/harness/bw-helpers";
import { newRunId } from "../shared/harness/run-id";

type Vec = { x: number; y: number; z: number };

type View = { name: string; position: Vec; target: Vec; fov?: number; subject: string; orthographic?: boolean; orthographicHalfHeight?: number };

type Gallery = {
  pattern: string;
  task: TaskTemplate<Record<string, any>, any>;
  args: () => Record<string, any>;
  stand: string;
  forceload: string;
  before?: string[];
  check?: (value: any) => void;
  verify?: (pair: E2EPair, value: any) => Promise<void>;
  views: (value: any) => View[];
};

const PATTERNS = "mods/vanilla/src/main/resources/data/folkways_vanilla/folkways/pattern";
const CAMERA = "tests/pattern/galleries/arch-bridge/CameraSetup.java";
const SETTLE_MS = 5_000;

// Pins the render distance and pushes the fog out, so every shot sees the whole gallery.
const CAMERA_SETUP = defineTask<void, unknown>({
  name: "folkways.visual.camera-setup",
  side: "client",
  timeoutMs: 20_000,
  source: readFileSync(CAMERA, "utf8"),
});

const GABLE_CAMERA = defineTask<{ action: "on" | "off"; halfHeight?: number }, { frames: number }>({
  name: "folkways.visual.hui-gable-camera",
  side: "client",
  timeoutMs: 20_000,
  source: readFileSync("tests/pattern/galleries/cottage-hui/GableCamera.java", "utf8"),
});

/** A gallery's Java file (class Task) as a server task that lays the gallery out and answers its report. */
const galleryTask = (pattern: string, java: string) => defineTask<Record<string, any>, any>({
  name: `folkways.visual.gallery.${pattern.replace(/[_/]/g, "-")}`,
  side: "server",
  timeoutMs: 180_000,
  source: /-(hui|timber|jp|med|nordic|desert|tropical)\//.test(java) && java.endsWith("Gallery.java")
    ? readFileSync(java, "utf8").trimEnd().slice(0, -1)
      + readFileSync("tests/pattern/galleries/GalleryBuilding.java", "utf8") + "}"
    : readFileSync(java, "utf8"),
});

const star = (name: string) => readFileSync(`${PATTERNS}/${name}.star`, "utf8");
const json = (file: string) => JSON.parse(readFileSync(file, "utf8"));
const v = (x: number, y: number, z: number): Vec => ({ x, y, z });
const view = (name: string, position: Vec, target: Vec, subject: string, fov?: number): View =>
  ({ name, position, target, subject, fov });

const townBuilding = (pattern: string) =>
  /\/(cottage|house|shop|workshop|tavern|granary|well|chapel|shrine)$/.test(pattern);

function slopeViews(slope: { corner: number[]; size: number[] }): View[] {
  const [x, y, z] = slope.corner;
  const [width, height, depth] = slope.size;
  const center = v(x + width / 2, y + height / 2, z + depth / 2);
  const distance = Math.max(width, depth, height) * 1.25;
  return [
    view("slope", v(center.x - distance, center.y + distance / 2, center.z + distance), center,
      "Default building on stepped ground: entrance, bank and foundation", 55),
    view("slope-side", v(center.x - distance, y + Math.max(4, height / 5), center.z + distance / 3),
      v(center.x, y + height / 3, center.z), "Downhill elevation: footing meeting the slope", 55),
  ];
}

// HousingRooms now grades habitability by tier rather than the former PRIVATE/COMFORTABLE categories.
function verifyRooms(beds: number[]): Gallery["verify"] {
  return async ({ server }, value) => {
    const grades = await server.run(galleryTask("town_rooms",
      "tests/pattern/galleries/GalleryRooms.java"), { houses: value.houses });
    expect(grades.map((room: any) => room.beds), JSON.stringify(grades)).toEqual(beds);
    for (const room of grades) {
      expect(room.grades, JSON.stringify(room)).toHaveLength(room.beds);
      for (const grade of room.grades) {
        expect(grade, JSON.stringify(room)).toBeGreaterThanOrEqual(1);
      }
    }
    await tryCommand(server, "time set 5000");
    await new Promise((resolve) => setTimeout(resolve, 2_000));
  };
}

function mineViews(value: any): View[] {
  const surface: number = value.surface;
  const [rx0, , rz0, rx1, , rz1] = value.rock as number[];
  const inside = (p: Vec): Vec => ({
    x: Math.min(rx1 - 2, Math.max(rx0 + 2, p.x)),
    y: Math.min(surface - 5, p.y),
    z: Math.min(rz1 - 2, Math.max(rz0 + 2, p.z)),
  });
  const views: View[] = [
    view("overview", v(0, surface + 34, 74), v(0, surface, 0), "Two mine heads side by side: the default spruce headframe on the iron layer (left), an oak headframe on the copper layer (right)", 60),
  ];
  for (const mine of value.mines) {
    const [mx0, my0, mz0, mx1, , mz1] = mine.mouth as number[];
    const mouth = v((mx0 + mx1) / 2, surface + 2, (mz0 + mz1) / 2);
    const [dx0, dy0, dz0, dx1, , dz1] = mine.dug as number[];
    const middle = v((dx0 + dx1) / 2, dy0 + 1, (dz0 + dz1) / 2);
    const half = Math.max(dx1 - dx0, dz1 - dz0) / 2;
    const toward = { x: Math.sign(-middle.x) || 1, z: Math.sign(middle.z - mouth.z) || 1 };
    views.push(
      view(`${mine.name}-headframe`, v(mouth.x + 11, surface + 8, mouth.z + 13), mouth,
        `${mine.name} mine head: headframe, fence, eaves and hanging lanterns, everything above ground`, 55),
      view(`${mine.name}-xray-plan`, inside(v(middle.x + 0.5, surface - 5, middle.z + 0.5)), v(middle.x + 0.5, dy0, middle.z + 1),
        `${mine.name} x-ray top-down (camera inside the rock): plan of the spiral stair shaft, the bottom main drift and the side drifts`, 90),
      view(`${mine.name}-xray-oblique`,
        inside(v(middle.x + toward.x * (half + 10), dy0 + half + 12, middle.z + toward.z * (half + 10))), middle,
        `${mine.name} x-ray oblique: stairs winding down from the shaft top, posts and beams on each stretch, lanterns and chased-out veins`, 70),
      view(`${mine.name}-xray-shaft`, inside(v(mouth.x - 14, my0 - 6, mouth.z - 14)), v(mouth.x, my0 - 16, mouth.z),
        `${mine.name} x-ray of the shaft: a 24-block spiral stair loop, corner landings and supports`, 70),
    );
  }
  return views;
}

const CAMPS = "mods/hostile_camps/src/main/resources/data/folkways_hostile_camps/folkways";
const CAMP_STYLES = ["bandit_camp", "snow_trapper", "desert_nomad", "swamp_stilts",
  "raider_dock", "undead_ruin", "mountain_mine"];

function campGalleryArgs(): Record<string, string> {
  const args: Record<string, string> = { kit: readFileSync(`${CAMPS}/pattern/camp/kit.star`, "utf8") };
  for (const [row, style] of CAMP_STYLES.entries()) {
    const definition = json(`${CAMPS}/camp/${style}.json`);
    const ids: string[] = definition.stages.flatMap((stage: any) =>
      stage.draws.map((draw: any) => draw.pool[0].pattern));
    for (const [column, id] of ids.entries()) {
      const index = row * 4 + column;
      args[`id${index}`] = id;
      args[`source${index}`] = readFileSync(`${CAMPS}/pattern/${id.split(":")[1]}.star`, "utf8");
    }
  }
  return args;
}

const GALLERIES: Gallery[] = [
  ...["district_road", "district_wall", "district_gate"].map((pattern): Gallery => ({
    pattern,
    task: galleryTask(pattern, "tests/pattern/galleries/district/DistrictGallery.java"),
    args: () => ({ name: pattern, source: star(pattern) }),
    stand: "0 30 0",
    forceload: "-32 -32 32 32",
    views: () => [
      view("overview", v(19, 19, 23), v(0, 1, 0), `${pattern}: overview`, 55),
      view("side", v(-17, 5, 16), v(0, 1, 0), `${pattern}: ground-level elevation`, 55),
    ],
  })),
  ...["district_field_fence", "district_field_gate"].map((pattern): Gallery => ({
    pattern,
    task: galleryTask(pattern, "tests/pattern/galleries/field-fence/FieldFenceGallery.java"),
    args: () => ({}),
    stand: "-10 40 0",
    forceload: "-64 -48 64 48",
    // Creative prints the road and both fences after painting; give the queued prints time to land.
    verify: async () => {
      await new Promise((resolve) => setTimeout(resolve, 25_000));
    },
    views: () => pattern === "district_field_fence" ? [
      view("overview", v(10, 40, 40), v(-10, 2, -2), "Farm, forestry and off-road farm with fences", 60),
      view("farm", v(-2, 16, -32), v(-23, 2, -12), "Wheat farm fence from the far side, round its notch", 60),
      view("forestry", v(-34, 12, 30), v(-12, 2, 12), "Spruce forestry fence over the slope", 60),
      view("potatoes", v(44, 18, -2), v(27, 6, -16), "Off-road potato farm: stone posts and one gate", 60),
    ] : [
      view("farm-gate", v(-19, 7, 0), v(-23, 3, -3), "Farm gate onto the road", 60),
      view("forestry-gate", v(1, 7, 0), v(-3, 3, 3), "Forestry gate onto the road", 60),
      view("potato-gate", v(22, 12, 2), v(27, 6, -8), "Off-road farm gate facing the road", 55),
    ],
  })),
  ...[
    { pattern: "district_ceiling_transition", center: v(0, 7, -1), subject: "Overhang and suspended transition" },
    { pattern: "district_cliff_ladder", center: v(0, 5, 0), subject: "Ladder from the valley to the upper cliff" },
    { pattern: "district_cliff_transition", center: v(0, 5, -1), subject: "Cliff-edge transition from the raised bank" },
    { pattern: "district_suspension_bridge", center: v(0, 6, -1), subject: "Suspended deck across a ravine" },
    { pattern: "district_switchback_stair", center: v(0, 7, 1), subject: "Two climbing traverses and the turning landing" },
    { pattern: "district_terrace", center: v(0, 4, 0), subject: "Level district plot filled over a natural slope" },
    { pattern: "district_wall_walkway", center: v(0, 6, -1), subject: "Stone deck and timber braces on the cliff" },
    { pattern: "mounted_cottage", center: v(0, 8, 1), subject: "Cottage attached to the cliff by timber supports" },
  ].map(({ pattern, center, subject }): Gallery => ({
    pattern,
    task: galleryTask(pattern, "tests/pattern/galleries/district/MountedGallery.java"),
    args: () => ({ name: pattern, source: star(pattern) }),
    stand: "0 30 0",
    forceload: "-32 -32 32 32",
    views: () => [
      view("overview", v(17, center.y + 8, 27), center, subject, 60),
      view("side", v(-13, center.y + 1, 15), center, `${subject}: closer elevation`, 60),
    ],
  })),
  {
    pattern: "camp/styles",
    task: galleryTask("camp/styles", "tests/pattern/galleries/camp-styles/CampGallery.java"),
    args: campGalleryArgs,
    stand: "0 30 0",
    forceload: "-48 -80 48 80",
    views: (value) => [
      view("overview", v(-1, value.surface + 83, 0), v(-1, value.surface, 0.1),
        "All seven camp styles, from shelters through yards and towers to keeps", 80),
      ...CAMP_STYLES.map((style, row) => {
        const z = -54 + row * 18 + 3;
        return {
          ...view(style, v(-1, value.surface + 32, z + 23), v(-1, value.surface + 3, z),
            `${style}: early shelter, mid-stage enclosure and lookout, late keep`, 75),
          orthographic: true, orthographicHalfHeight: 17,
        };
      }),
    ],
  },
  {
    pattern: "arcade",
    task: galleryTask("arcade", "tests/pattern/galleries/arcade/ArcadeGallery.java"),
    args: () => ({ arcade: star("arcade") }),
    stand: "0 40 0",
    forceload: "-80 -80 80 80",
    check: (value) => {
      const arcades: any[] = value.arcades;
      const refused = arcades.filter((one) => one.refused);
      expect(refused, `arcade: some arcades were not drawn ${JSON.stringify(refused)}`).toEqual([]);
      for (const one of arcades) {
        expect(one.reports.framed, `arcade ${one.points}: the dressing phase saw ${one.reports.framed} of`
          + ` ${one.reports.bays} bays`).toBe(one.reports.bays);
      }
      expect(arcades[0].reports.lamps ?? 0, "arcade with lights and railing set no lamp").toBeGreaterThan(0);
    },
    views: () => [
      view("overview", v(0, 70, 80), v(-5, 8, -5), "Arcade overview: four arcades over hills", 60),
      view("straight-side", v(-40, 16, -34), v(-40, 8, -48), "Straight arcade side: bays stepping down the slope", 70),
      view("straight-walk", v(-36, 9, -48), v(-20, 6, -48), "Walking down the arcade: ramps between bays, lanterns on the railing", 80),
      view("bend", v(-34, 30, 10), v(-12, 12, -12), "Bend climbing a hill, a pavilion at the turn", 70),
      view("bend-pavilion", v(-4, 16, -20), v(-12, 12, -12), "Pavilion at the bend: hipped roof over four posts", 70),
      view("zigzag", v(30, 30, -8), v(36, 10, -30), "Zigzag with a cornerwise stretch, shed roofs, open sides", 75),
      view("wide", v(30, 22, 50), v(40, 10, 34), "Wide arcade up a long slope", 75),
      view("wide-inside", v(22, 15, 24), v(40, 10, 33), "Inside the wide arcade", 80),
    ],
  },
  {
    pattern: "arch_bridge",
    task: galleryTask("arch_bridge", "tests/pattern/galleries/arch-bridge/BridgeGallery.java"),
    args: () => ({ source: star("arch_bridge") }),
    stand: "0 25 8",
    forceload: "-64 -64 64 64",
    before: [
      "fill -48 -3 -38 48 -1 54 minecraft:stone",
      "fill -48 0 -38 48 0 54 minecraft:water",
      ...[1, 4, 7, 10, 13, 16].map((y) => `fill -48 ${y} -38 48 ${y + 2} 54 minecraft:air`),
    ],
    views: () => {
      const { position, target } = json("tests/pattern/galleries/arch-bridge/camera.json");
      return [
        view("gallery", position, target, "Arch bridge overview: samples of each span, material and abutment laid out over water", 55),
        view("sandstone-detail", v(26, 13, 18), v(20, 6, -4), "Sandstone arch bridge close-up: where arch, deck and railing meet", 50),
        view("straight-side", v(18, 11, -49), v(18, 5, -22), "Straight bridge side: the arch profile", 55),
        view("straight-entry", v(-8, 11, -13), v(17, 5, -22), "Straight bridge approach: stepping from the bank onto the deck", 55),
      ];
    },
  },
  {
    pattern: "desert/cottage",
    task: galleryTask("desert/cottage", "tests/pattern/galleries/cottage-desert/CottageGallery.java"),
    args: () => ({ source: star("desert/cottage") }),
    stand: "0 24 20",
    forceload: "-64 -24 64 32",
    before: ["time set 18000"],
    verify: verifyRooms([1, 2, 4]),
    views: () => [
      view("overview", v(0, 35, 70), v(0, 4, 0), "Adobe cottages for one, two and four occupants", 65),
      view("exterior", v(-38, 14, 22), v(-48, 8, 0), "Adobe walls and shaded entrance", 51),
      view("front-left", v(60, 15.5, 27), v(48, 7.0, 0.5), "Adobe cottage: flat terrace and narrow windows", 42),
      {
        ...view("gable-side", v(90, 8, 0.5), v(48, 8, 0.5), "Adobe cottage: orthographic side elevation", 30),
        orthographic: true,
      },
      view("rear", v(-12, 12, -22), v(0, 7, 0), "Rear roof access", 55),
      view("interior", v(-3, 3.7, 3), v(1, 2.5, -2), "Two-resident bedroom, looking in from the entrance", 80),
      view("four-interior", v(45, 3.7, 3), v(49, 2.5, -2), "Four-resident bedroom", 80),
    ],
  },
  {
    pattern: "hui/cottage",
    task: galleryTask("hui/cottage", "tests/pattern/galleries/cottage-hui/CottageGallery.java"),
    args: () => ({ source: star("hui/cottage") }),
    stand: "0 24 20",
    forceload: "-64 -24 64 32",
    before: ["time set 18000"],
    verify: verifyRooms([1, 2, 4]),
    views: () => [
      view("overview", v(0, 35, 70), v(0, 4, 0), "Huizhou cottages for one, two and four occupants", 65),
      view("exterior", v(-38, 14, 22), v(-48, 8, 0), "White walls, dark roof and stepped gable fire walls", 51),
      view("front-left", v(60, 15.5, 27), v(48, 7.0, 0.5), "Huizhou cottage: front and right gable", 42),
      {
        ...view("gable-side", v(90, 8, 0.5), v(48, 8, 0.5), "Huizhou cottage: orthographic gable elevation", 30),
        orthographic: true,
      },
      view("rear", v(-12, 12, -22), v(0, 7, 0), "Rear and stepped gable", 55),
      view("interior", v(-3, 3.7, 3), v(1, 2.5, -2), "Two-resident bedroom, looking in from the entrance", 80),
      view("four-interior", v(45, 3.7, 3), v(49, 2.5, -2), "Four-resident bedroom", 80),
    ],
  },
  {
    pattern: "desert/house",
    task: galleryTask("desert/house", "tests/pattern/galleries/house-desert/HouseGallery.java"),
    args: () => ({ source: star("desert/house") }),
    stand: "0 24 20",
    forceload: "-64 -24 64 32",
    before: ["time set 18000"],
    verify: verifyRooms([2, 4]),
    views: () => [
      view("front-left", v(-62, 19, 32), v(-48, 10, 0), "Stepped adobe residence", 47),
      { ...view("side", v(90, 11, 0.5), v(48, 11, 0.5), "Orthographic elevation", 30), orthographic: true },
      view("hall", v(44, 3.7, 4), v(50, 2.5, -2), "Ground-floor hall", 80),
      view("bedroom", v(44, 9.7, 1), v(50, 8.5, -4), "Upper bedroom", 80),
      view("overview", v(0, 35, 70), v(0, 7, 0), "Two stepped adobe houses", 65),
    ],
  },
  {
    pattern: "hui/house",
    task: galleryTask("hui/house", "tests/pattern/galleries/house-hui/HouseGallery.java"),
    args: () => ({ source: star("hui/house") }),
    stand: "0 24 20",
    forceload: "-64 -24 64 32",
    before: ["time set 18000"],
    verify: verifyRooms([2, 4]),
    views: () => [
      view("front-left", v(-62, 19, 32), v(-48, 10, 0), "Two-storey residence", 47),
      { ...view("gable-side", v(90, 11, 0.5), v(48, 11, 0.5), "Orthographic elevation", 30), orthographic: true },
      view("hall", v(44, 3.7, 4), v(50, 2.5, -2), "Ground-floor hall", 80),
      view("bedroom", v(44, 8.7, 4), v(50, 7.5, -2), "Upper bedroom", 80),
      view("landing", v(48, 8.7, 1), v(43, 8, 4), "Bedroom entrance and ladder landing", 80),
    ],
  },
  {
    pattern: "desert/workshop",
    task: galleryTask("desert/workshop", "tests/pattern/galleries/workshop-desert/WorkshopGallery.java"),
    args: () => ({ source: star("desert/workshop") }),
    stand: "0 24 20",
    forceload: "-64 -24 64 32",
    check: (value) => {
      for (const block of ["crafting_table", "furnace", "anvil", "stonecutter", "barrel"]) {
        expect(value.counts[block], block).toBeGreaterThan(0);
      }
      expect(value.counts.red_bed ?? 0).toBe(0);
    },
    before: ["time set 18000"],
    verify: async ({ server }) => {
      const room = await server.run(galleryTask("desert_workshop_room",
        "tests/pattern/galleries/workshop-desert/RoomCheck.java"), {});
      expect(room.light, JSON.stringify(room)).toBeGreaterThanOrEqual(8);
      expect(room.roofed).toBe(165);
      expect(room.doors).toBe(6);
      await tryCommand(server, "time set 5000");
      await new Promise((resolve) => setTimeout(resolve, 2_000));
    },
    views: () => [
      view("front-left", v(-16, 15, 32), v(0, 7, 0), "Adobe workshop arcade", 47),
      { ...view("side", v(42, 8, 0.5), v(0, 8, 0.5), "Orthographic elevation", 30), orthographic: true },
      view("interior", v(-4, 3.7, 4), v(2, 2.5, -4), "Workshop stations", 80),
    ],
  },
  {
    pattern: "hui/workshop",
    task: galleryTask("hui/workshop", "tests/pattern/galleries/workshop-hui/WorkshopGallery.java"),
    args: () => ({ source: star("hui/workshop") }),
    stand: "0 24 20",
    forceload: "-64 -24 64 32",
    check: (value) => {
      for (const block of ["crafting_table", "furnace", "anvil", "stonecutter", "barrel"]) {
        expect(value.counts[block], block).toBeGreaterThan(0);
      }
      expect(value.counts.red_bed ?? 0).toBe(0);
    },
    before: ["time set 18000"],
    verify: async ({ server }) => {
      const room = await server.run(galleryTask("hui_workshop_room",
        "tests/pattern/galleries/workshop-hui/RoomCheck.java"), {});
      expect(room.light, JSON.stringify(room)).toBeGreaterThanOrEqual(8);
      expect(room.roofed).toBe(165);
      expect(room.doors).toBe(6);
      await tryCommand(server, "time set 5000");
      await new Promise((resolve) => setTimeout(resolve, 2_000));
    },
    views: () => [
      view("front-left", v(-16, 15, 32), v(0, 7, 0), "Workshop facade", 47),
      { ...view("gable-side", v(42, 8, 0.5), v(0, 8, 0.5), "Orthographic elevation", 30), orthographic: true },
      view("interior", v(-4, 3.7, 4), v(2, 2.5, -4), "Workshop stations", 80),
    ],
  },
  {
    pattern: "desert/tavern",
    task: galleryTask("desert/tavern", "tests/pattern/galleries/tavern-desert/TavernGallery.java"),
    args: () => ({ source: star("desert/tavern") }),
    stand: "0 24 20",
    forceload: "-64 -24 64 32",
    views: () => [
      view("front-left", v(-16, 19, 34), v(0, 10, 0), "Adobe caravan tavern", 49),
      { ...view("side", v(42, 11, 0.5), v(0, 11, 0.5), "Orthographic elevation", 30), orthographic: true },
      view("interior", v(-5, 3.7, 4), v(3, 2.5, -4), "Dining hall and kitchen", 80),
      view("roof", v(13, 18, 18), v(0, 9, 2), "Roof pergola and terrace", 55),
    ],
  },
  {
    pattern: "desert/shop",
    task: galleryTask("desert/shop", "tests/pattern/galleries/shop-desert/ShopGallery.java"),
    args: () => ({ source: star("desert/shop") }),
    stand: "0 24 20",
    forceload: "-64 -24 64 32",
    before: ["time set 18000"],
    verify: verifyRooms([1, 2]),
    views: () => [
      view("front-left", v(-62, 15, 27), v(-48, 7, 0), "Shaded bazaar facade", 47),
      { ...view("side", v(90, 8, 0.5), v(48, 8, 0.5), "Orthographic elevation", 30), orthographic: true },
      view("interior", v(44, 3.7, 4), v(52, 2.5, 2), "Counter and shelves", 80),
      view("bedroom", v(44, 3.7, -2), v(50, 2.5, -4), "Separate rear bedroom", 80),
      view("partition", v(45, 3.7, -3), v(48, 2.5, 1), "Closed bedroom door", 78),
    ],
  },
  {
    pattern: "hui/tavern",
    task: galleryTask("hui/tavern", "tests/pattern/galleries/tavern-hui/TavernGallery.java"),
    args: () => ({ source: star("hui/tavern") }),
    stand: "0 24 20",
    forceload: "-64 -24 64 32",
    views: () => [
      view("front-left", v(-16, 19, 34), v(0, 10, 0), "Tavern facade", 49),
      { ...view("gable-side", v(42, 11, 0.5), v(0, 11, 0.5), "Orthographic elevation", 30), orthographic: true },
      view("interior", v(-5, 3.7, 4), v(3, 2.5, -4), "Dining hall and kitchen", 80),
      view("upper", v(4, 9.7, 4), v(1, 8.5, -4), "Upstairs private dining room", 80),
    ],
  },
  {
    pattern: "hui/shop",
    task: galleryTask("hui/shop", "tests/pattern/galleries/shop-hui/ShopGallery.java"),
    args: () => ({ source: star("hui/shop") }),
    stand: "0 24 20",
    forceload: "-64 -24 64 32",
    before: ["time set 18000"],
    verify: verifyRooms([1, 2]),
    views: () => [
      view("front-left", v(-62, 15, 27), v(-48, 7, 0), "Shop-house facade", 47),
      { ...view("gable-side", v(90, 8, 0.5), v(48, 8, 0.5), "Orthographic elevation", 30), orthographic: true },
      view("interior", v(44, 3.7, 4), v(52, 2.5, 2), "Counter and shelves", 80),
      view("bedroom", v(44, 3.7, -2), v(50, 2.5, -4), "Separate rear bedroom", 80),
      view("partition", v(45, 3.7, -3), v(48, 2.5, 1), "Closed bedroom door", 78),
    ],
  },
  {
    pattern: "desert/granary",
    task: galleryTask("desert/granary", "tests/pattern/galleries/granary-desert/GranaryGallery.java"),
    args: () => ({ source: star("desert/granary") }),
    stand: "0 24 20",
    forceload: "-64 -24 64 32",
    before: ["time set 18000"],
    check: (value) => {
      expect(value.counts.chest).toBe(10);
      expect(value.counts.barrel).toBe(10);
    },
    verify: async ({ server }) => {
      const room = await server.run(galleryTask("desert_granary_room",
        "tests/pattern/galleries/granary-desert/RoomCheck.java"), {});
      expect(room.light, JSON.stringify(room)).toBeGreaterThanOrEqual(8);
      expect(room.roofed).toBe(121);
      expect(room.doors).toBe(2);
      await tryCommand(server, "time set 5000");
      await new Promise((resolve) => setTimeout(resolve, 2_000));
    },
    views: () => [
      view("front-left", v(-14, 17, 30), v(0, 8, 0), "Adobe raised granary", 47),
      { ...view("side", v(42, 9, 0.5), v(0, 9, 0.5), "Orthographic elevation", 30), orthographic: true },
      view("interior", v(0, 4.7, 4), v(0, 3.5, -4), "Storage rows and aisles", 80),
    ],
  },
  {
    pattern: "hui/granary",
    task: galleryTask("hui/granary", "tests/pattern/galleries/granary-hui/GranaryGallery.java"),
    args: () => ({ source: star("hui/granary") }),
    stand: "0 24 20",
    forceload: "-64 -24 64 32",
    before: ["time set 18000"],
    check: (value) => {
      expect(value.counts.chest).toBe(10);
      expect(value.counts.barrel).toBe(10);
    },
    verify: async ({ server }) => {
      const room = await server.run(galleryTask("hui_granary_room",
        "tests/pattern/galleries/granary-hui/RoomCheck.java"), {});
      expect(room.light, JSON.stringify(room)).toBeGreaterThanOrEqual(8);
      expect(room.roofed).toBe(121);
      expect(room.doors).toBe(2);
      await tryCommand(server, "time set 5000");
      await new Promise((resolve) => setTimeout(resolve, 2_000));
    },
    views: () => [
      view("front-left", v(-14, 17, 30), v(0, 8, 0), "Raised granary", 47),
      { ...view("gable-side", v(42, 9, 0.5), v(0, 9, 0.5), "Orthographic elevation", 30), orthographic: true },
      view("interior", v(0, 4.7, 4), v(0, 3.5, -4), "Storage rows and aisles", 80),
    ],
  },
  {
    pattern: "desert/well",
    task: galleryTask("desert/well", "tests/pattern/galleries/well-desert/WellGallery.java"),
    args: () => ({ source: star("desert/well") }),
    stand: "0 24 20",
    forceload: "-64 -24 64 32",
    check: (value) => {
      expect(value.counts.water).toBeGreaterThan(0);
      expect(value.counts.stripped_acacia_log).toBeGreaterThanOrEqual(16);
    },
    views: () => [
      view("front-left", v(-9, 10, 16), v(0, 5, 0), "Adobe cistern pavilion", 48),
      { ...view("side", v(32, 6, 0.5), v(0, 6, 0.5), "Orthographic elevation", 30), orthographic: true },
    ],
  },
  {
    pattern: "hui/well",
    task: galleryTask("hui/well", "tests/pattern/galleries/well-hui/WellGallery.java"),
    args: () => ({ source: star("hui/well") }),
    stand: "0 24 20",
    forceload: "-64 -24 64 32",
    check: (value) => {
      expect(value.counts.water).toBeGreaterThan(0);
      expect(value.counts.stripped_dark_oak_log).toBeGreaterThanOrEqual(16);
    },
    views: () => [
      view("front-left", v(-9, 10, 16), v(0, 5, 0), "Four-post well pavilion", 48),
      { ...view("gable-side", v(32, 6, 0.5), v(0, 6, 0.5), "Orthographic elevation", 30), orthographic: true },
    ],
  },
  {
    pattern: "timber/cottage",
    task: galleryTask("timber/cottage", "tests/pattern/galleries/cottage-timber/CottageGallery.java"),
    args: () => ({ source: star("timber/cottage") }),
    stand: "0 24 20",
    forceload: "-64 -24 64 32",
    before: ["time set 18000"],
    verify: verifyRooms([1, 2, 4]),
    views: () => [
      view("overview", v(0, 38, 80), v(0, 8, 0), "Half-timbered cottages for one, two and four occupants", 65),
      view("front-left", v(-29, 15, 36), v(-48, 10.5, 0), "Stone ground floor, jettied timber gable, brick roof and dormer", 39),
      {
        ...view("gable-side", v(48, 11, 44), v(48, 11, 0), "Orthographic gable elevation", 30),
        orthographic: true,
      },
      view("dormer", v(74, 14, 8), v(48, 12, 0), "Brick roof, dormer and chimney", 45),
      view("upper-interior", v(1, 9, -3), v(0, 9, 4), "Timber upper storey and gable window", 80),
      view("interior", v(-3, 3.7, 3), v(1, 2.5, -2), "Two-resident bedroom", 80),
      view("four-interior", v(45, 3.7, 3), v(49, 2.5, -2), "Four-resident bedroom", 80),
    ],
  },
  {
    pattern: "timber/house",
    task: galleryTask("timber/house", "tests/pattern/galleries/house-timber/HouseGallery.java"),
    args: () => ({ source: star("timber/house") }),
    stand: "0 24 20",
    forceload: "-64 -24 64 32",
    before: ["time set 18000"],
    verify: verifyRooms([1, 2, 4]),
    views: () => [
      view("overview", v(0, 38, 80), v(0, 8, 0), "Half-timbered town houses for one, two and four occupants", 65),
      view("front-left", v(-25, 23, 44), v(-48, 13, 0), "Stone ground floor, two jettied timber storeys and steep brick roof", 39),
      {
        ...view("gable-side", v(48, 14, 50), v(48, 14, 0), "Orthographic gable elevation", 30),
        orthographic: true,
      },
      view("roof", v(74, 22, 8), v(48, 19, 0), "Brick roof, stepped gable and chimney", 45),
      view("upper-interior", v(1, 13, -3), v(0, 13, 4), "Timber upper storey and gable window", 80),
      view("interior", v(-3, 3.7, 3), v(1, 2.5, -2), "Two-resident bedroom", 80),
      view("four-interior", v(45, 3.7, 3), v(49, 2.5, -2), "Four-resident bedroom", 80),
    ],
  },
  {
    pattern: "timber/workshop",
    task: galleryTask("timber/workshop", "tests/pattern/galleries/workshop-timber/WorkshopGallery.java"),
    args: () => ({ source: star("timber/workshop") }),
    stand: "0 24 20",
    forceload: "-64 -24 64 32",
    before: ["time set 18000"],
    check: (value) => {
      for (const block of ["crafting_table", "blast_furnace", "anvil", "smithing_table", "barrel"]) {
        expect(value.counts[block], block).toBeGreaterThan(0);
      }
      expect(value.counts.red_bed ?? 0).toBe(0);
    },
    verify: async ({ server }) => {
      const room = await server.run(galleryTask("timber_workshop_room",
        "tests/pattern/galleries/workshop-timber/RoomCheck.java"), {});
      expect(room, JSON.stringify(room)).toMatchObject({ lit: true, entrance: true, beds: 0 });
      expect(room.problem).not.toBe("roof");
      expect(room.problem).not.toBe("pending");
      expect(room.area).toBeGreaterThan(0);
      expect(room.tier, JSON.stringify(room)).toBeGreaterThanOrEqual(1);
      await tryCommand(server, "time set 5000");
      await new Promise((resolve) => setTimeout(resolve, 2_000));
    },
    views: () => [
      view("front-left", v(25, 15, 29), v(0, 7, 0), "Half-timbered workshop", 45),
      { ...view("side", v(37, 7, 0), v(0, 7, 0), "Orthographic side elevation", 30),
        orthographic: true },
      view("interior", v(-3, 3.7, 3), v(1, 2.5, -3), "Ground-floor interior", 80),
    ],
  },
  {
    pattern: "timber/tavern",
    task: galleryTask("timber/tavern", "tests/pattern/galleries/tavern-timber/TavernGallery.java"),
    args: () => ({ source: star("timber/tavern") }),
    stand: "0 24 20",
    forceload: "-64 -24 64 32",
    views: () => [
      view("front-left", v(50, 19, 17), v(4, 9, 2), "Cross-gabled tavern and dining terrace", 45),
      { ...view("side", v(55, 10, 0), v(4, 10, 0), "Orthographic street elevation", 35),
        orthographic: true },
      view("interior", v(-3, 4.7, 3), v(1, 3.5, -3), "Ground-floor interior", 80),
      view("terrace", v(26, 8, 17), v(12, 3, 6), "Striped canopy and fenced outdoor dining", 65),
      view("entrance", v(22, 8, -6), v(7, 4, 0), "Double doors, covered porch and stone steps", 65),
    ],
  },
  {
    pattern: "timber/shop",
    task: galleryTask("timber/shop", "tests/pattern/galleries/shop-timber/ShopGallery.java"),
    args: () => ({ source: star("timber/shop") }),
    stand: "0 24 20",
    forceload: "-64 -24 64 32",
    before: ["time set 18000"],
    verify: verifyRooms([1, 2]),
    views: () => [
      view("front-left", v(-25, 15, 32), v(0, 8, 0), "Street shop with display windows", 45),
      { ...view("side", v(0, 8, 47), v(0, 8, 0), "Orthographic street elevation", 35),
        orthographic: true },
      view("interior", v(-5, 3.7, 2), v(3, 3, -2), "Shop counter and display windows", 80),
      view("residence", v(6, 9.7, 3), v(1, 9, -3), "Upper private dwelling", 80),
    ],
  },
  {
    pattern: "timber/chapel",
    task: galleryTask("timber/chapel", "tests/pattern/galleries/chapel-timber/ChapelGallery.java"),
    args: () => ({ source: star("timber/chapel") }),
    stand: "0 24 20",
    forceload: "-64 -24 64 32",
    views: () => [
      view("front-left", v(32, 20, 42), v(0, 14, 0), "Stone chapel with timber bell tower", 45),
      { ...view("side", v(48, 14, 0), v(0, 14, 0), "Orthographic nave elevation", 40),
        orthographic: true },
      view("interior", v(0, 4.2, 5), v(0, 3.5, -6), "Central aisle, pews and altar", 80),
      view("bell", v(8, 15.5, 22), v(0, 15.5, 6), "Open timber belfry", 35),
    ],
  },
  {
    pattern: "timber/well",
    task: galleryTask("timber/well", "tests/pattern/galleries/well-timber/WellGallery.java"),
    args: () => ({ source: star("timber/well") }),
    stand: "0 15 12",
    forceload: "-64 -24 64 32",
    views: () => [
      view("front-left", v(8, 14, 17), v(0, 5, 0), "Half-timbered well", 45),
      { ...view("side", v(25, 5, 0), v(0, 5, 0), "Orthographic side elevation", 30),
        orthographic: true },
    ],
  },
  {
    pattern: "jp/cottage",
    task: galleryTask("jp/cottage", "tests/pattern/galleries/cottage-jp/CottageGallery.java"),
    args: () => ({ source: star("jp/cottage") }),
    stand: "0 24 20",
    forceload: "-80 -48 80 64",
    before: ["time set 18000"],
    verify: verifyRooms([1, 2, 4]),
    views: () => [
      view("overview", v(0, 27, 66), v(0, 5, 0), "Japanese cottages for one, two and four occupants", 65),
      view("front-left", v(-33, 12, 29), v(-48, 7, 0), "Japanese cottage: tiled roof, timber frame and engawa", 39),
      {
        ...view("gable-side", v(48, 8, 27), v(48, 8, 0), "Japanese cottage: orthographic gable elevation", 30),
        orthographic: true,
      },
      view("interior", v(-3, 4.7, 3), v(1, 3.5, -2), "Two-resident interior", 80),
      view("four-interior", v(45, 4.7, 3), v(49, 3.5, -2), "Four-resident interior", 80),
    ],
  },
  {
    pattern: "jp/house",
    task: galleryTask("jp/house", "tests/pattern/galleries/house-jp/HouseGallery.java"),
    args: () => ({ source: star("jp/house") }),
    stand: "0 24 20",
    forceload: "-80 -48 80 64",
    before: ["time set 18000"],
    verify: verifyRooms([1, 2, 4]),
    views: () => [
      view("front-left", v(-26, 17, 38), v(-48, 9, 0), "Japanese house exterior", 42),
      {
        ...view("side", v(84, 10, 0), v(48, 10, 0), "Side elevation", 30),
        orthographic: true, orthographicHalfHeight: 11.5,
      },
      view("interior", v(-3, 9.7, 3), v(1, 8.5, -2), "Two-resident bedroom", 80),
      view("four-interior", v(45, 9.7, 3), v(49, 8.5, -2), "Four-resident bedroom", 80),
      view("hall", v(-3, 4.7, 3), v(1, 3.5, -2), "Ground-floor sitting room", 80),
    ],
  },
  {
    pattern: "jp/workshop",
    task: galleryTask("jp/workshop", "tests/pattern/galleries/workshop-jp/WorkshopGallery.java"),
    args: () => ({ source: star("jp/workshop") }),
    stand: "0 24 20",
    forceload: "-80 -48 80 64",
    before: ["time set 18000"],
    check: (value) => {
      for (const block of ["crafting_table", "furnace", "anvil", "stonecutter", "barrel"]) {
        expect(value.counts[block]).toBeGreaterThan(0);
      }
      expect(Object.keys(value.counts).filter((block) => block.endsWith("_bed"))).toEqual([]);
    },
    verify: async ({ server }) => {
      const room = await server.run(galleryTask("jp_workshop_room",
        "tests/pattern/galleries/workshop-jp/RoomCheck.java"), {});
      expect(room.light, JSON.stringify(room)).toBeGreaterThanOrEqual(8);
      expect(room.roofed).toBe(121);
      expect(room.doors).toBeGreaterThanOrEqual(2);
      await tryCommand(server, "time set 5000");
      await new Promise((resolve) => setTimeout(resolve, 2_000));
    },
    views: () => [
      view("front-left", v(15, 14, 29), v(0, 7, 0), "Japanese workshop exterior", 42),
      { ...view("side", v(30, 7, 0), v(0, 7, 0), "Side elevation", 30), orthographic: true },
      view("interior", v(-3, 4.7, 3), v(1, 3.5, -2), "Interior", 80),
    ],
  },
  {
    pattern: "jp/tavern",
    task: galleryTask("jp/tavern", "tests/pattern/galleries/tavern-jp/TavernGallery.java"),
    args: () => ({ source: star("jp/tavern") }),
    stand: "0 24 20",
    forceload: "-80 -48 80 64",
    views: () => [
      view("front-left", v(15, 14, 29), v(0, 7, 0), "Japanese tavern exterior", 42),
      { ...view("side", v(30, 7, 0), v(0, 7, 0), "Side elevation", 30), orthographic: true },
      view("interior", v(-3, 4.7, 3), v(1, 3.5, -2), "Interior", 80),
    ],
  },
  {
    pattern: "jp/shop",
    task: galleryTask("jp/shop", "tests/pattern/galleries/shop-jp/ShopGallery.java"),
    args: () => ({ source: star("jp/shop") }),
    stand: "0 24 20",
    forceload: "-64 -24 64 32",
    before: ["time set 18000"],
    verify: verifyRooms([1, 2]),
    views: () => [
      view("overview", v(63, 15, 29), v(48, 7, 0), "Machiya shopfront", 45),
      { ...view("gable-side", v(90, 8, 0.5), v(48, 8, 0.5), "Orthographic elevation", 30), orthographic: true },
      view("interior", v(44, 4.7, 4), v(52, 3.5, 2), "Counter and shelves", 80),
      view("bedroom", v(44, 4.7, -3), v(50, 3.5, -4), "Separate rear bedroom", 80),
      view("partition", v(45, 4.7, -3), v(48, 3.5, 1), "Closed bedroom door", 78),
    ],
  },
  {
    pattern: "jp/granary",
    task: galleryTask("jp/granary", "tests/pattern/galleries/granary-jp/GranaryGallery.java"),
    args: () => ({ source: star("jp/granary") }),
    stand: "0 24 20",
    forceload: "-64 -24 64 32",
    before: ["time set 18000"],
    check: (value) => {
      expect(value.counts.chest).toBe(10);
      expect(value.counts.barrel).toBe(10);
    },
    verify: async ({ server }) => {
      const room = await server.run(galleryTask("jp_granary_room",
        "tests/pattern/galleries/granary-jp/RoomCheck.java"), {});
      expect(room.light, JSON.stringify(room)).toBeGreaterThanOrEqual(8);
      expect(room.roofed).toBe(121);
      expect(room.doors).toBe(2);
      await tryCommand(server, "time set 5000");
      await new Promise((resolve) => setTimeout(resolve, 2_000));
    },
    views: () => [
      view("overview", v(-20, 19, 32), v(0, 9, 0), "Raised kura granary", 47),
      { ...view("gable-side", v(42, 9, 0.5), v(0, 9, 0.5), "Orthographic elevation", 30), orthographic: true, orthographicHalfHeight: 12 },
      view("interior", v(0, 4.7, 4), v(0, 3.5, -4), "Storage rows and aisles", 80),
    ],
  },
  {
    pattern: "jp/shrine",
    task: galleryTask("jp/shrine", "tests/pattern/galleries/shrine-jp/ShrineGallery.java"),
    args: () => ({ source: star("jp/shrine") }),
    stand: "0 24 20",
    forceload: "-64 -24 64 32",
    before: ["time set 18000"],
    verify: async ({ server }) => {
      const room = await server.run(galleryTask("jp_shrine_room",
        "tests/pattern/galleries/shrine-jp/RoomCheck.java"), {});
      expect(room.light, JSON.stringify(room)).toBeGreaterThanOrEqual(8);
      expect(room.roofed).toBe(121);
      expect(room.doors).toBe(2);
      await tryCommand(server, "time set 5000");
      await new Promise((resolve) => setTimeout(resolve, 2_000));
    },
    views: () => [
      view("overview", v(23, 16, 34), v(0, 7, 1), "Shrine and torii approach", 48),
      { ...view("side", v(40, 7, 0), v(0, 7, 0), "Shrine and gate elevation", 35),
        orthographic: true, orthographicHalfHeight: 10 },
      view("interior", v(0, 4.7, 0), v(0, 3.5, -8), "Benches and altar", 80),
      view("gate", v(8, 6, 20), v(0, 5, 9), "Vermilion torii", 45),
    ],
  },
  {
    pattern: "jp/well",
    task: galleryTask("jp/well", "tests/pattern/galleries/well-jp/WellGallery.java"),
    args: () => ({ source: star("jp/well") }),
    stand: "0 24 20",
    forceload: "-80 -48 80 64",
    views: () => [
      view("front-left", v(9, 7, 14), v(0, 2.5, 0), "Stone lantern and water basin", 38),
      { ...view("side", v(18, 3, 0), v(0, 3, 0), "Side elevation", 28), orthographic: true },
    ],
  },
  {
    pattern: "med/cottage",
    task: galleryTask("med/cottage", "tests/pattern/galleries/cottage-med/CottageGallery.java"),
    args: () => ({ source: star("med/cottage") }),
    stand: "0 24 20",
    forceload: "-80 -32 80 48",
    before: ["time set 18000"],
    verify: verifyRooms([1, 2, 4]),
    views: () => [
      view("overview", v(0, 38, 78), v(0, 5, 0), "Mediterranean cottages for one, two and four occupants", 65),
      view("front-left", v(59, 13, 24), v(48, 7, 1), "Stepped white house, sandstone stair, tiled arcade and pergola", 40),
      { ...view("gable-side", v(90, 8, 0), v(48, 8, 0), "Orthographic stair elevation", 30), orthographic: true },
      view("interior", v(-5, 3.7, 1), v(1, 2.5, -4), "Two-resident bedroom", 80),
      view("terrace", v(54, 10, 3), v(47, 8, -4), "Roof terrace and timber pergola", 75),
    ],
  },
  {
    pattern: "med/house",
    task: galleryTask("med/house", "tests/pattern/galleries/house-med/HouseGallery.java"),
    args: () => ({ source: star("med/house") }),
    stand: "0 24 20",
    forceload: "-80 -32 80 48",
    before: ["time set 18000"],
    verify: verifyRooms([2, 4]),
    views: () => [
      view("front-left", v(56, 17, 31), v(48, 7, 0), "Mediterranean house", 45),
      { ...view("gable-side", v(90, 7, 0), v(48, 7, 0), "Orthographic elevation", 30), orthographic: true },
      view("interior", v(44, 3.7, -1), v(50, 3, -6), "Interior", 80),
    ],
  },
  {
    pattern: "med/workshop",
    task: galleryTask("med/workshop", "tests/pattern/galleries/workshop-med/WorkshopGallery.java"),
    args: () => ({ source: star("med/workshop") }),
    stand: "0 24 20",
    forceload: "-80 -32 80 48",
    before: ["time set 18000"],
    check: (value) => {
      for (const block of ["crafting_table", "furnace", "loom", "barrel"]) {
        expect(value.counts[block], block).toBeGreaterThan(0);
      }
      expect(value.counts.red_bed ?? 0).toBe(0);
    },
    verify: async ({ server }) => {
      const room = await server.run(galleryTask("med_workshop_room",
        "tests/pattern/galleries/workshop-med/RoomCheck.java"), {});
      expect(room.light).toBeGreaterThanOrEqual(8);
      expect(room.roofed).toBe(91);
      expect(room.doors).toBeGreaterThan(0);
      await tryCommand(server, "time set 5000");
      await new Promise((resolve) => setTimeout(resolve, 2_000));
    },
    views: () => [
      view("front-left", v(13, 14, 25), v(0, 6, 0), "Mediterranean workshop", 45),
      { ...view("gable-side", v(42, 7, 0), v(0, 7, 0), "Orthographic elevation", 30), orthographic: true },
      view("interior", v(-4, 3.7, -1), v(2, 3, -6), "Interior", 80),
    ],
  },
  {
    pattern: "med/tavern",
    task: galleryTask("med/tavern", "tests/pattern/galleries/tavern-med/TavernGallery.java"),
    args: () => ({ source: star("med/tavern") }),
    stand: "0 24 20",
    forceload: "-80 -32 80 48",
    views: () => [
      view("front-left", v(13, 14, 25), v(0, 6, 0), "Mediterranean tavern", 45),
      { ...view("gable-side", v(42, 7, 0), v(0, 7, 0), "Orthographic elevation", 30), orthographic: true },
      view("interior", v(-4, 3.7, -1), v(2, 3, -6), "Interior", 80),
    ],
  },
  {
    pattern: "med/shop",
    task: galleryTask("med/shop", "tests/pattern/galleries/shop-med/ShopGallery.java"),
    args: () => ({ source: star("med/shop") }),
    stand: "0 24 20",
    forceload: "-64 -24 64 32",
    before: ["time set 18000"],
    verify: verifyRooms([1, 2]),
    views: () => [
      view("overview", v(65, 15, 30), v(48, 5, 0), "Mediterranean arcaded shopfront", 45),
      { ...view("gable-side", v(90, 5, 0.5), v(48, 5, 0.5), "Orthographic elevation", 30), orthographic: true },
      view("interior", v(44, 3.7, 2), v(52, 2.5, 3), "Counter and shelves", 80),
      view("bedroom", v(44, 3.7, -3), v(50, 2.5, -5), "Separate rear bedroom", 80),
      view("partition", v(48, 3.7, -5), v(48, 3, -1), "Closed bedroom door", 78),
    ],
  },
  {
    pattern: "med/granary",
    task: galleryTask("med/granary", "tests/pattern/galleries/granary-med/GranaryGallery.java"),
    args: () => ({ source: star("med/granary") }),
    stand: "0 24 20",
    forceload: "-64 -24 64 32",
    before: ["time set 18000"],
    check: (value) => {
      expect(value.counts.chest).toBe(10);
      expect(value.counts.barrel).toBe(10);
    },
    verify: async ({ server }) => {
      const room = await server.run(galleryTask("med_granary_room",
        "tests/pattern/galleries/granary-med/RoomCheck.java"), {});
      expect(room.light, JSON.stringify(room)).toBeGreaterThanOrEqual(8);
      expect(room.roofed).toBe(121);
      expect(room.doors).toBe(2);
      await tryCommand(server, "time set 5000");
      await new Promise((resolve) => setTimeout(resolve, 2_000));
    },
    views: () => [
      view("overview", v(-20, 18, 30), v(0, 7, 0), "Mediterranean masonry granary", 47),
      { ...view("gable-side", v(42, 7, 0.5), v(0, 7, 0.5), "Orthographic elevation", 30), orthographic: true, orthographicHalfHeight: 12 },
      view("interior", v(0, 4.7, 4), v(0, 3.5, -4), "Storage rows and aisles", 80),
    ],
  },
  {
    pattern: "med/chapel",
    task: galleryTask("med/chapel", "tests/pattern/galleries/chapel-med/ChapelGallery.java"),
    args: () => ({ source: star("med/chapel") }),
    stand: "0 24 20",
    forceload: "-64 -24 64 32",
    before: ["time set 18000"],
    verify: async ({ server }) => {
      const room = await server.run(galleryTask("med_chapel_room",
        "tests/pattern/galleries/chapel-med/RoomCheck.java"), {});
      expect(room.light, JSON.stringify(room)).toBeGreaterThanOrEqual(8);
      expect(room.roofed).toBe(135);
      expect(room.doors).toBe(1);
      await tryCommand(server, "time set 5000");
      await new Promise((resolve) => setTimeout(resolve, 2_000));
    },
    views: () => [
      view("overview", v(23, 21, 35), v(0, 10, 0), "Stone parish chapel with bell wall", 45),
      { ...view("side", v(45, 10, 0), v(0, 10, 0), "Orthographic nave elevation", 35),
        orthographic: true, orthographicHalfHeight: 12 },
      view("interior", v(0, 3.7, 6), v(0, 3.5, -6), "Central aisle, pews and altar", 80),
      view("bell", v(8, 15, 24), v(0, 15, 8), "Stone bell wall and cross", 45),
    ],
  },
  {
    pattern: "med/well",
    task: galleryTask("med/well", "tests/pattern/galleries/well-med/WellGallery.java"),
    args: () => ({ source: star("med/well") }),
    stand: "0 24 20",
    forceload: "-80 -32 80 48",
    views: () => [
      view("front-left", v(8, 9, 15), v(0, 5, 0), "Mediterranean well", 45),
      { ...view("gable-side", v(42, 7, 0), v(0, 7, 0), "Orthographic elevation", 30), orthographic: true },
    ],
  },
  {
    pattern: "nordic/cottage",
    task: galleryTask("nordic/cottage", "tests/pattern/galleries/cottage-nordic/CottageGallery.java"),
    args: () => ({ source: star("nordic/cottage") }),
    stand: "0 24 20",
    forceload: "-64 -24 64 32",
    before: ["time set 18000"],
    verify: verifyRooms([1, 2, 4]),
    views: () => [
      view("overview", v(0, 38, 76), v(0, 5, 0), "Nordic longhouses for one, two and four occupants", 65),
      view("front-left", v(-24, 11, 23), v(-48, 7, 0), "Nordic longhouse: entrance and long roof", 48),
      {
        ...view("gable-side", v(-48, 8.5, 48), v(-48, 8.5, 0), "Nordic longhouse: orthographic gable", 30),
        orthographic: true,
      },
      view("interior", v(-3, 3.7, 6), v(1, 2.5, -5), "Two-resident bedroom", 80),
      view("four-interior", v(45, 3.7, 6), v(49, 2.5, -5), "Four-resident bedroom", 80),
    ],
  },
  {
    pattern: "nordic/house",
    task: galleryTask("nordic/house", "tests/pattern/galleries/house-nordic/HouseGallery.java"),
    args: () => ({ source: star("nordic/house") }),
    stand: "0 24 20",
    forceload: "-64 -24 64 32",
    before: ["time set 18000"],
    verify: verifyRooms([2, 4]),
    views: () => [
      view("front-left", v(70, 20, 28), v(48, 11, 0), "Two-storey residence", 47),
      { ...view("gable-side", v(90, 11, 0.5), v(48, 11, 0.5), "Orthographic elevation", 30), orthographic: true },
      view("upper-hall", v(44, 8.7, 4), v(50, 8, -2), "Upper hall and balcony entrance", 80),
      view("bedroom", v(44, 3.7, 4), v(50, 2.5, -2), "Ground-floor bedroom", 80),
    ],
  },
  {
    pattern: "nordic/workshop",
    task: galleryTask("nordic/workshop", "tests/pattern/galleries/workshop-nordic/WorkshopGallery.java"),
    args: () => ({ source: star("nordic/workshop") }),
    stand: "0 24 20",
    forceload: "-64 -24 64 32",
    check: (value) => {
      for (const block of ["crafting_table", "furnace", "anvil", "stonecutter", "barrel"]) {
        expect(value.counts[block], block).toBeGreaterThan(0);
      }
      expect(value.counts.red_bed ?? 0).toBe(0);
    },
    before: ["time set 18000"],
    verify: async ({ server }) => {
      const report = await server.run(galleryTask("nordic_workshop_room",
        "tests/pattern/galleries/workshop-nordic/RoomCheck.java"), {});
      expect(report.room, JSON.stringify(report)).toContain("lit=true");
      expect(report.room).toContain("entrance=true");
      expect(report.problem).not.toBe("roof");
      expect(report.tier, JSON.stringify(report)).toBeGreaterThanOrEqual(1);
      await tryCommand(server, "time set 5000");
      await new Promise((resolve) => setTimeout(resolve, 2_000));
    },
    views: () => [
      view("front-left", v(16, 12, 19), v(0, 5, 0), "Workshop facade", 47),
      { ...view("gable-side", v(42, 8, 0.5), v(0, 8, 0.5), "Orthographic elevation", 30), orthographic: true },
      view("interior", v(-4, 3.7, 4), v(2, 2.5, -4), "Workshop stations", 80),
    ],
  },
  {
    pattern: "nordic/shop",
    task: galleryTask("nordic/shop", "tests/pattern/galleries/shop-nordic/ShopGallery.java"),
    args: () => ({ source: star("nordic/shop") }),
    stand: "0 24 20",
    forceload: "-64 -24 64 32",
    before: ["time set 18000"],
    verify: verifyRooms([1, 2]),
    views: () => [
      view("overview", v(70, 18, 34), v(48, 6, 0), "Nordic trading house and market deck", 45),
      { ...view("gable-side", v(90, 5, 0.5), v(48, 5, 0.5), "Orthographic elevation", 30), orthographic: true },
      view("interior", v(44, 3.7, 2), v(52, 2.5, 3), "Counter and shelves", 80),
      view("bedroom", v(44, 3.7, -3), v(50, 2.5, -5), "Separate rear bedroom", 80),
      view("partition", v(48, 3.7, -5), v(48, 3, -1), "Closed bedroom door", 78),
    ],
  },
  {
    pattern: "nordic/granary",
    task: galleryTask("nordic/granary", "tests/pattern/galleries/granary-nordic/GranaryGallery.java"),
    args: () => ({ source: star("nordic/granary") }),
    stand: "0 24 20",
    forceload: "-64 -24 64 32",
    before: ["time set 18000"],
    check: (value) => {
      expect(value.counts.chest).toBe(10);
      expect(value.counts.barrel).toBe(10);
    },
    verify: async ({ server }) => {
      const room = await server.run(galleryTask("nordic_granary_room",
        "tests/pattern/galleries/granary-nordic/RoomCheck.java"), {});
      expect(room.light, JSON.stringify(room)).toBeGreaterThanOrEqual(8);
      expect(room.roofed).toBe(81);
      expect(room.doors).toBe(1);
      await tryCommand(server, "time set 5000");
      await new Promise((resolve) => setTimeout(resolve, 2_000));
    },
    views: () => [
      view("overview", v(-20, 18, 30), v(0, 7, 0), "Raised Nordic timber granary", 47),
      { ...view("gable-side", v(42, 7, 0.5), v(0, 7, 0.5), "Orthographic elevation", 30), orthographic: true, orthographicHalfHeight: 12 },
      view("interior", v(0, 6.7, 2), v(0, 6, -4), "Storage rows and aisles", 80),
    ],
  },
  {
    pattern: "nordic/chapel",
    task: galleryTask("nordic/chapel", "tests/pattern/galleries/chapel-nordic/ChapelGallery.java"),
    args: () => ({ source: star("nordic/chapel") }),
    stand: "0 24 20",
    forceload: "-64 -24 64 32",
    before: ["time set 18000"],
    verify: async ({ server }) => {
      const room = await server.run(galleryTask("nordic_chapel_room",
        "tests/pattern/galleries/chapel-nordic/RoomCheck.java"), {});
      expect(room.light, JSON.stringify(room)).toBeGreaterThanOrEqual(8);
      expect(room.roofed).toBe(135);
      expect(room.doors).toBe(1);
      await tryCommand(server, "time set 5000");
      await new Promise((resolve) => setTimeout(resolve, 2_000));
    },
    views: () => [
      view("overview", v(24, 23, 36), v(0, 12, 0), "Nordic stave chapel with tiered roofs", 45),
      { ...view("side", v(45, 10, 0), v(0, 10, 0), "Orthographic nave elevation", 35),
        orthographic: true, orthographicHalfHeight: 15 },
      view("interior", v(0, 3.7, 6), v(0, 3.5, -6), "Central aisle, pews and altar", 80),
      view("bell", v(9, 20, 21), v(0, 19, 0), "Timber bell tower and cross", 45),
    ],
  },
  {
    pattern: "nordic/well",
    task: galleryTask("nordic/well", "tests/pattern/galleries/well-nordic/WellGallery.java"),
    args: () => ({ source: star("nordic/well") }),
    stand: "0 24 20",
    forceload: "-64 -24 64 32",
    check: (value) => {
      expect(value.counts.water).toBeGreaterThan(0);
      expect(value.counts.stripped_spruce_log).toBeGreaterThanOrEqual(16);
    },
    views: () => [
      view("front-left", v(10, 11, 15), v(0, 5, 0), "Four-post well pavilion", 48),
      { ...view("gable-side", v(32, 6, 0.5), v(0, 6, 0.5), "Orthographic elevation", 30), orthographic: true },
    ],
  },
  {
    pattern: "nordic/tavern",
    task: galleryTask("nordic/tavern", "tests/pattern/galleries/tavern-nordic/TavernGallery.java"),
    args: () => ({ source: star("nordic/tavern") }),
    stand: "0 24 20",
    forceload: "-64 -24 64 32",
    views: () => [
      view("front-left", v(25, 18, 30), v(0, 9, 0), "Feast hall", 47),
      { ...view("gable-side", v(42, 8, 0.5), v(0, 8, 0.5), "Orthographic elevation", 30), orthographic: true },
      view("interior", v(-5, 3.7, 4), v(3, 2.5, -3), "Long tables and benches", 80),
    ],
  },
  {
    pattern: "tropical/cottage",
    task: galleryTask("tropical/cottage", "tests/pattern/galleries/cottage-tropical/CottageGallery.java"),
    args: () => ({ source: star("tropical/cottage") }),
    stand: "0 24 20",
    forceload: "-80 -32 80 48",
    before: ["time set 18000"],
    verify: verifyRooms([1, 2, 4]),
    views: () => [
      view("overview", v(0, 35, 74), v(0, 7, 0), "Tropical stilt cottages for one, two and four residents", 65),
      view("front-left", v(18, 17, 31), v(0, 9, 0), "Bamboo gable, veranda and open undercroft", 45),
      view("side", v(30, 7, 0), v(0, 7, 0), "Pile foundations and stairs", 45),
      view("interior", v(-3, 7.7, 2), v(1, 7, -2), "Two-resident bedroom", 80),
    ],
  },
  {
    pattern: "tropical/house",
    task: galleryTask("tropical/house", "tests/pattern/galleries/house-tropical/HouseGallery.java"),
    args: () => ({ source: star("tropical/house") }),
    stand: "0 24 20",
    forceload: "-80 -32 80 48",
    before: ["time set 18000"],
    verify: verifyRooms([2, 4]),
    views: () => [
      view("overview", v(0, 38, 74), v(0, 10, 0), "Two-storey tropical houses on land and flooded bank", 65),
      view("front-left", v(66, 21, 34), v(48, 11, 0), "Upper balcony, steep roof and piles", 48),
      view("waterline", v(65, 4, 12), v(48, 4, 0), "Piles at the flooded bank", 65),
      view("hall", v(44, 7.7, 3), v(51, 7, -3), "Lower living hall", 80),
      view("bedroom", v(44, 12.7, 3), v(50, 12, -3), "Upper bedroom", 80),
    ],
  },
  {
    pattern: "tropical/shop",
    task: galleryTask("tropical/shop", "tests/pattern/galleries/shop-tropical/ShopGallery.java"),
    args: () => ({ source: star("tropical/shop") }),
    stand: "0 24 20",
    forceload: "-80 -32 80 48",
    before: ["time set 18000"],
    verify: verifyRooms([1, 2]),
    views: () => [
      view("overview", v(0, 34, 74), v(0, 8, 0), "Tropical shop-houses for one and two residents", 65),
      view("front-left", v(31, 16, 29), v(48, 9, 0), "Veranda market counter and striped awning", 49),
      view("counter", v(52, 7, 10), v(52, 6.5, 5), "Shop service counter", 74),
      view("interior", v(44, 6.7, 3), v(51, 6, 1), "Stock and workbench", 80),
      view("bedroom", v(44, 6.7, -2), v(50, 6, -4), "Separate rear bedroom", 80),
    ],
  },
  {
    pattern: "tropical/tavern",
    task: galleryTask("tropical/tavern", "tests/pattern/galleries/tavern-tropical/TavernGallery.java"),
    args: () => ({ source: star("tropical/tavern") }),
    stand: "0 24 20",
    forceload: "-80 -32 80 48",
    check: (value) => {
      expect(value.counts.smoker).toBeGreaterThan(0);
      expect(value.counts.barrel).toBeGreaterThan(0);
    },
    views: () => [
      view("overview", v(22, 18, 35), v(0, 9, 1), "Longhouse tavern and covered street veranda", 47),
      view("front", v(0, 9, 25), v(0, 9, 0), "Veranda, signs, doors and access stairs", 50),
      view("interior", v(-5, 7.7, 3), v(4, 7, -3), "Dining hall and kitchen", 80),
    ],
  },
  {
    pattern: "tropical/well",
    task: galleryTask("tropical/well", "tests/pattern/galleries/well-tropical/WellGallery.java"),
    args: () => ({ source: star("tropical/well") }),
    stand: "0 24 20",
    forceload: "-80 -32 80 48",
    check: (value) => {
      expect(value.counts.water).toBe(9);
      expect(value.counts.stripped_mangrove_log).toBeGreaterThanOrEqual(24);
    },
    views: () => [
      view("overview", v(12, 13, 19), v(0, 7, 0), "Raised well pavilion and hipped bamboo roof", 48),
      view("side", v(17, 5, 2), v(0, 5, 0), "Water pavilion piles and tie beams", 50),
      view("basin", v(0, 6.5, 4), v(0, 4, -1), "Lined cistern and suspended chain", 80),
    ],
  },
  {
    pattern: "tropical/workshop",
    task: galleryTask("tropical/workshop", "tests/pattern/galleries/workshop-tropical/WorkshopGallery.java"),
    args: () => ({ source: star("tropical/workshop") }),
    stand: "0 24 20",
    forceload: "-80 -32 80 48",
    before: ["time set 18000"],
    check: (value) => {
      for (const block of ["crafting_table", "furnace", "anvil", "stonecutter", "loom", "barrel"]) {
        expect(value.counts[block], block).toBeGreaterThan(0);
      }
      expect(value.counts.red_bed ?? 0).toBe(0);
    },
    verify: async ({ server }) => {
      const room = await server.run(galleryTask("tropical_workshop_room",
        "tests/pattern/galleries/workshop-tropical/RoomCheck.java"), {});
      expect(room.light, JSON.stringify(room)).toBeGreaterThanOrEqual(8);
      expect(room.roofed).toBe(91);
      expect(room.doors).toBe(3);
      await tryCommand(server, "time set 5000");
      await new Promise((resolve) => setTimeout(resolve, 2_000));
    },
    views: () => [
      view("overview", v(20, 15, 32), v(0, 8, 0), "Stilt workshop with a separate loading canopy", 47),
      view("slope", v(20, 4, 9), v(0, 4, 0), "Piles following the dry slope", 55),
      view("interior", v(-5, 6.7, 2), v(4, 6, -3), "Workstations and lit work floor", 80),
    ],
  },
  {
    pattern: "tropical/granary",
    task: galleryTask("tropical/granary", "tests/pattern/galleries/granary-tropical/GranaryGallery.java"),
    args: () => ({ source: star("tropical/granary") }),
    stand: "0 24 20",
    forceload: "-80 -32 80 48",
    before: ["time set 18000"],
    check: (value) => {
      expect(value.counts.chest).toBe(10);
      expect(value.counts.barrel).toBe(10);
    },
    verify: async ({ server }) => {
      const room = await server.run(galleryTask("tropical_granary_room",
        "tests/pattern/galleries/granary-tropical/RoomCheck.java"), {});
      expect(room.light, JSON.stringify(room)).toBeGreaterThanOrEqual(8);
      expect(room.roofed).toBe(81);
      expect(room.doors).toBe(2);
      await tryCommand(server, "time set 5000");
      await new Promise((resolve) => setTimeout(resolve, 2_000));
    },
    views: () => [
      view("overview", v(17, 19, 30), v(0, 10, 0), "Raised rice barn, loading doors and pile collars", 47),
      view("undercroft", v(19, 5, 12), v(0, 5, 0), "Raised deck and rat guards", 52),
      view("interior", v(1, 8.7, 4), v(0, 8, -4), "Storage rows and center aisle", 80),
    ],
  },
  {
    pattern: "city_wall",
    task: galleryTask("city_wall", "tests/pattern/galleries/city-wall/WallGallery.java"),
    args: () => ({ source: star("city_wall") }),
    stand: "0 40 0",
    forceload: "-80 -80 80 80",
    views: () => (json("tests/pattern/galleries/city-wall/cameras.json") as any[]).map((c) =>
      view(c.name, c.position, c.target, `City wall · ${c.name}`, c.fov ?? 60)),
  },
  {
    pattern: "dock",
    task: galleryTask("dock", "tests/pattern/galleries/dock/DockGallery.java"),
    args: () => ({ source: star("dock"), ...json("tests/pattern/galleries/dock/scenes.json") }),
    stand: "0 25 40",
    forceload: "-64 -32 64 48",
    views: () => {
      const { scenes } = json("tests/pattern/galleries/dock/scenes.json");
      return [
        view("overview", v(0, 36, 62), v(0, 0, 8), "Dock overview: five shore types and the dock heads side by side", 60),
        ...(scenes as any[]).flatMap((s) => [
          view(`s${s.x}-quarter`, v(s.x + 13, 9, s.z + 12), v(s.x + s.dx / 2, 1, s.z - 6), `Dock x=${s.x} three-quarter view`, 55),
          view(`s${s.x}-side`, v(s.x + 11, 4, s.z - 4), v(s.x, 1, s.z - 7), `Dock x=${s.x} side: piles and beams`, 55),
          view(`s${s.x}-shore`, v(s.x - 7, 7, -12), v(s.x + s.dx, 1, s.z), `Dock x=${s.x} looking back at the shore from the water`, 55),
        ]),
      ];
    },
  },
  {
    pattern: "railway",
    task: galleryTask("railway", "tests/pattern/galleries/railway/RailwayGallery.java"),
    args: () => ({ source: star("railway") }),
    stand: "0 40 20",
    forceload: "-64 -32 64 250",
    check: (value) => {
      const refused = Object.entries(value).filter(([, one]: [string, any]) => one?.refused);
      expect(refused, `railway: some routes were not drawn ${JSON.stringify(refused)}`).toEqual([]);
    },
    views: () => [
      view("mixed-overview", v(-10, 42, 46), v(-6, 4, 0), "Mixed route overview: tunnel, bridge, cutting and embankment", 60),
      view("tunnel-portal", v(-2, 12, 9), v(-12, 7, 0), "Tunnel portal", 60),
      view("bridge", v(10, 6, 20), v(10, 0, 0), "Railway bridge", 60),
      view("cut-and-fill", v(26, 14, 16), v(38, 3, 0), "Cutting and embankment", 60),
      view("track-level", v(44, 6, 3), v(30, 4, 0), "Track level view", 60),
      view("route-overview", v(-30, 50, 110), v(-5, 8, 62), "Climbing, curving route overview", 60),
      view("route-climb", v(-34, 16, 52), v(-24, 7, 40), "Route climb", 60),
      view("route-bend", v(-16, 20, 58), v(0, 11, 46), "Route bend", 60),
      view("route-curve-level", v(30, 13, 62), v(18, 11, 72), "Curve at track level", 60),
      view("diagonal", v(50, 30, 106), v(24, 4, 136), "Diagonal route", 60),
      view("viaduct", v(6, 8, 250), v(0, -2, 220), "Viaduct", 60),
      view("viaduct-low", v(18, -6, 234), v(0, -2, 220), "Viaduct from below", 60),
    ],
  },
  {
    pattern: "road",
    task: galleryTask("road", "tests/pattern/galleries/road/RoadGallery.java"),
    args: () => ({ road: star("road"), grading: star("grading") }),
    stand: "0 40 0",
    forceload: "-80 -80 80 80",
    views: () => [
      view("overview", v(10, 70, 75), v(-5, 8, -5), "Road overview: four roads over hills", 60),
      view("hill-cut", v(26, 26, -34), v(2, 12, -10), "Cutting through a hill", 60),
      view("bend", v(-38, 28, -14), v(-20, 10, -30), "Bend", 60),
      view("causeway", v(48, 22, 36), v(30, 8, 30), "Causeway over water", 60),
      view("mud-road", v(-44, 26, 14), v(-22, 10, 34), "Mud brick road", 60),
      view("mud-bend", v(-30, 18, 26), v(-18, 6, 38), "Mud brick road bend", 60),
      view("walk", v(-48, 17, -40), v(-10, 10, -30), "Road surface level view", 60),
    ],
  },
  {
    pattern: "terraced_field",
    task: galleryTask("terraced_field", "tests/pattern/galleries/terraced-field/FieldGallery.java"),
    args: () => ({ source: star("terraced_field") }),
    stand: "10 40 20",
    forceload: "-80 -48 112 80",
    check: (value) => {
      const dry = value.fields.flatMap((field: any) => field.dry ?? []);
      expect(dry, "terraced field: some farmland cannot reach water").toEqual([]);
    },
    views: () => [
      view("overview", v(16, 58, -64), v(16, 4, 6), "Terraced field overview", 60),
      view("hill-gate", v(16, 9, -7), v(16, 5, 1), "Hillside terrace entrance", 60),
      view("flat-field", v(-30, 20, 30), v(-42, 3, 3), "Flat field", 60),
      view("flat-gate", v(-42, 9, 26), v(-41, 4, 12), "Flat field entrance", 60),
      view("hill-front", v(16, 16, -22), v(16, 10, 16), "Terraces from the front", 60),
      view("hill-side", v(52, 30, 26), v(16, 12, 18), "Terraces from the side", 60),
      view("hill-steps", v(22, 14, 4), v(16, 8, 14), "Terrace steps", 60),
      view("slope-x", v(68, 26, 30), v(68, 8, -4), "Slope along x", 60),
      view("slope-x-low", v(40, 10, -4), v(70, 8, -4), "Slope along x, low angle", 60),
    ],
  },
  {
    pattern: "mine",
    task: galleryTask("mine", "tests/pattern/galleries/mine/MineGallery.java"),
    args: () => ({ source: star("mine") }),
    stand: "0 110 0",
    forceload: "-80 -44 80 44",
    check: (value) => {
      const unfinished = value.mines.filter((mine: any) => mine.end !== "ended").map((mine: any) => `${mine.name}: ${mine.end}`);
      expect(unfinished, "the mine was not drawn").toEqual([]);
    },
    views: mineViews,
  },
  {
    pattern: "quarry",
    task: galleryTask("quarry", "tests/pattern/galleries/quarry/QuarryGallery.java"),
    args: () => ({ source: star("quarry") }),
    stand: "0 40 0",
    forceload: "-56 -32 56 32",
    views: () => [
      view("overview", v(-8, 50, -58), v(-8, 0, 0), "Both quarries: one in flat ground, one cut into a hillside", 60),
      view("flat-pit", v(-30, 22, -30), v(-30, -1, 0), "Flat-ground quarry: sides stepping down to the floor", 60),
      view("flat-steps", v(-44, 8, 0), v(-30, 0, 0), "Flat-ground quarry: walking down its stepped side", 60),
      view("hillside-face", v(16, 24, -40), v(16, 4, 0), "Hillside quarry: the face left where the hill stands above the edge", 60),
      view("hillside-floor", v(0, 8, 0), v(20, 0, 0), "Hillside quarry: its floor, looking at the face", 60),
    ],
  },
];

test.describe.configure({ mode: "parallel" });

test("every pattern has a gallery", () => {
  const patterns = readdirSync(PATTERNS, { recursive: true, encoding: "utf8" })
    .filter((file) => file.endsWith(".star"))
    .map((file) => file.slice(0, -".star".length).replaceAll("\\", "/"))
    .filter((name) => /^def (draw|grow)\(site\)/m.test(star(name)));
  expect(GALLERIES.filter((gallery) => gallery.pattern !== "camp/styles").map((gallery) => gallery.pattern).sort(), "every pattern needs a gallery")
    .toEqual(patterns.sort());
});

for (const gallery of GALLERIES) {
  for (const cookery of gallery.pattern.endsWith("/tavern") ? [false, true] : [false]) {
    test(`pattern gallery: ${gallery.pattern}${cookery ? " (cookery)" : ""}`, async ({}, testInfo) => {
      test.setTimeout(BUDGET.heavy);
      const scope = `pattern-${gallery.pattern.replace(/[_/]/g, "-")}${cookery ? "-cookery" : ""}`;
      const run = new VisualRun(scope, outPath("pattern", "takes"));
      const runId = newRunId();
      let pair: E2EPair | undefined;
      try {
        pair = await launchPair({
          config: cookery ? "blockwright.toml#promo-cookery" : "blockwright.toml#promo",
          server: {
            trace: tracePath("pattern", `${scope}-server`),
            instance: seededOffThreadServer(`${scope}-server-${runId}`),
            startFrozen: false,
          },
          client: { trace: tracePath("pattern", `${scope}-client`), instance: `${scope}-client-${runId}` },
        });
        const { server, client } = pair;
        for (const command of [
          "gamerule doDaylightCycle false", "gamerule doWeatherCycle false", "gamerule doMobSpawning false",
          "gamerule randomTickSpeed 0", "time set 5000", "weather clear", "gamemode spectator @a",
          `tp @a ${gallery.stand}`, `forceload add ${gallery.forceload}`, ...(gallery.before ?? []),
          ...(townBuilding(gallery.pattern) ? ["forceload add -32 -544 32 -480"] : []),
        ]) {
          await tryCommand(server, command);
        }
        await screen.dismiss(client);
        await client.run(CAMERA_SETUP, undefined);

        let value: any;
        try {
          value = await server.run(gallery.task, gallery.args());
        } catch (error) {
          run.note("report", { status: "error", error: String(error) });
          throw new Error(`${gallery.pattern}: gallery script failed ${String(error).slice(0, 2000)}`, { cause: error });
        }
        run.note("report", value);
        if (value && typeof value === "object" && "ok" in value) {
          expect(value.ok, `${gallery.pattern}: gallery report not ok ${JSON.stringify(value).slice(0, 2000)}`).toBe(true);
        }
        gallery.check?.(value);
        if (gallery.pattern.endsWith("/tavern")) {
          if (cookery) {
            expect(value.missing).toEqual([]);
            expect(value.recognized).toBeGreaterThan(0);
          } else {
            expect(value.missing).toEqual(expect.arrayContaining([
              expect.stringMatching(/^kaleidoscope_cookery:table_/),
              expect.stringMatching(/^kaleidoscope_cookery:chair_/),
            ]));
          }
        }

        const slope = townBuilding(gallery.pattern) ? value.slope : undefined;
        const views = [...gallery.views(value), ...(slope?.corner ? slopeViews(slope) : [])];
        await new Promise((resolve) => setTimeout(resolve, SETTLE_MS));
        let verificationFailure: unknown;
        try {
          await gallery.verify?.(pair, value);
        } catch (error) {
          if (!townBuilding(gallery.pattern)) {
            throw error;
          }
          // Keep the slope evidence even when a separate, existing room probe fails.
          verificationFailure = error;
          await tryCommand(server, "time set 5000");
          await new Promise((resolve) => setTimeout(resolve, 2_000));
        }
        for (const one of views) {
          if (one.name === "slope") {
            await tryCommand(server, `tp @a ${one.target.x} 30 ${one.target.z}`);
            await new Promise((resolve) => setTimeout(resolve, SETTLE_MS));
          }
          const rotation = cameraLookingAt(one.position, one.target);
          const fov = gallery.pattern.includes("/") ? one.fov : undefined;
          await camera.set(client, { position: one.position, ...rotation, fov });
          if (one.orthographic) {
            await client.run(GABLE_CAMERA, { action: "on", halfHeight: one.orthographicHalfHeight ?? (["hui/house", "hui/tavern", "hui/granary"].includes(gallery.pattern) ? 12 : 8.5) });
          }
          try {
            await frames(client, 30);
            await run.shot(client, one.name, {
              subject: one.subject,
              worldState: {
                pattern: gallery.pattern, target: one.target,
                ...(one.orthographic ? { orthographic: true } : {}),
              },
              camera: { position: one.position, ...rotation, fov: one.fov ?? 60 },
            });
          } finally {
            if (one.orthographic) {
              const result = await client.run(GABLE_CAMERA, { action: "off" });
              expect(result.frames).toBeGreaterThan(0);
            }
          }
        }
        run.expectTaken(views.map((one) => one.name));
        if (townBuilding(gallery.pattern)) {
          expect(slope?.refused, `${gallery.pattern}: slope drawing refused`).toBeUndefined();
          expect(slope?.errors, `${gallery.pattern}: slope foundation, floor and entry`).toEqual([]);
        }
        if (verificationFailure) {
          throw verificationFailure;
        }
      } catch (error) {
        pair?.failing(error);
        throw error;
      } finally {
        await pair?.teardown(testInfo);
      }
    });
  }
}
