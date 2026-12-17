package uk.gov.moj.cpp.hearing.utils;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.configureFor;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlMatching;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static java.text.MessageFormat.format;
import static java.util.UUID.fromString;
import static java.util.UUID.randomUUID;
import static uk.gov.justice.services.messaging.JsonObjects.createArrayBuilder;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;
import static javax.ws.rs.core.MediaType.APPLICATION_JSON;
import static javax.ws.rs.core.Response.Status.OK;
import static org.apache.http.HttpHeaders.CONTENT_TYPE;
import static org.apache.http.HttpStatus.SC_ACCEPTED;
import static org.apache.http.HttpStatus.SC_OK;
import static uk.gov.justice.services.common.http.HeaderConstants.ID;
import static uk.gov.moj.cpp.hearing.utils.FileUtil.getPayload;

import uk.gov.justice.services.common.http.HeaderConstants;
import uk.gov.moj.cpp.external.domain.referencedata.PIEventMapping;
import uk.gov.moj.cpp.external.domain.referencedata.PIEventMappingsList;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.ws.rs.core.HttpHeaders;

import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Utility class for setting stubs.
 */
public class WireMockStubUtils {

    public static final String MATERIAL_STATUS_UPLOAD_COMMAND =
            "/results-service/command/api/rest/results/hearings/.*/nowsmaterial/.*";

    public static final String MATERIAL_UPLOAD_COMMAND =
            "/material-service/command/api/rest/material/material";
    private static final String HOST = System.getProperty("INTEGRATION_HOST_KEY", "localhost");

    private final static String QUERY_GET_LOGGED_IN_USER_PERMISSIONS = "/usersgroups-service/query/api/rest/usersgroups/users/logged-in-user/permissions";

    private static final String QUERY_ROLES_FOR_USER = "/usersgroups-service/query/api/rest/usersgroups/users/{0}/roles";

    private static final Logger LOGGER = LoggerFactory.getLogger(WireMockStubUtils.class);

    static {
        LOGGER.info("Configuring and reseting wiremock");
        configureFor(HOST, 8080);
    }

    public static void setupAsAuthorisedUserByGivenGroup(final UUID userId, final String group) {

        final String response = getPayload("stub-data/usersgroups.get-groups-by-user-and-group.json").replaceAll("%GROUP_NAME%", group);

        stubFor(get(urlPathEqualTo(format("/usersgroups-service/query/api/rest/usersgroups/users/{0}/groups", userId)))
                .willReturn(aResponse().withStatus(OK.getStatusCode())
                        .withHeader(ID, randomUUID().toString())
                        .withHeader(CONTENT_TYPE, APPLICATION_JSON)
                        .withBody(response)));
    }


    public static void stubUsersAndGroupsGetLoggedInPermissionsWithoutCases() {
        final String response = getPayload("stub-data/usersgroups.permissions.json");

        stubFor(get(urlPathEqualTo(QUERY_GET_LOGGED_IN_USER_PERMISSIONS))
                .willReturn(aResponse().withStatus(SC_OK)
                        .withHeader(HeaderConstants.ID, randomUUID().toString())
                        .withHeader(HttpHeaders.CONTENT_TYPE, APPLICATION_JSON)
                        .withBody(response)));
    }

    /**
     * Stubs the logged-in permissions of one user only. The other permission stubs apply to every
     * user and are re-registered by tests running in parallel, so this one takes priority over them.
     */
    public static void stubUsersAndGroupsGetLoggedInPermissionsWithBulkResultingForEnforcement(final UUID userId) {
        stubFor(get(urlPathEqualTo(QUERY_GET_LOGGED_IN_USER_PERMISSIONS))
                .atPriority(1)
                .withHeader(HeaderConstants.USER_ID, equalTo(userId.toString()))
                .withHeader("Accept", containing("application/vnd.usersgroups.get-logged-in-user-permissions+json"))
                .willReturn(aResponse().withStatus(SC_OK)
                        .withHeader(HeaderConstants.ID, randomUUID().toString())
                        .withHeader(HttpHeaders.CONTENT_TYPE, APPLICATION_JSON)
                        .withBody(getPayload("stub-data/usersgroups.permissions-for-bulk-resulting-for-enforcement.json"))));
    }

    public static void stubUsersAndGroupsGetLoggedInPermissionsWithCases(final UUID case1, final UUID case2, final UUID case3, final UUID userId) {
        final String response = getPayload("stub-data/usersgroups.permissions-for-cases.json")
                .replaceAll("%CASE_1%", case1.toString())
                .replaceAll("%CASE_2%", case2.toString())
                .replaceAll("%CASE_3%", case3.toString())
                .replaceAll("%USER_ID%", userId.toString());

        stubFor(get(urlPathEqualTo(QUERY_GET_LOGGED_IN_USER_PERMISSIONS))
                .willReturn(aResponse().withStatus(SC_OK)
                        .withHeader(HeaderConstants.ID, randomUUID().toString())
                        .withHeader(HttpHeaders.CONTENT_TYPE, APPLICATION_JSON)
                        .withBody(response)));
    }

    public static void stubUsersAndGroupsGetLoggedInPermissionsWithCasesForRecorder(final UUID case1, final UUID case2, final UUID case3, final UUID userId) {
        final String response = getPayload("stub-data/usersgroups.permissions-for-cases-recorder.json")
                .replaceAll("%CASE_1%", case1.toString())
                .replaceAll("%CASE_2%", case2.toString())
                .replaceAll("%CASE_3%", case3.toString())
                .replaceAll("%USER_ID%", userId.toString());

        stubFor(get(urlPathEqualTo(QUERY_GET_LOGGED_IN_USER_PERMISSIONS))
                .willReturn(aResponse().withStatus(SC_OK)
                        .withHeader(HeaderConstants.ID, randomUUID().toString())
                        .withHeader(HttpHeaders.CONTENT_TYPE, APPLICATION_JSON)
                        .withBody(response)));
    }

    public static void stubUsersAndGroupsGetLoggedInPermissionsWithFilteredCases(final UUID case1, final UUID userId) {
        final String response = getPayload("stub-data/usersgroups.permissions-for-filtered-cases-ddj.json")
                .replaceAll("%CASE_1%", case1.toString())
                .replaceAll("%USER_ID%", userId.toString());

        stubFor(get(urlPathEqualTo(QUERY_GET_LOGGED_IN_USER_PERMISSIONS))
                .willReturn(aResponse().withStatus(SC_OK)
                        .withHeader(HeaderConstants.ID, randomUUID().toString())
                        .withHeader(HttpHeaders.CONTENT_TYPE, APPLICATION_JSON)
                        .withBody(response)));
    }

    public static void stubUsersAndGroupsGetLoggedInPermissionsWithFilteredCasesForRecorder(final UUID case1, final UUID userId) {
        final String response = getPayload("stub-data/usersgroups.permissions-for-filtered-cases-recorder.json")
                .replaceAll("%CASE_1%", case1.toString())
                .replaceAll("%USER_ID%", userId.toString());

        stubFor(get(urlPathEqualTo(QUERY_GET_LOGGED_IN_USER_PERMISSIONS))
                .willReturn(aResponse().withStatus(SC_OK)
                        .withHeader(HeaderConstants.ID, randomUUID().toString())
                        .withHeader(HttpHeaders.CONTENT_TYPE, APPLICATION_JSON)
                        .withBody(response)));
    }

    public static void stubUsersAndGroupsUserRoles(final UUID userId) {
        final String response = getPayload("stub-data/usergroups.get-roles-for-user.json");
        final String url = format(QUERY_ROLES_FOR_USER, userId.toString());

        final ResponseDefinitionBuilder responseDefBuilder = aResponse().withStatus(SC_OK)
                .withHeader(ID, randomUUID().toString())
                .withHeader(HttpHeaders.CONTENT_TYPE, APPLICATION_JSON)
                .withBody(response);
        stubFor(get(urlPathEqualTo(url))
                .willReturn(responseDefBuilder));
    }

    public static void stubUsersAndGroupsUserRolesForDDJ(final UUID userId) {
        final String response = getPayload("stub-data/usergroups.get-roles-for-user-ddj.json");
        final String url = format(QUERY_ROLES_FOR_USER, userId.toString());

        final ResponseDefinitionBuilder responseDefBuilder = aResponse().withStatus(SC_OK)
                .withHeader(ID, randomUUID().toString())
                .withHeader(HttpHeaders.CONTENT_TYPE, APPLICATION_JSON)
                .withBody(response);
        stubFor(get(urlPathEqualTo(url))
                .willReturn(responseDefBuilder));
    }


    public static void stubUsersAndGroupsUserRolesForRecorder(final UUID userId) {
        final String response = getPayload("stub-data/usergroups.get-roles-for-user-recorder.json");
        final String url = format(QUERY_ROLES_FOR_USER, userId.toString());

        final ResponseDefinitionBuilder responseDefBuilder = aResponse().withStatus(SC_OK)
                .withHeader(ID, randomUUID().toString())
                .withHeader(HttpHeaders.CONTENT_TYPE, APPLICATION_JSON)
                .withBody(response);
        stubFor(get(urlPathEqualTo(url))
                .willReturn(responseDefBuilder));
    }


    public static void stubUsersAndGroupsGetLoggedInPermissionsWithoutCasesForDDJ() {
        final String response = getPayload("stub-data/usersgroups.permissions-for-DDJ.json");

        stubFor(get(urlPathEqualTo(QUERY_GET_LOGGED_IN_USER_PERMISSIONS))
                .willReturn(aResponse().withStatus(SC_OK)
                        .withHeader(HeaderConstants.ID, randomUUID().toString())
                        .withHeader(HttpHeaders.CONTENT_TYPE, APPLICATION_JSON)
                        .withBody(response)));
    }

    public static void stubUsersAndGroupsGetLoggedInPermissionsWithoutCasesForRecorder() {
        final String response = getPayload("stub-data/usersgroups.permissions-for-recorder.json");

        stubFor(get(urlPathEqualTo(QUERY_GET_LOGGED_IN_USER_PERMISSIONS))
                .willReturn(aResponse().withStatus(SC_OK)
                        .withHeader(HeaderConstants.ID, randomUUID().toString())
                        .withHeader(HttpHeaders.CONTENT_TYPE, APPLICATION_JSON)
                        .withBody(response)));
    }

    public static void setupAsAuthorisedUser(final UUID userId) {

        stubFor(get(urlPathEqualTo(format("/usersgroups-service/query/api/rest/usersgroups/users/{0}/groups", userId)))
                .willReturn(aResponse().withStatus(OK.getStatusCode())
                        .withHeader(ID, randomUUID().toString())
                        .withHeader(CONTENT_TYPE, APPLICATION_JSON)
                        .withBody(getPayload("stub-data/usersgroups.get-groups-by-user.json"))));
    }

    public static void setupAsSystemUser(final UUID userId) {

        stubFor(get(urlPathEqualTo(format("/usersgroups-service/query/api/rest/usersgroups/users/{0}/groups", userId)))
                .willReturn(aResponse().withStatus(OK.getStatusCode())
                        .withHeader(ID, randomUUID().toString())
                        .withHeader(CONTENT_TYPE, APPLICATION_JSON)
                        .withBody(getPayload("stub-data/usersgroups.get-systemuser-groups-by-user.json"))));
    }

    public static void setupAsWildcardUserBelongingToAllGroups() {

        stubFor(get(urlMatching("/usersgroups-service/query/api/rest/usersgroups/users/.*/groups"))
                .willReturn(aResponse().withStatus(OK.getStatusCode())
                        .withHeader(ID, randomUUID().toString())
                        .withHeader(CONTENT_TYPE, APPLICATION_JSON)
                        .withBody(getPayload("stub-data/usersgroups.get-all-groups-by-user.json"))));
    }

    public static void setupAsAuthorizedAndSystemUser(final UUID userId) {
        stubFor(get(urlPathEqualTo(format("/usersgroups-service/query/api/rest/usersgroups/users/{0}/groups", userId)))
                .willReturn(aResponse().withStatus(OK.getStatusCode())
                        .withHeader(ID, randomUUID().toString())
                        .withHeader(CONTENT_TYPE, APPLICATION_JSON)
                        .withBody(getPayload("stub-data/usersgroups.get-system-and-authorized-user-groups-by-user.json"))));
    }

    public static void stubStagingEnforcementOutstandingFines() {
        final String urlPath = "/stagingenforcement-service/query/api/rest/stagingenforcement/defendant/outstanding-fines";
        stubFor(get(urlPathEqualTo(urlPath))
                .willReturn(aResponse().withStatus(SC_OK)
                        .withHeader(HeaderConstants.ID, randomUUID().toString())
                        .withHeader(HttpHeaders.CONTENT_TYPE, "application/vnd.stagingenforcement.defendant.outstanding-fines+json")
                        .withBody(getPayload("stub-data/stagingenforcement.defendant.outstanding-fines.json"))));
    }

    public static void setupAsMagistrateUser(final UUID userId) {
        stubFor(get(urlPathEqualTo(format("/usersgroups-service/query/api/rest/usersgroups/users/{0}/groups", userId)))
                .willReturn(aResponse().withStatus(OK.getStatusCode())
                        .withHeader(ID, randomUUID().toString())
                        .withHeader(CONTENT_TYPE, APPLICATION_JSON)
                        .withBody(getPayload("stub-data/usersgroups.get-magistrateuser-groups-by-user.json"))));
    }

    public static void stubStagingenforcementCourtRoomsOutstandingFines() {
        stubFor(post(urlPathMatching("/stagingenforcement-service/query/api/rest/stagingenforcement/court/rooms/outstanding-fines"))
                .withHeader(CONTENT_TYPE, containing("stagingenforcement.query.court-rooms-outstanding-fines"))
                .willReturn(aResponse().withStatus(SC_OK)
                        .withHeader(ID, randomUUID().toString())
                        .withHeader(CONTENT_TYPE, APPLICATION_JSON)
                        .withBody(
                                getPayload("stub-data/stagingenforcement.query.court-rooms-outstanding-fines-response.json")
                        )));
    }

    public static final void mockMaterialUpload() {
        stubFor(post(urlMatching(MATERIAL_UPLOAD_COMMAND))
                .willReturn(aResponse().withStatus(SC_ACCEPTED)
                        .withHeader(CONTENT_TYPE, APPLICATION_JSON)
                        .withBody("")));
    }

    public static final void mockUpdateHmpsMaterialStatus() {
        stubFor(post(urlMatching(
                MATERIAL_STATUS_UPLOAD_COMMAND))
                .willReturn(aResponse().withStatus(SC_ACCEPTED)
                        .withHeader(CONTENT_TYPE, APPLICATION_JSON)
                        .withBody("")));
    }

    public static void setupNoProsecutionCaseByHearingId(final UUID hearingId, final UUID hearingEventDefinitionId) {

        Set<UUID> refHearingEventId = stubPIEventMapperCache(); // TBD

        if (!refHearingEventId.contains(hearingEventDefinitionId)) { //TBD

            stubFor(get(urlPathEqualTo(format("/query/api/rest/hearing/hearings/{0}/{1}/prosecution-case", hearingId, hearingEventDefinitionId)))
                    .willReturn(aResponse().withStatus(SC_OK)
                            .withHeader("Accept", "application/vnd.hearing.prosecution-case-by-hearingid+json")));
        }
    }

    public static Set<UUID> stubPIEventMapperCache() {

        List<PIEventMapping> cpPIHearingEventMappings = new ArrayList<PIEventMapping>();
        Map<UUID, PIEventMapping> eventMapperCache = new HashMap<>();

        final PIEventMapping piEventMapping1 = new PIEventMapping(fromString("b71e7d2a-d3b3-4a55-a393-6d451767fc05"), "100", "Case Started");
        final PIEventMapping piEventMapping2 = new PIEventMapping(fromString("50fb4a64-943d-4a2a-afe6-4b5c9e99e043"), "200", "Appellant case open");
        final PIEventMapping piEventMapping3 = new PIEventMapping(fromString("2ae725a8-b605-4427-aa1d-b587d5c2d71"), "300", "Appellant submissions");
        final PIEventMapping piEventMapping4 = new PIEventMapping(fromString("aebfe8d9-74b4-442b-885f-702c818bf6b5"), "500", "Appellant case closed");

        cpPIHearingEventMappings.add(piEventMapping1);
        cpPIHearingEventMappings.add(piEventMapping2);
        cpPIHearingEventMappings.add(piEventMapping3);
        cpPIHearingEventMappings.add(piEventMapping4);

        PIEventMappingsList piEventMappingsList = new PIEventMappingsList(cpPIHearingEventMappings);

        piEventMappingsList.getCpPIHearingEventMappings().forEach(event -> eventMapperCache.put(event.getCpHearingEventId(), event));

        return eventMapperCache.keySet();
    }

    public static void stubUsersAndGroupsForNames(final UUID userId) {
        final String response = getPayload("stub-data/usersgroups.users.json");

        var query = "/usersgroups-service/query/api/rest/usersgroups/users";
        var mediaType = "application/vnd.usersgroups.search-users+json";
        stubFor(get(urlPathEqualTo(query))
                .withQueryParam("userIds", containing(userId.toString()))
                .withHeader("Accept", equalTo(mediaType))
                .willReturn(aResponse().withStatus(SC_OK)
                        .withHeader("CPPID", randomUUID().toString())
                        .withHeader("Content-Type", mediaType)
                        .withBody(response)));
    }

    public static void stubUserAndOrganisation(final UUID userId, final String response) {
        final String url = format("/usersgroups-service/query/api/rest/usersgroups/users/logged-in-user");

        final ResponseDefinitionBuilder responseDefBuilder = aResponse().withStatus(SC_OK)
                .withHeader(ID, userId.toString())
                .withHeader(HttpHeaders.CONTENT_TYPE, APPLICATION_JSON)
                .withBody(response);
        stubFor(get(urlPathEqualTo(url))
                .willReturn(responseDefBuilder));
    }

    public static void stubGetUserOrganisation(final String organisationId, final String responsePayLoad) {
        stubFor(get(urlPathEqualTo(format("/usersgroups-service/query/api/rest/usersgroups/organisations/{0}", organisationId)))
                .willReturn(aResponse().withStatus(OK.getStatusCode())
                        .withHeader(ID, randomUUID().toString())
                        .withHeader(CONTENT_TYPE, APPLICATION_JSON)
                        .withBody(responsePayLoad)));

    }

    public static void stubAaagDetails(final String applicationId, final String responsePayLoad) {
        stubFor(get(urlPathEqualTo(format("/progression-service/query/api/rest/progression/applications/{0}", applicationId)))
                .willReturn(aResponse().withStatus(OK.getStatusCode())
                        .withHeader(ID, randomUUID().toString())
                        .withHeader(CONTENT_TYPE, APPLICATION_JSON)
                        .withBody(responsePayLoad)));
    }

    public static void stubUserGroupLoggedInUserHasPermissionForObject(final boolean hasPermission) {
        stubFor(get(urlMatching("/usersgroups-service/query/api/rest/usersgroups/users/logged-in-user/permissions.*"))
                .atPriority(1)
                .withHeader("Accept", containing("application/vnd.usersgroups.is-logged-in-user-has-permission-for-object+json"))
                .willReturn(aResponse().withStatus(OK.getStatusCode())
                        .withHeader("CPPID", randomUUID().toString())
                        .withHeader("Content-Type", "application/json")
                        .withBody(String.valueOf(createObjectBuilder().add("hasPermission", hasPermission).build()))));
    }

    public static void stubUserGroupLoggedInUserHasPermissionForAction() {
        stubFor(get(urlMatching("/usersgroups-service/query/api/rest/usersgroups/users/logged-in-user/permissions.*"))
                .atPriority(1)
                .withHeader("Accept", containing("application/vnd.usersgroups.is-logged-in-user-has-permission-for-action+json"))
                .willReturn(aResponse().withStatus(OK.getStatusCode())
                        .withHeader("CPPID", randomUUID().toString())
                        .withHeader("Content-Type", "application/json")
                        .withBody(String.valueOf(createObjectBuilder().add("permissions", createArrayBuilder().build()).build()))));
    }
}
