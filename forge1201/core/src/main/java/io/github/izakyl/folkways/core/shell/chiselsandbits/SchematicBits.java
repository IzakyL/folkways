package io.github.izakyl.folkways.core.shell.chiselsandbits;

import java.util.Map;
import mod.chiselsandbits.api.blockinformation.IBlockInformation;

/** Implemented on detached schematic entities by the integration's loading bridge. */
public interface SchematicBits {
    boolean folkways$valid(); mod.chiselsandbits.api.block.storage.IStateEntryStorage folkways$storage();

    Map<IBlockInformation, Integer> folkways$counts();
}
