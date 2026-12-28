package io.github.izakyl.folkways.assistant.guide;

import io.github.izakyl.folkways.core.shell.api.OptionalIntegrations;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/** The guidance packaged for the assistant: help topics, notes on facility parts and additions to the prompt. */
public final class Guides {

    public enum Kind {
        TOPIC, PART, PROMPT
    }

    private static final List<String> TOPICS = List.of("gameplay", "tools");
    private static final List<String> PARTS = List.of("parts/core", "parts/create", "parts/cbc", "parts/letitwalk",
        "parts/transport", "parts/warfare", "parts/storage", "parts/cookery");
    private static final List<String> PROMPTS = List.of("prompt");

    private Guides() {
    }

    private static final class Packaged {
        private static final Map<Kind, List<GuideChapter>> ENGLISH = load("en_us");
        private static final Map<Kind, List<GuideChapter>> CHINESE = load("zh_cn");
    }

    /** Offered chapters in the requested packaged language, without translation fallback. */
    public static List<GuideChapter> raw(Kind kind, String language) {
        return (chinese(language) ? Packaged.CHINESE : Packaged.ENGLISH).get(kind);
    }

    public static List<GuideChapter> chapters(Kind kind, String language) {
        return localized(raw(kind, "en_us"), chinese(language) ? raw(kind, language) : List.of());
    }

    public static Optional<GuideChapter> part(String id, String language) {
        return chinese(language) ? findPart(id, raw(Kind.PART, language))
            .or(() -> findPart(id, raw(Kind.PART, "en_us"))) : findPart(id, raw(Kind.PART, "en_us"));
    }

    private static boolean chinese(String language) {
        return language.toLowerCase(Locale.ROOT).startsWith("zh");
    }

    static Optional<GuideChapter> findPart(String id, List<GuideChapter> chapters) {
        String slug = "parts/" + id;
        Optional<GuideChapter> exact = chapters.stream().filter(chapter -> chapter.slug().equals(slug)).findFirst();
        if (exact.isPresent()) {
            return exact;
        }
        int slash = id.lastIndexOf('/');
        if (slash < 0) {
            return Optional.empty();
        }
        String suffix = id.substring(slash + 1);
        String prefix = "parts/" + id.substring(0, slash + 1);
        String wildcard;
        if (suffix.matches("[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")) {
            wildcard = prefix + "<uuid>";
        } else if (suffix.matches("[1-9][0-9]*")) {
            wildcard = prefix + "<n>";
        } else {
            return Optional.empty();
        }
        return chapters.stream().filter(chapter -> chapter.slug().equals(wildcard)).findFirst();
    }

    static List<GuideChapter> localized(List<GuideChapter> english, List<GuideChapter> translated) {
        Map<String, GuideChapter> chapters = new LinkedHashMap<>();
        english.forEach(chapter -> chapters.put(chapter.slug(), chapter));
        translated.stream().filter(chapter -> !chapter.body().isBlank())
            .forEach(chapter -> chapters.put(chapter.slug(), chapter));
        return List.copyOf(chapters.values());
    }

    static List<GuideChapter> split(String document, String markdown, Predicate<String> enabled) {
        List<GuideChapter> chapters = new ArrayList<>();
        String title = document;
        String slug = document;
        List<String> requires = List.of();
        String fence = null;
        StringBuilder body = new StringBuilder();
        boolean intro = true;
        for (String line : markdown.split("\\R")) {
            String stripped = line.stripLeading();
            if (stripped.startsWith("```") || stripped.startsWith("~~~")) {
                String marker = stripped.substring(0, 3);
                fence = fence == null ? marker : fence.equals(marker) ? null : fence;
            }
            if (fence == null && line.startsWith("## ")) {
                if (!intro || !body.toString().isBlank()) {
                    chapters.add(new GuideChapter(slug, title, body.toString().strip(), requires));
                }
                intro = false;
                title = line.substring(3).strip();
                slug = slug(title);
                requires = List.of();
                body.setLength(0);
            } else if (fence == null && line.startsWith("<!-- guide:") && line.endsWith(" -->")) {
                String[] fields = line.substring("<!-- guide:".length(), line.length() - " -->".length())
                    .strip().split("\\s+");
                slug = fields[0];
                for (int i = 1; i < fields.length; i++) {
                    if (fields[i].startsWith("requires=")) {
                        requires = Arrays.stream(fields[i].substring("requires=".length()).split(",")).toList();
                    }
                }
            } else if (intro && body.toString().isBlank() && line.startsWith("# ")) {
                title = line.substring(2).strip();
            } else {
                body.append(line).append('\n');
            }
        }
        if (!intro || !body.toString().isBlank()) {
            chapters.add(new GuideChapter(slug, title, body.toString().strip(), requires));
        }
        return chapters.stream().filter(chapter -> chapter.offered(enabled)).toList();
    }

    private static String slug(String title) {
        return title.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}\\s-]", "").replaceAll("\\s+", "-");
    }

    private static Map<Kind, List<GuideChapter>> load(String language) {
        return Map.of(Kind.TOPIC, load(language, TOPICS), Kind.PART, load(language, PARTS),
            Kind.PROMPT, load(language, PROMPTS));
    }

    private static List<GuideChapter> load(String language, List<String> documents) {
        Map<String, GuideChapter> chapters = new LinkedHashMap<>();
        for (String document : documents) {
            for (GuideChapter chapter : split(document, resource(language, document), OptionalIntegrations::modEnabled)) {
                if (chapters.putIfAbsent(chapter.slug(), chapter) != null) {
                    throw new IllegalStateException("Duplicate guide chapter: " + language + "/" + chapter.slug());
                }
            }
        }
        return List.copyOf(chapters.values());
    }

    private static String resource(String language, String document) {
        String path = "/assets/folkways_assistant/guide/" + language + "/" + document + ".md";
        try (var stream = Guides.class.getResourceAsStream(path)) {
            if (stream == null) {
                throw new IllegalStateException("Missing packaged guide " + path);
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot read packaged guide " + path, failure);
        }
    }
}
