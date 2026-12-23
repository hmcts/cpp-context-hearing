package uk.gov.moj.cpp.hearing.command.handler.service.validation;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static uk.gov.moj.cpp.hearing.test.ResultsValidatorContract.PATH;
import static uk.gov.moj.cpp.hearing.test.ResultsValidatorContract.assertValid;

import com.atlassian.oai.validator.model.SimpleRequest;
import com.atlassian.oai.validator.model.SimpleResponse;
import org.junit.jupiter.api.Test;

class ResultsValidatorContractTest {

    private static final String REQUEST = """
            {"hearingId":"h","hearingDay":"2026-01-02","courtType":"MAGISTRATES",
             "defendants":[],"offences":[],"resultLines":[{"resultLineId":"r","shortCode":"IMP",
             "label":"Imprisonment","defendantId":"d","offenceId":"o","category":"F"}]}
            """;
    private static final String RESPONSE = """
            {"isValid":true,"errors":{"errorMessages":[],"validationIssues":[]}}
            """;

    @Test
    void acceptsDocumentedResponsesIncludingOpenErrorDetails() {
        assertValid(request(REQUEST), response(200, RESPONSE));
        assertValid(request(REQUEST), response(400, """
                {"error":"BAD_REQUEST","details":{"field":"hearingId"}}
                """));
    }

    @Test
    void rejectsRequestDrift() {
        rejectsRequest(REQUEST.replace("\"defendants\":[],", ""));
        rejectsRequest(REQUEST.replace("2026-01-02", "02/01/2026"));
        rejectsRequest(REQUEST.replace("\"F\"", "\"UNKNOWN\""));
        rejectsRequest(REQUEST.replace("\"IMP\"", "42"));
        rejectsRequest(REQUEST.replace("\"category\"", "\"unexpected\""));
    }

    @Test
    void rejectsResponseDrift() {
        rejectsResponse(200, "{}");
        rejectsResponse(200, RESPONSE.replace("true", "\"yes\""));
        rejectsResponse(200, RESPONSE.replace("validationIssues", "unexpected"));
        rejectsResponse(400, "{\"error\":42}");
        rejectsResponse(503, RESPONSE);
    }

    @Test
    void rejectsWrongMethodPathMediaTypeAndMissingUserHeader() {
        rejectsHttpRequest(new SimpleRequest.Builder("PUT", PATH).withContentType("application/json").withHeader("CJSCPPUID", "user"));
        rejectsHttpRequest(new SimpleRequest.Builder("POST", PATH + "/wrong").withContentType("application/json").withHeader("CJSCPPUID", "user"));
        rejectsHttpRequest(new SimpleRequest.Builder("POST", PATH).withContentType("text/plain").withHeader("CJSCPPUID", "user"));
        rejectsHttpRequest(new SimpleRequest.Builder("POST", PATH).withContentType("application/json"));
    }

    private void rejectsHttpRequest(final SimpleRequest.Builder builder) {
        assertThrows(AssertionError.class, () -> assertValid(builder.withBody(REQUEST).build(), response(200, RESPONSE)));
    }

    private void rejectsRequest(final String body) {
        assertThrows(AssertionError.class, () -> assertValid(request(body), response(200, RESPONSE)), body);
    }

    private void rejectsResponse(final int status, final String body) {
        assertThrows(AssertionError.class, () -> assertValid(request(REQUEST), response(status, body)), body);
    }

    private SimpleRequest request(final String body) {
        return new SimpleRequest.Builder("POST", PATH).withHeader("CJSCPPUID", "user")
                .withContentType("application/json").withBody(body).build();
    }

    private SimpleResponse response(final int status, final String body) {
        return SimpleResponse.Builder.status(status).withContentType("application/json").withBody(body).build();
    }
}
