package io.github.izakyl.folkways.core.build;

import com.mojang.authlib.GameProfile;
import io.github.izakyl.folkways.core.build.draft.Templates;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.charter.Charters;
import io.github.izakyl.folkways.core.front.engine.registry.FolkwaysPlayerAttachments;
import io.github.izakyl.folkways.core.script.api.ColonyScripts;
import io.github.izakyl.folkways.core.testing.AsyncWait;
import java.io.IOException;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = "folkways_core", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class BuildingSnapshotGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(BuildingSnapshotGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 200)
    public static void rerunAfterRenameAndDelete(GameTestHelper helper) throws IOException {
        var level = helper.getLevel();
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "snapshot_keeper"));
        var colony = Charters.found(player, "Snapshot");
        player.setData(FolkwaysPlayerAttachments.CURRENT_COLONY, Optional.of(colony.id()));
        var at = helper.absolutePos(new BlockPos(2, 1, 2));
        String name = "snapshot-" + UUID.randomUUID();
        String renamed = name + "-renamed";
        var id = ResourceLocation.parse("local:blueprint/" + name);
        var next = ResourceLocation.parse("local:blueprint/" + renamed);
        try {
            level.setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
            var file = BlueprintShelf.owned(BlueprintCapture.read(level, BoundingBox.fromCorners(at, at),
                pos -> true), player.getUUID());
            ColonyScripts.write(colony, "snapshot_inner", "strength = 3");
            ColonyScripts.write(colony, "snapshot_outer", """
                load("//scripts/snapshot_inner", "strength")
                def register(b):
                    set("fields/snapshot", {"field": "comfort", "at": b.local(0, 0, 0),
                                            "strength": strength, "radius": 8})
                """);
            BuildPackets.saveCapture(name, file, Optional.of("""
                load("//scripts/snapshot_outer", "register")
                def on_built(b):
                    register(b)
                """));
            Templates.reload(level.getServer().getResourceManager());
            var shape = StructureNbt.toBlueprint(Templates.blueprint(id).orElseThrow(), level.registryAccess(),
                UUID.randomUUID(), "Snapshot", level.getGameTime(), StructureNbt.AirMeaning.EXCAVATE, 100)
                .orElseThrow();
            var presence = colony.service(BuildContent.ID, BuildPresence.class).orElseThrow();
            var raised = BuildPackets.raised(level, presence, shape, at.south(3), "blueprint:" + id,
                new CompoundTag(), Direction.NORTH, Marks.EMPTY, Optional.empty());
            helper.startSequence().thenWaitUntil(AsyncWait.until(helper, raised::isDone, "blueprint raised"))
                .thenExecute(() -> {
                    try {
                        helper.assertTrue(raised.join().filed(), "blueprint placed");
                        var record = Buildings.all(colony).getFirst();
                        helper.assertValueEqual(record.problems(), java.util.List.of(), "script problems");
                        helper.assertValueEqual(record.ledger().size(), 1, "original script ran");
                        helper.assertValueEqual(record.script().orElseThrow().libraries().size(), 2,
                            "transitive libraries saved");
                        var original = record.ledger().getFirst().after();
                        ColonyScripts.write(colony, "snapshot_inner", "strength = 2");
                        BlueprintShelf.edit(id, file, player.getUUID(), colony.id(), BlueprintShelf.Action.RENAME,
                            renamed);
                        Templates.reload(level.getServer().getResourceManager());
                        helper.assertTrue(Templates.script(id).isEmpty(), "old script no longer offered");
                        helper.assertTrue(Templates.script(next).isPresent(), "script renamed");
                        rerun(helper, colony, record.id(), original);
                        ColonyScripts.write(colony, "snapshot_outer", null);
                        BlueprintShelf.edit(next, file, player.getUUID(), colony.id(), BlueprintShelf.Action.DELETE, "");
                        Templates.reload(level.getServer().getResourceManager());
                        helper.assertTrue(Templates.script(next).isEmpty(), "renamed script deleted");
                        rerun(helper, colony, record.id(), original);
                    } catch (IOException failure) {
                        throw new IllegalStateException(failure);
                    } finally {
                        cleanup(colony, name, renamed);
                    }
                }).thenSucceed();
        } catch (IOException | RuntimeException failure) {
            cleanup(colony, name, renamed);
            throw failure;
        }
    }

    private static void rerun(GameTestHelper helper, Colony colony, UUID id,
            com.google.gson.JsonElement original) {
        var before = Buildings.all(colony).getFirst();
        helper.assertValueEqual(before.id(), id, "rerun target");
        Buildings.rerun(colony, before);
        var record = Buildings.all(colony).getFirst();
        helper.assertValueEqual(record.problems(), java.util.List.of(), "rerun problems");
        helper.assertValueEqual(record.ledger().size(), 1, "original script reran");
        helper.assertValueEqual(record.ledger().getFirst().after(), original, "original library behavior restored");
    }

    private static void cleanup(Colony colony, String name, String renamed) {
        try {
            for (String path : java.util.List.of(name, renamed)) {
                if (BlueprintShelf.occupied(path)) {
                    BlueprintShelf.delete(path, true);
                }
            }
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        } finally {
            colony.raze();
        }
    }
}
