package io.github.izakyl.folkways.core;

import io.github.izakyl.folkways.core.forge.ColonyBook;
import io.github.izakyl.folkways.core.forge.ColonyCommands;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemQuery;
import net.minecraft.world.item.Item;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TagsUpdatedEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod(FolkwaysCoreMod.ID)
public final class FolkwaysCoreMod {
    public static final String ID = "folkways_core";
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ID);
    public static final RegistryObject<Item> COLONY_BOOK = ITEMS.register("colony_book", ColonyBook::new);

    public FolkwaysCoreMod(FMLJavaModLoadingContext context) {
        ITEMS.register(context.getModEventBus());
        MinecraftForge.EVENT_BUS.addListener(ColonyCommands::register);
        MinecraftForge.EVENT_BUS.addListener(ColonyBook::mark);
        MinecraftForge.EVENT_BUS.addListener(ColonyBook::stock);
        MinecraftForge.EVENT_BUS.addListener(this::tagsUpdated);
    }

    private void tagsUpdated(TagsUpdatedEvent event) {
        Goods.forgetTags();
        ItemQuery.forget();
    }
}
