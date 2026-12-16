package io.github.izakyl.folkways.talk.client;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

final class TalkOutput {

    record Line(UUID speaker, String text) {
    }

    private TalkOutput() {
    }

    static Optional<List<Line>> parse(String output, UUID first, UUID second) {
        try {
            if (output.length() > 16384) {
                return Optional.empty();
            }
            var reader = new JsonReader(new StringReader(output));
            reader.setLenient(false);
            var root = new Gson().getAdapter(JsonElement.class).read(reader).getAsJsonObject();
            if (reader.peek() != JsonToken.END_DOCUMENT) {
                return Optional.empty();
            }
            if (root.size() != 1 || !root.has("lines") || !root.get("lines").isJsonArray()) {
                return Optional.empty();
            }
            var entries = root.getAsJsonArray("lines");
            if (first.equals(second) ? entries.size() != 1 : entries.size() < 2 || entries.size() > 4) {
                return Optional.empty();
            }
            List<Line> result = new ArrayList<>();
            UUID previous = null;
            for (var entry : entries) {
                var object = entry.getAsJsonObject();
                if (object.size() != 2 || !object.has("speaker") || !object.has("text")
                        || !object.get("speaker").isJsonPrimitive() || !object.get("text").isJsonPrimitive()
                        || !object.get("speaker").getAsJsonPrimitive().isString()
                        || !object.get("text").getAsJsonPrimitive().isString()) {
                    return Optional.empty();
                }
                UUID speaker = UUID.fromString(object.get("speaker").getAsString());
                if ((!speaker.equals(first) && !speaker.equals(second)) || speaker.equals(previous)) {
                    return Optional.empty();
                }
                String text = object.get("text").getAsString().replaceAll("(?i)§[0-9A-FK-ORX]", "")
                    .replaceAll("[\\p{Cc}\\p{Cf}]", "").strip();
                if (text.isEmpty()) {
                    return Optional.empty();
                }
                int limit = text.codePoints().anyMatch(TalkOutput::cjk) ? 30 : 80;
                if (text.codePointCount(0, text.length()) > limit) {
                    text = text.substring(0, text.offsetByCodePoints(0, limit));
                }
                result.add(new Line(speaker, text));
                previous = speaker;
            }
            return Optional.of(List.copyOf(result));
        } catch (IOException | RuntimeException invalid) {
            return Optional.empty();
        }
    }

    private static boolean cjk(int codepoint) {
        return Character.UnicodeScript.of(codepoint) == Character.UnicodeScript.HAN
            || Character.UnicodeScript.of(codepoint) == Character.UnicodeScript.HIRAGANA
            || Character.UnicodeScript.of(codepoint) == Character.UnicodeScript.KATAKANA
            || Character.UnicodeScript.of(codepoint) == Character.UnicodeScript.HANGUL;
    }
}
