package io.github.izakyl.folkways.airline;

import io.github.izakyl.folkways.core.shell.create.dispatch.CreateSeats;
import io.github.izakyl.folkways.core.work.api.BlockSeats;
import net.fabricmc.api.ModInitializer;

public final class AirlineSeats implements ModInitializer {
    @Override
    public void onInitialize() {
        var seats = new CreateSeats();
        BlockSeats.install(() -> seats);
    }
}
