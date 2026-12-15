package uk.gov.moj.cpp.hearing.it;

import static com.jayway.jsonpath.matchers.JsonPathMatchers.isJson;
import static com.jayway.jsonpath.matchers.JsonPathMatchers.withJsonPath;
import static com.jayway.jsonpath.matchers.JsonPathMatchers.withoutJsonPath;
import static java.util.Collections.emptyList;
import static java.util.Collections.singletonList;
import static java.util.Arrays.asList;
import static java.util.Optional.ofNullable;
import static java.util.UUID.randomUUID;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static uk.gov.justice.core.courts.HearingDay.hearingDay;
import static uk.gov.justice.core.courts.JurisdictionType.CROWN;
import static uk.gov.justice.core.courts.HearingLanguage.ENGLISH;
import static uk.gov.justice.services.test.utils.core.random.RandomGenerator.PAST_LOCAL_DATE;
import static uk.gov.justice.services.test.utils.core.random.RandomGenerator.STRING;
import static uk.gov.moj.cpp.hearing.it.Queries.getHearingPollForMatch;
import static uk.gov.moj.cpp.hearing.it.Utilities.listenFor;
import static org.hamcrest.Matchers.is;
import static uk.gov.moj.cpp.hearing.command.initiate.InitiateHearingCommand.initiateHearingCommand;
import static uk.gov.moj.cpp.hearing.it.UseCases.initiateHearing;
import static uk.gov.moj.cpp.hearing.it.UseCases.shareResultsPerDayForTheFirstTime;
import static uk.gov.moj.cpp.hearing.steps.HearingStepDefinitions.givenAUserHasLoggedInAsACourtClerk;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.InitiateHearingCommandTemplates.standardInitiateHearingTemplate;
import static uk.gov.moj.cpp.hearing.test.CoreTestTemplates.defaultArguments;
import static uk.gov.moj.cpp.hearing.test.CoreTestTemplates.DefendantType.PERSON;
import static uk.gov.moj.cpp.hearing.test.CoreTestTemplates.CoreTemplateArguments.toMap;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.SaveDraftResultsCommandTemplates.saveDraftResultCommandTemplate;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.SaveDraftResultsCommandTemplates.saveDraftResultCommandTemplateWithApplicationAndOffence;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.ShareResultsCommandTemplates.basicShareResultsCommandV2Template;
import static uk.gov.moj.cpp.hearing.test.matchers.BeanMatcher.isBean;
import static uk.gov.moj.cpp.hearing.utils.ReferenceDataStub.stubGetAllResultDefinitions;
import static uk.gov.moj.cpp.hearing.utils.ResultDefinitionUtil.getCategoryForResultDefinition;
import static uk.gov.moj.cpp.hearing.utils.StubNowsReferenceData.setupNowsReferenceData;
import static uk.gov.moj.cpp.hearing.utils.RestUtils.DEFAULT_POLL_TIMEOUT_IN_MILLIS;
import static uk.gov.moj.cpp.hearing.utils.WireMockStubUtils.stubUsersAndGroupsUserRoles;

import uk.gov.justice.core.courts.CourtCentre;
import uk.gov.justice.core.courts.Hearing;
import uk.gov.justice.core.courts.Defendant;
import uk.gov.justice.core.courts.HearingDay;
import uk.gov.justice.core.courts.Prompt;
import uk.gov.justice.core.courts.ResultLine;
import uk.gov.justice.core.courts.Target;
import uk.gov.moj.cpp.hearing.command.initiate.InitiateHearingCommand;
import uk.gov.moj.cpp.hearing.command.result.ShareDaysResultsCommand;
import uk.gov.moj.cpp.hearing.it.Utilities.EventListener;
import uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.resultdefinition.AllResultDefinitions;
import uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.resultdefinition.ResultDefinition;
import uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.HearingDayCustodialEstablishmentDetails;
import uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.HearingDetailsResponse;
import uk.gov.moj.cpp.hearing.test.CoreTestTemplates;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.HashMap;
import java.util.UUID;
import java.util.Map;

import com.jayway.jsonpath.ReadContext;
import org.hamcrest.Matcher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * CHD-2926: the custodial establishment of a multi-day hearing, per day, through the real stack. A
 * result is shared through {@code hearing.share-days-results}, so the results-shared processor sends
 * {@code hearing.command.record-hearing-day-custodial-establishment}, and the days are read back from
 * {@code hearing.get.hearing}.
 *
 * <p>The hearing's days are all in the future (tomorrow onwards), so the future-date rule never
 * hides a day here.
 */
@SuppressWarnings("squid:S2699")
class HearingDayCustodialEstablishmentIT extends AbstractIT {

    private static final String LISTING_OFFICER_USER_GROUP = "Listing Officer";

    private static final LocalDate DAY_1 = LocalDate.now(ZoneId.of("Europe/London")).plusDays(1);
    private static final LocalDate DAY_2 = DAY_1.plusDays(1);
    private static final LocalDate DAY_3 = DAY_1.plusDays(2);

    private static final String PRISON = "HMP Example";
    private static final String OTHER_PRISON = "HMP Sample";
    private static final String THIRD_PRISON = "HMP Third";
    private static final String PRISON_PROMPT_REFERENCE = "prisonOrganisationName";

    private final UUID userId = randomUUID();
    private InitiateHearingCommand initiateHearingCommand;
    private UUID hearingId;

    @BeforeEach
    void givenACourtClerk() {
        givenAUserHasLoggedInAsACourtClerk(userId);
        stubUsersAndGroupsUserRoles(userId);
    }

    /**
     * AC1 and AC5, end to end, for two defendants of one case. On day 1 one share gives each defendant
     * a different custodial establishment; each one is recorded on every later, unshared day for that
     * defendant only, not on the shared day itself. On day 2 a new establishment is shared for
     * defendant A alone: A's day 3 changes, A's day 2 (the shared day) keeps the day-1 value, and
     * defendant B's days are not touched. On day 3, the last day, a new prison for each defendant
     * changes nothing. The days are read as Manage
     * Hearing reads them, from {@code hearing.get.hearing}. Each share goes through
     * {@code hearing.share-days-results}, the results-shared processor and the new command.
     *
     * <p>Each share also publishes {@code public.hearing.hearing-day-custodial-establishment-recorded}
     * with the hearing's full state, the same rows the query returns: after day 2 that is still both
     * defendants' day 2 and day 3, with only A's day 3 changed.
     */
    @Test
    void eachDefendantsCustodialEstablishmentIsShownOnEveryLaterUnsharedDayUntilChanged() {
        final Map<UUID, List<UUID>> twoDefendantsWithOneOffenceEach = new HashMap<>();
        twoDefendantsWithOneOffenceEach.put(randomUUID(), asList(randomUUID()));
        twoDefendantsWithOneOffenceEach.put(randomUUID(), asList(randomUUID()));
        givenAThreeDayHearingStartingTomorrow(initiateHearingCommand()
                .setHearing(CoreTestTemplates.hearing(defaultArguments()
                        .setStructure(toMap(randomUUID(), twoDefendantsWithOneOffenceEach))
                        .setDefendantType(PERSON)
                        .setHearingLanguage(ENGLISH)
                        .setJurisdictionType(CROWN)).build()));
        final LocalDate orderDate = PAST_LOCAL_DATE.next();
        final ResultDefinition prisonResultDefinition = givenAPrisonResultDefinition(orderDate);
        final List<Defendant> defendants = initiateHearingCommand.getHearing().getProsecutionCases().get(0).getDefendants();
        final UUID defendantA = defendants.get(0).getId();
        final UUID defendantB = defendants.get(1).getId();

        final List<HearingDayCustodialEstablishmentDetails> afterDay1 = List.of(
                details(defendantA, DAY_2, PRISON),
                details(defendantA, DAY_3, PRISON),
                details(defendantB, DAY_2, OTHER_PRISON),
                details(defendantB, DAY_3, OTHER_PRISON));
        shareDayAndExpect(afterDay1, DAY_1,
                withPrisonResult(caseTarget(orderDate, DAY_1, defendants.get(0)), prisonResultDefinition, PRISON),
                withPrisonResult(caseTarget(orderDate, DAY_1, defendants.get(1)), prisonResultDefinition, OTHER_PRISON));

        // Defendant B is not in the day-2 share, and is still in the full state.
        final List<HearingDayCustodialEstablishmentDetails> afterDay2 = List.of(
                details(defendantA, DAY_2, PRISON),
                details(defendantA, DAY_3, THIRD_PRISON),
                details(defendantB, DAY_2, OTHER_PRISON),
                details(defendantB, DAY_3, OTHER_PRISON));
        shareDayAndExpect(afterDay2,
                DAY_2, withPrisonResult(caseTarget(orderDate, DAY_2, defendants.get(0)), prisonResultDefinition, THIRD_PRISON));

        // Day 3 is the last day: a new prison for each defendant on it changes nothing, because the shared
        // day itself is not recorded and there is no later day.
        shareDayAndExpect(afterDay2, DAY_3,
                withPrisonResult(caseTarget(orderDate, DAY_3, defendants.get(0)), prisonResultDefinition, PRISON),
                withPrisonResult(caseTarget(orderDate, DAY_3, defendants.get(1)), prisonResultDefinition, THIRD_PRISON));
    }

    /**
     * AC5, application route: a non-standalone application (it has a linked case) whose linked-case
     * offence is resulted with a prison prompt on day 1. The establishment is recorded for the
     * application's subject (its {@code subject.id}) on every later day, not on day 1 itself. A
     * different prison shared on day 2 then updates day 3 only; day 2, the shared day, keeps the
     * day-1 value. A third prison shared on day 3, the last day, changes nothing.
     *
     * <p>Each share also publishes {@code public.hearing.hearing-day-custodial-establishment-recorded}
     * with the hearing id and the hearing's full state, in the query's item shape.
     */
    @Test
    void aCustodialEstablishmentSharedOnALinkedApplicationIsShownForItsSubjectUntilChanged() {
        givenAThreeDayHearingStartingTomorrow(standardInitiateHearingTemplate());
        final LocalDate orderDate = PAST_LOCAL_DATE.next();
        final ResultDefinition prisonResultDefinition = givenAPrisonResultDefinition(orderDate);
        final UUID subjectId = initiateHearingCommand.getHearing().getCourtApplications().get(0).getSubject().getId();

        shareDayAndExpect(List.of(
                        details(subjectId, DAY_2, PRISON),
                        details(subjectId, DAY_3, PRISON)),
                DAY_1, withPrisonResult(saveDraftResultCommandTemplateWithApplicationAndOffence(initiateHearingCommand, orderDate, DAY_1).getTarget(),
                        prisonResultDefinition, PRISON));

        final List<HearingDayCustodialEstablishmentDetails> afterDay2 = List.of(
                details(subjectId, DAY_2, PRISON),
                details(subjectId, DAY_3, OTHER_PRISON));
        shareDayAndExpect(afterDay2,
                DAY_2, withPrisonResult(saveDraftResultCommandTemplateWithApplicationAndOffence(initiateHearingCommand, orderDate, DAY_2).getTarget(),
                        prisonResultDefinition, OTHER_PRISON));

        // Day 3 is the last day: a new prison on it changes nothing.
        shareDayAndExpect(afterDay2,
                DAY_3, withPrisonResult(saveDraftResultCommandTemplateWithApplicationAndOffence(initiateHearingCommand, orderDate, DAY_3).getTarget(),
                        prisonResultDefinition, THIRD_PRISON));
    }

    /**
     * A multi-day share whose result has no custodial establishment still publishes
     * {@code public.hearing.hearing-day-custodial-establishment-recorded} with the full state: the
     * hearing id only before anything is recorded, and the earlier values, unchanged, afterwards.
     */
    @Test
    void aShareWithoutACustodialEstablishmentPublishesTheUnchangedFullState() {
        givenAThreeDayHearingStartingTomorrow(standardInitiateHearingTemplate());
        final LocalDate orderDate = PAST_LOCAL_DATE.next();
        final ResultDefinition prisonResultDefinition = givenAPrisonResultDefinition(orderDate);
        final Defendant defendant = initiateHearingCommand.getHearing().getProsecutionCases().get(0).getDefendants().get(0);

        shareDayAndExpect(List.of(), DAY_1, withoutCustodialEstablishment(caseTarget(orderDate, DAY_1, defendant), prisonResultDefinition));

        final List<HearingDayCustodialEstablishmentDetails> afterDay2 = List.of(
                details(defendant.getId(), DAY_3, PRISON));
        shareDayAndExpect(afterDay2, DAY_2, withPrisonResult(caseTarget(orderDate, DAY_2, defendant), prisonResultDefinition, PRISON));

        shareDayAndExpect(afterDay2, DAY_3, withoutCustodialEstablishment(caseTarget(orderDate, DAY_3, defendant), prisonResultDefinition));
    }

    private static HearingDayCustodialEstablishmentDetails details(final UUID personId, final LocalDate hearingDate, final String establishment) {
        return new HearingDayCustodialEstablishmentDetails(personId, hearingDate, establishment);
    }

    /**
     * Shares the targets for the day, then checks that the public event carries exactly the
     * expected full state and that the query returns the same rows.
     */
    private void shareDayAndExpect(final List<HearingDayCustodialEstablishmentDetails> expected, final LocalDate hearingDay, final Target... targets) {
        try (final EventListener published = listenForFullState(expected)) {
            shareDay(hearingDay, targets);
            published.waitFor();
        }
        if (expected.isEmpty()) {
            // The query leaves the field out when the hearing has no row.
            getHearingPollForMatch(hearingId, isBean(HearingDetailsResponse.class)
                    .with(HearingDetailsResponse::getHearingDayCustodialEstablishments, nullValue()));
        } else {
            getHearingPollForMatch(hearingId, isBean(HearingDetailsResponse.class)
                    .with(HearingDetailsResponse::getHearingDayCustodialEstablishments,
                            containsInAnyOrder(expected.toArray(HearingDayCustodialEstablishmentDetails[]::new))));
        }
    }

    /**
     * Listens on the public topic for this hearing's
     * {@code public.hearing.hearing-day-custodial-establishment-recorded} carrying exactly the given
     * items, in any order, or no list when none are given.
     */
    private EventListener listenForFullState(final List<HearingDayCustodialEstablishmentDetails> expected) {
        final List<Matcher<? super ReadContext>> matchers = new ArrayList<>();
        matchers.add(withJsonPath("$.hearingId", is(hearingId.toString())));
        if (expected.isEmpty()) {
            // The list is left out when the hearing has no custodial establishment.
            matchers.add(withoutJsonPath("$.hearingDayCustodialEstablishments"));
        } else {
            matchers.add(withJsonPath("$.hearingDayCustodialEstablishments", hasSize(expected.size())));
        }
        for (final HearingDayCustodialEstablishmentDetails item : expected) {
            matchers.add(withJsonPath("$.hearingDayCustodialEstablishments[?(@.personId == '" + item.getPersonId()
                    + "' && @.hearingDate == '" + item.getHearingDate() + "')].establishment", contains(item.getEstablishment())));
        }
        return listenFor("public.hearing.hearing-day-custodial-establishment-recorded", DEFAULT_POLL_TIMEOUT_IN_MILLIS)
                .withFilter(isJson(allOf(matchers)));
    }

    private void givenAThreeDayHearingStartingTomorrow(final InitiateHearingCommand command) {
        command.getHearing().setHearingDays(List.of(day(DAY_1, 0), day(DAY_2, 1), day(DAY_3, 2)));
        initiateHearingCommand = initiateHearing(getRequestSpec(), command);
        hearingId = initiateHearingCommand.getHearing().getId();
    }

    /**
     * A draft target on the defendant's first offence for the given day, built with the standard
     * template, which targets the first defendant.
     */
    private Target caseTarget(final LocalDate orderDate, final LocalDate hearingDay, final Defendant defendant) {
        return saveDraftResultCommandTemplate(initiateHearingCommand, orderDate, hearingDay).getTarget()
                .setDefendantId(defendant.getId())
                .setOffenceId(defendant.getOffences().get(0).getId());
    }

    /**
     * Stubs the reference data a share needs, with a result definition carrying a prison prompt, and
     * returns that definition. The order date should be a random past date, as the other share ITs
     * use: the processor caches result definitions per reference date, so a date another test already
     * loaded would not hold the prison definition.
     */
    private ResultDefinition givenAPrisonResultDefinition(final LocalDate orderDate) {
        final ResultDefinition prisonResultDefinition = prisonResultDefinition();
        setupNowsReferenceData(orderDate);
        stubGetAllResultDefinitions(orderDate, AllResultDefinitions.allResultDefinitions().setResultDefinitions(singletonList(prisonResultDefinition)));
        stubReferenceDataForShare(initiateHearingCommand.getHearing());
        return prisonResultDefinition;
    }

    /**
     * Sets the target's result line to a new result with the prison prompt set to the given
     * establishment, and returns the target.
     */
    private static Target withPrisonResult(final Target target, final ResultDefinition prisonResultDefinition, final String prison) {
        final uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.resultdefinition.Prompt prisonPrompt = prisonResultDefinition.getPrompts().get(0);
        final ResultLine resultLine = target.getResultLines().get(0);
        resultLine.setResultDefinitionId(prisonResultDefinition.getId());
        resultLine.setPrompts(singletonList(Prompt.prompt()
                .withId(prisonPrompt.getId())
                .withLabel(prisonPrompt.getLabel())
                .withValue(prison)
                .withPromptRef(PRISON_PROMPT_REFERENCE)
                .build()));
        return target;
    }

    /**
     * The prison result with no prompt, so the share records no custodial establishment.
     */
    private static Target withoutCustodialEstablishment(final Target target, final ResultDefinition prisonResultDefinition) {
        final Target withPrison = withPrisonResult(target, prisonResultDefinition, PRISON);
        withPrison.getResultLines().get(0).setPrompts(emptyList());
        return withPrison;
    }

    /**
     * Shares the given targets' results for the given day, in one share, for the first time.
     */
    private void shareDay(final LocalDate hearingDay, final Target... targets) {
        final ShareDaysResultsCommand shareDaysResultsCommand = basicShareResultsCommandV2Template();
        shareDaysResultsCommand.setHearingDay(hearingDay);
        shareResultsPerDayForTheFirstTime(getRequestSpec(), hearingId, shareDaysResultsCommand, asList(targets));
    }

    /**
     * A result definition with a prison prompt, built as the other share ITs build theirs
     * (for example {@code CrackedAndIneffectiveHearingIT}), with the prompt's reference set to
     * {@code prisonOrganisationName}.
     */
    private static ResultDefinition prisonResultDefinition() {
        final UUID resultDefinitionId = randomUUID();
        return ResultDefinition.resultDefinition()
                .setId(resultDefinitionId)
                .setRank(1)
                .setIsAvailableForCourtExtract(true)
                .setUserGroups(singletonList(LISTING_OFFICER_USER_GROUP))
                .setFinancial("N")
                .setCategory(getCategoryForResultDefinition(resultDefinitionId))
                .setLabel(STRING.next())
                .setWelshLabel(STRING.next())
                // Required when a share has more than one line: the processor orders the lines by short code.
                .setShortCode(STRING.next())
                .setPrompts(singletonList(uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.resultdefinition.Prompt.prompt()
                        .setId(randomUUID())
                        .setMandatory(true)
                        .setLabel(STRING.next())
                        .setWelshLabel(STRING.next())
                        .setUserGroups(singletonList(LISTING_OFFICER_USER_GROUP))
                        .setReference(PRISON_PROMPT_REFERENCE)));
    }

    /**
     * The reference-data stubs the results-shared processor needs, as {@code ShareResultsIT} sets them
     * up for a per-day share.
     */
    private void stubReferenceDataForShare(final Hearing hearing) {
        final CourtCentre courtCentre = hearing.getCourtCentre();
        hearing.getProsecutionCases().forEach(prosecutionCase -> stubLjaDetails(courtCentre, prosecutionCase.getProsecutionCaseIdentifier().getProsecutionAuthorityId()));
        ofNullable(hearing.getCourtApplications()).stream().flatMap(Collection::stream).forEach(courtApplication -> {
            ofNullable(courtApplication.getCourtApplicationCases()).stream().flatMap(Collection::stream)
                    .forEach(courtApplicationCase -> stubLjaDetails(courtCentre, courtApplicationCase.getProsecutionCaseIdentifier().getProsecutionAuthorityId()));
            ofNullable(courtApplication.getCourtOrder()).stream().flatMap(courtOrder -> courtOrder.getCourtOrderOffences().stream())
                    .forEach(courtOrderOffence -> stubLjaDetails(courtCentre, courtOrderOffence.getProsecutionCaseIdentifier().getProsecutionAuthorityId()));
        });
        stubCourtRoom(hearing);
    }

    private static HearingDay day(final LocalDate date, final int sequence) {
        return hearingDay()
                .withSittingDay(date.atTime(10, 0).atZone(ZoneOffset.UTC))
                .withListedDurationMinutes(30)
                .withListingSequence(sequence)
                .build();
    }
}
