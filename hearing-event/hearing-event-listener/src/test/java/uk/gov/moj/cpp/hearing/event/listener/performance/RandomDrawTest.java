package uk.gov.moj.cpp.hearing.event.listener.performance;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

import org.junit.jupiter.api.Test;

public class RandomDrawTest {

    private final RandomDraw randomDraw = new RandomDraw();

    @Test
    public void shouldAlwaysSucceedWithOneChance() {
        assertThat(randomDraw.oneIn(1), is(true));
    }

    @Test
    public void shouldSometimesSucceedAndSometimesFailWithTenChances() {
        boolean succeeded = false;
        boolean failed = false;

        for (int draw = 0; draw < 10_000; draw++) {
            final boolean result = randomDraw.oneIn(10);
            succeeded = succeeded || result;
            failed = failed || !result;
        }

        assertThat(succeeded, is(true));
        assertThat(failed, is(true));
    }
}
