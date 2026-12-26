package io.github.izakyl.folkways.core.shell.rs2;

import com.refinedmods.refinedstorage.api.autocrafting.ICraftingManager;
import io.github.izakyl.folkways.core.shell.crafting.NetworkDepot;

/** Bind the shared reservation and depot logic to this version's native crafting provider. */
final class Tally extends ProviderTally<ICraftingManager> {
    interface Workshop extends NetworkDepot<Rs2Devices.NetworkKey, Executor, ICraftingManager> {
    }
}
