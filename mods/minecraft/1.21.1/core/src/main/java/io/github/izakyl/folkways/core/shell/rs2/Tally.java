package io.github.izakyl.folkways.core.shell.rs2;

import com.refinedmods.refinedstorage.api.network.autocrafting.PatternProvider;
import io.github.izakyl.folkways.core.shell.crafting.NetworkDepot;

/** Bind the shared reservation and depot logic to this version's native crafting provider. */
final class Tally extends ProviderTally<PatternProvider> {
    interface Workshop extends NetworkDepot<Rs2Devices.NetworkKey, Executor, PatternProvider> {
    }
}
