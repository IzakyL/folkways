import assert from "node:assert/strict";
import { defineTask, javaTask } from "@izakyl/blockwright-minecraft";

const items = defineTask({
  name: "folkways.forge.items",
  side: "server",
  source: javaTask({
    imports: [
      "io.github.izakyl.folkways.core.base.persist.Reader",
      "io.github.izakyl.folkways.core.base.persist.Writer",
      "io.github.izakyl.folkways.core.item.api.*",
      "net.minecraft.core.BlockPos",
      "net.minecraft.nbt.CompoundTag",
      "net.minecraft.world.CompoundContainer",
      "net.minecraft.world.SimpleContainer",
      "net.minecraft.world.item.ItemStack",
      "net.minecraft.world.item.Items",
      "net.minecraft.world.item.crafting.Ingredient",
      "net.minecraftforge.common.crafting.DifferenceIngredient",
      "net.minecraftforge.common.crafting.IntersectionIngredient",
      "net.minecraftforge.common.crafting.PartialNBTIngredient",
      "net.minecraftforge.common.crafting.StrictNBTIngredient",
    ],
    body: `
BlockPos pos = new BlockPos(-501, -60, 702);
CompoundTag coordinates = Writer.of().blockPos("pos", pos).tag();
if (!Reader.of(coordinates).blockPos("pos").orElseThrow().equals(pos)) {
    throw new AssertionError("Saved stock location changed");
}
ItemStack apples = new ItemStack(Items.APPLE, 4);
CompoundTag mark = apples.getOrCreateTagElement("lot");
mark.putInt("id", 5);
ItemSpec subset = ItemSpec.of(Items.APPLE).withComponents(apples.getTag());
mark.putString("owner", "east");
ItemSpec exact = Goods.specOf(apples);
ItemStack west = apples.copy();
west.getOrCreateTagElement("lot").putString("owner", "west");
ItemSpec request = ItemSpec.anyOf(List.of(exact, ItemSpec.of(Items.BREAD)));
CompoundTag saved = request.save();
if (!ItemSpec.load(Reader.of(saved)).orElseThrow().equals(request)) {
    throw new AssertionError("Item alternatives changed across NBT round trip");
}
CompoundTag broken = exact.save();
broken.getCompound("components").remove("values");
if (ItemSpec.load(Reader.of(broken)).isPresent()) {
    throw new AssertionError("Malformed item constraint became an unrestricted order");
}
if (!Goods.includes(subset, exact) || Goods.includes(exact, subset)
    || !Goods.matches(west, subset) || Goods.matches(west, exact)
    || !Goods.matches(Goods.display(exact), exact)) {
    throw new AssertionError("Recursive and exact item constraints disagree");
}
var strict = StrictNBTIngredient.of(apples);
var lot = new CompoundTag();
lot.putInt("id", 5);
var batch = new CompoundTag();
batch.put("lot", lot);
var partial = PartialNBTIngredient.of(Items.APPLE, batch);
var fruit = Ingredient.of(Items.APPLE, Items.MELON_SLICE);
var either = Ingredient.of(Items.BREAD, Items.APPLE);
for (Ingredient ingredient : List.of(strict, partial, IntersectionIngredient.of(fruit, partial),
        DifferenceIngredient.of(either, Ingredient.of(Items.BREAD)))) {
    ItemSpec spec = IngredientSpecs.of(ingredient).orElseThrow();
    for (var stack : List.of(apples, west, new ItemStack(Items.APPLE), new ItemStack(Items.BREAD))) {
        if (Goods.matches(stack, spec) != ingredient.test(stack)) {
            throw new AssertionError("Recipe and planner disagree for " + ingredient.toJson());
        }
    }
}
CompoundContainer stock = new CompoundContainer(new SimpleContainer(apples), new SimpleContainer(west));
if (!Containers.known(stock)) throw new AssertionError("Both halves have known contents");
if (Goods.countIn(stock, subset) != 8 || Goods.countIn(stock, exact) != 4) {
    throw new AssertionError("Chest stock miscounted");
}
ItemStack moved = Containers.extract(stock, stack -> Goods.matches(stack, subset), 6);
if (moved.getCount() != 4 || !Goods.matches(moved, exact)) {
    throw new AssertionError("A transfer merged two different batches");
}
if (!Containers.insert(stock, moved).isEmpty()) {
    throw new AssertionError("Returning stock unexpectedly overflowed");
}
return Goods.countIn(stock, exact);
`,
  }),
});

export async function checkItems(server) {
  assert.equal(await server.run(items), 4);
}
