package io.github.izakyl.folkways.core.extension.api;

import io.github.izakyl.folkways.core.resident.api.Participation;
import io.github.izakyl.folkways.core.resident.api.Participations;
import io.github.izakyl.folkways.core.resident.api.ResidentKinds;
import io.github.izakyl.folkways.core.resident.api.Stake;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.fml.event.IModBusEvent;

public final class Relating extends Event implements IModBusEvent {

    private boolean open = true;

    public Relating() {
    }

    public void close() {
        open = false;
    }

    private void writing() {
        if (!open) {
            throw new IllegalStateException("participation declared after Relating completed");
        }
    }

    public void participation(ResourceLocation resident, Stake content, Participation how) {
        writing();
        Participations.register(resident, content, how);
    }

    public void barehanded(ResourceLocation resident, ResourceLocation vocation) {
        writing();
        ResidentKinds.registerBarehanded(resident, vocation);
    }

    public void defaultParticipation(ResourceLocation resident, Stake content, Participation how) {
        writing();
        Participations.registerDefault(resident, content, how);
    }
}
