package uk.gov.moj.cpp.hearing.command.handler.service.validation;

import static java.util.UUID.randomUUID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;
import static uk.gov.justice.services.messaging.JsonEnvelope.metadataBuilder;
import static uk.gov.justice.services.messaging.JsonObjects.createArrayBuilder;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;

import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.Defendant;
import uk.gov.justice.core.courts.Hearing;
import uk.gov.justice.core.courts.Offence;
import uk.gov.justice.core.courts.ProsecutionCase;
import uk.gov.justice.services.core.requester.Requester;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.DefendantDto;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.DraftValidationRequest;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.OffenceDto;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.enterprise.context.ApplicationScoped;
import javax.json.JsonArrayBuilder;
import javax.json.JsonObject;
import javax.json.JsonObjectBuilder;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ElectronicMonitoringStatusServiceTest {

    private static final LocalDate HEARING_DAY = LocalDate.of(2026, 12, 8);
    private static final String DEFENDANT_1 = randomUUID().toString();
    private static final String DEFENDANT_2 = randomUUID().toString();
    private static final String OFFENCE_1 = randomUUID().toString();
    private static final String OFFENCE_2 = randomUUID().toString();
    private static final String ACTIVE_BEFORE_HEARING_DAY = "2026-11-20T10:15:30.000Z";

    @Mock
    private Requester requester;

    @InjectMocks
    private ElectronicMonitoringStatusService electronicMonitoringStatusService;

    @Test
    void shouldQueryResultsTrackingStatusForAllProsecutionCaseDefendants() {
        final DraftValidationRequest request = request(List.of(DEFENDANT_1, DEFENDANT_2), List.of(OFFENCE_1));
        when(requester.requestAsAdmin(any(JsonEnvelope.class))).thenReturn(response(createArrayBuilder()));

        applyToCaseHearing(request);

        final ArgumentCaptor<JsonEnvelope> captor = ArgumentCaptor.forClass(JsonEnvelope.class);
        verify(requester).requestAsAdmin(captor.capture());
        assertThat(captor.getValue().metadata().name(), is("results.get-defendants-tracking-status"));
        assertThat(captor.getValue().payloadAsJsonObject().getString("defendantIds"),
                is(DEFENDANT_1 + "," + DEFENDANT_2));
    }

    @Test
    void shouldFlagOffenceWhenEmIsActiveAndWasSetBeforeTheHearingDay() {
        final DraftValidationRequest request = request(List.of(DEFENDANT_1), List.of(OFFENCE_1, OFFENCE_2));
        when(requester.requestAsAdmin(any(JsonEnvelope.class))).thenReturn(response(createArrayBuilder()
                .add(defendant(DEFENDANT_1, trackingStatus(OFFENCE_1, true, "2026-11-20T10:15:30.000Z")))));

        applyToCaseHearing(request);

        assertThat(offence(request, OFFENCE_1).getHasActiveElectronicMonitoring(), is(true));
        assertThat(offence(request, OFFENCE_2).getHasActiveElectronicMonitoring(), is(false));
    }

    @Test
    void shouldNotFlagOffenceWhenEmStatusIsFalse() {
        final DraftValidationRequest request = request(List.of(DEFENDANT_1), List.of(OFFENCE_1));
        when(requester.requestAsAdmin(any(JsonEnvelope.class))).thenReturn(response(createArrayBuilder()
                .add(defendant(DEFENDANT_1, trackingStatus(OFFENCE_1, false, "2026-11-20T10:15:30.000Z")))));

        applyToCaseHearing(request);

        assertThat(offence(request, OFFENCE_1).getHasActiveElectronicMonitoring(), is(false));
    }

    @Test
    void shouldNotFlagOffenceWhenEmWasSetOnTheHearingDay() {
        final DraftValidationRequest request = request(List.of(DEFENDANT_1), List.of(OFFENCE_1));
        when(requester.requestAsAdmin(any(JsonEnvelope.class))).thenReturn(response(createArrayBuilder()
                .add(defendant(DEFENDANT_1, trackingStatus(OFFENCE_1, true, "2026-12-08T09:00:00.000Z")))));

        applyToCaseHearing(request);

        assertThat(offence(request, OFFENCE_1).getHasActiveElectronicMonitoring(), is(false));
    }

    @Test
    void shouldNotFlagOffenceWhenEmLastModifiedTimeIsMissing() {
        final DraftValidationRequest request = request(List.of(DEFENDANT_1), List.of(OFFENCE_1));
        when(requester.requestAsAdmin(any(JsonEnvelope.class))).thenReturn(response(createArrayBuilder()
                .add(defendant(DEFENDANT_1, createObjectBuilder()
                        .add("offenceId", OFFENCE_1)
                        .add("emStatus", true)
                        .add("woaStatus", false)))));

        applyToCaseHearing(request);

        assertThat(offence(request, OFFENCE_1).getHasActiveElectronicMonitoring(), is(false));
    }

    @Test
    void shouldNotFlagAnyOffenceAndNotFailWhenTheTrackingStatusQueryFails() {
        final DraftValidationRequest request = request(List.of(DEFENDANT_1), List.of(OFFENCE_1));
        when(requester.requestAsAdmin(any(JsonEnvelope.class))).thenThrow(new IllegalStateException("results unavailable"));

        applyToCaseHearing(request);

        assertThat(offence(request, OFFENCE_1).getHasActiveElectronicMonitoring(), is(false));
    }

    @Test
    void shouldNotQueryResultsWhenTheRequestHasNoDefendants() {
        final DraftValidationRequest request = request(List.of(), List.of(OFFENCE_1));

        applyToCaseHearing(request);

        verifyNoInteractions(requester);
        assertThat(offence(request, OFFENCE_1).getHasActiveElectronicMonitoring(), is(false));
    }

    @Test
    void shouldDoNothingWhenTheRequestHasNoOffences() {
        final DraftValidationRequest nullOffences = request(List.of(DEFENDANT_1), List.of()).offences(null);
        final DraftValidationRequest emptyOffences = request(List.of(DEFENDANT_1), List.of());

        applyToCaseHearing(nullOffences);
        applyToCaseHearing(emptyOffences);

        verifyNoInteractions(requester);
    }

    @Test
    void shouldNotQueryResultsWhenDefendantsAreMissing() {
        final DraftValidationRequest request = request(List.of(), List.of(OFFENCE_1)).defendants(null);

        applyToCaseHearing(request);

        verifyNoInteractions(requester);
        assertThat(offence(request, OFFENCE_1).getHasActiveElectronicMonitoring(), is(false));
    }

    @Test
    void shouldIgnoreDefendantsWithoutAnId() {
        final DraftValidationRequest request = request(List.of(DEFENDANT_1), List.of(OFFENCE_1));
        request.getDefendants().add(new DefendantDto());
        when(requester.requestAsAdmin(any(JsonEnvelope.class))).thenReturn(response(createArrayBuilder()));

        applyToCaseHearing(request);

        final ArgumentCaptor<JsonEnvelope> captor = ArgumentCaptor.forClass(JsonEnvelope.class);
        verify(requester).requestAsAdmin(captor.capture());
        assertThat(captor.getValue().payloadAsJsonObject().getString("defendantIds"), is(DEFENDANT_1));
    }

    @Test
    void shouldNotFlagAnyOffenceWhenTheResponseHasNoDefendants() {
        final DraftValidationRequest missing = request(List.of(DEFENDANT_1), List.of(OFFENCE_1));
        final DraftValidationRequest nullValue = request(List.of(DEFENDANT_1), List.of(OFFENCE_1));
        when(requester.requestAsAdmin(any(JsonEnvelope.class)))
                .thenReturn(responseOf(createObjectBuilder().build()))
                .thenReturn(responseOf(createObjectBuilder().addNull("defendants").build()));

        applyToCaseHearing(missing);
        applyToCaseHearing(nullValue);

        assertThat(offence(missing, OFFENCE_1).getHasActiveElectronicMonitoring(), is(false));
        assertThat(offence(nullValue, OFFENCE_1).getHasActiveElectronicMonitoring(), is(false));
    }

    @Test
    void shouldSkipDefendantsWithoutTrackingStatus() {
        final DraftValidationRequest request = request(List.of(DEFENDANT_1, DEFENDANT_2), List.of(OFFENCE_1));
        when(requester.requestAsAdmin(any(JsonEnvelope.class))).thenReturn(response(createArrayBuilder()
                .add(createObjectBuilder().add("defendantId", DEFENDANT_1))
                .add(createObjectBuilder().add("defendantId", DEFENDANT_2).addNull("trackingStatus"))
                .add(defendant(DEFENDANT_2, trackingStatus(OFFENCE_1, true, "2026-11-20T10:15:30.000Z")))));

        applyToCaseHearing(request);

        assertThat(offence(request, OFFENCE_1).getHasActiveElectronicMonitoring(), is(true));
    }

    @Test
    void shouldNotFlagOffenceWhenTheHearingDayIsUnknown() {
        final DraftValidationRequest request = request(List.of(DEFENDANT_1), List.of(OFFENCE_1)).hearingDay(null);
        when(requester.requestAsAdmin(any(JsonEnvelope.class))).thenReturn(response(createArrayBuilder()
                .add(defendant(DEFENDANT_1, trackingStatus(OFFENCE_1, true, "2026-11-20T10:15:30.000Z")))));

        applyToCaseHearing(request);

        assertThat(offence(request, OFFENCE_1).getHasActiveElectronicMonitoring(), is(false));
    }

    @Test
    void shouldReadEmLastModifiedTimeWithAnOffsetOrWithoutOne() {
        final DraftValidationRequest request = request(List.of(DEFENDANT_1), List.of(OFFENCE_1, OFFENCE_2));
        when(requester.requestAsAdmin(any(JsonEnvelope.class))).thenReturn(response(createArrayBuilder()
                .add(defendant(DEFENDANT_1,
                        trackingStatus(OFFENCE_1, true, "2026-11-20T10:15:30+01:00"),
                        trackingStatus(OFFENCE_2, true, "2026-11-20T10:15:30.000")))));

        applyToCaseHearing(request);

        assertThat(offence(request, OFFENCE_1).getHasActiveElectronicMonitoring(), is(true));
        assertThat(offence(request, OFFENCE_2).getHasActiveElectronicMonitoring(), is(true));
    }

    @Test
    void shouldTreatATimestampWithoutAnOffsetAsUtc() {
        // 23:30 UTC on 7 Dec is 23:30 UK time (GMT in December): still before the 8 Dec hearing day.
        final DraftValidationRequest request = request(List.of(DEFENDANT_1), List.of(OFFENCE_1));
        when(requester.requestAsAdmin(any(JsonEnvelope.class))).thenReturn(response(createArrayBuilder()
                .add(defendant(DEFENDANT_1, trackingStatus(OFFENCE_1, true, "2026-12-07T23:30:00")))));

        applyToCaseHearing(request);

        assertThat(offence(request, OFFENCE_1).getHasActiveElectronicMonitoring(), is(true));
    }

    @Test
    void shouldReadATimestampInZuluTime() {
        final DraftValidationRequest request = request(List.of(DEFENDANT_1), List.of(OFFENCE_1));
        when(requester.requestAsAdmin(any(JsonEnvelope.class))).thenReturn(response(createArrayBuilder()
                .add(defendant(DEFENDANT_1, trackingStatus(OFFENCE_1, true, "2026-12-07T23:59:59.999Z")))));

        applyToCaseHearing(request);

        assertThat(offence(request, OFFENCE_1).getHasActiveElectronicMonitoring(), is(true));
    }

    @Test
    void shouldApplyTheTimestampOffsetWhenWorkingOutTheUkDate() {
        // 23:30 at -01:00 on 7 Dec is 00:30 UK time on 8 Dec, the hearing day, so EM was set at this hearing.
        final DraftValidationRequest request = request(List.of(DEFENDANT_1), List.of(OFFENCE_1));
        when(requester.requestAsAdmin(any(JsonEnvelope.class))).thenReturn(response(createArrayBuilder()
                .add(defendant(DEFENDANT_1, trackingStatus(OFFENCE_1, true, "2026-12-07T23:30:00-01:00")))));

        applyToCaseHearing(request);

        assertThat(offence(request, OFFENCE_1).getHasActiveElectronicMonitoring(), is(false));
    }

    @Test
    void shouldConvertATimestampWithoutAnOffsetFromUtcToBritishSummerTime() {
        // Read as UTC, 23:30 on 30 Jun is 00:30 BST on 1 Jul, the hearing day. Read as UK local time it
        // would be 30 Jun and wrongly flagged.
        final DraftValidationRequest request = request(List.of(DEFENDANT_1), List.of(OFFENCE_1))
                .hearingDay(LocalDate.of(2026, 7, 1));
        when(requester.requestAsAdmin(any(JsonEnvelope.class))).thenReturn(response(createArrayBuilder()
                .add(defendant(DEFENDANT_1, trackingStatus(OFFENCE_1, true, "2026-06-30T23:30:00")))));

        applyToCaseHearing(request);

        assertThat(offence(request, OFFENCE_1).getHasActiveElectronicMonitoring(), is(false));
    }

    @Test
    void shouldBeApplicationScopedLikeTheOtherValidationServices() {
        assertThat(ElectronicMonitoringStatusService.class.isAnnotationPresent(ApplicationScoped.class), is(true));
    }

    @Test
    void shouldReadEmStatusSentAsAString() {
        final DraftValidationRequest request = request(List.of(DEFENDANT_1), List.of(OFFENCE_1, OFFENCE_2));
        when(requester.requestAsAdmin(any(JsonEnvelope.class))).thenReturn(response(createArrayBuilder()
                .add(defendant(DEFENDANT_1,
                        trackingStatusWithEmStatus(OFFENCE_1, createObjectBuilder().add("v", "true")),
                        trackingStatusWithEmStatus(OFFENCE_2, createObjectBuilder().add("v", "false"))))));

        applyToCaseHearing(request);

        assertThat(offence(request, OFFENCE_1).getHasActiveElectronicMonitoring(), is(true));
        assertThat(offence(request, OFFENCE_2).getHasActiveElectronicMonitoring(), is(false));
    }

    @Test
    void shouldNotFlagOffenceWhenEmStatusIsMissingOrNotABoolean() {
        final DraftValidationRequest request = request(List.of(DEFENDANT_1), List.of(OFFENCE_1, OFFENCE_2));
        when(requester.requestAsAdmin(any(JsonEnvelope.class))).thenReturn(response(createArrayBuilder()
                .add(defendant(DEFENDANT_1,
                        createObjectBuilder().add("offenceId", OFFENCE_1)
                                .add("emLastModifiedTime", "2026-11-20T10:15:30.000Z"),
                        trackingStatusWithEmStatus(OFFENCE_2, createObjectBuilder().add("v", 1))))));

        applyToCaseHearing(request);

        assertThat(offence(request, OFFENCE_1).getHasActiveElectronicMonitoring(), is(false));
        assertThat(offence(request, OFFENCE_2).getHasActiveElectronicMonitoring(), is(false));
    }

    @Test
    void shouldNotFlagOffenceWhenEmLastModifiedTimeIsBlankOrUnparseable() {
        final DraftValidationRequest request = request(List.of(DEFENDANT_1), List.of(OFFENCE_1, OFFENCE_2));
        when(requester.requestAsAdmin(any(JsonEnvelope.class))).thenReturn(response(createArrayBuilder()
                .add(defendant(DEFENDANT_1,
                        trackingStatus(OFFENCE_1, true, " "),
                        trackingStatus(OFFENCE_2, true, "not-a-timestamp")))));

        applyToCaseHearing(request);

        assertThat(offence(request, OFFENCE_1).getHasActiveElectronicMonitoring(), is(false));
        assertThat(offence(request, OFFENCE_2).getHasActiveElectronicMonitoring(), is(false));
    }

    @Test
    void shouldIgnoreTrackingStatusWithoutAnOffenceId() {
        final DraftValidationRequest request = request(List.of(DEFENDANT_1), List.of(OFFENCE_1));
        when(requester.requestAsAdmin(any(JsonEnvelope.class))).thenReturn(response(createArrayBuilder()
                .add(defendant(DEFENDANT_1, createObjectBuilder()
                        .add("emStatus", true)
                        .add("emLastModifiedTime", "2026-11-20T10:15:30.000Z")))));

        applyToCaseHearing(request);

        assertThat(offence(request, OFFENCE_1).getHasActiveElectronicMonitoring(), is(false));
    }

    @Test
    void shouldFlagCaseOffenceButNotApplicationOnlyOffenceOfTheSameDefendant() {
        // DEFENDANT_1 is on a prosecution case (OFFENCE_1) and is the subject of an application whose
        // own offence (OFFENCE_2) is not on the case; both have active EM from an earlier day.
        final DraftValidationRequest request = request(List.of(DEFENDANT_1), List.of(OFFENCE_1, OFFENCE_2));
        final Hearing hearing = hearing(List.of(caseDefendant(DEFENDANT_1, OFFENCE_1)), true);
        when(requester.requestAsAdmin(any(JsonEnvelope.class))).thenReturn(response(createArrayBuilder()
                .add(defendant(DEFENDANT_1,
                        trackingStatus(OFFENCE_1, true, ACTIVE_BEFORE_HEARING_DAY),
                        trackingStatus(OFFENCE_2, true, ACTIVE_BEFORE_HEARING_DAY)))));

        electronicMonitoringStatusService.applyTo(request, hearing);

        assertThat(offence(request, OFFENCE_1).getHasActiveElectronicMonitoring(), is(true));
        assertThat(offence(request, OFFENCE_2).getHasActiveElectronicMonitoring(), is(false));
    }

    @Test
    void shouldQueryTrackingStatusForProsecutionCaseDefendantsOnly() {
        // DEFENDANT_2 is only an application subject, so it is in the request but not on a case.
        final DraftValidationRequest request = request(List.of(DEFENDANT_1, DEFENDANT_2), List.of(OFFENCE_1, OFFENCE_2));
        final Hearing hearing = hearing(List.of(caseDefendant(DEFENDANT_1, OFFENCE_1)), true);
        when(requester.requestAsAdmin(any(JsonEnvelope.class))).thenReturn(response(createArrayBuilder()
                .add(defendant(DEFENDANT_2, trackingStatus(OFFENCE_2, true, ACTIVE_BEFORE_HEARING_DAY)))));

        electronicMonitoringStatusService.applyTo(request, hearing);

        final ArgumentCaptor<JsonEnvelope> captor = ArgumentCaptor.forClass(JsonEnvelope.class);
        verify(requester).requestAsAdmin(captor.capture());
        assertThat(captor.getValue().payloadAsJsonObject().getString("defendantIds"), is(DEFENDANT_1));
        assertThat(offence(request, OFFENCE_2).getHasActiveElectronicMonitoring(), is(false));
    }

    @Test
    void shouldNotQueryResultsWhenTheHearingHasOnlyApplications() {
        final DraftValidationRequest request = request(List.of(DEFENDANT_1), List.of(OFFENCE_1));

        electronicMonitoringStatusService.applyTo(request, hearing(List.of(), true));

        verifyNoInteractions(requester);
        assertThat(offence(request, OFFENCE_1).getHasActiveElectronicMonitoring(), is(false));
    }

    @Test
    void shouldNotQueryResultsWhenThereIsNoHearing() {
        final DraftValidationRequest request = request(List.of(DEFENDANT_1), List.of(OFFENCE_1));

        electronicMonitoringStatusService.applyTo(request, null);

        verifyNoInteractions(requester);
        assertThat(offence(request, OFFENCE_1).getHasActiveElectronicMonitoring(), is(false));
    }

    /** emStatus copied from {@code holder}'s "v" so the test can send a string or a number. */
    private static JsonObjectBuilder trackingStatusWithEmStatus(final String offenceId, final JsonObjectBuilder holder) {
        return createObjectBuilder()
                .add("offenceId", offenceId)
                .add("emStatus", holder.build().get("v"))
                .add("emLastModifiedTime", "2026-11-20T10:15:30.000Z")
                .add("woaStatus", false);
    }

    private static JsonEnvelope responseOf(final JsonObject payload) {
        return envelopeFrom(metadataBuilder().withId(randomUUID())
                .withName("results.get-defendants-tracking-status"), payload);
    }

    private static DraftValidationRequest request(final List<String> defendantIds, final List<String> offenceIds) {
        final List<DefendantDto> defendants = new ArrayList<>();
        defendantIds.forEach(id -> defendants.add(new DefendantDto().defendantId(id)));
        final List<OffenceDto> offences = new ArrayList<>();
        offenceIds.forEach(id -> offences.add(new OffenceDto().offenceId(id)));
        return new DraftValidationRequest()
                .hearingId(randomUUID().toString())
                .hearingDay(HEARING_DAY)
                .defendants(defendants)
                .offences(offences);
    }

    private static OffenceDto offence(final DraftValidationRequest request, final String offenceId) {
        return request.getOffences().stream()
                .filter(o -> offenceId.equals(o.getOffenceId()))
                .findFirst()
                .orElseThrow();
    }

    private static JsonObjectBuilder trackingStatus(final String offenceId, final boolean emStatus,
                                                    final String emLastModifiedTime) {
        return createObjectBuilder()
                .add("offenceId", offenceId)
                .add("emStatus", emStatus)
                .add("emLastModifiedTime", emLastModifiedTime)
                .add("woaStatus", false);
    }

    private static JsonObjectBuilder defendant(final String defendantId, final JsonObjectBuilder... trackingStatuses) {
        final JsonArrayBuilder statuses = createArrayBuilder();
        for (final JsonObjectBuilder status : trackingStatuses) {
            statuses.add(status);
        }
        return createObjectBuilder()
                .add("defendantId", defendantId)
                .add("trackingStatus", statuses);
    }

    private static JsonEnvelope response(final JsonArrayBuilder defendants) {
        final JsonObject payload = createObjectBuilder().add("defendants", defendants).build();
        return envelopeFrom(metadataBuilder().withId(randomUUID())
                .withName("results.get-defendants-tracking-status"), payload);
    }

    /**
     * Applies EM status with a hearing whose one prosecution case holds every defendant in the
     * request, with all the request's offences on the first defendant, so every offence is in scope.
     */
    private void applyToCaseHearing(final DraftValidationRequest request) {
        final List<String> defendantIds = request.getDefendants() == null ? List.of()
                : request.getDefendants().stream().map(DefendantDto::getDefendantId).toList();
        final String[] offenceIds = request.getOffences() == null ? new String[0]
                : request.getOffences().stream().map(OffenceDto::getOffenceId).toArray(String[]::new);
        final List<Defendant> defendants = new ArrayList<>();
        for (int i = 0; i < defendantIds.size(); i++) {
            defendants.add(i == 0 ? caseDefendant(defendantIds.get(i), offenceIds) : caseDefendant(defendantIds.get(i)));
        }
        electronicMonitoringStatusService.applyTo(request, hearing(defendants, false));
    }

    private static Hearing hearing(final List<Defendant> caseDefendants, final boolean withApplication) {
        final Hearing.Builder hearing = Hearing.hearing().withId(randomUUID());
        if (!caseDefendants.isEmpty()) {
            hearing.withProsecutionCases(List.of(ProsecutionCase.prosecutionCase()
                    .withId(randomUUID())
                    .withDefendants(caseDefendants)
                    .build()));
        }
        if (withApplication) {
            hearing.withCourtApplications(List.of(CourtApplication.courtApplication().withId(randomUUID()).build()));
        }
        return hearing.build();
    }

    private static Defendant caseDefendant(final String defendantId, final String... offenceIds) {
        final List<Offence> offences = new ArrayList<>();
        for (final String offenceId : offenceIds) {
            offences.add(Offence.offence().withId(UUID.fromString(offenceId)).build());
        }
        return Defendant.defendant()
                .withId(defendantId != null ? UUID.fromString(defendantId) : null)
                .withOffences(offences)
                .build();
    }
}
