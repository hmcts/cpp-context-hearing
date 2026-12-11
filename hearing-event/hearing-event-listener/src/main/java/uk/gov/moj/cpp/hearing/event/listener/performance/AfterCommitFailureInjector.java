package uk.gov.moj.cpp.hearing.event.listener.performance;

import static java.lang.String.format;
import static uk.gov.justice.services.core.annotation.Component.EVENT_LISTENER;

import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.justice.services.messaging.Metadata;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import javax.enterprise.context.ApplicationScoped;
import javax.inject.Inject;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * PEG-3764 performance runs only, never merged: recreates the PEG-3274 failure on purpose.
 *
 * Called when the event buffer lookup that follows a committed event finds the stream's next event already waiting in
 * the buffer. For one in {@value #ONE_IN} of those lookups in the event listener, it fails the JMS delivery at that
 * point, after the earlier event's transaction has committed, so Artemis redelivers an event that has already been
 * processed. Without the stuck-streams fix that redelivery is ignored and the stream stays stuck; with the fix it drains
 * the buffer. Each buffered event is failed at most once, so the redelivery itself is never failed, and at most
 * {@value #MAXIMUM_INJECTIONS} failures are injected per WildFly instance.
 */
@ApplicationScoped
public class AfterCommitFailureInjector {

    static final int ONE_IN = 10;
    static final int MAXIMUM_INJECTIONS = 100;

    private static final Logger LOGGER = LoggerFactory.getLogger(AfterCommitFailureInjector.class);
    private static final String UNKNOWN = "unknown";

    private final Set<String> bufferedEventsFailed = ConcurrentHashMap.newKeySet();
    private final AtomicInteger injectionCount = new AtomicInteger();
    private final AtomicInteger lookupsFindingBufferedEvent = new AtomicInteger();

    @Inject
    private RandomDraw randomDraw;

    public void failSometimes(final JsonEnvelope bufferedEvent, final String componentName) {
        final String bufferedEventKey = keyOf(bufferedEvent);
        final int lookups = lookupsFindingBufferedEvent.incrementAndGet();
        final boolean inject = EVENT_LISTENER.equals(componentName)
                && !bufferedEventsFailed.contains(bufferedEventKey)
                && randomDraw.oneIn(ONE_IN)
                && injectionCount.get() < MAXIMUM_INJECTIONS
                && bufferedEventsFailed.add(bufferedEventKey);

        if (inject) {
            final String message = format(
                    "PEG-3764 injected failure after commit: stream '%s' next position '%s' waiting in the buffer, component '%s' (injection %s of at most %s; %s lookups found a buffered event so far)",
                    streamIdOf(bufferedEvent),
                    positionOf(bufferedEvent),
                    componentName,
                    injectionCount.incrementAndGet(),
                    MAXIMUM_INJECTIONS,
                    lookups);
            LOGGER.warn(message);
            throw new InjectedFailureAfterCommitException(message);
        }
    }

    private String keyOf(final JsonEnvelope bufferedEvent) {
        return streamIdOf(bufferedEvent) + " " + positionOf(bufferedEvent);
    }

    private String streamIdOf(final JsonEnvelope bufferedEvent) {
        final Metadata metadata = bufferedEvent.metadata();
        return metadata.streamId()
                .map(String::valueOf)
                .orElse(UNKNOWN);
    }

    private String positionOf(final JsonEnvelope bufferedEvent) {
        final Metadata metadata = bufferedEvent.metadata();
        return metadata.position()
                .map(String::valueOf)
                .orElse(UNKNOWN);
    }
}
