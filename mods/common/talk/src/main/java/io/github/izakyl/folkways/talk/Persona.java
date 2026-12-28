package io.github.izakyl.folkways.talk;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.text.Normalizer;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

public record Persona(Match match, int priority, String description) {

    public static final int MAX_DESCRIPTION = 500;

    public record Match(Optional<ResourceLocation> look, Optional<String> name) {

        private static final Codec<Match> CODEC = TalkPlatform.validate(
            RecordCodecBuilder.<Match>create(instance -> instance.group(
                ResourceLocation.CODEC.optionalFieldOf("look").forGetter(Match::look),
                Codec.STRING.optionalFieldOf("name").forGetter(Match::name)
            ).apply(instance, Match::new)), Match::validate);

        private static DataResult<Match> validate(Match match) {
            return match.specificity() == 0
                ? DataResult.error(() -> "Persona requires a look or name") : DataResult.success(match);
        }

        public Match {
            name = name.map(Persona::normalize).filter(text -> !text.isEmpty());
        }

        int specificity() {
            return (look.isPresent() ? 1 : 0) + (name.isPresent() ? 1 : 0);
        }
    }

    public static final Codec<Persona> CODEC = RecordCodecBuilder.create(instance -> instance.group(
        Match.CODEC.fieldOf("match").forGetter(Persona::match),
        Codec.INT.optionalFieldOf("priority", 0).forGetter(Persona::priority),
        TalkPlatform.validate(Codec.STRING.xmap(String::strip, String::strip), Persona::validate)
            .fieldOf("description").forGetter(Persona::description)
    ).apply(instance, Persona::new));

    private static DataResult<String> validate(String text) {
        return text.isEmpty() || text.length() > MAX_DESCRIPTION
            ? DataResult.error(() -> "Persona description must contain 1 to " + MAX_DESCRIPTION + " characters")
            : DataResult.success(text);
    }

    static String normalize(String text) {
        return Normalizer.normalize(text.strip(), Normalizer.Form.NFC);
    }
}
