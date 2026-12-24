package io.github.izakyl.folkways.core.build;

import java.io.IOException;
import java.nio.file.Files;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = "folkways_core", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class BlueprintManagementGameTests {
    private BlueprintManagementGameTests() {
    }

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(BlueprintManagementGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void localNamespacePackIsReadOnly(GameTestHelper helper) throws IOException {
        UUID player = UUID.randomUUID();
        ResourceLocation id = ResourceLocation.parse("local:blueprint/pack_hut");
        CompoundTag file = BlueprintShelf.owned(new CompoundTag(), player);
        helper.assertTrue(BlueprintShelf.fromPack("pack_hut"), "pack template loaded in local namespace");
        refused(helper, id, file, player, UUID.randomUUID(), BlueprintShelf.Action.SHARE, "", "not_owner");
        try {
            BuildPackets.saveCapture("pack_hut", file, Optional.empty());
            helper.fail("capture must not shadow the pack template");
        } catch (BlueprintShelf.Refusal refusal) {
            helper.assertTrue(refusal.key.equals("folkways.blueprints.name_taken"), refusal.key);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void ownersManageAndShare(GameTestHelper helper) throws IOException {
        UUID owner = UUID.randomUUID();
        UUID member = UUID.randomUUID();
        UUID colony = UUID.randomUUID();
        String old = "management-" + UUID.randomUUID();
        String next = old + "-renamed";
        ResourceLocation id = ResourceLocation.parse("local:blueprint/" + old);
        ResourceLocation renamed = ResourceLocation.parse("local:blueprint/" + next);
        CompoundTag legacy = new CompoundTag();
        CompoundTag file = BlueprintShelf.owned(legacy, owner);
        try {
            BuildPackets.saveCapture(old, file, Optional.of("# script"));
            helper.assertTrue(BlueprintShelf.visible(legacy, member, ignored -> false), "legacy is public");
            helper.assertTrue(!BlueprintShelf.visible(file, member, colony::equals), "private even to members");
            refused(helper, id, file, member, colony, BlueprintShelf.Action.DELETE, "", "not_owner");
            refused(helper, id, file, owner, colony, BlueprintShelf.Action.RENAME, "../bad", "name_invalid");
            BuildPackets.saveCapture(next, legacy, Optional.empty());
            refused(helper, id, file, owner, colony, BlueprintShelf.Action.RENAME, next, "name_taken");
            BlueprintShelf.delete(next, true);
            BlueprintShelf.edit(id, file, owner, colony, BlueprintShelf.Action.SHARE, "");
            CompoundTag shared = NbtIo.readCompressed(BlueprintShelf.file(old, ".nbt"), NbtAccounter.unlimitedHeap());
            helper.assertTrue(BlueprintShelf.visible(shared, member, colony::equals), "member can see shared blueprint");
            helper.assertTrue(!BlueprintShelf.visible(shared, member, ignored -> false), "outsider cannot see it");
            refused(helper, id, shared, member, colony, BlueprintShelf.Action.RENAME, next, "not_owner");
            BlueprintShelf.edit(id, shared, owner, colony, BlueprintShelf.Action.RENAME, next);
            helper.assertTrue(!Files.exists(BlueprintShelf.file(old, ".nbt")), "old file is gone");
            helper.assertTrue(Files.exists(BlueprintShelf.file(next, ".star")), "script follows rename");
            BlueprintShelf.edit(renamed, shared, owner, colony, BlueprintShelf.Action.UNSHARE, "");
            CompoundTag unshared = NbtIo.readCompressed(BlueprintShelf.file(next, ".nbt"), NbtAccounter.unlimitedHeap());
            helper.assertTrue(BlueprintShelf.shared(unshared).isEmpty(), "sharing removed on disk");
            BlueprintShelf.edit(renamed, unshared, owner, colony, BlueprintShelf.Action.DELETE, "");
            helper.assertTrue(!BlueprintShelf.occupied(next), "structure, piece and script deleted");
        } finally {
            if (Files.exists(BlueprintShelf.file(old, ".nbt"))) {
                BlueprintShelf.delete(old, true);
            }
            if (Files.exists(BlueprintShelf.file(next, ".nbt"))) {
                BlueprintShelf.delete(next, true);
            }
        }
        helper.succeed();
    }

    private static void refused(GameTestHelper helper, ResourceLocation id, CompoundTag file, UUID player,
            UUID colony, BlueprintShelf.Action action, String name, String reason) throws IOException {
        try {
            BlueprintShelf.edit(id, file, player, colony, action, name);
            helper.fail("expected refusal: " + reason);
        } catch (BlueprintShelf.Refusal refusal) {
            helper.assertValueEqual(refusal.key, "folkways.blueprints." + reason, "translated refusal");
        }
    }
}
