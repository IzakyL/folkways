package io.github.izakyl.folkways.core.front.client.ponder.scenes;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.front.api.Shape;
import io.github.izakyl.folkways.core.front.engine.item.ColonyBookItem;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;

// Stacks and bodies the basics scenes share.
public final class SceneBooks {

    private static final ResourceLocation RESIDENT = PlatformIds.of("folkways_vanilla", "resident");

    private SceneBooks() {
    }

    static ItemStack book() {
        return new ItemStack(ColonyBookItem.item());
    }

    public static ItemStack book(Shape.Gesture gesture) {
        ItemStack book = book();
        ColonyBookItem.setGesture(book, gesture);
        return book;
    }

    // The resident body belongs to the person plugin; front looks it up by id instead of importing it.
    // Every text beat must run whether or not it is there (the lang keys count them), so a missing
    // resident falls back to the registry's default body rather than dropping a beat.
    static EntityType<?> resident() {
        return BuiltInRegistries.ENTITY_TYPE.get(RESIDENT);
    }
}
