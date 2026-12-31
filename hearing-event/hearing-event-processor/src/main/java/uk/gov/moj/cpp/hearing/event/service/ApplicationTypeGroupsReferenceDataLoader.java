package uk.gov.moj.cpp.hearing.event.service;

import static java.util.stream.Collectors.toList;
import static org.apache.commons.lang3.StringUtils.isBlank;
import static uk.gov.justice.services.core.enveloper.Enveloper.envelop;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;

import uk.gov.justice.services.core.annotation.Component;
import uk.gov.justice.services.core.annotation.ServiceComponent;
import uk.gov.justice.services.core.requester.Requester;
import uk.gov.justice.services.messaging.Envelope;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.moj.cpp.hearing.common.exception.ReferenceDataNotFoundException;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.inject.Inject;
import javax.json.JsonObject;

import com.google.common.collect.ImmutableMap;

public class ApplicationTypeGroupsReferenceDataLoader {

    private static final String GET_APPLICATION_TYPE_GROUPS_REQUEST_ID = "referencedata.query.application-type-groups";
    private static final String GROUPS = "groups";
    private static final String GROUP_NAME = "groupName";
    private static final String APPLICATION_TYPES = "applicationTypes";
    private static final String APPLICATION_TYPE_CODE = "applicationTypeCode";
    private static final String ENFORCEMENT_NOTIFICATION_REQUIRED = "enforcementNotificationRequired";

    // Values must match those recognised by the results context
    private static final Map<String, String> NOTIFICATION_TYPE_BY_GROUP = ImmutableMap.of(
            "statdec", "STAT_DEC",
            "reopen", "REOPEN",
            "appeal", "APPEAL");

    @Inject
    @ServiceComponent(Component.EVENT_PROCESSOR)
    private Requester requester;

    public Map<String, String> getEnforcementNotificationTypesByCode(final JsonEnvelope context) {

        final Envelope<JsonObject> requestEnvelope = envelop(createObjectBuilder()
                .add(GROUPS, String.join(",", NOTIFICATION_TYPE_BY_GROUP.keySet()))
                .build())
                .withName(GET_APPLICATION_TYPE_GROUPS_REQUEST_ID)
                .withMetadataFrom(context);

        final JsonObject response = requester.requestAsAdmin(requestEnvelope, JsonObject.class).payload();

        // Payload is null on a 404
        if (response == null || !response.containsKey(GROUPS)) {
            throw new ReferenceDataNotFoundException("No application type groups returned by " + GET_APPLICATION_TYPE_GROUPS_REQUEST_ID);
        }

        // HashMap allows lookup by a null code
        final Map<String, String> notificationTypesByCode = new HashMap<>();
        NOTIFICATION_TYPE_BY_GROUP.forEach((groupName, notificationType) ->
                getApplicationTypes(response, groupName).stream()
                        .filter(applicationType -> applicationType.getBoolean(ENFORCEMENT_NOTIFICATION_REQUIRED))
                        .forEach(applicationType -> notificationTypesByCode.put(getApplicationTypeCode(applicationType, groupName), notificationType)));

        return notificationTypesByCode;
    }

    private List<JsonObject> getApplicationTypes(final JsonObject response, final String groupName) {
        final List<JsonObject> applicationTypes = response.getJsonArray(GROUPS).getValuesAs(JsonObject.class).stream()
                .filter(group -> groupName.equals(group.getString(GROUP_NAME)))
                .flatMap(group -> group.getJsonArray(APPLICATION_TYPES).getValuesAs(JsonObject.class).stream())
                .collect(toList());

        if (applicationTypes.isEmpty()) {
            throw new ReferenceDataNotFoundException("No application types found for application type group " + groupName);
        }
        return applicationTypes;
    }

    private String getApplicationTypeCode(final JsonObject applicationType, final String groupName) {
        final String applicationTypeCode = applicationType.getString(APPLICATION_TYPE_CODE, null);
        if (isBlank(applicationTypeCode)) {
            throw new ReferenceDataNotFoundException("Application type without a code found in application type group " + groupName);
        }
        return applicationTypeCode;
    }
}
