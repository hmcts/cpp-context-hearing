package uk.gov.moj.cpp.hearing.command.handler.service.validation;

import uk.gov.justice.core.courts.Hearing;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.DraftValidationRequest;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.DraftValidationResponse;

public interface ResultsValidator {

    /**
     * Validates the draft results. {@code hearing} is the hearing the request was mapped from; it is
     * used to enrich the request (e.g. electronic monitoring status for its prosecution cases).
     */
    DraftValidationResponse validate(DraftValidationRequest request, Hearing hearing, String userId);

    /**
     * Whether a validation failure should block the share.
     * Driven by the JNDI env-entry {@code resultsvalidator.share.blocking}:
     * {@code enabled} blocks; absent or {@code disabled} means log-only.
     */
    boolean isShareBlockingEnabled();
}
