package uk.gov.moj.cpp.hearing.command.handler.service.validation;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uk.gov.justice.services.test.utils.core.reflection.ReflectionUtil.setField;

import uk.gov.justice.core.courts.Defendant;
import uk.gov.justice.core.courts.Hearing;
import uk.gov.justice.core.courts.JurisdictionType;
import uk.gov.justice.core.courts.Offence;
import uk.gov.justice.core.courts.ProsecutionCase;
import uk.gov.justice.services.common.converter.jackson.ObjectMapperProducer;
import uk.gov.justice.services.core.featurecontrol.FeatureControlGuard;
import uk.gov.moj.cpp.hearing.command.result.ShareDaysResultsCommand;
import uk.gov.moj.cpp.hearing.command.result.SharedResultsCommandResultLineV2;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.DraftValidationRequest;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.DraftValidationResponse;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.ValidationIssue;
import uk.gov.moj.cpp.hearing.test.ResultsValidatorContract;
import uk.gov.moj.cpp.hearing.test.ResultsValidatorResponses;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.atlassian.oai.validator.model.SimpleRequest;
import com.atlassian.oai.validator.model.SimpleResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.http.HttpEntity;
import org.apache.http.HttpResponse;
import org.apache.http.StatusLine;
import org.apache.http.client.HttpClient;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.util.EntityUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ResultsValidationClientTest {

    @InjectMocks
    private ResultsValidationClient resultsValidationClient;

    @Mock
    private HttpClient httpClient;

    @Mock
    private FeatureControlGuard featureControlGuard;

    private final ObjectMapper objectMapper = new ObjectMapperProducer().objectMapper();

    @BeforeEach
    void setUp() {
        setField(resultsValidationClient, "objectMapper", objectMapper);
        setField(resultsValidationClient, "validationUrl", "http://localhost:8082/api/validation/validate");
        setField(resultsValidationClient, "enabled", "true");
        setField(resultsValidationClient, "timeoutMs", "5000");
        lenient().when(featureControlGuard.isFeatureEnabled("ResultsValidation")).thenReturn(true);
    }

    @Test
    void shouldSendMappedResultsAndReadValidDecision() throws Exception {
        assertContract(ResultsValidatorResponses.VALID, true);
    }

    @Test
    void shouldSendMappedResultsAndReadInvalidDecision() throws Exception {
        assertContract(ResultsValidatorResponses.INVALID, false);
    }

    private void assertContract(final String body, final boolean expectedDecision) throws Exception {
        final UUID defendantId = UUID.randomUUID();
        final UUID offenceId = UUID.randomUUID();
        final Offence offence = Offence.offence().withId(offenceId).withOffenceCode("TH68001")
                .withOffenceTitle("Theft").withOrderIndex(1).build();
        final Defendant defendant = Defendant.defendant().withId(defendantId).withOffences(List.of(offence)).build();
        final ProsecutionCase prosecutionCase = ProsecutionCase.prosecutionCase().withId(UUID.randomUUID())
                .withDefendants(List.of(defendant)).build();
        final Hearing hearing = Hearing.hearing().withJurisdictionType(JurisdictionType.MAGISTRATES)
                .withProsecutionCases(List.of(prosecutionCase)).build();
        final var line = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withResultLineId(UUID.randomUUID()).withShortCode("IMP").withResultLabel("Imprisonment")
                .withDefendantId(defendantId).withOffenceId(offenceId).build();
        final var command = ShareDaysResultsCommand.shareResultsCommand()
                .setHearingId(UUID.randomUUID()).setResultLines(List.of(line));
        command.setHearingDay(LocalDate.of(2026, 3, 16));
        final var request = new ValidationRequestMapper().toValidationRequest(command, hearing);
        mockHttpResponse(200, body);

        final var result = resultsValidationClient.validate(request, "user-123");

        // Assert outside the client's fail-open exception handler.
        final var captor = ArgumentCaptor.forClass(HttpPost.class);
        verify(httpClient).execute(captor.capture());
        final HttpPost post = captor.getValue();
        final var sent = new SimpleRequest.Builder(post.getMethod(), post.getURI().getRawPath())
                .withContentType(post.getEntity().getContentType().getValue())
                .withBody(EntityUtils.toString(post.getEntity()));
        for (final var header : post.getAllHeaders()) {
            sent.withHeader(header.getName(), header.getValue());
        }
        ResultsValidatorContract.assertValid(sent.build(), SimpleResponse.Builder.status(200)
                .withContentType("application/json").withBody(body).build());
        assertThat(result.getIsValid(), is(expectedDecision));
        assertThat(result.getMode(), is("advisory"));
    }

    @Test
    void shouldReturnValidResponseWhenServiceReturns200WithNoErrors() throws Exception {
        final String responseJson = """
                {"validationId":"abc","isValid":true,"errors":{"errorMessages":[],"validationIssues":[]},"warnings":[],"rulesEvaluated":["DR-SENT-002"],"processingTimeMs":10}
                """;
        mockHttpResponse(200, responseJson);

        final DraftValidationResponse response = resultsValidationClient.validate(buildRequest(), "user-123");

        assertThat(response.getIsValid(), is(true));
    }

    @Test
    void shouldReturnErrorsWhenServiceReturns200WithErrors() throws Exception {
        final String responseJson = """
                {"validationId":"abc","isValid":false,"errors":{"errorMessages":["Missing info"],"validationIssues":[{"ruleId":"DR-SENT-002","severity":"ERROR","affectedResultCodes":[],"affectedOffences":[{"offenceId":"off-1","offenceTitle":"Offence 1","message":"Missing info"}],"affectedDefendants":[],"validationLevel":"OFFENCE"}]},"warnings":[],"rulesEvaluated":["DR-SENT-002"],"processingTimeMs":10}
                """;
        mockHttpResponse(200, responseJson);

        final DraftValidationResponse response = resultsValidationClient.validate(buildRequest(), "user-123");

        assertThat(response.getIsValid(), is(false));
        assertThat(response.getErrors().getValidationIssues(), hasSize(1));
        final ValidationIssue issue = response.getErrors().getValidationIssues().get(0);
        assertThat(issue.getRuleId(), is("DR-SENT-002"));
        assertThat(issue.getSeverity(), is(ValidationIssue.SeverityEnum.ERROR));
        assertThat(issue.getValidationLevel(), is(ValidationIssue.ValidationLevelEnum.OFFENCE));
        assertThat(issue.getAffectedOffences().get(0).getOffenceId(), is("off-1"));
        assertThat(issue.getAffectedOffences().get(0).getMessage(), is("Missing info"));
    }

    @Test
    void shouldReturnNoErrorsWhenServiceReturns200WithWarningsOnly() throws Exception {
        final String responseJson = """
                {"validationId":"abc","isValid":true,"errors":{"errorMessages":[],"validationIssues":[]},"warnings":[{"ruleId":"DR-SENT-002","severity":"WARNING","affectedResultCodes":[],"affectedOffences":[],"affectedDefendants":[{"defendantId":"def-1","message":"Both concurrent and consecutive"}],"validationLevel":"DEFENDANT"}],"rulesEvaluated":["DR-SENT-002"],"processingTimeMs":10}
                """;
        mockHttpResponse(200, responseJson);

        final DraftValidationResponse response = resultsValidationClient.validate(buildRequest(), "user-123");

        assertThat(response.getIsValid(), is(true));
        assertThat(response.getWarnings(), hasSize(1));
        assertThat(response.getWarnings().get(0).getSeverity(), is(ValidationIssue.SeverityEnum.WARNING));
        assertThat(response.getWarnings().get(0).getAffectedDefendants().get(0).getDefendantId(), is("def-1"));
    }

    @Test
    void shouldReturnPassThroughWhenServiceThrowsIOException() throws Exception {
        when(httpClient.execute(any(HttpPost.class))).thenThrow(new IOException("Connection refused"));

        final DraftValidationResponse response = resultsValidationClient.validate(buildRequest(), "user-123");

        assertThat(response.getIsValid(), is(true));
        assertThat(response.getErrors().getValidationIssues(), is(empty()));
    }

    @Test
    void shouldReturnPassThroughWhenServiceReturnsNon200Status() throws Exception {
        final HttpResponse httpResponse = mock(HttpResponse.class);
        final StatusLine statusLine = mock(StatusLine.class);

        when(statusLine.getStatusCode()).thenReturn(500);
        when(httpResponse.getStatusLine()).thenReturn(statusLine);
        when(httpClient.execute(any(HttpPost.class))).thenReturn(httpResponse);

        final DraftValidationResponse response = resultsValidationClient.validate(buildRequest(), "user-123");

        assertThat(response.getIsValid(), is(true));
    }

    @Test
    void shouldReadAndConsumeErrorBodyAndReturnPassThroughWhenServiceReturns400() throws Exception {
        final String errorBody = """
                {"status":400,"errors":[{"field":"defendants[0].firstName","message":"must not be null"}]}
                """;
        final HttpEntity entity = mockHttpResponse(400, errorBody);

        final DraftValidationResponse response = resultsValidationClient.validate(buildRequest(), "user-123");

        assertThat(response.getIsValid(), is(true));
        assertThat(response.getMode(), is("pass-through"));
        verify(entity, atLeastOnce()).getContent();
    }

    @Test
    void shouldReturnPassThroughWhenErrorBodyCannotBeRead() throws Exception {
        final HttpEntity entity = mockHttpResponse(400, "");
        when(entity.getContent()).thenThrow(new IOException("stream closed"));

        final DraftValidationResponse response = resultsValidationClient.validate(buildRequest(), "user-123");

        assertThat(response.getIsValid(), is(true));
        assertThat(response.getMode(), is("pass-through"));
    }

    @Test
    void shouldReturnPassThroughWhenErrorBodyIsLargerThanLogLimit() throws Exception {
        mockHttpResponse(400, "x".repeat(10_000));

        final DraftValidationResponse response = resultsValidationClient.validate(buildRequest(), "user-123");

        assertThat(response.getIsValid(), is(true));
    }

    @Test
    void shouldReturnPassThroughWithoutHttpCallWhenDisabled() throws Exception {
        setField(resultsValidationClient, "enabled", "false");

        final DraftValidationResponse response = resultsValidationClient.validate(buildRequest(), "user-123");

        assertThat(response.getIsValid(), is(true));
        verify(httpClient, never()).execute(any());
    }

    @Test
    void toggle_off_returns_passThrough_without_http_call() throws Exception {
        when(featureControlGuard.isFeatureEnabled("ResultsValidation")).thenReturn(false);

        final DraftValidationResponse response = resultsValidationClient.validate(buildRequest(), "user-123");

        assertThat(response.getIsValid(), is(true));
        verify(httpClient, never()).execute(any());
    }

    @Test
    void toggle_on_invokes_http_client() throws Exception {
        final String responseJson = """
                {"validationId":"abc","isValid":true,"errors":{"errorMessages":[],"validationIssues":[]},"warnings":[],"rulesEvaluated":["DR-SENT-002"],"processingTimeMs":10}
                """;
        mockHttpResponse(200, responseJson);

        final DraftValidationResponse response = resultsValidationClient.validate(buildRequest(), "user-123");

        assertThat(response.getIsValid(), is(true));
        verify(httpClient).execute(any(HttpPost.class));
    }

    @Test
    void toggle_lookup_failure_falls_open_and_invokes_http_client() throws Exception {
        when(featureControlGuard.isFeatureEnabled("ResultsValidation")).thenThrow(new RuntimeException("feature store unavailable"));
        final String responseJson = """
                {"validationId":"abc","isValid":true,"errors":{"errorMessages":[],"validationIssues":[]},"warnings":[],"rulesEvaluated":["DR-SENT-002"],"processingTimeMs":10}
                """;
        mockHttpResponse(200, responseJson);

        final DraftValidationResponse response = resultsValidationClient.validate(buildRequest(), "user-123");

        assertThat(response.getIsValid(), is(true));
        verify(httpClient).execute(any(HttpPost.class));
    }

    @Test
    void existing_static_disabled_path_still_short_circuits() throws Exception {
        setField(resultsValidationClient, "enabled", "false");

        final DraftValidationResponse response = resultsValidationClient.validate(buildRequest(), "user-123");

        assertThat(response.getIsValid(), is(true));
        verify(httpClient, never()).execute(any());
    }

    @Test
    void isShareBlockingEnabled_falseWhenBlank() {
        setField(resultsValidationClient, "shareBlocking", "");

        assertThat(resultsValidationClient.isShareBlockingEnabled(), is(false));
    }

    @Test
    void isShareBlockingEnabled_falseWhenDisabled() {
        setField(resultsValidationClient, "shareBlocking", "disabled");

        assertThat(resultsValidationClient.isShareBlockingEnabled(), is(false));
    }

    @Test
    void isShareBlockingEnabled_trueWhenEnabled() {
        setField(resultsValidationClient, "shareBlocking", "enabled");

        assertThat(resultsValidationClient.isShareBlockingEnabled(), is(true));
    }

    @Test
    void isShareBlockingEnabled_trueWhenEnabledIgnoringCaseAndWhitespace() {
        setField(resultsValidationClient, "shareBlocking", "  ENABLED  ");

        assertThat(resultsValidationClient.isShareBlockingEnabled(), is(true));
    }

    private HttpEntity mockHttpResponse(final int statusCode, final String body) throws IOException {
        final HttpResponse httpResponse = mock(HttpResponse.class);
        final StatusLine statusLine = mock(StatusLine.class);
        final HttpEntity entity = mock(HttpEntity.class);

        when(statusLine.getStatusCode()).thenReturn(statusCode);
        when(httpResponse.getStatusLine()).thenReturn(statusLine);
        when(httpResponse.getEntity()).thenReturn(entity);
        when(entity.getContent()).thenReturn(new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8)));
        when(httpClient.execute(any(HttpPost.class))).thenReturn(httpResponse);
        return entity;
    }

    private DraftValidationRequest buildRequest() {
        return new DraftValidationRequest()
                .hearingId("hearing-1")
                .hearingDay(LocalDate.of(2026, 3, 16))
                .courtType(DraftValidationRequest.CourtTypeEnum.MAGISTRATES)
                .resultLines(List.of())
                .offences(List.of())
                .defendants(List.of());
    }
}
