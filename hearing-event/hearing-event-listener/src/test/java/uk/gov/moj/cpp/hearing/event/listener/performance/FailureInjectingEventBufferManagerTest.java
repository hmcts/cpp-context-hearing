package uk.gov.moj.cpp.hearing.event.listener.performance;

import static java.util.Optional.empty;
import static java.util.Optional.of;
import static java.util.UUID.randomUUID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static uk.gov.justice.services.core.annotation.Component.EVENT_LISTENER;

import uk.gov.justice.services.common.util.UtcClock;
import uk.gov.justice.services.event.buffer.core.repository.streambuffer.EventBufferEvent;
import uk.gov.justice.services.event.buffer.core.repository.streambuffer.NewEventBufferRepository;
import uk.gov.justice.services.event.buffer.core.repository.subscription.NewStreamStatusRepository;
import uk.gov.justice.services.event.buffer.core.repository.subscription.StreamStatus;
import uk.gov.justice.services.eventsourcing.util.messaging.EventSourceNameCalculator;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.justice.services.messaging.JsonObjectEnvelopeConverter;
import uk.gov.justice.services.messaging.Metadata;

import java.time.ZonedDateTime;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
public class FailureInjectingEventBufferManagerTest {

    private static final String SOURCE = "hearing";
    private static final long COMMITTED_POSITION = 4L;

    private final UUID streamId = randomUUID();

    @Mock
    private NewEventBufferRepository newEventBufferRepository;

    @Mock
    private NewStreamStatusRepository newStreamStatusRepository;

    @Mock
    private JsonObjectEnvelopeConverter jsonObjectEnvelopeConverter;

    @Mock
    private EventSourceNameCalculator eventSourceNameCalculator;

    @Mock
    private UtcClock clock;

    @Mock
    private AfterCommitFailureInjector afterCommitFailureInjector;

    @Mock
    private JsonEnvelope committedEvent;

    @Mock
    private Metadata committedEventMetadata;

    @Mock
    private EventBufferEvent bufferedEventBufferEvent;

    @Mock
    private JsonEnvelope bufferedEvent;

    @InjectMocks
    private FailureInjectingEventBufferManager failureInjectingEventBufferManager;

    @BeforeEach
    public void streamWithCommittedPosition() {
        when(committedEvent.metadata()).thenReturn(committedEventMetadata);
        when(committedEventMetadata.streamId()).thenReturn(of(streamId));
        when(eventSourceNameCalculator.getSource(committedEvent)).thenReturn(SOURCE);
        final StreamStatus streamStatus = new StreamStatus(streamId, COMMITTED_POSITION, SOURCE, EVENT_LISTENER, empty(), empty(), ZonedDateTime.now(), COMMITTED_POSITION, true);
        when(newStreamStatusRepository.find(streamId, SOURCE, EVENT_LISTENER)).thenReturn(of(streamStatus));
    }

    @Test
    public void shouldOfferTheBufferedNextEventToTheInjectorAndReturnIt() {
        when(newEventBufferRepository.findByPositionAndStream(streamId, COMMITTED_POSITION + 1, SOURCE, EVENT_LISTENER)).thenReturn(of(bufferedEventBufferEvent));
        when(bufferedEventBufferEvent.getEvent()).thenReturn("{}");
        when(jsonObjectEnvelopeConverter.asEnvelope("{}")).thenReturn(bufferedEvent);

        final Optional<JsonEnvelope> result = failureInjectingEventBufferManager.getNextUnprocessedFromEventBuffer(committedEvent, EVENT_LISTENER);

        assertThat(result, is(of(bufferedEvent)));
        verify(afterCommitFailureInjector).failSometimes(bufferedEvent, EVENT_LISTENER);
    }

    @Test
    public void shouldNotCallTheInjectorWhenNothingIsBuffered() {
        when(newEventBufferRepository.findByPositionAndStream(streamId, COMMITTED_POSITION + 1, SOURCE, EVENT_LISTENER)).thenReturn(empty());

        final Optional<JsonEnvelope> result = failureInjectingEventBufferManager.getNextUnprocessedFromEventBuffer(committedEvent, EVENT_LISTENER);

        assertThat(result, is(empty()));
        verifyNoInteractions(afterCommitFailureInjector);
    }
}
