package uk.gov.moj.cpp.hearing.event;

import static com.google.common.collect.ImmutableList.of;
import static com.google.common.io.Resources.getResource;
import static java.nio.charset.Charset.defaultCharset;
import static java.time.ZoneId.of;
import static java.time.ZonedDateTime.now;
import static java.util.UUID.randomUUID;
import static uk.gov.justice.services.messaging.JsonObjects.createArrayBuilder;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasProperty;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;
import static uk.gov.justice.services.test.utils.core.enveloper.EnvelopeFactory.createEnvelope;
import static uk.gov.justice.services.test.utils.core.enveloper.EnveloperFactory.createEnveloper;
import static uk.gov.justice.services.test.utils.core.messaging.JsonEnvelopeBuilder.envelope;
import static uk.gov.justice.services.test.utils.core.messaging.MetadataBuilderFactory.metadataWithDefaults;
import static uk.gov.justice.services.test.utils.core.messaging.MetadataBuilderFactory.metadataWithRandomUUID;
import static uk.gov.justice.services.test.utils.core.random.RandomGenerator.FUTURE_ZONED_DATE_TIME;
import static uk.gov.justice.services.test.utils.core.random.RandomGenerator.PAST_ZONED_DATE_TIME;
import static uk.gov.justice.services.test.utils.core.random.RandomGenerator.STRING;
import static uk.gov.justice.services.test.utils.core.reflection.ReflectionUtil.setField;
import static uk.gov.moj.cpp.hearing.domain.HearingState.INITIALISED;
import static uk.gov.moj.cpp.hearing.domain.HearingState.SHARED_AMEND_LOCKED_ADMIN_ERROR;
import static uk.gov.moj.cpp.hearing.domain.ResultsErrorType.VERSION_MISMATCH;
import static uk.gov.moj.cpp.hearing.event.HearingEventProcessor.PUBLIC_HEARING_DRAFT_RESULT_DELETED_V2;
import static uk.gov.moj.cpp.hearing.event.HearingEventProcessor.PUBLIC_HEARING_DRAFT_RESULT_SAVED;
import static uk.gov.moj.cpp.hearing.event.HearingEventProcessor.PUBLIC_HEARING_EVENT_AMENDED;
import static uk.gov.moj.cpp.hearing.utils.TestUtils.convertZonedDate;

import uk.gov.justice.core.courts.HearingDay;
import uk.gov.justice.core.courts.JurisdictionType;
import uk.gov.justice.core.courts.Target;
import uk.gov.justice.hearing.courts.referencedata.OrganisationalUnit;
import uk.gov.justice.services.common.converter.JsonObjectToObjectConverter;
import uk.gov.justice.services.common.converter.ObjectToJsonObjectConverter;
import uk.gov.justice.services.common.converter.ObjectToJsonValueConverter;
import uk.gov.justice.services.common.converter.StringToJsonObjectConverter;
import uk.gov.justice.services.common.converter.ZonedDateTimes;
import uk.gov.justice.services.common.converter.jackson.ObjectMapperProducer;
import uk.gov.justice.services.common.util.UtcClock;
import uk.gov.justice.services.core.enveloper.Enveloper;
import uk.gov.justice.services.core.requester.Requester;
import uk.gov.justice.services.core.sender.Sender;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.justice.services.messaging.Metadata;
import uk.gov.moj.cpp.hearing.command.result.RequestApprovalCommand;
import uk.gov.moj.cpp.hearing.domain.HearingState;
import uk.gov.moj.cpp.hearing.domain.event.HearingAmended;
import uk.gov.moj.cpp.hearing.domain.event.HearingDaysCancelled;
import uk.gov.moj.cpp.hearing.domain.event.HearingEffectiveTrial;
import uk.gov.moj.cpp.hearing.domain.event.HearingEventVacatedTrialCleared;
import uk.gov.moj.cpp.hearing.domain.event.HearingExtended;
import uk.gov.moj.cpp.hearing.domain.event.HearingTrialType;
import uk.gov.moj.cpp.hearing.domain.event.HearingTrialVacated;
import uk.gov.moj.cpp.hearing.domain.event.WitnessAddedToHearing;
import uk.gov.moj.cpp.hearing.domain.event.result.ManageResultsFailed;
import uk.gov.moj.cpp.hearing.event.service.UsersGroupService;
import uk.gov.moj.cpp.hearing.eventlog.HearingApplicationDetail;
import uk.gov.moj.cpp.hearing.eventlog.HearingCaseDetail;
import uk.gov.moj.cpp.hearing.eventlog.HearingDefendantDetail;
import uk.gov.moj.cpp.hearing.eventlog.PublicHearingEventTrialVacated;
import uk.gov.moj.cpp.hearing.test.CoreTestTemplates;

import java.io.IOException;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;

import javax.json.JsonArray;
import javax.json.JsonObject;
import javax.json.JsonObjectBuilder;
import javax.json.JsonValue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.common.io.Resources;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.provider.Arguments;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.mockito.Spy;

@SuppressWarnings({"unchecked", "unused"})

public class HearingEventProcessorTest {
    private static final String HEARING_INITIATED_EVENT = "hearing.initiated";
    private static final String RESULTS_SHARED_EVENT = "hearing.results-shared";
    private static final String DRAFT_RESULT_SAVED_PRIVATE_EVENT = "hearing.draft-result-saved";
    private static final String SHARE_RESULTS_FAILED_PRIVATE_EVENT = "hearing.share-results-failed";
    private static final String DELETE_HEARING_HMI_EVENT = "staginghmi.delete-hearing";
    private static final String FIELD_GENERIC_ID = "id";
    private static final String FIELD_GENERIC_TYPE = "type";
    private static final String FIELD_LEVEL = "level";
    private static final String FIELD_RESULT_LINES = "resultLines";
    private static final String FIELD_RESULT_LABEL = "resultLabel";
    private static final String FIELD_PROMPTS = "prompt";
    private static final String FIELD_PROMPT_LABEL = "label";
    private static final String FIELD_VALUE = "value";
    private static final String FIELD_PERSON_ID = "personId";
    private static final String FIELD_OFFENCE_ID = "offenceId";
    private static final String FIELD_CASE = "case";
    private static final String FIELD_CASE_ID = "caseId";
    private static final String FIELD_HEARING_ID = "hearingId";
    private static final String FIELD_HEARING_DAY = "hearingDay";
    private static final String NEW_HEARING_STATE = "newHearingState";
    private static final String FIELD_SHARED_TIME = "sharedTime";
    private static final String FIELD_HEARING_DEFINITION = "hearingEventDefinition";
    private static final String FIELD_HEARING_DEFINITION_ID = "hearingEventDefinitionId";
    private static final String FIELD_HEARING_EVENT = "hearingEvent";
    private static final String FIELD_HEARING = "hearing";
    private static final String FIELD_EVENT_TIME = "eventTime";
    private static final String FIELD_RECORDED_LABEL = "recordedLabel";
    private static final String FIELD_ALTERABLE = "alterable";
    private static final String FIELD_PRIORITY = "priority";
    private static final String FIELD_HEARING_EVENT_ID = "hearingEventId";
    private static final String FIELD_LAST_HEARING_EVENT_ID = "lastHearingEventId";
    private static final String FIELD_COURT = "court";
    private static final String FIELD_COURT_ROOM = "courtRoom";
    private static final String FIELD_CLERK_OF_THE_COURT_ID = "clerkOfTheCourtId";
    private static final String FIELD_CLERK_OF_THE_COURT_FIRST_NAME = "clerkOfTheCourtFirstName";
    private static final String FIELD_CLERK_OF_THE_COURT_LAST_NAME = "clerkOfTheCourtLastName";
    private static final String FIELD_START_DATE = "startDate";
    private static final String FIELD_LAST_MODIFIED_TIME = "lastModifiedTime";
    private static final String FIELD_CASE_URN = "caseUrn";
    private static final String FIELD_DURATION = "duration";
    private static final String FIELD_HEARING_TYPE = "hearingType";
    private static final String FIELD_COURT_CENTRE = "courtCentre";
    private static final String FIELD_COURT_CENTRE_NAME = "courtCentreName";
    private static final String FIELD_COURT_CENTER_ID = "courtCentreId";
    private static final String FIELD_COURT_ROOM_NAME = "courtRoomName";
    private static final String FIELD_COURT_ROOM_ID = "courtRoomId";
    private static final String FIELD_ROOM_ID = "roomId";
    private static final String FIELD_TARGET_ID = "targetId";
    private static final String FIELD_DEFENDANT_ID = "defendantId";
    private static final String FIELD_DRAFT_RESULT = "draftResult";
    private static final String FIELD_AMENDED_BY_USER_ID = "amendedByUserId";
    private static final String FIELD_HEARING_STATE = "hearingState";
    private static final String FIELD_VACATED_TRIAL_REASON_ID = "vacatedTrialReasonId";
    private static final String FIELD_CANCELLATION_REASON_CODE = "cancellationReasonCode";
    private static final int DURATION = 15;
    private static final String START_DATE_TIME = PAST_ZONED_DATE_TIME.next().toString();
    private static final String HEARING_TYPE = "TRIAL";
    private static final String COURT = STRING.next();
    private static final String COURT_ROOM_NUMBER = STRING.next();
    private static final UUID CLERK_OF_THE_COURT_ID = randomUUID();
    private static final String CLERK_OF_THE_COURT_FIRST_NAME = STRING.next();
    private static final String CLERK_OF_THE_COURT_LAST_NAME = STRING.next();
    private static final UUID PLEA_ID = randomUUID();
    private static final UUID DEFENDANT_ID = randomUUID();
    private static final UUID GENERIC_ID = randomUUID();
    private static final UUID LAST_SHARED_RESULT_ID = randomUUID();
    private static final String OBJECT_PLEA = "plea";
    private static final String FIELD_PLEA_DATE = "pleaDate";
    private static final String PLEA_VALUE = "GUILTY";
    private static final String LEVEL = "OFFENCE";
    private static final String RESULT_LABEL = "Imprisonment";
    private static final String PROMPT_LABEL_1 = "Imprisonment duration";
    private static final String PROMPT_VALUE_1 = "1 year 6 months";
    private static final String PROMPT_LABEL_2 = "Prison";
    private static final String PROMPT_VALUE_2 = "Wormwood Scrubs";
    private static final ZonedDateTime SHARED_TIME = PAST_ZONED_DATE_TIME.next();
    private static final UUID PERSON_ID = randomUUID();
    private static final UUID OFFENCE_ID = randomUUID();
    private static final UUID AMENDED_BY_USER_ID = randomUUID();
    private static final UUID CASE_ID = randomUUID();
    private static final UUID HEARING_ID = randomUUID();
    private static final UUID TARGET_ID = randomUUID();
    private static final String LABEL_VALUE = "hearing started";
    private static final String URN_VALUE = "47GD7822616";
    private static final String START_DATE = ZonedDateTimes.toString(now());
    private static final String LAST_MODIFIED_TIME = ZonedDateTimes.toString(PAST_ZONED_DATE_TIME.next());
    private static final String EVENT_TIME = ZonedDateTimes.toString(PAST_ZONED_DATE_TIME.next());
    private static final UUID COURT_CENTER_ID = randomUUID();
    private static final String COURT_CENTER_NAME = STRING.next();
    private static final UUID COURT_ROOM_ID = randomUUID();
    private static final String FIELD_JUDGE = "judge";
    private static final String FIELD_JUDGE_ID = "id";
    private static final String FIELD_JUDGE_FIRST_NAME = "firstName";
    private static final String FIELD_JUDGE_LAST_NAME = "lastName";
    private static final String FIELD_JUDGE_TITLE = "title";
    private static final UUID USER_ID = randomUUID();
    private static final String OUCODE = "A46AF00";
    private static final String CANCELLATION_REASON_CODE = "CNCL";
    private static final UUID hearingId = randomUUID();
    private static final UUID vacatedTrialReasonId = randomUUID();
    private static final UUID courtCentreId = randomUUID();
    private static final UUID organisationUnitId = randomUUID();
    private static final OrganisationalUnit organisationalUnit = OrganisationalUnit.organisationalUnit()
            .withId(organisationUnitId.toString())
            .withOucode(OUCODE)
            .build();

    @Spy
    private final Enveloper enveloper = createEnveloper();
    @Spy
    private final ObjectMapper objectMapper = new ObjectMapperProducer().objectMapper();
    @Spy
    private final JsonObjectToObjectConverter jsonObjectToObjectConverter = new JsonObjectToObjectConverter();
    @Spy
    private final ObjectToJsonValueConverter objectToJsonValueConverter = new ObjectToJsonValueConverter(this.objectMapper);
    @InjectMocks
    private HearingEventProcessor hearingEventProcessor;
    @Mock
    private Sender sender;
    @Mock
    private Requester requester;
    @Mock
    private JsonEnvelope responseEnvelope;
    @Captor
    private ArgumentCaptor<JsonEnvelope> envelopeArgumentCaptor;
    @Spy
    private final ObjectToJsonObjectConverter objectToJsonObjectConverter = new ObjectToJsonObjectConverter();

    @Mock
    private UsersGroupService usersGroupService;


    public static Stream<Arguments> provideListOfRequiredHearingField() {
        // @formatter:off
        return Stream.of(
                Arguments.of(FIELD_CASE_URN),
                Arguments.of(FIELD_COURT_CENTER_ID),
                Arguments.of(FIELD_COURT_CENTRE_NAME),
                Arguments.of(FIELD_COURT_ROOM_NAME),
                Arguments.of(FIELD_ROOM_ID),
                Arguments.of(FIELD_HEARING_TYPE)
        );
        // @formatter:on
    }

    @BeforeEach
    public void initMocks() {
        MockitoAnnotations.initMocks(this);
        setField(this.jsonObjectToObjectConverter, "objectMapper", new ObjectMapperProducer().objectMapper());
        setField(this.objectToJsonObjectConverter, "mapper", new ObjectMapperProducer().objectMapper());
    }

    @Test
    public void shouldPublishDraftResultSavedPublicEvent() {
        final String draftResult = "some random text";
        final Target target = CoreTestTemplates.target(HEARING_ID, USER_ID, randomUUID(), randomUUID()).build();
        final JsonEnvelope eventIn = createDraftResultSavedPrivateEvent(target);
        final InOrder inOrder = inOrder(sender);
        this.hearingEventProcessor.publicDraftResultSavedPublicEvent(eventIn);

        inOrder.verify(this.sender, times(1)).send(this.envelopeArgumentCaptor.capture());

        final JsonEnvelope envelopeOut = this.envelopeArgumentCaptor.getValue();
        assertThat(envelopeOut.metadata().name(), is(PUBLIC_HEARING_DRAFT_RESULT_SAVED));

        final RequestApprovalCommand requestApprovalCommand = jsonObjectToObjectConverter
                .convert(envelopeOut.payloadAsJsonObject(), RequestApprovalCommand.class);

        assertThat(requestApprovalCommand.getHearingId(), is(HEARING_ID));

    }

    @Test
    public void shouldHearingAmendedPublicEvent() {

        UUID userId = UUID.randomUUID();
        HearingState newHearingState = HearingState.SHARED_AMEND_LOCKED_ADMIN_ERROR;
        HearingAmended hearingAmended = new HearingAmended(HEARING_ID, userId, newHearingState);

        final JsonObjectBuilder result = createObjectBuilder()
                .add(NEW_HEARING_STATE, newHearingState.toString())
                .add(FIELD_HEARING_ID, HEARING_ID.toString());
        final JsonEnvelope eventIn = envelopeFrom(metadataWithRandomUUID("hearing.event.amended"), result.build());

        final InOrder inOrder = inOrder(sender);
        this.hearingEventProcessor.publicHearingAmended(eventIn);

        inOrder.verify(this.sender, times(1)).send(this.envelopeArgumentCaptor.capture());

        final JsonEnvelope envelopeOut = this.envelopeArgumentCaptor.getValue();
        assertThat(envelopeOut.metadata().name(), is(PUBLIC_HEARING_EVENT_AMENDED));

        final PublicHearingAmended publicHearingAmended = jsonObjectToObjectConverter
                .convert(envelopeOut.payloadAsJsonObject(), PublicHearingAmended.class);

        assertThat(publicHearingAmended.getHearingId(), is(HEARING_ID));

    }

    @Test
    public void shouldForwardResultsValidationFailedToPublicTopic() {
        final JsonObjectBuilder payload = createObjectBuilder()
                .add(FIELD_HEARING_ID, HEARING_ID.toString())
                .add(FIELD_HEARING_DAY, "2026-05-08")
                .add("userId", USER_ID.toString());
        final JsonEnvelope eventIn = envelopeFrom(
                metadataWithRandomUUID("hearing.events.results-validation-failed"),
                payload.build());

        this.hearingEventProcessor.handleResultsValidationFailed(eventIn);

        verify(this.sender, times(1)).send(this.envelopeArgumentCaptor.capture());

        final JsonEnvelope envelopeOut = this.envelopeArgumentCaptor.getValue();
        assertThat(envelopeOut.metadata().name(),
                is(HearingEventProcessor.PUBLIC_HEARING_RESULTS_VALIDATION_FAILED));
        // The processor is a pure passthrough — payload preserved unchanged.
        assertThat(envelopeOut.payloadAsJsonObject().getString(FIELD_HEARING_ID),
                is(HEARING_ID.toString()));
        assertThat(envelopeOut.payloadAsJsonObject().getString(FIELD_HEARING_DAY),
                is("2026-05-08"));
        assertThat(envelopeOut.payloadAsJsonObject().getString("userId"),
                is(USER_ID.toString()));
    }

    // LPT-2752: the UI unlocks the screen from these, so they must reach the public event untouched.
    @Test
    public void shouldForwardTheReopenedStateAndTheBookingsToReplace() {
        final UUID amendingUserId = UUID.randomUUID();
        final JsonEnvelope eventIn = envelopeFrom(
                metadataWithRandomUUID("hearing.events.results-validation-failed"),
                createObjectBuilder()
                        .add(FIELD_HEARING_ID, HEARING_ID.toString())
                        .add(FIELD_HEARING_DAY, "2026-12-07")
                        .add("bookingsToReplace", createArrayBuilder().add("bk-expired"))
                        .add("hearingState", HearingState.SHARED_AMEND_LOCKED_USER_ERROR.toString())
                        .add("amendedByUserId", amendingUserId.toString())
                        .build());

        this.hearingEventProcessor.handleResultsValidationFailed(eventIn);

        verify(this.sender, times(1)).send(this.envelopeArgumentCaptor.capture());
        final JsonObject payloadOut = this.envelopeArgumentCaptor.getValue().payloadAsJsonObject();
        assertThat(payloadOut.getJsonArray("bookingsToReplace").getString(0), is("bk-expired"));
        assertThat(payloadOut.getString("hearingState"), is(HearingState.SHARED_AMEND_LOCKED_USER_ERROR.toString()));
        assertThat(payloadOut.getString("amendedByUserId"), is(amendingUserId.toString()));
    }

    @Test
    public void shouldPublishDraftResultDeletedV2PublicEvent() {

        UUID userId = UUID.randomUUID();
        HearingState newHearingState = HearingState.SHARED_AMEND_LOCKED_ADMIN_ERROR;
        HearingAmended hearingAmended = new HearingAmended(HEARING_ID, userId, newHearingState);

        final JsonObjectBuilder result = createObjectBuilder()
                .add(FIELD_AMENDED_BY_USER_ID, userId.toString())
                .add(FIELD_HEARING_DAY, "2021-01-03")
                .add(FIELD_HEARING_ID, HEARING_ID.toString());
        final JsonEnvelope eventIn = envelopeFrom(metadataWithRandomUUID("hearing.draft-result-deleted-v2"), result.build());

        final InOrder inOrder = inOrder(sender);
        this.hearingEventProcessor.publicDraftResultDeletedV2PublicEvent(eventIn);

        inOrder.verify(this.sender, times(1)).send(this.envelopeArgumentCaptor.capture());

        final JsonEnvelope envelopeOut = this.envelopeArgumentCaptor.getValue();
        assertThat(envelopeOut.metadata().name(), is(PUBLIC_HEARING_DRAFT_RESULT_DELETED_V2));

        final PublicHearingDraftResultDeleted publicHearingDraftResultDeleted = jsonObjectToObjectConverter
                .convert(envelopeOut.payloadAsJsonObject(), PublicHearingDraftResultDeleted.class);

        assertThat(publicHearingDraftResultDeleted.getHearingId(), is(HEARING_ID));

    }

    @Test
    public void shouldPublishSaveDraftResultFailedPublicEvent() {
        final String draftResult = "some random text";
        final Target target = CoreTestTemplates.target(randomUUID(), randomUUID(), randomUUID(), randomUUID()).build();
        final JsonEnvelope eventIn = createDraftResultSavedPrivateEvent(target);

        this.hearingEventProcessor.handleSaveDraftResultFailedEvent(eventIn);

        verify(this.sender).send(this.envelopeArgumentCaptor.capture());
        final JsonEnvelope envelopeOut = this.envelopeArgumentCaptor.getValue();
        assertThat(envelopeOut.metadata().name(), is(HearingEventProcessor.PUBLIC_HEARING_SAVE_DRAFT_RESULT_FAILED));
        final PublicHearingSaveDraftResultFailed publicEventOut = jsonObjectToObjectConverter.convert(envelopeOut.payloadAsJsonObject(), PublicHearingSaveDraftResultFailed.class);
        assertThat(publicEventOut.getDefendantId(), is(target.getDefendantId()));
        assertThat(publicEventOut.getHearingId(), is(target.getHearingId()));
        assertThat(publicEventOut.getOffenceId(), is(target.getOffenceId()));
        assertThat(publicEventOut.getTargetId(), is(target.getTargetId()));
    }

    @Test
    public void shouldPublishSaveDraftResultVersionErrorPublicEvent() {
        final UUID hearingId = randomUUID();
        final UUID userId = randomUUID();
        final Integer version = 2;
        final UUID amendedByUserId = randomUUID();
        final Integer currentVersion = 1;
        final LocalDate hearingDay = LocalDate.now();
        final ManageResultsFailed manageResultsFailed = new ManageResultsFailed(hearingId, INITIALISED, VERSION_MISMATCH.toError(String.format("Share results failed for version: %s", version)), hearingDay, currentVersion, amendedByUserId, version, userId);
        final String userIds = String.join(",", List.of(userId.toString(), amendedByUserId.toString()));

        final JsonObject jsonObject = this.objectToJsonObjectConverter.convert(manageResultsFailed);
        final JsonEnvelope eventIn = envelopeFrom(metadataWithRandomUUID(DRAFT_RESULT_SAVED_PRIVATE_EVENT), jsonObject);
        when(usersGroupService.getUserDetails(eventIn, userIds)).thenReturn(Map.of(amendedByUserId, "amended user", userId, "requested user"));

        this.hearingEventProcessor.handleSaveDraftResultVersionErrorEvent(eventIn);

        verify(this.sender).send(this.envelopeArgumentCaptor.capture());
        final JsonEnvelope envelopeOut = this.envelopeArgumentCaptor.getValue();
        assertThat(envelopeOut.metadata().name(), is(HearingEventProcessor.PUBLIC_HEARING_MANAGE_RESULTS_FAILED));
        final PublicManageResultsFailed publicEventOut = jsonObjectToObjectConverter.convert(envelopeOut.payloadAsJsonObject(), PublicManageResultsFailed.class);
        assertThat(publicEventOut.getHearingId(), is(manageResultsFailed.getHearingId()));
        assertThat(publicEventOut.getHearingState(), is(manageResultsFailed.getHearingState()));
        assertThat(publicEventOut.getError().getType(), is(manageResultsFailed.getResultsError().getType()));
        assertThat(publicEventOut.getError().getCode(), is(manageResultsFailed.getResultsError().getCode()));
        assertThat(publicEventOut.getError().getReason(), is(manageResultsFailed.getResultsError().getReason()));

        assertThat(publicEventOut.getInfo().get("lastUpdatedVersion"), is(manageResultsFailed.getLastUpdatedVersion()));
        assertThat(publicEventOut.getInfo().get("lastUpdatedByUserName"), is("amended user"));
        assertThat(publicEventOut.getInfo().get("version"), is(manageResultsFailed.getVersion()));
        assertThat(publicEventOut.getInfo().get("hearingDay"), is(hearingDay.toString()));
        assertThat(publicEventOut.getInfo().get("lastUpdatedVersion"), is(1));
        assertThat(publicEventOut.getInfo().get("version"), is(2));
    }

    @Test
    public void shouldPublishAmendHearingErrorPublicEvent() {
        final UUID hearingId = randomUUID();
        final UUID userId = randomUUID();
        final Integer version = 2;
        final UUID amendedByUserId = randomUUID();
        final Integer currentVersion = 1;
        final LocalDate hearingDay = LocalDate.now();
        final ManageResultsFailed manageResultsFailed = new ManageResultsFailed(hearingId, SHARED_AMEND_LOCKED_ADMIN_ERROR,
                VERSION_MISMATCH.toError(String.format("Amend results not permitted! Hearing locked by different user %s", amendedByUserId)), amendedByUserId, userId);
        final String userIds = String.join(",", List.of(userId.toString(), amendedByUserId.toString()));

        final JsonObject jsonObject = this.objectToJsonObjectConverter.convert(manageResultsFailed);
        final JsonEnvelope eventIn = envelopeFrom(metadataWithRandomUUID(DRAFT_RESULT_SAVED_PRIVATE_EVENT), jsonObject);
        when(usersGroupService.getUserDetails(eventIn, userIds)).thenReturn(Map.of(amendedByUserId, "amended user", userId, "requested user"));

        this.hearingEventProcessor.handleSaveDraftResultVersionErrorEvent(eventIn);

        verify(this.sender).send(this.envelopeArgumentCaptor.capture());
        final JsonEnvelope envelopeOut = this.envelopeArgumentCaptor.getValue();
        assertThat(envelopeOut.metadata().name(), is(HearingEventProcessor.PUBLIC_HEARING_MANAGE_RESULTS_FAILED));
        final PublicManageResultsFailed publicEventOut = jsonObjectToObjectConverter.convert(envelopeOut.payloadAsJsonObject(), PublicManageResultsFailed.class);
        assertThat(publicEventOut.getHearingId(), is(manageResultsFailed.getHearingId()));
        assertThat(publicEventOut.getHearingState(), is(manageResultsFailed.getHearingState()));
        assertThat(publicEventOut.getError().getType(), is(manageResultsFailed.getResultsError().getType()));
        assertThat(publicEventOut.getError().getCode(), is(manageResultsFailed.getResultsError().getCode()));
        assertThat(publicEventOut.getError().getReason(), is(manageResultsFailed.getResultsError().getReason()));

        assertThat(publicEventOut.getInfo().get("lastUpdatedVersion"), is(manageResultsFailed.getLastUpdatedVersion()));
        assertThat(publicEventOut.getInfo().get("lastUpdatedByUserName"), is("amended user"));
        assertThat(publicEventOut.getInfo().get("version"), is(manageResultsFailed.getVersion()));
        assertThat(publicEventOut.getInfo().get("hearingDay"), is(nullValue()));
        assertThat(publicEventOut.getInfo().get("lastUpdatedVersion"), is(nullValue()));
        assertThat(publicEventOut.getInfo().get("version"), is(nullValue()));
    }

    @Test
    public void shouldPublishShareResultsFailedPublicEvent() {
        final String draftResult = "some random text";

        final JsonObjectBuilder result = createObjectBuilder()
                .add(FIELD_AMENDED_BY_USER_ID, AMENDED_BY_USER_ID.toString())
                .add(FIELD_HEARING_STATE, INITIALISED.toString())
                .add(FIELD_HEARING_ID, HEARING_ID.toString());

        final JsonEnvelope eventIn = envelopeFrom(metadataWithRandomUUID(SHARE_RESULTS_FAILED_PRIVATE_EVENT), result.build());

        this.hearingEventProcessor.handleShareResultsFailedEvent(eventIn);

        verify(this.sender).send(this.envelopeArgumentCaptor.capture());
        final JsonEnvelope envelopeOut = this.envelopeArgumentCaptor.getValue();
        assertThat(envelopeOut.metadata().name(), is(HearingEventProcessor.PUBLIC_HEARING_SHARE_RESULTS_FAILED));
        final PublicHearingShareResultsFailed publicEventOut = jsonObjectToObjectConverter.convert(envelopeOut.payloadAsJsonObject(), PublicHearingShareResultsFailed.class);
        assertThat(publicEventOut.getHearingState(), is(INITIALISED));
        assertThat(publicEventOut.getHearingId(), is(HEARING_ID));
        assertThat(publicEventOut.getAmendedByUserId(), is(AMENDED_BY_USER_ID));
    }

    @Test
    public void shouldTriggerPublicHearingTrialVacatedEventForEffectiveTrial() {
        final UUID hearingId = randomUUID();

        final HearingEffectiveTrial hearingEffectiveTrial = new HearingEffectiveTrial(hearingId, true);
        final JsonEnvelope eventIn = createJsonEnvelope(hearingEffectiveTrial);

        this.hearingEventProcessor.publicHearingEventEffectiveTrialSetPublicEvent(eventIn);

        verify(this.sender, times(1)).send(this.envelopeArgumentCaptor.capture());
        final JsonEnvelope envelopeOut = this.envelopeArgumentCaptor.getValue();
        assertThat(envelopeOut.metadata().name(), is(HearingEventProcessor.PUBLIC_HEARING_TRIAL_VACATED));
        final PublicHearingEventTrialVacated publicEventOut = jsonObjectToObjectConverter.convert(envelopeOut.payloadAsJsonObject(), PublicHearingEventTrialVacated.class);
        assertThat(publicEventOut.getHearingId(), is(hearingEffectiveTrial.getHearingId()));
    }


    @Test
    public void shouldTriggerPublicHearingTrialVacatedEventForCrackedTrial() {
        final UUID hearingId = randomUUID();
        final UUID trialTypeId = randomUUID();
        final UUID crackedIneffectiveSubReasonId = randomUUID();

        final HearingTrialType hearingTrialType = new HearingTrialType(hearingId, trialTypeId, "code", "cracked", "desc",crackedIneffectiveSubReasonId);
        final JsonEnvelope eventIn = createJsonEnvelope(hearingTrialType);

        this.hearingEventProcessor.publicHearingEventTrialTypeSetPublicEvent(eventIn);

        verify(this.sender, times(1)).send(this.envelopeArgumentCaptor.capture());
        final JsonEnvelope envelopeOut = this.envelopeArgumentCaptor.getValue();
        assertThat(envelopeOut.metadata().name(), is(HearingEventProcessor.PUBLIC_HEARING_TRIAL_VACATED));
        final PublicHearingEventTrialVacated publicEventOut = jsonObjectToObjectConverter.convert(envelopeOut.payloadAsJsonObject(), PublicHearingEventTrialVacated.class);
        assertThat(publicEventOut.getHearingId(), is(hearingTrialType.getHearingId()));
    }

    @Test
    public void shouldTriggerCommandHearingRescheduled() {
        final UUID hearingId = randomUUID();
        final HearingEventVacatedTrialCleared hearingEventRescheduled = new HearingEventVacatedTrialCleared(hearingId);
        final JsonObject jsonObject = this.objectToJsonObjectConverter.convert(hearingEventRescheduled);
        final Metadata metadata = metadataWithDefaults().build();
        this.hearingEventProcessor.handlePublicListingHearingRescheduled(envelopeFrom(metadata, jsonObject));

        verify(this.sender, times(1)).send(this.envelopeArgumentCaptor.capture());
        final JsonEnvelope envelopeOut = this.envelopeArgumentCaptor.getValue();
        assertThat(envelopeOut.metadata().name(), is(HearingEventProcessor.COMMAND_LISTING_HEARING_RESCHEDULED));
    }

    @Test
    public void shouldTriggerCommandBreachApplicationsToBeAdded() {
        final UUID hearingId = randomUUID();
        final HearingEventVacatedTrialCleared hearingEventRescheduled = new HearingEventVacatedTrialCleared(hearingId);
        final JsonObject jsonObject = this.objectToJsonObjectConverter.convert(hearingEventRescheduled);
        final Metadata metadata = metadataWithDefaults().build();
        this.hearingEventProcessor.handlePublicBreachApplicationsToBeAddedToHearing(envelopeFrom(metadata, jsonObject));

        verify(this.sender, times(1)).send(this.envelopeArgumentCaptor.capture());
        final JsonEnvelope envelopeOut = this.envelopeArgumentCaptor.getValue();
        assertThat(envelopeOut.metadata().name(), is(HearingEventProcessor.COMMAND_BREACH_APPLICATIONS_TO_BE_ADDED));
    }


    @Test
    public void shouldTriggerPublicHearingTrialVacatedEventForVacatedTrial() {
        final UUID hearingId = randomUUID();
        final UUID trialTypeId = randomUUID();

        HearingCaseDetail caseDetail = new HearingCaseDetail();
        caseDetail.setCaseId(randomUUID());
        HearingDefendantDetail defendantDetail = new HearingDefendantDetail();
        defendantDetail.setDefendantId(randomUUID());
        defendantDetail.setDefendantFirstName("firstName");
        defendantDetail.setDefendantLastName("lastName");
        defendantDetail.setDefendantRemandStatus("status");
        caseDetail.setDefendantDetails(of(defendantDetail));


        HearingApplicationDetail applicationCaseDetail = new HearingApplicationDetail();
        applicationCaseDetail.setApplicationId(randomUUID());
        applicationCaseDetail.setApplicationReference("TFL34652354");
        HearingDefendantDetail applicationDefendantDetail = new HearingDefendantDetail();
        applicationDefendantDetail.setDefendantId(randomUUID());
        applicationDefendantDetail.setDefendantFirstName("firstName");
        applicationDefendantDetail.setDefendantLastName("lastName");
        applicationDefendantDetail.setDefendantRemandStatus("status");
        applicationCaseDetail.setSubject(applicationDefendantDetail);

        final UtcClock utcClock = new UtcClock();
        final HearingTrialVacated hearingTrialType = new HearingTrialVacated(hearingId, trialTypeId, "code", "cracked", "desc", courtCentreId, false, utcClock.now(), of(caseDetail), of(applicationCaseDetail), JurisdictionType.CROWN);
        final JsonEnvelope eventIn = createJsonEnvelope(hearingTrialType);

        this.hearingEventProcessor.publicHearingEventVacateTrialTypeSetPublicEvent(eventIn);

        verify(this.sender, times(1)).send(this.envelopeArgumentCaptor.capture());
        final JsonEnvelope envelopeOut = this.envelopeArgumentCaptor.getValue();
        assertThat(envelopeOut.metadata().name(), is(HearingEventProcessor.PUBLIC_HEARING_TRIAL_VACATED));
        final PublicHearingEventTrialVacated publicEventOut = jsonObjectToObjectConverter.convert(envelopeOut.payloadAsJsonObject(), PublicHearingEventTrialVacated.class);
        assertThat(publicEventOut.getHearingId(), is(hearingTrialType.getHearingId()));
        assertThat(publicEventOut.getVacatedTrialReasonId(), is(hearingTrialType.getVacatedTrialReasonId()));
        assertThat(publicEventOut.getJurisdictionType(), is(hearingTrialType.getJurisdictionType()));
        assertThat(publicEventOut.getCaseDetails().size(), is(hearingTrialType.getCaseDetails().size()));
        assertThat(publicEventOut.getCaseDetails().get(0).getCaseId(), is(hearingTrialType.getCaseDetails().get(0).getCaseId()));
        assertThat(publicEventOut.getCaseDetails().get(0).getCaseUrn(), is(hearingTrialType.getCaseDetails().get(0).getCaseUrn()));
        assertThat(publicEventOut.getCaseDetails().get(0).getDefendantDetails().size(), is(hearingTrialType.getCaseDetails().get(0).getDefendantDetails().size()));
        assertThat(publicEventOut.getCaseDetails().get(0).getDefendantDetails().get(0).getDefendantId(), is(hearingTrialType.getCaseDetails().get(0).getDefendantDetails().get(0).getDefendantId()));
        assertThat(publicEventOut.getCaseDetails().get(0).getDefendantDetails().get(0).getDefendantFirstName(), is(hearingTrialType.getCaseDetails().get(0).getDefendantDetails().get(0).getDefendantFirstName()));
        assertThat(publicEventOut.getCaseDetails().get(0).getDefendantDetails().get(0).getDefendantLastName(), is(hearingTrialType.getCaseDetails().get(0).getDefendantDetails().get(0).getDefendantLastName()));
        assertThat(publicEventOut.getCaseDetails().get(0).getDefendantDetails().get(0).getDefendantRemandStatus(), is(hearingTrialType.getCaseDetails().get(0).getDefendantDetails().get(0).getDefendantRemandStatus()));
        assertThat(publicEventOut.getApplicationDetails().size(), is(hearingTrialType.getApplicationDetails().size()));
        assertThat(publicEventOut.getApplicationDetails().get(0).getApplicationId(), is(hearingTrialType.getApplicationDetails().get(0).getApplicationId()));
        assertThat(publicEventOut.getApplicationDetails().get(0).getApplicationReference(), is(hearingTrialType.getApplicationDetails().get(0).getApplicationReference()));
        assertThat(publicEventOut.getApplicationDetails().get(0).getSubject().getDefendantLastName(), is(hearingTrialType.getApplicationDetails().get(0).getSubject().getDefendantLastName()));
        assertThat(publicEventOut.getApplicationDetails().get(0).getSubject().getDefendantFirstName(), is(hearingTrialType.getApplicationDetails().get(0).getSubject().getDefendantFirstName()));
        assertThat(publicEventOut.getApplicationDetails().get(0).getSubject().getDefendantRemandStatus(), is(hearingTrialType.getApplicationDetails().get(0).getSubject().getDefendantRemandStatus()));
        assertThat(publicEventOut.getApplicationDetails().get(0).getSubject().getDefendantId(), is(hearingTrialType.getApplicationDetails().get(0).getSubject().getDefendantId()));

    }

    @Test
    public void shouldTriggerPublicHearingTrialVacatedEventForVacatedTrialAndCourtCentreIdIsNotExist() {
        final UUID hearingId = randomUUID();
        final UUID trialTypeId = randomUUID();

        HearingCaseDetail caseDetail = new HearingCaseDetail();
        caseDetail.setCaseId(randomUUID());
        HearingDefendantDetail defendantDetail = new HearingDefendantDetail();
        defendantDetail.setDefendantId(randomUUID());
        defendantDetail.setDefendantFirstName("firstName");
        defendantDetail.setDefendantLastName("lastName");
        defendantDetail.setDefendantRemandStatus("status");
        caseDetail.setDefendantDetails(of(defendantDetail));


        HearingApplicationDetail applicationCaseDetail = new HearingApplicationDetail();
        applicationCaseDetail.setApplicationId(randomUUID());
        applicationCaseDetail.setApplicationReference("TFL34652354");
        HearingDefendantDetail applicationDefendantDetail = new HearingDefendantDetail();
        applicationDefendantDetail.setDefendantId(randomUUID());
        applicationDefendantDetail.setDefendantFirstName("firstName");
        applicationDefendantDetail.setDefendantLastName("lastName");
        applicationDefendantDetail.setDefendantRemandStatus("status");
        applicationCaseDetail.setSubject(applicationDefendantDetail);

        final UtcClock utcClock = new UtcClock();
        final HearingTrialVacated hearingTrialType = new HearingTrialVacated(hearingId, trialTypeId, "code", "cracked", "desc", null, false, utcClock.now(), of(caseDetail), of(applicationCaseDetail), JurisdictionType.CROWN);
        final JsonEnvelope eventIn = createJsonEnvelope(hearingTrialType);

        this.hearingEventProcessor.publicHearingEventVacateTrialTypeSetPublicEvent(eventIn);

        verify(this.sender, times(1)).send(this.envelopeArgumentCaptor.capture());
        final JsonEnvelope envelopeOut = this.envelopeArgumentCaptor.getValue();
        assertThat(envelopeOut.metadata().name(), is(HearingEventProcessor.PUBLIC_HEARING_TRIAL_VACATED));
        final PublicHearingEventTrialVacated publicEventOut = jsonObjectToObjectConverter.convert(envelopeOut.payloadAsJsonObject(), PublicHearingEventTrialVacated.class);
        assertThat(publicEventOut.getHearingId(), is(hearingTrialType.getHearingId()));
        assertThat(publicEventOut.getVacatedTrialReasonId(), is(hearingTrialType.getVacatedTrialReasonId()));
        assertThat(publicEventOut.getJurisdictionType(), is(hearingTrialType.getJurisdictionType()));
        assertThat(publicEventOut.getCaseDetails().size(), is(hearingTrialType.getCaseDetails().size()));
        assertThat(publicEventOut.getCaseDetails().get(0).getCaseId(), is(hearingTrialType.getCaseDetails().get(0).getCaseId()));
        assertThat(publicEventOut.getCaseDetails().get(0).getCaseUrn(), is(hearingTrialType.getCaseDetails().get(0).getCaseUrn()));
        assertThat(publicEventOut.getCaseDetails().get(0).getDefendantDetails().size(), is(hearingTrialType.getCaseDetails().get(0).getDefendantDetails().size()));
        assertThat(publicEventOut.getCaseDetails().get(0).getDefendantDetails().get(0).getDefendantId(), is(hearingTrialType.getCaseDetails().get(0).getDefendantDetails().get(0).getDefendantId()));
        assertThat(publicEventOut.getCaseDetails().get(0).getDefendantDetails().get(0).getDefendantFirstName(), is(hearingTrialType.getCaseDetails().get(0).getDefendantDetails().get(0).getDefendantFirstName()));
        assertThat(publicEventOut.getCaseDetails().get(0).getDefendantDetails().get(0).getDefendantLastName(), is(hearingTrialType.getCaseDetails().get(0).getDefendantDetails().get(0).getDefendantLastName()));
        assertThat(publicEventOut.getCaseDetails().get(0).getDefendantDetails().get(0).getDefendantRemandStatus(), is(hearingTrialType.getCaseDetails().get(0).getDefendantDetails().get(0).getDefendantRemandStatus()));
        assertThat(publicEventOut.getApplicationDetails().size(), is(hearingTrialType.getApplicationDetails().size()));
        assertThat(publicEventOut.getApplicationDetails().get(0).getApplicationId(), is(hearingTrialType.getApplicationDetails().get(0).getApplicationId()));
        assertThat(publicEventOut.getApplicationDetails().get(0).getApplicationReference(), is(hearingTrialType.getApplicationDetails().get(0).getApplicationReference()));
        assertThat(publicEventOut.getApplicationDetails().get(0).getSubject().getDefendantLastName(), is(hearingTrialType.getApplicationDetails().get(0).getSubject().getDefendantLastName()));
        assertThat(publicEventOut.getApplicationDetails().get(0).getSubject().getDefendantFirstName(), is(hearingTrialType.getApplicationDetails().get(0).getSubject().getDefendantFirstName()));
        assertThat(publicEventOut.getApplicationDetails().get(0).getSubject().getDefendantRemandStatus(), is(hearingTrialType.getApplicationDetails().get(0).getSubject().getDefendantRemandStatus()));
        assertThat(publicEventOut.getApplicationDetails().get(0).getSubject().getDefendantId(), is(hearingTrialType.getApplicationDetails().get(0).getSubject().getDefendantId()));

    }

    @Test
    public void shouldTriggerPublicHearingDaysCancelledForCrackedTrial() {
        final UUID hearingId = randomUUID();
        final ZonedDateTime futureSittingDay = convertZonedDate(FUTURE_ZONED_DATE_TIME.next());
        final ZonedDateTime pastSittingDay = convertZonedDate(PAST_ZONED_DATE_TIME.next());
        final List<HearingDay> hearingDayList = Arrays.asList(new HearingDay.Builder().withIsCancelled(true).withSittingDay(futureSittingDay).build(),
                new HearingDay.Builder().withIsCancelled(false).withSittingDay(pastSittingDay).build());
        final HearingDaysCancelled hearingDaysCancelled = new HearingDaysCancelled(hearingId, hearingDayList);
        final JsonEnvelope eventIn = createJsonEnvelope(hearingDaysCancelled);

        this.hearingEventProcessor.handleHearingDaysCancelled(eventIn);

        verify(this.sender).send(this.envelopeArgumentCaptor.capture());
        final JsonEnvelope envelopeOut = this.envelopeArgumentCaptor.getValue();
        assertThat(envelopeOut.metadata().name(), is("public.hearing.hearing-days-cancelled"));
        final HearingDaysCancelled publicEvent = jsonObjectToObjectConverter.convert(envelopeOut.payloadAsJsonObject(), HearingDaysCancelled.class);
        assertThat(publicEvent.getHearingId(), is(hearingDaysCancelled.getHearingId()));
        List<HearingDay> hearingDays = publicEvent.getHearingDays();

        assertThat(hearingDays.size(), is(2));
        assertThat(hearingDays, hasItem(hasProperty("isCancelled", is(true))));
        assertThat(hearingDays, hasItem(hasProperty("sittingDay", is(futureSittingDay.withZoneSameLocal(of("UTC"))))));
        assertThat(hearingDays, hasItem(hasProperty("isCancelled", is(false))));
        assertThat(hearingDays, hasItem(hasProperty("sittingDay", is(pastSittingDay.withZoneSameLocal(of("UTC"))))));
    }

    @Test
    public void shouldTriggerPublicHearingExtended() {
        final UUID hearingId = randomUUID();
        final ZonedDateTime futureSittingDay = convertZonedDate(FUTURE_ZONED_DATE_TIME.next());
        final ZonedDateTime pastSittingDay = convertZonedDate(PAST_ZONED_DATE_TIME.next());
        final List<HearingDay> hearingDayList = Arrays.asList(new HearingDay.Builder().withIsCancelled(true).withSittingDay(futureSittingDay).build(),
                new HearingDay.Builder().withIsCancelled(false).withSittingDay(pastSittingDay).build());
        final HearingExtended hearingExtended = new HearingExtended(hearingId, hearingDayList, null, null, null, null, null);
        final JsonEnvelope eventIn = createJsonEnvelope(hearingExtended);

        this.hearingEventProcessor.handleHearingExtended(eventIn);

        verify(this.sender).send(this.envelopeArgumentCaptor.capture());
        final JsonEnvelope envelopeOut = this.envelopeArgumentCaptor.getValue();
        assertThat(envelopeOut.metadata().name(), is("public.hearing.hearing-extended"));
        final HearingDaysCancelled publicEvent = jsonObjectToObjectConverter.convert(envelopeOut.payloadAsJsonObject(), HearingDaysCancelled.class);
        assertThat(publicEvent.getHearingId(), is(hearingExtended.getHearingId()));
        List<HearingDay> hearingDays = publicEvent.getHearingDays();

        assertThat(hearingDays.size(), is(2));
        assertThat(hearingDays, hasItem(hasProperty("isCancelled", is(true))));
        assertThat(hearingDays, hasItem(hasProperty("sittingDay", is(futureSittingDay.withZoneSameLocal(of("UTC"))))));
        assertThat(hearingDays, hasItem(hasProperty("isCancelled", is(false))));
        assertThat(hearingDays, hasItem(hasProperty("sittingDay", is(pastSittingDay.withZoneSameLocal(of("UTC"))))));
    }

    @Test
    public void shouldHandleWitnessAdded() {
        final UUID hearingId = randomUUID();
        final WitnessAddedToHearing witnessAddedToHearing = new WitnessAddedToHearing("Test", hearingId);
        final JsonEnvelope eventIn = createJsonEnvelope(witnessAddedToHearing);

        this.hearingEventProcessor.handleWitnessAdded(eventIn);

        verify(this.sender).send(this.envelopeArgumentCaptor.capture());
        final JsonEnvelope envelopeOut = this.envelopeArgumentCaptor.getValue();
        assertThat(envelopeOut.metadata().name(), is("public.hearing.hearing-witness-added"));
    }

    private <E, C> C transactEvent2Command(final E typedEvent, final Consumer<JsonEnvelope> methodUnderTest, final Class<?> commandClass, int sendCount) {
        final JsonValue payload = this.objectToJsonValueConverter.convert(typedEvent);
        final Metadata metadata = metadataWithDefaults().build();
        final JsonEnvelope event = envelopeFrom(metadata, payload);
        methodUnderTest.accept(event);
        verify(this.sender, times(sendCount)).send(this.envelopeArgumentCaptor.capture());
        List<JsonEnvelope> messages = this.envelopeArgumentCaptor.getAllValues();

        final JsonEnvelope result = messages.get(0);//this.envelopeArgumentCaptor.getValue();
        final JsonObject resultingPayload = result.payloadAsJsonObject();
        return (C) jsonObjectToObjectConverter.convert(resultingPayload, commandClass);
    }

    private JsonEnvelope createResultsSharedEvent() {
        final JsonArray resultLines = createArrayBuilder().add(
                        createObjectBuilder()
                                .add(FIELD_GENERIC_ID, GENERIC_ID.toString())
                                .add(FIELD_DEFENDANT_ID, DEFENDANT_ID.toString())
                                .add(FIELD_CASE_ID, CASE_ID.toString())
                                .add(FIELD_OFFENCE_ID, OFFENCE_ID.toString())
                                .add(FIELD_LEVEL, LEVEL)
                                .add(FIELD_RESULT_LABEL, RESULT_LABEL)
                                .add(FIELD_COURT, COURT)
                                .add(FIELD_COURT_ROOM, COURT_ROOM_NUMBER)
                                .add(FIELD_CLERK_OF_THE_COURT_ID, CLERK_OF_THE_COURT_ID.toString())
                                .add(FIELD_CLERK_OF_THE_COURT_FIRST_NAME, CLERK_OF_THE_COURT_FIRST_NAME)
                                .add(FIELD_CLERK_OF_THE_COURT_LAST_NAME, CLERK_OF_THE_COURT_LAST_NAME)
                                .add(FIELD_PROMPTS, createArrayBuilder()
                                        .add(createObjectBuilder()
                                                .add(FIELD_PROMPT_LABEL, PROMPT_LABEL_1)
                                                .add(FIELD_VALUE, PROMPT_VALUE_1))
                                        .add(createObjectBuilder()
                                                .add(FIELD_PROMPT_LABEL, PROMPT_LABEL_2)
                                                .add(FIELD_VALUE, PROMPT_VALUE_2))))
                .build();

        final JsonObject shareResult = createObjectBuilder()
                .add(FIELD_HEARING_ID, HEARING_ID.toString())
                .add(FIELD_SHARED_TIME, ZonedDateTimes.toString(SHARED_TIME))
                .add(FIELD_RESULT_LINES, resultLines)
                .build();

        return envelopeFrom(metadataWithRandomUUID(RESULTS_SHARED_EVENT), shareResult);
    }

    private JsonEnvelope prepareHearingEventLoggedEvent() {
        return createEnvelope("hearing.hearing-event-logged",
                createObjectBuilder()
                        .add(FIELD_EVENT_TIME, EVENT_TIME)
                        .add(FIELD_RECORDED_LABEL, LABEL_VALUE)
                        .add(FIELD_HEARING_EVENT_ID, GENERIC_ID.toString())
                        .add(FIELD_HEARING_ID, GENERIC_ID.toString())
                        .add(FIELD_HEARING_DEFINITION_ID, GENERIC_ID.toString())
                        .add(FIELD_LAST_MODIFIED_TIME, LAST_MODIFIED_TIME)
                        .add(FIELD_ALTERABLE, true)
                        .build());
    }

    private JsonEnvelope prepareHearingEventUpdatedEvent() {
        return createEnvelope("hearing.hearing-event-logged",
                createObjectBuilder()
                        .add(FIELD_EVENT_TIME, EVENT_TIME)
                        .add(FIELD_RECORDED_LABEL, LABEL_VALUE)
                        .add(FIELD_HEARING_EVENT_ID, GENERIC_ID.toString())
                        .add(FIELD_LAST_HEARING_EVENT_ID, GENERIC_ID.toString())
                        .add(FIELD_HEARING_DEFINITION_ID, GENERIC_ID.toString())
                        .add(FIELD_HEARING_ID, GENERIC_ID.toString())
                        .add(FIELD_LAST_MODIFIED_TIME, LAST_MODIFIED_TIME)
                        .add(FIELD_ALTERABLE, true)
                        .build());
    }

    private JsonEnvelope createDraftResultSavedPrivateEvent(final uk.gov.justice.core.courts.Target target) {
        final JsonObject jsonObject = this.objectToJsonObjectConverter.convert(target);
        return envelope().withPayloadOf(jsonObject, "target").with(metadataWithRandomUUID(DRAFT_RESULT_SAVED_PRIVATE_EVENT).withUserId(USER_ID.toString())).build();
    }

    private JsonEnvelope createDraftResultSavedPrivateEvent(String draftResult) {

        final JsonObjectBuilder result = createObjectBuilder()
                .add(FIELD_TARGET_ID, TARGET_ID.toString())
                .add(FIELD_DEFENDANT_ID, DEFENDANT_ID.toString())
                .add(FIELD_OFFENCE_ID, OFFENCE_ID.toString())
                .add(FIELD_DRAFT_RESULT, draftResult)
                .add(FIELD_HEARING_ID, HEARING_ID.toString());
        return envelopeFrom(metadataWithRandomUUID(DRAFT_RESULT_SAVED_PRIVATE_EVENT), result.build());
    }

    private <T> JsonEnvelope createJsonEnvelope(final T payload) {
        final JsonObject jsonObject = this.objectToJsonObjectConverter.convert(payload);
        final Metadata metadata = metadataWithDefaults().build();
        return envelopeFrom(metadata, jsonObject);
    }

    private void fakeHearingDetailsAndProgressionCaseDetails() {
        final JsonObject hearingDetailsResponse = createObjectBuilder()
                .add("hearingId", HEARING_ID.toString())
                .add("caseIds", createArrayBuilder().add(CASE_ID.toString()))
                .add("courtCentreId", COURT_CENTER_ID.toString())
                .add("courtCentreName", COURT_CENTER_NAME)
                .add("roomName", COURT_ROOM_NUMBER)
                .add("roomId", COURT_ROOM_ID.toString())
                .add("hearingType", HEARING_TYPE)
                .build();

        final JsonObject caseResponse = createObjectBuilder()
                .add("caseUrn", URN_VALUE)
                .add("caseIds", createArrayBuilder().add(CASE_ID.toString()))
                .build();
        when(this.requester.request(any(JsonEnvelope.class))).thenReturn(this.responseEnvelope);
        when(this.responseEnvelope.payloadAsJsonObject()).thenReturn(hearingDetailsResponse).thenReturn(caseResponse);
    }

    private void fakeCaseResponseWithHearingDetailsWithoutField(final String fieldToRemove) {
        final JsonObjectBuilder objectBuilder = createObjectBuilder()
                .add("caseIds", createArrayBuilder().add(CASE_ID.toString()));

        if (!FIELD_CASE_URN.equals(fieldToRemove)) {
            objectBuilder.add("caseUrn", JsonValue.NULL);
        }

        if (!FIELD_COURT_CENTER_ID.equals(fieldToRemove)) {
            objectBuilder.add("courtCentreId", randomUUID().toString());
        }

        if (!FIELD_COURT_CENTRE_NAME.equals(fieldToRemove)) {
            objectBuilder.add("courtCentreName", STRING.next());
        }

        if (!FIELD_COURT_CENTRE_NAME.equals(fieldToRemove)) {
            objectBuilder.add("roomName", STRING.next());
        }

        if (!FIELD_ROOM_ID.equals(fieldToRemove)) {
            objectBuilder.add("roomId", randomUUID().toString());
        }

        final JsonObject jsonObject = objectBuilder.build();

        when(this.requester.request(any(JsonEnvelope.class))).thenReturn(this.responseEnvelope);
        when(this.responseEnvelope.payloadAsJsonObject()).thenReturn(jsonObject);
    }

    private JsonEnvelope getJsonHearingAddedEnvelope() {
        final JsonObjectBuilder hearing = createObjectBuilder();
        hearing.add(FIELD_GENERIC_ID, GENERIC_ID.toString());
        hearing.add(FIELD_GENERIC_TYPE, HEARING_TYPE);
        hearing.add(FIELD_CASE_ID, CASE_ID.toString());
        final JsonObject jsonObject = createObjectBuilder().add(FIELD_CASE_ID, CASE_ID.toString())
                .add("hearing", hearing).build();

        final Metadata metadata = metadataWithDefaults().build();
        return envelopeFrom(metadata, jsonObject);

    }

    private JsonEnvelope getJsonPublicHearingPleaUpdate() {
        final JsonObject jsonObject = createObjectBuilder().add(FIELD_CASE_ID, CASE_ID.toString()).build();
        final Metadata metadata = metadataWithDefaults().build();
        return envelopeFrom(metadata, jsonObject);

    }


    private JsonEnvelope getJsonPublicHearingVerdictUpdate() {
        final JsonObject jsonObject = createObjectBuilder().add(FIELD_HEARING_ID, HEARING_ID.toString()).build();
        final Metadata metadata = metadataWithDefaults().build();
        return JsonEnvelope.envelopeFrom(metadata, jsonObject);

    }

    public JsonEnvelope getJsonHearingCasePleaAddedOrChangedEnvelope() throws IOException {
        final String hearingCasePleaAddOrUpdate = getStringFromResource("hearing.case.plea-added-or-changed.json")
                .replace("RANDOM_CASE_ID", CASE_ID.toString())
                .replace("RANDOM_HEARING_ID", HEARING_ID.toString())
                .replace("RANDOM_OFFENCE_ID", OFFENCE_ID.toString())
                .replace("RANDOM_PERSON_ID", PERSON_ID.toString())
                .replace("RANDOM_DEFENDANT_ID", DEFENDANT_ID.toString())
                .replace("RANDOM_PLEA_ID", PLEA_ID.toString())
                .replace("RANDOM_PLEA_DATE", START_DATE);

        final Metadata metadata = metadataWithDefaults().build();
        return JsonEnvelope.envelopeFrom(metadata, new StringToJsonObjectConverter().convert(hearingCasePleaAddOrUpdate));
    }

    private String getStringFromResource(final String path) throws IOException {
        return Resources.toString(getResource(path), defaultCharset());
    }


}
