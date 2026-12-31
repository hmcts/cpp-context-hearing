package uk.gov.moj.cpp.hearing.event.service;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;
import static uk.gov.justice.services.messaging.JsonObjects.createArrayBuilder;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;
import static uk.gov.justice.services.test.utils.core.messaging.MetadataBuilderFactory.metadataWithRandomUUID;

import uk.gov.justice.services.core.requester.Requester;
import uk.gov.justice.services.messaging.Envelope;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.moj.cpp.hearing.common.exception.ReferenceDataNotFoundException;

import java.util.Map;
import java.util.stream.Stream;

import javax.json.JsonArrayBuilder;
import javax.json.JsonObject;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
public class ApplicationTypeGroupsReferenceDataLoaderTest {

    private static final JsonObject STATDEC = group("statdec", type("MC80527", true));
    private static final JsonObject REOPEN = group("reopen", type("MC80524", true));
    private static final JsonObject APPEAL = group("appeal", type("MC80801", true), type("MC80802", false));

    private final JsonEnvelope event = envelopeFrom(metadataWithRandomUUID("hearing.events.initiated"), createObjectBuilder().build());

    @Mock
    private Requester requester;

    @Mock
    private Envelope<JsonObject> response;

    @Captor
    private ArgumentCaptor<Envelope<JsonObject>> requestCaptor;

    @InjectMocks
    private ApplicationTypeGroupsReferenceDataLoader applicationTypeGroupsReferenceDataLoader;

    public static Stream<Arguments> missingOrIncompleteReferenceData() {
        final JsonObject typeWithoutCode = createObjectBuilder().add("enforcementNotificationRequired", true).build();

        return Stream.of(
                Arguments.of(null, "No application type groups returned by referencedata.query.application-type-groups"),
                Arguments.of(createObjectBuilder().build(), "No application type groups returned by referencedata.query.application-type-groups"),
                Arguments.of(groups(), "No application types found for application type group statdec"),
                Arguments.of(groups(STATDEC, group("reopen"), APPEAL), "No application types found for application type group reopen"),
                Arguments.of(groups(STATDEC, group("reopen", typeWithoutCode), APPEAL), "Application type without a code found in application type group reopen")
        );
    }

    @Test
    public void shouldReturnNotificationTypesOnlyForCodesRequiringEnforcementNotification() {
        givenResponse(groups(STATDEC, REOPEN, APPEAL));

        final Map<String, String> notificationTypes = applicationTypeGroupsReferenceDataLoader.getEnforcementNotificationTypesByCode(event);

        assertThat(notificationTypes, is(Map.of("MC80527", "STAT_DEC", "MC80524", "REOPEN", "MC80801", "APPEAL")));
        assertThat(notificationTypes.containsKey(null), is(false));
        verify(requester).requestAsAdmin(requestCaptor.capture(), eq(JsonObject.class));
        assertThat(requestCaptor.getValue().metadata().name(), is("referencedata.query.application-type-groups"));
        assertThat(requestCaptor.getValue().payload().getString("groups"), is("statdec,reopen,appeal"));
    }

    @Test
    public void shouldOmitGroupWhenNoneOfItsCodesRequireEnforcementNotification() {
        givenResponse(groups(STATDEC, group("reopen", type("MC80524", false)), APPEAL));

        final Map<String, String> notificationTypes = applicationTypeGroupsReferenceDataLoader.getEnforcementNotificationTypesByCode(event);

        assertThat(notificationTypes, is(Map.of("MC80527", "STAT_DEC", "MC80801", "APPEAL")));
    }

    @ParameterizedTest
    @MethodSource("missingOrIncompleteReferenceData")
    public void shouldThrowWhenReferenceDataIsMissingOrIncomplete(final JsonObject payload, final String expectedMessage) {
        givenResponse(payload);

        final ReferenceDataNotFoundException exception = assertThrows(ReferenceDataNotFoundException.class,
                () -> applicationTypeGroupsReferenceDataLoader.getEnforcementNotificationTypesByCode(event));

        assertThat(exception.getMessage(), is(expectedMessage));
    }

    private void givenResponse(final JsonObject payload) {
        when(requester.requestAsAdmin(any(), eq(JsonObject.class))).thenReturn(response);
        when(response.payload()).thenReturn(payload);
    }

    private static JsonObject groups(final JsonObject... groups) {
        return createObjectBuilder().add("groups", arrayOf(groups)).build();
    }

    private static JsonObject group(final String name, final JsonObject... applicationTypes) {
        return createObjectBuilder().add("groupName", name).add("applicationTypes", arrayOf(applicationTypes)).build();
    }

    private static JsonObject type(final String code, final boolean enforcementNotificationRequired) {
        return createObjectBuilder()
                .add("applicationTypeCode", code)
                .add("enforcementNotificationRequired", enforcementNotificationRequired)
                .build();
    }

    private static JsonArrayBuilder arrayOf(final JsonObject... values) {
        final JsonArrayBuilder builder = createArrayBuilder();
        Stream.of(values).forEach(builder::add);
        return builder;
    }
}
