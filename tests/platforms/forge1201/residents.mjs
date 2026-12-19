import assert from "node:assert/strict";
import { defineTask, javaTask } from "@izakyl/blockwright-minecraft";

const imports = [
  "io.github.izakyl.folkways.core.colony.api.Colonies",
  "io.github.izakyl.folkways.core.resident.api.Bodies",
  "io.github.izakyl.folkways.core.resident.internal.FolkwaysAttachments",
  "io.github.izakyl.folkways.core.vocation.api.Keenness",
  "io.github.izakyl.folkways.core.vocation.api.Vocations",
  "io.github.izakyl.folkways.vanilla.farming.FarmingTrade",
  "io.github.izakyl.folkways.vanilla.person.ResidentEntity",
  "net.minecraft.util.RandomSource",
  "net.minecraft.world.item.ItemStack",
  "net.minecraft.world.item.Items",
];

const lookup = `
var server = ctx.server();
var colonies = Colonies.all(server);
if (colonies.size() != 1) throw new AssertionError("Expected exactly one colony");
var home = colonies.get(0);
var residents = FolkwaysAttachments.residents(server.overworld(), home.id());
if (residents.size() != 1) throw new AssertionError("Expected exactly one loaded resident");
ResidentEntity resident = (ResidentEntity) residents.get(0);
if (!resident.colonyId().orElseThrow().equals(home.id()) || home.claimOf(resident.id()).isEmpty()) {
    throw new AssertionError("The resident and the colony disagree on membership");
}
var farming = Vocations.required(FarmingTrade.VOCATION);
var licences = resident.licences();
var trade = licences.trade(farming).orElseThrow();
`;

const prepare = defineTask({
  name: "folkways.forge.residents.prepare",
  side: "server",
  source: javaTask({
    imports,
    body: lookup + `
resident.setNames("River", "Reed");
licences.setKeenness(trade, Keenness.FIRST);
licences.allow(trade, false);
Bodies.credit(resident, farming, 180, RandomSource.create(1L));
var token = new ItemStack(Items.PAPER, 3);
token.getOrCreateTag().putString("owner", "River");
if (!resident.pack().insert(token).isEmpty()) throw new AssertionError("New resident has no pack space");
return resident.id().toString();
`,
  }),
});

const readBack = defineTask({
  name: "folkways.forge.residents.restore",
  side: "server",
  source: javaTask({
    imports,
    body: lookup + `
if (!resident.givenName().equals("River") || !resident.surname().equals("Reed")) {
    throw new AssertionError("Resident name was lost");
}
if (licences.allows(trade) || licences.keennessOf(trade) != Keenness.FIRST) {
    throw new AssertionError("Work permissions or priority changed");
}
var perks = resident.perks();
if (perks.xp(farming.id()) != 180 || perks.level(farming.id()) != 1 || perks.ranks(farming.id()).isEmpty()) {
    throw new AssertionError("Lost farming experience or learned perk");
}
if (resident.pack().countMatching(stack -> stack.is(Items.PAPER) && stack.hasTag()
        && stack.getTag().getString("owner").equals("River")) != 3) {
    throw new AssertionError("Expected three tagged papers in pack, found " + resident.pack().save(server.registryAccess())
        + " with " + resident.getMainHandItem() + " in hand");
}
return resident.id().toString();
`,
  }),
});

export async function prepareResident(server) {
  return server.run(prepare);
}

export async function checkResident(server, expectedId) {
  assert.equal(await server.run(readBack), expectedId);
}
