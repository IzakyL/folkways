package io.github.izakyl.folkways.vanilla.person.trait;

import io.github.izakyl.folkways.core.effect.Stats;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class TraitGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(TraitGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void arrivalDrawsCompatibleTraits(GameTestHelper helper) {
        var level = helper.getLevel();
        var person = PersonBody.RESIDENT.get().create(level);
        var registry = level.registryAccess().registryOrThrow(Traits.REGISTRY);
        for (int i = 0; i < 100; i++) {
            var ids = Traits.draw(level.registryAccess(), new UUID(1, i));
            helper.assertTrue(ids.size() == 2 && !ids.getFirst().equals(ids.getLast()), "two distinct traits");
            helper.assertTrue(!registry.get(ids.getFirst()).excludes().contains(ids.getLast())
                && !registry.get(ids.getLast()).excludes().contains(ids.getFirst()), "no incompatible pair");
        }
        helper.assertTrue(person.traits().size() == 2, "new resident has two traits");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void missingTraitsRollOnce(GameTestHelper helper) {
        var level = helper.getLevel();
        var original = PersonBody.RESIDENT.get().create(level);
        original.setUUID(new UUID(23, 42));
        CompoundTag old = original.saveWithoutId(new CompoundTag());
        old.remove("innate_traits");
        var first = PersonBody.RESIDENT.get().create(level);
        var second = PersonBody.RESIDENT.get().create(level);
        first.load(old.copy());
        second.load(old.copy());
        helper.assertValueEqual(first.traits(), second.traits(), "legacy UUID draw is deterministic");
        var saved = first.saveWithoutId(new CompoundTag());
        helper.assertTrue(saved.contains("innate_traits"), "draw is written");
        var reloaded = PersonBody.RESIDENT.get().create(level);
        reloaded.load(saved);
        helper.assertValueEqual(reloaded.traits(), first.traits(), "saved draw survives reload");
        saved.put("innate_traits", new ListTag());
        reloaded.load(saved);
        helper.assertTrue(reloaded.traits().isEmpty(), "explicit empty assignment never rerolls");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void traitEffectsUseLedger(GameTestHelper helper) {
        var person = PersonBody.RESIDENT.get().create(helper.getLevel());
        CompoundTag saved = person.saveWithoutId(new CompoundTag());
        ListTag ids = new ListTag();
        ids.add(StringTag.valueOf("folkways_vanilla:diligent"));
        ids.add(StringTag.valueOf("folkways_vanilla:delicate"));
        saved.put("innate_traits", ids);
        person.load(saved);
        var effects = person.effects();
        helper.assertTrue(effects.breakdown(Stats.WORK_SPEED).parts().stream()
            .anyMatch(part -> part.source().equals("trait/folkways_vanilla:diligent") && part.value() == 1.05),
            "work speed lists diligent");
        helper.assertTrue(Math.abs(effects.value(Stats.DISCOMFORT) - 1.3) < 1e-9, "delicate increases discomfort");
        helper.succeed();
    }
}
