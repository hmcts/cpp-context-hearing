package uk.gov.moj.cpp.hearing.utils;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.getAllServeEvents;
import static com.github.tomakehurst.wiremock.client.WireMock.matching;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static io.restassured.path.json.JsonPath.from;
import static org.apache.http.HttpStatus.SC_OK;

import uk.gov.moj.cpp.hearing.test.ResultsValidatorContract;
import uk.gov.moj.cpp.hearing.test.ResultsValidatorResponses;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.atlassian.oai.validator.model.SimpleRequest;
import com.atlassian.oai.validator.model.SimpleResponse;
import com.github.tomakehurst.wiremock.stubbing.ServeEvent;
import io.restassured.path.json.JsonPath;

public class ResultsValidatorStub {

    private static final String CONTEXT = "/results-validator";
    private static final String VALIDATE_PATH = CONTEXT + ResultsValidatorContract.PATH;

    public static void stubResultsValidatorValidate() {
        stubFor(post(urlPathEqualTo(VALIDATE_PATH))
                .withHeader("CJSCPPUID", matching(".+"))
                .willReturn(aResponse()
                        .withStatus(SC_OK)
                        .withHeader("Content-Type", "application/json")
                        .withBody(ResultsValidatorResponses.VALID)));
    }

    public static void stubResultsValidatorValidateWithErrors() {
        stubFor(post(urlPathEqualTo(VALIDATE_PATH))
                .withHeader("CJSCPPUID", matching(".+"))
                .willReturn(aResponse()
                        .withStatus(SC_OK)
                        .withHeader("Content-Type", "application/json")
                        .withBody(ResultsValidatorResponses.INVALID)));
    }

    public static Set<UUID> existingExchangeIds() {
        return getAllServeEvents().stream().map(ServeEvent::getId).collect(Collectors.toSet());
    }

    public static List<JsonPath> capturedValidationRequests(final Set<UUID> previous) {
        return getAllServeEvents().stream()
                .filter(event -> !previous.contains(event.getId()))
                .filter(event -> event.getRequest().getUrl().startsWith(CONTEXT + "/"))
                .map(ResultsValidatorStub::validateExchange)
                .toList();
    }

    private static JsonPath validateExchange(final ServeEvent event) {
        final var request = event.getRequest();
        final var response = event.getResponse();
        final String path = request.getUrl().substring(CONTEXT.length());
        if (!ResultsValidatorContract.PATH.equals(path)) {
            throw new AssertionError("Unexpected Results Validator URL: " + path);
        }
        final var sent = new SimpleRequest.Builder(request.getMethod().getName(), path)
                .withBody(request.getBodyAsString());
        request.getHeaders().all().forEach(header -> sent.withHeader(header.key(), header.values()));
        final var received = SimpleResponse.Builder.status(response.getStatus()).withBody(response.getBodyAsString());
        response.getHeaders().all().forEach(header -> received.withHeader(header.key(), header.values()));
        ResultsValidatorContract.assertValid(sent.build(), received.build());
        return from(request.getBodyAsString());
    }
}
