package uk.gov.moj.cpp.hearing.it;

import static com.jayway.jsonpath.matchers.JsonPathMatchers.withJsonPath;
import static java.time.LocalDate.now;
import static java.time.ZoneOffset.UTC;
import static java.util.Collections.singletonList;
import static java.util.UUID.randomUUID;
import static javax.ws.rs.core.Response.Status.FORBIDDEN;
import static javax.ws.rs.core.Response.Status.OK;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static uk.gov.justice.core.courts.CustodialEstablishment.custodialEstablishment;
import static uk.gov.justice.services.common.http.HeaderConstants.USER_ID;
import static uk.gov.justice.services.test.utils.core.http.RequestParamsBuilder.requestParams;
import static uk.gov.justice.services.test.utils.core.matchers.ResponsePayloadMatcher.payload;
import static uk.gov.justice.services.test.utils.core.matchers.ResponseStatusMatcher.status;
import static uk.gov.moj.cpp.hearing.it.UseCases.initiateHearing;
import static uk.gov.moj.cpp.hearing.it.UseCases.shareResultsPerDayCommand;
import static uk.gov.moj.cpp.hearing.it.Utilities.listenFor;
import static uk.gov.moj.cpp.hearing.it.Utilities.makeCommand;
import static uk.gov.moj.cpp.hearing.test.CommandHelpers.h;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.InitiateHearingCommandTemplates.standardInitiateHearingTemplate;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.SaveDraftResultsCommandTemplates.saveDraftResultCommandTemplateWithHmiSlotsAndNullShadowListed;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.ShareResultsCommandTemplates.basicShareResultsCommandV2Template;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.UpdateDefendantAttendanceCommandTemplates.updateDefendantAttendanceTemplate;
import static uk.gov.moj.cpp.hearing.test.matchers.BeanMatcher.isBean;
import static uk.gov.moj.cpp.hearing.test.matchers.MapStringToTypeMatcher.convertStringTo;
import static uk.gov.moj.cpp.hearing.utils.RestUtils.DEFAULT_POLL_TIMEOUT_IN_MILLIS;
import static uk.gov.moj.cpp.hearing.utils.RestUtils.poll;
import static uk.gov.moj.cpp.hearing.utils.StubNowsReferenceData.setupNowsReferenceData;
import static uk.gov.moj.cpp.hearing.utils.WireMockStubUtils.setupAsAuthorisedUserByGivenGroup;
import static uk.gov.moj.cpp.hearing.utils.WireMockStubUtils.stubUsersAndGroupsGetLoggedInPermissionsWithBulkResultingForEnforcement;

import uk.gov.justice.core.courts.AttendanceDay;
import uk.gov.justice.core.courts.AttendanceType;
import uk.gov.justice.core.courts.Hearing;
import uk.gov.justice.core.courts.Target;
import uk.gov.justice.services.test.utils.core.http.RequestParams;
import uk.gov.justice.services.test.utils.core.http.ResponseData;
import uk.gov.moj.cpp.hearing.command.defendant.UpdateDefendantAttendanceCommand;
import uk.gov.moj.cpp.hearing.command.initiate.InitiateHearingCommand;
import uk.gov.moj.cpp.hearing.command.result.ShareDaysResultsCommand;
import uk.gov.moj.cpp.hearing.domain.event.DefendantAttendanceUpdated;
import uk.gov.moj.cpp.hearing.domain.event.result.PublicHearingResultedV2;
import uk.gov.moj.cpp.hearing.event.PublicHearingDraftResultSaved;
import uk.gov.moj.cpp.hearing.it.Utilities.CommandBuilder;
import uk.gov.moj.cpp.hearing.it.Utilities.EventListener;
import uk.gov.moj.cpp.hearing.test.CommandHelpers.InitiateHearingCommandHelper;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Users who are in none of the permitted groups can still read hearings, draft results and shared
 * results, save draft results, share results and record defendant attendance when they hold the
 * "Bulk resulting for Enforcement" permission.
 */
public class BulkResultingForEnforcementAccessIT extends AbstractIT {

    private static final String GROUP_WITHOUT_ACCESS = "Group Without Hearing Access";
    private static final String HEARING_DAY = "2021-03-01";

    private UUID userWithPermission;
    private UUID userWithoutPermission;

    @BeforeEach
    public void setUpUsers() {
        userWithPermission = randomUUID();
        setupAsAuthorisedUserByGivenGroup(userWithPermission, GROUP_WITHOUT_ACCESS);
        stubUsersAndGroupsGetLoggedInPermissionsWithBulkResultingForEnforcement(userWithPermission);

        userWithoutPermission = randomUUID();
        setupAsAuthorisedUserByGivenGroup(userWithoutPermission, GROUP_WITHOUT_ACCESS);
    }

    @Test
    public void shouldOnlyReturnHearingsToUserWithBulkResultingForEnforcementPermission() {
        final Hearing hearing = h(initiateHearing(getRequestSpec(), standardInitiateHearingTemplate())).getHearing();

        final ResponseData permitted = poll(hearingsRequest(hearing, userWithPermission))
                .until(status().is(OK),
                        payload().isJson(withJsonPath("$.hearingSummaries[*].id", hasItem(hearing.getId().toString()))));
        assertThat(permitted.getStatus(), is(OK));

        final ResponseData refused = poll(hearingsRequest(hearing, userWithoutPermission))
                .until(status().is(FORBIDDEN));
        assertThat(refused.getStatus(), is(FORBIDDEN));
    }

    @Test
    public void shouldOnlyReturnDraftResultToUserWithBulkResultingForEnforcementPermission() throws IOException {
        final UUID hearingId = randomUUID();
        saveDraftResult(hearingId);

        final ResponseData permitted = poll(draftResultRequest(hearingId, userWithPermission))
                .until(status().is(OK),
                        payload().isJson(allOf(
                                withJsonPath("$.hearingId", is(hearingId.toString())),
                                withJsonPath("$.hearingDay", is(HEARING_DAY)))));
        assertThat(permitted.getStatus(), is(OK));

        final ResponseData refused = poll(draftResultRequest(hearingId, userWithoutPermission))
                .until(status().is(FORBIDDEN));
        assertThat(refused.getStatus(), is(FORBIDDEN));
    }

    /**
     * The query answers 200 with the hearing day's shared result lines, an empty list when none have
     * been shared, so the status alone shows whether the user was let through.
     */
    @Test
    public void shouldOnlyReturnShareResultV2ToUserWithBulkResultingForEnforcementPermission() {
        final UUID hearingId = randomUUID();

        final ResponseData permitted = poll(shareResultRequest(hearingId, userWithPermission))
                .until(status().is(OK));
        assertThat(permitted.getStatus(), is(OK));

        final ResponseData refused = poll(shareResultRequest(hearingId, userWithoutPermission))
                .until(status().is(FORBIDDEN));
        assertThat(refused.getStatus(), is(FORBIDDEN));
    }

    @Test
    public void shouldOnlyAcceptSaveDraftResultV2FromUserWithBulkResultingForEnforcementPermission() throws IOException {
        final UUID hearingId = randomUUID();

        saveDraftResultAs(hearingId, userWithPermission);

        saveDraftResultCommand(hearingId, userWithoutPermission).executeForbidden();
    }

    @Test
    public void shouldOnlyAcceptUpdateDefendantAttendanceFromUserWithBulkResultingForEnforcementPermission() {
        final InitiateHearingCommand initiateHearing = standardInitiateHearingTemplate();
        initiateHearing.getHearing().getProsecutionCases().get(0).getDefendants().get(0)
                .getPersonDefendant().setCustodialEstablishment(
                        custodialEstablishment()
                                .withCustody("POLICE")
                                .withName("East Croydon Police Station")
                                .withId(randomUUID())
                                .build());
        final Hearing hearing = h(initiateHearing(getRequestSpec(), initiateHearing)).getHearing();

        final UUID hearingId = hearing.getId();
        final UUID defendantId = hearing.getProsecutionCases().get(0).getDefendants().get(0).getId();
        final LocalDate dateOfAttendance = hearing.getHearingDays().get(0).getSittingDay().toLocalDate();
        final UpdateDefendantAttendanceCommand attendance =
                updateDefendantAttendanceTemplate(hearingId, defendantId, dateOfAttendance, AttendanceType.IN_PERSON);

        try (final EventListener attendanceUpdated = listenFor("public.hearing.defendant-attendance-updated", DEFAULT_POLL_TIMEOUT_IN_MILLIS)
                .withFilter(convertStringTo(DefendantAttendanceUpdated.class, isBean(DefendantAttendanceUpdated.class)
                        .with(DefendantAttendanceUpdated::getHearingId, is(hearingId))
                        .with(DefendantAttendanceUpdated::getDefendantId, is(defendantId))
                        .with(DefendantAttendanceUpdated::getAttendanceDay, isBean(AttendanceDay.class)
                                .with(AttendanceDay::getDay, is(dateOfAttendance))
                                .with(AttendanceDay::getAttendanceType, is(AttendanceType.IN_PERSON)))))) {
            updateDefendantAttendanceCommand(attendance, userWithPermission).executeSuccessfully();

            attendanceUpdated.waitFor();
        }

        updateDefendantAttendanceCommand(attendance, userWithoutPermission).executeForbidden();
    }

    private CommandBuilder updateDefendantAttendanceCommand(final UpdateDefendantAttendanceCommand attendance, final UUID userId) {
        return makeCommand(getRequestSpec(), "hearing.update-defendant-attendance-on-hearing-day")
                .ofType("application/vnd.hearing.update-defendant-attendance-on-hearing-day+json")
                .withCppUserId(userId)
                .withPayload(attendance);
    }

    /**
     * Sharing a hearing day checks access twice as the submitting user: once on
     * {@code hearing.share-days-results} and again, inside the command API, on
     * {@code hearing.get.hearing}. Waiting for the public resulted event shows that both checks let the
     * user through and that the command was then processed.
     */
    @Test
    public void shouldOnlyAcceptShareDaysResultsFromUserWithBulkResultingForEnforcementPermission() {
        final LocalDate orderedDate = now();
        setupNowsReferenceData(orderedDate);

        final InitiateHearingCommandHelper hearingHelper = h(initiateHearing(getRequestSpec(), standardInitiateHearingTemplate()));
        final Hearing hearing = hearingHelper.getHearing();
        stubCourtRoom(hearing);
        stubCourtRoomForApplication(hearing);

        // The result line must name a result definition that reference data knows, or the processor
        // cannot build the result tree and never publishes hearing-resulted.
        final List<Target> targets = singletonList(
                saveDraftResultCommandTemplateWithHmiSlotsAndNullShadowListed(hearingHelper.it(), orderedDate, orderedDate).getTarget());

        try (final EventListener hearingResulted = listenFor("public.events.hearing.hearing-resulted")
                .withFilter(convertStringTo(PublicHearingResultedV2.class, isBean(PublicHearingResultedV2.class)
                        .with(PublicHearingResultedV2::getHearing, isBean(Hearing.class)
                                .with(Hearing::getId, is(hearing.getId())))))) {
            shareResultsPerDayCommand(getRequestSpec(), hearing.getId(), shareDaysResultsCommand(orderedDate), targets, userWithPermission)
                    .executeSuccessfully();

            hearingResulted.waitFor();
        }

        shareResultsPerDayCommand(getRequestSpec(), hearing.getId(), shareDaysResultsCommand(orderedDate), targets, userWithoutPermission)
                .executeForbidden();
    }

    private ShareDaysResultsCommand shareDaysResultsCommand(final LocalDate hearingDay) {
        final ShareDaysResultsCommand command = basicShareResultsCommandV2Template();
        command.setHearingDay(hearingDay);
        return command;
    }

    private RequestParams hearingsRequest(final Hearing hearing, final UUID userId) {
        final String date = hearing.getHearingDays().get(0).getSittingDay().withZoneSameInstant(UTC).toLocalDate().toString();

        return requestParams(getURL("hearing.get.hearings", date, "00:00", "23:59",
                hearing.getCourtCentre().getId(), hearing.getCourtCentre().getRoomId()), "application/vnd.hearing.get.hearings+json")
                .withHeader(USER_ID, userId)
                .build();
    }

    private RequestParams draftResultRequest(final UUID hearingId, final UUID userId) {
        return requestParams(getURL("hearing.get-draft-result-v2", hearingId, HEARING_DAY), "application/vnd.hearing.get-draft-result-v2+json")
                .withHeader(USER_ID, userId)
                .build();
    }

    private RequestParams shareResultRequest(final UUID hearingId, final UUID userId) {
        return requestParams(getURL("hearing.get-share-result-v2", hearingId, HEARING_DAY), "application/vnd.hearing.get-share-result-v2+json")
                .withHeader(USER_ID, userId)
                .build();
    }

    private void saveDraftResult(final UUID hearingId) throws IOException {
        saveDraftResultAs(hearingId, null);
    }

    /**
     * Saves a draft result as the given user, or as the default logged-in user when {@code userId} is
     * null, and waits until it has been saved.
     */
    private void saveDraftResultAs(final UUID hearingId, final UUID userId) throws IOException {
        try (final EventListener draftResultSaved = listenFor("public.hearing.draft-result-saved")
                .withFilter(convertStringTo(PublicHearingDraftResultSaved.class, isBean(PublicHearingDraftResultSaved.class)
                        .with(PublicHearingDraftResultSaved::getHearingId, is(hearingId))))) {
            saveDraftResultCommand(hearingId, userId).executeSuccessfully();

            draftResultSaved.waitFor();
        }
    }

    private CommandBuilder saveDraftResultCommand(final UUID hearingId, final UUID userId) throws IOException {
        final String draftResult = getStringFromResource("hearing.save-draft-result-v2.json")
                .replaceAll("RESULT_LINE_ID", randomUUID().toString())
                .replaceAll("HEARING_ID", hearingId.toString())
                .replaceAll("CASE_ID", randomUUID().toString())
                .replaceAll("OFFENCE_ID", randomUUID().toString());

        return makeCommand(getRequestSpec(), "hearing.save-draft-result-v2")
                .ofType("application/vnd.hearing.save-draft-result-v2+json")
                .withArgs(hearingId, HEARING_DAY)
                .withCppUserId(userId)
                .withPayload(draftResult);
    }
}
