package uk.gov.moj.cpp.hearing.utils;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.findAll;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static java.util.UUID.randomUUID;
import static org.apache.http.HttpStatus.SC_OK;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import com.github.tomakehurst.wiremock.verification.LoggedRequest;

/**
 * Stubs the results context query {@code results.get-defendants-tracking-status}, used by the
 * hearing command handler to set {@code hasActiveElectronicMonitoring} on the results-validator
 * request at share time (CRA-38, DR-EMON-017).
 */
public class ResultsTrackingStatusStub {

    private static final String TRACKING_STATUS_PATH = "/results-service/query/api/rest/results/defendants";
    private static final String MEDIA_TYPE = "application/vnd.results.get-defendants-tracking-status+json";

    private ResultsTrackingStatusStub() {
    }

    /**
     * Electronic monitoring is active on each of {@code offenceIds} for {@code defendantId} and was
     * last modified well before any hearing day used by the ITs, so the offences count as EM-flagged
     * (when they are in scope, i.e. on a prosecution case).
     */
    public static void stubActiveElectronicMonitoring(final UUID defendantId, final UUID... offenceIds) {
        final String trackingStatuses = Arrays.stream(offenceIds)
                .map(offenceId -> "{"
                        + "\"offenceId\":\"" + offenceId + "\","
                        + "\"emStatus\":true,"
                        + "\"emLastModifiedTime\":\"2020-01-01T10:00:00.000Z\","
                        + "\"woaStatus\":false}")
                .collect(Collectors.joining(","));
        stubFor(get(urlPathEqualTo(TRACKING_STATUS_PATH))
                .willReturn(aResponse()
                        .withStatus(SC_OK)
                        .withHeader("CPPID", randomUUID().toString())
                        .withHeader("Content-Type", MEDIA_TYPE)
                        .withBody("{\"defendants\":[{"
                                + "\"defendantId\":\"" + defendantId + "\","
                                + "\"trackingStatus\":[" + trackingStatuses + "]}]}")));
    }

    /** {@code defendantIds} query parameter of every tracking-status request received. */
    public static List<String> capturedTrackingStatusDefendantIds() {
        final List<LoggedRequest> requests = findAll(getRequestedFor(urlPathEqualTo(TRACKING_STATUS_PATH)));
        return requests.stream()
                .map(request -> request.queryParameter("defendantIds").firstValue())
                .collect(Collectors.toList());
    }
}
