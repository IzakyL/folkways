import { input } from "@izakyl/blockwright-minecraft";
import { expect } from "@playwright/test";
import path from "node:path";
import type { EditorRig } from "./editor.take";
import { sleepMs } from "./promo-kit";

const parts = ["01_arcade", "02_gallery", "03_dial", "04_crown"];
export const houseFiles = {
  client: Object.fromEntries(parts.map(id => [
    `folkways/pattern/clockworks/${id}.star`, path.resolve("tests/promo/editor-clock", id + ".star"),
  ])),
};

export async function filmHouse({ client, shot, press, glide, drag, key, orbit, probe, shown }: EditorRig) {
  const design = "folkways.design.";
  const part = (index: number) => design + "pattern.local.clockworks." + parts[index];

  // Project the centre of the top face. All four modules have odd footprints and a common centre.
  async function stack(index: number, height: number) {
    const box = (await probe()).solid!;
    const target = [(box.min[0] + box.max[0] + 1) / 2, box.max[1] + 1, (box.min[2] + box.max[2] + 1) / 2];
    const [top] = (await probe([target])).points;
    const row = (await shown(part(index)))!;
    const start = { x: Math.round(row.x + row.width / 2), y: Math.round(row.y + row.height / 2) };
    await drag(start, top, 1150);
    await expect.poll(async () => (await probe()).solid).toEqual({
      min: box.min, max: [box.max[0], box.max[1] + height, box.max[2]],
    });
    await sleepMs(450);
    await key(70, 600);
  }

  await press(design + "open");
  await orbit(0, 0, 0);
  await shot("foundation", "Open an empty drawing and lay a stone arcade", async () => {
    await press(design + "tray");
    const tray = (await shown("folkways.window.editor.design.tray"))!;
    await drag({ x: tray.x + 34, y: tray.y + 10 }, { x: 40, y: tray.y + 10 });
    await press(design + "search", 120);
    await input.key(client, { text: "clockworks" });
    await sleepMs(600);
    await press(part(0), 950);
    await expect.poll(async () => (await probe()).solid).toBeDefined();
    await orbit(1.4, -19, 8, 1.46);
  });
  await shot("walls", "Stack the timber gallery and four clock faces on the archways", async () => {
    await stack(1, 6);
    await orbit(1.4, 32, 0, 1.42);
    await stack(2, 10);
    await orbit(1.2, 15, -5, 1.4);
  });
  await shot("roof", "Drop the copper spire onto the centre of the clock", async () => {
    await stack(3, 14);
    await press(design + "tray");
    await key(256);
    await press("folkways.window.close.editor.design.inspector", 180);
    await glide({ x: 738, y: 9 });
    await orbit(0.5, 0, 0, 1.1);
  });
  await shot("reveal", "Orbit the completed clock tower from arcade to finial", async () => {
    await orbit(5.8, -115, -26, 1.07);
  });
}
