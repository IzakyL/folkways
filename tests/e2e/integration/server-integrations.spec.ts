import { expect, test } from "@playwright/test";
import { defineTask, javaTask, type MinecraftServer, tick, world } from "@izakyl/blockwright-minecraft";
import { restoreBlockEntity } from "../../platforms/items";
import { sameStack, tagLot } from "../../platforms/storage";
import { withServer } from "../../shared/harness/server";

const well = defineTask<void, number>({
  name: "folkways.server.patterns",
  side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.build.draft.Chosen",
      "io.github.izakyl.folkways.core.build.draft.Commission",
      "io.github.izakyl.folkways.core.build.draft.Drawn",
      "io.github.izakyl.folkways.core.build.draft.Hint",
      "io.github.izakyl.folkways.core.build.draft.Patterns",
      "io.github.izakyl.folkways.core.build.draft.World",
      "net.minecraft.core.BlockPos",
      "net.minecraft.core.Direction",
      "io.github.izakyl.folkways.core.base.PlatformIds",
      "net.minecraft.world.level.block.Blocks",
    ],
    body: `
var level = ctx.server().overworld();
var id = PlatformIds.of("folkways_vanilla", "timber/well");
var pattern = Patterns.find(id).orElseThrow();
var zone = new Hint.Zone(new BlockPos(2, -60, 2), new BlockPos(12, -60, 12));
var commission = new Commission(zone, Chosen.defaults(pattern.knobs()), World.of(level), Direction.NORTH, 42L);
var drawing = pattern.drawOn(commission);
if (!(drawing instanceof Drawn.Ready ready)) {
    throw new AssertionError("Well drawing failed: " + drawing);
}
if (!ready.missing().isEmpty()) throw new AssertionError("Missing blocks: " + ready.missing());
var cells = ready.draft().cells();
if (cells.stream().noneMatch(cell -> cell.state().is(Blocks.CAULDRON))) {
    throw new AssertionError("Missing well bucket");
}
return cells.size();
`,
  }),
});

test("the packaged timber well pattern draws a complete draft including its bucket", async () => {
  await withServer("patterns", {}, async server => {
    await world.command(server, "forceload add 0 0");
    await tick.sprint(server, 20);
    expect(await server.run(well)).toBeGreaterThan(0);
  });
});

const kitchen = defineTask<void, boolean>({
  name: "folkways.server.cookery",
  side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.facility.api.Ports",
      "io.github.izakyl.folkways.core.shell.cookery.api.Appliances",
      "io.github.izakyl.folkways.core.world.api.WorldPos",
      "net.minecraft.core.BlockPos",
    ],
    body: `
var level = ctx.server().overworld();
for (int x = 0; x < 2; x++) {
    var at = WorldPos.of(level, new BlockPos(x, -60, 0));
    if (Ports.part(level, at, Appliances.INPUT).isEmpty()) {
        throw new AssertionError("No appliance input at " + at);
    }
}
return true;
`,
  }),
});

async function checkKitchen(server: MinecraftServer) {
  await world.command(server, [
    "forceload add 0 0",
    "setblock 0 -60 0 kaleidoscope_cookery:pot",
    "setblock 1 -60 0 kaleidoscope_cookery:chopping_board",
  ]);
  await tick.sprint(server, 100);
  expect(await server.run(kitchen)).toBe(true);
}

test("the cookery pot and chopping board expose input ports", async () => {
  await withServer("cookery", { forge: "cookery", neoforge: "cookery" }, checkKitchen);
});

const tavern = defineTask<void, number>({
  name: "folkways.server.tavern",
  side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.vanilla.cookery.tavern.TavernCounterBlockEntity",
      "net.minecraft.core.BlockPos",
      "net.minecraft.core.registries.BuiltInRegistries",
      "io.github.izakyl.folkways.core.base.PlatformIds",
      "net.minecraft.world.item.ItemStack",
      "net.minecraft.world.item.Items",
    ],
    body: `
var level = ctx.server().overworld();
var pos = new BlockPos(2, -60, 0);
if (!(level.getBlockEntity(pos) instanceof TavernCounterBlockEntity counter)) {
    throw new AssertionError("Bar counter mixin did not apply");
}
if (counter.canPlaceItem(0, new ItemStack(Items.BREAD))) {
    throw new AssertionError("Counter accepted food");
}
var wine = new ItemStack(BuiltInRegistries.ITEM.get(PlatformIds.of("kaleidoscope_tavern", "wine")));
${tagLot("wine", 23)};
counter.setItem(0, wine);
var restored = new TavernCounterBlockEntity(pos, level.getBlockState(pos));
${restoreBlockEntity("restored", "counter")};
if (!${sameStack}(wine, restored.getItem(0))) {
    throw new AssertionError("Bottle data changed on reload");
}
return restored.getItem(0).getCount();
`,
  }),
});

test("the tavern counter preserves bottle data on reload", async () => {
  await withServer("tavern", { forge: "cookery-tavern", neoforge: "cookery-tavern" }, async server => {
    await checkKitchen(server);
    await world.command(server, "setblock 2 -60 0 kaleidoscope_tavern:bar_counter");
    await tick.sprint(server, 100);
    expect(await server.run(tavern)).toBe(1);
  });
});

const dispatch = defineTask<void, number>({
  name: "folkways.server.create",
  side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.facility.api.Controls",
      "io.github.izakyl.folkways.core.facility.api.control.Readings",
      "io.github.izakyl.folkways.core.shell.create.dispatch.PackageNetworks",
      "io.github.izakyl.folkways.core.shell.create.kinetic.CreateCranks",
      "io.github.izakyl.folkways.core.shell.create.kinetic.CreateFans",
      "io.github.izakyl.folkways.core.shell.create.rail.domain.TransitNetworks",
      "io.github.izakyl.folkways.core.world.api.WorldPos",
      "net.minecraft.core.BlockPos",
      "net.minecraft.world.item.ItemStack",
      "net.minecraft.world.item.Items",
    ],
    body: `
var level = ctx.server().overworld();
if (!TransitNetworks.get().isAvailable()) throw new AssertionError("Missing railway network");
if (Readings.probe(CreateFans.PROCESSING).isEmpty() || Readings.probe(CreateFans.UNPROCESSED).isEmpty()) {
    throw new AssertionError("Missing fan readings");
}
var crank = WorldPos.of(level, new BlockPos(2, -60, 1));
if (Controls.signal(level, crank, CreateCranks.PART).isEmpty()) throw new AssertionError("Missing crank control");

var network = PackageNetworks.get();
var box = new BlockPos(1, -60, 1);
var stack = new ItemStack(Items.APPLE, 7);
${tagLot("stack", 113)};
var parcel = network.pack(List.of(stack), "Depot", -23).orElseThrow();
if (!network.send(level, box, parcel)) throw new AssertionError("Postbox refused the parcel");
if (!network.collectFrom(level, box, 23).isEmpty()) throw new AssertionError("Collected the wrong order");
var goods = network.collectFrom(level, box, -23);
if (goods.size() != 1 || !${sameStack}(goods.get(0), stack)) {
    throw new AssertionError("Packed goods lost their identity");
}
if (!network.parcelsAt(level, box).isEmpty()) throw new AssertionError("Collected parcel still in postbox");
return goods.get(0).getCount();
`,
  }),
});

test("Create registers railways, fans and cranks and delivers only the requested parcel", async () => {
  await withServer("create", { forge: "create" }, async server => {
    await world.command(server, [
      "forceload add 0 0",
      "fill 1 -61 1 2 -61 1 stone",
      "setblock 1 -60 1 create:white_postbox",
      "setblock 2 -60 1 create:hand_crank[facing=up]",
    ]);
    await tick.sprint(server, 20);
    expect(await server.run(dispatch)).toBe(7);
  });
});

const mount = defineTask<void, boolean>({
  name: "folkways.server.cbc",
  side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.facility.api.Controls",
      "io.github.izakyl.folkways.core.facility.api.Ports",
      "io.github.izakyl.folkways.core.facility.api.control.Readings",
      "io.github.izakyl.folkways.core.facility.api.control.ResourceKind",
      "io.github.izakyl.folkways.core.facility.api.control.Value",
      "io.github.izakyl.folkways.core.world.api.WorldPos",
      "net.minecraft.core.BlockPos",
      "io.github.izakyl.folkways.core.base.PlatformIds",
      "rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlock",
    ],
    body: `
var level = ctx.server().overworld();
var pos = new BlockPos(5, -55, 5);
var anchor = WorldPos.of(level, pos);
var aim = Controls.signal(level, anchor, "aim").orElseThrow();
Controls.signal(level, anchor, "fire").orElseThrow();
Ports.at(level, anchor, ResourceKind.ITEM, "breech").orElseThrow();
var assembled = Readings.of(PlatformIds.of("folkways_core", "cbc/assembled"), anchor)
    .orElseThrow().read(level).orElseThrow();
if (assembled.equals(Value.of(false))) {
    for (int i = -1; i <= 2; i++) {
        BigCannonBlock.onPlace(level, pos.offset(i, 2, 0));
    }
    return false;
}
aim.feedback().orElseThrow().read(level).orElseThrow();
aim.readings().get("ballistics").read(level).orElseThrow();
return assembled.equals(Value.of(true));
`,
  }),
});

test("a cannon mount exposes its breech and reports ballistics after assembly", async () => {
  await withServer("cbc", { forge: "cbc" }, async server => {
    await world.command(server, [
      "forceload add 0 0",
      "setblock 5 -55 5 createbigcannons:cannon_mount[facing=east]",
      "setblock 5 -53 5 createbigcannons:bronze_cannon_chamber[facing=east]",
      "fill 6 -53 5 7 -53 5 createbigcannons:bronze_cannon_barrel[facing=east]",
      "setblock 4 -53 5 createbigcannons:bronze_quickfiring_breech[facing=east]",
    ]);
    await tick.sprint(server, 5);
    expect(await server.run(mount)).toBe(false);
    await world.command(server, ["setblock 4 -55 5 redstone_block"]);
    await tick.sprint(server, 5);
    expect(await server.run(mount)).toBe(true);
  });
});
