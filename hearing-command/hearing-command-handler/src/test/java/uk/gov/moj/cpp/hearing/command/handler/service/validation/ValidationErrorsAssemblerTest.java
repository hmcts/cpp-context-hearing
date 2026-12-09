package uk.gov.moj.cpp.hearing.command.handler.service.validation;

import static java.util.UUID.randomUUID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.InitiateHearingCommandTemplates.standardInitiateHearingTemplate;

import uk.gov.justice.core.courts.Hearing;
import uk.gov.justice.core.courts.Offence;
import uk.gov.moj.cpp.hearing.command.result.SharedResultsCommandResultLineV2;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.ValidationErrors;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.ValidationIssue;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class ValidationErrorsAssemblerTest {

    private static final String RULE = "TEST_RULE";

    // ── toValidationErrors ──────────────────────────────────────────────────

    @Test
    void toValidationErrors_producesOffenceIssueForLineWithOffenceId() {
        final UUID offenceId = randomUUID();
        final String bookingId = randomUUID().toString();
        final SharedResultsCommandResultLineV2 line = lineWithOffence(offenceId, "RES1");

        final Map<String, List<SharedResultsCommandResultLineV2>> byBooking = Map.of(bookingId, List.of(line));
        final Map<String, String> blocked = Map.of(bookingId, "Some message");
        final Map<String, String> titles = Map.of(offenceId.toString(), "Theft");

        final ValidationErrors result = ValidationErrorsAssembler.toValidationErrors(byBooking, blocked, titles, RULE);

        assertThat(result.getValidationIssues(), hasSize(1));
        final ValidationIssue issue = result.getValidationIssues().get(0);
        assertThat(issue.getRuleId(), is(RULE));
        assertThat(issue.getSeverity(), is(ValidationIssue.SeverityEnum.ERROR));
        assertThat(issue.getValidationLevel(), is(ValidationIssue.ValidationLevelEnum.OFFENCE));
        assertThat(issue.getAffectedResultCodes(), contains("RES1"));
        assertThat(issue.getAffectedOffences(), hasSize(1));
        assertThat(issue.getAffectedOffences().get(0).getOffenceId(), is(offenceId.toString()));
        assertThat(issue.getAffectedOffences().get(0).getOffenceTitle(), is("Theft"));
        assertThat(issue.getAffectedOffences().get(0).getMessage(), is("Some message"));
        assertThat(result.getErrorMessages(), empty());
    }

    @Test
    void toValidationErrors_producesDefendantIssueForLineWithDefendantIdOnly() {
        final UUID defendantId = randomUUID();
        final String bookingId = randomUUID().toString();
        final SharedResultsCommandResultLineV2 line = lineWithDefendant(defendantId, "RES2");

        final Map<String, List<SharedResultsCommandResultLineV2>> byBooking = Map.of(bookingId, List.of(line));
        final Map<String, String> blocked = Map.of(bookingId, "Defendant message");

        final ValidationErrors result = ValidationErrorsAssembler.toValidationErrors(byBooking, blocked, Map.of(), RULE);

        assertThat(result.getValidationIssues(), hasSize(1));
        final ValidationIssue issue = result.getValidationIssues().get(0);
        assertThat(issue.getValidationLevel(), is(ValidationIssue.ValidationLevelEnum.DEFENDANT));
        assertThat(issue.getAffectedResultCodes(), contains("RES2"));
        assertThat(issue.getAffectedDefendants(), hasSize(1));
        assertThat(issue.getAffectedDefendants().get(0).getDefendantId(), is(defendantId.toString()));
        assertThat(issue.getAffectedDefendants().get(0).getMessage(), is("Defendant message"));
        assertThat(result.getErrorMessages(), empty());
    }

    @Test
    void toValidationErrors_addsErrorMessageForLineWithNeitherOffenceNorDefendant() {
        final String bookingId = randomUUID().toString();
        final SharedResultsCommandResultLineV2 line = lineWithNeither();

        final Map<String, List<SharedResultsCommandResultLineV2>> byBooking = Map.of(bookingId, List.of(line));
        final Map<String, String> blocked = Map.of(bookingId, "Error msg");

        final ValidationErrors result = ValidationErrorsAssembler.toValidationErrors(byBooking, blocked, Map.of(), RULE);

        assertThat(result.getValidationIssues(), empty());
        assertThat(result.getErrorMessages(), contains("Error msg"));
    }

    @Test
    void toValidationErrors_deduplicatesOffenceAcrossMultipleBlockedBookings() {
        final UUID offenceId = randomUUID();
        final String booking1 = randomUUID().toString();
        final String booking2 = randomUUID().toString();
        final SharedResultsCommandResultLineV2 line1 = lineWithOffence(offenceId, "RES1");
        final SharedResultsCommandResultLineV2 line2 = lineWithOffence(offenceId, "RES2");

        final Map<String, List<SharedResultsCommandResultLineV2>> byBooking = new LinkedHashMap<>();
        byBooking.put(booking1, List.of(line1));
        byBooking.put(booking2, List.of(line2));
        final Map<String, String> blocked = new LinkedHashMap<>();
        blocked.put(booking1, "Msg1");
        blocked.put(booking2, "Msg2");

        final ValidationErrors result = ValidationErrorsAssembler.toValidationErrors(byBooking, blocked, Map.of(), RULE);

        // Same offence id: putIfAbsent keeps the first message
        assertThat(result.getValidationIssues().get(0).getAffectedOffences(), hasSize(1));
        assertThat(result.getValidationIssues().get(0).getAffectedOffences().get(0).getMessage(), is("Msg1"));
    }

    @Test
    void toValidationErrors_returnsEmptyWhenNothingIsBlocked() {
        final String bookingId = randomUUID().toString();
        final Map<String, List<SharedResultsCommandResultLineV2>> byBooking =
                Map.of(bookingId, List.of(lineWithOffence(randomUUID(), null)));

        final ValidationErrors result = ValidationErrorsAssembler.toValidationErrors(byBooking, Map.of(), Map.of(), RULE);

        assertThat(result.getValidationIssues(), empty());
        assertThat(result.getErrorMessages(), empty());
    }

    @Test
    void toValidationErrors_omitsNullShortCodesFromResultCodes() {
        final UUID offenceId = randomUUID();
        final String bookingId = randomUUID().toString();
        final SharedResultsCommandResultLineV2 line = lineWithOffence(offenceId, null);

        final ValidationErrors result = ValidationErrorsAssembler.toValidationErrors(
                Map.of(bookingId, List.of(line)), Map.of(bookingId, "Msg"), Map.of(), RULE);

        assertThat(result.getValidationIssues().get(0).getAffectedResultCodes(), empty());
    }

    // ── issue ───────────────────────────────────────────────────────────────

    @Test
    void issue_setsAllFieldsCorrectly() {
        final Set<String> codes = new LinkedHashSet<>(List.of("C1", "C2"));
        final ValidationIssue issue = ValidationErrorsAssembler.issue(
                ValidationIssue.ValidationLevelEnum.OFFENCE, codes, "MY_RULE");

        assertThat(issue.getRuleId(), is("MY_RULE"));
        assertThat(issue.getSeverity(), is(ValidationIssue.SeverityEnum.ERROR));
        assertThat(issue.getValidationLevel(), is(ValidationIssue.ValidationLevelEnum.OFFENCE));
        assertThat(issue.getAffectedResultCodes(), contains("C1", "C2"));
        assertThat(issue.getAffectedOffences(), empty());
        assertThat(issue.getAffectedDefendants(), empty());
    }

    // ── addIfPresent ─────────────────────────────────────────────────────────

    @Test
    void addIfPresent_addsNonNullCode() {
        final Set<String> codes = new LinkedHashSet<>();
        ValidationErrorsAssembler.addIfPresent(codes, "ABC");
        assertThat(codes, contains("ABC"));
    }

    @Test
    void addIfPresent_ignoresNull() {
        final Set<String> codes = new LinkedHashSet<>();
        ValidationErrorsAssembler.addIfPresent(codes, null);
        assertThat(codes, empty());
    }

    // ── offenceTitles ─────────────────────────────────────────────────────────

    @Test
    void offenceTitles_returnsEmptyMapForNullHearing() {
        assertThat(ValidationErrorsAssembler.offenceTitles(null).isEmpty(), is(true));
    }

    @Test
    void offenceTitles_returnsEmptyMapWhenHearingHasNoProsecutionCases() {
        final Hearing hearing = standardInitiateHearingTemplate().getHearing();
        hearing.getProsecutionCases().clear();
        assertThat(ValidationErrorsAssembler.offenceTitles(hearing).isEmpty(), is(true));
    }

    @Test
    void offenceTitles_returnsTitlesByOffenceId() {
        final Hearing hearing = standardInitiateHearingTemplate().getHearing();
        final Offence offence = hearing.getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0);
        offence.setOffenceTitle("Theft");

        final Map<String, String> titles = ValidationErrorsAssembler.offenceTitles(hearing);

        assertThat(titles.get(offence.getId().toString()), is("Theft"));
    }

    @Test
    void offenceTitles_excludesOffencesWithNullTitle() {
        final Hearing hearing = standardInitiateHearingTemplate().getHearing();
        hearing.getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).setOffenceTitle(null);

        final Map<String, String> titles = ValidationErrorsAssembler.offenceTitles(hearing);

        assertThat(titles.isEmpty(), is(true));
    }

    // ── isEmpty ───────────────────────────────────────────────────────────────

    @Test
    void isEmpty_trueWhenBothListsEmpty() {
        final ValidationErrors errors = new ValidationErrors()
                .validationIssues(List.of())
                .errorMessages(List.of());
        assertThat(ValidationErrorsAssembler.isEmpty(errors), is(true));
    }

    @Test
    void isEmpty_trueWhenValidationIssuesIsNull() {
        final ValidationErrors errors = new ValidationErrors()
                .validationIssues(null)
                .errorMessages(List.of());
        assertThat(ValidationErrorsAssembler.isEmpty(errors), is(true));
    }

    @Test
    void isEmpty_falseWhenValidationIssuesHasEntries() {
        final ValidationErrors errors = new ValidationErrors()
                .validationIssues(List.of(new ValidationIssue().ruleId("R")))
                .errorMessages(List.of());
        assertThat(ValidationErrorsAssembler.isEmpty(errors), is(false));
    }

    @Test
    void isEmpty_falseWhenErrorMessagesHasEntries() {
        final ValidationErrors errors = new ValidationErrors()
                .validationIssues(List.of())
                .errorMessages(List.of("some error"));
        assertThat(ValidationErrorsAssembler.isEmpty(errors), is(false));
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private static SharedResultsCommandResultLineV2 lineWithOffence(final UUID offenceId, final String shortCode) {
        return SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withResultLineId(randomUUID())
                .withOffenceId(offenceId)
                .withShortCode(shortCode)
                .withPrompts(List.of())
                .build();
    }

    private static SharedResultsCommandResultLineV2 lineWithDefendant(final UUID defendantId, final String shortCode) {
        return SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withResultLineId(randomUUID())
                .withDefendantId(defendantId)
                .withShortCode(shortCode)
                .withPrompts(List.of())
                .build();
    }

    private static SharedResultsCommandResultLineV2 lineWithNeither() {
        return SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withResultLineId(randomUUID())
                .withPrompts(List.of())
                .build();
    }
}
