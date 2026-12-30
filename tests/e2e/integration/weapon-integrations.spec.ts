import assert from "node:assert/strict";
import { test } from "@playwright/test";
import { defineTask, javaTask, tick, world } from "@izakyl/blockwright-minecraft";
import { withServer } from "../../shared/harness/server";

function check(profile: string, imports: string[], body: string) {
  return defineTask<void, boolean>({
    name: "folkways.weapons." + profile,
    side: "server",
    source: javaTask({
      imports: [
        "io.github.izakyl.folkways.core.combat.api.Loadouts",
        "io.github.izakyl.folkways.core.item.api.Goods",
        "io.github.izakyl.folkways.core.shell.api.OptionalIntegrations",
        "net.minecraft.core.registries.BuiltInRegistries",
        "io.github.izakyl.folkways.core.base.PlatformIds",
        "net.minecraft.world.item.ItemStack",
        "net.minecraft.world.item.Items",
        ...imports,
      ],
      body,
    }),
  });
}

const checks = {
  tacz: check("tacz", [
    "com.tacz.guns.api.item.IGun",
    "com.tacz.guns.init.ModItems",
    "io.github.izakyl.folkways.core.shell.tacz.TaczGuns",
  ], `
if (!OptionalIntegrations.TACZ.enabled()) return false;
var stack = new ItemStack(ModItems.MODERN_KINETIC_GUN.get());
var gun = (IGun) stack.getItem();
var id = PlatformIds.of("tacz", "m1911");
gun.setGunId(stack, id);
gun.setCurrentAmmoCount(stack, 3);
var provider = Loadouts.entries().get(PlatformIds.of("folkways_core", "tacz"));
return provider.accepts(stack) && provider.ammunition(stack).isPresent()
    && Goods.matches(stack, TaczGuns.weapon(id))
    && !Goods.matches(stack, TaczGuns.weapon(PlatformIds.of("tacz", "ak47")));
`),
  warfare: check("warfare", [
    "io.github.izakyl.folkways.core.shell.warfare.WarfareWeapons",
    "io.github.izakyl.folkways.vanilla.warfare.WarfareRoster",
  ], `
if (!OptionalIntegrations.SUPERB_WARFARE.enabled()) return false;
var provider = Loadouts.entries().get(WarfareWeapons.LOADOUT);
for (var entry : WarfareRoster.ALL) {
    var stack = new ItemStack(BuiltInRegistries.ITEM.get(entry.nativeId()));
    if (!provider.accepts(stack) || provider.ammunition(stack).isEmpty()) {
        throw new AssertionError(entry.nativeId().toString());
    }
}
return !WarfareRoster.ALL.isEmpty();
`),
  epicfight: check("epicfight", [
    "io.github.izakyl.folkways.vanilla.epicfight.ResidentEpicFightPatch",
    "io.github.izakyl.folkways.vanilla.person.ResidentEntity",
  ], `
if (!OptionalIntegrations.EPIC_FIGHT.enabled()) return false;
var provider = Loadouts.entries().get(PlatformIds.of("folkways_core", "melee"));
var level = ctx.server().overworld();
for (var entity : level.getAllEntities()) {
    if (entity instanceof ResidentEntity resident) {
        var patch = ResidentEpicFightPatch.of(resident);
        return patch != null && !patch.uninitialized()
            && provider.accepts(new ItemStack(Items.IRON_SWORD))
            && !provider.accepts(new ItemStack(Items.IRON_PICKAXE));
    }
}
return false;
`),
};

for (const [profile, checkLoadout] of Object.entries(checks)) {
  test(`${profile} exposes the matching resident equipment and ammunition`, async () => {
    await withServer(profile, { forge: profile, neoforge: profile }, async server => {
      if (profile === "epicfight") {
        await world.command(server, ["forceload add 0 0", "summon folkways_vanilla:resident 1 -60 1"]);
      }
      await tick.sprint(server, 10);
      assert.equal(await server.run(checkLoadout), true);
    });
  });
}
