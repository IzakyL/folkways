package io.github.izakyl.folkways.assistant.tool.internal;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.izakyl.folkways.assistant.guide.GuideChapter;
import io.github.izakyl.folkways.assistant.guide.Guides;
import java.util.List;
import java.util.stream.Stream;

public final class Guide {

    private Guide() {
    }

    static String help(String name, String language) {
        List<GuideChapter> chapters = Guides.chapters(Guides.Kind.TOPIC, language);
        if (name.equals("guide")) {
            return chapters.stream().map(chapter -> "guide:" + chapter.slug() + " — " + chapter.title())
                    .reduce((before, after) -> before + "\n" + after).orElse("");
        }
        String slug = name.substring("guide:".length());
        return chapters.stream().filter(chapter -> chapter.slug().equals(slug))
                .map(chapter -> "## " + chapter.title() + "\n\n" + chapter.body()).findFirst()
                .orElse("Unknown guide chapter: " + slug + "; use help(\"guide\")");
    }

    static String partHelp(String part, String language) {
        GuideChapter chapter = part(part, language);
        return chapter == null ? "Unknown part: " + part : "## " + chapter.title() + "\n\n" + chapter.body();
    }

    static JsonObject parts(Stream<JsonObject> controls, String language) {
        JsonObject summaries = new JsonObject();
        controls.map(control -> control.get("part").getAsString()).distinct().forEach(id -> {
            GuideChapter chapter = part(id, language);
            summaries.addProperty(id, chapter == null ? "No packaged part guide." : chapter.body().lines().findFirst()
                    .orElseThrow());
        });
        return summaries;
    }

    static Stream<JsonObject> rows(JsonArray array) {
        return array.asList().stream().map(element -> element.getAsJsonObject());
    }

    private static GuideChapter part(String id, String language) {
        return Guides.part(id, language).orElse(null);
    }
}
