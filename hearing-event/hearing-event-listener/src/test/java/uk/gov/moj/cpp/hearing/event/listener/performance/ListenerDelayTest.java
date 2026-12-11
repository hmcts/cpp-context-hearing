package uk.gov.moj.cpp.hearing.event.listener.performance;

import static java.lang.System.nanoTime;
import static java.util.concurrent.TimeUnit.NANOSECONDS;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static uk.gov.moj.cpp.hearing.event.listener.performance.ListenerDelay.MAXIMUM_DELAY_MILLISECONDS;
import static uk.gov.moj.cpp.hearing.event.listener.performance.ListenerDelay.MINIMUM_DELAY_MILLISECONDS;

import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

public class ListenerDelayTest {

    private final ListenerDelay listenerDelay = new ListenerDelay();

    @Test
    public void shouldChooseDelaysBetweenTheMinimumAndMaximumInclusive() {
        final Set<Long> delaysSeen = new HashSet<>();

        for (int draw = 0; draw < 10_000; draw++) {
            final long delay = listenerDelay.nextDelayMilliseconds();
            assertThat(delay, is(greaterThanOrEqualTo(MINIMUM_DELAY_MILLISECONDS)));
            assertThat(delay, is(lessThanOrEqualTo(MAXIMUM_DELAY_MILLISECONDS)));
            delaysSeen.add(delay);
        }

        assertThat(delaysSeen.contains(MINIMUM_DELAY_MILLISECONDS), is(true));
        assertThat(delaysSeen.contains(MAXIMUM_DELAY_MILLISECONDS), is(true));
    }

    @Test
    public void shouldPauseForAtLeastTheMinimumDelay() {
        final long startNanoseconds = nanoTime();

        listenerDelay.pause();

        final long elapsedMilliseconds = NANOSECONDS.toMillis(nanoTime() - startNanoseconds);
        assertThat(elapsedMilliseconds, is(greaterThanOrEqualTo(MINIMUM_DELAY_MILLISECONDS)));
    }

    @Test
    public void shouldKeepTheInterruptedFlagWhenInterruptedWhilePausing() {
        Thread.currentThread().interrupt();

        listenerDelay.pause();

        assertThat(Thread.interrupted(), is(true));
    }
}
