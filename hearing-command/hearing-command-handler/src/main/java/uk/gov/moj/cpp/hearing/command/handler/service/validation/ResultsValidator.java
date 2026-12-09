package uk.gov.moj.cpp.hearing.command.handler.service.validation;

import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.DraftValidationRequest;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.DraftValidationResponse;

public interface ResultsValidator {

    DraftValidationResponse validate(DraftValidationRequest request, String userId);

    /**
     * Whether a validation failure should block the share.
     * Driven by the JNDI env-entry {@code resultsvalidator.share.blocking}:
     * {@code enabled} blocks; absent or {@code disabled} means log-only.
     */
    boolean isShareBlockingEnabled();

    /**
     * Whether {@link #validate} will actually call the validator: the {@code ResultsValidation}
     * feature toggle is on (a toggle lookup failure counts as on, fail-open) and the JNDI
     * env-entry {@code resultsvalidator.enabled} is {@code true}. Lets callers skip work that only
     * feeds the validator (e.g. the electronic monitoring status lookup) when it will not run.
     */
    boolean isValidationEnabled();
}
