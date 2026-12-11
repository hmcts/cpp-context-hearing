package uk.gov.moj.cpp.hearing.event.listener.performance;

import static javax.interceptor.Interceptor.Priority.APPLICATION;

import uk.gov.justice.services.event.sourcing.subscription.manager.NewEventBufferManager;
import uk.gov.justice.services.messaging.JsonEnvelope;

import java.util.Optional;

import javax.annotation.Priority;
import javax.enterprise.inject.Alternative;
import javax.inject.Inject;

/**
 * PEG-3764 performance runs only, never merged: replaces the event store's {@link NewEventBufferManager} in this
 * deployment, so {@link AfterCommitFailureInjector} can fail a delivery just after an event's transaction has committed
 * and while the stream's next event is waiting in the buffer.
 *
 * In this version of the event store (without the stuck-streams fix) the lookup only runs after an event has been
 * processed and committed; a redelivered, already-processed event is ignored without a lookup.
 */
@Alternative
@Priority(APPLICATION + 100)
public class FailureInjectingEventBufferManager extends NewEventBufferManager {

    @Inject
    private AfterCommitFailureInjector afterCommitFailureInjector;

    @Override
    public Optional<JsonEnvelope> getNextFromEventBuffer(final JsonEnvelope incomingJsonEnvelope, final String componentName) {
        final Optional<JsonEnvelope> nextFromEventBuffer = super.getNextFromEventBuffer(incomingJsonEnvelope, componentName);
        nextFromEventBuffer.ifPresent(bufferedEvent -> afterCommitFailureInjector.failSometimes(bufferedEvent, componentName));
        return nextFromEventBuffer;
    }
}
