import { expect, test } from "@playwright/test";
import { defineTask, javaTask, input } from "@izakyl/blockwright-minecraft";
import { existsSync } from "node:fs";
import path from "node:path";
import { clickElement, panelElements } from "../ldlib2";
import { foundColonyFast, openColonyPanelViaBook, waitForGroundedPlayer } from "../shared/colony/colony-founding";
import { frames } from "../shared/harness/bw-helpers";
import { clickTab } from "../shared/ui/colony-pages";
import { launchPromoPair, promoClip, sleepMs, take, type PromoPair } from "./promo-kit";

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

      async function press(id: string, hold = 450) {
        await clickElement(client, { id }, { scrollIntoView: true });
        await frames(client, 5);
        await sleepMs(hold);
      }
      async function orbit(seconds: number, yaw: number, pitch: number, zoom = 1) {
        await client.run(ORBIT, { seconds, yaw, pitch, zoom });
        await sleepMs(seconds * 1000 + 100);
      }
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
      const design = (key: string, hold?: number) => press("folkways.design." + key, hold);
      // Layers are switched in the top bar's menu, which is closed again so it stays out of frame.
      async function layer(key: string) {
        await press("folkways.editor.layers", 200);
        await press(key === "wiring" ? "folkways.design.wiring" : "folkways.editor.layer." + key, 300);
        await press("folkways.editor.layers", 150);
      }
      const wiring = async () => (await panelElements(client)).find(e => e.id === "folkways.design.wiring.legend")?.text;
      if (subject === "ship") {
        await press("folkways.blueprints.new_ship");
        await orbit(0, 0, 0);
        const ship = (key: string, hold?: number) => press("folkways.ship_editor." + key, hold);
        const room = (key: string) => ship("room.folkways_vanilla.ship_" + key, 850);
        const port = (key: string) => ship("port." + key);
        // Clicking an occupied port focuses the adjoining room. Return to the whole hull before the next cut.
        async function follow(key: string) {
          await ship("port." + key, 380);
          await ship("fit", 450);
        }
        await shot("bridge", "A raised mount supports the lift balloon over the bridge and corridor", async () => {
          await room("cockpit");
          await ship("knob.gantry");
          await port("roof_mount");
          await room("lift");
          await follow("mount");
          await port("door");
          await room("corridor");
          await ship("knob.length.more", 240);
          await ship("knob.length.more");
          await ship("fit");
        });
        await shot("gardens", "Glazed gardens on both sides of the passage", async () => {
          for (const side of ["left", "right"]) {
            await port(side);
            await room("conservatory");
            await follow("door");
          }
          await port("front");
          await room("power");
        });
        await shot("drive", "Inspect the three shaft ports on the power room through the hull", async () => {
          await layer("wiring");
          await orbit(3.6, 40, 13, 0.86);
          await layer("wiring");
          await ship("fit");
        });
        await shot("fins", "Paired signal fins and the propeller engine", async () => {
          for (const side of ["left", "right"]) {
            await port(side + "_mount");
            await room("fin");
            await ship("knob.red");
            await follow("mount");
          }
          await port("front_drive");
          await room("reverser");
          await port("output");
          await room("engine");
          await input.move(client, { x: 230, y: 100 });
          await sleepMs(300);
          await input.click(client, { x: 230, y: 100 });
          await sleepMs(350);
        });
        await shot("flight", "Inspect the finished hull and save it to the colony shelf", async () => {
          await orbit(6, 102, -11, 1.04);
        });
        await ship("save", 800);
        expect((await panelElements(client)).some(e => e.id === "folkways.ship_editor.scene")).toBe(false);
        return;
      }

      const pattern = (key: string) => design("pattern.folkways_vanilla." + key, 700);
      const status = async () => (await panelElements(client)).find(e => e.id === "folkways.design.status")?.text;
      const choose = async (setting: string, option: string, remove?: string) => {
        await design("knob." + setting, 650);
        if (remove) await press("folkways.choice.option." + remove);
        await press("folkways.choice.option." + option);
        await press("folkways.choice.confirm", 700);
      };

      await design("open");
      await pattern("balloon_dock");
      await orbit(0, 0, 0);
      await shot("dock", "A timber mooring with a sunset balloon switches to ocean blue", async () => {
        await orbit(3.4, -48, -10, 0.97);
        await choose("color", "pattern.blue");
        await orbit(2.1, -25, -5);
        await design("name", 150);
        for (const c of "海潮港") {
          await input.key(client, { text: c });
          await sleepMs(180);
        }
        await design("save", 850);
      });
      await expect.poll(() => existsSync(path.join(client.instance.instanceDir, "folkways", "blueprint", "海潮港.nbt"))).toBe(true);

      await pattern("timber.cottage");
      await shot("cottage", "Choose a slate roof for the timber cottage and review its bill of materials", async () => {
        await choose("roof", "minecraft.deepslate_tiles", "minecraft.bricks");
        await design("materials", 1500);
        await design("materials", 150);
        await orbit(2, -36, -8, 0.98);
      });

      await pattern("city_wall");
      await shot("wall", "Raise the battlements by dragging their gold handle", async () => {
        const before = await status();
        await input.move(client, { x: 358, y: 260 });
        await sleepMs(300);
        await input.button(client, { action: "press" });
        try {
          for (let step = 1; step <= 15; step++) {
            await input.move(client, { x: 358, y: 260 - 2 * step });
            await sleepMs(24);
          }
        } finally {
          await input.button(client, { action: "release" });
        }
        await sleepMs(800);
        await input.move(client, { x: 180, y: 200 });
        await expect.poll(status).not.toBe(before);
        await design("fit", 450);
        await orbit(2.8, -24, -12, 1.34);
      });

      await design("district.folkways_vanilla.residential");
      await expect.poll(status).toMatch(/\d+ × \d+/);
      await design("sample.toggle", 800);
      await orbit(0, -29, 24, 1.15);
      await shot("district", "Grow sample buildings over the lots and swap the residential template", async () => {
        await design("sample.toggle", 1400);
        await design("sample.home", 650);
        await press("folkways.choice.option.folkways_vanilla.jp.house", 680);
        await press("folkways.choice.confirm", 1200);
        await design("reroll", 1200);
        await orbit(3.8, -37, -22);
      });

      await design("new");
      await shot("script", "Write a pagoda in the Starlark editor and preview it", async () => {
        await design("source", 650);
        await design("code", 0);
        await input.key(client, { keyCode: 65, modifiers: ["ctrl"] });
        for (const [index, line] of PAGODA.split("\n").entries()) {
          if (index) {
            await input.key(client, { keyCode: 257 });
            // Select the automatic indent before typing the complete line.
            await input.key(client, { keyCode: 268, modifiers: ["shift"] });
          }
          await input.key(client, { text: line });
          await sleepMs(90);
        }
        await sleepMs(550);
        await design("preview", 60);
        await expect.poll(status).toContain("1097");
        await design("fit");
        await design("back", 120);
        await orbit(3.2, 65, -14, 1.04);
      });

      await pattern("workshop");
      await shot("workshops", "Connect a pair of workshops with shafts and RS2 cables", async () => {
        await orbit(1.9, -20, -8);
        await design("knob.drive", 850);
        await design("knob.storage", 850);
        await design("duplicate", 300);
        await design("fit", 800);
        await orbit(2.4, -20, -6);
      });
      await shot("xray", "Trace both routes through the workshops to the storage network at the rear", async () => {
        await layer("wiring");
        await expect.poll(wiring).toMatch(/× [1-9]\d*.*× [1-9]/);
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
    } catch (error) {
      pair?.failing(error);
      throw error;
    } finally {
      await pair?.teardown(testInfo);
    }
  });
}

const PAGODA = `def draw(site):
    tower = {}
    for y in range(21):
        roof = y % 5 == 0
        radius = (7 if roof else 5) - y // 5
        for x in range(-radius, radius + 1):
            for z in range(-radius, radius + 1):
                a = max(x, -x)
                b = max(z, -z)
                rim = max(a, b) == radius
                if roof:
                    block = "dark_prismarine"
                    if rim:
                        block = "oxidized_copper"
                elif rim:
                    block = "smooth_sandstone"
                    if min(a, b) in [0, radius]:
                        block = "mangrove_planks"
                    elif y % 5 in [2, 3]:
                        block = "ochre_froglight"
                else:
                    continue
                pos = point(x, y, z)
                tower[pos] = "minecraft:" + block
    for y in range(21, 25):
        pos = point(0, y, 0)
        tower[pos] = "minecraft:gold_block"
    return [blocks("pagoda", tower)]`;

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
