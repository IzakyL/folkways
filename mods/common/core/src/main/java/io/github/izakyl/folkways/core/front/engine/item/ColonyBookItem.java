package io.github.izakyl.folkways.core.front.engine.item;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.card.net.CardOpen;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.charter.CurrentColony;
import io.github.izakyl.folkways.core.facility.api.Facilities;
import io.github.izakyl.folkways.core.facility.api.Facility;
import io.github.izakyl.folkways.core.front.api.Shape;
import io.github.izakyl.folkways.core.front.ui.screen.ColonyShell;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

// The book is how a player reaches the colony they act for, not what lets them: any colony book opens the panel and
// marks the world for whichever colony the player has chosen, if they keep it.
public class ColonyBookItem extends Item {
    public ColonyBookItem(Properties properties) {
        super(properties);
    }

    public static Item item() {
        return BuiltInRegistries.ITEM.get(id());
    }

    public static ResourceLocation id() {
        return PlatformIds.of(FolkwaysCoreMod.MOD_ID, "colony_book");
    }

    // Forge calls this hook directly. Fabric dispatches the same action from UseBlockCallback.
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (!(level instanceof ServerLevel serverLevel) || !(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        // A block the colony holds opens on its card; anything else opens the colony's own panel.
        BlockPos at = context.getClickedPos();
        Optional<Colony> colony = CurrentColony.of(serverPlayer);
        Optional<Facility> held = colony.flatMap(kept -> Facilities.at(serverLevel, kept,
            WorldPos.of(serverLevel, at)).stream().findFirst());
        if (held.isPresent()) {
            CardOpen.send(serverPlayer, colony.get().id(), held.get().id());
        } else {
            ColonyShell.open(serverPlayer);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer serverPlayer) {
            ColonyShell.open(serverPlayer);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    /** What the book does with a click; sneak and the wheel turn it to the next gesture. */
    public static Shape.Gesture gesture(ItemStack stack) {
        return BookProperties.gesture(stack);
    }

    public static void setGesture(ItemStack stack, Shape.Gesture gesture) {
        BookProperties.setGesture(stack, gesture);
    }

    public static Optional<ItemStack> heldBook(Player player) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (stack.getItem() instanceof ColonyBookItem) {
                return Optional.of(stack);
            }
        }
        return Optional.empty();
    }
}
