import { expect } from "@playwright/test";
import { input, type MinecraftClient } from "@izakyl/blockwright-minecraft";
import { ancestorsOf, panelElements, visibleBox } from "../../ldlib2";
import { frames } from "../harness/bw-helpers";

/** The middle of an element that is in sight, in whole pixels. */
export async function middleOf(client: MinecraftClient, id: string) {
  const all = await panelElements(client);
  const box = visibleBox(all, all.find(element => element.id === id)!);
  expect(box, `${id} is in sight`).toBeTruthy();
  return { x: Math.round(box!.x + box!.width / 2), y: Math.round(box!.y + box!.height / 2) };
}

/** Picks a line by its dots with Ctrl held. */
export async function pickGrip(client: MinecraftClient, id: string) {
  const at = await middleOf(client, id);
  await input.move(client, at);
  await frames(client, 2);
  await input.click(client, at, { button: "left", modifiers: ["ctrl"] });
  await frames(client, 4);
}

/**
 * Presses the dots of a line on a page of groups and carries them towards the target, waiting at the edge of what
 * scrolls the line (the outermost scroll view around it) for the target to come into sight. `during` runs before the
 * button is let go.
 */
export async function dragGrip(client: MinecraftClient, from: string, to: string, during?: () => Promise<void>) {
  await input.move(client, await middleOf(client, from));
  await frames(client, 2);
  await input.button(client, { button: "left", action: "press" });
  await frames(client, 2);
  const start = await middleOf(client, from);
  await input.move(client, { x: start.x + 20, y: start.y });
  await frames(client, 2);
  const inSight = async () => {
    const all = await panelElements(client);
    const target = all.find(element => element.id === to);
    const box = target && visibleBox(all, target);
    return !!box && box.height >= target.height - 1 && !under(all, target);
  };
  // Lines kept in sight at the top of a list lie over those scrolled past.
  const under = (all: Awaited<ReturnType<typeof panelElements>>, target: (typeof all)[number]) => all.some(other =>
    other.id !== to && /\.(colony|groups\.group\.[0-9a-f-]+)$/.test(other.id ?? "") && !!visibleBox(all, other)
    && other.y < target.y + target.height - 1 && target.y < other.y + other.height - 1);
  for (let wait = 0; wait < 150 && !await inSight(); wait++) {
    const all = await panelElements(client);
    const port = ancestorsOf(all, all.find(element => element.id === from)!)
      .filter(element => element.classes?.some(name => name.includes("view-port")))
      .reduce((outer, element) => element.depth < outer.depth ? element : outer);
    // A long list lays out only what is near; heads out of reach stand above.
    const target = all.find(element => element.id === to);
    const up = !target || target.y < port.y || under(all, target);
    await input.move(client, { x: start.x + 20, y: Math.round(up ? port.y + 6 : port.y + port.height - 6) });
    await frames(client, 4);
    // Away from the edge the list stands still to be looked at.
    await input.move(client, { x: start.x + 20, y: Math.round(port.y + port.height / 2) });
    await frames(client, 2);
  }
  // Near the edge the list still creeps: follow the target until it stands still.
  let target = await middleOf(client, to);
  for (let last = -1; last !== target.y; target = await middleOf(client, to)) {
    last = target.y;
    await input.move(client, target);
    await frames(client, 12);
  }
  await input.move(client, { x: target.x + 2, y: target.y });
  await frames(client, 3);
  await during?.();
  await input.button(client, { button: "left", action: "release" });
  await frames(client, 4);
}
