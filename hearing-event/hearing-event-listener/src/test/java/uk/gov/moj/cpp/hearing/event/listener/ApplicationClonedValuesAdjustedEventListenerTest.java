package uk.gov.moj.cpp.hearing.event.listener;

import static java.util.UUID.randomUUID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;
import static uk.gov.justice.services.test.utils.core.messaging.MetadataBuilderFactory.metadataWithRandomUUID;
import static uk.gov.justice.services.test.utils.core.reflection.ReflectionUtil.setField;

import uk.gov.justice.core.courts.IndicatedPlea;
import uk.gov.justice.core.courts.IndicatedPleaValue;
import uk.gov.justice.core.courts.Plea;
import uk.gov.justice.core.courts.Source;
import uk.gov.justice.core.courts.Verdict;
import uk.gov.justice.core.courts.VerdictType;
import uk.gov.justice.services.common.converter.JsonObjectToObjectConverter;
import uk.gov.justice.services.common.converter.ObjectToJsonObjectConverter;
import uk.gov.justice.services.common.converter.jackson.ObjectMapperProducer;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.moj.cpp.hearing.domain.event.result.AdjustedApplicationOffence;
import uk.gov.moj.cpp.hearing.domain.event.result.ApplicationClonedValuesAdjusted;
import uk.gov.moj.cpp.hearing.domain.event.result.ApplicationClonedValuesAdjusted.Adjustment;
import uk.gov.moj.cpp.hearing.domain.event.result.ApplicationOffenceValues;
import uk.gov.moj.cpp.hearing.mapping.HearingJPAMapper;
import uk.gov.moj.cpp.hearing.persist.entity.ha.Hearing;
import uk.gov.moj.cpp.hearing.repository.HearingRepository;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ApplicationClonedValuesAdjustedEventListenerTest {

    private static final LocalDate CLONED_DATE = LocalDate.of(2025, 1, 10);

    @Mock
    private HearingRepository hearingRepository;

    @Mock
    private HearingJPAMapper hearingJPAMapper;

    @Spy
    private JsonObjectToObjectConverter jsonObjectToObjectConverter;

    @InjectMocks
    private ApplicationClonedValuesAdjustedEventListener listener;

    private final ObjectToJsonObjectConverter objectToJsonObjectConverter = new ObjectToJsonObjectConverter(new ObjectMapperProducer().objectMapper());
    private final UUID hearingId = randomUUID();
    private final UUID applicationId = randomUUID();

    @BeforeEach
    void setUp() {
        setField(this.jsonObjectToObjectConverter, "objectMapper", new ObjectMapperProducer().objectMapper());
    }

    @Test
    void restoredWritesThePleaIndicatedPleaVerdictAndConvictionDateOfEveryOffence() {
        final UUID firstOffenceId = randomUUID();
        final UUID secondOffenceId = randomUUID();
        final ApplicationOffenceValues first = new ApplicationOffenceValues(plea(firstOffenceId), null, verdict(firstOffenceId), CLONED_DATE);
        final ApplicationOffenceValues second = new ApplicationOffenceValues(null, indicatedPlea(secondOffenceId), null, CLONED_DATE);
        final Hearing hearing = hearingWithCourtApplicationsJson("as-stored");
        when(hearingRepository.findOptionalBy(hearingId)).thenReturn(Optional.of(hearing));
        when(hearingJPAMapper.updateOffenceValuesInCourtApplication("as-stored", applicationId, firstOffenceId,
                first.getPlea(), null, first.getVerdict(), CLONED_DATE)).thenReturn("first-updated");
        when(hearingJPAMapper.updateOffenceValuesInCourtApplication("first-updated", applicationId, secondOffenceId,
                null, second.getIndicatedPlea(), null, CLONED_DATE)).thenReturn("both-updated");

        listener.applicationClonedValuesAdjusted(envelope(Adjustment.RESTORED, List.of(
                adjusted(firstOffenceId, ApplicationOffenceValues.NONE, first),
                adjusted(secondOffenceId, ApplicationOffenceValues.NONE, second))));

        assertThat(hearing.getCourtApplicationsJson(), is("both-updated"));
        verify(hearingRepository).save(hearing);
    }

    @Test
    void clearedWritesEmptyValuesSoEveryFieldIsCleared() {
        final UUID offenceId = randomUUID();
        final Hearing hearing = hearingWithCourtApplicationsJson("as-stored");
        when(hearingRepository.findOptionalBy(hearingId)).thenReturn(Optional.of(hearing));
        when(hearingJPAMapper.updateOffenceValuesInCourtApplication("as-stored", applicationId, offenceId, null, null, null, null)).thenReturn("cleared");

        listener.applicationClonedValuesAdjusted(envelope(Adjustment.CLEARED, List.of(adjusted(offenceId,
                new ApplicationOffenceValues(plea(offenceId), indicatedPlea(offenceId), verdict(offenceId), CLONED_DATE),
                ApplicationOffenceValues.NONE))));

        assertThat(hearing.getCourtApplicationsJson(), is("cleared"));
        verify(hearingRepository).save(hearing);
    }

    @Test
    void aHearingNotInTheViewStoreIsIgnored() {
        when(hearingRepository.findOptionalBy(hearingId)).thenReturn(Optional.empty());

        listener.applicationClonedValuesAdjusted(envelope(Adjustment.CLEARED, List.of(adjusted(randomUUID(),
                new ApplicationOffenceValues(null, null, null, CLONED_DATE), ApplicationOffenceValues.NONE))));

        verify(hearingRepository, never()).save(any());
    }

    private JsonEnvelope envelope(final Adjustment adjustment, final List<AdjustedApplicationOffence> offences) {
        final ApplicationClonedValuesAdjusted event = ApplicationClonedValuesAdjusted.builder()
                .withHearingId(hearingId)
                .withHearingDay(LocalDate.of(2026, 1, 15))
                .withSharedTime(ZonedDateTime.parse("2026-01-15T10:15:30Z"))
                .withApplicationId(applicationId)
                .withApplicationTypeCode("MC80527")
                .withAdjustment(adjustment)
                .withResultDefinitionId(randomUUID())
                .withOffences(offences)
                .build();
        return envelopeFrom(metadataWithRandomUUID("hearing.events.application-cloned-values-adjusted"), objectToJsonObjectConverter.convert(event));
    }

    private static AdjustedApplicationOffence adjusted(final UUID offenceId, final ApplicationOffenceValues previous, final ApplicationOffenceValues adjusted) {
        return new AdjustedApplicationOffence(offenceId, List.of(), previous, adjusted);
    }

    private Hearing hearingWithCourtApplicationsJson(final String courtApplicationsJson) {
        final Hearing hearing = new Hearing();
        hearing.setId(hearingId);
        hearing.setCourtApplicationsJson(courtApplicationsJson);
        return hearing;
    }

    private static Plea plea(final UUID offenceId) {
        return Plea.plea().withOffenceId(offenceId).withOriginatingHearingId(randomUUID()).withPleaDate(CLONED_DATE).withPleaValue("GUILTY").build();
    }

    private static IndicatedPlea indicatedPlea(final UUID offenceId) {
        return IndicatedPlea.indicatedPlea().withOffenceId(offenceId).withOriginatingHearingId(randomUUID()).withIndicatedPleaDate(CLONED_DATE)
                .withIndicatedPleaValue(IndicatedPleaValue.INDICATED_GUILTY).withSource(Source.IN_COURT).build();
    }

    private static Verdict verdict(final UUID offenceId) {
        return Verdict.verdict().withOffenceId(offenceId).withOriginatingHearingId(randomUUID()).withVerdictDate(CLONED_DATE)
                .withVerdictType(VerdictType.verdictType().withId(randomUUID()).withCategory("Guilty").withCategoryType("GUILTY").build())
                .build();
    }
}
