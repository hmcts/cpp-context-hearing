package uk.gov.moj.cpp.hearing.event.listener.performance;

import java.util.concurrent.ThreadLocalRandom;

/**
 * PEG-3764 performance runs only, never merged: a random draw, separate so the failure injection can be tested.
 */
public class RandomDraw {

    public boolean oneIn(final int chances) {
        final ThreadLocalRandom random = ThreadLocalRandom.current();
        return random.nextInt(chances) == 0;
    }
}
