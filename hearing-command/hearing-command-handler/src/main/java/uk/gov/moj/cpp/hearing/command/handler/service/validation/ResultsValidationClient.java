package uk.gov.moj.cpp.hearing.command.handler.service.validation;

import uk.gov.justice.core.courts.Hearing;
import uk.gov.justice.services.common.configuration.Value;
import uk.gov.justice.services.core.featurecontrol.FeatureControlGuard;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.DraftValidationRequest;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.DraftValidationResponse;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.ValidationErrors;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import javax.enterprise.context.ApplicationScoped;
import javax.inject.Inject;
import javax.ws.rs.core.Response;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.http.HttpEntity;
import org.apache.http.HttpResponse;
import org.apache.http.client.HttpClient;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.entity.ContentType;
import org.apache.http.entity.StringEntity;
import org.apache.http.util.EntityUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@ApplicationScoped
public class ResultsValidationClient implements ResultsValidator {

    private static final Logger LOGGER = LoggerFactory.getLogger(ResultsValidationClient.class);
    private static final String CJSCPPUID = "CJSCPPUID";
    private static final int MAX_LOGGED_ERROR_BODY_LENGTH = 2000;

    @Inject
    @Value(key = "resultsvalidator.base.url", defaultValue = "http://localhost:8080/results-validator/api/validation/validate")
    protected String validationUrl;

    @Inject
    @Value(key = "resultsvalidator.enabled", defaultValue = "true")
    protected String enabled;

    @Inject
    @Value(key = "resultsvalidator.timeout.ms", defaultValue = "5000")
    protected String timeoutMs;

    @Inject
    @Value(key = "resultsvalidator.share.blocking", defaultValue = "disabled")
    protected String shareBlocking;

    @Inject
    private ObjectMapper objectMapper;

    @Inject
    private HttpClient httpClient;

    @Inject
    private FeatureControlGuard featureControlGuard;

    @Inject
    private ElectronicMonitoringStatusService electronicMonitoringStatusService;

    public ResultsValidationClient() {
    }

    @Override
    public DraftValidationResponse validate(final DraftValidationRequest request, final Hearing hearing, final String userId) {
        if (!isValidationEnabled()) {
            return passThrough();
        }
        applyElectronicMonitoringStatus(request, hearing);

        try {
            final HttpPost httpPost = new HttpPost(validationUrl);
            httpPost.setEntity(new StringEntity(objectMapper.writeValueAsString(request), ContentType.APPLICATION_JSON));
            httpPost.addHeader(CJSCPPUID, userId);

            final HttpResponse httpResponse = httpClient.execute(httpPost);

            if (httpResponse.getStatusLine().getStatusCode() == Response.Status.OK.getStatusCode()) {
                try (final InputStream content = httpResponse.getEntity().getContent()) {
                    return objectMapper.readValue(content, DraftValidationResponse.class);
                }
            } else {
                final HttpEntity entity = httpResponse.getEntity();
                try {
                    LOGGER.error("Results validation service returned status {} for hearingId={}, proceeding with share (fail-open). Response body: {}",
                            httpResponse.getStatusLine().getStatusCode(), request.getHearingId(), readErrorBody(entity));
                } finally {
                    // The entity must always be consumed: an unconsumed body keeps the connection
                    // leased, so a run of 4xx/5xx responses exhausts the pool. Once that happens every
                    // later call blocks until the connection-request timeout and then fails open here —
                    // results would be shared with validation silently skipped.
                    EntityUtils.consumeQuietly(entity);
                }
                return passThrough();
            }
        } catch (final Exception ex) {
            LOGGER.error("Results validation service call failed, proceeding with share (fail-open)", ex);
            return passThrough();
        }
    }

    private boolean isValidationEnabled() {
        try {
            if (!featureControlGuard.isFeatureEnabled("ResultsValidation")) {
                LOGGER.debug("ResultsValidation feature toggle is OFF, skipping validation");
                return false;
            }
        } catch (final Exception ex) {
            LOGGER.warn("ResultsValidation feature toggle lookup failed, proceeding with validation (fail-open)", ex);
        }

        if (!"true".equalsIgnoreCase(enabled)) {
            LOGGER.debug("Results validation is disabled, proceeding with share");
            return false;
        }
        return true;
    }

    /**
     * Sets hasActiveElectronicMonitoring on the request (DR-EMON-017). Done here, after the single
     * enabled check, so the results lookup only runs when the validator is actually called. Timed
     * separately so a slow results context is not mistaken for a slow validator.
     */
    private void applyElectronicMonitoringStatus(final DraftValidationRequest request, final Hearing hearing) {
        final long start = System.currentTimeMillis();
        electronicMonitoringStatusService.applyTo(request, hearing);
        LOGGER.info("Electronic monitoring status lookup took {} ms for hearingId={}",
                System.currentTimeMillis() - start, request.getHearingId());
    }

    @Override
    public boolean isShareBlockingEnabled() {
        return "enabled".equalsIgnoreCase(shareBlocking.trim());
    }

    /**
     * Reads a non-200 response body for logging, so a 400 shows which request field the validator
     * rejected. Never throws: a failure to read the body must not affect the fail-open path.
     */
    private static String readErrorBody(final HttpEntity entity) {
        if (entity == null) {
            return "<none>";
        }
        try {
            final String body = EntityUtils.toString(entity, StandardCharsets.UTF_8);
            if (body == null || body.isBlank()) {
                return "<empty>";
            }
            return body.length() > MAX_LOGGED_ERROR_BODY_LENGTH
                    ? body.substring(0, MAX_LOGGED_ERROR_BODY_LENGTH) + "...<truncated>"
                    : body;
        } catch (final Exception ex) {
            return "<unreadable: " + ex.getClass().getSimpleName() + ">";
        }
    }

    /**
     * Builds a "pass-through" response used whenever validation is skipped or the validation service is
     * unreachable (fail-open): valid, no errors, no warnings.
     */
    private static DraftValidationResponse passThrough() {
        return new DraftValidationResponse()
                .mode("pass-through")
                .isValid(true)
                .rulesEvaluated(List.of())
                .errors(new ValidationErrors().errorMessages(List.of()).validationIssues(List.of()))
                .warnings(List.of());
    }
}
