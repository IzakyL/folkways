package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.combat.api.Commands;
import io.github.izakyl.folkways.core.combat.api.WeaponHands;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.ResidentKind;
import io.github.izakyl.folkways.core.resident.api.Locomotions;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.RegisterEvent;

/** What an add-on does to have residents of its own: an entity type with the resident's body, and a kind by its name. */
@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class AddOnKindGameTests {
    private static final ResourceLocation AUTOMATON =
        ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "test_automaton");
    private static EntityType<ResidentEntity> automaton;

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(AddOnKindGameTests.class);
    }

    @SubscribeEvent
    public static void types(RegisterEvent event) {
        event.register(Registries.ENTITY_TYPE, AUTOMATON, () -> automaton = EntityType.Builder
            .of(ResidentEntity::new, MobCategory.MISC).sized(0.6F, 1.95F).build(AUTOMATON.toString()));
    }

    @SubscribeEvent
    public static void attributes(EntityAttributeCreationEvent event) {
        event.put(automaton, ResidentEntity.createAttributes().build());
    }

    @SubscribeEvent
    public static void declare(Declaring event) {
        event.residentKind(ResidentKind.growing(AUTOMATON, Locomotions.named(Locomotions.WALKING))
            .taking(Commands.rows()));
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void anEntityTypeWithTheResidentsBodyHasItsOwnKind(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        ResidentEntity machine = automaton.create(level);
        ResidentEntity person = PersonBody.RESIDENT.get().create(level);
        try {
            for (ResidentEntity body : java.util.List.of(machine, person)) {
                body.setNoAi(true);
                body.moveTo(helper.absolutePos(new BlockPos(2, 2, 2)).getBottomCenter());
                level.addFreshEntity(body);
                colony.hold(PersonContent.ID, Claimed.Entity.of(body)).orElseThrow();
            }
            helper.assertValueEqual(Bodies.of(machine).orElseThrow().kind().id(), AUTOMATON, "the kind of its own type");
            helper.assertValueEqual(person.kind().id(), PersonBody.ID, "a person's kind");
            helper.assertTrue(colony.residents().stream().anyMatch(resident -> resident.id().equals(machine.id())
                && resident.kind().equals(AUTOMATON)), "the colony's list tells the kinds apart");
            helper.assertValueEqual(PersonPresence.heads(colony), 1, "only people count towards settlers");
            helper.assertTrue(machine.traits().isEmpty() && !person.traits().isEmpty(),
                "only what lives as people do has their traits");
            helper.assertTrue(machine.moodExplanation().isEmpty() && person.moodExplanation().isPresent(),
                "and their moods");
            machine.pack().setItem(0, new ItemStack(Items.IRON_SWORD));
            WeaponHands hands = WeaponHands.of(machine).orElseThrow();
            helper.assertTrue(hands.drawWeapon(0) && machine.getMainHandItem().is(Items.IRON_SWORD),
                "it holds weapons as the body does");
            hands.holsterWeapon();
        } finally {
            machine.discard();
            person.discard();
            colony.raze();
        }
        helper.succeed();
    }
}
