package uk.gov.moj.cpp.hearing.command.handler;

import static java.time.ZoneOffset.UTC;
import static java.util.UUID.randomUUID;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.mockito.Mockito.when;
import static uk.gov.justice.services.messaging.JsonObjects.createArrayBuilder;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;
import static uk.gov.justice.services.test.utils.core.enveloper.EnveloperFactory.createEnveloperWithEvents;
import static uk.gov.justice.services.test.utils.core.helper.EventStreamMockHelper.verifyAppendAndGetArgumentFrom;
import static uk.gov.justice.services.test.utils.core.messaging.MetadataBuilderFactory.metadataWithRandomUUID;

import uk.gov.justice.core.courts.Hearing;
import uk.gov.justice.core.courts.HearingDay;
import uk.gov.justice.services.common.converter.JsonObjectToObjectConverter;
import uk.gov.justice.services.core.aggregate.AggregateService;
import uk.gov.justice.services.core.enveloper.Enveloper;
import uk.gov.justice.services.eventsourcing.source.core.EventSource;
import uk.gov.justice.services.eventsourcing.source.core.EventStream;
import uk.gov.justice.services.eventsourcing.source.core.exception.EventStreamException;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.justice.services.test.utils.framework.api.JsonObjectConvertersFactory;
import uk.gov.moj.cpp.hearing.domain.aggregate.HearingAggregate;
import uk.gov.moj.cpp.hearing.domain.event.HearingChangeIgnored;
import uk.gov.moj.cpp.hearing.domain.event.HearingDayCustodialEstablishmentRecorded;
import uk.gov.moj.cpp.hearing.domain.event.HearingInitiated;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import javax.json.JsonObject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class HearingDayCustodialEstablishmentCommandHandlerTest {

    // Relative to the UK date the aggregate uses as "today", so every day stays in the future.
    private static final LocalDate DAY_1 = LocalDate.now(java.time.ZoneId.of("Europe/London")).plusDays(1);
    private static final LocalDate DAY_2 = DAY_1.plusDays(1);

    @Spy
    private final Enveloper enveloper = createEnveloperWithEvents(
            HearingDayCustodialEstablishmentRecorded.class, HearingChangeIgnored.class);

    @Spy
    private final JsonObjectToObjectConverter jsonObjectToObjectConverter =
            new JsonObjectConvertersFactory().jsonObjectToObjectConverter();

    @Mock
    private EventSource eventSource;
    @Mock
    private EventStream eventStream;
    @Mock
    private AggregateService aggregateService;

    @InjectMocks
    private HearingDayCustodialEstablishmentCommandHandler handler;

    private final UUID hearingId = randomUUID();
    private final UUID personId = randomUUID();

    @BeforeEach
    void setUp() {
        final HearingAggregate aggregate = new HearingAggregate();
        aggregate.apply(new HearingInitiated(Hearing.hearing()
                .withId(hearingId)
                .withHearingDays(List.of(day(DAY_1), day(DAY_2)))
                .build()));
        when(eventSource.getStreamById(hearingId)).thenReturn(eventStream);
        when(aggregateService.get(eventStream, HearingAggregate.class)).thenReturn(aggregate);
    }

    private static HearingDay day(final LocalDate date) {
        return HearingDay.hearingDay().withSittingDay(date.atTime(10, 0).atZone(UTC)).build();
    }

    @Test
    void recordsEstablishmentForTheLaterDaysButNotTheSharedDay() throws EventStreamException {
        final JsonEnvelope command = JsonEnvelope.envelopeFrom(
                metadataWithRandomUUID("hearing.command.record-hearing-day-custodial-establishment"),
                createObjectBuilder()
                        .add("hearingId", hearingId.toString())
                        .add("hearingDay", DAY_1.toString())
                        .add("establishments", createArrayBuilder()
                                .add(createObjectBuilder()
                                        .add("personId", personId.toString())
                                        .add("establishment", "HMP Example")))
                        .build());

        handler.recordHearingDayCustodialEstablishment(command);

        final List<JsonEnvelope> appended = verifyAppendAndGetArgumentFrom(eventStream).collect(Collectors.toList());
        assertThat(appended.size(), is(1));
        assertThat(appended.get(0).metadata().name(), is("hearing.events.hearing-day-custodial-establishment-recorded"));

        final JsonObject payload = appended.get(0).payloadAsJsonObject();
        assertThat(payload.getString("hearingId"), is(hearingId.toString()));
        assertThat(payload.getString("hearingDay"), is(DAY_1.toString()));
        // The shared day (day 1) itself is not recorded: only the later day is.
        assertThat(payload.getJsonArray("establishments").getJsonObject(0).getJsonArray("hearingDates").size(), is(1));
        assertThat(payload.getJsonArray("establishments").getJsonObject(0).getJsonArray("hearingDates").getString(0), is(DAY_2.toString()));
        assertThat(payload.getJsonArray("establishments").getJsonObject(0).getString("personId"), is(personId.toString()));
        assertThat(payload.getJsonArray("establishments").getJsonObject(0).getString("establishment"), is("HMP Example"));
    }
}
