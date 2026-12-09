package uk.gov.moj.cpp.hearing.it;

import static com.jayway.jsonpath.matchers.JsonPathMatchers.isJson;
import static com.jayway.jsonpath.matchers.JsonPathMatchers.withJsonPath;
import static java.util.Collections.singletonList;
import static java.util.UUID.fromString;
import static java.util.UUID.randomUUID;
import static org.hamcrest.CoreMatchers.allOf;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static uk.gov.justice.core.courts.DelegatedPowers.delegatedPowers;
import static uk.gov.justice.core.courts.HearingLanguage.ENGLISH;
import static uk.gov.justice.core.courts.JurisdictionType.CROWN;
import static uk.gov.justice.services.test.utils.core.random.RandomGenerator.PAST_LOCAL_DATE;
import static uk.gov.moj.cpp.hearing.it.Queries.getHearingPollForMatch;
import static uk.gov.moj.cpp.hearing.it.UseCases.shareResultsPerDay;
import static uk.gov.moj.cpp.hearing.it.Utilities.listenFor;
import static uk.gov.moj.cpp.hearing.steps.HearingStepDefinitions.givenAUserHasLoggedInAsACourtClerk;
import static uk.gov.moj.cpp.hearing.test.CommandHelpers.h;
import static uk.gov.moj.cpp.hearing.test.CoreTestTemplates.CoreTemplateArguments.toMap;
import static uk.gov.moj.cpp.hearing.test.CoreTestTemplates.DefendantType.PERSON;
import static uk.gov.moj.cpp.hearing.test.CoreTestTemplates.defaultArguments;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.SaveDraftResultsCommandTemplates.saveDraftResultCommandTemplate;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.ShareResultsCommandTemplates.basicShareResultsCommandV2Template;
import static uk.gov.moj.cpp.hearing.test.TestUtilities.with;
import static uk.gov.moj.cpp.hearing.test.matchers.BeanMatcher.isBean;
import static uk.gov.moj.cpp.hearing.utils.CourtSchedulerStub.getUnconfirmedBookingWasCalledFor;
import static uk.gov.moj.cpp.hearing.utils.CourtSchedulerStub.stubBookingStatus;
import static uk.gov.moj.cpp.hearing.utils.CourtSchedulerStub.stubGetUnconfirmedBooking;
import static uk.gov.moj.cpp.hearing.utils.CourtSchedulerStub.stubGetUnconfirmedBookingEmpty;
import static uk.gov.moj.cpp.hearing.utils.CourtSchedulerStub.stubGetUnconfirmedBookingFails;
import static uk.gov.moj.cpp.hearing.utils.CourtSchedulerStub.stubGetUnconfirmedBookingWithMultipleSlots;
import static uk.gov.moj.cpp.hearing.utils.RestUtils.DEFAULT_POLL_TIMEOUT_IN_SEC;

import uk.gov.justice.core.courts.DelegatedPowers;
import uk.gov.justice.core.courts.Hearing;
import uk.gov.justice.core.courts.Prompt;
import uk.gov.justice.core.courts.Target;
import uk.gov.moj.cpp.hearing.command.initiate.InitiateHearingCommand;
import uk.gov.moj.cpp.hearing.command.result.SaveDraftResultCommand;
import uk.gov.moj.cpp.hearing.command.result.ShareDaysResultsCommand;
import uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.HearingDetailsResponse;
import uk.gov.moj.cpp.hearing.test.CommandHelpers;
import uk.gov.moj.cpp.hearing.test.CoreTestTemplates;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.restassured.path.json.JsonPath;
import org.junit.jupiter.api.Test;

/**
 * Integration tests for the week-commencing booking check that runs at share-days-results.
 * Each test covers one validation path in WeekCommencingBookingValidator; the validator is
 * exercised via the real share handler against WireMocked courtscheduler endpoints.
 *
 * <p>All six tests use the same NHCCS result definition id
 * ({@code fbed768b-ee95-4434-87c8-e81cbc8d24c8}) that the validator uses to identify Crown next
 * hearing lines. Tests 1–5 expect a {@code results-validation-failed} event and no
 * {@code results-shared-v3}; test 6 expects no {@code results-validation-failed} with the WC rule
 * and confirms the GET call was never made.
 */
@SuppressWarnings({"squid:S2699"})
public class ShareDaysResultsWeekCommencingBookingIT extends AbstractIT {

    private static final UUID NHCCS_DEF_ID = fromString("fbed768b-ee95-4434-87c8-e81cbc8d24c8");
    private static final String WC_BOOKING_RULE = "WEEK_COMMENCING_BOOKING";
    // A Monday — used as the weekCommencing date on result lines.
    private static final String WC_DATE = "2025-11-17";
    // The following Monday — used to trigger a WC_WEEK_MISMATCH when the slot lands here.
    private static final String WC_DATE_OTHER_WEEK = "2025-11-24";

    // Mirror of WeekCommencingBookingValidator message constants (validator module not on IT classpath).
    private static final String NOT_CHECKED_MESSAGE = "The week commencing session could not be checked. Try sharing again.";
    private static final String MULTIPLE_SESSIONS_MESSAGE = "A week commencing booking must hold exactly one session. Select a different session.";
    private static final String DATE_MISMATCH_MESSAGE = "The week commencing date does not match the booked session. Select the session for the week shown.";
    private static final String OVERSIZE_ESTIMATE_MESSAGE = "The hearing estimate exceeds 4 days (1440 minutes), the maximum for a week commencing session.";

    @Test
    void blocksWhenCourtSchedulerFailsToReturnSlots() {
        final String bookingId = randomUUID().toString();
        stubBookingStatus(bookingId, "RESERVED", true);
        stubGetUnconfirmedBookingFails(bookingId);

        final NhccsShare share = givenAnNhccsShareCommand(bookingId, WC_DATE, null);
        assertShareBlockedByWcCheck(share, NOT_CHECKED_MESSAGE);
    }

    @Test
    void blocksWhenNoSlotsAreReturnedForWcBooking() {
        final String bookingId = randomUUID().toString();
        stubBookingStatus(bookingId, "RESERVED", true);
        stubGetUnconfirmedBookingEmpty(bookingId);

        final NhccsShare share = givenAnNhccsShareCommand(bookingId, WC_DATE, null);
        assertShareBlockedByWcCheck(share, NOT_CHECKED_MESSAGE);
    }

    @Test
    void blocksWhenWcBookingResolvesToMoreThanOneSlot() {
        final String bookingId = randomUUID().toString();
        stubBookingStatus(bookingId, "RESERVED", true);
        stubGetUnconfirmedBookingWithMultipleSlots(bookingId, WC_DATE);

        final NhccsShare share = givenAnNhccsShareCommand(bookingId, WC_DATE, null);
        assertShareBlockedByWcCheck(share, MULTIPLE_SESSIONS_MESSAGE);
    }

    @Test
    void blocksWhenWcDateDoesNotMatchSessionDate() {
        final String bookingId = randomUUID().toString();
        stubBookingStatus(bookingId, "RESERVED", true);
        // Slot is booked for the following week — weekCommencing on the line says WC_DATE.
        stubGetUnconfirmedBooking(bookingId, WC_DATE_OTHER_WEEK);

        final NhccsShare share = givenAnNhccsShareCommand(bookingId, WC_DATE, null);
        assertShareBlockedByWcCheck(share, DATE_MISMATCH_MESSAGE);
    }

    @Test
    void blocksWhenHestExceedsMaximumForWcSession() {
        final String bookingId = randomUUID().toString();
        stubBookingStatus(bookingId, "RESERVED", true);
        stubGetUnconfirmedBooking(bookingId, WC_DATE);

        // 5 court days × 360 min/day = 1800 min; limit is 1440 (4 days).
        final NhccsShare share = givenAnNhccsShareCommand(bookingId, WC_DATE, "5 DAYS");
        assertShareBlockedByWcCheck(share, OVERSIZE_ESTIMATE_MESSAGE);
    }

    /**
     * A booking whose status is SHARED was confirmed at first share.  The WC validator must skip
     * it on re-share — no GET to {@code /unconfirmedBooking} should be made.
     */
    @Test
    void doesNotCallUnconfirmedBookingWhenBookingIsAlreadyShared() {
        final String bookingId = randomUUID().toString();
        // SHARED: session-availability passes (safeToShare=true); WC validator sees SHARED in
        // bookingStatuses and skips the booking.
        stubBookingStatus(bookingId, "SHARED", true);

        final NhccsShare share = givenAnNhccsShareCommand(bookingId, WC_DATE, null);

        // A WC-blocked validation-failed event would carry WC_BOOKING_RULE in rulesEvaluated.
        // Allow 5 s — enough for the handler to process; if no such event arrives the check
        // is unnecessary and the skip was correct.
        try (final Utilities.EventListener resultsSharedV3Listener = listenFor("hearing.events.results-shared-v3", "hearing.event")
                .withFilter(isJson(allOf(
                        withJsonPath("$.hearingId", is(share.hearing().getId().toString())),
                        withJsonPath("$.hearingDay", is(share.hearingDay().toString())))));
             final Utilities.EventListener wcBlockedListener = listenFor("hearing.events.results-validation-failed", "hearing.event")
                     .withFilter(isJson(allOf(
                             withJsonPath("$.hearingId", is(share.hearing().getId().toString())),
                             withJsonPath("$.rulesEvaluated", hasItem(WC_BOOKING_RULE)))))) {

            shareDaysResultWithCourtClerk(share.hearing(), share.targets(), share.hearingDay());

            wcBlockedListener.expectNoneWithin(5_000);
            resultsSharedV3Listener.waitFor();
        }

        assertThat(getUnconfirmedBookingWasCalledFor(bookingId), is(false));
    }

    // ── assertion helper ─────────────────────────────────────────────────────

    private void assertShareBlockedByWcCheck(final NhccsShare share, final String expectedErrorCode) {
        final Hearing hearing = share.hearing();
        try (final Utilities.EventListener resultsSharedV3Listener = listenFor("hearing.events.results-shared-v3", "hearing.event")
                .withFilter(isJson(allOf(
                        withJsonPath("$.hearingId", is(hearing.getId().toString())),
                        withJsonPath("$.hearingDay", is(share.hearingDay().toString())))));
             final Utilities.EventListener validationFailedListener = listenFor("hearing.events.results-validation-failed", "hearing.event")
                     .withFilter(isJson(allOf(
                             withJsonPath("$.hearingId", is(hearing.getId().toString())),
                             withJsonPath("$.hearingDay", is(share.hearingDay().toString())))))) {

            shareDaysResultWithCourtClerk(hearing, share.targets(), share.hearingDay());

            final JsonPath validationFailed = validationFailedListener.waitFor();

            assertThat(validationFailed.getBoolean("isValid"), is(false));
            assertThat(validationFailed.getList("rulesEvaluated"), hasItem(WC_BOOKING_RULE));
            final String wcIssue = "errors.validationIssues.findAll { it.ruleId == '" + WC_BOOKING_RULE + "' }[0]";
            assertThat(validationFailed.getString(wcIssue + ".severity"), is("ERROR"));
            assertThat(validationFailed.getList(wcIssue + ".affectedOffences.offenceId"), hasItem(share.offenceId().toString()));
            assertThat(validationFailed.getList(wcIssue + ".affectedOffences.message"), hasItem(expectedErrorCode));

            resultsSharedV3Listener.expectNone();
        }
    }

    // ── share command helper ─────────────────────────────────────────────────

    private ShareDaysResultsCommand shareDaysResultWithCourtClerk(final Hearing hearing,
                                                                   final List<Target> targets,
                                                                   final LocalDate hearingDay) {
        final DelegatedPowers courtClerk = delegatedPowers()
                .withFirstName("Andrew").withLastName("Eldritch")
                .withUserId(randomUUID()).build();
        final ShareDaysResultsCommand cmd = basicShareResultsCommandV2Template();
        cmd.setHearingDay(hearingDay);
        return shareResultsPerDay(getRequestSpec(), hearing.getId(),
                with(cmd, c -> c.setCourtClerk(courtClerk)), targets);
    }

    // ── NHCCS share setup ────────────────────────────────────────────────────

    private record NhccsShare(Hearing hearing, List<Target> targets, LocalDate hearingDay, UUID offenceId) {}

    /**
     * Creates a Crown hearing with a single prosecution case/defendant/offence, then builds a
     * share target whose result line carries the NHCCS result definition id plus week-commencing
     * prompts.  Reference data stubs are intentionally omitted: validators 1–5 block before the
     * aggregate, so no reference data calls are made.
     *
     * @param bookingId booking reference placed on the result line
     * @param wcDate    value for the {@code weekCommencing} prompt (yyyy-MM-dd)
     * @param hest      optional HEST value (e.g. {@code "5 DAYS"}); null omits the prompt
     */
    private NhccsShare givenAnNhccsShareCommand(final String bookingId,
                                                 final String wcDate,
                                                 final String hest) {
        final LocalDate orderedDate = PAST_LOCAL_DATE.next();

        final CommandHelpers.InitiateHearingCommandHelper hearingCommand = h(
                UseCases.initiateHearing(getRequestSpec(),
                        InitiateHearingCommand.initiateHearingCommand()
                                .setHearing(CoreTestTemplates.hearing(
                                        defaultArguments()
                                                .setStructure(singleCaseStructure())
                                                .setDefendantType(PERSON)
                                                .setHearingLanguage(ENGLISH)
                                                .setJurisdictionType(CROWN)
                                ).build())));

        final Hearing hearing = hearingCommand.getHearing();

        getHearingPollForMatch(hearing.getId(), DEFAULT_POLL_TIMEOUT_IN_SEC,
                isBean(HearingDetailsResponse.class)
                        .with(HearingDetailsResponse::getHearing, isBean(Hearing.class)
                                .with(Hearing::getId, is(hearing.getId()))
                                .with(Hearing::getHasSharedResults, is(false))));

        stubCourtRoom(hearing);

        final SaveDraftResultCommand draftCmd =
                saveDraftResultCommandTemplate(hearingCommand.it(), orderedDate, LocalDate.now());
        final Target target = draftCmd.getTarget();

        // Override to NHCCS with week-commencing prompts; the aggregate is never reached on
        // failure tests so no result-definition reference data is needed.
        target.getResultLines().get(0).setResultDefinitionId(NHCCS_DEF_ID);
        final List<Prompt> prompts = new ArrayList<>();
        prompts.add(Prompt.prompt()
                .withId(randomUUID()).withLabel("Booking reference")
                .withPromptRef("bookingReference").withValue(bookingId).build());
        prompts.add(Prompt.prompt()
                .withId(randomUUID()).withLabel("Week commencing")
                .withPromptRef("weekCommencing").withValue(wcDate).build());
        if (hest != null) {
            prompts.add(Prompt.prompt()
                    .withId(randomUUID()).withLabel("Hearing estimate")
                    .withPromptRef("HEST").withValue(hest).build());
        }
        target.getResultLines().get(0).setPrompts(prompts);

        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        return new NhccsShare(hearing, singletonList(target), LocalDate.now(), target.getOffenceId());
    }

    private static HashMap<UUID, Map<UUID, List<UUID>>> singleCaseStructure() {
        final HashMap<UUID, Map<UUID, List<UUID>>> structure = new HashMap<>();
        structure.put(randomUUID(), toMap(randomUUID(), singletonList(randomUUID())));
        return structure;
    }
}
