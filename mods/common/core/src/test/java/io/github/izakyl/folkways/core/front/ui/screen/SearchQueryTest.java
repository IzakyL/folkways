package io.github.izakyl.folkways.core.front.ui.screen;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

public class SearchQueryTest {
    private static final RosterQuery.Entry ANN = new RosterQuery.Entry("Ann Brook", "Harvesting wheat",
        List.of(new RosterQuery.Trade(List.of("farming"), "农业", 2), new RosterQuery.Trade(List.of("mining"), "采矿", -1)),
        List.of("Village", "East side", "Village / East side"));

    private static boolean roster(String query) {
        return RosterQuery.parse(query).test(ANN);
    }

    @Test
    public void onlyCapitalOperatorsJoinTermsAndAndBindsFirst() {
        assertTrue(roster("ann farming"));
        assertFalse(roster("mining"));
        assertTrue(roster("ann OR bob AND mining"));
        assertFalse(roster("(ann OR bob) mining"));
        assertTrue(roster("NOT (bob OR -name:ann)"));
        assertFalse(roster("ann or bob"));
        assertFalse(roster("ann and farming"));
        assertFalse(roster("not bob"));
        assertFalse(roster("\"OR\""));
        assertTrue(roster("（name：“Ann Brook” OR bob） -doing:stone"));
    }

    @Test
    public void unfinishedTermsKeepTheCompletedPart() {
        assertTrue(roster("  "));
        assertTrue(roster("(ann OR"));
        assertFalse(roster("bob OR"));
        assertTrue(roster("name:\"ann bro"));
        assertFalse(roster("bob NOT ("));
    }

    @Test
    public void unknownFieldsAndRemovedSyntaxAreLiteral() {
        RosterQuery.Entry other = new RosterQuery.Entry("A:1 | !a*? x!=y", "", List.of(), List.of());
        assertTrue(RosterQuery.parse("a:1 | !a*? x!=y no:group").test(other));
        assertFalse(roster("name=ann"));
        assertFalse(roster("name!=bob"));
        assertFalse(roster("!bob"));
        assertFalse(roster("ann | brook"));
        assertFalse(roster("name:a*n?"));
    }

    @Test
    public void numericFiltersOnlyIncludeAllowedTrades() {
        assertTrue(roster("农业 farming:2 farming:>=2 farming:<=2 farming:>1 farming:<3 farming:1..2"));
        assertFalse(roster("farming:1 OR farming:>2 OR farming:<2 OR farming:3..4"));
        assertTrue(roster("farming:on mining:off -farming:1"));
        assertFalse(roster("mining:<=2 OR mining:on OR farming:off"));
        assertFalse(roster("farming:1.."));
    }

    @Test
    public void groupsMatchNamesAndPaths() {
        assertTrue(roster("group:village group:\"village / east\" -no:group"));
        assertFalse(roster("group:wheat"));
        assertFalse(roster("no:group"));
    }

    @Test
    public void facilitiesExposeProblemsAndGroupMembership() {
        var bed = new FacilityQuery.Entry("North", "Bed", List.of("House"), "", false);
        var farm = new FacilityQuery.Entry("South", "Farm", List.of(), "Missing seeds", true);
        assertTrue(FacilityQuery.parse("is:problem no:group").test(farm));
        assertFalse(FacilityQuery.parse("is:problem OR no:group").test(bed));
        assertTrue(FacilityQuery.parse("name:north type:bed -is:problem").test(bed));
    }

    @Test
    public void fieldsAreTheSameInEveryLanguage() {
        assertFalse(roster("姓名:ann"));
        assertFalse(roster("农业:2"));
        assertTrue(roster("农业"));
    }
}
