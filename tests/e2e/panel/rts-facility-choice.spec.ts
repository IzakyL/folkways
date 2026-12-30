import { combat } from "../../platforms/combat";
import { java } from "../../platforms/java";
import { rules } from "../../platforms/game-rules";
import { expect, test } from "@playwright/test";
import { defineTask, input, javaTask, media, tick } from "@izakyl/blockwright-minecraft";
import { clickElement, hoverElement, panelElements, selectElement, waitForElement } from "../../ldlib2";
import { waitForGroundedPlayer } from "../../shared/colony/colony-founding";
import { foundBookColony, layFloor, openRtsTool, pickBuildMode, pickRtsTool } from "../../shared/combat/overhead";
import { PREPARE_RESIDENTS, PROJECT, type Vec } from "../../shared/combat/rts-fixtures";
import { BUDGET } from "../../shared/harness/budgets";
import { frames } from "../../shared/harness/bw-helpers";
import { launchPair, type E2EPair } from "../../shared/harness/pair";
import { newRunId } from "../../shared/harness/run-id";
import { mustCommand } from "../../shared/ui/world-ui";

const FACILITY = "folkways.card.";
const chip = (choice: string, option: string) => ({ id: `${FACILITY}choice.${choice}.${option}` });

test("RTS facility card choices save a parameter and run a routine with the chosen value", async ({}, testInfo) => {
  test.setTimeout(BUDGET.standard);
  let pair: E2EPair | undefined;
  try {
    const run = newRunId();
    pair = await launchPair({
      config: "blockwright.toml#rts",
      server: { instance: `rts-choice-server-${run}` },
      client: { instance: `rts-choice-client-${run}` },
      snapshot: { entityTypes: ["folkways_vanilla:resident"] },
    });
    const { server, client } = pair;
    const player = await waitForGroundedPlayer(server);
    const origin = { x: Math.round(player.pos.x) + 4, y: Math.round(player.pos.y), z: Math.round(player.pos.z) + 4 };
    for (const command of ["difficulty peaceful", rules.noMobSpawning, rules.fixedTime,
      "time set noon"]) {
      await mustCommand(server, command);
    }
    await layFloor(server, { x: origin.x - 16, z: origin.z - 10 }, { x: origin.x + 16, z: origin.z + 24 }, origin.y);
    const { colony } = await foundBookColony(server, client, player.name, origin, 1);
    expect(await server.run(PREPARE_RESIDENTS, { colony, ...origin, count: 1 })).toHaveLength(1);
    const site = { ...origin, z: origin.z + 10, colony };
    await server.run(SET_UP_GEARBOX, site);
    await mustCommand(server, `tp ${player.name} ${origin.x + 0.5} ${origin.y} ${origin.z + 2.5} 0 0`);
    await tick.sprint(server, 10);
    await frames(client, 10);
    await openRtsTool(client);
    await tick.sprint(server, 20);
    await frames(client, 5);

    const pickFacility = async () => {
      const at = await client.run(PROJECT, { ...site, entity: "" });
      await input.click(client, { x: at.x, y: at.y }, { button: "left" });
      await waitForElement(client, { id: "folkways.card.body" });
    };
    const card = () => panelElements(client);
    const opener = (choice: string) => ({ id: `${FACILITY}choice.${choice}.open` });
    const chosen = async (choice: string, option: string, label: string) => {
      const elements = await card();
      const segment = selectElement(elements, chip(choice, option));
      return segment ? segment.classes?.includes("folkways_chosen") ?? false
        : selectElement(elements, opener(choice)) !== undefined && elements.some(element => element.text === label);
    };
    const choose = async (choice: string, option: string, label: string) => {
      if (selectElement(await card(), chip(choice, option))) {
        await clickElement(client, chip(choice, option));
      } else {
        await clickElement(client, opener(choice));
        await clickElement(client, { text: label });
        await clickElement(client, { text: "Confirm" });
      }
    };

    // Neighbouring facilities each wear a mark over their bodies. A click on a mark opens that facility's menu
    // beside it, even while another menu is open.
    const reading = (_offset: number, title: string) => client.run(MARK, { title });
    // The three central facilities are less than a block apart, so their marks stand close together.
    const labels = [[-5, "Port"], [-0.5, "Left"], [0, "Gearbox"], [0.5, "Right"], [5, "Starboard"]] as const;
    await expect.poll(async () => {
      const hits = [];
      for (const [offset, title] of labels) {
        hits.push(await reading(offset, title));
      }
      return hits.every(hit => hit.y >= 0);
    }, { timeout: 12_000 }).toBe(true);
    await shoot(client, testInfo, "choice-dense", 1);
    for (const [offset, title] of [labels[0], labels[4], labels[2]]) {
      const pixel = await reading(offset, title);
      expect(pixel.y, title).toBeGreaterThanOrEqual(0);
      await input.click(client, pixel, { button: "left" });
      await waitForElement(client, { text: title });
      expect((await card()).some(element => element.id === "folkways.window.folkways_menu")).toBe(true);
    }
    // A click on an open menu's mark closes it again: only the gearbox's menu stays.
    for (const [offset, title] of [labels[0], labels[4]]) {
      await input.click(client, await reading(offset, title), { button: "left" });
      await expect.poll(async () => (await card()).some(element => element.text === title)).toBe(false);
    }
    await waitForElement(client, opener("gear"));
    expect(selectElement(await card(), { id: FACILITY + "choice.shell" }), "the shell is a build setting").toBeUndefined();

    // The build side shows the saved shell setting; the dock may present it as a picker instead of segments.
    await pickBuildMode(client);
    await frames(client, 5);
    await pickFacility();
    expect((await server.run(READ_GEARBOX, site)).shell).toBe("he");
    await expect.poll(() => chosen("shell", "he", "Explosive")).toBe(true);
    await shoot(client, testInfo, "choice-scale-2", 2);
    await shoot(client, testInfo, "choice-scale-3", 3);
    await setGuiScale(client, 2);

    await choose("shell", "shrapnel", "Shrapnel");
    await expect.poll(async () => {
      await tick.sprint(server, 10);
      await frames(client, 3);
      return { shell: (await server.run(READ_GEARBOX, site)).shell, chosen: await chosen("shell", "shrapnel", "Shrapnel") };
    }).toEqual({ shell: "shrapnel", chosen: true });

    // The control side has the choice with `run`: it saves the value, then runs its routine.
    await pickRtsTool(client);
    await frames(client, 5);
    await pickFacility();
    // Hover opens the choices beside the row. Escape dismisses just that submenu.
    const gear = opener("gear");
    const high = chip("gear", "high");
    await waitForElement(client, gear);
    expect(selectElement(await card(), high)).toBeUndefined();
    await hoverElement(client, gear);
    const option = (await waitForElement(client, high))!;
    const choices = await card();
    const row = selectElement(choices, gear)!;
    expect(selectElement(choices, chip("gear", "low"))?.classes).toContain("folkways_chosen");
    expect(option.classes ?? []).not.toContain("folkways_chosen");
    expect(option.x >= row.x + row.width || option.x + option.width <= row.x,
      "the options stand beside the gear row").toBe(true);
    await input.key(client, { keyCode: 256 });
    await waitForElement(client, high, { state: "absent" });
    await waitForElement(client, gear);
    // They stay away though a changed status redraws the row under the resting pointer.
    const told = await client.run(TOLD, { name: "Gearbox" });
    await server.run(THROW_LEVER, { ...site, on: true });
    await expect.poll(async () => {
      await tick.sprint(server, 10);
      await frames(client, 3);
      return client.run(TOLD, { name: "Gearbox" });
    }).not.toBe(told);
    await frames(client, 60);
    expect(selectElement(await card(), high), "a redraw must not bring dismissed choices back").toBeUndefined();
    await server.run(THROW_LEVER, { ...site, on: false });
    expect((await server.run(READ_GEARBOX, site)).gear).toBe("low");

    // Choosing the option takes effect immediately, without a confirmation dialog.
    await clickElement(client, gear);
    await clickElement(client, high);
    await waitForElement(client, high, { state: "absent" });
    await expect.poll(async () => {
      await tick.sprint(server, 15);
      await frames(client, 3);
      const { gear, lever, completed } = await server.run(READ_GEARBOX, site);
      return { gear, lever, completed };
    }, { timeout: 45_000 }).toEqual({ gear: "high", lever: true, completed: "shift" });

    // Returning to the build side, the shell choice is disabled while the lever is on.
    await pickBuildMode(client);
    await frames(client, 5);
    await pickFacility();
    await expect.poll(async () => {
      await tick.sprint(server, 10);
      await frames(client, 3);
      const elements = await card();
      return (selectElement(elements, chip("shell", "solid")) ?? selectElement(elements, opener("shell")))?.active;
    }).toBe(false);
    await shoot(client, testInfo, "choice-disabled-scale-2", 2);
  } catch (error) {
    pair?.failing(error);
    throw error;
  } finally {
    await pair?.teardown(testInfo);
  }
});

async function shoot(client: E2EPair["client"], testInfo: import("@playwright/test").TestInfo, name: string,
  scale: number) {
  await setGuiScale(client, scale);
  const path = testInfo.outputPath(`${name}.png`);
  await media.screenshot(client, { path, hideGui: false });
  await testInfo.attach(name, { path, contentType: "image/png" });
}

async function setGuiScale(client: E2EPair["client"], scale: number) {
  await client.run(GUI_SCALE, { scale });
  await frames(client, 5);
}

const GUI_SCALE = defineTask<{ scale: number }, boolean>({
  name: "folkways.rts-facility-choice.gui-scale", side: "client",
  source: javaTask({
    imports: ["net.minecraft.client.Minecraft"],
    body: `var mc = Minecraft.getInstance(); mc.options.guiScale().set((int) Args.of(ctx).number("scale"));
mc.${java.resizeGui}; mc.${combat.toasts}.clear(); return true;`,
  }),
});

const SERVER_IMPORTS = [
  "net.minecraft.server.MinecraftServer",
  "net.minecraft.core.BlockPos",
  "net.minecraft.world.level.block.Blocks",
  "net.minecraft.world.level.block.LeverBlock",
  "io.github.izakyl.folkways.core.colony.api.Colonies",
  "io.github.izakyl.folkways.core.facility.api.DefinedFacilities",
];

const SCENE = `
var args = Args.of(ctx);
var server = (MinecraftServer) ctx.server();
var level = server.overworld();
var colony = Colonies.of(server, UUID.fromString(args.string("colony"))).orElseThrow();
var facilities = DefinedFacilities.of(colony).orElseThrow();
int x = (int) args.integer("x"), y = (int) args.integer("y"), z = (int) args.integer("z");
var lever = new BlockPos(x, y, z);
String name = "Gearbox";
`;

// A lever facility whose card has two choices: one only saves a parameter, the other also runs `shift`, a routine
// that throws the lever for the high gear.
const SET_UP_GEARBOX = defineTask<Vec & { colony: string }, boolean>({
  name: "folkways.rts-facility-choice.set-up", side: "server",
  source: javaTask({
    imports: [...SERVER_IMPORTS, java.idClass,
      "io.github.izakyl.folkways.core.facility.api.Routine", "io.github.izakyl.folkways.core.facility.api.Routines",
      "io.github.izakyl.folkways.core.facility.api.control.Value", "io.github.izakyl.folkways.core.plan.api.Refinement",
      "net.minecraft.world.level.block.state.properties.AttachFace"],
    body: SCENE + `
var shift = ${java.idType}.tryParse("folkways_core:e2e_choice_shift");
Routines.register(new Routine() {
  public ${java.idType} id() { return shift; }

  public Optional<Refinement.Change> expand(Call call) {
    if (!(call.arguments().get("gear") instanceof Value.Text gear)) {
      return Optional.empty();
    }
    return Routines.of(Routines.WRITE_ALL).orElseThrow().expand(new Call(call.id(), call.owner(), call.facility(),
      call.site(), call.parameters(), Map.of("lever", Value.of(gear.value().equals("high"))), call.readings(),
      call.rig()));
  }
});
for (int side = -2; side <= 2; side++) {
  int column = x + side;
  String title = List.of("Port", "Left", name, "Right", "Starboard").get(side + 2);
  double offset = Math.abs(side) == 2 ? side * 1.5 : -side * 0.5;
  level.setBlockAndUpdate(new BlockPos(column, y, z), Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.FLOOR));
  var data = Map.of(
    "name", title,
    "extent", Map.of("elements", List.of(Map.of("space", Map.of("dimension", level.dimension().${combat.dimensionId}.toString()),
      "min", List.of(column, y, z), "max", List.of(column, y, z)))),
    "controls", Map.of("lever", Map.of("part", "lever", "offset", List.of(0, 0, 0))),
    "parameters", Map.of("gear", "low"),
    "routines", Map.of("shift", Map.of("use", shift.toString())),
    "triggers", Map.of("shift", Map.of("kind", "manual", "routine", "shift")),
    "ui", Map.of("places", Map.of("control_info", List.of(offset + 0.5, 2, 0.5),
        "control_control", List.of(offset + 0.5, 2, 0.5)),
      "card", Map.of("build", List.of(Map.of("choice", "shell", "label", "Shell", "options", List.of("solid", "he", "shrapnel"),
        "labels", List.of("Solid", "Explosive", "Shrapnel"),
        "icons", List.of("minecraft:iron_ingot", "minecraft:tnt", "minecraft:flint"),
        "default", "he", "enabled_when", Map.of("lever", false))),
      "control", List.of(Map.of("choice", "gear", "label", "Gear", "icon", "minecraft:repeater", "options", List.of("low", "high"),
        "labels", List.of("Low", "High"), "run", "shift"),
      Map.of("readout", "lever", "as", "light", "label", "High gear")))));
  var problems = facilities.apply(facilities.preview(title, Optional.of(data)));
  if (!problems.isEmpty()) {
    throw new IllegalStateException(problems.toString());
  }
}
return true;`,
  }),
});

const READ_GEARBOX = defineTask<Vec & { colony: string }, { shell: string; gear: string; lever: boolean; completed: string }>({
  name: "folkways.rts-facility-choice.read", side: "server",
  source: javaTask({ imports: SERVER_IMPORTS, body: SCENE + `
var view = facilities.read(name).orElseThrow();
var parameters = (Map<?, ?>) view.data().get("parameters");
return Map.of("shell", parameters.get("shell"), "gear", parameters.get("gear"),
  "completed", view.recent().filter(result -> result.ending().equals("done")).map(result -> result.routine()).orElse(""),
  "lever", level.getBlockState(lever).getValue(LeverBlock.POWERED));
` }),
});

// Where a facility's mark stands on the screen, by its facility's name; y is -1 while it is not marked there.
const THROW_LEVER = defineTask<Vec & { colony: string; on: boolean }, boolean>({
  name: "folkways.rts-facility-choice.throw-lever", side: "server",
  source: javaTask({ imports: SERVER_IMPORTS, body: SCENE + `
return level.setBlockAndUpdate(lever, level.getBlockState(lever).setValue(LeverBlock.POWERED, args.flag("on", true)));`,
  }),
});

/** What the server last told this client about a facility, as text that differs when it does. */
const TOLD = defineTask<{ name: string }, string>({
  name: "folkways.rts-facility-choice.told", side: "client",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.command.combat.net.ClientUnits"],
    body: `
var name = Args.of(ctx).string("name");
var id = ClientUnits.units().stream().filter(unit -> unit.name().getString().equals(name)).findFirst().orElseThrow().id();
return String.valueOf(ClientUnits.facilityStatus(id).map(status -> status.readings()));
`,
  }),
});

const MARK = defineTask<{ title: string }, { x: number; y: number }>({
  name: "folkways.rts-facility-choice.mark", side: "client",
  source: javaTask({
    imports: ["io.github.izakyl.folkways.core.front.client.ControlMarks",
      "io.github.izakyl.folkways.core.command.combat.net.ClientUnits"],
    body: `
var title = Args.of(ctx).string("title");
for (var mark : ControlMarks.shown()) {
  if (!mark.edge() && ClientUnits.unit(mark.id()).filter(unit -> unit.name().getString().equals(title)).isPresent()) {
    return Map.of("x", (double) mark.x(), "y", (double) mark.y());
  }
}
return Map.of("x", -1.0, "y", -1.0);
`,
  }),
});
