package io.github.izakyl.folkways.vanilla.person.ambient;

import io.github.izakyl.folkways.core.resident.api.Doing;
import io.github.izakyl.folkways.core.resident.api.WorkGesture;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * One thing to be seen doing: walk to a cell, then keep at it for a time. Nothing is used up, made or moved; the item
 * in hand is only shown.
 *
 * @param at    the cell to stand in
 * @param focus what to face and reach for; the bed itself for {@link WorkGesture#LIE}
 * @param ticks how long to keep at it once there
 * @param doing what it is, which also picks the motion, as for work of the same name
 * @param laden whether the item is a load carried in both arms on the way
 */
public record AmbientScene(BlockPos at, Optional<BlockPos> focus, int ticks, Doing doing, WorkGesture gesture,
                           ItemStack hand, boolean laden) {

    public AmbientScene {
        at = at.immutable();
        focus = focus.map(BlockPos::immutable);
    }

    public static AmbientScene of(BlockPos at, int ticks, ResourceLocation doing) {
        return new AmbientScene(at, Optional.empty(), ticks, Doing.open(doing), WorkGesture.NONE, ItemStack.EMPTY, false);
    }

    public AmbientScene facing(BlockPos focus) {
        return new AmbientScene(at, Optional.of(focus), ticks, doing, gesture, hand, laden);
    }

    public AmbientScene gesture(WorkGesture gesture) {
        return new AmbientScene(at, focus, ticks, doing, gesture, hand, laden);
    }

    /** With a tool or the like in hand. */
    public AmbientScene holding(ItemStack shown) {
        return new AmbientScene(at, focus, ticks, doing, gesture, shown.copy(), false);
    }

    /** With a load brought along in both arms. */
    public AmbientScene carrying(ItemStack shown) {
        return new AmbientScene(at, focus, ticks, doing, gesture, shown.copy(), true);
    }

    boolean continues(AmbientScene last) {
        return at.equals(last.at) && focus.equals(last.focus) && gesture == last.gesture
            && doing.what().equals(last.doing.what()) && ItemStack.isSameItem(hand, last.hand);
    }
}
