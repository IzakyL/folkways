package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.build.draft.Chosen;
import io.github.izakyl.folkways.core.build.draft.Commission;
import io.github.izakyl.folkways.core.build.draft.Drawn;
import io.github.izakyl.folkways.core.build.draft.DraftTemplate;
import io.github.izakyl.folkways.core.build.draft.Hint;
import io.github.izakyl.folkways.core.build.draft.Pattern;
import io.github.izakyl.folkways.core.build.draft.World;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = "folkways_core", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_core")
@PrefixGameTestTemplate(false)
public final class MissingContentGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(MissingContentGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 80)
    public static void blueprintAndPatternWithMissingBlocksCanBeCommissioned(GameTestHelper helper) {
        CompoundTag file = new CompoundTag();
        ListTag palette = new ListTag();
        ListTag blocks = new ListTag();
        for (String name : List.of("minecraft:stone", "missing:chair")) {
            CompoundTag state = new CompoundTag();
            state.putString("Name", name);
            CompoundTag cell = new CompoundTag();
            cell.putInt("state", palette.size());
            ListTag pos = new ListTag();
            pos.add(IntTag.valueOf(palette.size()));
            pos.add(IntTag.valueOf(0));
            pos.add(IntTag.valueOf(0));
            cell.put("pos", pos);
            palette.add(state);
            blocks.add(cell);
        }
        file.put("palette", palette);
        file.put("blocks", blocks);
        var level = helper.getLevel();
        Blueprint blueprint = StructureNbt.toBlueprint(file, level.registryAccess(), UUID.randomUUID(), "missing",
            0, StructureNbt.AirMeaning.UNCONSTRAINED, 20).orElseThrow();
        helper.assertValueEqual(blueprint.missing(), List.of(ResourceLocation.parse("missing:chair")), "missing palette");
        helper.assertValueEqual(blueprint.blocks().size(), 1, "only registered cells can be built");
        helper.assertValueEqual(blueprint.unloaded().size(), 1, "missing cell is kept aside");
        BlueprintBook book = new BlueprintBook();
        book.add(level, blueprint);
        helper.assertTrue(book.place(level, blueprint.id(), "blueprint", helper.absolutePos(BlockPos.ZERO),
            Optional.empty(), "", 0).isPresent(), "blueprint can be commissioned");

        Pattern pattern = Pattern.inline(ResourceLocation.parse("missing:test"), """
            P = piece(key = {"w": "missing:window[facing=north]"}, layers = [["w"]])
            def draw(site):
                cell = site.zone.sized(width = 1, height = 1, depth = 1)
                return [
                    blocks("cells", {point(0, 0, 0): "minecraft:stone",
                        point(1, 0, 0): "missing:chair", point(2, 0, 0): "missing:table"}),
                    stamp("window", P, cell.at(x = 4)),
                    part("roof", box(cell.at(x = 6)), ["missing:roof", "minecraft:stone"]),
                ]
            """);
        var hint = new Hint.Zone(BlockPos.ZERO, new BlockPos(6, 0, 0));
        Drawn.Ready ready = (Drawn.Ready) pattern.drawOn(new Commission(hint,
            Chosen.load(pattern.knobs(), new CompoundTag()), World.NONE, Direction.NORTH, 0));
        helper.assertValueEqual(ready.missing(), List.of(ResourceLocation.parse("missing:chair"),
            ResourceLocation.parse("missing:roof"), ResourceLocation.parse("missing:table"),
            ResourceLocation.parse("missing:window")), "drawing gathers missing ids");
        helper.assertValueEqual(ready.draft().cells().size(), 2, "drawing uses the available materials");
        Blueprint drawing = StructureNbt.toBlueprint(DraftTemplate.of(ready, 0), level.registryAccess(),
            UUID.randomUUID(), "pattern", 0, StructureNbt.AirMeaning.EXCAVATE, 20).orElseThrow();
        helper.assertValueEqual(drawing.missing(), ready.missing(), "the uploaded draft carries its missing list");
        book.add(level, drawing);
        helper.assertTrue(book.place(level, drawing.id(), "pattern", helper.absolutePos(BlockPos.ZERO),
            Optional.empty(), "", 0).isPresent(), "pattern can be commissioned");
        helper.succeed();
    }
}
