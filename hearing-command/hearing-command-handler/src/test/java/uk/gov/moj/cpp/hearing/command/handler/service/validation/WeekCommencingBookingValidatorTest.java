package uk.gov.moj.cpp.hearing.command.handler.service.validation;

import static java.util.UUID.fromString;
import static java.util.UUID.randomUUID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uk.gov.justice.services.test.utils.core.reflection.ReflectionUtil.setField;
import static uk.gov.moj.cpp.hearing.command.handler.service.validation.WeekCommencingBookingValidator.RULE_ID;
import static uk.gov.moj.cpp.hearing.command.handler.service.validation.WeekCommencingBookingValidator.WC_DATE_TYPE;
import static uk.gov.moj.cpp.hearing.command.handler.service.validation.WeekCommencingBookingValidator.WC_DURATION;
import static uk.gov.moj.cpp.hearing.command.handler.service.validation.WeekCommencingBookingValidator.WC_LOOKUP_FAILED;
import static uk.gov.moj.cpp.hearing.command.handler.service.validation.WeekCommencingBookingValidator.WC_ONE_SESSION;
import static uk.gov.moj.cpp.hearing.command.handler.service.validation.WeekCommencingBookingValidator.WC_WEEK_MISMATCH;
import static uk.gov.moj.cpp.hearing.command.handler.service.validation.WeekCommencingBookingValidator.convertHestToMinutes;
import static uk.gov.moj.cpp.hearing.command.handler.service.validation.WeekCommencingBookingValidator.isEmpty;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.InitiateHearingCommandTemplates.standardInitiateHearingTemplate;

import uk.gov.justice.core.courts.Hearing;
import uk.gov.justice.core.courts.Offence;
import uk.gov.justice.services.common.converter.jackson.ObjectMapperProducer;
import uk.gov.justice.services.core.dispatcher.SystemUserProvider;
import uk.gov.moj.cpp.hearing.command.result.SharedResultsCommandPrompt;
import uk.gov.moj.cpp.hearing.command.result.SharedResultsCommandResultLineV2;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.ValidationErrors;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.ValidationIssue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.http.HttpEntity;
import org.apache.http.HttpResponse;
import org.apache.http.StatusLine;
import org.apache.http.client.HttpClient;
import org.apache.http.client.methods.HttpGet;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class WeekCommencingBookingValidatorTest {

    private static final UUID SYSTEM_USER = randomUUID();
    private static final UUID NHCCS_DEF_ID = fromString("fbed768b-ee95-4434-87c8-e81cbc8d24c8");
    private static final String BOOKING_ID = "bk-wc-1";
    private static final String SCHEDULE_ID = "sched-1";
    private static final String WC_DATE = "2025-11-17";

    @InjectMocks
    private WeekCommencingBookingValidator validator;

    @Mock
    private HttpClient httpClient;

    @Mock
    private SystemUserProvider systemUserProvider;

    private final ObjectMapper objectMapper = new ObjectMapperProducer().objectMapper();

    private Hearing hearing;
    private Offence offence;

    @BeforeEach
    void setUp() {
        setField(validator, "objectMapper", objectMapper);
        setField(validator, "baseUri", "http://courtscheduler/rest/courtscheduler");
        setField(validator, "validationEnabled", "enabled");
        lenient().when(systemUserProvider.getContextSystemUserId()).thenReturn(Optional.of(SYSTEM_USER));
        hearing = standardInitiateHearingTemplate().getHearing();
        offence = hearing.getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0);
    }

    // ── convertHestToMinutes ─────────────────────────────────────────────────

    @Test
    void convertsSingleDayToMinutes() {
        assertThat(convertHestToMinutes("1 DAY"), is(360));
    }

    @Test
    void convertsFourDaysToMaximumBoundary() {
        assertThat(convertHestToMinutes("4 DAYS"), is(1440));
    }

    @Test
    void convertsOneWeekToFiveCourtDays() {
        assertThat(convertHestToMinutes("1 WEEK"), is(1800));
    }

    @Test
    void convertsCompoundDaysAndHours() {
        assertThat(convertHestToMinutes("2 DAYS, 3 HOURS"), is(900));
    }

    @Test
    void convertsMinutesDirectly() {
        assertThat(convertHestToMinutes("90 MINUTES"), is(90));
    }

    @Test
    void convertsDayAndHourCombination() {
        assertThat(convertHestToMinutes("1 DAY, 1 HOUR"), is(420));
    }

    // ── filter: no NHCCS lines / no booking reference ─────────────────────────

    @Test
    void noNhccsLinesProducesNoErrors() throws Exception {
        final ValidationErrors errors = validator.validate(
                List.of(nonNhccsLine(offence.getId())), hearing, Map.of());

        assertThat(isEmpty(errors), is(true));
        verify(httpClient, never()).execute(any());
    }

    @Test
    void nhccsLineWithNoBookingReferenceIsIgnored() throws Exception {
        final ValidationErrors errors = validator.validate(
                List.of(nhccsLine(offence.getId(), null, List.of())), hearing, Map.of());

        assertThat(isEmpty(errors), is(true));
        verify(httpClient, never()).execute(any());
    }

    @Test
    void deletedNhccsLinesAreIgnored() throws Exception {
        final SharedResultsCommandResultLineV2 deleted = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withResultLineId(randomUUID())
                .withResultDefinitionId(NHCCS_DEF_ID)
                .withOffenceId(offence.getId())
                .withIsDeleted(true)
                .withPrompts(List.of(prompt("bookingReference", BOOKING_ID)))
                .build();

        final ValidationErrors errors = validator.validate(List.of(deleted), hearing, Map.of());

        assertThat(isEmpty(errors), is(true));
        verify(httpClient, never()).execute(any());
    }

    @Test
    void nhccsLineWithNoWcPromptIsNotValidated() throws Exception {
        // A line without a weekCommencing prompt is not a WC booking — no WC rules apply.
        stubBookingOnly(200, wcBookingJson());

        final ValidationErrors errors = validator.validate(
                List.of(nhccsLine(offence.getId(), BOOKING_ID, List.of())),
                hearing, Map.of());

        assertThat(isEmpty(errors), is(true));
    }

    // ── kill switch ──────────────────────────────────────────────────────────

    @Test
    void killSwitchDisabledReturnsNoErrors() throws Exception {
        setField(validator, "validationEnabled", "disabled");

        final ValidationErrors errors = validator.validate(
                List.of(nhccsLine(offence.getId(), BOOKING_ID, List.of(prompt("weekCommencing", WC_DATE)))),
                hearing, Map.of());

        assertThat(isEmpty(errors), is(true));
        verify(httpClient, never()).execute(any());
    }

    @Test
    void killSwitchCheckIsCaseInsensitive() throws Exception {
        setField(validator, "validationEnabled", "DISABLED");

        final ValidationErrors errors = validator.validate(
                List.of(nhccsLine(offence.getId(), BOOKING_ID, List.of(prompt("weekCommencing", WC_DATE)))),
                hearing, Map.of());

        assertThat(isEmpty(errors), is(true));
        verify(httpClient, never()).execute(any());
    }

    // ── re-share skip: SHARED / UNLISTED / SURPLUS ───────────────────────────

    @Test
    void sharedBookingIsSkippedOnReShare() throws Exception {
        final ValidationErrors errors = validator.validate(
                List.of(nhccsLine(offence.getId(), BOOKING_ID, List.of(prompt("weekCommencing", WC_DATE)))),
                hearing, Map.of(BOOKING_ID, "SHARED"));

        assertThat(isEmpty(errors), is(true));
        verify(httpClient, never()).execute(any());
    }

    @Test
    void unlistedBookingIsSkippedOnReShare() throws Exception {
        final ValidationErrors errors = validator.validate(
                List.of(nhccsLine(offence.getId(), BOOKING_ID, List.of(prompt("weekCommencing", WC_DATE)))),
                hearing, Map.of(BOOKING_ID, "UNLISTED"));

        assertThat(isEmpty(errors), is(true));
        verify(httpClient, never()).execute(any());
    }

    @Test
    void surplusBookingIsSkippedOnReShare() throws Exception {
        final ValidationErrors errors = validator.validate(
                List.of(nhccsLine(offence.getId(), BOOKING_ID, List.of(prompt("weekCommencing", WC_DATE)))),
                hearing, Map.of(BOOKING_ID, "SURPLUS"));

        assertThat(isEmpty(errors), is(true));
        verify(httpClient, never()).execute(any());
    }

    @Test
    void reservedBookingIsNotSkippedAndGoesThrough() throws Exception {
        stubBookingOnly(200, wcBookingJson());

        final ValidationErrors errors = validator.validate(
                List.of(nhccsLine(offence.getId(), BOOKING_ID, List.of(
                        prompt("weekCommencing", WC_DATE),
                        prompt("HEST", "1 DAY")))),
                hearing, Map.of(BOOKING_ID, "RESERVED"));

        assertThat(isEmpty(errors), is(true));
    }

    // ── R1: WC_ONE_SESSION — booking holds more than one slot ────────────────

    @Test
    void blocksWhenBookingResolvesToMoreThanOneSlot() throws Exception {
        stubBookingOnly(200, """
                {"provisionalSlots":[
                  {"bookingId":"%s","courtScheduleId":"cs-a","sessionDate":"%s"},
                  {"bookingId":"%s","courtScheduleId":"cs-b","sessionDate":"%s"}
                ]}""".formatted(BOOKING_ID, WC_DATE, BOOKING_ID, WC_DATE));

        final ValidationErrors errors = validator.validate(
                List.of(nhccsLine(offence.getId(), BOOKING_ID, List.of(prompt("weekCommencing", WC_DATE)))),
                hearing, Map.of());

        assertFirstAffectedOffenceMessage(errors, WC_ONE_SESSION);
    }

    // ── R2b: WC_DATE_TYPE — fixedDate present alongside weekCommencing ────────

    @Test
    void blocksWhenWcLineAlsoCarriesFixedDatePrompt() throws Exception {
        stubBookingOnly(200, wcBookingJson());

        final ValidationErrors errors = validator.validate(
                List.of(nhccsLine(offence.getId(), BOOKING_ID, List.of(
                        prompt("weekCommencing", WC_DATE),
                        prompt("fixedDate", WC_DATE)))),
                hearing, Map.of());

        assertFirstAffectedOffenceMessage(errors, WC_DATE_TYPE);
    }

    // ── R2c: WC_DATE_TYPE — HDATE present alongside weekCommencing ────────────

    @Test
    void blocksWhenWcLineAlsoCarriesHdatePrompt() throws Exception {
        stubBookingOnly(200, wcBookingJson());

        final ValidationErrors errors = validator.validate(
                List.of(nhccsLine(offence.getId(), BOOKING_ID, List.of(
                        prompt("weekCommencing", WC_DATE),
                        prompt("HDATE", "17/11/2025")))),
                hearing, Map.of());

        assertFirstAffectedOffenceMessage(errors, WC_DATE_TYPE);
    }

    // ── R3: WC_WEEK_MISMATCH — weekCommencing date does not match slot sessionDate

    @Test
    void blocksWhenWcDateDoesNotMatchSlotSessionDate() throws Exception {
        stubBookingOnly(200, wcBookingJsonWithDate("2025-11-24")); // different week from WC_DATE

        final ValidationErrors errors = validator.validate(
                List.of(nhccsLine(offence.getId(), BOOKING_ID, List.of(prompt("weekCommencing", WC_DATE)))),
                hearing, Map.of());

        assertFirstAffectedOffenceMessage(errors, WC_WEEK_MISMATCH);
    }

    @Test
    void acceptsWcDateInSlashFormatMatchingSlotSessionDate() throws Exception {
        stubBookingOnly(200, wcBookingJson()); // sessionDate = "2025-11-17"

        final ValidationErrors errors = validator.validate(
                List.of(nhccsLine(offence.getId(), BOOKING_ID, List.of(
                        prompt("weekCommencing", "17/11/2025"), // dd/MM/yyyy equivalent of "2025-11-17"
                        prompt("HEST", "1 DAY")))),
                hearing, Map.of());

        assertThat(isEmpty(errors), is(true));
    }

    // ── R4: WC_DURATION — HEST exceeds 1440 minutes ─────────────────────────

    @Test
    void blocksWhenHestExceeds1440() throws Exception {
        stubBookingOnly(200, wcBookingJson());

        final ValidationErrors errors = validator.validate(
                List.of(nhccsLine(offence.getId(), BOOKING_ID, List.of(
                        prompt("weekCommencing", WC_DATE),
                        prompt("HEST", "4 DAYS, 1 HOUR")))), // 1440 + 60 = 1500
                hearing, Map.of());

        assertFirstAffectedOffenceMessage(errors, WC_DURATION);
    }

    @Test
    void passesWhenHestIsExactly1440() throws Exception {
        stubBookingOnly(200, wcBookingJson());

        final ValidationErrors errors = validator.validate(
                List.of(nhccsLine(offence.getId(), BOOKING_ID, List.of(
                        prompt("weekCommencing", WC_DATE),
                        prompt("HEST", "4 DAYS")))), // exactly 1440 — boundary passes
                hearing, Map.of());

        assertThat(isEmpty(errors), is(true));
    }

    @Test
    void blocksAt1441Minutes() throws Exception {
        stubBookingOnly(200, wcBookingJson());

        final ValidationErrors errors = validator.validate(
                List.of(nhccsLine(offence.getId(), BOOKING_ID, List.of(
                        prompt("weekCommencing", WC_DATE),
                        prompt("HEST", "4 DAYS, 1 MINUTE")))), // 1441
                hearing, Map.of());

        assertFirstAffectedOffenceMessage(errors, WC_DURATION);
    }

    // ── fail-closed: WC_LOOKUP_FAILED ────────────────────────────────────────

    @Test
    void blocksWhenBookingEndpointReturnsNon200() throws Exception {
        stubBookingOnly(503, "");

        final ValidationErrors errors = validator.validate(
                List.of(nhccsLine(offence.getId(), BOOKING_ID, List.of(prompt("weekCommencing", WC_DATE)))),
                hearing, Map.of());

        assertFirstAffectedOffenceMessage(errors, WC_LOOKUP_FAILED);
    }

    @Test
    void blocksWhenBookingEndpointThrowsIoException() throws Exception {
        when(httpClient.execute(any(HttpGet.class))).thenThrow(new IOException("Connection refused"));

        final ValidationErrors errors = validator.validate(
                List.of(nhccsLine(offence.getId(), BOOKING_ID, List.of(prompt("weekCommencing", WC_DATE)))),
                hearing, Map.of());

        assertFirstAffectedOffenceMessage(errors, WC_LOOKUP_FAILED);
    }

    @Test
    void blocksWhenBookingResolvesToNoProvisionalSlots() throws Exception {
        stubBookingOnly(200, "{\"provisionalSlots\":[]}");

        final ValidationErrors errors = validator.validate(
                List.of(nhccsLine(offence.getId(), BOOKING_ID, List.of(prompt("weekCommencing", WC_DATE)))),
                hearing, Map.of());

        assertFirstAffectedOffenceMessage(errors, WC_LOOKUP_FAILED);
    }

    // ── offence title populated from hearing ─────────────────────────────────

    @Test
    void populatesOffenceTitleFromHearingOnBlockedLine() throws Exception {
        stubBookingOnly(200, wcBookingJson());

        // R2b (fixedDate alongside weekCommencing) triggers the error
        final ValidationErrors errors = validator.validate(
                List.of(nhccsLine(offence.getId(), BOOKING_ID, List.of(
                        prompt("weekCommencing", WC_DATE),
                        prompt("fixedDate", WC_DATE)))),
                hearing, Map.of());

        assertThat(errors.getValidationIssues(), hasSize(1));
        final var affectedOffence = errors.getValidationIssues().get(0).getAffectedOffences().get(0);
        assertThat(affectedOffence.getOffenceId(), is(offence.getId().toString()));
        assertThat(affectedOffence.getOffenceTitle(), is(offence.getOffenceTitle()));
    }

    // ── multiple lines sharing one booking ───────────────────────────────────

    @Test
    void multipleLinesOnSameBookingBothReportedUnderOneError() throws Exception {
        stubBookingOnly(200, wcBookingJson());
        final UUID otherOffenceId = randomUUID();

        // Both lines carry weekCommencing + fixedDate → R2b fires for the first line
        final ValidationErrors errors = validator.validate(
                List.of(
                        nhccsLine(offence.getId(), BOOKING_ID, List.of(
                                prompt("weekCommencing", WC_DATE), prompt("fixedDate", WC_DATE))),
                        nhccsLine(otherOffenceId, BOOKING_ID, List.of(
                                prompt("weekCommencing", WC_DATE), prompt("fixedDate", WC_DATE)))),
                hearing, Map.of());

        assertThat(errors.getValidationIssues(), hasSize(1));
        assertThat(errors.getValidationIssues().get(0).getAffectedOffences(), hasSize(2));
    }

    // ── ValidationIssue metadata ─────────────────────────────────────────────

    @Test
    void issueCarriesCorrectRuleIdAndSeverity() throws Exception {
        stubBookingOnly(200, wcBookingJson());

        // R2b (fixedDate alongside weekCommencing) triggers the error
        final ValidationErrors errors = validator.validate(
                List.of(nhccsLine(offence.getId(), BOOKING_ID, List.of(
                        prompt("weekCommencing", WC_DATE),
                        prompt("fixedDate", WC_DATE)))),
                hearing, Map.of());

        final ValidationIssue issue = errors.getValidationIssues().get(0);
        assertThat(issue.getRuleId(), is(RULE_ID));
        assertThat(issue.getSeverity(), is(ValidationIssue.SeverityEnum.ERROR));
        assertThat(issue.getValidationLevel(), is(ValidationIssue.ValidationLevelEnum.OFFENCE));
        assertThat(errors.getErrorMessages(), is(empty()));
    }

    // ── happy path: all rules pass ───────────────────────────────────────────

    @Test
    void noErrorsWhenAllRulesPass() throws Exception {
        stubBookingOnly(200, wcBookingJson());

        final ValidationErrors errors = validator.validate(
                List.of(nhccsLine(offence.getId(), BOOKING_ID, List.of(
                        prompt("weekCommencing", WC_DATE),
                        prompt("HEST", "2 DAYS")))),
                hearing, Map.of());

        assertThat(isEmpty(errors), is(true));
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private void stubBookingOnly(final int status, final String body) throws IOException {
        final HttpResponse response = httpResponse(status, body);
        when(httpClient.execute(any(HttpGet.class))).thenReturn(response);
    }

    private HttpResponse httpResponse(final int status, final String body) throws IOException {
        final HttpResponse response = mock(HttpResponse.class);
        final StatusLine statusLine = mock(StatusLine.class);
        final HttpEntity entity = mock(HttpEntity.class);
        when(statusLine.getStatusCode()).thenReturn(status);
        when(response.getStatusLine()).thenReturn(statusLine);
        lenient().when(response.getEntity()).thenReturn(entity);
        lenient().when(entity.getContent()).thenReturn(
                new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8)));
        return response;
    }

    /** Booking JSON with sessionDate = WC_DATE ("2025-11-17"). */
    private String wcBookingJson() {
        return wcBookingJsonWithDate(WC_DATE);
    }

    /** Booking JSON with a specific sessionDate in the slot, used for R3 mismatch testing. */
    private String wcBookingJsonWithDate(final String sessionDate) {
        return """
                {"provisionalSlots":[{"bookingId":"%s","courtScheduleId":"%s","sessionDate":"%s"}]}
                """.formatted(BOOKING_ID, SCHEDULE_ID, sessionDate);
    }

    private static SharedResultsCommandResultLineV2 nhccsLine(
            final UUID offenceId,
            final String bookingId,
            final List<SharedResultsCommandPrompt> extraPrompts) {
        final List<SharedResultsCommandPrompt> prompts = new ArrayList<>(extraPrompts);
        if (bookingId != null) {
            prompts.add(prompt("bookingReference", bookingId));
        }
        return SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withResultLineId(randomUUID())
                .withResultDefinitionId(NHCCS_DEF_ID)
                .withShortCode("NHCCS")
                .withOffenceId(offenceId)
                .withPrompts(prompts)
                .build();
    }

    private static SharedResultsCommandResultLineV2 nonNhccsLine(final UUID offenceId) {
        return SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withResultLineId(randomUUID())
                .withResultDefinitionId(randomUUID())
                .withOffenceId(offenceId)
                .withPrompts(List.of())
                .build();
    }

    private static SharedResultsCommandPrompt prompt(final String ref, final String value) {
        return new SharedResultsCommandPrompt(randomUUID(), ref, null, value, null, null, ref);
    }

    private static void assertFirstAffectedOffenceMessage(final ValidationErrors errors, final String expected) {
        assertThat(errors.getValidationIssues(), hasSize(1));
        assertThat(errors.getValidationIssues().get(0).getAffectedOffences(), hasSize(1));
        assertThat(errors.getValidationIssues().get(0).getAffectedOffences().get(0).getMessage(), is(expected));
    }
}
