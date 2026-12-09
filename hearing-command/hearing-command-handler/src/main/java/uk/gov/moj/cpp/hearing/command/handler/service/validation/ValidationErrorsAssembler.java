package uk.gov.moj.cpp.hearing.command.handler.service.validation;

import uk.gov.justice.core.courts.Hearing;
import uk.gov.moj.cpp.hearing.command.result.SharedResultsCommandResultLineV2;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.AffectedDefendant;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.AffectedOffence;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.ValidationErrors;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.ValidationIssue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Shared static helpers for assembling {@link ValidationErrors} from per-booking blocked maps.
 * Extracted from {@link SessionAvailabilityValidator} and {@link WeekCommencingBookingValidator}
 * to prevent the two from drifting apart.
 */
public class ValidationErrorsAssembler {

    private ValidationErrorsAssembler() {}

    public static ValidationErrors toValidationErrors(
            final Map<String, List<SharedResultsCommandResultLineV2>> linesByBooking,
            final Map<String, String> blocked,
            final Map<String, String> offenceTitles,
            final String ruleId) {
        final Map<String, AffectedOffence> offences = new LinkedHashMap<>();
        final Map<String, AffectedDefendant> defendants = new LinkedHashMap<>();
        final Set<String> offenceCodes = new LinkedHashSet<>();
        final Set<String> defendantCodes = new LinkedHashSet<>();
        final Set<String> errorMessages = new LinkedHashSet<>();

        blocked.forEach((bookingId, message) -> linesByBooking.get(bookingId).forEach(line -> {
            if (line.getOffenceId() != null) {
                final String offenceId = line.getOffenceId().toString();
                offences.putIfAbsent(offenceId, new AffectedOffence()
                        .offenceId(offenceId)
                        .offenceTitle(offenceTitles.get(offenceId))
                        .message(message));
                addIfPresent(offenceCodes, line.getShortCode());
            } else if (line.getDefendantId() != null) {
                final String defendantId = line.getDefendantId().toString();
                defendants.putIfAbsent(defendantId, new AffectedDefendant()
                        .defendantId(defendantId).message(message));
                addIfPresent(defendantCodes, line.getShortCode());
            } else {
                errorMessages.add(message);
            }
        }));

        final List<ValidationIssue> issues = new ArrayList<>();
        if (!offences.isEmpty()) {
            issues.add(issue(ValidationIssue.ValidationLevelEnum.OFFENCE, offenceCodes, ruleId)
                    .affectedOffences(new ArrayList<>(offences.values())));
        }
        if (!defendants.isEmpty()) {
            issues.add(issue(ValidationIssue.ValidationLevelEnum.DEFENDANT, defendantCodes, ruleId)
                    .affectedDefendants(new ArrayList<>(defendants.values())));
        }
        return new ValidationErrors()
                .validationIssues(issues)
                .errorMessages(new ArrayList<>(errorMessages));
    }

    public static ValidationIssue issue(final ValidationIssue.ValidationLevelEnum level,
                                         final Set<String> resultCodes,
                                         final String ruleId) {
        return new ValidationIssue()
                .ruleId(ruleId)
                .severity(ValidationIssue.SeverityEnum.ERROR)
                .validationLevel(level)
                .affectedResultCodes(new ArrayList<>(resultCodes))
                .affectedOffences(new ArrayList<>())
                .affectedDefendants(new ArrayList<>());
    }

    public static void addIfPresent(final Set<String> codes, final String code) {
        if (code != null) {
            codes.add(code);
        }
    }

    public static Map<String, String> offenceTitles(final Hearing hearing) {
        final Map<String, String> titles = new HashMap<>();
        if (hearing == null || hearing.getProsecutionCases() == null) {
            return titles;
        }
        hearing.getProsecutionCases().stream()
                .filter(prosecutionCase -> prosecutionCase.getDefendants() != null)
                .flatMap(prosecutionCase -> prosecutionCase.getDefendants().stream())
                .filter(defendant -> defendant.getOffences() != null)
                .flatMap(defendant -> defendant.getOffences().stream())
                .filter(offence -> offence.getId() != null && offence.getOffenceTitle() != null)
                .forEach(offence -> titles.put(offence.getId().toString(), offence.getOffenceTitle()));
        return titles;
    }

    public static boolean isEmpty(final ValidationErrors errors) {
        return (errors.getValidationIssues() == null || errors.getValidationIssues().isEmpty()) && errors.getErrorMessages().isEmpty();
    }
}
