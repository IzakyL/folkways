package io.github.izakyl.folkways.core.front.client.ponder.scenes;

import io.github.izakyl.folkways.core.front.api.Shape;
import io.github.izakyl.folkways.core.front.engine.item.ColonyBookItem;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

// Stacks and bodies the basics scenes share.
@OnlyIn(Dist.CLIENT)
public final class SceneBooks {

    private static final ResourceLocation RESIDENT = new ResourceLocation("folkways_vanilla", "resident");

    private SceneBooks() {
    }

    static ItemStack book() {
        return new ItemStack(io.github.izakyl.folkways.core.FolkwaysCoreMod.COLONY_BOOK.get());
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
