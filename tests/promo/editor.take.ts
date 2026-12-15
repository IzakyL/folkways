import { expect, test } from "@playwright/test";
import { defineTask, javaTask, input } from "@izakyl/blockwright-minecraft";
import { clickElement, panelElements } from "../ldlib2";
import { foundColonyFast, openColonyPanelViaBook, waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { frames } from "../shared/harness/bw-helpers";
import { clickTab } from "../shared/ui/colony-pages";
import { CURSOR } from "./overhead-view";
import { launchPromoPair, promoClip, sleepMs, take, type PromoPair } from "./promo-kit";

type Px = { x: number; y: number };
type Box = { min: number[]; max: number[] };
type Handle = Px & { dx: number; dy: number; way: string; grip: string };
type Mark = Px & { room: string; port: string; type: string; fits?: number; tried?: number; reason?: string };
type Lot = Px & { key: string; locked: boolean; picked: boolean; role: string; template: string };
type Probe = {
  content: { x: number; y: number; width: number; height: number };
  back: number[];
  solid?: Box;
  picked?: Box;
  handles: Handle[];
  marks: Mark[];
  lots: Lot[];
  points: Px[];
  aim?: { room: string; port: string };
};

const R = 82;
const ESCAPE = 256;

for (const subject of ["buildings", "ship"]) {
  test(`edit ${subject} from the blueprint shelf`, async ({}, testInfo) => {
    const scope = `editor-${subject}`;
    const run = take(scope);
    let pair: PromoPair | undefined;
    try {
      pair = await launchPromoPair(scope, { config: "blockwright.toml#promo-editor", shaders: false });
      const { server, client } = pair;
      const grounded = await waitForGroundedPlayer(server);
      const origin = { x: Math.round(grounded.pos.x) + 4, y: Math.round(grounded.pos.y), z: Math.round(grounded.pos.z) + 4 };
      const founded = await foundColonyFast(server, client, grounded.name, { origin, residentCount: 0 });
      await openColonyPanelViaBook(server, client, grounded.name, founded.standBlock);
      await clickTab(client, "folkways.tab.blueprints");
      await client.run(CURSOR, {});

      // The pointer is drawn into the picture, so it travels to whatever it presses rather than jumping there.
      let mouse: Px = { x: 480, y: 300 };
      async function glide(to: Px, ms = 420) {
        const from = mouse;
        const steps = Math.max(1, Math.round(ms / 16));
        for (let i = 1; i <= steps; i++) {
          const t = i / steps;
          const ease = t * t * (3 - 2 * t);
          mouse = { x: Math.round(from.x + (to.x - from.x) * ease), y: Math.round(from.y + (to.y - from.y) * ease) };
          await input.move(client, mouse);
          await sleepMs(14);
        }
      }
      async function drag(from: Px, to: Px, ms = 700) {
        await glide(from, 300);
        await sleepMs(120);
        await input.button(client, { action: "press" });
        try {
          await glide(to, ms);
          await sleepMs(120);
        } finally {
          await input.button(client, { action: "release" });
        }
      }
      async function clickHere(hold = 300) {
        await input.click(client, mouse);
        await frames(client, 3);
        await sleepMs(hold);
      }
      const shown = async (id: string) => (await panelElements(client)).find(e => e.id === id && e.displayed);
      async function press(id: string, hold = 450, travel = 320) {
        const element = await shown(id);
        if (element && travel > 0) {
          await glide({ x: Math.round(element.x + element.width / 2), y: Math.round(element.y + element.height / 2) }, travel);
        }
        await clickElement(client, { id }, { scrollIntoView: true });
        const after = await shown(id);
        if (after) mouse = { x: Math.round(after.x + after.width / 2), y: Math.round(after.y + after.height / 2) };
        await frames(client, 5);
        await sleepMs(hold);
      }
      async function key(keyCode: number, hold = 350) {
        await input.key(client, { keyCode });
        await frames(client, 3);
        await sleepMs(hold);
      }
      async function orbit(seconds: number, yaw: number, pitch: number, zoom = 1) {
        await client.run(ORBIT, { seconds, yaw, pitch, zoom });
        await sleepMs(seconds * 1000 + 100);
      }
      const probe = async (points: number[][] = []) => (await client.run(PROBE, { points })) as unknown as Probe;
      async function shot(name: string, description: string, during: () => Promise<void>) {
        await promoClip(run, client, server, name, {
          subject: description, worldState: { editor: subject }, seconds: 1,
          during: async () => {
            await sleepMs(550);
            await during();
            await sleepMs(700);
          },
        });
      }
      // Layers are switched in the top bar's menu, which is closed again so it stays out of frame.
      async function layer(key: string, linger = 300) {
        await press("folkways.editor.layers", 260);
        await press(key === "wiring" ? "folkways.design.wiring" : "folkways.editor.layer." + key, linger);
        await press("folkways.editor.layers", 150);
      }
      // The middle of a lot of the screen's free middle, away from the windows at its sides.
      const middle = (p: Probe): Px => ({ x: Math.round(p.content.x + p.content.width * 0.5),
        y: Math.round(p.content.y + p.content.height * 0.55) });

      if (subject === "ship") {
        const room = (key: string) => "folkways.ship_editor.room.folkways_vanilla.ship_" + key;
        const same = (a: Mark, b: Mark) => a.room === b.room && a.port === b.port;
        // Brings the pointer onto a port, nudging it about until the editor aims the held room at that very port: a
        // nearer wall can otherwise take the pointer first.
        async function aimAt(target: Mark, travel: number) {
          await glide(target, travel);
          await frames(client, 3);
          for (const [dx, dy] of [[0, 0], [0, -5], [5, 0], [-5, 0], [0, 5], [0, -10], [8, -8], [-8, -8]]) {
            if (dx || dy) await glide({ x: target.x + dx, y: target.y + dy }, 60);
            await frames(client, 3);
            const aim = (await probe()).aim;
            if (aim && aim.room === target.room && aim.port === target.port) return true;
          }
          return false;
        }
        // Takes a room off the tray and carries it to a free port, the first the test likes that takes it.
        async function carry(key: string, onto: (mark: Mark) => boolean, travel = 650) {
          await press(room(key), 250);
          await sleepMs(150);
          const marks = (await probe()).marks;
          const target = marks.find(m => onto(m) && (m.fits ?? 0) > 0) ?? marks.find(m => (m.fits ?? 0) > 0);
          expect(target, `a free port takes the ${key}: ${JSON.stringify(marks)}`).toBeDefined();
          await aimAt(target!, travel);
          await sleepMs(260);
          return target!;
        }
        // The whole hull in view with some air round it, so a held room is seen whole.
        async function fit(hold = 450, zoom = 1.3) {
          await key(70, 420);
          await orbit(0.35, 0, 0, zoom);
          await sleepMs(hold);
        }

        // The first of the ports the pointer can reach that the held room would take, turning the camera round the
        // hull once when every one is hidden behind it.
        async function reachable(want: (mark: Mark) => boolean, travel: number) {
          for (let turn = 0; turn < 3; turn++) {
            for (const mark of (await probe()).marks.filter(want)) {
              if (await aimAt(mark, travel)) return mark;
            }
            await orbit(1.4, 120, 0);
          }
          return undefined;
        }
        await press("folkways.blueprints.new_ship");
        await orbit(0, 0, 0);
        await glide(middle(await probe()), 10);
        await shot("hold", "Take the cockpit and carry a corridor to its door, turning it before it goes down", async () => {
          await press(room("cockpit"), 600);
          await fit(300, 1.7);
          await carry("corridor", m => m.room.endsWith("ship_cockpit") && m.type === "walk", 900);
          await sleepMs(700);
          await key(R, 700);
          await key(R, 600);
          await clickHere(500);
          await fit(600);
        });
        await shot("combat", "Dock a gun deck on the corridor, hang its magazine below, then a bomb bay, a second corridor and a drop pod bay", async () => {
          await carry("gun_deck", m => m.room.endsWith("ship_corridor") && m.port === "left", 800);
          await sleepMs(300);
          await clickHere(450);
          await fit(350);
          await carry("magazine", m => m.room.endsWith("ship_gun_deck"), 600);
          await clickHere(450);
          await carry("bomb_bay", m => m.room.endsWith("ship_corridor") && m.port === "right", 600);
          await clickHere(450);
          await fit(350);
          await carry("corridor", m => m.room.endsWith("ship_corridor") && m.port === "front", 600);
          await clickHere(450);
          await fit(350);
          await press(room("droppod"), 300);
          if (await reachable(m => (m.fits ?? 0) > 0 && m.room.endsWith("ship_corridor"), 700)) {
            await sleepMs(500);
            await clickHere(450);
          } else {
            await key(ESCAPE, 200);
          }
          await fit(600);
        });
        await shot("refuse", "Held where it would overlap, the winch turns red and says why; it docks on a free side instead", async () => {
          for (const each of ["winch"]) {
            await press(room(each), 300);
            const red = each === "winch" ? await reachable(m => (m.tried ?? 0) > 0 && (m.fits ?? 0) === 0, 800) : undefined;
            if (red) {
              await sleepMs(1600);
              await clickHere(1000);
            }
            const good = await reachable(m => (m.fits ?? 0) > 0, 800);
            if (good) {
              await sleepMs(600);
              await clickHere(500);
            } else {
              await key(ESCAPE, 200);
            }
          }
          await glide(middle(await probe()), 300);
          await fit(800, 1.15);
        });
        await shot("layers", "Switch the port plugs off and on, then weigh the hull for its centre of mass", async () => {
          await orbit(1.6, -30, 6, 0.92);
          await layer("ports", 900);
          await layer("ports", 900);
          await layer("balance", 1500);
          await orbit(3.2, -50, 4);
          await layer("balance", 300);
        });
        await shot("flight", "Inspect the finished hull", async () => {
          await glide({ x: 920, y: 520 }, 300);
          await orbit(5.5, 110, -10, 1.04);
        });
        return;
      }

      const design = (key: string, hold?: number) => press("folkways.design." + key, hold);
      const pattern = (key: string, hold = 700) => press("folkways.design.pattern.folkways_vanilla." + key, hold);
      const status = async () => (await shown("folkways.design.status"))?.text;
      const wiring = async () => (await shown("folkways.design.wiring.legend"))?.text;
      async function reopen() {
        await press("folkways.design.leave", 300, 0);
        await design("open", 500);
      }
      // A point on each side of the drawing that faces the camera, a third of the way up.
      function sides(p: Probe): number[][] {
        const box = p.solid!;
        const midX = (box.min[0] + box.max[0] + 1) / 2;
        const midZ = (box.min[2] + box.max[2] + 1) / 2;
        const y = box.min[1] + (box.max[1] - box.min[1] + 1) * 0.3;
        const x = p.back[0] < 0 ? box.min[0] + 0.02 : box.max[0] + 0.98;
        const z = p.back[2] < 0 ? box.min[2] + 0.02 : box.max[2] + 0.98;
        return [[x, y, midZ - 1.5], [x, y, midZ + 1.5], [midX - 1.5, y, z], [midX + 1.5, y, z]];
      }

      await design("open");
      await orbit(0, 0, 0);
      await glide({ x: 480, y: 330 }, 10);
      await shot("hold", "Put a cottage down, then carry a well round it until it snaps to a wall, turn it and set it", async () => {
        await pattern("timber.cottage", 900);
        await expect.poll(status).toMatch(/\d+/);
        await orbit(0.6, 0, 0, 1.3);
        await pattern("timber.well", 350);
        const p = await probe();
        const spots = (await probe(sides(p))).points;
        await glide(spots[0], 700);
        await sleepMs(500);
        await glide(spots[1], 500);
        await sleepMs(400);
        await glide(spots[3], 900);
        await sleepMs(500);
        await key(R, 600);
        await key(R, 500);
        await clickHere(700);
      });
      await shot("handles", "Drag the picked well along its arrow, then pull a face handle to size it", async () => {
        const handles = (await probe()).handles;
        const pick = (grip: string, ways: string[]) => ways.map(way => handles.find(h => h.grip === grip && h.way === way))
          .find(h => h !== undefined);
        const arrow = pick("MOVE", ["SOUTH", "EAST"]);
        expect(arrow, JSON.stringify(handles)).toBeDefined();
        await drag(arrow!, { x: arrow!.x + arrow!.dx * 4, y: arrow!.y + arrow!.dy * 4 }, 900);
        await sleepMs(500);
        const moved = (await probe()).handles;
        const size = ["UP", "EAST", "SOUTH"].map(way => moved.find(h => h.grip === "SIZE" && h.way === way))
          .find(h => h !== undefined);
        expect(size, JSON.stringify(moved)).toBeDefined();
        await drag(size!, { x: size!.x + size!.dx * 3, y: size!.y + size!.dy * 3 }, 900);
        await sleepMs(700);
        await glide({ x: 480, y: 470 }, 400);
      });
      await shot("windows", "Open the material list and the script in windows of their own and move them aside", async () => {
        await design("materials", 900);
        const list = await shown("folkways.window.editor.design.materials");
        if (list) {
          await drag({ x: Math.round(list.x + 30), y: Math.round(list.y + 6) }, { x: 180, y: 350 }, 900);
          await sleepMs(500);
        }
        await design("source", 1400);
        await design("back", 400);
        await design("materials", 400);
      });

      await reopen();
      await pattern("workshop");
      await shot("workshops", "Connect a pair of workshops with shafts and RS2 cables", async () => {
        await orbit(1.9, -20, -8);
        await design("knob.drive", 850);
        await design("knob.storage", 850);
        await design("duplicate", 300);
        await design("fit", 800);
        await orbit(2.4, -20, -6);
      });
      await shot("xray", "Switch the wiring layer on: the rooms dim and both routes show through the walls", async () => {
        await press("folkways.editor.layers", 400);
        await press("folkways.design.wiring", 900);
        await press("folkways.editor.layers", 150);
        await expect.poll(wiring).toMatch(/× [1-9]\d*.*× [1-9]/);
        await glide({ x: 470, y: 500 }, 300);
        await orbit(6, -138, 21);
        await sleepMs(900);
      });
      await shot("reroute", "Lift a fan and watch the solver recompute its shaft path", async () => {
        const before = await wiring();
        await design("knob.high", 1400);
        await expect.poll(wiring).not.toBe(before);
        await orbit(4, -90, -16);
        await design("knob.reverse", 1100);
      });
      await shot("branch", "Extend both networks into a third workshop", async () => {
        await design("duplicate", 300);
        await design("fit", 750);
        await design("knob.high", 1300);
        await expect.poll(wiring).toMatch(/× [1-9]\d*.*× [1-9]/);
        await orbit(4, -44, 5);
        await layer("wiring");
      });

      await reopen();
      const seed = async () => (await status())?.match(/-?\d+$/)?.[0];
      await shot("district", "A district fills the view as it opens; a new seed lays its streets and houses again", async () => {
        await design("district.folkways_vanilla.residential", 300);
        await expect.poll(status).toMatch(/\d+ × \d+/);
        await sleepMs(2600);
        const before = await seed();
        await design("reroll", 300);
        await expect.poll(seed).not.toBe(before);
        await sleepMs(1800);
      });
      await shot("lock", "Lock the house on one lot, then try other buildings on the lot beside it", async () => {
        const lots = (await probe()).lots;
        const near = (l: Lot) => Math.hypot(l.x - 470, l.y - 300);
        const middleLots = lots.filter(l => l.x > 200 && l.x < 720 && l.y > 110 && l.y < 470).sort((a, b) => near(a) - near(b));
        const lot = middleLots[0];
        expect(middleLots.length, JSON.stringify(lots)).toBeGreaterThan(1);
        await glide(lot, 700);
        await clickHere(700);
        await design("lot.lock", 1000);
        // Another lot near it whose role has more than one building to offer: a press of "another" shows a new one.
        const template = async (key: string) => (await probe()).lots.find(l => l.key === key)?.template;
        for (const other of middleLots.slice(1, 5)) {
          await glide(other, 600);
          await clickHere(500);
          const before = await template(other.key);
          await design("lot.swap", 300);
          await glide(other, 400);
          let changed = false;
          for (let wait = 0; wait < 8 && !changed; wait++) {
            await sleepMs(500);
            changed = (await template(other.key)) !== before;
          }
          if (!changed) continue;
          for (let swap = 0; swap < 2; swap++) {
            await design("lot.swap", 300);
            await glide(other, 400);
            await sleepMs(1100);
          }
          break;
        }
        await glide(lot, 600);
        await clickHere(1400);
      });
      await shot("brush", "Paint cells out of the district with the brush", async () => {
        await design("brush", 500);
        const p = await probe();
        const box = p.solid!;
        const z = Math.round(box.max[2] - 6);
        const x0 = box.min[0] + 8;
        const x1 = box.min[0] + 30;
        // Three passes back and forth paint a band wide enough to read.
        const ends = (await probe([[x0, 0.5, z], [x1, 0.5, z], [x1, 0.5, z - 1], [x0, 0.5, z - 1], [x0, 0.5, z - 2],
          [x1, 0.5, z - 2]])).points;
        await glide(ends[0], 500);
        await input.button(client, { action: "press" });
        try {
          for (const [i, end] of ends.slice(1).entries()) {
            await glide(end, i % 2 === 0 ? 900 : 150);
          }
        } finally {
          await input.button(client, { action: "release" });
        }
        await sleepMs(2200);
        await design("brush", 300);
        await glide({ x: 480, y: 520 }, 300);
        await orbit(3, -24, -6);
      });
    } catch (error) {
      pair?.failing(error);
      throw error;
    } finally {
      await pair?.teardown(testInfo);
    }
  });
}

const ORBIT = defineTask<{ seconds: number; yaw: number; pitch: number; zoom: number }, boolean>({
  name: "folkways.promo.editor-orbit",
  side: "client",
  source: javaTask({
    imports: [
      "net.minecraft.client.Minecraft",
      "com.lowdragmc.lowdraglib2.gui.ui.elements.Scene",
      "net.neoforged.neoforge.common.NeoForge",
      "net.neoforged.neoforge.client.event.RenderFrameEvent",
    ],
    body: `
var client = Minecraft.getInstance();
client.getToasts().clear();
var screen = client.screen;
var field = screen.getClass().getDeclaredField("scene");
field.setAccessible(true);
var scene = (Scene) field.get(screen);
var args = Args.of(ctx);
double duration = ((Number) args.value("seconds")).doubleValue();
float yaw = ((Number) args.value("yaw")).floatValue();
float pitch = ((Number) args.value("pitch")).floatValue();
float zoom = ((Number) args.value("zoom")).floatValue();
float fromYaw = scene.getRotationYaw();
float fromPitch = scene.getRotationPitch();
float fromZoom = scene.getZoom();
long start = System.nanoTime();
var orbit = new java.util.function.Consumer<RenderFrameEvent.Pre>() {
    public void accept(RenderFrameEvent.Pre event) {
        double t = duration <= 0 ? 1 : Math.min(1, (System.nanoTime() - start) / (duration * 1e9));
        float mix = (float) (t * t * (3 - 2 * t));
        scene.setCameraYawAndPitch(fromYaw + yaw * mix, fromPitch + pitch * mix);
        scene.setZoom(fromZoom * (1 + (zoom - 1) * mix));
        if (t >= 1 || client.screen != screen) {
            NeoForge.EVENT_BUS.unregister(this);
        }
    }
};
NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Pre.class, orbit);
return true;
`,
  }),
});

// Where on the screen, in GUI pixels, the editor's scene shows its handles, free ports, lots and the given points;
// what the held room would do at each port; and the extent of what is drawn. It reads the editor's own fields.
const PROBE = defineTask<{ points: number[][] }, Record<string, unknown>>({
  name: "folkways.promo.editor-probe",
  side: "client",
  timeoutMs: 20_000,
  source: javaTask({
    imports: [
      "net.minecraft.client.Minecraft",
      "net.minecraft.core.BlockPos",
      "net.minecraft.core.Direction",
      "net.minecraft.world.level.levelgen.structure.BoundingBox",
      "net.minecraft.world.phys.Vec3",
      "com.lowdragmc.lowdraglib2.gui.ui.elements.Scene",
    ],
    body: `
var client = Minecraft.getInstance();
client.getToasts().clear();
var screen = client.screen;
var scene = (Scene) get(screen, "scene");
Object editor = get(get(screen, "keys"), "this$0");
var args = Args.of(ctx);
double yaw = Math.toRadians(scene.getRotationYaw());
double pitch = Math.toRadians(scene.getRotationPitch());
Vec3 back = new Vec3(Math.cos(pitch) * Math.cos(yaw), Math.sin(pitch), Math.cos(pitch) * Math.sin(yaw));
Vec3 forward = back.scale(-1);
Vec3 right = forward.cross(new Vec3(0, 1, 0)).normalize();
Vec3 up = right.cross(forward).normalize();
var c = scene.getCenter();
Vec3 eye = new Vec3(c.x, c.y, c.z).add(back.scale(scene.getZoom()));
var fov = scene.getClass().getDeclaredField("FOV");
fov.setAccessible(true);
double tall = Math.tan(((Double) fov.get(null)) / 2);
double[] rect = {scene.getContentX(), scene.getContentY(), scene.getContentWidth(), scene.getContentHeight()};
java.util.function.Function<Vec3, Map<String, Object>> project = p -> {
    Vec3 rel = p.subtract(eye);
    double d = Math.max(0.01, rel.dot(forward));
    double across = rel.dot(right) / (d * tall * rect[2] / rect[3]);
    double down = rel.dot(up) / (d * tall);
    var at = new LinkedHashMap<String, Object>();
    at.put("x", Math.round(rect[0] + (across + 1) / 2 * rect[2]));
    at.put("y", Math.round(rect[1] + (1 - down) / 2 * rect[3]));
    return at;
};
var out = new LinkedHashMap<String, Object>();
out.put("content", Map.of("x", rect[0], "y", rect[1], "width", rect[2], "height", rect[3]));
out.put("back", List.of(back.x, back.y, back.z));
var extent = (Optional<?>) get(scene, "extent");
extent.ifPresent(box -> out.put("solid", box((BoundingBox) box)));
var handles = new ArrayList<Object>();
for (var entry : ((Map<?, ?>) get(scene, "handles")).entrySet()) {
    var at = (BlockPos) entry.getKey();
    var way = (Direction) call(entry.getValue(), "way");
    Vec3 middle = Vec3.atCenterOf(at);
    var here = project.apply(middle);
    var next = project.apply(middle.add(Vec3.atLowerCornerOf(way.getNormal())));
    // A drag is read at the middle of the box the handle works on, where a block looks smaller or larger.
    var box = (BoundingBox) call(entry.getValue(), "box");
    Vec3 inner = new Vec3((box.minX() + box.maxX() + 1) / 2.0, (box.minY() + box.maxY() + 1) / 2.0,
        (box.minZ() + box.maxZ() + 1) / 2.0);
    // As ShipScene.onScreen reads it: the way laid flat on the screen at the box's depth, without perspective.
    double perPixel = 2 * Math.max(1, inner.subtract(eye).dot(forward)) * tall / Math.max(1, rect[3]);
    Vec3 along = Vec3.atLowerCornerOf(way.getNormal());
    var row = new LinkedHashMap<String, Object>(here);
    row.put("dx", along.dot(right) / perPixel);
    row.put("dy", -along.dot(up) / perPixel);
    row.put("way", way.name());
    row.put("grip", call(entry.getValue(), "grip").toString());
    handles.add(row);
}
out.put("handles", handles);
var marks = new ArrayList<Object>();
Map<?, ?> rooms = new HashMap<>();
Optional<?> held = Optional.empty();
if (has(editor, "assembly")) {
    var byId = new HashMap<Object, Object>();
    for (Object room : (List<?>) call(get(editor, "assembly"), "rooms")) {
        byId.put(call(room, "id"), call(room, "pattern").toString());
    }
    rooms = byId;
    held = (Optional<?>) get(editor, "held");
}
for (var entry : ((Map<?, ?>) get(scene, "marks")).entrySet()) {
    Object mark = entry.getValue();
    Object end = call(mark, "end");
    var row = new LinkedHashMap<String, Object>(project.apply(Vec3.atCenterOf((BlockPos) entry.getKey())));
    row.put("room", String.valueOf(rooms.get(call(end, "room"))));
    row.put("port", call(end, "port"));
    row.put("type", call(call(mark, "port"), "type"));
    if (held.isPresent()) {
        Object aim = call(editor, "aimAt", held.get(), Optional.of(end));
        row.put("fits", ((List<?>) call(aim, "fitting")).size());
        row.put("tried", ((List<?>) call(aim, "tried")).size());
        row.put("reason", call(aim, "reason"));
    }
    marks.add(row);
}
out.put("marks", marks);
if (has(editor, "aim") && get(editor, "aim") != null) {
    var end = ((Optional<?>) call(get(editor, "aim"), "end")).orElse(null);
    if (end != null) {
        out.put("aim", Map.of("room", String.valueOf(rooms.get(call(end, "room"))), "port", call(end, "port")));
    }
}
var lots = new ArrayList<Object>();
if (has(editor, "lots")) {
    Object chosen = ((Optional<?>) get(editor, "lot")).orElse(null);
    for (Object view : (List<?>) get(editor, "lots")) {
        Object r = call(view, "rect");
        double x = ((Number) call(r, "x")).doubleValue() + ((Number) call(r, "width")).doubleValue() / 2;
        double z = ((Number) call(r, "z")).doubleValue() + ((Number) call(r, "depth")).doubleValue() / 2;
        var row = new LinkedHashMap<String, Object>(project.apply(new Vec3(x, 1.5, z)));
        row.put("key", String.valueOf(call(view, "key")));
        row.put("locked", call(view, "locked"));
        row.put("picked", call(view, "key").equals(chosen));
        row.put("role", call(view, "role"));
        var pick = (Optional<?>) call(view, "pick");
        if (pick.isPresent()) {
            row.put("template", String.valueOf(call(pick.get(), "template")));
            lots.add(row);
        }
    }
}
out.put("lots", lots);
var points = new ArrayList<Object>();
for (Object raw : (List<?>) args.value("points")) {
    var p = (List<?>) raw;
    points.add(project.apply(new Vec3(((Number) p.get(0)).doubleValue(), ((Number) p.get(1)).doubleValue(),
        ((Number) p.get(2)).doubleValue())));
}
out.put("points", points);
return out;
`,
    members: `
static java.lang.reflect.Field field(Class<?> type, String name) {
    for (Class<?> at = type; at != null; at = at.getSuperclass()) {
        try {
            var found = at.getDeclaredField(name);
            found.setAccessible(true);
            return found;
        } catch (NoSuchFieldException next) {
            // Up the hierarchy.
        }
    }
    return null;
}
static boolean has(Object target, String name) {
    return field(target.getClass(), name) != null;
}
static Object get(Object target, String name) throws Exception {
    var found = field(target.getClass(), name);
    if (found == null) throw new NoSuchFieldException(target.getClass() + "." + name);
    return found.get(target);
}
static Object call(Object target, String name, Object... args) throws Exception {
    for (Class<?> at = target.getClass(); at != null; at = at.getSuperclass()) {
        for (var method : at.getDeclaredMethods()) {
            if (method.getName().equals(name) && method.getParameterCount() == args.length) {
                method.setAccessible(true);
                return method.invoke(target, args);
            }
        }
    }
    throw new NoSuchMethodException(target.getClass() + "." + name);
}
static Map<String, Object> box(BoundingBox box) {
    return Map.of("min", List.of(box.minX(), box.minY(), box.minZ()), "max", List.of(box.maxX(), box.maxY(), box.maxZ()));
}
`,
  }),
});
