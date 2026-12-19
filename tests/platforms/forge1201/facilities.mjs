import assert from "node:assert/strict";
import { defineTask, javaTask } from "@izakyl/blockwright-minecraft";

const facilities = defineTask({
  name: "folkways.forge.facilities",
  side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.facility.api.Controls",
      "io.github.izakyl.folkways.core.facility.api.Ports",
      "io.github.izakyl.folkways.core.facility.api.control.*",
      "io.github.izakyl.folkways.core.world.api.WorldPos",
      "java.util.function.Consumer",
      "net.minecraft.core.BlockPos",
      "net.minecraft.core.Direction",
      "net.minecraft.resources.ResourceLocation",
      "net.minecraft.world.item.ItemStack",
      "net.minecraft.world.item.Items",
      "net.minecraft.world.level.block.Blocks",
      "net.minecraft.world.level.block.LeverBlock",
      "net.minecraft.world.level.block.entity.BlockEntity",
      "net.minecraft.world.level.block.state.properties.AttachFace",
      "net.minecraft.world.level.material.Fluids",
      "net.minecraftforge.common.MinecraftForge",
      "net.minecraftforge.common.capabilities.*",
      "net.minecraftforge.common.util.LazyOptional",
      "net.minecraftforge.energy.EnergyStorage",
      "net.minecraftforge.event.AttachCapabilitiesEvent",
      "net.minecraftforge.fluids.FluidStack",
      "net.minecraftforge.fluids.capability.templates.FluidTank",
    ],
    body: `
var level = ctx.server().overworld();
BlockPos site = new BlockPos(6, -60, 8);
var tank = new FluidTank(1000);
var battery = new EnergyStorage(400);
Consumer<AttachCapabilitiesEvent<BlockEntity>> attach = event -> {
    if (!event.getObject().getBlockPos().equals(site)) {
        return;
    }
    event.addCapability(new ResourceLocation("folkways_test", "buffers"), new ICapabilityProvider() {
        public <T> LazyOptional<T> getCapability(Capability<T> kind, Direction side) {
            if (kind == ForgeCapabilities.FLUID_HANDLER) {
                return LazyOptional.of(() -> tank).cast();
            }
            if (kind == ForgeCapabilities.ENERGY) {
                return LazyOptional.of(() -> battery).cast();
            }
            return LazyOptional.empty();
        }
    });
};
var floor = site.east().below();
var original = level.getBlockState(floor);
MinecraftForge.EVENT_BUS.addGenericListener(BlockEntity.class, attach);
try {
    level.setBlockAndUpdate(site, Blocks.BARREL.defaultBlockState());
    var at = WorldPos.of(level, site);
    var items = Ports.at(level, at, ResourceKind.ITEM, Ports.part(ResourceKind.ITEM) + "/north").orElseThrow();
    var apples = new ItemStack(Items.APPLE, 5);
    apples.getOrCreateTag().putInt("lot", 1);
    if (items.deposit(level, null, apples, true).getCount() != 5 || !items.contents(level).isEmpty()
            || items.deposit(level, null, apples, false).getCount() != 5
            || !items.draw(level, null, new ItemStack(Items.APPLE), false).isEmpty()
            || items.draw(level, null, apples, true).getCount() != 5
            || items.draw(level, null, apples, false).getCount() != 5 || !items.contents(level).isEmpty()) {
        throw new AssertionError("Sided transfers changed goods during simulation or ignored NBT");
    }
    var fluid = Ports.at(level, at, ResourceKind.FLUID).orElseThrow();
    var water = new FluidStack(Fluids.WATER, 1500);
    if (fluid.deposit(level, null, water, true).getAmount() != 1000 || tank.getFluidAmount() != 0
            || fluid.deposit(level, null, water, false).getAmount() != 1000
            || fluid.draw(level, null, water, true).getAmount() != 1000
            || fluid.draw(level, null, water, false).getAmount() != 1000 || water.getAmount() != 1500) {
        throw new AssertionError("Fluid transfer did not respect capacity or simulation");
    }
    var energy = Ports.at(level, at, ResourceKind.ENERGY).orElseThrow();
    if (energy.deposit(level, null, 500, true) != 400 || battery.getEnergyStored() != 0
            || energy.deposit(level, null, 500, false) != 400
            || energy.draw(level, null, 400, true) != 400 || energy.draw(level, null, 400, false) != 400) {
        throw new AssertionError("Energy transfer did not respect capacity or simulation");
    }
    level.removeBlock(site, false);
    if (items.valid(level) || fluid.valid(level) || energy.valid(level)
            || energy.deposit(level, null, 100, false) != 0 || battery.getEnergyStored() != 0) {
        throw new AssertionError("Removed block kept accepting transfers");
    }
    level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
    level.setBlockAndUpdate(site.east(), Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.FLOOR));
    var lever = Controls.signal(level, WorldPos.of(level, site.east()), "lever").orElseThrow();
    if (lever.write(level, null, Value.of(true)) != Signal.Write.WRITTEN) {
        throw new AssertionError("Lever refused a valid command");
    }
    return lever.feedback().orElseThrow().read(level).orElseThrow().equals(Value.of(true));
} finally {
    MinecraftForge.EVENT_BUS.unregister(attach);
    level.removeBlock(site.east(), false);
    level.setBlockAndUpdate(floor, original);
    level.removeBlock(site, false);
}
`,
  }),
});

export async function checkFacilities(server) {
  assert.equal(await server.run(facilities), true);
}
