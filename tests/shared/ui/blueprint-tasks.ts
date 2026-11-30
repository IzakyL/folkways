import { defineTask, javaTask } from "@izakyl/blockwright-minecraft";
import type { Vec } from "../colony/colony-founding";

type ColonyArgs = { colony: string };
type NamedBlueprint = ColonyArgs & { name: string };
type Box = { min: Vec; max: Vec };
type BuildingReport = Box & {
  anchor: Vec;
  cells: number;
  ledger: number;
  problems: string[];
};

const position = `
private static Map<String, Integer> vec(BlockPos pos) {
    return Map.of("x", pos.getX(), "y", pos.getY(), "z", pos.getZ());
}
private static BlockPos pos(Args args, String key) {
    var raw = args.list(key);
    return new BlockPos(((Number) raw.get(0)).intValue(), ((Number) raw.get(1)).intValue(),
        ((Number) raw.get(2)).intValue());
}
`;

export const xyz = ({ x, y, z }: Vec) => [x, y, z];

export const BLUEPRINT_ORDER = defineTask<ColonyArgs, { order: { id: string; anchor: Vec } | null }>({
  name: "folkways.visual.blueprint-order", side: "server", timeoutMs: 20_000,
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.colony.api.Colonies",
      "io.github.izakyl.folkways.core.front.api.operation.Commissioning",
      "net.minecraft.core.BlockPos",
    ],
    members: position,
    body: `
var colony = Colonies.of(ctx.server(), UUID.fromString(Args.of(ctx).string("colony"))).orElseThrow();
var order = Commissioning.source().orElseThrow().orders(colony).stream()
    .filter(one -> one.pattern().equals("blueprint")).findFirst()
    .map(one -> Map.of("id", one.id().toString(), "anchor", vec(one.anchor().cell()))).orElse(null);
var report = new HashMap<String, Object>();
report.put("order", order);
return report;
`,
  }),
});

export const SITE_PLACARD = defineTask<{ id: string }, boolean>({
  name: "folkways.visual.site-placard", side: "client", timeoutMs: 20_000,
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.front.client.ColonyHighlightState",
      "io.github.izakyl.folkways.core.front.api.Placard",
    ],
    body: `
var field = ColonyHighlightState.class.getDeclaredField("PLACARDS");
field.setAccessible(true);
var cards = (List<Placard>) field.get(null);
var id = UUID.fromString(Args.of(ctx).string("id"));
return cards.stream().anyMatch(card -> card.id().equals(id));
`,
  }),
});

export const RAISE_BLUEPRINT = defineTask<NamedBlueprint & { anchor: number[] }, unknown>({
  name: "folkways.visual.raise-blueprint", side: "client", timeoutMs: 20_000,
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.build.PlaceBlueprintPacket",
      "net.minecraft.core.BlockPos",
      "net.minecraft.resources.ResourceLocation",
      "net.minecraft.world.level.block.Mirror",
      "net.minecraft.world.level.block.Rotation",
      "net.neoforged.neoforge.network.PacketDistributor",
    ],
    members: position,
    body: `
var args = Args.of(ctx);
PacketDistributor.sendToServer(new PlaceBlueprintPacket(UUID.fromString(args.string("colony")),
    ResourceLocation.parse("local:blueprint/" + args.string("name")), args.string("name"),
    pos(args, "anchor"), false, Rotation.NONE, Mirror.NONE, true));
return Map.of("sent", true);
`,
  }),
});

export const RAISE_PATTERN = defineTask<ColonyArgs & { pattern: string; min: number[]; max: number[] }, unknown>({
  name: "folkways.visual.raise-pattern", side: "client", timeoutMs: 20_000,
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.build.CommissionPacket",
      "io.github.izakyl.folkways.core.build.draft.Chosen",
      "io.github.izakyl.folkways.core.build.draft.Hint",
      "io.github.izakyl.folkways.core.build.draft.Patterns",
      "io.github.izakyl.folkways.core.build.draft.client.KnobValues",
      "net.minecraft.core.BlockPos",
      "net.minecraft.core.Direction",
      "net.minecraft.resources.ResourceLocation",
      "net.neoforged.neoforge.network.PacketDistributor",
    ],
    members: position,
    body: `
var args = Args.of(ctx);
var id = ResourceLocation.parse(args.string("pattern"));
var pattern = Patterns.find(id).orElseThrow();
var settings = Chosen.of(pattern.knobs(), KnobValues.of(pattern.knobs())).save();
var hint = new Hint.Zone(pos(args, "min"), pos(args, "max"));
PacketDistributor.sendToServer(new CommissionPacket(UUID.fromString(args.string("colony")), id,
    hint.save(), settings, Direction.NORTH, "Capture source", true));
return Map.of("sent", true);
`,
  }),
});

export const CAPTURE_BLUEPRINT = defineTask<NamedBlueprint & { min: number[]; max: number[] }, unknown>({
  name: "folkways.visual.capture-blueprint", side: "client", timeoutMs: 20_000,
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.build.CaptureBlueprintPacket",
      "net.minecraft.core.BlockPos",
      "net.neoforged.neoforge.network.PacketDistributor",
    ],
    members: position,
    body: `
var args = Args.of(ctx);
PacketDistributor.sendToServer(new CaptureBlueprintPacket(UUID.fromString(args.string("colony")),
    pos(args, "min"), pos(args, "max"), args.string("name")));
return Map.of("sent", true);
`,
  }),
});

export const BUILDING_RECORD = defineTask<ColonyArgs & { source: string }, BuildingReport | null>({
  name: "folkways.visual.building-record", side: "server", timeoutMs: 20_000,
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.build.Buildings",
      "io.github.izakyl.folkways.core.colony.api.Colonies",
      "net.minecraft.core.BlockPos",
      "net.minecraft.world.level.levelgen.structure.BoundingBox",
    ],
    members: position,
    body: `
var args = Args.of(ctx);
var colony = Colonies.of(ctx.server(), UUID.fromString(args.string("colony"))).orElseThrow();
var record = Buildings.all(colony).stream().filter(one -> one.source().equals(args.string("source"))).findFirst();
if (record.isEmpty()) {
    return null;
}
var building = record.orElseThrow();
var box = BoundingBox.encapsulatingPositions(building.cells()).orElseThrow();
return Map.of("anchor", vec(building.anchor().cell()), "cells", building.cells().size(),
    "min", vec(new BlockPos(box.minX(), box.minY(), box.minZ())),
    "max", vec(new BlockPos(box.maxX(), box.maxY(), box.maxZ())),
    "ledger", building.ledger().size(), "problems", building.problems());
`,
  }),
});

export const BLUEPRINT_MATCH = defineTask<{ name: string; anchor: number[]; excavate: boolean; exactState: boolean }, {
  cells: number;
  mismatches: string[];
}>({
  name: "folkways.visual.blueprint-match", side: "server", timeoutMs: 20_000,
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.build.StructureNbt",
      "io.github.izakyl.folkways.core.build.draft.Templates",
      "net.minecraft.core.BlockPos",
      "net.minecraft.resources.ResourceLocation",
    ],
    members: position,
    body: `
var args = Args.of(ctx);
var level = ctx.server().overworld();
var id = ResourceLocation.parse("local:blueprint/" + args.string("name"));
var tag = Templates.blueprint(id).orElseThrow();
var blueprint = StructureNbt.toBlueprint(tag, level.registryAccess(), UUID.randomUUID(), args.string("name"),
    level.getGameTime(), args.flag("excavate", false) ? StructureNbt.AirMeaning.EXCAVATE
        : StructureNbt.AirMeaning.UNCONSTRAINED, 1000000).orElseThrow();
var anchor = pos(args, "anchor");
var mismatches = new ArrayList<String>();
for (var cell : blueprint.blocks()) {
    var at = cell.worldPos(anchor);
    var actual = level.getBlockState(at);
    if (!actual.is(cell.state().getBlock()) || (args.flag("exactState", false) && !actual.equals(cell.state()))) {
        mismatches.add(at.toShortString() + ": expected " + cell.state() + ", got " + actual);
    }
}
return Map.of("cells", blueprint.blocks().size(), "mismatches", mismatches);
`,
  }),
});
