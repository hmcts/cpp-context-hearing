package uk.gov.moj.cpp.hearing.event.listener.performance;

import java.util.concurrent.ThreadLocalRandom;

/**
 * PEG-3764 performance runs only, never merged: a random pause of 5 to 25 milliseconds.
 */
public class ListenerDelay {

    static final long MINIMUM_DELAY_MILLISECONDS = 5;
    static final long MAXIMUM_DELAY_MILLISECONDS = 25;

    public void pause() {
        try {
            Thread.sleep(nextDelayMilliseconds());
        } catch (final InterruptedException interruptedException) {
            Thread.currentThread().interrupt();
        }
    }

    long nextDelayMilliseconds() {
        final ThreadLocalRandom random = ThreadLocalRandom.current();
        return random.nextLong(MINIMUM_DELAY_MILLISECONDS, MAXIMUM_DELAY_MILLISECONDS + 1);
    }
}
