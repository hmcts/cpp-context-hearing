package uk.gov.moj.cpp.hearing.domain.aggregate.hearing;

import static java.util.Collections.singletonList;
import static java.util.stream.Collectors.toList;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static uk.gov.moj.cpp.hearing.domain.aggregate.hearing.ClonedValuesFixture.DISM;
import static uk.gov.moj.cpp.hearing.domain.aggregate.hearing.ClonedValuesFixture.G;
import static uk.gov.moj.cpp.hearing.domain.aggregate.hearing.ClonedValuesFixture.GUILTY;
import static uk.gov.moj.cpp.hearing.domain.aggregate.hearing.ClonedValuesFixture.NOT_GUILTY;
import static uk.gov.moj.cpp.hearing.domain.aggregate.hearing.ClonedValuesFixture.REOPEN;
import static uk.gov.moj.cpp.hearing.domain.aggregate.hearing.ClonedValuesFixture.RFSD;
import static uk.gov.moj.cpp.hearing.domain.aggregate.hearing.ClonedValuesFixture.STAT_DEC;
import static uk.gov.moj.cpp.hearing.domain.aggregate.hearing.ClonedValuesFixture.STAT_DEC_SJP;
import static uk.gov.moj.cpp.hearing.domain.aggregate.hearing.ClonedValuesFixture.WDRN;
import static uk.gov.moj.cpp.hearing.domain.aggregate.hearing.ClonedValuesFixture.clonedValuesAdjusted;
import static uk.gov.moj.cpp.hearing.domain.aggregate.hearing.ClonedValuesFixture.resultsShared;

import uk.gov.justice.core.courts.Offence;
import uk.gov.moj.cpp.hearing.domain.aggregate.hearing.ClonedValuesFixture.SubjectType;
import uk.gov.moj.cpp.hearing.domain.event.ConvictionDateAdded;
import uk.gov.moj.cpp.hearing.domain.event.ConvictionDateRemoved;
import uk.gov.moj.cpp.hearing.domain.event.result.ResultsSharedV3;

import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * On REOPEN application offences, the conviction date follows a plea or verdict entered
 * at the hearing over the values cloned from the case, and the application result never changes them. The
 * rule is REOPEN only, not STAT DEC. Each case runs for an individual and a company subject. A new plea only
 * clears the cloned verdict and conviction date at share, whatever the result.
 */
class InheritedConvictionDateTest {

    @ParameterizedTest(name = "guilty verdict on a STAT DEC ({0}) inherited conviction date is not re-dated")
    @ValueSource(strings = {STAT_DEC, STAT_DEC_SJP})
    void guiltyVerdictOnAStatDecInheritedConvictionDateDoesNotReDateIt(final String applicationType) {
        // the rule is REOPEN only
        final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(applicationType, SubjectType.INDIVIDUAL, 1).initiate();

        assertThat(ofType(fixture.enterVerdict(0, 0, GUILTY), ConvictionDateAdded.class), is(empty()));
    }

    @ParameterizedTest(name = "Proved SJP offence, guilty plea and verdict entered - {0}")
    @EnumSource(SubjectType.class)
    void guiltyPleaAndVerdictOnAProvedSjpOffenceSetTheConvictionDateToTheHearingDate(final SubjectType subject) {
        final ClonedValuesFixture fixture = new ClonedValuesFixture().withClonedProvedSjpOffences()
                .withApplication(REOPEN, subject, 1).initiate();

        fixture.enterPlea(0, 0, GUILTY);
        fixture.enterVerdict(0, 0, GUILTY);

        assertThat(ofType(fixture.appliedEvents(), ConvictionDateRemoved.class), is(empty()));
        final Offence shared = fixture.sharedApplicationOffence(resultsShared(fixture.share(singletonList(fixture.applicationOffenceResult(0, 0)))), 0, 0);
        assertThat(shared.getPlea().getPleaValue(), is(GUILTY));
        assertThat(shared.getPlea().getOriginatingHearingId(), is(fixture.hearingId()));
        assertThat(shared.getVerdict().getVerdictType().getCategoryType(), is(GUILTY));
        assertThat(shared.getVerdict().getOriginatingHearingId(), is(fixture.hearingId()));
        assertThat(shared.getConvictionDate(), is(fixture.hearingDate()));
    }

    @ParameterizedTest(name = "guilty verdict re-dates the inherited conviction date of only that offence - {0}")
    @EnumSource(SubjectType.class)
    void guiltyVerdictOnInheritedValuesSetsConvictionDateOfOnlyThatOffence(final SubjectType subject) {
        final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(REOPEN, subject, 2).initiate();

        final List<ConvictionDateAdded> added = ofType(fixture.enterVerdict(0, 0, GUILTY), ConvictionDateAdded.class);

        assertThat(added.stream().map(ConvictionDateAdded::getOffenceId).collect(toList()), is(singletonList(fixture.offenceId(0, 0))));
        assertThat(added.get(0).getCourtApplicationId(), is(fixture.applicationId(0)));
        assertThat(added.get(0).getConvictionDate(), is(fixture.hearingDate()));
        final ResultsSharedV3 shared = resultsShared(fixture.share(singletonList(fixture.applicationOffenceResult(0, 0))));
        assertThat(fixture.sharedApplicationOffence(shared, 0, 0).getConvictionDate(), is(fixture.hearingDate()));
        assertUnchangedClonedValues(fixture, shared, 0, 1);
    }

    @ParameterizedTest(name = "guilty verdict re-dates a conviction date cloned on the application received date - {0}")
    @EnumSource(SubjectType.class)
    void guiltyVerdictReDatesAConvictionDateClonedOnTheApplicationReceivedDate(final SubjectType subject) {
        // the case was concluded on the day the application was received: the conviction date is still the cloned one
        final ClonedValuesFixture fixture = new ClonedValuesFixture().withClonedConvictionDateOnApplicationReceivedDate()
                .withApplication(REOPEN, subject, 1).initiate();

        final List<ConvictionDateAdded> added = ofType(fixture.enterVerdict(0, 0, GUILTY), ConvictionDateAdded.class);

        assertThat(added, hasSize(1));
        assertThat(added.get(0).getOffenceId(), is(fixture.offenceId(0, 0)));
        assertThat(added.get(0).getConvictionDate(), is(fixture.hearingDate()));
        final ResultsSharedV3 shared = resultsShared(fixture.share(singletonList(fixture.applicationOffenceResult(0, 0))));
        assertThat(fixture.sharedApplicationOffence(shared, 0, 0).getConvictionDate(), is(fixture.hearingDate()));
    }

    @ParameterizedTest(name = "sentence-only change keeps cloned values - {0}")
    @EnumSource(SubjectType.class)
    void sentenceOnlyChangeKeepsClonedValues(final SubjectType subject) {
        final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(REOPEN, subject, 1).initiate();

        final ResultsSharedV3 shared = resultsShared(fixture.share(singletonList(fixture.applicationOffenceResult(0, 0))));

        assertUnchangedClonedValues(fixture, shared, 0, 0);
    }

    static Stream<Arguments> reopenApplicationResultsAndSubjects() {
        // the outcome results that would clear or restore a STAT DEC; any other result (ROPENED, ADJ) is a no-op
        // for every application type, so it adds nothing here
        return Stream.of(
                        Arguments.of("G", G), Arguments.of("RFSD", RFSD), Arguments.of("WDRN", WDRN), Arguments.of("DISM", DISM))
                .flatMap(result -> Stream.of(SubjectType.values())
                        .map(subject -> Arguments.of(result.get()[0], result.get()[1], subject)));
    }

    @ParameterizedTest(name = "reopen resulted {0} with no plea or verdict keeps cloned values and records no adjustment - {2}")
    @MethodSource("reopenApplicationResultsAndSubjects")
    void reopenResultedWithoutPleaOrVerdictKeepsClonedValues(final String shortCode, final UUID resultDefinitionId, final SubjectType subject) {
        final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(REOPEN, subject, 1).initiate();

        final List<Object> events = fixture.share(singletonList(fixture.applicationResult(0, resultDefinitionId)));

        assertUnchangedClonedValues(fixture, resultsShared(events), 0, 0);
        assertThat(clonedValuesAdjusted(events), is(empty()));
    }

    @ParameterizedTest(name = "reopen resulted {0}, new not guilty plea only clears the cloned verdict and conviction date - {2}")
    @MethodSource("reopenApplicationResultsAndSubjects")
    void newNotGuiltyPleaOnlyClearsTheClonedVerdictAndConvictionDate(final String shortCode, final UUID resultDefinitionId, final SubjectType subject) {
        final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(REOPEN, subject, 2).initiate();
        fixture.enterPlea(0, 0, NOT_GUILTY);

        final List<Object> events = fixture.share(singletonList(fixture.applicationResult(0, resultDefinitionId)));

        final ResultsSharedV3 shared = resultsShared(events);
        final Offence offence = fixture.sharedApplicationOffence(shared, 0, 0);
        assertThat(offence.getPlea().getPleaValue(), is(NOT_GUILTY));
        assertThat(offence.getPlea().getOriginatingHearingId(), is(fixture.hearingId()));
        assertThat(offence.getVerdict(), is(nullValue()));
        assertThat(offence.getConvictionDate(), is(nullValue()));
        assertUnchangedClonedValues(fixture, shared, 0, 1);
        assertThat(clonedValuesAdjusted(events), hasSize(1));
        assertThat(clonedValuesAdjusted(events).get(0).get("adjustment").asText(), is("CLEARED"));
    }

    @ParameterizedTest(name = "new guilty plea only clears the cloned verdict and keeps the conviction date it set - {0}")
    @EnumSource(SubjectType.class)
    void newGuiltyPleaOnlyClearsTheClonedVerdictAndKeepsTheConvictionDateItSet(final SubjectType subject) {
        final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(REOPEN, subject, 1).initiate();
        fixture.enterPlea(0, 0, GUILTY);

        final ResultsSharedV3 shared = resultsShared(fixture.share(singletonList(fixture.applicationResult(0, RFSD))));

        final Offence offence = fixture.sharedApplicationOffence(shared, 0, 0);
        assertThat(offence.getPlea().getOriginatingHearingId(), is(fixture.hearingId()));
        assertThat(offence.getVerdict(), is(nullValue()));
        assertThat(offence.getConvictionDate(), is(fixture.hearingDate()));
    }

    @ParameterizedTest(name = "new plea and verdict keep the verdict and the hearing-date conviction date - {0}")
    @EnumSource(SubjectType.class)
    void newPleaAndVerdictKeepTheVerdictAndTheHearingDateConvictionDate(final SubjectType subject) {
        final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(REOPEN, subject, 1).initiate();
        fixture.enterPlea(0, 0, NOT_GUILTY);
        fixture.enterVerdict(0, 0, GUILTY);

        final List<Object> events = fixture.share(singletonList(fixture.applicationResult(0, RFSD)));

        final Offence offence = fixture.sharedApplicationOffence(resultsShared(events), 0, 0);
        assertThat(offence.getVerdict().getOriginatingHearingId(), is(fixture.hearingId()));
        assertThat(offence.getConvictionDate(), is(fixture.hearingDate()));
        assertThat(clonedValuesAdjusted(events), is(empty()));
    }

    @Test
    void newPleaOnlyIsClearedOnASentenceOnlyShare() {
        // no application-level result: a result on one of the application's offences is enough
        final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(REOPEN, SubjectType.INDIVIDUAL, 1).initiate();
        fixture.enterPlea(0, 0, NOT_GUILTY);

        final List<Object> events = fixture.share(singletonList(fixture.applicationOffenceResult(0, 0)));

        final Offence offence = fixture.sharedApplicationOffence(resultsShared(events), 0, 0);
        assertThat(offence.getPlea().getPleaValue(), is(NOT_GUILTY));
        assertThat(offence.getVerdict(), is(nullValue()));
        assertThat(offence.getConvictionDate(), is(nullValue()));
        assertThat(clonedValuesAdjusted(events), hasSize(1));
    }

    @Test
    void newPleaOnlyIsClearedOnALaterDayWhoseShareHasNoApplicationResult() {
        // the application was resulted on day one; day two shares only a case offence result
        final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(REOPEN, SubjectType.INDIVIDUAL, 1)
                .withHearingDays(2).initiate();
        fixture.share(0, singletonList(fixture.applicationResult(0, RFSD)));
        fixture.enterPlea(0, 0, NOT_GUILTY);

        final List<Object> events = fixture.share(1, singletonList(fixture.caseOffenceResult()));

        final Offence offence = fixture.sharedApplicationOffence(resultsShared(events), 0, 0);
        assertThat(offence.getPlea().getPleaValue(), is(NOT_GUILTY));
        assertThat(offence.getVerdict(), is(nullValue()));
        assertThat(offence.getConvictionDate(), is(nullValue()));
        assertThat(clonedValuesAdjusted(events), hasSize(1));
        assertThat(clonedValuesAdjusted(events).get(0).get("resultDefinitionId").asText(), is(RFSD.toString()));
    }

    @Test
    void hearingExtendedWithTheClonedValuesAfterTheShareReappliesTheNewPleaOnlyClear() {
        final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(REOPEN, SubjectType.INDIVIDUAL, 1).initiate();
        fixture.enterPlea(0, 0, NOT_GUILTY);
        fixture.share(singletonList(fixture.applicationResult(0, RFSD)));

        final List<Object> events = fixture.extendWithApplication(0);

        assertThat(clonedValuesAdjusted(events), hasSize(1));
        assertThat(clonedValuesAdjusted(events).get(0).get("adjustment").asText(), is("CLEARED"));
        for (final ClonedValuesFixture aggregate : List.of(fixture, fixture.replayed())) {
            final Offence offence = aggregate.aggregateApplicationOffence(0, 0);
            assertThat(offence.getPlea().getPleaValue(), is(NOT_GUILTY));
            assertThat(offence.getPlea().getOriginatingHearingId(), is(fixture.hearingId()));
            assertThat(offence.getVerdict(), is(nullValue()));
            assertThat(offence.getConvictionDate(), is(nullValue()));
        }
    }

    @Test
    void hearingExtendedWithNoNewPleaChangesNothing() {
        final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(REOPEN, SubjectType.INDIVIDUAL, 1).initiate();
        fixture.share(singletonList(fixture.applicationResult(0, RFSD)));

        assertThat(clonedValuesAdjusted(fixture.extendWithApplication(0)), is(empty()));
    }

    @Test
    void newPleaOnlyOnAStatDecIsNotClearedByTheReopenRule() {
        // STAT DEC follows its own grant rule: a refusal restores the cloned values
        final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(STAT_DEC, SubjectType.INDIVIDUAL, 1).initiate();
        fixture.enterPlea(0, 0, NOT_GUILTY);

        final ResultsSharedV3 shared = resultsShared(fixture.share(singletonList(fixture.applicationResult(0, RFSD))));

        assertUnchangedClonedValues(fixture, shared, 0, 0);
    }

    @Test
    void guiltyVerdictOnACaseOffenceWithAnEarlierConvictionDateDoesNotReDateIt() {
        final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(REOPEN, SubjectType.INDIVIDUAL, 1)
                .withCaseOffenceCarryingValues().initiate();

        assertThat(ofType(fixture.enterCaseOffenceVerdict(GUILTY), ConvictionDateAdded.class), is(empty()));
    }

    @Test
    void secondGuiltyVerdictAtThisHearingDoesNotReDateAgain() {
        final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(REOPEN, SubjectType.INDIVIDUAL, 1).initiate();
        assertThat(ofType(fixture.enterVerdict(0, 0, GUILTY), ConvictionDateAdded.class), hasSize(1));

        assertThat(ofType(fixture.enterVerdict(0, 0, GUILTY), ConvictionDateAdded.class), is(empty()));
    }

    @Test
    void verdictPassedOnFromAnAssociatedHearingDoesNotReDateTheInheritedConvictionDate() {
        // the legal adviser enters the verdict at this hearing (hearing.update-verdict); a verdict
        // passed on from an associated hearing is not that
        final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(REOPEN, SubjectType.INDIVIDUAL, 1).initiate();

        assertThat(ofType(fixture.inheritVerdict(0, 0, GUILTY), ConvictionDateAdded.class), is(empty()));
    }

    @Test
    void applicationOffenceSharingACaseOffenceIdLeavesTheCaseOffenceConvictionDateAlone() {
        // the original case offence is unaffected: when ids collide, the conviction-date event would
        // land on the case offence
        final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(REOPEN, SubjectType.INDIVIDUAL, 1)
                .withCaseOffenceCarryingValues().withApplicationOffenceSharingCaseOffenceId().initiate();

        assertThat(ofType(fixture.enterVerdict(0, 0, GUILTY), ConvictionDateAdded.class), is(empty()));
        final ResultsSharedV3 shared = resultsShared(fixture.share(singletonList(fixture.caseOffenceResult())));
        assertThat(fixture.sharedCaseOffence(shared).getConvictionDate(), is(fixture.originalConvictionDate()));
    }

    private static void assertUnchangedClonedValues(final ClonedValuesFixture fixture, final ResultsSharedV3 shared, final int application, final int offence) {
        final Offence sharedOffence = fixture.sharedApplicationOffence(shared, application, offence);
        assertThat(sharedOffence.getConvictionDate(), is(fixture.originalConvictionDate()));
        assertThat(sharedOffence.getPlea().getOriginatingHearingId(), is(fixture.originatingHearingId()));
        assertThat(sharedOffence.getPlea().getPleaValue(), is(GUILTY));
        assertThat(sharedOffence.getVerdict().getOriginatingHearingId(), is(fixture.originatingHearingId()));
        assertThat(sharedOffence.getVerdict().getVerdictType().getCategoryType(), is(GUILTY));
    }

    private static <T> List<T> ofType(final List<Object> events, final Class<T> type) {
        return events.stream().filter(type::isInstance).map(type::cast).collect(toList());
    }
}
