package io.github.izakyl.folkways.assistant.guide;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Set;
import org.junit.Test;

public final class GuidesTest {

    @Test
    public void splitsChaptersAndKeepsIntroductionAndFencedHeadings() {
        var chapters = Guides.split("gameplay", """
            # Guide

            Introduction.
            ## One
            first
            ### Detail
            kept
            ```md
            ## Code
            ```
            ## Translation
            <!-- guide:two -->
            second
            """, ignored -> true);
        assertEquals(List.of("gameplay", "one", "two"), chapters.stream().map(GuideChapter::slug).toList());
        assertEquals("Guide", chapters.get(0).title());
        assertEquals("Introduction.", chapters.get(0).body());
        assertTrue(chapters.get(1).body().contains("## Code"));
        assertTrue(chapters.get(1).body().contains("### Detail"));
        var translated = Guides.split("gameplay", "## 第一\n<!-- guide:one -->\n中文\n## Two\n", ignored -> true);
        var fallback = Guides.localized(chapters, translated);
        assertEquals("第一", fallback.get(1).title());
        assertEquals("second", fallback.get(fallback.size() - 1).body());
        assertEquals(chapters, Guides.localized(chapters, List.of()));
    }

    @Test
    public void requiresAnyEnabledMod() {
        String markdown = """
            ## Always
            always
            ## Optional
            <!-- guide:optional requires=create,other -->
            optional
            ## Disabled
            <!-- guide:disabled requires=missing -->
            disabled
            """;
        var offered = Guides.split("test", markdown, Set.of("other")::contains);
        assertEquals(List.of("always", "optional"), offered.stream().map(GuideChapter::slug).toList());
        assertEquals(List.of("create", "other"), offered.get(offered.size() - 1).requires());
        assertEquals(1, Guides.split("test", markdown, ignored -> false).size());
        assertEquals(2, Guides.split("test", markdown, Set.of("create")::contains).size());
    }

    @Test
    public void resolvesConcreteAndWildcardPartIds() {
        var parts = Guides.split("parts", """
            ## Integer
            <!-- guide:parts/limb/<n> -->
            generic limb
            ## Exact
            <!-- guide:parts/limb/1 -->
            first limb
            ## Entity
            <!-- guide:parts/cargo/<uuid> -->
            cargo
            """, ignored -> true);
        assertEquals("first limb", Guides.findPart("limb/1", parts).orElseThrow().body());
        assertEquals("generic limb", Guides.findPart("limb/12", parts).orElseThrow().body());
        assertEquals("cargo", Guides.findPart("cargo/12345678-1234-1234-1234-123456789abc", parts)
            .orElseThrow().body());
        assertFalse(Guides.findPart("limb/0", parts).isPresent());
        assertFalse(Guides.findPart("cargo/not-a-uuid", parts).isPresent());
    }
}
