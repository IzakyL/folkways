import { expect, test } from "@playwright/test";
import { defineTask, javaTask, input } from "@izakyl/blockwright-minecraft";
import { clickElement, panelElements } from "../ldlib2";
import { foundColonyFast, openColonyPanelViaBook, waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { frames } from "../shared/harness/bw-helpers";
import { clickTab } from "../shared/ui/colony-pages";
import { CURSOR } from "./overhead-view";
import { filmHouse, houseFiles } from "./editor-house";
import { filmShip } from "./editor-ship";
import { launchPromoPair, promoClip, sleepMs, take, type PromoPair } from "./promo-kit";

export type Px = { x: number; y: number };
type Box = { min: number[]; max: number[] };
export type Mark = Px & { room: string; port: string; type: string; fits?: number; tried?: number; reason?: string };
export type Probe = {
  solid?: Box;
  marks: Mark[];
  points: Px[];
  aim?: { room: string; port: string };
};

export type EditorRig = {
  client: PromoPair["client"];
  shot(name: string, description: string, during: () => Promise<void>): Promise<void>;
  press(id: string, hold?: number, travel?: number): Promise<void>;
  glide(to: Px, ms?: number): Promise<void>;
  drag(from: Px, to: Px, ms?: number): Promise<void>;
  key(keyCode: number, hold?: number): Promise<void>;
  orbit(seconds: number, yaw: number, pitch: number, zoom?: number): Promise<void>;
  probe(points?: number[][]): Promise<Probe>;
  shown(id: string): Promise<Awaited<ReturnType<typeof panelElements>>[number] | undefined>;
  clickHere(hold?: number): Promise<void>;
  layer(key: string, linger?: number): Promise<void>;
};

for (const [subject, film, files] of [
  ["buildings", filmHouse, houseFiles],
  ["ship", filmShip, undefined],
  ["wiring", filmWiring, undefined],
] as const) {
  test(`edit ${subject} from the blueprint shelf`, async ({}, testInfo) => {
    const scope = `editor-${subject}`;
    const run = take(scope);
    let pair: PromoPair | undefined;
    try {
      pair = await launchPromoPair(scope, { config: "blockwright.toml#promo-editor", shaders: false, files });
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
      const rig: EditorRig = { client, shot, press, glide, drag, key, orbit, probe, shown, clickHere, layer };
      await film(rig);
    } catch (error) {
      pair?.failing(error);
      throw error;
    } finally {
      await pair?.teardown(testInfo);
    }
  });
}

async function filmWiring({ press, shown, shot, glide, orbit, layer, key }: EditorRig) {
  const design = (name: string, hold?: number) => press("folkways.design." + name, hold);
  const wiring = async () => (await shown("folkways.design.wiring.legend"))?.text;
  async function expand() {
    await press("folkways.editor.menu.edit", 250);
    await design("duplicate", 550);
    await key(70, 700);
  }
  await design("open");
  await design("tray");
  await design("pattern.folkways_vanilla.workshop", 800);
  await design("tray");
  await orbit(0, 0, 0);
  await shot("workshops", "Connect a pair of workshops with shafts and RS2 cables", async () => {
    await orbit(1.9, -20, -8);
    await design("knob.drive", 850);
    await design("knob.storage", 850);
    await expand();
    await orbit(2.4, -20, -6);
  });
  await shot("xray", "Switch the wiring layer on: the walls become translucent and both routes show through the walls", async () => {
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
    await expand();
    await design("knob.high", 1300);
    await expect.poll(wiring).toMatch(/× [1-9]\d*.*× [1-9]/);
    await orbit(4, -44, 5);
    await layer("wiring");
    await glide({ x: 830, y: 504 }, 300);
    await orbit(3, 38, -4, 1.06);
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

// Where on the screen, in GUI pixels, the editor's scene shows free ports and the given points;
// what the held room would do at each port; and the extent of what is drawn. It reads the editor's own fields.
const PROBE = defineTask<{ points: number[][] }, Record<string, unknown>>({
  name: "folkways.promo.editor-probe",
  side: "client",
  timeoutMs: 20_000,
  source: javaTask({
    imports: [
      "net.minecraft.client.Minecraft",
      "net.minecraft.core.BlockPos",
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
var extent = (Optional<?>) get(scene, "extent");
extent.ifPresent(box -> out.put("solid", box((BoundingBox) box)));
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
