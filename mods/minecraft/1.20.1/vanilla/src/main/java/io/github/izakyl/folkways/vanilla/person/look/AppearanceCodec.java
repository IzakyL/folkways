package io.github.izakyl.folkways.vanilla.person.look;

import com.mojang.serialization.MapCodec;
import io.github.izakyl.folkways.vanilla.person.look.ResidentLook.Appearance;
import io.github.izakyl.folkways.vanilla.person.look.ResidentLook.Variant;

final class AppearanceCodec {
    private AppearanceCodec() {
    }

    static MapCodec<Appearance> create() {
        return Variant.CODEC.dispatchMap("type", Appearance::variant, variant -> variant.codec().codec());
    }
}
