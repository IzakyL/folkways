import { expect, test } from "@playwright/test";
import { defineTask, javaTask } from "@izakyl/blockwright-minecraft";
import { existsSync, readdirSync } from "node:fs";
import path from "node:path";
import { REPO_ROOT, VisualRun } from "../shared/capture/visual-kit";
import { QUIET_TOASTS, SET_GUI_SCALE } from "../shared/capture/ponder";
import { launchPair, type E2EPair } from "../shared/harness/pair";
import { seededOffThreadServer } from "../shared/harness/mod-settings";
import { tracePath } from "../shared/harness/out-paths";
import { newRunId } from "../shared/harness/run-id";
import { BUDGET } from "../shared/harness/budgets";
import { frames } from "../shared/harness/bw-helpers";
import { waitForGroundedPlayer } from "../shared/colony/colony-founding";

// Read the shipped assets so newly introduced icons cannot silently be left out of the review sheet.
function sprites(folders: string[]) {
  return ["core", "vanilla"].flatMap(mod => folders.flatMap(folder => {
    const dir = path.join(REPO_ROOT, "mods", "common", mod, "src/main/resources/assets",
      `folkways_${mod}`, "textures/gui/sprites", folder);
    if (!existsSync(dir)) {
      return [];
    }
    return readdirSync(dir, { withFileTypes: true })
      .filter(file => file.isFile() && file.name.endsWith(".png"))
      .map(file => `folkways_${mod}:${folder}/${file.name.slice(0, -4)}`);
  })).sort();
}

function rawTextures() {
  return [
    ["core", "gui"],
    ["core", "gui/card"],
    ["core", "gui/desk"],
    ["assistant", "gui/assistant"],
  ].flatMap(([mod, folder]) => {
    const dir = path.join(REPO_ROOT, "mods", "common", mod, "src/main/resources/assets", `folkways_${mod}`, "textures", folder);
    return readdirSync(dir, { withFileTypes: true })
      .filter(file => file.isFile() && file.name.endsWith(".png"))
      .map(file => `folkways_${mod}:textures/${folder}/${file.name}`);
  }).sort();
}

const SHOW = defineTask<{ ids: string; title: string }, number>({
  name: "folkways.visual.icon-atlas", side: "client",
  source: javaTask({
    imports: ["com.mojang.blaze3d.platform.NativeImage", "net.minecraft.client.Minecraft", "net.minecraft.client.gui.GuiGraphics",
      "net.minecraft.client.gui.screens.Screen", "net.minecraft.network.chat.Component",
      "net.minecraft.resources.ResourceLocation", "io.github.izakyl.folkways.core.front.api.ui.Signs"],
    body: `
var args = Args.of(ctx);
var mc = Minecraft.getInstance();
mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
mc.getToasts().clear();
var ids = Arrays.stream(args.string("ids").split(",")).map(ResourceLocation::parse).toList();
var raw = new HashMap<ResourceLocation, int[]>();
for (var id : ids) {
    if (id.getPath().startsWith("textures/")) {
        try (var stream = mc.getResourceManager().getResourceOrThrow(id).open();
             var image = NativeImage.read(stream)) {
            raw.put(id, new int[] {image.getWidth(), image.getHeight()});
        }
        continue;
    }
    var contents = mc.getGuiSprites().getSprite(id).contents();
    if (!contents.name().equals(id)) {
        throw new IllegalStateException("Missing atlas sprite " + id);
    }
    var dark = Signs.onDark(id);
    if (!mc.getGuiSprites().getSprite(dark).contents().name().equals(dark)) {
        throw new IllegalStateException("Missing dark-background sprite " + dark);
    }
}
if (mc.getWindow().getGuiScaledHeight() < 29 + ((ids.size() + 2) / 3) * 21
        || mc.getWindow().getGuiScaledWidth() < 490) {
    throw new IllegalStateException("Window too small for icon sheet");
}
mc.setScreen(new Screen(Component.literal(args.string("title"))) {
    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, 0xFF20262B);
        graphics.drawString(font, getTitle(), 12, 10, 0xFFFFFFFF, false);
        int columns = 3;
        int rows = (ids.size() + columns - 1) / columns;
        int cell = (width - 24) / columns;
        for (int i = 0; i < ids.size(); i++) {
            var id = ids.get(i);
            int x = 12 + (i / rows) * cell;
            int y = 29 + (i % rows) * 21;
            graphics.fill(x, y, x + 18, y + 18, 0xFFF0E8D8);
            graphics.fill(x + 20, y, x + 38, y + 18, 0xFF151A20);
            drawIcon(graphics, id, x, y);
            drawIcon(graphics, raw.containsKey(id) ? id : Signs.onDark(id), x + 20, y);
            String label = id.getNamespace().substring("folkways_".length(), "folkways_".length() + 1).toUpperCase(Locale.ROOT)
                + " " + id.getPath().substring(id.getPath().lastIndexOf('/') + 1).replace(".png", "");
            graphics.drawString(font, label, x + 42, y + 5, 0xFFE4E4E4, false);
        }
    }

    private void drawIcon(GuiGraphics graphics, ResourceLocation id, int x, int y) {
        if (raw.containsKey(id)) {
            int w = raw.get(id)[0];
            int h = raw.get(id)[1];
            graphics.blit(id, x + (18 - w) / 2, y + (18 - h) / 2, 0, 0, w, h, w, h);
            return;
        }
        var contents = mc.getGuiSprites().getSprite(id).contents();
        int w = contents.width();
        int h = contents.height();
        graphics.blitSprite(id, x + (18 - w) / 2, y + (18 - h) / 2, w, h);
    }
});
return ids.size();
`,
  }),
});

test("shipped GUI icons at native size on light and dark backgrounds", async ({}, testInfo) => {
  test.setTimeout(BUDGET.heavy);
  const run = new VisualRun("icon-atlas");
  const runId = newRunId();
  let pair: E2EPair | undefined;
  try {
    pair = await launchPair({
      config: "blockwright.toml#assistant-screenshot",
      server: { trace: tracePath("visual", "icon-atlas-server"), instance: seededOffThreadServer(`icon-atlas-server-${runId}`) },
      client: { trace: tracePath("visual", "icon-atlas-client"), instance: `icon-atlas-client-${runId}` },
    });
    const { server, client } = pair;
    await waitForGroundedPlayer(server);
    await client.run(SET_GUI_SCALE, { scale: 2 });
    for (const group of [
      { name: "doing", title: "Resident actions", ids: sprites(["doing"]) },
      { name: "vocations", title: "Vocations and groups", ids: sprites(["vocation", "vocation_group"]) },
      { name: "symbols", title: "Facilities, glyphs, HUD and storage", ids: sprites(["delegation", "glyph", "hud", "toms"]) },
      { name: "debug", title: "Debug card sections", ids: sprites(["debug"]) },
      { name: "buttons", title: "Assistant and standalone GUI textures", ids: rawTextures() },
    ]) {
      const { ids } = group;
      expect(ids.length).toBeGreaterThan(0);
      expect(await client.run(SHOW, { ids: ids.join(","), title: group.title })).toBe(ids.length);
      await frames(client, 5);
      await client.run(QUIET_TOASTS);
      await run.shot(client, group.name, { subject: group.title, worldState: { ids }, hard: true });
    }
    run.expectTaken(["doing", "vocations", "symbols", "debug", "buttons"]);
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});
