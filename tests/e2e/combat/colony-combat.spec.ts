import { expect, test } from "@playwright/test";
import { defineTask, javaTask, tick, world } from "@izakyl/blockwright-minecraft";
import { combat } from "../../platforms/combat";
import { withServer } from "../../shared/harness/server";

const friendlyFire = defineTask<void, boolean>({
  name: "folkways.combat.shared-colony", side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.colony.api.Founding",
      "io.github.izakyl.folkways.vanilla.person.PersonBody",
      "java.util.Optional",
    ],
    body: `
var level = ctx.server().overworld();
var colony = Founding.found(level.getServer(), "outpost", Optional.empty());
var attacker = PersonBody.RESIDENT.get().create(${combat.spawn});
var target = PersonBody.RESIDENT.get().create(${combat.spawn});
try {
  attacker.${combat.move}(2.5, 70, 2.5);
  target.${combat.move}(3.5, 70, 2.5);
  level.addFreshEntity(attacker);
  level.addFreshEntity(target);
  Founding.enroll(colony, attacker).orElseThrow();
  Founding.enroll(colony, target).orElseThrow();
  float before = target.getHealth();
  target.${combat.hurt}level.damageSources().mobAttack(attacker), 2.0f);
  if (target.getHealth() != before) throw new AssertionError("friendly hit landed");
  target.${combat.hurt}level.damageSources().generic(), 2.0f);
  return target.getHealth() < before;
} finally {
  attacker.discard();
  target.discard();
  colony.raze();
}
`,
  }),
});

test("members of the same colony cannot hurt each other on the dedicated server", async () => {
  await withServer("colony-combat", {}, async server => {
    await world.command(server, "forceload add 0 0");
    await tick.sprint(server, 20);
    expect(await server.run(friendlyFire)).toBe(true);
  });
});
