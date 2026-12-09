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

import uk.gov.justice.services.core.requester.Requester;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.DefendantDto;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.DraftValidationRequest;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.OffenceDto;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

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

    @Mock
    private Requester requester;

    @InjectMocks
    private ElectronicMonitoringStatusService electronicMonitoringStatusService;

    @Test
    void shouldQueryResultsTrackingStatusForAllDefendantsInTheRequest() {
        final DraftValidationRequest request = request(List.of(DEFENDANT_1, DEFENDANT_2), List.of(OFFENCE_1));
        when(requester.requestAsAdmin(any(JsonEnvelope.class))).thenReturn(response(createArrayBuilder()));

        electronicMonitoringStatusService.applyTo(request);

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

        electronicMonitoringStatusService.applyTo(request);

        assertThat(offence(request, OFFENCE_1).getHasActiveElectronicMonitoring(), is(true));
        assertThat(offence(request, OFFENCE_2).getHasActiveElectronicMonitoring(), is(false));
    }

    @Test
    void shouldNotFlagOffenceWhenEmStatusIsFalse() {
        final DraftValidationRequest request = request(List.of(DEFENDANT_1), List.of(OFFENCE_1));
        when(requester.requestAsAdmin(any(JsonEnvelope.class))).thenReturn(response(createArrayBuilder()
                .add(defendant(DEFENDANT_1, trackingStatus(OFFENCE_1, false, "2026-11-20T10:15:30.000Z")))));

        electronicMonitoringStatusService.applyTo(request);

        assertThat(offence(request, OFFENCE_1).getHasActiveElectronicMonitoring(), is(false));
    }

    @Test
    void shouldNotFlagOffenceWhenEmWasSetOnTheHearingDay() {
        final DraftValidationRequest request = request(List.of(DEFENDANT_1), List.of(OFFENCE_1));
        when(requester.requestAsAdmin(any(JsonEnvelope.class))).thenReturn(response(createArrayBuilder()
                .add(defendant(DEFENDANT_1, trackingStatus(OFFENCE_1, true, "2026-12-08T09:00:00.000Z")))));

        electronicMonitoringStatusService.applyTo(request);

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

        electronicMonitoringStatusService.applyTo(request);

        assertThat(offence(request, OFFENCE_1).getHasActiveElectronicMonitoring(), is(false));
    }

    @Test
    void shouldNotFlagAnyOffenceAndNotFailWhenTheTrackingStatusQueryFails() {
        final DraftValidationRequest request = request(List.of(DEFENDANT_1), List.of(OFFENCE_1));
        when(requester.requestAsAdmin(any(JsonEnvelope.class))).thenThrow(new IllegalStateException("results unavailable"));

        electronicMonitoringStatusService.applyTo(request);

        assertThat(offence(request, OFFENCE_1).getHasActiveElectronicMonitoring(), is(false));
    }

    @Test
    void shouldNotQueryResultsWhenTheRequestHasNoDefendants() {
        final DraftValidationRequest request = request(List.of(), List.of(OFFENCE_1));

        electronicMonitoringStatusService.applyTo(request);

        verifyNoInteractions(requester);
        assertThat(offence(request, OFFENCE_1).getHasActiveElectronicMonitoring(), is(false));
    }

    @Test
    void shouldDoNothingWhenTheRequestHasNoOffences() {
        final DraftValidationRequest nullOffences = request(List.of(DEFENDANT_1), List.of()).offences(null);
        final DraftValidationRequest emptyOffences = request(List.of(DEFENDANT_1), List.of());

        electronicMonitoringStatusService.applyTo(nullOffences);
        electronicMonitoringStatusService.applyTo(emptyOffences);

        verifyNoInteractions(requester);
    }

    @Test
    void shouldNotQueryResultsWhenDefendantsAreMissing() {
        final DraftValidationRequest request = request(List.of(), List.of(OFFENCE_1)).defendants(null);

        electronicMonitoringStatusService.applyTo(request);

        verifyNoInteractions(requester);
        assertThat(offence(request, OFFENCE_1).getHasActiveElectronicMonitoring(), is(false));
    }

    @Test
    void shouldIgnoreDefendantsWithoutAnId() {
        final DraftValidationRequest request = request(List.of(DEFENDANT_1), List.of(OFFENCE_1));
        request.getDefendants().add(new DefendantDto());
        when(requester.requestAsAdmin(any(JsonEnvelope.class))).thenReturn(response(createArrayBuilder()));

        electronicMonitoringStatusService.applyTo(request);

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

        electronicMonitoringStatusService.applyTo(missing);
        electronicMonitoringStatusService.applyTo(nullValue);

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

        electronicMonitoringStatusService.applyTo(request);

        assertThat(offence(request, OFFENCE_1).getHasActiveElectronicMonitoring(), is(true));
    }

    @Test
    void shouldNotFlagOffenceWhenTheHearingDayIsUnknown() {
        final DraftValidationRequest request = request(List.of(DEFENDANT_1), List.of(OFFENCE_1)).hearingDay(null);
        when(requester.requestAsAdmin(any(JsonEnvelope.class))).thenReturn(response(createArrayBuilder()
                .add(defendant(DEFENDANT_1, trackingStatus(OFFENCE_1, true, "2026-11-20T10:15:30.000Z")))));

        electronicMonitoringStatusService.applyTo(request);

        assertThat(offence(request, OFFENCE_1).getHasActiveElectronicMonitoring(), is(false));
    }

    @Test
    void shouldReadEmLastModifiedTimeWithAnOffsetOrWithoutOne() {
        final DraftValidationRequest request = request(List.of(DEFENDANT_1), List.of(OFFENCE_1, OFFENCE_2));
        when(requester.requestAsAdmin(any(JsonEnvelope.class))).thenReturn(response(createArrayBuilder()
                .add(defendant(DEFENDANT_1,
                        trackingStatus(OFFENCE_1, true, "2026-11-20T10:15:30+01:00"),
                        trackingStatus(OFFENCE_2, true, "2026-11-20T10:15:30.000")))));

        electronicMonitoringStatusService.applyTo(request);

        assertThat(offence(request, OFFENCE_1).getHasActiveElectronicMonitoring(), is(true));
        assertThat(offence(request, OFFENCE_2).getHasActiveElectronicMonitoring(), is(true));
    }

    @Test
    void shouldTreatATimestampWithoutAnOffsetAsUtc() {
        // 23:30 UTC on 7 Dec is 23:30 UK time (GMT in December): still before the 8 Dec hearing day.
        final DraftValidationRequest request = request(List.of(DEFENDANT_1), List.of(OFFENCE_1));
        when(requester.requestAsAdmin(any(JsonEnvelope.class))).thenReturn(response(createArrayBuilder()
                .add(defendant(DEFENDANT_1, trackingStatus(OFFENCE_1, true, "2026-12-07T23:30:00")))));

        electronicMonitoringStatusService.applyTo(request);

        assertThat(offence(request, OFFENCE_1).getHasActiveElectronicMonitoring(), is(true));
    }

    @Test
    void shouldReadATimestampInZuluTime() {
        final DraftValidationRequest request = request(List.of(DEFENDANT_1), List.of(OFFENCE_1));
        when(requester.requestAsAdmin(any(JsonEnvelope.class))).thenReturn(response(createArrayBuilder()
                .add(defendant(DEFENDANT_1, trackingStatus(OFFENCE_1, true, "2026-12-07T23:59:59.999Z")))));

        electronicMonitoringStatusService.applyTo(request);

        assertThat(offence(request, OFFENCE_1).getHasActiveElectronicMonitoring(), is(true));
    }

    @Test
    void shouldApplyTheTimestampOffsetWhenWorkingOutTheUkDate() {
        // 23:30 at -01:00 on 7 Dec is 00:30 UK time on 8 Dec, the hearing day, so EM was set at this hearing.
        final DraftValidationRequest request = request(List.of(DEFENDANT_1), List.of(OFFENCE_1));
        when(requester.requestAsAdmin(any(JsonEnvelope.class))).thenReturn(response(createArrayBuilder()
                .add(defendant(DEFENDANT_1, trackingStatus(OFFENCE_1, true, "2026-12-07T23:30:00-01:00")))));

        electronicMonitoringStatusService.applyTo(request);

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

        electronicMonitoringStatusService.applyTo(request);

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

        electronicMonitoringStatusService.applyTo(request);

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

        electronicMonitoringStatusService.applyTo(request);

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

        electronicMonitoringStatusService.applyTo(request);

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

        electronicMonitoringStatusService.applyTo(request);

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
}
