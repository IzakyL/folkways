package io.github.izakyl.folkways.core.library;

import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.pack.PackMetadataSection;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;

final class FolderPack extends LooseFolder {
    private final String packId;

    private FolderPack(String packId) {
        this.packId = packId;
    }

    static Pack create() {
        return Pack.readMetaAndCreate(PACK_ID, Component.translatable("folkways.library.pack"), true,
            FolderPack::new, PackType.SERVER_DATA, Pack.Position.TOP, PackSource.DEFAULT);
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
