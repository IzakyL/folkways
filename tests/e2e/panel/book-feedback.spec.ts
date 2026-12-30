import { rules, setDay } from "../../platforms/game-rules";
import { earlyKitchen } from "../../platforms/cookery";
import { stackNbt } from "../../platforms/items";
import { expect, test } from "@playwright/test";
import { defineTask, input, javaTask, media, screen, tick, world, type MinecraftClient } from "@izakyl/blockwright-minecraft";
import { clickElement, panelElements, waitForElement } from "../../ldlib2";
import { foundColonyFast, foundingBox, isColonyMember, openColonyPanelViaBook, optInViaBook, waitForGroundedPlayer } from "../../shared/colony/colony-founding";
import { launchPair, type E2EPair } from "../../shared/harness/pair";
import { tracePath } from "../../shared/harness/out-paths";
import { seededServer } from "../../shared/harness/mod-settings";
import { BUDGET } from "../../shared/harness/budgets";
import { commandPos, frames } from "../../shared/harness/bw-helpers";
import { newRunId } from "../../shared/harness/run-id";
import { waitForResourceReload } from "../../shared/harness/resource-reload";
import { BOOK_TABS, facilityAt, openFacilityInBook } from "../../shared/ui/book-cards";
import { clickTab } from "../../shared/ui/colony-pages";
import { twins, type Vec } from "../../shared/harness/stage";

const SET_CHINESE = defineTask<void, string>({
  name: "folkways.ui-feedback.set-chinese", side: "client",
  source: javaTask({ imports: ["net.minecraft.client.Minecraft"], body: `
var mc=(Minecraft)ctx.client();mc.getLanguageManager().setSelected("zh_cn");mc.options.languageCode="zh_cn";
mc.reloadResourcePacks();return "zh_cn";
` }),
});
const READ_TRANSLATION = defineTask<void, Record<string, string>>({
  name: "folkways.ui-feedback.read-translations", side: "client",
  source: javaTask({ imports: ["net.minecraft.network.chat.Component"], body: `
var result=new LinkedHashMap<String,String>();
for(var key:List.of("item.minecraft.diamond","block.kaleidoscope_cookery.tea_tree","block.kaleidoscope_cookery.stove","folkways.doing.folkways_vanilla.taking_supplies.about","folkways.doing.folkways_vanilla.leaving_millstone"))
 result.put(key,Component.translatable(key,Component.translatable("item.minecraft.diamond")).getString());
return result;
` }),
});
const COLORS = ["white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"];
const FIXTURE = ["wool", "concrete", "terracotta", "stained_glass", "candle"]
  .flatMap(kind => COLORS.map(color => "minecraft:" + color + "_" + kind)).concat("minecraft:diamond");
const PREFIX = "folkways.metrics.stock.";

for (const stage of twins()) test(stage.title("book feedback: bounded stock search in client language and supply membership visibility"), async ({}, testInfo) => {
  test.setTimeout(BUDGET.heavy);
  let pair: E2EPair | undefined; const evidence: Record<string, any> = { stage: stage.kind };
  const run = newRunId();
  try {
    pair = await launchPair({ config: "blockwright.toml#" + (stage.kind === "ground" ? "cookery" : "cookery-sable"),
      server: { trace: tracePath("e2e", stage.name("book-feedback-server-" + run)), instance: seededServer(stage.name("book-feedback-server-" + run)) },
      client: { trace: tracePath("e2e", stage.name("book-feedback-client-" + run)), instance: stage.name("book-feedback-client-" + run) } });
    const { server, client } = pair;
    const grounded = await waitForGroundedPlayer(server); const name = grounded.name;
    const origin = { x: Math.round(grounded.pos.x) + 4, y: Math.round(grounded.pos.y), z: Math.round(grounded.pos.z) + 4 };
    await stage.lay(server, foundingBox(origin));
    const founded = await foundColonyFast(server, client, name, { origin, residentCount: 0, stage });
    await world.command(server, rules.fixedTime); await setDay(server);
    const boxes: Vec[] = Array.from({ length: 3 }, (_, i) => ({ x: origin.x + 3 + i, y: origin.y, z: origin.z + 6 }));
    for (let box = 0; box < boxes.length; box++) {
      const items = FIXTURE.slice(box * 27, box * 27 + 27).map((id, slot) => `{Slot:${slot}b,${stackNbt(id, id.endsWith(":diamond") ? 13 : 7)}}`);
      await world.command(server, `setblock ${commandPos(stage.at(boxes[box]!))} minecraft:barrel{Items:[${items.join(",")}]}`);
      expect((await optInViaBook(server, client, name, boxes[box]!, "chest", stage)).member).toBe(true);
    }
    const source = { x: origin.x - 6, y: origin.y, z: origin.z + 5 };
    const sourceAt = stage.at(source);
    expect(await facilityAt(server, name, sourceAt)).toBeNull();
    await world.command(server, `setblock ${commandPos(sourceAt)} folkways_vanilla:creative_supply_box`);
    expect(await facilityAt(server, name, sourceAt), "a placed but unclaimed source stays hidden").toBeNull();
    expect((await optInViaBook(server, client, name, source, "worksite", stage)).member).toBe(true);
    const facility = await facilityAt(server, name, sourceAt);
    expect(facility).toBeTruthy();
    await openColonyPanelViaBook(server, client, name, founded.standBlock, stage);
    await openFacilityInBook(server, client, facility!);
    evidence.claimed = await panelElements(client);
    // The book's native point gesture removes the same actual membership.
    await screen.dismiss(client);
    const stand = stage.stand(source);
    await world.command(server, `tp ${name} ${stand.x + 0.5} ${stand.y} ${stand.z + 1.5} 180 30`);
    await tick.sprint(server, 5);
    await stage.click({ server, client }, source, { player: name, button: "left" });
    await tick.sprint(server, 5);
    expect(await isColonyMember(server, source, stage)).toBe(false);
    await screen.dismiss(client);
    await openColonyPanelViaBook(server, client, name, founded.standBlock, stage);
    await clickTab(client, BOOK_TABS.facilities);
    await waitForElement(client, { id: `folkways.book.facility.${facility}` }, { state: "absent" });
    await clickElement(client, { id: "folkways.tab.metrics" });
    await clickElement(client, { id: "folkways.metrics.refresh" });
    await expect.poll(async () => (await stock(client)).length, { timeout: 15_000 }).toBe(60);
    const first = await stock(client);
    await clickElement(client, { id: "folkways.metrics.next" });
    await expect.poll(async () => (await stock(client)).some(id => !first.includes(id)), { timeout: 10_000 }).toBe(true);
    const second = await stock(client);
    expect(second.length).toBeLessThanOrEqual(60);
    expect(second.every(id => !first.includes(id)), "server pages do not repeat the first sixty rows").toBe(true);
    evidence.pages = [first, second];
    await search(client, "minecraft:");
    await expect.poll(() => stock(client), { timeout: 10_000 }).toEqual(first);
    await search(client, "concrete");
    await expect.poll(async () => (await stock(client)).length, { timeout: 10_000 }).toBe(16);
    expect((await stock(client)).every(id => id.endsWith("_concrete"))).toBe(true);
    await search(client, "MINECRAFT:DIAMOND");
    await expect.poll(() => stock(client), { timeout: 10_000 }).toEqual([PREFIX + "minecraft.diamond"]);
    const original = await Promise.all(boxes.map(async at => (await world.container(server, stage.at(at), { nbt: true })).nbt));
    await search(client, "this-item-does-not-exist");
    await expect.poll(async () => (await stock(client)).length, { timeout: 10_000 }).toBe(0);
    await waitForElement(client, { id: "folkways.metrics.empty" });
    await search(client, "");
    await expect.poll(() => stock(client), { timeout: 10_000 }).toEqual(first);
    await screen.dismiss(client);
    await client.run(SET_CHINESE, undefined);
    await waitForResourceReload(client);
    await expect.poll(async () => (await client.run(READ_TRANSLATION, undefined))["item.minecraft.diamond"], { timeout: 30_000 }).toBe("钻石");
    const words = await client.run(READ_TRANSLATION, undefined); evidence.translations = words;
    if (earlyKitchen) expect(words["block.kaleidoscope_cookery.stove"]).toBe("炉灶");
    else expect(words["block.kaleidoscope_cookery.tea_tree"]).toBe("茶树");
    expect(words["folkways.doing.folkways_vanilla.taking_supplies.about"]).toBe("领取补给：钻石");
    expect(words["folkways.doing.folkways_vanilla.leaving_millstone"]).toBe("离开石磨");
    await openColonyPanelViaBook(server, client, name, founded.standBlock, stage);
    await clickElement(client, { id: "folkways.tab.metrics" });
    await search(client, "钻石");
    await expect.poll(() => stock(client), { timeout: 10_000 }).toEqual([PREFIX + "minecraft.diamond"]);
    expect(await Promise.all(boxes.map(async at => (await world.container(server, stage.at(at), { nbt: true })).nbt)), "searching never moves or manufactures stock").toEqual(original);
    await world.command(server, `item replace block ${commandPos(stage.at(boxes[2]!))} container.26 with minecraft:diamond 23`);
    await clickElement(client, { id: "folkways.metrics.refresh" });
    await expect.poll(async () => {
      // Replacing a stack invalidates the inventory snapshot. Refresh queues observation,
      // which needs server ticks even when the client keeps rendering the pending page.
      await tick.sprint(server, 5);
      const elements = await panelElements(client);
      const root = elements.find(element => element.id === PREFIX + "minecraft.diamond");
      if (!root) return false;
      for (const child of elements.slice(root.index + 1)) {
        if (child.depth <= root.depth) break;
        if (child.text === "23") return true;
      }
      return false;
    }, { timeout: 10_000 }).toBe(true);
    evidence.filtered = await panelElements(client);
    await media.screenshot(client, { path: testInfo.outputPath("inventory-search-zh-cn.png") });
    await search(client, "");
    await expect.poll(async () => (await stock(client)).length, { timeout: 10_000 }).toBe(60);
  } catch (error) { pair?.failing(error); evidence.failure = String(error); throw error; }
  finally { await testInfo.attach("book-feedback-evidence.json", { body: JSON.stringify(evidence, null, 2), contentType: "application/json" }); await pair?.teardown(testInfo); }
});

async function stock(client: MinecraftClient) {
  return (await panelElements(client)).filter(e => e.id?.startsWith(PREFIX) && e.displayed).map(e => e.id!);
}
async function search(client: MinecraftClient, value: string) {
  await clickElement(client, { id: "folkways.metrics.search" });
  await input.key(client, { keyCode: 65, modifiers: ["ctrl"] });
  await input.key(client, { keyCode: 259 });
  if (value) await input.key(client, { text: value });
  await frames(client, 3);
}
