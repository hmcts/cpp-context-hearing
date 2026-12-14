package uk.gov.moj.cpp.hearing.event.listener;

import static java.util.UUID.randomUUID;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;
import static uk.gov.justice.services.test.utils.core.messaging.MetadataBuilderFactory.metadataWithRandomUUID;

import uk.gov.justice.services.common.converter.JsonObjectToObjectConverter;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.justice.services.test.utils.framework.api.JsonObjectConvertersFactory;
import uk.gov.moj.cpp.hearing.persist.entity.ha.HearingDayCustodialEstablishment;
import uk.gov.moj.cpp.hearing.persist.entity.ha.HearingDayCustodialEstablishmentKey;
import uk.gov.moj.cpp.hearing.repository.HearingDayCustodialEstablishmentRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import javax.json.Json;
import javax.json.JsonObjectBuilder;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class HearingDayCustodialEstablishmentEventListenerTest {

    private static final LocalDate DAY_1 = LocalDate.of(2026, 12, 1);
    private static final LocalDate DAY_3 = DAY_1.plusDays(2);

    @Spy
    private final JsonObjectToObjectConverter jsonObjectToObjectConverter =
            new JsonObjectConvertersFactory().jsonObjectToObjectConverter();

    @Mock
    private HearingDayCustodialEstablishmentRepository repository;

    @Captor
    private ArgumentCaptor<HearingDayCustodialEstablishment> rowCaptor;

    @InjectMocks
    private HearingDayCustodialEstablishmentEventListener listener;

    private final UUID hearingId = randomUUID();
    private final UUID personA = randomUUID();
    private final UUID personB = randomUUID();

    private JsonObjectBuilder recordedPayload() {
        return Json.createObjectBuilder()
                .add("hearingId", hearingId.toString())
                .add("hearingDay", DAY_1.toString())
                .add("establishments", Json.createArrayBuilder()
                        .add(Json.createObjectBuilder().add("personId", personA.toString()).add("establishment", "HMP Example")
                                .add("hearingDates", Json.createArrayBuilder().add(DAY_1.toString()).add(DAY_3.toString())))
                        .add(Json.createObjectBuilder().add("personId", personB.toString()).add("establishment", "HMP Sample")
                                .add("hearingDates", Json.createArrayBuilder().add(DAY_1.toString()))));
    }

    private static JsonEnvelope event(final JsonObjectBuilder payload) {
        return envelopeFrom(metadataWithRandomUUID("hearing.events.hearing-day-custodial-establishment-recorded"), payload.build());
    }

    private static JsonObjectBuilder row(final UUID personId, final LocalDate date, final String establishment) {
        return Json.createObjectBuilder().add("personId", personId.toString()).add("hearingDate", date.toString()).add("establishment", establishment);
    }

    @Test
    void replacesEveryRowOfTheHearingWithTheFullState() {
        listener.hearingDayCustodialEstablishmentRecorded(event(recordedPayload()
                .add("hearingDayCustodialEstablishments", Json.createArrayBuilder()
                        .add(row(personA, DAY_1, "HMP Example"))
                        .add(row(personA, DAY_3, "HMP Example"))
                        .add(row(personB, DAY_1, "HMP Old")))));

        final InOrder order = inOrder(repository);
        order.verify(repository).deleteByHearingId(hearingId);
        order.verify(repository, times(3)).save(rowCaptor.capture());
        order.verifyNoMoreInteractions();

        final List<HearingDayCustodialEstablishment> saved = rowCaptor.getAllValues();
        assertThat(saved.stream().map(HearingDayCustodialEstablishment::getId).toList(), is(List.of(
                new HearingDayCustodialEstablishmentKey(hearingId, personA, DAY_1),
                new HearingDayCustodialEstablishmentKey(hearingId, personA, DAY_3),
                new HearingDayCustodialEstablishmentKey(hearingId, personB, DAY_1))));
        assertThat(saved.get(2).getEstablishment(), is("HMP Old"));
    }

    @Test
    void anEmptyFullStateDeletesEveryRowOfTheHearing() {
        listener.hearingDayCustodialEstablishmentRecorded(event(Json.createObjectBuilder()
                .add("hearingId", hearingId.toString())
                .add("hearingDay", DAY_1.toString())
                .add("establishments", Json.createArrayBuilder())
                .add("hearingDayCustodialEstablishments", Json.createArrayBuilder())));

        verify(repository).deleteByHearingId(hearingId);
        verify(repository, never()).save(any());
    }
}
