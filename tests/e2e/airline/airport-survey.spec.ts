import assert from "node:assert/strict";
import { test } from "@playwright/test";
import { defineTask, javaTask, tick, world } from "@izakyl/blockwright-minecraft";
import { withServer } from "../../shared/harness/server";
import { is1201 } from "../../shared/harness/platform";
import { moveShip, shipWorld } from "../../platforms/vs2";

const imports = [
  "io.github.izakyl.folkways.airline.Airports",
  "io.github.izakyl.folkways.airline.AirportTower",
  "io.github.izakyl.folkways.airline.Helipads",
  "net.minecraft.core.BlockPos",
];

const inspect = defineTask({
  name: "folkways.airline.inspect",
  side: "server",
  source: javaTask({
    imports,
    body: `
var level = ctx.server().overworld();
var tower = new BlockPos(1, -59, 8);
if (!(level.getBlockEntity(tower) instanceof AirportTower)) throw new AssertionError("Missing tower");
if (Airports.at(level, tower).isEmpty()) throw new AssertionError("Tower not registered on load");
Airports.rename(level, tower, "North Field");
if (!Airports.byName(level, "North Field").orElseThrow().tower().equals(tower)) {
    throw new AssertionError("Tower could not be looked up by name");
}
return Helipads.atCenter(level, new BlockPos(8, -60, 8)).orElseThrow().size();
`,
  }),
});

const cleared = defineTask({
  name: "folkways.airline.cleared",
  side: "server",
  source: javaTask({
    imports,
    body: `
var level = ctx.server().overworld();
return Helipads.atCenter(level, new BlockPos(8, -60, 8)).isEmpty()
    && Airports.at(level, new BlockPos(1, -59, 8)).isEmpty()
    && Airports.byName(level, "North Field").isEmpty();
`,
  }),
});

const copyToShip = defineTask({
  name: "folkways.airline.copyToShip",
  side: "server",
  source: javaTask({
    imports: [
      ...imports,
      "org.joml.Vector3i",
      "org.valkyrienskies.mod.api.ValkyrienSkies",
      "org.valkyrienskies.mod.common.IShipObjectWorldServerProvider",
      "org.valkyrienskies.mod.common.VSGameUtilsKt",
    ],
    body: `
var level = ctx.server().overworld();
var ships = ${shipWorld};
var ship = ships.createNewShipAtBlock(new Vector3i(8, -40, 8), false, 1.0,
    ValkyrienSkies.getDimensionId(level));
ship.setStatic(true);
var center = ship.getChunkClaim().getCenterBlockCoordinates(VSGameUtilsKt.getYRange(level), new Vector3i());
var origin = new BlockPos(center.x(), center.y(), center.z());
level.setChunkForced(origin.getX() >> 4, origin.getZ() >> 4, true);
for (int x = 5; x <= 11; x++) {
    for (int z = 5; z <= 11; z++) {
        level.setBlockAndUpdate(origin.offset(x, 0, z), level.getBlockState(new BlockPos(x, -60, z)));
    }
}
var tower = origin.offset(1, 1, 8);
level.setBlockAndUpdate(tower.below(), level.getBlockState(new BlockPos(1, -60, 8)));
return level.setBlockAndUpdate(tower, level.getBlockState(new BlockPos(1, -59, 8)));
`,
  }),
});

const shipSurvey = defineTask({
  name: "folkways.airline.shipSurvey",
  side: "server",
  source: javaTask({
    imports: [...imports, "io.github.izakyl.folkways.core.world.api.WorldSpaces"],
    body: `
var level = ctx.server().overworld();
for (var airport : Airports.all(level)) {
    var tower = airport.tower();
    var frame = WorldSpaces.containing(level, tower);
    if (frame.isEmpty() || Airports.scanning(level, tower)) continue;
    if (airport.towers().isEmpty()) {
        if (level.hasChunkAt(tower)) Airports.request(level, tower);
        continue;
    }
    var center = tower.offset(7, -1, 0);
    if (airport.helipads().stream().noneMatch(p -> p.center().equals(center) && p.size() == 7)) {
        throw new AssertionError("Missing mobile pad in survey " + airport.coverage());
    }
    if (Helipads.atCenter(level, center).isPresent()) throw new AssertionError("Ship pad reported as fixed");
    return frame.get().id().toString();
}
return "";
`,
  }),
});

for (const moving of [false, true]) {
  test(`airport survey and removal on ${moving ? "a Valkyrien Skies ship" : "the ground"}`, async () => {
    test.skip(moving && !is1201(), "This fixture creates and teleports a Valkyrien Skies 2 ship.");
    const profiles = { forge: moving ? "airline_vs2" : "airline", neoforge: moving ? "airline_vs2" : "airline" };
    await withServer("airline", profiles, async server => {
      await world.command(server, [
        "forceload add 0 0",
        "fill 5 -60 5 11 -60 11 white_concrete",
        "fill 6 -60 6 10 -60 10 gray_concrete",
        "fill 7 -60 6 7 -60 10 white_concrete",
        "fill 9 -60 6 9 -60 10 white_concrete",
        "setblock 8 -60 8 white_concrete",
        "setblock 1 -60 8 stone",
        "setblock 1 -59 8 folkways_airline:airport_tower[facing=west]",
      ]);
      await tick.sprint(server, 20);
      assert.equal(await server.run(inspect), 7);
      if (moving) {
        assert.equal(await server.run(copyToShip), true);
        let frame;
        for (let attempt = 0; attempt < 50; attempt++) {
          await tick.sprint(server, 10);
          frame = await server.run(shipSurvey);
          if (frame) break;
        }
        assert.ok(frame, "Ship survey did not complete");
        await server.run(moveShip);
        await tick.sprint(server, 10);
        assert.equal(await server.run(shipSurvey), frame);
      }
      await world.command(server, [
        "setblock 8 -60 8 gray_concrete",
        "setblock 1 -59 8 air",
      ]);
      await tick.sprint(server, 5);
      assert.equal(await server.run(cleared), true);
    });
  });
}
