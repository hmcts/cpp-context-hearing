package uk.gov.moj.cpp.hearing.domain.aggregate.hearing;

import static java.util.Arrays.asList;
import static java.util.Collections.singletonList;
import static java.util.UUID.randomUUID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.lessThan;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.sameInstance;
import static uk.gov.moj.cpp.hearing.domain.aggregate.hearing.ClonedValuesFixture.ClonedPleaDate.SAME_DAY_AS_APPLICATION;
import static uk.gov.moj.cpp.hearing.domain.aggregate.hearing.ClonedValuesFixture.DISM;
import static uk.gov.moj.cpp.hearing.domain.aggregate.hearing.ClonedValuesFixture.G;
import static uk.gov.moj.cpp.hearing.domain.aggregate.hearing.ClonedValuesFixture.GUILTY;
import static uk.gov.moj.cpp.hearing.domain.aggregate.hearing.ClonedValuesFixture.NOT_GUILTY;
import static uk.gov.moj.cpp.hearing.domain.aggregate.hearing.ClonedValuesFixture.REOPEN;
import static uk.gov.moj.cpp.hearing.domain.aggregate.hearing.ClonedValuesFixture.RFSD;
import static uk.gov.moj.cpp.hearing.domain.aggregate.hearing.ClonedValuesFixture.STAT_DEC;
import static uk.gov.moj.cpp.hearing.domain.aggregate.hearing.ClonedValuesFixture.STAT_DEC_SJP;
import static uk.gov.moj.cpp.hearing.domain.aggregate.hearing.ClonedValuesFixture.STDEC;
import static uk.gov.moj.cpp.hearing.domain.aggregate.hearing.ClonedValuesFixture.WDRN;
import static uk.gov.moj.cpp.hearing.domain.aggregate.hearing.ClonedValuesFixture.clonedValuesAdjusted;
import static uk.gov.moj.cpp.hearing.domain.aggregate.hearing.ClonedValuesFixture.indexOf;
import static uk.gov.moj.cpp.hearing.domain.aggregate.hearing.ClonedValuesFixture.indexOfClonedValuesAdjusted;
import static uk.gov.moj.cpp.hearing.domain.aggregate.hearing.ClonedValuesFixture.resultsShared;
import static uk.gov.moj.cpp.hearing.domain.aggregate.hearing.ClonedValuesFixture.toJson;

import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.IndicatedPleaValue;
import uk.gov.justice.core.courts.Offence;
import uk.gov.moj.cpp.hearing.command.result.SharedResultsCommandResultLineV2;
import uk.gov.moj.cpp.hearing.domain.aggregate.hearing.ClonedValuesFixture.SubjectType;
import uk.gov.moj.cpp.hearing.domain.event.ConvictionDateAdded;
import uk.gov.moj.cpp.hearing.domain.event.ConvictionDateRemoved;
import uk.gov.moj.cpp.hearing.domain.event.result.ApplicationOffenceValues;
import uk.gov.moj.cpp.hearing.domain.event.result.ResultsSharedV3;

import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * At hearing.command.share-days-results a STAT DEC application's cloned plea, indicated plea,
 * verdict and conviction date are cleared when granted and restored when not granted. Each system adjustment is
 * recorded as hearing.events.application-cloned-values-adjusted, which changes aggregate state: the aggregate holds
 * what was shared.
 */
class ApplicationClonedValuesShareTest {

    @Nested
    class ClearOnGrant {

        static Stream<Arguments> grantResults() {
            return Stream.of(STAT_DEC, STAT_DEC_SJP).flatMap(type -> Stream.of(
                    Arguments.of(type, "G + STDEC", List.of(G, STDEC)),
                    Arguments.of(type, "G", List.of(G)),
                    Arguments.of(type, "STDEC", List.of(STDEC))));
        }

        @ParameterizedTest(name = "{1} on {0} clears every cloned offence")
        @MethodSource("grantResults")
        void grantClearsClonedPleaVerdictAndConvictionDate(final String type, final String label, final List<UUID> results) {
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(type, SubjectType.INDIVIDUAL, 2).initiate();
            final List<SharedResultsCommandResultLineV2> lines = new ArrayList<>();
            results.forEach(result -> lines.add(fixture.applicationResult(0, result)));

            final ResultsSharedV3 shared = resultsShared(fixture.share(lines));

            assertCleared(fixture.sharedApplicationOffence(shared, 0, 0));
            assertCleared(fixture.sharedApplicationOffence(shared, 0, 1));
        }

        @ParameterizedTest(name = "adviser's not-guilty plea on offence 1 is kept on grant - {0}")
        @ValueSource(strings = {STAT_DEC, STAT_DEC_SJP})
        void enteredPleaIsKeptAndOtherClonedValuesClearedOnGrant(final String type) {
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(type, SubjectType.INDIVIDUAL, 2).initiate();
            fixture.enterPlea(0, 0, NOT_GUILTY);

            final ResultsSharedV3 shared = resultsShared(fixture.share(singletonList(fixture.applicationResult(0, G))));

            final Offence first = fixture.sharedApplicationOffence(shared, 0, 0);
            assertThat(first.getPlea().getPleaValue(), is(NOT_GUILTY));
            assertThat(first.getPlea().getOriginatingHearingId(), is(fixture.hearingId()));
            assertThat(first.getPlea().getPleaDate(), is(fixture.hearingDate()));
            assertThat(first.getVerdict(), is(nullValue()));
            assertThat(first.getConvictionDate(), is(nullValue()));
            assertCleared(fixture.sharedApplicationOffence(shared, 0, 1));
        }

        @ParameterizedTest(name = "adjourned with no application result keeps cloned values - {0}")
        @ValueSource(strings = {STAT_DEC, STAT_DEC_SJP})
        void adjournedWithoutApplicationResultKeepsClonedValues(final String type) {
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(type, SubjectType.INDIVIDUAL, 1).initiate();

            // any application result other than a grant or refusal is a no-op
            final List<Object> events = fixture.share(asList(fixture.applicationResult(0, randomUUID()), fixture.applicationOffenceResult(0, 0)));

            assertClonedValuesPresent(fixture, fixture.sharedApplicationOffence(resultsShared(events), 0, 0));
        }

        @Test
        void caseOffencesAreNeverChanged() {
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(STAT_DEC, SubjectType.INDIVIDUAL, 1)
                    .withCaseOffenceCarryingValues().initiate();

            final ResultsSharedV3 shared = resultsShared(fixture.share(singletonList(fixture.applicationResult(0, G))));

            final Offence caseOffence = fixture.sharedCaseOffence(shared);
            assertThat(caseOffence.getPlea(), is(notNullValue()));
            assertThat(caseOffence.getVerdict(), is(notNullValue()));
            assertThat(caseOffence.getConvictionDate(), is(fixture.originalConvictionDate()));
        }

        @ParameterizedTest(name = "only the granted STAT DEC subject's cloned offences change - {0}")
        @EnumSource(value = SubjectType.class)
        void onlyTheGrantedApplicationsOffencesChange(final SubjectType subject) {
            final SubjectType otherSubject = subject == SubjectType.INDIVIDUAL ? SubjectType.COMPANY : SubjectType.INDIVIDUAL;
            final ClonedValuesFixture fixture = new ClonedValuesFixture()
                    .withApplication(STAT_DEC, subject, 1)
                    .withApplication(STAT_DEC, otherSubject, 1)
                    .initiate();

            final ResultsSharedV3 shared = resultsShared(fixture.share(singletonList(fixture.applicationResult(0, G))));

            assertCleared(fixture.sharedApplicationOffence(shared, 0, 0));
            assertClonedValuesPresent(fixture, fixture.sharedApplicationOffence(shared, 1, 0));
        }

        @Test
        void multiDayGrantSharedOnDayOneStillClearsOnDayTwoWithoutANewEvent() {
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(STAT_DEC, SubjectType.INDIVIDUAL, 1)
                    .withHearingDays(2).initiate();
            fixture.share(0, singletonList(fixture.applicationResult(0, G)));

            final List<Object> dayTwoEvents = fixture.share(1, singletonList(fixture.caseOffenceResult()));

            final ResultsSharedV3 dayTwo = resultsShared(dayTwoEvents);
            assertThat(dayTwo.getHearingDay(), is(fixture.hearingDay(1)));
            assertCleared(fixture.sharedApplicationOffence(dayTwo, 0, 0));
            assertThat(clonedValuesAdjusted(dayTwoEvents), is(empty()));
        }

        @Test
        void valuesClonedOnTheApplicationReceivedDateAreCleared() {
            // the case was concluded on the day the application was received: plea, verdict and conviction date
            // all carry the received date, and are still cloned: they came from another hearing
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withClonedPleaDate(SAME_DAY_AS_APPLICATION)
                    .withClonedConvictionDateOnApplicationReceivedDate()
                    .withApplication(STAT_DEC, SubjectType.INDIVIDUAL, 1).initiate();

            final ResultsSharedV3 shared = resultsShared(fixture.share(singletonList(fixture.applicationResult(0, G))));

            assertCleared(fixture.sharedApplicationOffence(shared, 0, 0));
        }

        @Test
        void guiltyPleaEnteredWhenCaseApplicationAndHearingAreOnTheSameDayKeepsItsConvictionDate() {
            // case concluded, application received and heard on the same day: the guilty plea sets a conviction date
            // equal to the cloned one, but it was set at this hearing, so it is kept with the plea
            // (cloned with no plea: a guilty plea leaving a cloned guilty plea unchanged is not entered at this hearing)
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withClonedProvedSjpOffences()
                    .withClonedConvictionDateOnApplicationReceivedDate().withHearingOnApplicationReceivedDate()
                    .withApplication(STAT_DEC, SubjectType.INDIVIDUAL, 1).initiate();
            fixture.enterPlea(0, 0, GUILTY);

            final ResultsSharedV3 shared = resultsShared(fixture.share(singletonList(fixture.applicationResult(0, G))));

            final Offence offence = fixture.sharedApplicationOffence(shared, 0, 0);
            assertThat(offence.getPlea().getPleaValue(), is(GUILTY));
            assertThat(offence.getPlea().getOriginatingHearingId(), is(fixture.hearingId()));
            assertThat(offence.getVerdict(), is(nullValue()));
            assertThat(offence.getConvictionDate(), is(fixture.hearingDate()));
        }

        @Test
        void aggregateHoldsWhatWasSharedAfterAGrantLiveAndOnReplay() {
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(STAT_DEC, SubjectType.INDIVIDUAL, 2).initiate();
            fixture.enterPlea(0, 0, NOT_GUILTY);

            final ResultsSharedV3 shared = resultsShared(fixture.share(singletonList(fixture.applicationResult(0, G))));

            assertAggregateHoldsShared(fixture, shared);
            assertAggregateHoldsShared(fixture.replayed(), shared);
        }

        private void assertAggregateHoldsShared(final ClonedValuesFixture fixture, final ResultsSharedV3 shared) {
            for (int offence = 0; offence < 2; offence++) {
                final ApplicationOffenceValues sharedValues = ApplicationOffenceValues.of(fixture.sharedApplicationOffence(shared, 0, offence));
                assertThat(ApplicationOffenceValues.of(fixture.aggregateApplicationOffence(0, offence)), is(sharedValues));
                assertThat(fixture.aggregateCurrentValues(0, offence), is(sharedValues));
            }
            assertThat(fixture.aggregateCurrentValues(0, 0).getPlea().getPleaValue(), is(NOT_GUILTY));
            assertThat(fixture.aggregateCurrentValues(0, 1), is(ApplicationOffenceValues.NONE));
        }
    }

    @Nested
    class RestoreWhenNotGranted {

        static Stream<Arguments> notGrantedResults() {
            return Stream.of(Arguments.of("RFSD", RFSD), Arguments.of("DISM", DISM), Arguments.of("WDRN", WDRN));
        }

        @ParameterizedTest(name = "{0} restores the case values on every cloned offence")
        @MethodSource("notGrantedResults")
        void notGrantedRestoresClonedValuesOverAnEnteredPlea(final String label, final UUID result) {
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(STAT_DEC, SubjectType.INDIVIDUAL, 2).initiate();
            fixture.enterPlea(0, 0, NOT_GUILTY);

            final ResultsSharedV3 shared = resultsShared(fixture.share(singletonList(fixture.applicationResult(0, result))));

            assertClonedValuesPresent(fixture, fixture.sharedApplicationOffence(shared, 0, 0));
            assertClonedValuesPresent(fixture, fixture.sharedApplicationOffence(shared, 0, 1));
        }

        @ParameterizedTest(name = "grant amended to RFSD and reshared restores cloned values, records it and the aggregate holds them - {0}")
        @ValueSource(strings = {STAT_DEC, STAT_DEC_SJP})
        void grantAmendedToRefusalRestoresClonedValuesAndAppendsOneRestoredEvent(final String type) {
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(type, SubjectType.INDIVIDUAL, 1).initiate();
            final UUID grantLineId = randomUUID();
            fixture.share(singletonList(fixture.applicationResult(0, G, grantLineId, false, null)));

            final List<Object> events = fixture.share(amendGrantToRefusal(fixture, grantLineId));

            final Offence restored = fixture.sharedApplicationOffence(resultsShared(events), 0, 0);
            assertClonedValuesPresent(fixture, restored);
            final List<JsonNode> adjusted = clonedValuesAdjusted(events);
            assertThat(adjusted, hasSize(1));
            assertThat(adjusted.get(0).path("adjustment").asText(), is("RESTORED"));
            assertThat(adjusted.get(0).path("resultDefinitionId").asText(), is(RFSD.toString()));
            assertThat(indexOfClonedValuesAdjusted(events), lessThan(indexOf(events, ResultsSharedV3.class)));

            for (final ClonedValuesFixture aggregate : List.of(fixture, fixture.replayed())) {
                assertClonedValuesPresent(aggregate, aggregate.aggregateApplicationOffence(0, 0));
                assertThat(aggregate.aggregateCurrentValues(0, 0), is(ApplicationOffenceValues.of(restored)));
                assertThat(aggregate.history().entered(aggregate.applicationId(0), aggregate.offenceId(0, 0)),
                        is(aggregate.history().cloned(aggregate.applicationId(0), aggregate.offenceId(0, 0))));
            }
        }

        @Test
        void reshareOfARefusalWithNoChangeIsIdentical() {
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(STAT_DEC, SubjectType.INDIVIDUAL, 2).initiate();
            fixture.enterPlea(0, 0, NOT_GUILTY);
            final List<SharedResultsCommandResultLineV2> refusal = singletonList(fixture.applicationResult(0, RFSD));

            final ResultsSharedV3 first = resultsShared(fixture.share(refusal));
            final ResultsSharedV3 second = resultsShared(fixture.share(refusal));

            assertThat(toJson(second.getHearing().getCourtApplications()), is(toJson(first.getHearing().getCourtApplications())));
        }

        @Test
        void offenceAddedToTheApplicationAfterInitiationIsRestoredWhenNotGranted() {
            // the restore covers offences that join the application after initiation
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(STAT_DEC, SubjectType.INDIVIDUAL, 1).initiate();
            final int added = fixture.addClonedOffenceToApplication(0);
            fixture.enterPlea(0, added, NOT_GUILTY);

            final ResultsSharedV3 shared = resultsShared(fixture.share(singletonList(fixture.applicationResult(0, RFSD))));

            assertClonedValuesPresent(fixture, fixture.sharedApplicationOffence(shared, 0, added));
        }

        @Test
        void grantedApplicationJoiningAtShareIsClearedAndRestoredWhenAmendedToRefusal() {
            // an application that first arrives with the share records its arrival values from the adjustment
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplicationJoiningAtShare(STAT_DEC, SubjectType.INDIVIDUAL, 1).initiate();
            final UUID grantLineId = randomUUID();
            assertCleared(fixture.sharedApplicationOffence(resultsShared(fixture.share(singletonList(fixture.applicationResult(0, G, grantLineId, false, null)))), 0, 0));

            assertCleared(fixture.aggregateApplicationOffence(0, 0));
            assertThat(fixture.history().cloned(fixture.applicationId(0), fixture.offenceId(0, 0)).isPresent(), is(true));

            // rebuilt from the events, the replayed aggregate restores the arrival values too
            final ClonedValuesFixture replayed = fixture.replayed();
            final ResultsSharedV3 reshared = resultsShared(fixture.share(amendGrantToRefusal(fixture, grantLineId)));
            final ResultsSharedV3 resharedAfterReplay = resultsShared(replayed.share(amendGrantToRefusal(replayed, grantLineId)));

            assertClonedValuesPresent(fixture, fixture.sharedApplicationOffence(reshared, 0, 0));
            assertClonedValuesPresent(fixture, fixture.aggregateApplicationOffence(0, 0));
            assertClonedValuesPresent(replayed, replayed.sharedApplicationOffence(resharedAfterReplay, 0, 0));
        }

        @Test
        void refusalDiscardsTheAdvisersPleaAndALaterGrantClearsEverything() {
            // a refusal discards the values entered at the hearing
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(STAT_DEC, SubjectType.INDIVIDUAL, 2).initiate();
            fixture.enterPlea(0, 0, NOT_GUILTY);
            final UUID refusalLineId = randomUUID();

            final ResultsSharedV3 refused = resultsShared(fixture.share(singletonList(fixture.applicationResult(0, RFSD, refusalLineId, false, null))));

            assertClonedValuesPresent(fixture, fixture.sharedApplicationOffence(refused, 0, 0));
            assertClonedValuesPresent(fixture, fixture.aggregateApplicationOffence(0, 0));
            assertThat(fixture.aggregateCurrentValues(0, 0), is(ApplicationOffenceValues.of(fixture.sharedApplicationOffence(refused, 0, 0))));

            final ZonedDateTime amendedAt = ZonedDateTime.now();
            final ResultsSharedV3 granted = resultsShared(fixture.share(asList(
                    fixture.applicationResult(0, RFSD, refusalLineId, true, amendedAt),
                    fixture.applicationResult(0, G, randomUUID(), false, amendedAt))));

            assertCleared(fixture.sharedApplicationOffence(granted, 0, 0));
            assertCleared(fixture.sharedApplicationOffence(granted, 0, 1));
            assertCleared(fixture.aggregateApplicationOffence(0, 0));
            assertThat(fixture.aggregateCurrentValues(0, 0), is(ApplicationOffenceValues.NONE));
        }
    }

    @Nested
    class AdjustmentEvent {

        @Test
        void grantWithClonedValuesAppendsOneClearedEventBeforeResultsShared() {
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(STAT_DEC, SubjectType.INDIVIDUAL, 2).initiate();
            fixture.enterPlea(0, 0, NOT_GUILTY);

            final List<Object> events = fixture.share(singletonList(fixture.applicationResult(0, G)));

            final List<JsonNode> adjusted = clonedValuesAdjusted(events);
            assertThat(adjusted, hasSize(1));
            assertThat(indexOfClonedValuesAdjusted(events), lessThan(indexOf(events, ResultsSharedV3.class)));

            final JsonNode event = adjusted.get(0);
            assertThat(event.path("hearingId").asText(), is(fixture.hearingId().toString()));
            assertThat(event.path("hearingDay").asText(), is(fixture.hearingDay(0).toString()));
            assertThat(event.path("applicationId").asText(), is(fixture.applicationId(0).toString()));
            assertThat(event.path("applicationTypeCode").asText(), is(STAT_DEC));
            assertThat(event.path("adjustment").asText(), is("CLEARED"));
            assertThat(event.path("resultDefinitionId").asText(), is(G.toString()));
            assertThat(event.path("offences").size(), is(2));

            final JsonNode first = offenceEntry(event, fixture.offenceId(0, 0));
            assertThat(changedFields(first), containsInAnyOrder("verdict", "convictionDate"));
            assertThat(first.path("previous").path("verdict").isMissingNode(), is(false));
            assertThat(first.path("previous").path("convictionDate").asText(), is(fixture.originalConvictionDate().toString()));
            assertThat(first.path("adjusted").path("plea").path("pleaValue").asText(), is(NOT_GUILTY));
            assertThat(first.path("adjusted").path("verdict").isMissingNode() || first.path("adjusted").path("verdict").isNull(), is(true));

            final JsonNode second = offenceEntry(event, fixture.offenceId(0, 1));
            assertThat(changedFields(second), containsInAnyOrder("plea", "verdict", "convictionDate"));
            assertThat(second.path("previous").path("plea").path("pleaValue").asText(), is(GUILTY));
        }

        @Test
        void reshareWithAnUnchangedOutcomeAppendsNoEvent() {
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(STAT_DEC, SubjectType.INDIVIDUAL, 1).initiate();
            final List<SharedResultsCommandResultLineV2> grant = singletonList(fixture.applicationResult(0, G));
            assertThat(clonedValuesAdjusted(fixture.share(grant)), hasSize(1));

            assertThat(clonedValuesAdjusted(fixture.share(grant)), is(empty()));
        }

        @Test
        void grantAmendedToAnAdjournmentStaysClearedWithNoEvent() {
            // a grant amended to an adjournment stays cleared; a later regrant has nothing left to clear
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(STAT_DEC, SubjectType.INDIVIDUAL, 1).initiate();
            final UUID grantLineId = randomUUID();
            final UUID adjournmentLineId = randomUUID();
            final UUID adjournment = randomUUID();
            final ZonedDateTime amendedAt = ZonedDateTime.now();
            final ZonedDateTime regrantedAt = amendedAt.plusMinutes(1);
            fixture.share(singletonList(fixture.applicationResult(0, G, grantLineId, false, null)));

            final List<Object> adjourned = fixture.share(asList(
                    fixture.applicationResult(0, G, grantLineId, true, amendedAt),
                    fixture.applicationResult(0, adjournment, adjournmentLineId, false, amendedAt)));

            assertCleared(fixture.sharedApplicationOffence(resultsShared(adjourned), 0, 0));
            assertCleared(fixture.aggregateApplicationOffence(0, 0));
            assertThat(fixture.aggregateCurrentValues(0, 0), is(ApplicationOffenceValues.NONE));
            assertThat(clonedValuesAdjusted(adjourned), is(empty()));

            final List<Object> regranted = fixture.share(asList(
                    fixture.applicationResult(0, G, grantLineId, true, amendedAt),
                    fixture.applicationResult(0, adjournment, adjournmentLineId, true, regrantedAt),
                    fixture.applicationResult(0, G, randomUUID(), false, regrantedAt)));

            assertCleared(fixture.sharedApplicationOffence(resultsShared(regranted), 0, 0));
            assertThat(clonedValuesAdjusted(regranted), is(empty()));
        }

        @Test
        void firstReshareAfterDeployRecordsTheClearOfAGrantSharedBeforeDeploy() {
            // a STAT DEC already shared as granted before deploy has no recorded clear
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(STAT_DEC, SubjectType.INDIVIDUAL, 1).initiate();
            final List<SharedResultsCommandResultLineV2> grant = singletonList(fixture.applicationResult(0, G));
            fixture.sharePreDeploy(grant);

            final List<Object> events = fixture.share(grant);

            assertCleared(fixture.sharedApplicationOffence(resultsShared(events), 0, 0));
            final List<JsonNode> adjusted = clonedValuesAdjusted(events);
            assertThat(adjusted, hasSize(1));
            assertThat(adjusted.get(0).path("adjustment").asText(), is("CLEARED"));
            assertThat(changedFields(offenceEntry(adjusted.get(0), fixture.offenceId(0, 0))), containsInAnyOrder("plea", "verdict", "convictionDate"));
        }

        @Test
        void grantResharedAfterTheAdviserEntersAPleaRecordsNoSystemChange() {
            // the plea and conviction-date rules act on the cleared values the adviser sees
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(STAT_DEC, SubjectType.INDIVIDUAL, 1).initiate();
            final List<SharedResultsCommandResultLineV2> grant = singletonList(fixture.applicationResult(0, G));
            fixture.share(grant);
            fixture.enterPlea(0, 0, NOT_GUILTY);

            final List<Object> events = fixture.share(grant);

            final Offence shared = fixture.sharedApplicationOffence(resultsShared(events), 0, 0);
            assertThat(shared.getPlea().getPleaValue(), is(NOT_GUILTY));
            assertThat(shared.getVerdict(), is(nullValue()));
            assertThat(shared.getConvictionDate(), is(nullValue()));
            assertThat(fixture.aggregateCurrentValues(0, 0), is(ApplicationOffenceValues.of(shared)));
            assertThat(clonedValuesAdjusted(events), is(empty()));
        }

        @Test
        void reinitiatedHearingRecordsTheFirstClearAgain() {
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(STAT_DEC, SubjectType.INDIVIDUAL, 1).initiate();
            final List<SharedResultsCommandResultLineV2> grant = singletonList(fixture.applicationResult(0, G));
            fixture.share(grant);
            fixture.reinitiate();

            assertThat(clonedValuesAdjusted(fixture.share(grant)), hasSize(1));
        }

        @Test
        void grantAfterAdviserEnteredNotGuiltyPleaAndVerdictAppendsNoEventAndSharesApplicationUnchanged() {
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(STAT_DEC, SubjectType.INDIVIDUAL, 1).initiate();
            fixture.enterPlea(0, 0, NOT_GUILTY);
            fixture.enterVerdict(0, 0, NOT_GUILTY);
            final CourtApplication beforeShare = fixture.aggregateApplication(0);

            final List<Object> events = fixture.share(singletonList(fixture.applicationResult(0, G)));

            assertThat(clonedValuesAdjusted(events), is(empty()));
            assertThat(resultsShared(events).getHearing().getCourtApplications().get(0), is(sameInstance(beforeShare)));
        }

        @Test
        void refusalSharedFirstRestoresNothingAndAppendsNoEvent() {
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(STAT_DEC, SubjectType.INDIVIDUAL, 1).initiate();

            assertThat(clonedValuesAdjusted(fixture.share(singletonList(fixture.applicationResult(0, RFSD)))), is(empty()));
        }
    }

    /**
     * A cloned indicated plea follows the STAT DEC rule like a plea: provenance decides it (CPV-07, FR-022).
     */
    @Nested
    class IndicatedPlea {

        @ParameterizedTest(name = "grant clears a cloned Indicated guilty and its conviction date, live and on replay - {0}")
        @ValueSource(strings = {STAT_DEC, STAT_DEC_SJP})
        void grantClearsClonedIndicatedGuiltyAndItsConvictionDate(final String type) {
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withClonedIndicatedGuilty()
                    .withApplication(type, SubjectType.INDIVIDUAL, 1).initiate();

            final List<Object> events = fixture.share(singletonList(fixture.applicationResult(0, G)));

            final Offence shared = fixture.sharedApplicationOffence(resultsShared(events), 0, 0);
            assertThat(shared.getIndicatedPlea(), is(nullValue()));
            assertThat(shared.getConvictionDate(), is(nullValue()));

            final List<JsonNode> adjusted = clonedValuesAdjusted(events);
            assertThat(adjusted, hasSize(1));
            assertThat(adjusted.get(0).path("adjustment").asText(), is("CLEARED"));
            final JsonNode entry = offenceEntry(adjusted.get(0), fixture.offenceId(0, 0));
            assertThat(changedFields(entry), containsInAnyOrder("indicatedPlea", "convictionDate"));
            assertThat(entry.path("previous").path("indicatedPlea").path("indicatedPleaValue").asText(), is("INDICATED_GUILTY"));
            assertThat(entry.path("previous").path("indicatedPlea").path("originatingHearingId").asText(), is(fixture.originatingHearingId().toString()));

            for (final ClonedValuesFixture aggregate : List.of(fixture, fixture.replayed())) {
                assertThat(aggregate.aggregateApplicationOffence(0, 0).getIndicatedPlea(), is(nullValue()));
                assertThat(aggregate.aggregateCurrentValues(0, 0), is(ApplicationOffenceValues.NONE));
            }
        }

        @ParameterizedTest(name = "indicated plea {0} entered at the hearing is kept on grant, with the conviction date it sets")
        @EnumSource(value = IndicatedPleaValue.class, names = {"INDICATED_GUILTY", "INDICATED_NOT_GUILTY"})
        void indicatedPleaEnteredAtTheHearingIsKeptOnGrant(final IndicatedPleaValue entered) {
            // cloned with no indicated plea: one leaving a cloned indicated plea unchanged is not entered at this hearing
            final ClonedValuesFixture fixture = new ClonedValuesFixture()
                    .withApplication(STAT_DEC, SubjectType.INDIVIDUAL, 1).initiate();
            fixture.enterIndicatedPlea(0, 0, entered);

            final ResultsSharedV3 shared = resultsShared(fixture.share(singletonList(fixture.applicationResult(0, G))));

            final Offence offence = fixture.sharedApplicationOffence(shared, 0, 0);
            assertThat(offence.getIndicatedPlea().getIndicatedPleaValue(), is(entered));
            assertThat(offence.getIndicatedPlea().getOriginatingHearingId(), is(fixture.hearingId()));
            assertThat(offence.getIndicatedPlea().getIndicatedPleaDate(), is(fixture.hearingDate()));
            assertThat(offence.getConvictionDate(), is(entered == IndicatedPleaValue.INDICATED_GUILTY ? fixture.hearingDate() : null));
            assertThat(fixture.aggregateCurrentValues(0, 0), is(ApplicationOffenceValues.of(offence)));
        }

        @Test
        void indicatedPleaEnteredAtTheHearingIsRecordedAsEntered() {
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withClonedIndicatedGuilty()
                    .withApplication(STAT_DEC, SubjectType.INDIVIDUAL, 1).initiate();

            fixture.enterIndicatedPlea(0, 0, IndicatedPleaValue.INDICATED_NOT_GUILTY);

            final ApplicationOffenceValues entered = fixture.history().entered(fixture.applicationId(0), fixture.offenceId(0, 0)).orElseThrow();
            assertThat(entered.getIndicatedPlea().getIndicatedPleaValue(), is(IndicatedPleaValue.INDICATED_NOT_GUILTY));
            assertThat(entered.getIndicatedPlea().getOriginatingHearingId(), is(fixture.hearingId()));
            assertThat(fixture.history().cloned(fixture.applicationId(0), fixture.offenceId(0, 0)).orElseThrow()
                    .getIndicatedPlea().getIndicatedPleaValue(), is(IndicatedPleaValue.INDICATED_GUILTY));
        }

        @Test
        void grantAmendedToRefusalRestoresTheClonedIndicatedGuiltyAndItsConvictionDate() {
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withClonedIndicatedGuilty()
                    .withApplication(STAT_DEC, SubjectType.INDIVIDUAL, 1).initiate();
            fixture.enterIndicatedPlea(0, 0, IndicatedPleaValue.INDICATED_NOT_GUILTY);
            final UUID grantLineId = randomUUID();
            fixture.share(singletonList(fixture.applicationResult(0, G, grantLineId, false, null)));

            final List<Object> events = fixture.share(amendGrantToRefusal(fixture, grantLineId));

            final Offence restored = fixture.sharedApplicationOffence(resultsShared(events), 0, 0);
            assertClonedIndicatedGuiltyPresent(fixture, restored);
            final List<JsonNode> adjusted = clonedValuesAdjusted(events);
            assertThat(adjusted, hasSize(1));
            assertThat(adjusted.get(0).path("adjustment").asText(), is("RESTORED"));
            assertThat(changedFields(offenceEntry(adjusted.get(0), fixture.offenceId(0, 0))), containsInAnyOrder("indicatedPlea", "convictionDate"));

            for (final ClonedValuesFixture aggregate : List.of(fixture, fixture.replayed())) {
                assertClonedIndicatedGuiltyPresent(aggregate, aggregate.aggregateApplicationOffence(0, 0));
                assertThat(aggregate.aggregateCurrentValues(0, 0), is(ApplicationOffenceValues.of(restored)));
                assertThat(aggregate.history().entered(aggregate.applicationId(0), aggregate.offenceId(0, 0)),
                        is(aggregate.history().cloned(aggregate.applicationId(0), aggregate.offenceId(0, 0))));
            }
        }

        @Test
        void hearingExtendedWithTheClonedIndicatedGuiltyAfterASharedGrantReappliesTheClear() {
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withClonedIndicatedGuilty()
                    .withApplication(STAT_DEC, SubjectType.INDIVIDUAL, 1).initiate();
            fixture.share(singletonList(fixture.applicationResult(0, G)));

            final List<JsonNode> adjusted = clonedValuesAdjusted(fixture.extendWithApplication(0));

            assertThat(adjusted, hasSize(1));
            assertThat(changedFields(offenceEntry(adjusted.get(0), fixture.offenceId(0, 0))), containsInAnyOrder("indicatedPlea", "convictionDate"));
            assertThat(fixture.aggregateApplicationOffence(0, 0).getIndicatedPlea(), is(nullValue()));
            assertThat(fixture.aggregateCurrentValues(0, 0), is(ApplicationOffenceValues.NONE));
        }

        @Test
        void reopenIsNotAdjustedAtShare() {
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withClonedIndicatedGuilty()
                    .withApplication(ClonedValuesFixture.REOPEN, SubjectType.INDIVIDUAL, 1).initiate();

            final List<Object> events = fixture.share(singletonList(fixture.applicationResult(0, G)));

            assertThat(clonedValuesAdjusted(events), is(empty()));
            assertClonedIndicatedGuiltyPresent(fixture, fixture.sharedApplicationOffence(resultsShared(events), 0, 0));
        }

        private void assertClonedIndicatedGuiltyPresent(final ClonedValuesFixture fixture, final Offence offence) {
            assertThat(offence.getIndicatedPlea().getIndicatedPleaValue(), is(IndicatedPleaValue.INDICATED_GUILTY));
            assertThat(offence.getIndicatedPlea().getOriginatingHearingId(), is(fixture.originatingHearingId()));
            assertThat(offence.getConvictionDate(), is(fixture.originalConvictionDate()));
            assertThat(pleaAndVerdictFieldsPresent(offence), contains("indicatedPlea"));
        }

        private List<String> pleaAndVerdictFieldsPresent(final Offence offence) {
            final List<String> present = new ArrayList<>();
            if (offence.getPlea() != null) {
                present.add("plea");
            }
            if (offence.getIndicatedPlea() != null) {
                present.add("indicatedPlea");
            }
            if (offence.getVerdict() != null) {
                present.add("verdict");
            }
            return present;
        }
    }

    /**
     * The hearing UI can re-submit every offence's plea when the adviser changes one (CHD-3552). A cloned value
     * re-submitted unchanged keeps its originating hearing, so it is still cloned at the share.
     */
    @Nested
    class UnchangedClonedValues {

        @ParameterizedTest(name = "plea re-submitted unchanged alongside changed ones is cleared on grant - {0}")
        @ValueSource(strings = {STAT_DEC, STAT_DEC_SJP})
        void pleaResubmittedUnchangedIsClearedOnGrant(final String type) {
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(type, SubjectType.INDIVIDUAL, 3).initiate();
            fixture.enterPlea(0, 0, NOT_GUILTY);
            fixture.enterPlea(0, 1, NOT_GUILTY);

            final List<Object> resubmitted = fixture.resubmitHeldPlea(0, 2);

            assertThat(indexOf(resubmitted, ConvictionDateAdded.class), is(-1));
            assertThat(indexOf(resubmitted, ConvictionDateRemoved.class), is(-1));
            assertClonedValuesPresent(fixture, fixture.aggregateApplicationOffence(0, 2));

            final ResultsSharedV3 shared = resultsShared(fixture.share(singletonList(fixture.applicationResult(0, G))));

            for (final int offence : List.of(0, 1)) {
                final Offence entered = fixture.sharedApplicationOffence(shared, 0, offence);
                assertThat(entered.getPlea().getPleaValue(), is(NOT_GUILTY));
                assertThat(entered.getPlea().getOriginatingHearingId(), is(fixture.hearingId()));
                assertThat(entered.getVerdict(), is(nullValue()));
            }
            assertCleared(fixture.sharedApplicationOffence(shared, 0, 2));
            for (final ClonedValuesFixture aggregate : List.of(fixture, fixture.replayed())) {
                assertThat(aggregate.aggregateCurrentValues(0, 2), is(ApplicationOffenceValues.NONE));
            }
        }

        @Test
        void pleaResubmittedUnchangedKeepsItsOriginatingHearingWhenReplayed() {
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(STAT_DEC, SubjectType.INDIVIDUAL, 1).initiate();
            fixture.resubmitHeldPlea(0, 0);

            // the aggregate is rebuilt from the stored events, as for every command after this one
            final ClonedValuesFixture replayed = fixture.replayed();

            assertClonedValuesPresent(replayed, replayed.aggregateApplicationOffence(0, 0));
            assertThat(replayed.aggregateCurrentValues(0, 0).getPlea().getOriginatingHearingId(), is(fixture.originatingHearingId()));
            assertCleared(replayed.sharedApplicationOffence(resultsShared(replayed.share(singletonList(replayed.applicationResult(0, G)))), 0, 0));
        }

        @Test
        void pleaResubmittedUnchangedIsRestoredWhenRefused() {
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(STAT_DEC, SubjectType.INDIVIDUAL, 1).initiate();
            fixture.resubmitHeldPlea(0, 0);

            final ResultsSharedV3 shared = resultsShared(fixture.share(singletonList(fixture.applicationResult(0, RFSD))));

            assertClonedValuesPresent(fixture, fixture.sharedApplicationOffence(shared, 0, 0));
        }

        @Test
        void pleaEnteredAtTheHearingAndResubmittedStaysEnteredAtTheHearing() {
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(STAT_DEC, SubjectType.INDIVIDUAL, 1).initiate();
            fixture.enterPlea(0, 0, NOT_GUILTY);

            fixture.resubmitHeldPlea(0, 0);

            final ResultsSharedV3 shared = resultsShared(fixture.share(singletonList(fixture.applicationResult(0, G))));
            final Offence offence = fixture.sharedApplicationOffence(shared, 0, 0);
            assertThat(offence.getPlea().getPleaValue(), is(NOT_GUILTY));
            assertThat(offence.getPlea().getOriginatingHearingId(), is(fixture.hearingId()));
        }

        @Test
        void indicatedPleaResubmittedUnchangedIsClearedOnGrant() {
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withClonedIndicatedGuilty()
                    .withApplication(STAT_DEC_SJP, SubjectType.INDIVIDUAL, 1).initiate();

            final List<Object> resubmitted = fixture.resubmitHeldIndicatedPlea(0, 0);

            assertThat(indexOf(resubmitted, ConvictionDateAdded.class), is(-1));
            assertThat(fixture.aggregateApplicationOffence(0, 0).getIndicatedPlea().getOriginatingHearingId(), is(fixture.originatingHearingId()));

            final ResultsSharedV3 shared = resultsShared(fixture.share(singletonList(fixture.applicationResult(0, G))));

            final Offence offence = fixture.sharedApplicationOffence(shared, 0, 0);
            assertThat(offence.getIndicatedPlea(), is(nullValue()));
            assertThat(offence.getConvictionDate(), is(nullValue()));
        }

        @Test
        void unchangedVerdictEnteredAtTheHearingIsStillEnteredAtTheHearing() {
            // the UI sends a verdict only when the adviser changes it, so a verdict is always entered at the hearing
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(STAT_DEC, SubjectType.INDIVIDUAL, 1).initiate();
            fixture.enterVerdict(0, 0, GUILTY);

            final ResultsSharedV3 shared = resultsShared(fixture.share(singletonList(fixture.applicationResult(0, G))));

            final Offence offence = fixture.sharedApplicationOffence(shared, 0, 0);
            assertThat(offence.getVerdict().getOriginatingHearingId(), is(fixture.hearingId()));
            assertThat(offence.getPlea(), is(nullValue()));
        }

        @Test
        void outsideAStatDecAResubmittedPleaIsEnteredAtTheHearingAsBefore() {
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(REOPEN, SubjectType.INDIVIDUAL, 1).initiate();

            fixture.resubmitHeldPlea(0, 0);

            assertThat(fixture.aggregateApplicationOffence(0, 0).getPlea().getOriginatingHearingId(), is(fixture.hearingId()));
        }
    }

    @Nested
    class Guards {

        @Test
        void hearingExtendedWithTheClonedValuesAfterASharedGrantReappliesTheClear() {
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(STAT_DEC, SubjectType.INDIVIDUAL, 1).initiate();
            fixture.share(singletonList(fixture.applicationResult(0, G)));

            final List<Object> events = fixture.extendWithApplication(0);

            final List<JsonNode> adjusted = clonedValuesAdjusted(events);
            assertThat(adjusted, hasSize(1));
            assertThat(adjusted.get(0).path("adjustment").asText(), is("CLEARED"));
            assertThat(adjusted.get(0).path("resultDefinitionId").asText(), is(G.toString()));
            assertThat(adjusted.get(0).path("hearingDay").asText(), is(fixture.hearingDay(0).toString()));
            assertThat(indexOfClonedValuesAdjusted(events), is(events.size() - 1));
            for (final ClonedValuesFixture aggregate : List.of(fixture, fixture.replayed())) {
                assertCleared(aggregate.aggregateApplicationOffence(0, 0));
                assertThat(aggregate.aggregateCurrentValues(0, 0), is(ApplicationOffenceValues.NONE));
            }
        }

        @Test
        void hearingExtendedBeforeAnyShareChangesNothing() {
            final ClonedValuesFixture fixture = new ClonedValuesFixture().withApplication(STAT_DEC, SubjectType.INDIVIDUAL, 1).initiate();

            assertThat(clonedValuesAdjusted(fixture.extendWithApplication(0)), is(empty()));
            assertClonedValuesPresent(fixture, fixture.aggregateApplicationOffence(0, 0));
        }
    }

    private static JsonNode offenceEntry(final JsonNode event, final UUID offenceId) {
        for (final JsonNode entry : event.path("offences")) {
            if (offenceId.toString().equals(entry.path("offenceId").asText())) {
                return entry;
            }
        }
        throw new AssertionError("no offence entry for " + offenceId);
    }

    /** The fields whose value differs between the entry's previous and adjusted values. */
    private static List<String> changedFields(final JsonNode entry) {
        final List<String> fields = new ArrayList<>();
        for (final String field : List.of("plea", "indicatedPlea", "verdict", "convictionDate")) {
            if (!entry.path("previous").path(field).equals(entry.path("adjusted").path(field))) {
                fields.add(field);
            }
        }
        return fields;
    }

    private static List<SharedResultsCommandResultLineV2> amendGrantToRefusal(final ClonedValuesFixture fixture, final UUID grantLineId) {
        final ZonedDateTime amendedAt = ZonedDateTime.now();
        return asList(
                fixture.applicationResult(0, G, grantLineId, true, amendedAt),
                fixture.applicationResult(0, RFSD, randomUUID(), false, amendedAt));
    }

    private static void assertCleared(final Offence offence) {
        assertThat(offence.getPlea(), is(nullValue()));
        assertThat(offence.getVerdict(), is(nullValue()));
        assertThat(offence.getConvictionDate(), is(nullValue()));
    }

    private static void assertClonedValuesPresent(final ClonedValuesFixture fixture, final Offence offence) {
        assertThat(offence.getPlea().getOriginatingHearingId(), is(fixture.originatingHearingId()));
        assertThat(offence.getPlea().getPleaValue(), is(GUILTY));
        assertThat(offence.getVerdict().getOriginatingHearingId(), is(fixture.originatingHearingId()));
        assertThat(offence.getConvictionDate(), is(fixture.originalConvictionDate()));
    }
}
