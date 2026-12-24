package uk.gov.moj.cpp.hearing.it;

import static com.jayway.jsonpath.matchers.JsonPathMatchers.withJsonPath;
import static java.time.LocalDate.now;
import static java.time.ZoneOffset.UTC;
import static java.util.UUID.randomUUID;
import static javax.ws.rs.core.Response.Status.FORBIDDEN;
import static javax.ws.rs.core.Response.Status.OK;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static uk.gov.justice.services.common.http.HeaderConstants.USER_ID;
import static uk.gov.justice.services.test.utils.core.http.RequestParamsBuilder.requestParams;
import static uk.gov.justice.services.test.utils.core.matchers.ResponsePayloadMatcher.payload;
import static uk.gov.justice.services.test.utils.core.matchers.ResponseStatusMatcher.status;
import static uk.gov.moj.cpp.hearing.it.UseCases.initiateHearing;
import static uk.gov.moj.cpp.hearing.it.Utilities.listenFor;
import static uk.gov.moj.cpp.hearing.it.Utilities.makeCommand;
import static uk.gov.moj.cpp.hearing.test.CommandHelpers.h;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.InitiateHearingCommandTemplates.standardInitiateHearingTemplate;
import static uk.gov.moj.cpp.hearing.test.matchers.BeanMatcher.isBean;
import static uk.gov.moj.cpp.hearing.test.matchers.MapStringToTypeMatcher.convertStringTo;
import static uk.gov.moj.cpp.hearing.utils.RestUtils.poll;
import static uk.gov.moj.cpp.hearing.utils.WireMockStubUtils.setupAsAuthorisedUserByGivenGroup;
import static uk.gov.moj.cpp.hearing.utils.WireMockStubUtils.stubUsersAndGroupsGetLoggedInPermissionsWithBulkResultingForEnforcement;

import uk.gov.justice.core.courts.Defendant;
import uk.gov.justice.core.courts.Hearing;
import uk.gov.justice.services.test.utils.core.http.RequestParams;
import uk.gov.justice.services.test.utils.core.http.ResponseData;
import uk.gov.moj.cpp.hearing.event.PublicHearingDraftResultSaved;
import uk.gov.moj.cpp.hearing.it.Utilities.CommandBuilder;
import uk.gov.moj.cpp.hearing.it.Utilities.EventListener;

import java.io.IOException;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Users who are in none of the permitted groups can still read hearings and draft results, and share
 * results, when they hold the "Bulk resulting for Enforcement" permission.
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

    @Test
    public void shouldOnlyAcceptSaveDraftResultV2FromUserWithBulkResultingForEnforcementPermission() throws IOException {
        final UUID hearingId = randomUUID();

        saveDraftResultAs(hearingId, userWithPermission);

        saveDraftResultCommand(hearingId, userWithoutPermission).executeForbidden();
    }

    @Test
    public void shouldOnlyAcceptShareResultsFromUserWithBulkResultingForEnforcementPermission() throws IOException {
        assertOnlyUserWithPermissionCanShare("hearing.share-results", "hearing.share-results.json");
    }

    @Test
    public void shouldOnlyAcceptShareResultsV2FromUserWithBulkResultingForEnforcementPermission() throws IOException {
        assertOnlyUserWithPermissionCanShare("hearing.share-results-v2", "hearing.share-results-v2.json");
    }

    /**
     * Access is decided by the command API before the command is dispatched, so the response status
     * is what shows whether the user was let through: 202 Accepted or 403 Forbidden.
     */
    private void assertOnlyUserWithPermissionCanShare(final String action, final String payloadResource) throws IOException {
        final Hearing hearing = h(initiateHearing(getRequestSpec(), standardInitiateHearingTemplate())).getHearing();
        final String payload = shareResultsPayload(hearing, payloadResource);

        makeCommand(getRequestSpec(), action)
                .ofType("application/vnd." + action + "+json")
                .withArgs(hearing.getId())
                .withCppUserId(userWithPermission)
                .withPayload(payload)
                .executeSuccessfully();

        makeCommand(getRequestSpec(), action)
                .ofType("application/vnd." + action + "+json")
                .withArgs(hearing.getId())
                .withCppUserId(userWithoutPermission)
                .withPayload(payload)
                .executeForbidden();
    }

    private String shareResultsPayload(final Hearing hearing, final String payloadResource) throws IOException {
        final Defendant defendant = hearing.getProsecutionCases().get(0).getDefendants().get(0);

        return getStringFromResource(payloadResource)
                .replaceAll("DEFENDANT_ID", defendant.getId().toString())
                .replaceAll("OFFENCE_ID", defendant.getOffences().get(0).getId().toString())
                .replaceAll("SHARED_DATE", now().toString());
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
