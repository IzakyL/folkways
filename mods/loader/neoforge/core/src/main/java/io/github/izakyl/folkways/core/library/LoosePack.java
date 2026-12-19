package io.github.izakyl.folkways.core.library;

import net.minecraft.server.packs.PackType;
import net.neoforged.neoforge.event.AddPackFindersEvent;

public final class LoosePack {
    private LoosePack() {
    }

    public static void addPackFinder(AddPackFindersEvent event) {
        if (event.getPackType() == PackType.SERVER_DATA) {
            event.addRepositorySource(LooseFolder::collect);
        }
    }
}
