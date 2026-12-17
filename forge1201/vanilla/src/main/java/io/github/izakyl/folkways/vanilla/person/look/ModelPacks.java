package io.github.izakyl.folkways.vanilla.person.look;

import java.util.function.Function;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.event.AddPackFindersEvent;

final class ModelPacks {
    private ModelPacks() {
    }

    static void add(AddPackFindersEvent event, String id, String title,
                    Function<String, PackResources> open, Runnable refresh) {
        Pack pack = Pack.readMetaAndCreate(id, Component.translatable(title), true, name -> {
            refresh.run();
            return open.apply(name);
        }, PackType.CLIENT_RESOURCES, Pack.Position.TOP, PackSource.BUILT_IN);
        if (pack != null) {
            event.addRepositorySource(consumer -> consumer.accept(pack));
        }
    }
}
