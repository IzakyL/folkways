package io.github.izakyl.folkways.core.shell.mekanism;

import mekanism.common.content.qio.QIODriveData;
import mekanism.common.content.qio.QIOFrequency;
import mekanism.common.lib.inventory.HashedItem;
import net.minecraft.server.level.ServerLevel;

final class QioDrives {
    private QioDrives() {
    }

    static boolean local(QIODriveData drive, ServerLevel level) {
        return drive.getKey().holder().getLevel() == level;
    }

    static long stored(QIOFrequency frequency, HashedItem item) {
        return frequency.getStoredByHash(item);
    }
}
