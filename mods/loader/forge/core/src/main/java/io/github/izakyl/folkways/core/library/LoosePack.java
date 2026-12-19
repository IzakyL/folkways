package io.github.izakyl.folkways.core.library;

import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.pack.PackMetadataSection;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.event.AddPackFindersEvent;

public final class LoosePack extends LooseFolder {
    private final String packId;

    private LoosePack(String packId) {
        this.packId = packId;
    }

    public static void addPackFinder(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.SERVER_DATA) {
            return;
        }
        prepareShelves();
        Pack pack = Pack.readMetaAndCreate(PACK_ID, Component.translatable("folkways.library.pack"), true,
            LoosePack::new, PackType.SERVER_DATA, Pack.Position.TOP, PackSource.DEFAULT);
        if (pack != null) {
            event.addRepositorySource(consumer -> consumer.accept(pack));
        }
    }

    @Override
    public String packId() {
        return packId;
    }

    @Override
    PackMetadataSection metadata(Component title, int version) {
        return new PackMetadataSection(title, version);
    }
}
