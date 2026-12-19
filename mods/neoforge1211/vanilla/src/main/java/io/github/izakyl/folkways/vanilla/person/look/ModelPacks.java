package io.github.izakyl.folkways.vanilla.person.look;

import java.nio.file.Path;
import java.util.Optional;
import java.util.function.Function;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.neoforged.neoforge.event.AddPackFindersEvent;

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
                info -> new PathPackResources(info, root), () -> { });
        }
    }

    static void add(AddPackFindersEvent event, String id, String title,
                    Function<PackLocationInfo, PackResources> open, Runnable refresh) {
        Pack pack = Pack.readMetaAndCreate(
            new PackLocationInfo(id, Component.translatable(title), PackSource.BUILT_IN, Optional.empty()),
            new Pack.ResourcesSupplier() {
                @Override
                public PackResources openPrimary(PackLocationInfo info) {
                    return open.apply(info);
                }

                @Override
                public PackResources openFull(PackLocationInfo info, Pack.Metadata metadata) {
                    refresh.run();
                    return open.apply(info);
                }
            },
            PackType.CLIENT_RESOURCES,
            new PackSelectionConfig(true, Pack.Position.TOP, false));
        if (pack != null) {
            event.addRepositorySource(consumer -> consumer.accept(pack));
        }
    }
}
