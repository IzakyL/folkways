package io.github.izakyl.folkways.core.command.combat.group;

import com.mojang.authlib.GameProfile;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.charter.Charter;
import io.github.izakyl.folkways.core.colony.charter.Charters;
import io.github.izakyl.folkways.core.command.combat.command.ResidentCommands;
import io.github.izakyl.folkways.core.command.combat.control.CombatSelectionOwnership;
import io.github.izakyl.folkways.core.front.engine.registry.FolkwaysItems;
import io.github.izakyl.folkways.core.front.engine.registry.FolkwaysPlayerAttachments;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.runtime.Elsewhere;
import io.github.izakyl.folkways.core.runtime.LaborFixture;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.PersonContent;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

/** A colony with a player the server can look up, a stone field and a second floor in the Nether. */
final class SquadScene {
    static final int SIDE = 22;

    final ServerLevel level;
    final Colony colony;
    final ResidentCommands commands;
    final UnitGroups groups;
    final CombatSelectionOwnership ownership;
    final ServerPlayer player;
    final Elsewhere nether;
    final List<Entity> bodies = new ArrayList<>();
    private final List<ServerPlayer> visitors = new ArrayList<>();
    private final GameTestHelper helper;
    private final LaborFixture labour;
    private final LaborFixture away;
    private final Map<UUID, ServerPlayer> online;

    @SuppressWarnings("unchecked")
    SquadScene(GameTestHelper helper) {
        this.helper = helper;
        level = helper.getLevel();
        colony = Colonies.mint(level.getServer());
        commands = ResidentCommands.of(colony);
        groups = UnitGroups.of(colony);
        ownership = CombatSelectionOwnership.of(colony);
        nether = new Elsewhere(helper);
        labour = new LaborFixture(colony, level);
        away = new LaborFixture(colony, nether.level);
        try {
            var field = PlayerList.class.getDeclaredField("playersByUUID");
            field.setAccessible(true);
            online = (Map<UUID, ServerPlayer>) field.get(level.getServer().getPlayerList());
        } catch (ReflectiveOperationException unavailable) {
            throw new IllegalStateException(unavailable);
        }
        Cleanup.on(helper, this::close);
        player = visitor("squad_scene");
        Charters.keep(colony, Charter.founded("squad scene", player.getUUID()));
        for (int x = 0; x < SIDE; x++) {
            for (int z = 0; z < SIDE; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
        stand(10, 10);
        helper.onEachTick(() -> {
            if (online.containsKey(player.getUUID())) {
                ownership.heartbeat(player);
            }
            labour.tick();
            away.tick();
        });
    }

    /** An online player with this colony's book in hand, who is not a member of it. */
    ServerPlayer visitor(String name) {
        ServerPlayer visitor = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), name));
        visitor.setData(FolkwaysPlayerAttachments.CURRENT_COLONY, Optional.of(colony.id()));
        visitor.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(FolkwaysItems.COLONY_BOOK.get()));
        visitors.add(visitor);
        online.put(visitor.getUUID(), visitor);
        return visitor;
    }

    void online(boolean present) {
        if (present) {
            online.put(player.getUUID(), player);
        } else {
            online.remove(player.getUUID());
        }
    }

    WorldPos at(int x, int z) {
        return WorldPos.of(level, helper.absolutePos(new BlockPos(x, 1, z)));
    }

    void stand(int x, int z) {
        BlockPos feet = at(x, z).block(level);
        player.setServerLevel(level);
        player.moveTo(feet.getX() + .5, feet.getY(), feet.getZ() + .5);
    }

    List<Body> people(int count) {
        List<Body> people = new ArrayList<>();
        for (int n = 0; n < count; n++) {
            Body body = PersonBody.RESIDENT.get().create(level);
            BlockPos feet = at(2, 7 + n * 2).block(level);
            body.mob().moveTo(feet.getX() + .5, feet.getY(), feet.getZ() + .5);
            level.addFreshEntity(body.mob());
            colony.hold(PersonContent.ID, Claimed.Entity.of(body.mob())).orElseThrow();
            body.joinColony(colony.id());
            bodies.add(body.mob());
            people.add(body);
        }
        ownership.select(player, people.stream().map(Body::id).toList());
        return List.copyOf(people);
    }

    /** Sends a resident to the Nether floor, as a portal or another mod's shuttle does. */
    Body transfer(Body body, int x, int z) {
        Entity there = nether.send(body.mob(), x, z);
        bodies.add(there);
        return (Body) there;
    }

    /** Unloads a resident and returns what brings them back. */
    CompoundTag unload(Body body) {
        CompoundTag saved = new CompoundTag();
        body.mob().save(saved);
        body.mob().remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        return saved;
    }

    Body reload(CompoundTag saved) {
        Entity entity = EntityType.loadEntityRecursive(saved, level, loaded -> loaded);
        bodies.add(entity);
        level.addFreshEntity(entity);
        return (Body) entity;
    }

    private void close() {
        ownership.clearContext(player);
        labour.close();
        away.close();
        bodies.forEach(Entity::discard);
        colony.raze();
        for (ServerPlayer visitor : visitors) {
            visitor.setServerLevel(level);
            visitor.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            online.remove(visitor.getUUID(), visitor);
        }
        nether.close();
    }
}
