package uk.gov.moj.cpp.hearing.event.listener;

import static java.util.UUID.randomUUID;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.times;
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

    private JsonEnvelope event() {
        return envelopeFrom(
                metadataWithRandomUUID("hearing.events.hearing-day-custodial-establishment-recorded"),
                Json.createObjectBuilder()
                        .add("hearingId", hearingId.toString())
                        .add("hearingDay", DAY_1.toString())
                        .add("establishments", Json.createArrayBuilder()
                                .add(Json.createObjectBuilder().add("personId", personA.toString()).add("establishment", "HMP Example")
                                        .add("hearingDates", Json.createArrayBuilder().add(DAY_1.toString()).add(DAY_3.toString())))
                                .add(Json.createObjectBuilder().add("personId", personB.toString()).add("establishment", "HMP Sample")
                                        .add("hearingDates", Json.createArrayBuilder().add(DAY_1.toString()))))
                        .build());
    }

    @Test
    void deletesExactlyEachPersonsKeysOnceThenInsertsOneRowEach() {
        listener.hearingDayCustodialEstablishmentRecorded(event());

        // Each person has their own days: A days 1 and 3, B day 1 only.
        final List<HearingDayCustodialEstablishmentKey> expectedKeys = List.of(
                new HearingDayCustodialEstablishmentKey(hearingId, personA, DAY_1),
                new HearingDayCustodialEstablishmentKey(hearingId, personA, DAY_3),
                new HearingDayCustodialEstablishmentKey(hearingId, personB, DAY_1));

        final InOrder order = inOrder(repository);
        order.verify(repository).deleteByKeys(expectedKeys);
        order.verify(repository, times(3)).save(rowCaptor.capture());
        order.verify(repository, times(0)).save(any());

        final List<HearingDayCustodialEstablishment> saved = rowCaptor.getAllValues();
        assertThat(saved.stream().map(HearingDayCustodialEstablishment::getId).toList(), is(expectedKeys));
        assertThat(saved.get(0).getEstablishment(), is("HMP Example"));
        assertThat(saved.get(2).getEstablishment(), is("HMP Sample"));
    }
}
