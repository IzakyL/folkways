package io.github.izakyl.folkways.vanilla.person.name;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import java.util.function.Function;

final class NameCodec {
    private NameCodec() {
    }

    static Codec<String> bounded(int limit) {
        Function<String, DataResult<String>> validate = name -> name.isEmpty() || name.length() > limit
            ? DataResult.error(() -> "Expected between 1 and " + limit + " characters")
            : DataResult.success(name);
        return Codec.STRING.flatXmap(validate, validate);
    }
}
