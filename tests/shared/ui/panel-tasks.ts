import { platform } from "../harness/platform";
import { symbolPath } from "../../ldlib2/routes";
import { GUI_PACKAGE, SCREEN_ACCESS } from "../../platforms/ui";
import { defineTask, javaTask } from "@izakyl/blockwright-minecraft";
import type { Box } from "../../ldlib2";

// Actions that require the live panel rather than ordinary pointer or keyboard input.
function panelTask<Input, Output>(name: string, imports: string[], body: string) {
  const access = platform() === "neoforge2612" ? "ModularUIClientAccess" : "ModularUI";
  return defineTask<Input, Output>({
    name,
    side: "client",
    source: javaTask({
      imports: [`${GUI_PACKAGE}.ui.${access}`, "net.minecraft.client.Minecraft", ...imports],
      body: `var panel = ${access}.of(Minecraft.getInstance().${symbolPath(SCREEN_ACCESS)});\n${body}`,
    }),
  });
}

export const DESK_BOXES = panelTask<void, Box[]>("folkways.assistant.desk-boxes", [
  "io.github.izakyl.folkways.core.front.ui.screen.Desk",
], `
return Desk.occupied(panel).stream().map(box -> Map.of("x", box.x(), "y", box.y(),
    "width", box.width(), "height", box.height())).toList();
`);

export const OPEN_SEARCH_FOLDER = panelTask<void, boolean>("folkways.jech.folder", [
  "io.github.izakyl.folkways.core.front.api.ui.Picker",
  "net.minecraft.network.chat.Component",
], `
var picker = new Picker("folkways.jech.fixture", false, (word, key) -> {}).openRoots()
    .naming(folder -> Component.literal("建筑"));
picker.fill(List.of(
    new Picker.Leaf("iron", "test:build/iron", Component.literal("铁锭"), "folkways.jech.fixture.iron"),
    new Picker.Leaf("stone", "test:build/stone", Component.literal("石头"), "folkways.jech.fixture.stone")));
picker.size(230, 150).open(panel.ui.getRootElement(), Component.literal("JEC search fixture"), Set.of(), picked -> {});
return true;
`);

const dropImports = [
  "io.github.izakyl.folkways.core.front.api.ui.ItemDrops",
  "net.minecraft.core.registries.BuiltInRegistries",
  "net.minecraft.world.item.ItemStack",
];

// The picker and the card underneath it can both accept a drop.
export const DROP_IN_PICKER = panelTask<void, string>("folkways.picker-dialogs.drop", [
  ...dropImports,
  "net.minecraft.world.item.Items",
], `
var stack = new ItemStack(Items.OAK_LOG);
var target = ItemDrops.shown(panel).stream().filter(one -> one.drop().accepts(stack))
    .filter(one -> one.element().getId() == null || !one.element().getId().startsWith("folkways.card."))
    .findFirst().orElseThrow();
target.drop().take(stack);
return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
`);

export const DROP_ON_CARD = panelTask<{ id: string; item: string }, boolean>("folkways.picker-dialogs.drop-on-card", [
  ...dropImports,
  "io.github.izakyl.folkways.core.base.PlatformIds",
], `
var args = Args.of(ctx);
var id = args.string("id");
var stack = new ItemStack(BuiltInRegistries.ITEM.getOptional(PlatformIds.parse(args.string("item"))).orElseThrow());
var target = ItemDrops.shown(panel).stream()
    .filter(one -> id.equals(one.element().getId())).findFirst().orElseThrow();
if (!target.drop().accepts(stack)) return false;
target.drop().take(stack);
return true;
`);
