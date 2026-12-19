package io.github.izakyl.folkways.core.library;

import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.pack.PackMetadataSection;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.neoforged.neoforge.event.AddPackFindersEvent;

public final class LoosePack extends LooseFolder {
    private final PackLocationInfo info;

    private LoosePack(PackLocationInfo info) {
        this.info = info;
    }

    public static void addPackFinder(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.SERVER_DATA) {
            return;
        }
        prepareShelves();
        Pack pack = Pack.readMetaAndCreate(
            new PackLocationInfo(PACK_ID, Component.translatable("folkways.library.pack"),
                PackSource.BUILT_IN, Optional.empty()),
            new Pack.ResourcesSupplier() {
                @Override
                public PackResources openPrimary(PackLocationInfo info) {
                    return new LoosePack(info);
                }

                @Override
                public PackResources openFull(PackLocationInfo info, Pack.Metadata metadata) {
                    return new LoosePack(info);
                }
            },
            PackType.SERVER_DATA,
            new PackSelectionConfig(true, Pack.Position.TOP, false));
        if (pack != null) {
            event.addRepositorySource(consumer -> consumer.accept(pack));
        }
    }

    @Override
    public PackLocationInfo location() {
        return info;
    }

    @Override
    PackMetadataSection metadata(Component title, int version) {
        return new PackMetadataSection(title, version, Optional.empty());
    }
}
