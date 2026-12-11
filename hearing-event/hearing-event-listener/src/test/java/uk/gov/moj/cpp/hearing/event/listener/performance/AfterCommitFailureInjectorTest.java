package uk.gov.moj.cpp.hearing.event.listener.performance;

import static java.util.Optional.empty;
import static java.util.Optional.of;
import static java.util.UUID.randomUUID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static uk.gov.justice.services.core.annotation.Component.EVENT_LISTENER;
import static uk.gov.justice.services.core.annotation.Component.EVENT_PROCESSOR;
import static uk.gov.moj.cpp.hearing.event.listener.performance.AfterCommitFailureInjector.MAXIMUM_INJECTIONS;
import static uk.gov.moj.cpp.hearing.event.listener.performance.AfterCommitFailureInjector.ONE_IN;

import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.justice.services.messaging.Metadata;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
public class AfterCommitFailureInjectorTest {

    @Mock
    private RandomDraw randomDraw;

    @InjectMocks
    private AfterCommitFailureInjector afterCommitFailureInjector;

    @Test
    public void shouldFailTheDeliveryWhenTheDrawSaysSoInTheEventListener() {
        final UUID streamId = randomUUID();
        final JsonEnvelope bufferedEvent = bufferedEvent(streamId, 7L);
        when(randomDraw.oneIn(ONE_IN)).thenReturn(true);

        final InjectedFailureAfterCommitException exception = assertThrows(InjectedFailureAfterCommitException.class,
                () -> afterCommitFailureInjector.failSometimes(bufferedEvent, EVENT_LISTENER));

        assertThat(exception.getMessage(), containsString("stream '" + streamId + "' next position '7'"));
        assertThat(exception.getMessage(), containsString("injection 1 of at most " + MAXIMUM_INJECTIONS));
    }

    @Test
    public void shouldNotFailTheDeliveryWhenTheDrawSaysNo() {
        final JsonEnvelope bufferedEvent = bufferedEvent(randomUUID(), 7L);
        when(randomDraw.oneIn(ONE_IN)).thenReturn(false);

        assertDoesNotThrow(() -> afterCommitFailureInjector.failSometimes(bufferedEvent, EVENT_LISTENER));
    }

    @Test
    public void shouldNeverFailOtherComponents() {
        final JsonEnvelope bufferedEvent = bufferedEvent(randomUUID(), 7L);
        lenient().when(randomDraw.oneIn(ONE_IN)).thenReturn(true);

        assertDoesNotThrow(() -> afterCommitFailureInjector.failSometimes(bufferedEvent, EVENT_PROCESSOR));
    }

    @Test
    public void shouldFailEachBufferedEventOnlyOnceSoTheRedeliveryIsNotFailed() {
        final JsonEnvelope bufferedEvent = bufferedEvent(randomUUID(), 7L);
        when(randomDraw.oneIn(ONE_IN)).thenReturn(true);

        assertThrows(InjectedFailureAfterCommitException.class, () -> afterCommitFailureInjector.failSometimes(bufferedEvent, EVENT_LISTENER));

        assertDoesNotThrow(() -> afterCommitFailureInjector.failSometimes(bufferedEvent, EVENT_LISTENER));
    }

    @Test
    public void shouldStopInjectingAfterTheMaximum() {
        when(randomDraw.oneIn(ONE_IN)).thenReturn(true);
        final UUID streamId = randomUUID();

        for (long position = 1; position <= MAXIMUM_INJECTIONS; position++) {
            final JsonEnvelope bufferedEvent = bufferedEvent(streamId, position);
            assertThrows(InjectedFailureAfterCommitException.class, () -> afterCommitFailureInjector.failSometimes(bufferedEvent, EVENT_LISTENER));
        }

        final JsonEnvelope oneMoreBufferedEvent = bufferedEvent(streamId, MAXIMUM_INJECTIONS + 1L);
        assertDoesNotThrow(() -> afterCommitFailureInjector.failSometimes(oneMoreBufferedEvent, EVENT_LISTENER));
    }

    @Test
    public void shouldDescribeAnEventWithoutStreamIdOrPositionAsUnknown() {
        final JsonEnvelope bufferedEvent = mock(JsonEnvelope.class);
        final Metadata metadata = mock(Metadata.class);
        when(bufferedEvent.metadata()).thenReturn(metadata);
        when(metadata.streamId()).thenReturn(empty());
        when(metadata.position()).thenReturn(empty());
        when(randomDraw.oneIn(ONE_IN)).thenReturn(true);

        final InjectedFailureAfterCommitException exception = assertThrows(InjectedFailureAfterCommitException.class,
                () -> afterCommitFailureInjector.failSometimes(bufferedEvent, EVENT_LISTENER));

        assertThat(exception.getMessage(), containsString("stream 'unknown' next position 'unknown'"));
    }

    private JsonEnvelope bufferedEvent(final UUID streamId, final long position) {
        final JsonEnvelope bufferedEvent = mock(JsonEnvelope.class);
        final Metadata metadata = mock(Metadata.class);
        when(bufferedEvent.metadata()).thenReturn(metadata);
        when(metadata.streamId()).thenReturn(of(streamId));
        when(metadata.position()).thenReturn(of(position));
        return bufferedEvent;
    }
}
