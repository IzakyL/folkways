import { expect } from "@playwright/test";
import { frames } from "../shared/harness/bw-helpers";
import type { EditorRig } from "./editor.take";
import { sleepMs } from "./promo-kit";

export async function filmShip({ client, shot, press, glide, key, orbit, probe, clickHere, layer, shown, drag }: EditorRig) {
  const ship = "folkways.ship_editor.";
  const room = (id: string) => ship + "room.folkways_vanilla.ship_" + id;
  const fit = async (zoom: number) => {
    await key(70, 500);
    await orbit(0.45, 0, 0, zoom);
  };

  // Use the screen projection to aim, then check the live snap before committing.
  async function dock(part: string, port: string) {
    await press(room(part), 200);
    const read = await probe();
    const target = read.marks.find(mark => mark.port === port);
    expect(target?.fits, JSON.stringify(read.marks)).toBeGreaterThan(0);
    await glide(target!, 850);
    await frames(client, 4);
    await expect.poll(async () => (await probe()).aim?.port).toBe(port);
    await sleepMs(550);
    await clickHere(600);
    expect((await probe()).marks.map(mark => mark.port)).not.toContain(port);
  }

  await press("folkways.blueprints.new_ship");
  await orbit(0, 0, 0);
  await shot("keel", "Start with a keel gallery and snap the cockpit onto its forward doorway", async () => {
    await press(ship + "tray");
    const tray = (await shown("folkways.window.editor.ship.tray"))!;
    await drag({ x: tray.x + 34, y: tray.y + 10 }, { x: 40, y: tray.y + 10 });
    await press(room("keel"), 650);
    await orbit(1.8, 92, -10, 1.55);
    await dock("cockpit", "bridge");
    await fit(1.2);
  });
  await shot("envelope", "Mount the envelope, then attach its cruciform tail", async () => {
    await orbit(1.6, -35, 5, 3.12);
    await dock("envelope", "mast");
    await fit(1.17);
    await glide({ x: 738, y: 9 });
    await orbit(2.5, -62, -18, 1.42);
    await dock("tail", "tail");
    await fit(1.12);
  });
  await shot("engines", "Fit matching pusher nacelles to the two aft outriggers", async () => {
    await orbit(2, -33, -5);
    await fit(1.04);
    await dock("nacelle", "port");
    await orbit(1.5, -14, 0);
    await dock("nacelle", "starboard");
  });

  // Clear the panels between shots so the reveal cuts straight to the completed ship.
  await key(256);
  await press(ship + "tray");
  await press("folkways.window.close.editor.ship.inspector");
  await press("folkways.window.close.editor.ship.tree");
  await layer("ports", 160);
  await glide({ x: 738, y: 9 });
  await shot("flight", "Orbit the completed rigid airship from its twin propellers around to the bow", async () => {
    await orbit(7.5, -136, 9, 0.87);
  });
}
