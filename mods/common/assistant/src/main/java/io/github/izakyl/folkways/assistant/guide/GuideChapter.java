package io.github.izakyl.folkways.assistant.guide;

import java.util.List;
import java.util.function.Predicate;

public record GuideChapter(String slug, String title, String body, List<String> requires) {

    public GuideChapter {
        requires = List.copyOf(requires);
    }

    public boolean offered(Predicate<String> enabled) {
        return requires.isEmpty() || requires.stream().anyMatch(enabled);
    }
}
