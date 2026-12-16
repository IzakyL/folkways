package io.github.izakyl.folkways.core.effect;

import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

// What an effect reaches: everything a resident does, or only the work of one trade.
public record Scope(Optional<ResourceLocation> trade, Optional<ResourceLocation> activity) {

    public static final Scope ANY = new Scope(Optional.empty(), Optional.empty());

    public static Scope trade(ResourceLocation trade) {
        return new Scope(Optional.of(trade), Optional.empty());
    }

    public static Scope activity(ResourceLocation activity) {
        return new Scope(Optional.empty(), Optional.of(activity));
    }

    public boolean covers(Optional<ResourceLocation> trade, Optional<ResourceLocation> activity) {
        return (this.trade.isEmpty() || this.trade.equals(trade))
            && (this.activity.isEmpty() || this.activity.equals(activity));
    }

    // Whether an effect under this scope bears on a question asked about this trade, or about none.
    public boolean covers(Optional<ResourceLocation> asked) {
        return covers(asked, Optional.empty());
    }
}
