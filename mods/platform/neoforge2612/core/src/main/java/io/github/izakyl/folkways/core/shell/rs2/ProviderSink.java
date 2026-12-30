package io.github.izakyl.folkways.core.shell.rs2;

import com.refinedmods.refinedstorage.api.autocrafting.Pattern;
import com.refinedmods.refinedstorage.api.autocrafting.task.ExternalPatternSinkDetails;
import com.refinedmods.refinedstorage.api.autocrafting.task.ExternalPatternSinkId;
import com.refinedmods.refinedstorage.api.autocrafting.task.TaskListener;
import com.refinedmods.refinedstorage.api.core.Action;
import com.refinedmods.refinedstorage.api.network.autocrafting.PatternProvider;
import com.refinedmods.refinedstorage.api.network.impl.node.AbstractNetworkNode;
import com.refinedmods.refinedstorage.api.resource.ResourceAmount;
import com.refinedmods.refinedstorage.common.autocrafting.autocrafter.AutocrafterExternalPatternSinkDetails;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.Collection;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;

abstract class ProviderSink extends AbstractNetworkNode implements PatternProvider, TaskListener {
    // A network can pick a different terminal as its anchor after a restart.
    // Native tasks must keep addressing the same sink through that change.
    private ExternalPatternSinkId sink = ExternalPatternSinkId.create();

    abstract WorldPos device();

    abstract Result accept(Pattern pattern, Collection<ResourceAmount> inputs, Action action);

    @Override
    public final Result insertAll(Pattern pattern, Collection<ResourceAmount> inputs, Action action) {
        return accept(pattern, inputs, action);
    }

    @Override
    public final ExternalPatternSinkId getId() {
        return sink;
    }

    @Override
    public final ExternalPatternSinkDetails getDetails() {
        var book = BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("folkways_core", "colony_book"));
        return new AutocrafterExternalPatternSinkDetails(device().toString(), book.getDefaultInstance());
    }

    final void saveSink(CompoundTag data) {
        data.store("sink", UUIDUtil.CODEC, sink.id());
    }

    final void loadSink(CompoundTag data) {
        sink = new ExternalPatternSinkId(data.read("sink", UUIDUtil.CODEC).orElseThrow());
    }
}
