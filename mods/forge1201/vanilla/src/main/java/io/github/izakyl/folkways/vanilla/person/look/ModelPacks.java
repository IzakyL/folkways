package io.github.izakyl.folkways.vanilla.person.look;

import java.nio.file.Path;
import java.util.function.Function;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.event.AddPackFindersEvent;

public final class ModelPacks {
    private ModelPacks() {
    }

    public static void addResidentPack(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.CLIENT_RESOURCES) {
            return;
        }
        Path root = ClientResidentModels.packRoot();
        if (ClientResidentModels.prepare(root)) {
            add(event, "folkways/resident_models", "folkways.models.pack",
                info -> new PathPackResources(info, root, true), () -> { });
        }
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
