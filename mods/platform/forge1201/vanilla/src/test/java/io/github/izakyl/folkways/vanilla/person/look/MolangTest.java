package io.github.izakyl.folkways.vanilla.person.look;

import java.util.List;
import org.junit.Test;
import software.bernie.geckolib.core.molang.MolangParser;

import static org.junit.Assert.assertEquals;

public class MolangTest {

    @Test
    public void geckoReadsTheSameComparisonTreeAsTheResidentModel() throws Exception {
        for (String expression : List.of(
                "0.8 + 20 <= 6 ? -0.9 : 0", "20 / 20 < 0.2 ? 0 : 1", "1 >= 1",
                "1 + 2 * 3 > 6", "1 || 0 && 0", "0 && 1 < 2", "1 && 2 == 2",
                "v.unset ?? 0.8 + 20 <= 6", "1 ? 0 : 1 ? 2 : 3", "1 ? 0 ? 2 : 3 : 4")) {
            String translated = Molang.portable(expression);
            assertEquals(expression, Molang.atRest(expression).orElseThrow(),
                MolangParser.parseExpression(translated).get(), 0.0);
        }
    }
}
