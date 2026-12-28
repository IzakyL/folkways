package io.github.izakyl.folkways.core.item.api;

import static io.github.izakyl.folkways.core.item.api.OptionQuery.Syntax.AE2;
import static io.github.izakyl.folkways.core.item.api.OptionQuery.Syntax.EMI;
import static io.github.izakyl.folkways.core.item.api.OptionQuery.Syntax.JEI;
import static io.github.izakyl.folkways.core.item.api.OptionQuery.Syntax.REI;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Locale;
import org.junit.Test;

public class OptionQueryTest {
    private static boolean finds(OptionQuery.Syntax syntax, String typed) {
        return OptionQuery.parse(typed, syntax).matches("foundry:iron_plate", "foundry", "Metal Works",
            List.of("c:plates/iron"), "Iron Sheet", (name, word) -> name.toLowerCase(Locale.ROOT).contains(word),
            () -> List.of("Hammered"), () -> List.of("Building Blocks"));
    }

    @Test
    public void jeiSearchesSubstringsAndLeavesDisabledPrefixesAndWildcardsLiteral() {
        assertTrue(finds(JEI, "\"@Metal Works\" #plate &iron_ %build $hammer"));
        assertTrue(finds(JEI, "@found hammered -gold | tin"));
        assertFalse(finds(JEI, "iron -#plate | tin"));
        assertFalse(finds(JEI, "^iron"));
        assertFalse(finds(JEI, "*iron*"));
        assertFalse(finds(JEI, "ir?n"));
        assertFalse(finds(JEI, "foundry:iron_plate"));
    }

    @Test
    public void emiRecognizesPrefixesOutsideQuotesAndPatterns() {
        assertTrue(finds(EMI, "@\"metal works\" & hammered"));
        assertFalse(finds(EMI, "\"@metal works\""));
        assertFalse(finds(EMI, "iron & gold"));
        assertTrue(finds(EMI, "/iron (sheet|rod)/ #/plates\\/iron$/ @/^found/"));
        assertFalse(finds(EMI, "iron -$/HAM+/"));
        assertFalse(finds(EMI, "/[/"));
    }

    @Test
    public void reiReversesTagAndTooltipAndSearchesIdentifierPaths() {
        assertTrue(finds(REI, "$plate #hammer *iron_"));
        assertTrue(finds(REI, "iron_ hammered"));
        assertFalse(finds(REI, "*foundry:"));
        assertFalse(finds(REI, "@-found"));
        assertFalse(finds(REI, "-@found"));
        assertTrue(finds(REI, "r/Iron Sh.*/"));
        assertFalse(finds(REI, "r/iron/"));
        assertFalse(finds(REI, "r/[/"));
    }

    @Test
    public void ae2TakesQuotesAndMinusSignsLiterally() {
        assertTrue(finds(AE2, "tin | *dry:iron #plates @works $hammer"));
        assertFalse(finds(AE2, "hammered"));
        assertFalse(finds(AE2, "\"Iron Sheet\""));
        assertFalse(finds(AE2, "-gold"));
    }

    @Test
    public void onlyNamesUseTheAdditionalMatcher() {
        for (OptionQuery.Syntax syntax : OptionQuery.Syntax.values()) {
            assertTrue(OptionQuery.parse("tie", syntax).matches("mod:iron", "mod", "Mod", List.of(),
                "铁", (name, word) -> name.equals("铁") && word.equals("tie"), List::of, List::of));
            assertFalse(OptionQuery.parse("@tie", syntax).matches("mod:iron", "mod", "铁", List.of(),
                "铁", (name, word) -> true, List::of, List::of));
        }
    }
}
