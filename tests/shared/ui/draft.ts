import { expect } from "@playwright/test";
import { tick, type MinecraftClient, type MinecraftServer } from "@izakyl/blockwright-minecraft";
import { ancestorsOf, clickElement, panelElements } from "../../ldlib2";
import { frames } from "../harness/bw-helpers";

export const DRAFT = "folkways.draft.";

/** Whether an element is on screen, with everything around it. */
export async function onShow(client: MinecraftClient, id: string) {
  const all = await panelElements(client);
  const element = all.find(one => one.id === id);
  return !!element && element.displayed !== false && ancestorsOf(all, element).every(parent => parent.displayed !== false);
}

async function until(server: MinecraftServer, client: MinecraftClient, message: string, check: () => Promise<boolean>) {
  await expect.poll(async () => {
    await tick.sprint(server, 5);
    await frames(client, 4);
    return check();
  }, { message, timeout: 15_000 }).toBe(true);
}

/** Saves what the book says is not saved, by way of the list of changes; `during` runs while that is shown. */
export async function saveDraft(server: MinecraftServer, client: MinecraftClient, during?: () => Promise<void>) {
  await until(server, client, "the book says something is not saved", () => onShow(client, DRAFT + "save"));
  await clickElement(client, { id: DRAFT + "save" });
  await until(server, client, "the changes are listed", () => onShow(client, DRAFT + "reviewing.save"));
  await during?.();
  await clickElement(client, { id: DRAFT + "reviewing.save" });
  await until(server, client, "everything is saved", async () => !await onShow(client, DRAFT + "bar"));
}
