import { defineTask, javaTask, type MinecraftServer } from "@izakyl/blockwright-minecraft";
import type { Vec } from "../shared/colony/colony-founding";

type Bay = { number: number; facility: string; pod: string; rider: string };
type Stage = { colony: string; origin: number[]; structure: string };

/** Install while the assembled ship is still at its original pose. Each bay is its own selectable facility. */
export function stagePods(server: MinecraftServer, colony: string, origin: Vec, structure: string) {
  return server.run(STAGE, { colony, origin: [origin.x, origin.y, origin.z], structure });
}

/** For the cutaway without the HUD, address the same gates by their bay numbers, even after the ship moves. */
export function dropPods(server: MinecraftServer, structure: string, numbers: number[]) {
  return server.run(DROP, { structure, numbers });
}

const imports = [
  "io.github.izakyl.folkways.core.colony.api.Colonies",
  "io.github.izakyl.folkways.core.facility.api.DefinedFacilities",
  "io.github.izakyl.folkways.core.world.api.Realm",
  "io.github.izakyl.folkways.vanilla.droppod.LauncherBlockEntity",
];

const STAGE = defineTask<Stage, { bays: Bay[] }>({
  name: "folkways.promo.sky-pods", side: "server", timeoutMs: 30_000,
  source: javaTask({
    imports: [
      ...imports,
      "io.github.izakyl.folkways.core.colony.api.Claimed",
      "io.github.izakyl.folkways.core.combat.api.Vehicles",
      "io.github.izakyl.folkways.core.facility.api.DefinitionCodec",
      "io.github.izakyl.folkways.core.facility.api.FacilityExtent",
      "io.github.izakyl.folkways.core.world.api.WorldSpaces",
      "io.github.izakyl.folkways.vanilla.droppod.DropPodContent",
      "io.github.izakyl.folkways.vanilla.droppod.DropPodEntity",
      "io.github.izakyl.folkways.vanilla.droppod.PodBlock",
      "io.github.izakyl.folkways.vanilla.person.PersonBody",
      "io.github.izakyl.folkways.vanilla.person.PersonContent",
      "net.minecraft.core.BlockPos",
      "net.minecraft.world.item.BlockItem",
      "net.minecraft.world.item.ItemStack",
      "net.minecraft.world.item.Items",
      "net.minecraft.world.level.block.Blocks",
      "net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo",
      "net.minecraft.world.phys.Vec3",
    ],
    body: `
var args = Args.of(ctx);
var level = ctx.server().overworld();
var colony = Colonies.of(ctx.server(), UUID.fromString(args.string("colony"))).orElseThrow();
var facilities = DefinedFacilities.of(colony).orElseThrow();
var ship = WorldSpaces.frame(level, UUID.fromString(args.string("structure"))).orElseThrow();
var coords = args.list("origin");
var world = new BlockPos(((Number) coords.get(0)).intValue(), ((Number) coords.get(1)).intValue(),
    ((Number) coords.get(2)).intValue());
var origin = BlockPos.containing(ship.toLocal(Vec3.atCenterOf(world)));
var deck = ship.storage(origin);

// Extend the starboard walkway on dark timber braces. Copper bands lead to the five lit hatches.
for (int x = -7; x <= 8; x++) {
    boolean edge = x == -7 || x == 8;
    boolean lane = Math.floorMod(x + 5, 3) == 0;
    if (lane) level.removeBlock(deck.offset(x, 1, 8), false);
    for (int z = 9; z <= 15; z++) {
        boolean rim = z == 15 || edge;
        var block = rim ? Blocks.STRIPPED_DARK_OAK_WOOD : lane && z == 14 ? Blocks.OCHRE_FROGLIGHT
            : lane ? Blocks.WAXED_CUT_COPPER : z == 13 ? Blocks.POLISHED_DEEPSLATE : Blocks.SPRUCE_PLANKS;
        level.setBlockAndUpdate(deck.offset(x, 0, z), block.defaultBlockState());
        if (rim) level.setBlockAndUpdate(deck.offset(x, 1, z), Blocks.DARK_OAK_FENCE.defaultBlockState());
        if (edge || (x + 1) % 3 == 0) {
            level.setBlockAndUpdate(deck.offset(x, -1, z), Blocks.DARK_OAK_PLANKS.defaultBlockState());
            if (z < 12) level.setBlockAndUpdate(deck.offset(x, -2, z), Blocks.STRIPPED_DARK_OAK_WOOD.defaultBlockState());
        }
    }
    if (edge) level.setBlockAndUpdate(deck.offset(x, 2, 15), Blocks.LANTERN.defaultBlockState());
}

var bays = new ArrayList<Object>();
for (int number = 1; number <= 5; number++) {
    int x = 3 * number - 8;
    boolean crew = number <= 3;
    var local = origin.offset(x, 0, 13);
    var pos = ship.storage(local);
    var launcher = DropPodContent.LAUNCHER.get();
    level.setBlockAndUpdate(pos, launcher.defaultBlockState());
    launcher.setPlacedBy(level, pos, launcher.defaultBlockState(), null, ItemStack.EMPTY);
    var gate = (LauncherBlockEntity) level.getBlockEntity(pos);
    var kind = crew ? PodBlock.Kind.CREW : PodBlock.Kind.EMPLACEMENT;
    var stack = DropPodContent.stack(kind, crew ? "" : "gatling_sentry");
    if (stack.isEmpty()) throw new IllegalStateException("Missing pod " + kind);
    var block = (PodBlock) ((BlockItem) stack.getItem()).getBlock();
    level.setBlockAndUpdate(pos.above(2), block.defaultBlockState());
    block.setPlacedBy(level, pos.above(2), block.defaultBlockState(), null, stack);
    var pod = DropPodEntity.at(level, pos.above(2)).orElseThrow();
    for (int i = 0; i < 2; i++) {
        var source = pos.above(2 + i);
        var half = (LauncherBlockEntity) level.getBlockEntity(pos.above(i));
        var data = level.getBlockEntity(source).saveWithoutMetadata(level.registryAccess());
        if (!half.load(new StructureBlockInfo(source, level.getBlockState(source), data))) {
            throw new IllegalStateException("Cannot load " + number);
        }
        level.removeBlock(source, false);
    }
    if (!gate.loaded() || gate.blocked() || gate.pod().orElseThrow() != pod) {
        throw new IllegalStateException("Check hatch " + number);
    }
    String rider = "";
    if (crew) {
        var body = PersonBody.RESIDENT.get().create(level);
        body.setPos(pod.position());
        if (!level.addFreshEntity(body)) throw new IllegalStateException("Resident spawn failed");
        colony.hold(PersonContent.ID, Claimed.Entity.of(body)).orElseThrow();
        body.joinColony(colony.id());
        colony.entered(body);
        body.pack().setItem(0, new ItemStack(Items.COOKED_BEEF, 32));
        var result = Vehicles.of(pod).orElseThrow().boardAvailable(pod, colony, List.of(body));
        if (!result.accepted()) throw new IllegalStateException(result.key());
        rider = body.getUUID().toString();
    }

    String name = (crew ? "载人舱 " : "布防舱 ") + "0" + number;
    String key = "drop_" + number;
    var extent = new FacilityExtent(new Realm.Frame(ship.id()), local.offset(-1, 0, -3), local.offset(1, 1, 2));
    var status = Map.of("readout", "gate.loaded", "as", "light", "label", "就绪");
    var button = Map.of("button", key, "label", "投送" + name, "icon", "folkways_vanilla:" + kind.id,
        "enabled_when", Map.of("gate.loaded", true));
    var places = Map.of("control_info", List.of(.5, 2.5, .5), "control_control", List.of(.5, 1.5, 2.5));
    var data = Map.<String, Object>of("name", name, "extent", DefinitionCodec.extent(extent),
        "anchor", List.of(local.getX(), local.getY(), local.getZ()),
        "controls", Map.of("gate", Map.of("part", "fire", "offset", List.of(0, 0, 0))),
        "routines", Map.of(key, Map.of("use", "folkways_core:write_all", "with", Map.of("gate", Map.of("pulse", true)))),
        "triggers", Map.of(key, Map.of("kind", "manual", "routine", key)),
        "ui", Map.of("card", Map.of("control", List.of(status, button)), "places", places));
    var problems = facilities.apply(facilities.preview(name, Optional.of(data)));
    if (!problems.isEmpty()) throw new IllegalStateException(name + ": " + problems);
    var facility = facilities.facilities().stream().filter(f -> name.equals(f.name())).findFirst().orElseThrow();
    bays.add(Map.of("number", number, "facility", facility.id().toString(),
        "pod", pod.getUUID().toString(), "rider", rider));
}
return Map.of("bays", bays);
`,
  }),
});

const DROP = defineTask<{ structure: string; numbers: number[] }, { released: number[] }>({
  name: "folkways.promo.sky-drop", side: "server",
  source: javaTask({
    imports,
    body: `
var args = Args.of(ctx);
var level = ctx.server().overworld();
var realm = new Realm.Frame(UUID.fromString(args.string("structure")));
var bays = Colonies.all(ctx.server()).stream().flatMap(c -> DefinedFacilities.of(c).stream())
    .flatMap(f -> f.facilities().stream()).filter(f -> f.anchor().realm().equals(realm)).toList();
var released = new ArrayList<Integer>();
for (var raw : args.list("numbers")) {
    int number = ((Number) raw).intValue();
    var bay = bays.stream().filter(f -> f.routines().containsKey("drop_" + number)).findFirst().orElseThrow();
    var gate = (LauncherBlockEntity) level.getBlockEntity(bay.anchor().block(level));
    if (!gate.loaded()) continue;  // Already released by the overhead order.
    if (gate.blocked()) throw new IllegalStateException("Check hatch " + number);
    gate.fire();
    released.add(number);
}
return Map.of("released", released);
`,
  }),
});
