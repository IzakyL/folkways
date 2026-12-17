package io.github.izakyl.folkways.talk.client;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.UUID;
import org.junit.Test;

public class TalkOutputTest {

    @Test
    public void onlyAlternatingParticipantsCanSpeak() {
        UUID first = new UUID(1, 2);
        UUID second = new UUID(3, 4);
        String answer = """
            {"lines":[{"speaker":"%s","text":"Good morning"},{"speaker":"%s","text":"你好"}]}
            """.formatted(first, second);
        assertEquals(2, TalkOutput.parse(answer, first, second).orElseThrow().size());
        assertTrue(TalkOutput.parse(answer.replace(second.toString(), first.toString()), first, second).isEmpty());
        assertTrue(TalkOutput.parse(answer, first, new UUID(5, 6)).isEmpty());
        assertTrue(TalkOutput.parse(answer + " {}", first, second).isEmpty());
    }

    @Test
    public void generationRequiresMembershipAndFreeCapacity() {
        var budget = new TalkBudget();
        assertFalse(budget.allows(true, false, 1));
        assertFalse(budget.allows(false, true, 1));
        budget.start();
        assertFalse(budget.allows(true, true, 1));
        budget.finish();
        assertTrue(budget.allows(true, true, 1));
    }
}
