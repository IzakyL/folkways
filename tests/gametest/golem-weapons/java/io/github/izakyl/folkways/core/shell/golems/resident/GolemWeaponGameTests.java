package io.github.izakyl.folkways.core.shell.golems.resident;

import dev.xkmc.modulargolems.content.entity.common.AbstractGolemEntity;
import dev.xkmc.modulargolems.init.data.MGConfig;
import com.mojang.authlib.GameProfile;
import io.github.izakyl.folkways.core.colony.charter.Charter;
import io.github.izakyl.folkways.core.colony.charter.Charters;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.command.combat.command.ResidentCommands;
import io.github.izakyl.folkways.core.equipment.api.EquipmentProfile;
import io.github.izakyl.folkways.core.equipment.api.EquipmentProfiles;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.front.engine.colony.MemberToggle;
import io.github.izakyl.folkways.core.front.engine.registry.FolkwaysItems;
import io.github.izakyl.folkways.core.front.engine.registry.FolkwaysPlayerAttachments;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.ResidentKind;
import io.github.izakyl.folkways.core.runtime.LaborFixture;
import io.github.izakyl.folkways.core.shell.golems.domain.GolemContent;
import io.github.izakyl.folkways.core.runtime.Elsewhere;
import io.github.izakyl.folkways.core.store.api.ColonyStores;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Golems with the weapons of an equipment profile. Runs with and without Vanilla, so it names nothing of Vanilla's. */
@EventBusSubscriber(modid = "folkways_core", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_core")
@PrefixGameTestTemplate(false)
public final class GolemWeaponGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(GolemWeaponGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1200)
    public static void aGolemFetchesItsProfilesSwordAndKillsOnAnOrder(GameTestHelper helper) {
        Arena arena = new Arena(helper);
        AbstractGolemEntity<?, ?> golem = arena.golem(GolemKinds.HUMANOID_GOLEM, 2);
        golem.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.WOODEN_SHOVEL));
        arena.store.setItem(0, new ItemStack(Items.IRON_SWORD));
        arena.assign(golem, Items.IRON_SWORD);
        Zombie foe = arena.zombie(14);
        boolean[] drew = {false};
        helper.onEachTick(() -> drew[0] |= golem.isAlive() && golem.getMainHandItem().is(Items.IRON_SWORD));
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(arena.body(golem).pack().countItem(Items.IRON_SWORD) == 1,
                "the golem takes the sword from the store" + arena.told(golem)))
            .thenExecute(() -> {
                helper.assertTrue(arena.store.isEmpty(), "the store gave up its only sword");
                arena.attack(golem, foe);
            })
            .thenWaitUntil(() -> helper.assertFalse(foe.isAlive(), "the golem kills its target" + arena.told(golem)))
            .thenWaitUntil(() -> helper.assertFalse(arena.body(golem).weaponDrawn(), "the weapon is put away"))
            .thenWaitUntil(arena::assertOrderWon)
            .thenExecute(() -> {
                helper.assertTrue(drew[0], "it fought with the sword itself in its hand");
                helper.assertTrue(golem.getMainHandItem().is(Items.WOODEN_SHOVEL), "its own item is back in its hand");
                helper.assertValueEqual(arena.body(golem).pack().countItem(Items.IRON_SWORD), 1, "swords in the pack");
                helper.assertTrue(arena.body(golem).pack().contents().stream().anyMatch(stack ->
                    stack.is(Items.IRON_SWORD) && stack.getDamageValue() > 0), "the blows wore the real sword");
            })
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1600)
    public static void aGolemFetchesItsProfilesBowAndArrowsAndKillsFromAfar(GameTestHelper helper) {
        Arena arena = new Arena(helper);
        AbstractGolemEntity<?, ?> golem = arena.golem(GolemKinds.HUMANOID_GOLEM, 2);
        arena.store.setItem(0, new ItemStack(Items.BOW));
        arena.store.setItem(1, new ItemStack(Items.ARROW, 64));
        EquipmentProfile profile = arena.assign(golem, Items.BOW);
        int rounds = profile.entries().stream().filter(entry -> !entry.weapon())
            .mapToInt(EquipmentProfile.Entry::target).sum();
        helper.assertTrue(rounds > 0, "a bow brings its arrows into the profile");
        Zombie foe = arena.zombie(11);
        double[] nearest = {Double.MAX_VALUE};
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(arena.body(golem).pack().countItem(Items.BOW) == 1
                && arena.body(golem).pack().countItem(Items.ARROW) >= Math.min(rounds, 64),
                "the golem takes the bow and its arrows" + arena.told(golem)))
            .thenExecute(() -> {
                arena.attack(golem, foe);
                helper.onEachTick(() -> nearest[0] = Math.min(nearest[0], golem.distanceTo(foe)));
            })
            .thenWaitUntil(() -> helper.assertFalse(foe.isAlive(), "the golem shoots its target"
                + arena.told(golem)))
            .thenWaitUntil(() -> helper.assertFalse(arena.body(golem).weaponDrawn(), "the bow is put away"))
            .thenWaitUntil(arena::assertOrderWon)
            .thenExecute(() -> {
                helper.assertTrue(nearest[0] > 4, "it never came within reach of a blow: " + nearest[0]);
                helper.assertValueEqual(arena.body(golem).pack().countItem(Items.BOW), 1, "bows in the pack");
                helper.assertTrue(golem.getMainHandItem().isEmpty(), "its empty hand is empty again");
                helper.assertTrue(arena.body(golem).pack().countItem(Items.ARROW) + arena.store.countItem(Items.ARROW)
                    < 64, "real arrows were spent");
            })
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 800)
    public static void aMetalGolemKillsBarehandedAndLeavesACarriedSword(GameTestHelper helper) {
        Arena arena = new Arena(helper);
        AbstractGolemEntity<?, ?> golem = arena.golem(GolemKinds.METAL_GOLEM, 2);
        arena.body(golem).pack().setItem(0, new ItemStack(Items.IRON_SWORD));
        Zombie foe = arena.zombie(8);
        arena.attack(golem, foe);
        helper.onEachTick(() -> helper.assertFalse(golem.getMainHandItem().is(Items.IRON_SWORD),
            "a metal golem cannot hold a sword"));
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertFalse(foe.isAlive(), "the golem kills its target" + arena.told(golem)))
            .thenWaitUntil(arena::assertOrderWon)
            .thenExecute(() -> {
                List<ItemStack> kept = new ArrayList<>(arena.body(golem).pack().contents());
                for (int slot = 0; slot < arena.store.getContainerSize(); slot++) {
                    kept.add(arena.store.getItem(slot));
                }
                helper.assertValueEqual(kept.stream().filter(stack -> stack.is(Items.IRON_SWORD)
                    && !stack.isDamaged()).count(), 1L, "unused swords in its pack or the store");
            })
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void aProfileWithAWeaponTheGolemCannotHoldIsRefusedWithTheReason(GameTestHelper helper) {
        Arena arena = new Arena(helper);
        for (ResidentKind kind : List.of(GolemKinds.METAL_GOLEM, GolemKinds.DOG_GOLEM)) {
            AbstractGolemEntity<?, ?> golem = arena.golem(kind, 2);
            try {
                arena.assign(golem, Items.IRON_SWORD);
                helper.fail(kind.id() + " cannot be given a sword");
            } catch (EquipmentProfiles.Unfit refused) {
                helper.assertTrue(refused.reason().getContents() instanceof TranslatableContents told
                    && told.getKey().equals("folkways.equipment.cannot_wield"), "the refusal says why");
            }
            helper.assertTrue(EquipmentProfiles.of(arena.colony).assigned(golem.getUUID()).isEmpty(),
                "nothing was assigned");
        }
        arena.assign(arena.golem(GolemKinds.HUMANOID_GOLEM, 4), Items.IRON_SWORD);
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void aToolIsOnlyPicturedInAGolemsHand(GameTestHelper helper) {
        Arena arena = new Arena(helper);
        AbstractGolemEntity<?, ?> golem = arena.golem(GolemKinds.HUMANOID_GOLEM, 2);
        ItemStack own = new ItemStack(Items.DIAMOND_SWORD);
        golem.setItemSlot(EquipmentSlot.MAINHAND, own);
        arena.body(golem).presentHeldItem(new ItemStack(Items.IRON_PICKAXE));
        helper.assertTrue(golem.getMainHandItem() == own, "working leaves the golem's own item in its hand");
        helper.assertTrue(GolemHands.shown(golem).is(Items.IRON_PICKAXE), "while clients see the tool");
        arena.body(golem).clearHandPresentation();
        helper.assertTrue(golem.getMainHandItem() == own && GolemHands.shown(golem).isEmpty(), "and then its own again");
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void leavingTheColonyGivesEachItemBackOnce(GameTestHelper helper) {
        Arena arena = new Arena(helper);
        AbstractGolemEntity<?, ?> golem = arena.drawn();
        arena.body(golem).leaveColony();
        helper.assertTrue(golem.getMainHandItem().is(Items.WOODEN_SHOVEL), "the golem holds its own item again");
        helper.assertFalse(GolemHands.drawn(golem), "nothing of the colony's is in its hand");
        arena.assertOnce(golem, Items.IRON_SWORD);
        arena.assertOnce(golem, Items.WOODEN_SHOVEL);
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void dyingDropsEachItemOnce(GameTestHelper helper) {
        Arena arena = new Arena(helper);
        AbstractGolemEntity<?, ?> golem = arena.drawn();
        golem.kill();
        helper.assertFalse(golem.isAlive(), "the golem dies");
        arena.assertOnce(golem, Items.IRON_SWORD);
        arena.assertOnce(golem, Items.WOODEN_SHOVEL);
        helper.assertTrue(arena.dropped(Items.IRON_SWORD) == 1 && arena.dropped(Items.WOODEN_SHOVEL) == 1,
            "both lie where the golem fell");
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void aGolemSavedWithADrawnWeaponComesBackWithEachItemOnce(GameTestHelper helper) {
        Arena arena = new Arena(helper);
        AbstractGolemEntity<?, ?> golem = arena.drawn();
        CompoundTag saved = new CompoundTag();
        helper.assertTrue(golem.save(saved), "the golem is saved as it stands");
        golem.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        AbstractGolemEntity<?, ?> back = (AbstractGolemEntity<?, ?>) EntityType.create(saved, arena.level).orElseThrow();
        arena.entities.add(back);
        helper.assertTrue(arena.level.addFreshEntity(back), "the golem is loaded again");
        helper.assertTrue(back.getMainHandItem().is(Items.WOODEN_SHOVEL), "it holds its own item");
        helper.assertFalse(arena.body(back).weaponDrawn(), "and its weapon is put away");
        arena.assertOnce(back, Items.IRON_SWORD);
        arena.assertOnce(back, Items.WOODEN_SHOVEL);
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void aDrawnWeaponWithoutAFightIsPutAway(GameTestHelper helper) {
        Arena arena = new Arena(helper);
        AbstractGolemEntity<?, ?> golem = arena.drawn();
        helper.runAfterDelay(3, () -> {
            helper.assertTrue(golem.getMainHandItem().is(Items.WOODEN_SHOVEL), "the golem takes its own item back");
            arena.assertOnce(golem, Items.IRON_SWORD);
            helper.succeed();
        });
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1200)
    public static void aGolemReloadedInTheMiddleOfItsOrderWinsIt(GameTestHelper helper) {
        Arena arena = new Arena(helper);
        AbstractGolemEntity<?, ?> first = arena.golem(GolemKinds.HUMANOID_GOLEM, 2);
        first.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.WOODEN_SHOVEL));
        arena.body(first).pack().setItem(0, new ItemStack(Items.IRON_SWORD));
        Zombie foe = arena.zombie(8);
        arena.attack(first, foe);
        AtomicReference<AbstractGolemEntity<?, ?>> back = new AtomicReference<>();
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(GolemHands.attack(first) != null && foe.getHealth() < foe.getMaxHealth(),
                "the golem is in the middle of the fight" + arena.told(first)))
            .thenExecute(() -> {
                CompoundTag saved = new CompoundTag();
                helper.assertTrue(first.save(saved), "the golem is saved with the sword in its hand");
                first.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                back.set((AbstractGolemEntity<?, ?>) EntityType.create(saved, arena.level).orElseThrow());
                arena.entities.add(back.get());
                arena.level.addFreshEntity(back.get());
                helper.assertFalse(arena.body(back.get()).weaponDrawn(), "it comes back with its own item in its hand");
            })
            .thenWaitUntil(() -> helper.assertFalse(foe.isAlive(), "it goes on with the order" + arena.told(back.get())))
            .thenWaitUntil(arena::assertOrderWon)
            .thenWaitUntil(() -> helper.assertFalse(arena.body(back.get()).weaponDrawn(), "the weapon is put away"))
            .thenExecute(() -> {
                helper.assertTrue(back.get().getMainHandItem().is(Items.WOODEN_SHOVEL), "its own item is back");
                arena.assertOnce(back.get(), Items.IRON_SWORD);
                arena.assertOnce(back.get(), Items.WOODEN_SHOVEL);
            })
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 800)
    public static void aGolemSentToAnotherDimensionMidFightKeepsEachItemOnce(GameTestHelper helper) {
        Arena arena = new Arena(helper);
        Elsewhere nether = new Elsewhere(helper);
        // Modular Golems keeps golems out of other dimensions unless its config says otherwise.
        boolean allowed = MGConfig.COMMON.allowDimensionChange.get();
        MGConfig.COMMON.allowDimensionChange.set(true);
        Cleanup.on(helper, () -> {
            MGConfig.COMMON.allowDimensionChange.set(allowed);
            nether.close();
        });
        AbstractGolemEntity<?, ?> first = arena.golem(GolemKinds.HUMANOID_GOLEM, 2);
        first.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.WOODEN_SHOVEL));
        arena.body(first).pack().setItem(0, new ItemStack(Items.IRON_SWORD));
        Zombie foe = arena.zombie(8);
        arena.attack(first, foe);
        AtomicReference<AbstractGolemEntity<?, ?>> there = new AtomicReference<>();
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(GolemHands.attack(first) != null,
                "the golem is in the middle of the fight" + arena.told(first)))
            .thenExecute(() -> {
                there.set((AbstractGolemEntity<?, ?>) nether.send(first, 5, 5));
                arena.entities.add(there.get());
            })
            // Long enough for the runner to give up the work of the entity that left.
            .thenIdle(150)
            .thenExecute(() -> {
                helper.assertTrue(arena.given.getFirst().status() == ResidentCommands.Status.RELEASED,
                    "an attack does not follow into another dimension");
                helper.assertFalse(arena.body(there.get()).weaponDrawn(), "the weapon is put away");
                helper.assertTrue(there.get().getMainHandItem().is(Items.WOODEN_SHOVEL), "its own item is back");
                arena.assertOnce(there.get(), Items.IRON_SWORD);
                arena.assertOnce(there.get(), Items.WOODEN_SHOVEL);
            })
            .thenSucceed();
    }

    private static final class Arena {
        final GameTestHelper helper;
        final ServerLevel level;
        final Colony colony;
        final Container store;
        final ServerPlayer commander;
        final LaborFixture labor;
        final List<Entity> entities = new ArrayList<>();
        private boolean open = true;
        private List<ResidentCommands.Order> given = List.of();

        Arena(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            for (int x = 0; x < 22; x++) {
                for (int z = 0; z < 7; z++) {
                    helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
                }
            }
            BlockPos at = new BlockPos(5, 1, 5);
            helper.setBlock(at, Blocks.CHEST);
            store = (Container) helper.getBlockEntity(at);
            colony = Colonies.mint(level.getServer());
            commander = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "golem_commander"));
            online(level).put(commander.getUUID(), commander);
            commander.setData(FolkwaysPlayerAttachments.CURRENT_COLONY, Optional.of(colony.id()));
            commander.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(FolkwaysItems.COLONY_BOOK.get()));
            commander.moveTo(helper.absolutePos(new BlockPos(10, 1, 6)).getBottomCenter());
            Charters.keep(colony, Charter.founded("golem weapons", commander.getUUID()));
            BlockPos chest = helper.absolutePos(at);
            helper.assertTrue(MemberToggle.toggleAt(level, colony, chest, commander).refusal().isEmpty(),
                "the book registers the chest");
            helper.assertValueEqual(colony.claimAt(WorldPos.of(level, chest)).orElseThrow().owner(), ColonyStores.ID,
                "the chest is an ordinary store");
            labor = new LaborFixture(colony, level);
            helper.onEachTick(() -> {
                if (open) {
                    labor.tick();
                }
            });
            Cleanup.on(helper, () -> {
                open = false;
                labor.close();
                entities.forEach(Entity::discard);
                colony.raze();
                commander.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
                online(level).remove(commander.getUUID());
            });
        }

        /**
         * The players the server can look up. An attack order lasts only while its commander is one of them, a fake
         * player never is, and mods refuse the login of a mock one that lacks their network channels.
         */
        @SuppressWarnings("unchecked")
        private static Map<UUID, ServerPlayer> online(ServerLevel level) {
            try {
                var players = PlayerList.class.getDeclaredField("playersByUUID");
                players.setAccessible(true);
                return (Map<UUID, ServerPlayer>) players.get(level.getServer().getPlayerList());
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }

        AbstractGolemEntity<?, ?> golem(ResidentKind kind, int x) {
            var golem = (AbstractGolemEntity<?, ?>) BuiltInRegistries.ENTITY_TYPE.get(kind.id()).create(level);
            place(golem, x);
            colony.hold(GolemContent.BODY, Claimed.Entity.of(golem)).orElseThrow();
            return golem;
        }

        /** A golem of the colony's with a wooden shovel of its own, and the pack's iron sword in its hand. */
        AbstractGolemEntity<?, ?> drawn() {
            var golem = golem(GolemKinds.HUMANOID_GOLEM, 2);
            golem.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.WOODEN_SHOVEL));
            body(golem).pack().setItem(0, new ItemStack(Items.IRON_SWORD));
            helper.assertTrue(body(golem).drawWeapon(0), "the golem draws the sword");
            helper.assertTrue(golem.getMainHandItem().is(Items.IRON_SWORD) && body(golem).pack().isEmpty(),
                "the sword itself moves to its hand");
            return golem;
        }

        Zombie zombie(int x) {
            Zombie zombie = EntityType.ZOMBIE.create(level);
            zombie.setNoAi(true);
            zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.CARVED_PUMPKIN));
            place(zombie, x);
            return zombie;
        }

        private void place(Entity entity, int x) {
            entity.moveTo(helper.absolutePos(new BlockPos(x, 1, 2)).getBottomCenter());
            level.addFreshEntity(entity);
            entities.add(entity);
        }

        GolemBody body(AbstractGolemEntity<?, ?> golem) {
            return (GolemBody) Bodies.of(golem).orElseThrow();
        }

        EquipmentProfile assign(AbstractGolemEntity<?, ?> golem, Item weapon) {
            EquipmentProfiles profiles = EquipmentProfiles.of(colony);
            EquipmentProfile profile = profiles.add(profiles.create("Weapon").id(),
                EquipmentProfile.Entry.carried(ItemSpec.of(weapon), 1, 1));
            profiles.assign(List.of(golem.getUUID()), Optional.of(profile.id()));
            return profile;
        }

        /** The order itself brought the target down, rather than anything else the colony does about monsters. */
        void assertOrderWon() {
            helper.assertTrue(given.stream().allMatch(order ->
                order.attackEnd() == ResidentCommands.AttackEnd.TARGET_DEFEATED), "the attack order won: "
                + given.stream().map(ResidentCommands.Order::attackEnd).toList());
        }

        void attack(AbstractGolemEntity<?, ?> golem, Entity foe) {
            given = ResidentCommands.of(colony).attack(List.of(body(golem)), foe, commander);
        }

        int dropped(Item item) {
            return level.getEntitiesOfClass(ItemEntity.class, helper.getBounds().inflate(2)).stream()
                .map(ItemEntity::getItem).filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
        }

        void assertOnce(AbstractGolemEntity<?, ?> golem, Item item) {
            ItemStack held = golem.getMainHandItem();
            helper.assertValueEqual(body(golem).pack().countItem(item) + (held.is(item) ? held.getCount() : 0)
                + dropped(item), 1, "how many there are of " + item);
        }

        String told(AbstractGolemEntity<?, ?> golem) {
            return " hand=" + golem.getMainHandItem() + " pack=" + body(golem).pack().contents() + " at="
                + golem.blockPosition() + " orders=" + given.stream()
                    .map(order -> order.status() + "/" + order.attackEnd() + "/" + order.failure()).toList() + " route=" + labor.route(body(golem))
                + " diagnosis=" + labor.diagnosis();
        }
    }
}
