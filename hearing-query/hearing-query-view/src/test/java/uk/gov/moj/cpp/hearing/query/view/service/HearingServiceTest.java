package uk.gov.moj.cpp.hearing.query.view.service;

import static com.google.common.io.Resources.getResource;
import static com.jayway.jsonpath.matchers.JsonPathMatchers.hasJsonPath;
import static java.math.BigInteger.valueOf;
import static java.nio.charset.Charset.defaultCharset;
import static java.util.Collections.emptyList;
import static java.util.Collections.singletonList;
import static java.util.UUID.randomUUID;
import static java.util.stream.Collectors.toList;
import static org.hamcrest.CoreMatchers.equalTo;
import static org.hamcrest.CoreMatchers.hasItems;
import static org.hamcrest.CoreMatchers.notNullValue;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.emptyCollectionOf;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.instanceOf;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.iterableWithSize;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static uk.gov.justice.core.courts.ApplicationStatus.FINALISED;
import static uk.gov.justice.core.courts.ApplicationStatus.UN_ALLOCATED;
import static uk.gov.justice.core.courts.CourtApplication.courtApplication;
import static uk.gov.justice.core.courts.Hearing.hearing;
import static uk.gov.justice.core.courts.JurisdictionType.CROWN;
import static uk.gov.justice.core.courts.Level.OFFENCE;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;
import static uk.gov.justice.services.messaging.JsonEnvelope.metadataBuilder;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;
import static uk.gov.justice.services.messaging.JsonObjects.getString;
import static uk.gov.justice.services.test.utils.core.random.RandomGenerator.STRING;
import static uk.gov.justice.services.test.utils.core.reflection.ReflectionUtil.setField;
import static uk.gov.moj.cpp.hearing.query.view.HearingTestUtils.END_DATE_1;
import static uk.gov.moj.cpp.hearing.query.view.HearingTestUtils.START_DATE_1;
import static uk.gov.moj.cpp.hearing.query.view.HearingTestUtils.buildCivilBulkCase;
import static uk.gov.moj.cpp.hearing.query.view.HearingTestUtils.buildDefendant1;
import static uk.gov.moj.cpp.hearing.query.view.HearingTestUtils.buildDefendant2;
import static uk.gov.moj.cpp.hearing.query.view.HearingTestUtils.buildHearing;
import static uk.gov.moj.cpp.hearing.query.view.HearingTestUtils.buildLegalCase1;
import static uk.gov.moj.cpp.hearing.query.view.HearingTestUtils.buildRandomDefendant;
import static uk.gov.moj.cpp.hearing.query.view.HearingTestUtils.buildRandomDefendantLegalOrganisation;
import static uk.gov.moj.cpp.hearing.query.view.HearingTestUtils.helper;
import static uk.gov.moj.cpp.hearing.query.view.HearingTestUtils.populateHearing;
import static uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.xhibit.CaseDetail.caseDetail;
import static uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.xhibit.Cases.cases;
import static uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.xhibit.Court.court;
import static uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.xhibit.CourtRoom.courtRoom;
import static uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.xhibit.CourtSite.courtSite;
import static uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.xhibit.CurrentCourtStatus.currentCourtStatus;
import static uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.xhibit.Defendant.defendant;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.targetTemplate;
import static uk.gov.moj.cpp.hearing.test.TestUtilities.asList;
import static uk.gov.moj.cpp.hearing.test.TestUtilities.asSet;
import static uk.gov.moj.cpp.hearing.test.matchers.BeanMatcher.isBean;
import static uk.gov.moj.cpp.hearing.test.matchers.ElementAtListMatcher.first;

import uk.gov.justice.core.courts.Address;
import uk.gov.justice.core.courts.ApplicationStatus;
import uk.gov.justice.core.courts.CrackedIneffectiveTrial;
import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.CourtApplicationCase;
import uk.gov.justice.core.courts.CourtApplicationParty;
import uk.gov.justice.core.courts.CourtApplicationType;
import uk.gov.justice.core.courts.DefendantCase;
import uk.gov.justice.core.courts.DelegatedPowers;
import uk.gov.justice.core.courts.Gender;
import uk.gov.justice.core.courts.Level;
import uk.gov.justice.core.courts.MasterDefendant;
import uk.gov.justice.core.courts.Organisation;
import uk.gov.justice.core.courts.Person;
import uk.gov.justice.core.courts.PersonDefendant;
import uk.gov.justice.core.courts.Prompt;
import uk.gov.justice.core.courts.ProsecutionCase;
import uk.gov.justice.core.courts.ResultLine;
import uk.gov.justice.hearing.courts.CourtApplicationSummaries;
import uk.gov.justice.hearing.courts.GetHearings;
import uk.gov.justice.hearing.courts.HearingCasesForDay;
import uk.gov.justice.hearing.courts.HearingSummaries;
import uk.gov.justice.services.common.converter.JsonObjectToObjectConverter;
import uk.gov.justice.services.common.converter.ObjectToJsonObjectConverter;
import uk.gov.justice.services.common.converter.StringToJsonObjectConverter;
import uk.gov.justice.services.common.converter.jackson.ObjectMapperProducer;
import uk.gov.justice.services.common.exception.ForbiddenRequestException;
import uk.gov.justice.services.common.util.UtcClock;
import uk.gov.justice.services.core.requester.Requester;
import uk.gov.justice.services.messaging.Envelope;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.justice.services.messaging.Metadata;
import uk.gov.justice.services.messaging.spi.DefaultJsonMetadata;
import uk.gov.moj.cpp.hearing.domain.DefendantDetail;
import uk.gov.moj.cpp.hearing.domain.DefendantInfoQueryResult;
import uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.nows.CrackedIneffectiveVacatedTrialType;
import uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.nows.CrackedIneffectiveVacatedTrialTypes;
import uk.gov.moj.cpp.hearing.mapping.CourtApplicationsSerializer;
import uk.gov.moj.cpp.hearing.mapping.DraftResultJPAMapper;
import uk.gov.moj.cpp.hearing.mapping.HearingDayJPAMapper;
import uk.gov.moj.cpp.hearing.mapping.HearingJPAMapper;
import uk.gov.moj.cpp.hearing.mapping.HearingTypeJPAMapper;
import uk.gov.moj.cpp.hearing.mapping.ProsecutionCaseIdentifierJPAMapper;
import uk.gov.moj.cpp.hearing.mapping.ProsecutionCaseJPAMapper;
import uk.gov.moj.cpp.hearing.mapping.ResultLineJPAMapper;
import uk.gov.moj.cpp.hearing.mapping.TargetJPAMapper;
import uk.gov.moj.cpp.hearing.persist.NowsRepository;
import uk.gov.moj.cpp.hearing.persist.entity.application.ApplicationDraftResult;
import uk.gov.moj.cpp.hearing.persist.entity.ha.CourtCentre;
import uk.gov.moj.cpp.hearing.persist.entity.ha.DraftResult;
import uk.gov.moj.cpp.hearing.persist.entity.ha.Now;
import uk.gov.moj.cpp.hearing.persist.entity.ha.Defendant;
import uk.gov.moj.cpp.hearing.persist.entity.ha.Hearing;
import uk.gov.moj.cpp.hearing.persist.entity.ha.HearingApplication;
import uk.gov.moj.cpp.hearing.persist.entity.ha.HearingApplicationKey;
import uk.gov.moj.cpp.hearing.persist.entity.ha.HearingDay;
import uk.gov.moj.cpp.hearing.persist.entity.ha.HearingEvent;
import uk.gov.moj.cpp.hearing.persist.entity.ha.HearingSnapshotKey;
import uk.gov.moj.cpp.hearing.repository.ProsecutionCaseRepository;
import uk.gov.moj.cpp.hearing.persist.entity.ha.HearingYouthCourtDefendants;
import uk.gov.moj.cpp.hearing.persist.entity.ha.Nows;
import uk.gov.moj.cpp.hearing.persist.entity.ha.NowsMaterial;
import uk.gov.moj.cpp.hearing.persist.entity.ha.Target;
import uk.gov.moj.cpp.hearing.persist.entity.heda.HearingEventDefinition;
import uk.gov.moj.cpp.hearing.persist.entity.not.Document;
import uk.gov.moj.cpp.hearing.query.view.HearingTestUtils;
import uk.gov.moj.cpp.hearing.query.view.helper.TimelineHearingSummaryHelper;
import uk.gov.moj.cpp.hearing.query.view.model.ApplicationWithStatus;
import uk.gov.moj.cpp.hearing.query.view.model.Permission;
import uk.gov.moj.cpp.hearing.query.view.response.Timeline;
import uk.gov.moj.cpp.hearing.query.view.response.TimelineHearingSummary;
import uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.ApplicationTarget;
import uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.ApplicationTargetListResponse;
import uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.DraftResultResponse;
import uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.GetShareResultsV2Response;
import uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.HearingDetailsResponse;
import uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.NowListResponse;
import uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.ProsecutionCaseResponse;
import uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.TargetListResponse;
import uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.xhibit.CaseDetail;
import uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.xhibit.Court;
import uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.xhibit.CourtRoom;
import uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.xhibit.CourtSite;
import uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.xhibit.CurrentCourtStatus;
import uk.gov.moj.cpp.hearing.query.view.service.ctl.ReferenceDataService;
import uk.gov.moj.cpp.hearing.query.view.service.userdata.UserDataService;
import uk.gov.moj.cpp.hearing.repository.*;
import uk.gov.moj.cpp.hearing.dto.HearingCaseForDayRow;

import java.io.IOException;
import java.time.LocalDate;
import java.time.Month;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import javax.json.JsonArray;
import javax.json.JsonObject;
import javax.json.JsonString;
import javax.json.JsonValue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.Lists;
import com.google.common.io.Resources;
import org.hamcrest.CoreMatchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.Spy;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class HearingServiceTest {

    private final ObjectMapper objectMapper = new ObjectMapperProducer().objectMapper();
    @Mock
    ProsecutionCaseJPAMapper prosecutionCaseJPAMapper;
    @Mock
    private ProsecutionCaseRepository prosecutionCaseRepository;
    @Mock
    private List<UUID> prosecutionCasesIdsWithAccess;
    @Mock
    private FilterHearingsBasedOnPermissions filterHearingsBasedOnPermissions;
    @Mock
    private uk.gov.justice.core.courts.HearingEvent hearingEvent;
    @Mock
    private HearingRepository hearingRepository;
    @Mock
    private ReferenceDataService referenceDataService;
    @Mock
    private HearingYouthCourtDefendantsRepository hearingYouthCourtDefendantsRepository;
    @Mock
    private HearingEventRepository hearingEventRepository;
    @Mock
    private HearingEventDefinitionRepository hearingEventDefinitionRepository;
    @Mock
    private ProsecutionCaseIdentifierJPAMapper prosecutionCaseIdentifierJPAMapper;
    @Mock
    private HearingTypeJPAMapper hearingTypeJPAMapper;
    @Mock
    private HearingDayJPAMapper hearingDayJPAMapper;
    @Mock
    private TargetJPAMapper targetJPAMapper;
    @Mock
    private ResultLineJPAMapper resultLineJPAMapper;
    @Mock
    private NowsRepository nowsRepository;
    @Mock
    private NowsMaterialRepository nowsMaterialRepository;
    @Mock
    private DocumentRepository documentRepository;
    @Mock
    private HearingJPAMapper hearingJPAMapper;
    @Mock
    private DraftResultJPAMapper draftResultJPAMapper;
    @Mock
    private GetHearingsTransformer getHearingsTransformer;
    @Spy
    private GetHearingCaseTransformer getHearingCaseTransformer;
    @Mock
    private HearingListXhibitResponseTransformer hearingListXhibitResponseTransformer;
    @InjectMocks
    private HearingService hearingService;
    @Spy
    private ObjectToJsonObjectConverter objectToJsonObjectConverter;
    @Mock
    private JsonObjectToObjectConverter jsonObjectToObjectConverter;
    @Spy
    private StringToJsonObjectConverter stringToJsonObjectConverter;
    @Mock
    private TimelineHearingSummaryHelper timelineHearingSummaryHelperMock;
    private DateTimeFormatter dateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    @Mock
    private CourtApplicationsSerializer courtApplicationsSerializer;
    @Mock
    private Requester requester;
    @Mock
    private UserDataService userDataService;
    @Mock
    private HearingApplicationRepository hearingApplicationRepository;

    @Mock
    private ProgressionService progressionService;

    @Mock
    private NowRepository nowRepository;

    @Mock
    private DraftResultRepository draftResultRepository;

    protected static String getStringFromResource(final String path) throws IOException {
        return Resources.toString(getResource(path), defaultCharset());
    }

    @BeforeEach
    void setup() {
        setField(this.objectToJsonObjectConverter, "mapper", new ObjectMapperProducer().objectMapper());
        setField(this.jsonObjectToObjectConverter, "objectMapper", new ObjectMapperProducer().objectMapper());
    }

    @Test
    void shouldNotFindHearingListWhenStartDateAndEndDateAreBeforeSittingDate() {
        final LocalDate sittingDate = START_DATE_1.toLocalDate(); //2018-02-22T10:30:00
        final Hearing hearing = HearingTestUtils.buildHearing();
        final List<Hearing> hearings = asList(hearing);
        when(hearingRepository.findByFilters(sittingDate, hearing.getCourtCentre().getId(), hearing.getCourtCentre().getRoomId())).thenReturn(hearings);

        final String startTime = "09:15";
        final String endTime = "10:29";

//        when(filterHearingsBasedOnPermissions.filterCaseHearings(hearings, prosecutionCasesIdsWithAccess)).thenReturn(hearings);
        final Metadata metadata = DefaultJsonMetadata.metadataBuilder().withId(randomUUID()).withName("hearing.get.hearings").build();

        final GetHearings response = hearingService.getHearings(sittingDate, startTime, endTime, hearing.getCourtCentre().getId(), hearing.getCourtCentre().getRoomId(), prosecutionCasesIdsWithAccess, false, metadata);
        assertThat(response.getHearingSummaries(), is(emptyCollectionOf(HearingSummaries.class)));
    }

    @Test
    void shouldNotFindHearingListWhenStartDateAndEndDateAreAfterSittingDate() {
        final LocalDate sittingDate = START_DATE_1.toLocalDate(); //2018-02-22T10:30:00
        final Hearing hearing = HearingTestUtils.buildHearing();
        final List<Hearing> hearings = asList(hearing);
        when(hearingRepository.findByFilters(sittingDate, hearing.getCourtCentre().getId(), hearing.getCourtCentre().getRoomId())).thenReturn(hearings);

        final String startTime = "10:31";
        final String endTime = "11:30";

//        when(filterHearingsBasedOnPermissions.filterCaseHearings(hearings, prosecutionCasesIdsWithAccess)).thenReturn(hearings);
        final Metadata metadata = DefaultJsonMetadata.metadataBuilder().withId(randomUUID()).withName("hearing.get.hearings").build();

        final GetHearings response = hearingService.getHearings(sittingDate, startTime, endTime, hearing.getCourtCentre().getId(), hearing.getCourtCentre().getRoomId(), prosecutionCasesIdsWithAccess, false, metadata);
        assertThat(response.getHearingSummaries(), is(emptyCollectionOf(HearingSummaries.class)));
    }

    @Test
    void shouldNotFindHearingListWhenHearingIsEnded() {
        /*
         start time is :10:30
         hearing duration is 2 min
         so if query at 10:31 it should return hearing
         */
        final uk.gov.justice.core.courts.ProsecutionCaseIdentifier prosecutionCaseIdentifier = uk.gov.justice.core.courts.ProsecutionCaseIdentifier.prosecutionCaseIdentifier()
                .withCaseURN("8C720B32E45B")
                .withProsecutionAuthorityCode("AUTH CODE")
                .withProsecutionAuthorityId(UUID.fromString("1dbab0cf-3822-46ff-b3ea-ddcf99e71ab9"))
                .withProsecutionAuthorityReference("AUTH REF")
                .build();

        final uk.gov.justice.core.courts.HearingType hearingType = uk.gov.justice.core.courts.HearingType.hearingType()
                .withId(UUID.fromString("019556b2-a25e-4ea7-b3f1-8c89d14b02e0"))
                .withDescription("TRIAL")
                .build();

        final uk.gov.justice.core.courts.HearingDay hearingDay = uk.gov.justice.core.courts.HearingDay.hearingDay()
                .withSittingDay(START_DATE_1) //2018-02-22T10:30:00
                .withListedDurationMinutes(2)
                .withListingSequence(5)
                .build();

        final LocalDate startDateStartOfDay = START_DATE_1.toLocalDate();
        final HearingTestUtils.HearingHelper hearingHelper = helper(HearingTestUtils.buildHearing());
        final Hearing hearingEntity = hearingHelper.it();
        final uk.gov.justice.core.courts.Hearing hearingPojo = hearing().withProsecutionCases(singletonList(ProsecutionCase.prosecutionCase().build())).build();
        final UUID hearingSummaryId = randomUUID();
        final HearingSummaries.Builder hearingSummariesBuilder = HearingSummaries.hearingSummaries().withId(hearingSummaryId);
        final UUID hearingEventId = randomUUID();
        final HearingEvent hearingEvent = HearingEvent.hearingEvent()
                .setId(hearingEventId)
                .setHearingId(hearingEntity.getId())
                .setRecordedLabel("Hearing ended");


        final List<Hearing> hearings = asList(hearingEntity);
        when(hearingRepository.findHearings(startDateStartOfDay, hearingEntity.getCourtCentre().getId())).thenReturn(hearings);
        when(hearingEventRepository.findHearingEvents(hearingEntity.getId(), "Hearing ended")).thenReturn(asList(hearingEvent));
//        when(hearingJPAMapper.fromJPA(hearingEntity)).thenReturn(hearingPojo);
//        when(getHearingsTransformer.summary(hearingPojo)).thenReturn(hearingSummariesBuilder);
//        when(filterHearingsBasedOnPermissions.filterCaseHearings(hearings, prosecutionCasesIdsWithAccess)).thenReturn(hearings);

        final Metadata metadata = DefaultJsonMetadata.metadataBuilder().withId(randomUUID()).withName("hearing.get.hearings").build();

        final GetHearings response = hearingService.getHearings(START_DATE_1.toLocalDate(),
                "10:30", "14:30", hearingEntity.getCourtCentre().getId(), null, prosecutionCasesIdsWithAccess, false, metadata);

        assertThat(response.getHearingSummaries(), is(emptyCollectionOf(HearingSummaries.class)));
    }

    @Test
    void shouldFindHearingListWhenStartDateIsBeforeAndEndDateIsAfterSittingDate() {

        final uk.gov.justice.core.courts.ProsecutionCaseIdentifier prosecutionCaseIdentifier = uk.gov.justice.core.courts.ProsecutionCaseIdentifier.prosecutionCaseIdentifier()
                .withCaseURN("8C720B32E45B")
                .withProsecutionAuthorityCode("AUTH CODE")
                .withProsecutionAuthorityId(UUID.fromString("1dbab0cf-3822-46ff-b3ea-ddcf99e71ab9"))
                .withProsecutionAuthorityReference("AUTH REF")
                .build();

        final uk.gov.justice.core.courts.HearingType hearingType = uk.gov.justice.core.courts.HearingType.hearingType()
                .withId(UUID.fromString("019556b2-a25e-4ea7-b3f1-8c89d14b02e0"))
                .withDescription("TRIAL")
                .build();

        final uk.gov.justice.core.courts.HearingDay hearingDay = uk.gov.justice.core.courts.HearingDay.hearingDay()
                .withSittingDay(START_DATE_1)
                .withListedDurationMinutes(2)
                .withListingSequence(5)
                .build();

        final LocalDate startDateStartOfDay = START_DATE_1.toLocalDate();
        final HearingTestUtils.HearingHelper hearingHelper = helper(HearingTestUtils.buildHearing());
        final Hearing hearingEntity = hearingHelper.it();
        final uk.gov.justice.core.courts.Hearing hearingPojo = hearing().withProsecutionCases(singletonList(ProsecutionCase.prosecutionCase().build())).build();
        final UUID hearingSummaryId = randomUUID();
        final HearingSummaries.Builder hearingSummariesBuilder = HearingSummaries.hearingSummaries().withId(hearingSummaryId);

        final List<Hearing> hearings = asList(hearingEntity);
        when(hearingRepository.findByFilters(startDateStartOfDay, hearingEntity.getCourtCentre().getId(), hearingEntity.getCourtCentre().getRoomId())).thenReturn(hearings);
        when(hearingJPAMapper.fromJPA(hearingEntity)).thenReturn(hearingPojo);
        when(getHearingsTransformer.summary(hearingPojo)).thenReturn(hearingSummariesBuilder);

//        when(filterHearingsBasedOnPermissions.filterCaseHearings(hearings, prosecutionCasesIdsWithAccess)).thenReturn(hearings);
        final Metadata metadata = DefaultJsonMetadata.metadataBuilder().withId(randomUUID()).withName("hearing.get.hearings").build();

        final GetHearings response = hearingService.getHearings(START_DATE_1.toLocalDate(),
                "10:15", "14:30", hearingEntity.getCourtCentre().getId(), hearingEntity.getCourtCentre().getRoomId(), prosecutionCasesIdsWithAccess, false, metadata);

        assertThat(response.getHearingSummaries().get(0).getId(), is(hearingSummaryId));
    }

    @Test
    void shouldFilterOutHearingsWhenApplicationTypeIsNotPermittedForTheUser() {

        final String applicationTypeCode = "PL84501";

        final LocalDate startDateStartOfDay = START_DATE_1.toLocalDate();
        final HearingTestUtils.HearingHelper hearingHelper = helper(HearingTestUtils.buildHearing());
        final Hearing hearingEntity = hearingHelper.it();
        final uk.gov.justice.core.courts.Hearing hearingPojo = uk.gov.justice.core.courts.Hearing.hearing().withCourtApplications(singletonList(courtApplication().withType(CourtApplicationType.courtApplicationType().withCode(applicationTypeCode).build()).build())).build();
        final UUID hearingSummaryId = randomUUID();
        final HearingSummaries.Builder hearingSummariesBuilder = HearingSummaries.hearingSummaries().withId(hearingSummaryId);
        hearingEntity.setCourtApplicationsJson(createObjectBuilder().add("type", createObjectBuilder().add("code", applicationTypeCode).build()).build().toString());
        final List<Hearing> hearings = asList(hearingEntity);
        when(hearingRepository.findByFilters(startDateStartOfDay, hearingEntity.getCourtCentre().getId(), hearingEntity.getCourtCentre().getRoomId())).thenReturn(hearings);
        when(hearingJPAMapper.fromJPA(hearingEntity)).thenReturn(hearingPojo);

        final List<Permission> permissions = asList(new Permission(null, applicationTypeCode, null, false));
        when(userDataService.getUserPermissionForApplicationTypes(any())).thenReturn(permissions);

        final Metadata metadata = DefaultJsonMetadata.metadataBuilder().withId(randomUUID()).withName("hearing.get.hearings").build();

        final GetHearings response = hearingService.getHearings(START_DATE_1.toLocalDate(),
                "10:15", "14:30", hearingEntity.getCourtCentre().getId(), hearingEntity.getCourtCentre().getRoomId(), prosecutionCasesIdsWithAccess, false, metadata);

        assertThat(response.getHearingSummaries().size(), is(0));
    }

    @Test
    void shouldNotFilterOutHearingWhenApplicationTypeIsPermittedForTheUser() {

        final String applicationTypeCode = "PL84501";

        final LocalDate startDateStartOfDay = START_DATE_1.toLocalDate();
        final HearingTestUtils.HearingHelper hearingHelper = helper(HearingTestUtils.buildHearing());
        final Hearing hearingEntity = hearingHelper.it();
        final uk.gov.justice.core.courts.Hearing hearingPojo = uk.gov.justice.core.courts.Hearing.hearing().withCourtApplications(singletonList(courtApplication().withType(CourtApplicationType.courtApplicationType().withCode(applicationTypeCode).build()).build())).build();
        final UUID hearingSummaryId = randomUUID();
        final HearingSummaries.Builder hearingSummariesBuilder = HearingSummaries.hearingSummaries().withId(hearingSummaryId);
        hearingEntity.setCourtApplicationsJson(createObjectBuilder().add("type", createObjectBuilder().add("code", applicationTypeCode).build()).build().toString());
        final List<Hearing> hearings = asList(hearingEntity);
        when(hearingRepository.findByFilters(startDateStartOfDay, hearingEntity.getCourtCentre().getId(), hearingEntity.getCourtCentre().getRoomId())).thenReturn(hearings);
        when(hearingJPAMapper.fromJPA(hearingEntity)).thenReturn(hearingPojo);
        when(getHearingsTransformer.summary(hearingPojo)).thenReturn(hearingSummariesBuilder);

        final List<Permission> permissions = asList(new Permission(null, applicationTypeCode, null, true));
        when(userDataService.getUserPermissionForApplicationTypes(any())).thenReturn(permissions);

        final Metadata metadata = DefaultJsonMetadata.metadataBuilder().withId(randomUUID()).withName("hearing.get.hearings").build();

        final GetHearings response = hearingService.getHearings(START_DATE_1.toLocalDate(),
                "10:15", "14:30", hearingEntity.getCourtCentre().getId(), hearingEntity.getCourtCentre().getRoomId(), prosecutionCasesIdsWithAccess, false, metadata);

        assertThat(response.getHearingSummaries().size(), is(1));
        assertThat(response.getHearingSummaries().get(0).getId(), is(hearingSummaryId));
    }

    @Test
    void shouldNotFilterOutHearingWhenApplicationTypeIsNotDefinedInPermissionList() {

        final String applicationTypeCode = "PL84501";

        final LocalDate startDateStartOfDay = START_DATE_1.toLocalDate();
        final HearingTestUtils.HearingHelper hearingHelper = helper(HearingTestUtils.buildHearing());
        final Hearing hearingEntity = hearingHelper.it();
        final uk.gov.justice.core.courts.Hearing hearingPojo = uk.gov.justice.core.courts.Hearing.hearing().withCourtApplications(singletonList(courtApplication().withType(CourtApplicationType.courtApplicationType().withCode(applicationTypeCode).build()).build())).build();
        final UUID hearingSummaryId = randomUUID();
        final HearingSummaries.Builder hearingSummariesBuilder = HearingSummaries.hearingSummaries().withId(hearingSummaryId);
        hearingEntity.setCourtApplicationsJson(createObjectBuilder().add("type", createObjectBuilder().add("code", applicationTypeCode).build()).build().toString());
        final List<Hearing> hearings = asList(hearingEntity);
        when(hearingRepository.findByFilters(startDateStartOfDay, hearingEntity.getCourtCentre().getId(), hearingEntity.getCourtCentre().getRoomId())).thenReturn(hearings);
        when(hearingJPAMapper.fromJPA(hearingEntity)).thenReturn(hearingPojo);
        when(getHearingsTransformer.summary(hearingPojo)).thenReturn(hearingSummariesBuilder);

        final List<Permission> permissions = asList(new Permission(null, "someOtherApplicationTypeCode", null, false));
        when(userDataService.getUserPermissionForApplicationTypes(any())).thenReturn(permissions);

        final Metadata metadata = DefaultJsonMetadata.metadataBuilder().withId(randomUUID()).withName("hearing.get.hearings").build();

        final GetHearings response = hearingService.getHearings(START_DATE_1.toLocalDate(),
                "10:15", "14:30", hearingEntity.getCourtCentre().getId(), hearingEntity.getCourtCentre().getRoomId(), prosecutionCasesIdsWithAccess, false, metadata);

        assertThat(response.getHearingSummaries().size(), is(1));
        assertThat(response.getHearingSummaries().get(0).getId(), is(hearingSummaryId));
    }

    @Test
    void shouldFindHearingListAndSortBySittingDate() {

        final uk.gov.justice.core.courts.HearingDay hearingDay = uk.gov.justice.core.courts.HearingDay.hearingDay()
                .withSittingDay(START_DATE_1)
                .withListedDurationMinutes(2)
                .withListingSequence(5)
                .build();

        final uk.gov.justice.core.courts.HearingDay hearingDay2 = uk.gov.justice.core.courts.HearingDay.hearingDay()
                .withSittingDay(START_DATE_1.plusHours(1))
                .withListedDurationMinutes(2)
                .withListingSequence(5)
                .build();

        final LocalDate startDateStartOfDay = START_DATE_1.toLocalDate();
        final HearingTestUtils.HearingHelper hearingHelper = helper(HearingTestUtils.buildHearing());

        final Hearing hearingEntity = hearingHelper.it();
        final Hearing hearingEntity2 = hearingHelper.it();
        final UUID hearingSummaryId = hearingEntity.getId();
        final UUID hearingSummaryId2 = hearingEntity2.getId();

        final uk.gov.justice.core.courts.Hearing hearingPojo = hearing().withId(hearingSummaryId).withProsecutionCases(singletonList(ProsecutionCase.prosecutionCase().build())).build();
        final uk.gov.justice.core.courts.Hearing hearingPojo2 = hearing().withId(hearingSummaryId2).withProsecutionCases(singletonList(ProsecutionCase.prosecutionCase().build())).build();

        final HearingSummaries.Builder hearingSummariesBuilder = HearingSummaries.hearingSummaries().withId(hearingSummaryId).withHearingDays(Arrays.asList(hearingDay));
        final HearingSummaries.Builder hearingSummariesBuilder2 = HearingSummaries.hearingSummaries().withId(hearingSummaryId2).withHearingDays(Arrays.asList(hearingDay2));
        final List<Hearing> hearings = asList(hearingEntity2, hearingEntity);

        when(hearingRepository.findByFilters(startDateStartOfDay, hearingEntity.getCourtCentre().getId(), hearingEntity.getCourtCentre().getRoomId())).thenReturn(hearings);
//        when(hearingJPAMapper.fromJPA(eq(hearingEntity))).thenReturn(hearingPojo);
        when(hearingJPAMapper.fromJPA(eq(hearingEntity2))).thenReturn(hearingPojo2);
//        when(getHearingsTransformer.summary(eq(hearingPojo))).thenReturn(hearingSummariesBuilder);
        when(getHearingsTransformer.summary(eq(hearingPojo2))).thenReturn(hearingSummariesBuilder2);
//        when(filterHearingsBasedOnPermissions.filterCaseHearings(hearings, prosecutionCasesIdsWithAccess)).thenReturn(hearings);
        final Metadata metadata = DefaultJsonMetadata.metadataBuilder().withId(randomUUID()).withName("hearing.get.hearings").build();

        final GetHearings response = hearingService.getHearings(START_DATE_1.toLocalDate(),
                "10:15", "14:30", hearingEntity.getCourtCentre().getId(), hearingEntity.getCourtCentre().getRoomId(), prosecutionCasesIdsWithAccess, false, metadata);

        final List<HearingSummaries> hearingSummaries = response.getHearingSummaries();
        assertThat(hearingSummaries.get(0).getId(), is(hearingSummaryId));
        assertThat(hearingSummaries.get(1).getId(), is(hearingSummaryId2));

    }

    @Test
    void shouldFindHearingListWithSingleCourtRoom() {

        final LocalDate startDateStartOfDay = START_DATE_1.toLocalDate();
        final HearingTestUtils.HearingHelper hearingHelper = helper(HearingTestUtils.buildHearing());
        final Hearing hearingEntity = hearingHelper.it();

        when(hearingRepository.findByFilters(startDateStartOfDay, hearingEntity.getCourtCentre().getId(), Arrays.asList(hearingEntity.getCourtCentre().getRoomId()))).thenReturn(asList(hearingEntity));

        final DefendantInfoQueryResult response = hearingService.getHearingsByCourtRoomList(START_DATE_1.toLocalDate(), hearingEntity.getCourtCentre().getId(), Arrays.asList(hearingEntity.getCourtCentre().getRoomId()));

        assertThat(response, isBean(DefendantInfoQueryResult.class)
                .with(DefendantInfoQueryResult::getCourtRooms, allOf(
                        iterableWithSize(1),
                        hasItems(
                                isBean(uk.gov.moj.cpp.hearing.domain.CourtRoom.class)
                                        .withValue(uk.gov.moj.cpp.hearing.domain.CourtRoom::getCourtRoomName, hearingEntity.getCourtCentre().getRoomName())
                                        .with(uk.gov.moj.cpp.hearing.domain.CourtRoom::getDefendantDetails, hasItems(
                                                isBean(DefendantDetail.class)
                                                        .withValue(DefendantDetail::getDefendantId, hearingHelper.getFirstDefendant().getId().getId())
                                                        .withValue(DefendantDetail::getFirstName, hearingHelper.getFirstDefendant().getPersonDefendant().getPersonDetails().getFirstName())
                                        ))
                        )
                ))
        );

    }

    @Test
    void shouldFindHearingListWithCourtRoomList() {

        final LocalDate hearingDate = START_DATE_1.toLocalDate();
        Defendant organizationDefendant = buildRandomDefendantLegalOrganisation();
        Defendant personDefendant = buildRandomDefendant(randomUUID());
        final HearingTestUtils.HearingHelper hearingHelper = helper(HearingTestUtils.buildHearingWithRandomDefendants(personDefendant, organizationDefendant));
        final Hearing hearingEntity = hearingHelper.it();

        final HearingTestUtils.HearingHelper hearingHelper2 = helper(HearingTestUtils.buildHearingWithRandomDefendants());
        final Hearing hearingEntity2 = hearingHelper2.it();

        when(hearingRepository.findByFilters(hearingDate, hearingEntity.getCourtCentre().getId(), Arrays.asList(hearingEntity.getCourtCentre().getRoomId())))
                .thenReturn(asList(hearingEntity, hearingEntity2));

        final DefendantInfoQueryResult response = hearingService.getHearingsByCourtRoomList(START_DATE_1.toLocalDate(), hearingEntity.getCourtCentre().getId(), Arrays.asList(hearingEntity.getCourtCentre().getRoomId()));

        assertTrue(response.getCourtRooms().size() > 0);


        assertThat(response, isBean(DefendantInfoQueryResult.class)
                .with(DefendantInfoQueryResult::getCourtRooms, allOf(
                        iterableWithSize(2),
                        hasItems(
                                isBean(uk.gov.moj.cpp.hearing.domain.CourtRoom.class)
                                        .withValue(uk.gov.moj.cpp.hearing.domain.CourtRoom::getCourtRoomName, hearingEntity.getCourtCentre().getRoomName())
                                        .with(uk.gov.moj.cpp.hearing.domain.CourtRoom::getDefendantDetails, hasItems(
                                                isBean(DefendantDetail.class)
                                                        .withValue(DefendantDetail::getDefendantId, personDefendant.getId().getId())
                                                        .withValue(DefendantDetail::getFirstName, personDefendant.getPersonDefendant().getPersonDetails().getFirstName()),
                                                isBean(DefendantDetail.class)
                                                        .withValue(DefendantDetail::getDefendantId, organizationDefendant.getId().getId())
                                                        .withValue(DefendantDetail::getLegalEntityOrganizationName, organizationDefendant.getLegalEntityOrganisation().getName())
                                        )),
                                isBean(uk.gov.moj.cpp.hearing.domain.CourtRoom.class)
                                        .withValue(uk.gov.moj.cpp.hearing.domain.CourtRoom::getCourtRoomName, hearingEntity2.getCourtCentre().getRoomName())
                                        .with(uk.gov.moj.cpp.hearing.domain.CourtRoom::getDefendantDetails, hasSize(2))
                        )
                ))
        );

    }

    @Test
    void shouldFindHearingDetailsById() throws Exception {

        final Hearing entity = mock(Hearing.class);

        final uk.gov.justice.core.courts.Hearing pojo = mock(uk.gov.justice.core.courts.Hearing.class);

        final UUID hearingId = randomUUID();

        when(hearingRepository.findBy(hearingId)).thenReturn(entity);

        when(hearingJPAMapper.fromJPA(entity)).thenReturn(pojo);
        when(pojo.getCourtApplications()).thenReturn(null);

//        when(filterHearingsBasedOnPermissions.filterCaseHearings(Arrays.asList(entity), prosecutionCasesIdsWithAccess)).thenReturn(Arrays.asList(entity));

        final UUID trialTypeId = randomUUID();
        final HearingDetailsResponse response = hearingService.getHearingDetailsResponseById(null, hearingId, buildCrackedIneffectiveVacatedTrialTypes(trialTypeId), prosecutionCasesIdsWithAccess, false);

        assertThat(response, isBean(HearingDetailsResponse.class)
                .with(HearingDetailsResponse::getHearing, is(pojo))
        );
    }

    @Test
    void shouldFindUserGroupsByMaterialId() throws Exception {
        final UUID hearingId = randomUUID();
        final UUID id = randomUUID();
        final UUID defendantId = randomUUID();

        final UUID nowsTypeId = randomUUID();
        final UUID nowMaterialId = randomUUID();
        final String language = "wales";

        final Nows nows = new Nows();
        nows.setId(id);
        nows.setDefendantId(defendantId);
        nows.setHearingId(hearingId);
        nows.setNowsTypeId(nowsTypeId);

        final NowsMaterial nowsMaterial = new NowsMaterial();
        nowsMaterial.setId(nowMaterialId);
        nowsMaterial.setNows(nows);
        nowsMaterial.setStatus("generated");
        nowsMaterial.setUserGroups(asSet("Lx", "GA"));
        nowsMaterial.setLanguage(language);
        nows.getMaterial().add(nowsMaterial);


        when(nowsMaterialRepository.findBy(nowMaterialId)).thenReturn(nowsMaterial);

        final JsonObject response = hearingService.getNowsRepository(nowMaterialId.toString());
        assertThat(response.getJsonArray("allowedUserGroups").getValuesAs(JsonString.class).stream().map(JsonString::getString).collect(toList()), containsInAnyOrder(nowsMaterial.getUserGroups().toArray()));
    }

    @Test
    void shouldNotFindUserGroupsByMaterialId() throws Exception {
        final UUID nowMaterialId = randomUUID();
        when(nowsMaterialRepository.findBy(nowMaterialId)).thenReturn(null);
        final JsonObject response = hearingService.getNowsRepository(nowMaterialId.toString());
        assertThat(response.getJsonArray("allowedUserGroups").size(), is(0));
    }

    @Test
    void shouldFindSubscriptionByNowTypeId() {

        final String referenceDate = "15012018";

        final Document document = buildDocument();

        final String nowTypeId = document.getSubscriptions().get(0).getNowTypeIds().get(0).toString();

        when(documentRepository.findAllByOrderByStartDateAsc()).thenReturn(asList(document));

        final JsonObject response = hearingService.getSubscriptions(referenceDate, nowTypeId);

        assertThat(response.getJsonArray("subscriptions").size(), is(1));
    }

    @Test
    void shouldReturnEmptyWhenReferenceDateIsInvalid() {

        final String referenceDate = "15132018";

        final Document document = buildDocument();

        final String nowTypeId = document.getSubscriptions().get(0).getNowTypeIds().get(0).toString();

//        when(documentRepository.findAllByOrderByStartDateAsc()).thenReturn(asList(document));

        final JsonObject response = hearingService.getSubscriptions(referenceDate, nowTypeId);

        assertThat(response.toString(), is("{}"));
    }

    @Test
    void shouldReturnEmptyResponseWhenNowTypeIdNotFound() {

        final String referenceDate = "15012018";

        final Document document = buildDocument();

        final String nowTypeId = randomUUID().toString();

        when(documentRepository.findAllByOrderByStartDateAsc()).thenReturn(asList(document));

        final JsonObject response = hearingService.getSubscriptions(referenceDate, nowTypeId);

        assertThat(response.toString(), is("{\"subscriptions\":[]}"));
    }

    @Test
    void shouldReturnEmptyResponseWhenTargetNotAdded() {

        final Hearing hearing = new Hearing();

        hearing.setId(randomUUID());
        hearing.setProsecutionCases(createProsecutionCases());

//        when(hearingRepository.findBy(any())).thenReturn(hearing);

        when(targetJPAMapper.fromJPA(anySet(), anySet())).thenReturn(new ArrayList());

        final TargetListResponse targetListResponse = hearingService.getTargets(hearing.getId());

        assertThat(targetListResponse.getTargets().isEmpty(), is(true));
    }

    //@Ignore("Temporary Disable Notepad Parser")
    @Test
    void shouldReturnShareResultsByIdAndDate() {
        UUID hearingId = randomUUID();
        LocalDate hearingDate = LocalDate.now();
        UUID defendantId = randomUUID();
        UUID offenceId = randomUUID();
        UUID resultLineId = randomUUID();
        UUID resultDefinitionId = randomUUID();
        LocalDate sharedDate = LocalDate.now().minusDays(5);
        LocalDate orderedDate = LocalDate.now().minusDays(3);
        List<Prompt> prompts = asList(Prompt.prompt().build());
        Level level = OFFENCE;
        String shortCode = "NCOSTS";

        setUpTargets(hearingId, offenceId, defendantId, resultLineId, level, orderedDate, prompts, resultDefinitionId, sharedDate, hearingDate, shortCode);

        GetShareResultsV2Response response = hearingService.getShareResultsByDate(hearingId, hearingDate.toString());

        // TODO - problem with test appears to be that inside setupTargets we are mocking jpa targets
        // But code is invoking jpa2 (target2) @ uk.gov.moj.cpp.hearing.query.view.service.HearingService.transform
        // targets are 1, but the results lines comes at 0
        assertThat(response, isBean(GetShareResultsV2Response.class)
                .with(GetShareResultsV2Response::getResultLines, first(isBean(uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.ResultLine.class)
                        .with(uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.ResultLine::getDefendantId, is(defendantId))
                        .with(uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.ResultLine::getResultLineId, is(resultLineId))
                        .with(uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.ResultLine::getOffenceId, is(offenceId))
                        .with(uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.ResultLine::getResultDefinitionId, is(resultDefinitionId))
                        .with(uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.ResultLine::getSharedDate, is(sharedDate))
                        .with(uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.ResultLine::getOrderedDate, is(orderedDate))
                        .with(uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.ResultLine::getPrompts, is(prompts))
                        .with(uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.ResultLine::getShortCode, is(shortCode))
                        .with(uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.ResultLine::getLevel, is(level)))));
    }

    @Test
    void shouldReturnResponseWhenTargetIsAdded() {

        final Hearing hearing = new Hearing();
        hearing.setProsecutionCases(createProsecutionCases());
        hearing.setId(randomUUID());

        final Target target = new Target();
        target.setId(new HearingSnapshotKey(randomUUID(), hearing.getId()));
        hearing.setTargets(asSet(target));

        final List<uk.gov.justice.core.courts.Target> targets = asList(
                targetTemplate(),
                targetTemplate());

        when(hearingRepository.findTargetsByHearingId(hearing.getId()))
                .thenReturn(Lists.newArrayList(hearing.getTargets()));
        when(hearingRepository.findProsecutionCasesByHearingId(hearing.getId()))
                .thenReturn(Lists.newArrayList(hearing.getProsecutionCases()));
        when(targetJPAMapper.fromJPA(anySet(), anySet())).thenReturn(targets);


        final TargetListResponse targetListResponse = hearingService.getTargets(hearing.getId());

        final uk.gov.justice.core.courts.Target targetIn = targets.get(0);

        final ResultLine resultLine = targetIn.getResultLines().get(0);

        final Prompt prompt = resultLine.getPrompts().get(0);

        verify(hearingRepository)
                .findTargetsByHearingId(hearing.getId());
        verify(hearingRepository)
                .findProsecutionCasesByHearingId(hearing.getId());

        assertThat(targetListResponse, isBean(TargetListResponse.class)
                .with(t -> t.getTargets().isEmpty(), is(false))
                .with(TargetListResponse::getTargets, first(isBean(uk.gov.justice.core.courts.Target.class)
                        .with(uk.gov.justice.core.courts.Target::getTargetId, is(targetIn.getTargetId()))
                        .with(uk.gov.justice.core.courts.Target::getDefendantId, is(targetIn.getDefendantId()))
                        .with(uk.gov.justice.core.courts.Target::getMasterDefendantId, is(targetIn.getMasterDefendantId()))
                        .with(uk.gov.justice.core.courts.Target::getDraftResult, is(targetIn.getDraftResult()))
                        .with(uk.gov.justice.core.courts.Target::getHearingId, is(targetIn.getHearingId()))
                        .with(uk.gov.justice.core.courts.Target::getOffenceId, is(targetIn.getOffenceId()))
                        .with(t -> t.getResultLines().size(), is(targetIn.getResultLines().size()))
                        .with(uk.gov.justice.core.courts.Target::getResultLines, first(isBean(ResultLine.class)
                                .with(ResultLine::getIsModified, is(resultLine.getIsModified()))
                                .with(ResultLine::getIsComplete, is(resultLine.getIsComplete()))
                                .with(ResultLine::getLevel, is(resultLine.getLevel()))
                                .with(ResultLine::getResultLineId, is(resultLine.getResultLineId()))
                                .with(ResultLine::getResultLabel, is(resultLine.getResultLabel()))
                                .with(ResultLine::getSharedDate, is(resultLine.getSharedDate()))
                                .with(ResultLine::getOrderedDate, is(resultLine.getOrderedDate()))
                                .with(ResultLine::getDelegatedPowers, isBean(DelegatedPowers.class)
                                        .with(DelegatedPowers::getUserId, is(resultLine.getDelegatedPowers().getUserId()))
                                        .with(DelegatedPowers::getFirstName, is(resultLine.getDelegatedPowers().getFirstName()))
                                        .with(DelegatedPowers::getLastName, is(resultLine.getDelegatedPowers().getLastName())))
                                .with(r -> r.getPrompts().size(), is(resultLine.getPrompts().size()))
                                .with(ResultLine::getPrompts, first(isBean(Prompt.class)
                                        .with(Prompt::getId, is(prompt.getId()))
                                        .with(Prompt::getLabel, is(prompt.getLabel()))
                                        .with(Prompt::getFixedListCode, is(prompt.getFixedListCode()))
                                        .with(Prompt::getValue, is(prompt.getValue()))
                                        .with(Prompt::getWelshValue, is(prompt.getWelshValue()))
                                )))))));

    }

    @Test
    void shouldReturnResponseWhenTargetIsAddedWithHearingDay() {

        final Hearing hearing = new Hearing();
        hearing.setProsecutionCases(createProsecutionCases());
        hearing.setId(randomUUID());
        final Target target = new Target();
        target.setId(new HearingSnapshotKey(randomUUID(), hearing.getId()));
        hearing.setTargets(asSet(target));
        final String HEARING_DAY = "2021-03-01";

        final List<uk.gov.justice.core.courts.Target> targets = asList(
                targetTemplate(),
                targetTemplate());

        when(hearingRepository.findTargetsByFilters(hearing.getId(), HEARING_DAY))
                .thenReturn(Lists.newArrayList(hearing.getTargets()));
        when(hearingRepository.findProsecutionCasesByHearingId(hearing.getId()))
                .thenReturn(Lists.newArrayList(hearing.getProsecutionCases()));
        when(targetJPAMapper.fromJPA(anySet(), anySet())).thenReturn(targets);


        final TargetListResponse targetListResponse = hearingService.getTargetsByDate(hearing.getId(), HEARING_DAY);

        final uk.gov.justice.core.courts.Target targetIn = targets.get(0);

        final ResultLine resultLine = targetIn.getResultLines().get(0);

        final Prompt prompt = resultLine.getPrompts().get(0);

        verify(hearingRepository)
                .findTargetsByFilters(hearing.getId(), HEARING_DAY);
        verify(hearingRepository)
                .findProsecutionCasesByHearingId(hearing.getId());

        assertThat(targetListResponse, isBean(TargetListResponse.class)
                .with(t -> t.getTargets().isEmpty(), is(false))
                .with(TargetListResponse::getTargets, first(isBean(uk.gov.justice.core.courts.Target.class)
                        .with(uk.gov.justice.core.courts.Target::getTargetId, is(targetIn.getTargetId()))
                        .with(uk.gov.justice.core.courts.Target::getDefendantId, is(targetIn.getDefendantId()))
                        .with(uk.gov.justice.core.courts.Target::getMasterDefendantId, is(targetIn.getMasterDefendantId()))
                        .with(uk.gov.justice.core.courts.Target::getDraftResult, is(targetIn.getDraftResult()))
                        .with(uk.gov.justice.core.courts.Target::getHearingId, is(targetIn.getHearingId()))
                        .with(uk.gov.justice.core.courts.Target::getHearingDay, is(targetIn.getHearingDay()))
                        .with(uk.gov.justice.core.courts.Target::getOffenceId, is(targetIn.getOffenceId()))
                        .with(t -> t.getResultLines().size(), is(targetIn.getResultLines().size()))
                        .with(uk.gov.justice.core.courts.Target::getResultLines, first(isBean(ResultLine.class)
                                .with(ResultLine::getIsModified, is(resultLine.getIsModified()))
                                .with(ResultLine::getIsComplete, is(resultLine.getIsComplete()))
                                .with(ResultLine::getLevel, is(resultLine.getLevel()))
                                .with(ResultLine::getResultLineId, is(resultLine.getResultLineId()))
                                .with(ResultLine::getResultLabel, is(resultLine.getResultLabel()))
                                .with(ResultLine::getSharedDate, is(resultLine.getSharedDate()))
                                .with(ResultLine::getOrderedDate, is(resultLine.getOrderedDate()))
                                .with(ResultLine::getDelegatedPowers, isBean(DelegatedPowers.class)
                                        .with(DelegatedPowers::getUserId, is(resultLine.getDelegatedPowers().getUserId()))
                                        .with(DelegatedPowers::getFirstName, is(resultLine.getDelegatedPowers().getFirstName()))
                                        .with(DelegatedPowers::getLastName, is(resultLine.getDelegatedPowers().getLastName())))
                                .with(r -> r.getPrompts().size(), is(resultLine.getPrompts().size()))
                                .with(ResultLine::getPrompts, first(isBean(Prompt.class)
                                        .with(Prompt::getId, is(prompt.getId()))
                                        .with(Prompt::getLabel, is(prompt.getLabel()))
                                        .with(Prompt::getFixedListCode, is(prompt.getFixedListCode()))
                                        .with(Prompt::getValue, is(prompt.getValue()))
                                        .with(Prompt::getWelshValue, is(prompt.getWelshValue()))
                                )))))));

    }

    @Test
    void shouldReturnEmptyResponseWhenTargetsByDateNotFound() {

        final Hearing hearing = new Hearing();

        hearing.setId(randomUUID());
        hearing.setProsecutionCases(createProsecutionCases());

//        when(hearingRepository.findBy(any())).thenReturn(hearing);

        when(targetJPAMapper.fromJPA(anySet(), anySet())).thenReturn(new ArrayList());

        final TargetListResponse targetListResponse = hearingService.getTargetsByDate(hearing.getId(), "2021-03-01");

        assertThat(targetListResponse.getTargets().isEmpty(), is(true));
    }

    @Test
    void shouldReturnResponseWhenApplicationTargetIsAdded() {
        final ApplicationDraftResult applicationDraftResult = ApplicationDraftResult.applicationDraftResult()
                .setApplicationId(randomUUID()).setDraftResult("result").setId(randomUUID());

        when(hearingRepository.findApplicationDraftResultsByHearingId(any())).thenReturn(asList(applicationDraftResult));

        final ApplicationTargetListResponse targetListResponse = hearingService.getApplicationTargets(randomUUID());

        assertThat(targetListResponse, isBean(ApplicationTargetListResponse.class)
                .with(t -> t.getTargets().isEmpty(), is(false))
                .with(ApplicationTargetListResponse::getTargets, first(isBean(ApplicationTarget.class)
                        .with(ApplicationTarget::getTargetId, is(applicationDraftResult.getId()))
                        .with(ApplicationTarget::getApplicationId, is(applicationDraftResult.getApplicationId()))
                        .with(ApplicationTarget::getDraftResult, is(applicationDraftResult.getDraftResult())))));

    }

    @Test
    void shouldFindHearingListWhenJudicialUserIsMatched() {

        final LocalDate startDateStartOfDay = LocalDate.of(2019, 7, 4);

        final Hearing hearingEntity = HearingTestUtils.buildHearing();
        final uk.gov.justice.core.courts.Hearing hearingPojo = hearing().withProsecutionCases(Collections.singletonList(ProsecutionCase.prosecutionCase().build())).build();
        final UUID hearingSummaryId = randomUUID();
        final HearingSummaries.Builder hearingSummariesBuilder = HearingSummaries.hearingSummaries().withId(hearingSummaryId);

        final List<Hearing> hearingList = new ArrayList<>();
        hearingList.add(hearingEntity);

        when(hearingRepository.findByUserFilters(startDateStartOfDay, hearingEntity.getJudicialRoles().stream().findFirst().get().getUserId())).thenReturn(hearingList);
        when(hearingJPAMapper.fromJPA(Mockito.any(Hearing.class))).thenReturn(hearingPojo);
        when(getHearingsTransformer.summaryForHearingsForToday(hearingPojo)).thenReturn(hearingSummariesBuilder);

        final GetHearings response = hearingService.getHearingsForToday(startDateStartOfDay,
                hearingEntity.getJudicialRoles().stream().findFirst().get().getUserId());

        assertFalse(response.getHearingSummaries().isEmpty(), "response is empty");
        assertThat(response.getHearingSummaries().get(0).getId(), is(hearingSummaryId));
    }

    @Test
    void shouldFilterHearingForDDJ() {
        final UUID hearingId1 = randomUUID();
        final UUID hearingId2 = randomUUID();
        final ZonedDateTime firstSharedDate = ZonedDateTime.now();
        final Defendant defendant1 = buildDefendant1(hearingId1);
        final Defendant defendant2 = buildDefendant2(hearingId2);
        final uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase prosecutionCase1 = buildLegalCase1(hearingId1, asSet(defendant1));
        final uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase prosecutionCase2 = buildLegalCase1(hearingId2, asSet(defendant2));
        final Hearing hearing1 = populateHearing(hearingId1, START_DATE_1, END_DATE_1, asSet(prosecutionCase1, prosecutionCase2));
        hearing1.setFirstSharedDate(firstSharedDate);
        final List<UUID> accessibleCasesId = Arrays.asList(prosecutionCase1.getId().getId());
        final Hearing hearing2 = populateHearing(hearingId2, START_DATE_1, END_DATE_1, asSet(prosecutionCase1));
        hearing2.setFirstSharedDate(firstSharedDate);

        final uk.gov.justice.core.courts.Hearing hearingPojo = hearing().withProsecutionCases(singletonList(
                ProsecutionCase.prosecutionCase()
                        .withId(prosecutionCase1.getId().getId())
                        .withDefendants(asList(uk.gov.justice.core.courts.Defendant.defendant()
                                .withId(defendant1.getId().getId())
                                .build()))
                        .build())).build();

        when(hearingRepository.findBy(hearingId1)).thenReturn(hearing1);

        when(hearingJPAMapper.fromJPA(hearing2)).thenReturn(hearingPojo);

        when(filterHearingsBasedOnPermissions.filterHearings(Arrays.asList(hearing1), accessibleCasesId)).thenReturn(Arrays.asList(hearing2));

        final UUID trialTypeId = randomUUID();


        final HearingDetailsResponse response = hearingService.getHearingDetailsResponseById(null, hearingId1, buildCrackedIneffectiveVacatedTrialTypes(trialTypeId), accessibleCasesId, true);

        assertThat(response, isBean(HearingDetailsResponse.class)
                .with(HearingDetailsResponse::getHearing, is(hearingPojo))
        );
        assertThat(response, isBean(HearingDetailsResponse.class)
                .with(HearingDetailsResponse::getFirstSharedDate, is(firstSharedDate))
        );


    }

    @Test
    void shouldFilterHearingProsecutionCasesForCivilBulkGroup_WhenSomeCasesRemoved() {
        final UUID hearingId = randomUUID();
        final UUID groupId = randomUUID();
        final Defendant defendant = buildDefendant1(hearingId);
        final Integer numberOfGroupCases = 1000;

        final uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase prosecutionCase1 = buildCivilBulkCase(hearingId, asSet(defendant), groupId, true, true);
        final uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase prosecutionCase2 = buildCivilBulkCase(hearingId, asSet(defendant), groupId, true, false);
        final uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase prosecutionCase3 = buildCivilBulkCase(hearingId, asSet(defendant), groupId, false, false);
        final uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase prosecutionCase4 = buildCivilBulkCase(hearingId, asSet(defendant), groupId, true, false);

        final Hearing hearing = populateHearing(hearingId, START_DATE_1, END_DATE_1, asSet(prosecutionCase1, prosecutionCase2, prosecutionCase3, prosecutionCase4), Boolean.TRUE, numberOfGroupCases);

        when(hearingRepository.findBy(hearingId)).thenReturn(hearing);

        final uk.gov.justice.core.courts.Hearing hearingPojo = hearing()
                .withIsGroupProceedings(Boolean.TRUE)
                .withNumberOfGroupCases(numberOfGroupCases)
                .withProsecutionCases(asList(
                        ProsecutionCase.prosecutionCase()
                                .withId(prosecutionCase1.getId().getId())
                                .withIsCivil(true)
                                .withGroupId(groupId)
                                .withIsGroupMember(true)
                                .withIsGroupMaster(true)
                                .withDefendants(asList(uk.gov.justice.core.courts.Defendant.defendant()
                                        .withId(defendant.getId().getId())
                                        .build()))
                                .build(),
                        ProsecutionCase.prosecutionCase()
                                .withId(prosecutionCase2.getId().getId())
                                .withIsCivil(true)
                                .withGroupId(groupId)
                                .withIsGroupMember(true)
                                .withIsGroupMaster(false)
                                .withDefendants(asList(uk.gov.justice.core.courts.Defendant.defendant()
                                        .withId(defendant.getId().getId())
                                        .build()))
                                .build(),
                        ProsecutionCase.prosecutionCase()
                                .withId(prosecutionCase3.getId().getId())
                                .withIsCivil(true)
                                .withGroupId(groupId)
                                .withIsGroupMember(false)
                                .withIsGroupMaster(false)
                                .withDefendants(asList(uk.gov.justice.core.courts.Defendant.defendant()
                                        .withId(defendant.getId().getId())
                                        .build()))
                                .build(),
                        ProsecutionCase.prosecutionCase()
                                .withId(prosecutionCase4.getId().getId())
                                .withIsCivil(true)
                                .withGroupId(groupId)
                                .withIsGroupMember(true)
                                .withIsGroupMaster(false)
                                .withDefendants(asList(uk.gov.justice.core.courts.Defendant.defendant()
                                        .withId(defendant.getId().getId())
                                        .build()))
                                .build()))
                .build();
        when(hearingJPAMapper.fromJPA(hearing)).thenReturn(hearingPojo);

        final HearingDetailsResponse response = hearingService.getHearingDetailsResponseById(null, hearingId, null, null, false);

        final List<UUID> filteredCases = asList(prosecutionCase1.getId().getId(), prosecutionCase3.getId().getId());
        assertThat(response, isBean(HearingDetailsResponse.class));
        assertThat(response.getHearing().getProsecutionCases().size(), equalTo(2));
        assertThat(response.getHearing().getProsecutionCases().get(0).getIsCivil(), is(true));
        assertTrue(filteredCases.contains(response.getHearing().getProsecutionCases().get(0).getId()));
        assertTrue(filteredCases.contains(response.getHearing().getProsecutionCases().get(1).getId()));
    }

    @Test
    void shouldNotFilterHearingProsecutionCasesForCivilBulkGroup_WhenAllCasesRemoved() {
        final UUID hearingId = randomUUID();
        final UUID groupId = randomUUID();
        final Defendant defendant = buildDefendant1(hearingId);
        final Integer numberOfGroupCases = 100;

        final uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase prosecutionCase1 = buildCivilBulkCase(hearingId, asSet(defendant), groupId, false, false);
        final uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase prosecutionCase2 = buildCivilBulkCase(hearingId, asSet(defendant), groupId, false, false);
        final uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase prosecutionCase3 = buildCivilBulkCase(hearingId, asSet(defendant), groupId, false, false);

        final Hearing hearing = populateHearing(hearingId, START_DATE_1, END_DATE_1, asSet(prosecutionCase1, prosecutionCase2, prosecutionCase3), Boolean.TRUE, numberOfGroupCases);

        when(hearingRepository.findBy(hearingId)).thenReturn(hearing);

        final uk.gov.justice.core.courts.Hearing hearingPojo = hearing()
                .withIsGroupProceedings(Boolean.TRUE)
                .withNumberOfGroupCases(numberOfGroupCases)
                .withProsecutionCases(asList(
                        ProsecutionCase.prosecutionCase()
                                .withId(prosecutionCase1.getId().getId())
                                .withIsCivil(true)
                                .withGroupId(groupId)
                                .withIsGroupMember(false)
                                .withIsGroupMaster(false)
                                .withDefendants(asList(uk.gov.justice.core.courts.Defendant.defendant()
                                        .withId(defendant.getId().getId())
                                        .build()))
                                .build(),
                        ProsecutionCase.prosecutionCase()
                                .withId(prosecutionCase2.getId().getId())
                                .withIsCivil(true)
                                .withGroupId(groupId)
                                .withIsGroupMember(false)
                                .withIsGroupMaster(false)
                                .withDefendants(asList(uk.gov.justice.core.courts.Defendant.defendant()
                                        .withId(defendant.getId().getId())
                                        .build()))
                                .build(),
                        ProsecutionCase.prosecutionCase()
                                .withId(prosecutionCase3.getId().getId())
                                .withIsCivil(true)
                                .withGroupId(groupId)
                                .withIsGroupMember(false)
                                .withIsGroupMaster(false)
                                .withDefendants(asList(uk.gov.justice.core.courts.Defendant.defendant()
                                        .withId(defendant.getId().getId())
                                        .build()))
                                .build()))
                .build();
        when(hearingJPAMapper.fromJPA(hearing)).thenReturn(hearingPojo);

        final HearingDetailsResponse response = hearingService.getHearingDetailsResponseById(null, hearingId, null, null, false);

        final List<UUID> filteredCases = asList(prosecutionCase1.getId().getId(), prosecutionCase2.getId().getId(), prosecutionCase3.getId().getId());
        assertThat(response, isBean(HearingDetailsResponse.class));
        assertThat(response.getHearing().getProsecutionCases().size(), equalTo(3));
        assertThat(response.getHearing().getProsecutionCases().get(0).getIsCivil(), is(true));
        assertTrue(filteredCases.contains(response.getHearing().getProsecutionCases().get(0).getId()));
        assertTrue(filteredCases.contains(response.getHearing().getProsecutionCases().get(1).getId()));
        assertTrue(filteredCases.contains(response.getHearing().getProsecutionCases().get(2).getId()));
    }

    @Test
    void shouldNotFindHearingListWhenJudicialUserIsNotMatched() {

        final LocalDate startDateStartOfDay = LocalDate.of(2019, 7, 4);

        final Hearing hearingEntity = HearingTestUtils.buildHearing();
        final uk.gov.justice.core.courts.Hearing hearingPojo = hearing().withProsecutionCases(ImmutableList.of(ProsecutionCase.prosecutionCase().build())).build();
        final UUID hearingSummaryId = randomUUID();
        final HearingSummaries.Builder hearingSummariesBuilder = HearingSummaries.hearingSummaries().withId(hearingSummaryId);

//        when(hearingRepository.findByUserFilters(startDateStartOfDay, hearingEntity.getJudicialRoles().stream().findFirst().get().getUserId())).thenReturn(buildHearingAndHearingDays());
//        when(hearingJPAMapper.fromJPA(Mockito.any(Hearing.class))).thenReturn(hearingPojo);
//        when(getHearingsTransformer.summary(hearingPojo)).thenReturn(hearingSummariesBuilder);

        final GetHearings response = hearingService.getHearingsForToday(startDateStartOfDay,
                randomUUID());
        assertNull(response.getHearingSummaries(), "response is empty");
    }

    @Test
    void shouldFindHearingWithInEffectiveTrailType() {

        final Hearing entity = mock(Hearing.class);

        final uk.gov.justice.core.courts.Hearing pojo = mock(uk.gov.justice.core.courts.Hearing.class);

        final UUID hearingId = randomUUID();
        final UUID trialTypeId = randomUUID();
        entity.setTrialTypeId(trialTypeId);

        when(hearingRepository.findBy(hearingId)).thenReturn(entity);
        when(entity.getTrialTypeId()).thenReturn(trialTypeId);
        when(hearingJPAMapper.fromJPA(entity)).thenReturn(pojo);

        when(pojo.getCourtApplications()).thenReturn(null);

        final HearingDetailsResponse response = hearingService.getHearingDetailsResponseById(null, hearingId, buildCrackedIneffectiveVacatedTrialTypes(trialTypeId), prosecutionCasesIdsWithAccess, false);

        assertThat(response, isBean(HearingDetailsResponse.class)
                .with(HearingDetailsResponse::getHearing, is(pojo))
        );
    }

    @Test
    void shouldFindHearingWithVacateTrailType() {

        final Hearing entity = mock(Hearing.class);

        final uk.gov.justice.core.courts.Hearing pojo = mock(uk.gov.justice.core.courts.Hearing.class);

        final UUID hearingId = randomUUID();
        final UUID vacatedTrialReasonId = randomUUID();
        entity.setvacatedTrialReasonId(vacatedTrialReasonId);
        entity.setIsVacatedTrial(true);

        when(hearingRepository.findBy(hearingId)).thenReturn(entity);

        when(hearingJPAMapper.fromJPA(entity)).thenReturn(pojo);
        when(pojo.getCourtApplications()).thenReturn(null);

        final HearingDetailsResponse response = hearingService.getHearingDetailsResponseById(null, hearingId, buildVacatedTrialTypes(vacatedTrialReasonId), prosecutionCasesIdsWithAccess, false);

        assertThat(response, isBean(HearingDetailsResponse.class)
                .with(HearingDetailsResponse::getHearing, is(pojo))
        );
    }

    @Test
    void shouldFindHearingWithEffectiveTrailType() {

        final Hearing entity = mock(Hearing.class);

        final uk.gov.justice.core.courts.Hearing pojo = mock(uk.gov.justice.core.courts.Hearing.class);

        final UUID hearingId = randomUUID();
        entity.setIsEffectiveTrial(true);

        when(hearingRepository.findBy(hearingId)).thenReturn(entity);

        when(hearingJPAMapper.fromJPA(entity)).thenReturn(pojo);
        when(pojo.getCourtApplications()).thenReturn(null);

        final UUID trialTypeId = randomUUID();
        final HearingDetailsResponse response = hearingService.getHearingDetailsResponseById(null, hearingId, buildCrackedIneffectiveVacatedTrialTypes(trialTypeId), prosecutionCasesIdsWithAccess, false);

        assertThat(response, isBean(HearingDetailsResponse.class)
                .with(HearingDetailsResponse::getHearing, is(pojo))
        );
    }

    @Test
    void shouldUpdateCourtApplicationStatusFromProgressionInTheHearing() {
        final UUID applicationId1 = randomUUID();
        final UUID applicationId2 = randomUUID();
        final List<CourtApplication> courtApplications = List.of(courtApplication().withId(applicationId1).withApplicationStatus(UN_ALLOCATED).build(),
                courtApplication().withId(applicationId2).withApplicationStatus(UN_ALLOCATED).build());

        final Hearing entity = mock(Hearing.class);
        final uk.gov.justice.core.courts.Hearing hearing = uk.gov.justice.core.courts.Hearing.hearing().withCourtApplications(courtApplications).build();
        final UUID hearingId = randomUUID();
        entity.setIsEffectiveTrial(true);
        when(hearingRepository.findBy(hearingId)).thenReturn(entity);
        when(entity.getId()).thenReturn(hearingId);
        when(hearingJPAMapper.fromJPA(entity)).thenReturn(hearing);

        when(progressionService.getApplicationStatus(any())).thenReturn(List.of(new ApplicationWithStatus(applicationId1.toString(), "LISTED"),
                new ApplicationWithStatus(applicationId2.toString(), "FINALISED")));

        final HearingApplication hearingApplication = getHearingApplication(hearingId, applicationId2);

        when(hearingApplicationRepository.findByApplicationId(applicationId1)).thenReturn(List.of());
        when(hearingApplicationRepository.findByApplicationId(applicationId2)).thenReturn(List.of(hearingApplication));

        final UUID trialTypeId = randomUUID();
        final HearingDetailsResponse response = hearingService.getHearingDetailsResponseById(null, hearingId, buildCrackedIneffectiveVacatedTrialTypes(trialTypeId), prosecutionCasesIdsWithAccess, false);

        final List<CourtApplication> courtApplicationsActual = response.getHearing().getCourtApplications();

        assertThat(courtApplicationsActual.size(), is(2));
        assertThat(courtApplicationsActual.stream().filter(ca -> ca.getId().equals(applicationId1)).map(CourtApplication::getApplicationStatus).findFirst().get(), is(ApplicationStatus.LISTED));
        assertThat(courtApplicationsActual.stream().filter(ca -> ca.getId().equals(applicationId2)).map(CourtApplication::getApplicationStatus).findFirst().get(), is(FINALISED));

        //check court application additional fields
        assertThat(response.getCourtApplicationAdditionalFields().size(), is(2));
        assertThat(response.getCourtApplicationAdditionalFields().get(applicationId1).getAmendmentAllowed(), is(true));
        assertThat(response.getCourtApplicationAdditionalFields().get(applicationId2).getAmendmentAllowed(), is(false));

    }

    private static HearingApplication getHearingApplication(final UUID hearingId, final UUID applicationId2) {
        final HearingApplication hearingApplication = new HearingApplication();
        hearingApplication.setId(new HearingApplicationKey(hearingId, applicationId2));
        final Hearing hearing = new Hearing();
        hearing.setId(randomUUID());
        Target target = new Target();
        target.setId(new HearingSnapshotKey(randomUUID(), hearingId));
        target.setApplicationFinalised(true); // not allowed amendment
        hearing.setTargets(Set.of(target));
        hearingApplication.setHearing(hearing);
        return hearingApplication;
    }

    @Test
    void testHearingToIncludeParentApplication() {
        /*
        P1 (parent) => C1 (child), C2

        P2 => C3

        Hearing(P1, C1, C2, C3) => P1, C1, C2, C3, P2 (Expected)

         */
        final Hearing entity = mock(Hearing.class);

        final uk.gov.justice.core.courts.Hearing pojo = mock(uk.gov.justice.core.courts.Hearing.class);

        final UUID hearingId = randomUUID();
        final UUID vacatedTrialReasonId = randomUUID();
        entity.setvacatedTrialReasonId(vacatedTrialReasonId);
        entity.setIsVacatedTrial(true);

        final UUID parentApplicationIdOne = randomUUID();
        final UUID parentApplicationIdTwo = randomUUID();
        final UUID childApplicationIdOne = randomUUID();
        final UUID childApplicationIdTwo = randomUUID();
        final UUID childApplicationIdThree = randomUUID();

        final UUID defendantId = randomUUID();
        final UUID applicationTypeId = randomUUID();

        final CourtApplication parentApplicationOne = createApplication(parentApplicationIdOne, null, applicationTypeId, defendantId);
        final CourtApplication childApplicationOne = createApplication(childApplicationIdOne, parentApplicationIdOne, applicationTypeId, defendantId);
        final CourtApplication childApplicationTwo = createApplication(childApplicationIdTwo, parentApplicationIdOne, applicationTypeId, defendantId);

        final CourtApplication parentApplicationTwo = createApplication(parentApplicationIdTwo, null, applicationTypeId, defendantId);
        final CourtApplication childApplicationThree = createApplication(childApplicationIdThree, parentApplicationIdTwo, applicationTypeId, defendantId);

        when(hearingRepository.findBy(hearingId)).thenReturn(entity);
        when(referenceDataService.isOffenceActiveOrder(applicationTypeId)).thenReturn(true);
        when(progressionService.retrieveApplicationOnly(any(), eq(parentApplicationIdTwo))).thenReturn(JsonValue.EMPTY_JSON_OBJECT);
        when(jsonObjectToObjectConverter.convert(any(), eq(CourtApplication.class))).thenReturn(parentApplicationTwo);

        when(hearingJPAMapper.fromJPA(entity)).thenReturn(pojo);

        final List<CourtApplication> list = new ArrayList<>(List.of(childApplicationOne, childApplicationTwo, childApplicationThree, parentApplicationOne));

        when(pojo.getCourtApplications()).thenReturn(list);

        final HearingDetailsResponse response = hearingService.getHearingDetailsResponseById(null,
                hearingId, buildVacatedTrialTypes(vacatedTrialReasonId), prosecutionCasesIdsWithAccess, false);

        assertThat(response, isBean(HearingDetailsResponse.class)
                .with(HearingDetailsResponse::getHearing, is(pojo))
        );
        assertThat(response.getHearing().getCourtApplications().size(), is(5));
        assertThat(response.getHearing().getCourtApplications().get(0).getId(), is(childApplicationIdOne));
        assertThat(response.getHearing().getCourtApplications().get(1).getId(), is(childApplicationIdTwo));
        assertThat(response.getHearing().getCourtApplications().get(2).getId(), is(childApplicationIdThree));
        assertThat(response.getHearing().getCourtApplications().get(3).getId(), is(parentApplicationIdOne));
        assertThat(response.getHearing().getCourtApplications().get(4).getId(), is(parentApplicationIdTwo));
        assertThat(response.getRelatedApplicationId(), is(childApplicationIdOne));
    }

    private static CourtApplication createApplication(final UUID applicationId, final UUID parentApplicationId, final UUID applicationTypeId, final UUID defendantId) {
        return courtApplication()
                .withId(applicationId)
                .withParentApplicationId(parentApplicationId)
                .withType(CourtApplicationType.courtApplicationType()
                        .withId(applicationTypeId).build())
                .withApplicant(CourtApplicationParty.courtApplicationParty()
                        .withMasterDefendant(MasterDefendant.masterDefendant()
                                .withDefendantCase(Collections.singletonList(DefendantCase.defendantCase().build()))
                                .withMasterDefendantId(defendantId)
                                .withPersonDefendant(PersonDefendant.personDefendant().build())
                                .build())
                        .build())
                .withSubject(CourtApplicationParty.courtApplicationParty()
                        .withMasterDefendant(MasterDefendant.masterDefendant()
                                .withDefendantCase(Collections.singletonList(DefendantCase.defendantCase().build()))
                                .withMasterDefendantId(defendantId)
                                .withPersonDefendant(PersonDefendant.personDefendant().build())
                                .build())
                        .build())
                .build();
    }

    @Test
    void testHearingNotToIncludeParentApplicationWhenChildAppOffenceActiveOrderIsFalse() {
        final Hearing entity = mock(Hearing.class);

        final uk.gov.justice.core.courts.Hearing pojo = mock(uk.gov.justice.core.courts.Hearing.class);

        final UUID hearingId = randomUUID();
        final UUID vacatedTrialReasonId = randomUUID();
        entity.setvacatedTrialReasonId(vacatedTrialReasonId);
        entity.setIsVacatedTrial(true);

        final UUID childApplicationId = randomUUID();
        final UUID parentApplicationId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID applicationTypeId = randomUUID();

        final CourtApplication childApplication = courtApplication()
                .withId(childApplicationId)
                .withParentApplicationId(parentApplicationId)
                .withType(CourtApplicationType.courtApplicationType()
                        .withId(applicationTypeId).build())
                .withApplicant(CourtApplicationParty.courtApplicationParty()
                        .withMasterDefendant(MasterDefendant.masterDefendant()
                                .withDefendantCase(Collections.singletonList(DefendantCase.defendantCase().build()))
                                .withMasterDefendantId(defendantId)
                                .withPersonDefendant(PersonDefendant.personDefendant().build())
                                .build())
                        .build())
                .withSubject(CourtApplicationParty.courtApplicationParty()
                        .withMasterDefendant(MasterDefendant.masterDefendant()
                                .withDefendantCase(Collections.singletonList(DefendantCase.defendantCase().build()))
                                .withMasterDefendantId(defendantId)
                                .withPersonDefendant(PersonDefendant.personDefendant().build())
                                .build())
                        .build())
                .build();

        when(hearingRepository.findBy(hearingId)).thenReturn(entity);
        when(referenceDataService.isOffenceActiveOrder(applicationTypeId)).thenReturn(false);
        when(hearingJPAMapper.fromJPA(entity)).thenReturn(pojo);
        when(pojo.getCourtApplications()).thenReturn(List.of(childApplication));

        final HearingDetailsResponse response = hearingService.getHearingDetailsResponseById(null,
                hearingId, buildVacatedTrialTypes(vacatedTrialReasonId), prosecutionCasesIdsWithAccess, false);

        assertThat(response, isBean(HearingDetailsResponse.class)
                .with(HearingDetailsResponse::getHearing, is(pojo))
        );
        assertThat(response.getHearing().getCourtApplications().size(), is(1));
        assertThat(response.getHearing().getCourtApplications().get(0).getId(), is(childApplicationId));
        assertThat(response.getRelatedApplicationId(), is(childApplicationId));
    }

    @Test
    void shouldFindHearingTimeLineByCaseId() {

        final Hearing entity = mock(Hearing.class);
        final List<Hearing> hearings = new ArrayList<>();
        hearings.add(entity);
        final HearingDay hearingDayMock = mock(HearingDay.class);
        final Set<HearingDay> hearingDays = new HashSet<>();
        hearingDays.add(hearingDayMock);
        final JsonObject allCourtRooms = mock(JsonObject.class);

        final UUID caseId = randomUUID();
        when(hearingRepository.findByCaseId(caseId)).thenReturn(hearings);
        when(entity.getHearingDays()).thenReturn(hearingDays);
        final TimelineHearingSummary hearingSummary = mock(TimelineHearingSummary.class);
        List<HearingYouthCourtDefendants> hearingYouthCourtDefendants = Arrays.asList(new HearingYouthCourtDefendants());

        when(timelineHearingSummaryHelperMock.createTimeLineHearingSummary(any(), any(), any(), any(), any(List.class), any())).thenReturn(hearingSummary);
        final CrackedIneffectiveVacatedTrialTypes crackedIneffectiveVacatedTrialTypesMock = mock(CrackedIneffectiveVacatedTrialTypes.class);
//        when(crackedIneffectiveVacatedTrialTypesMock.getCrackedIneffectiveVacatedTrialTypes()).thenReturn(emptyList());

        final UUID trialTypeId = randomUUID();
        final Timeline response = hearingService.getTimeLineByCaseId(caseId, buildCrackedIneffectiveVacatedTrialTypes(trialTypeId), allCourtRooms);

        assertThat(response, instanceOf(Timeline.class));
        assertThat(response.getHearingSummaries().get(0), is(hearingSummary));

    }

    @Test
    void shouldFindHearingTimeLineByApplicationId() {

        final Hearing entity = mock(Hearing.class);
        entity.getCourtApplicationsJson();

        final List<Hearing> hearings = new ArrayList<>();
        hearings.add(entity);

        final HearingDay hearingDayMock = mock(HearingDay.class);
        final Set<HearingDay> hearingDays = new HashSet<>();
        hearingDays.add(hearingDayMock);

        final JsonObject allCourtRooms = mock(JsonObject.class);

        final UUID applicationId = randomUUID();
        when(hearingRepository.findAllHearingsByApplicationId(applicationId)).thenReturn(hearings);
        when(entity.getHearingDays()).thenReturn(hearingDays);
        final TimelineHearingSummary hearingSummary = mock(TimelineHearingSummary.class);
        when(timelineHearingSummaryHelperMock.createTimeLineHearingSummary(any(), any(), any(), any(), any(List.class), any(), any())).thenReturn(hearingSummary);

        final CrackedIneffectiveVacatedTrialTypes crackedIneffectiveVacatedTrialTypesMock = mock(CrackedIneffectiveVacatedTrialTypes.class);
//        when(crackedIneffectiveVacatedTrialTypesMock.getCrackedIneffectiveVacatedTrialTypes()).thenReturn(emptyList());

        final UUID trialTypeId = randomUUID();
        final Timeline response = hearingService.getTimeLineByApplicationId(applicationId, buildCrackedIneffectiveVacatedTrialTypes(trialTypeId), allCourtRooms);

        assertThat(response, instanceOf(Timeline.class));
        assertThat(response.getHearingSummaries().get(0), is(hearingSummary));

    }

    @Test
    void shouldReturnLatestHearingByCourtCentreIdsAndLatestModifiedTime() {
        final LocalDate now = LocalDate.now();
        final List<UUID> courtCentreIds = new ArrayList();
        courtCentreIds.add(randomUUID());

        final UUID hearingId = randomUUID();

        final HearingEventPojo hearingEvent = new HearingEventPojo(randomUUID(), false, LocalDate.now(), ZonedDateTime.now(), randomUUID(), hearingId, randomUUID(), ZonedDateTime.now(), "");

        final List<Object[]> hearingEventResult = new ArrayList<>();

        // Add arrays to the list
        hearingEventResult.add(new Object[]{randomUUID(), false, LocalDate.now(), ZonedDateTime.now(), randomUUID(), hearingId, randomUUID(), ZonedDateTime.now(), ""});

        final Hearing hearing = buildHearing();

        final uk.gov.justice.core.courts.Hearing hearinPojo = mock(uk.gov.justice.core.courts.Hearing.class);

        final CurrentCourtStatus expectedCurrentCourtStatus = currentCourtStatus().withPageName("hello").build();

        final Set<UUID> hearingEventRequiredDefinitionsIds = new HashSet();
        hearingEventRequiredDefinitionsIds.add(randomUUID());
        hearingEventRequiredDefinitionsIds.add(randomUUID());

        when(hearingEventRepository.findLatestHearingsForThatDayByCourt(courtCentreIds.get(0), now, hearingEventRequiredDefinitionsIds)).thenReturn(hearingEventResult);
        when(hearingRepository.findBy(hearingEvent.getHearingId())).thenReturn(hearing);
        when(hearingJPAMapper.fromJPAWithCourtListRestrictions(hearing)).thenReturn(hearinPojo);
        when(hearingListXhibitResponseTransformer.transformFrom(any(HearingEventsToHearingMapper.class), any(LocalDate.class))).thenReturn(expectedCurrentCourtStatus);

        final Optional<CurrentCourtStatus> response = hearingService.getHearingsForWebPage(courtCentreIds, now, hearingEventRequiredDefinitionsIds);

        assertThat(response.get().getPageName(), is(expectedCurrentCourtStatus.getPageName()));
    }

    private List<Object[]> getHearingEventRawResult(final List<HearingEventPojo> hearingEventList) {

        List<Object[]> list = new ArrayList<>();
        HearingEventPojo pojo = hearingEventList.get(0);
        // Add arrays to the list
        list.add(new Object[]{pojo.getDefenceCounselId(), false, LocalDate.now(), ZonedDateTime.now(), randomUUID(),});
        return list;
    }

    @Test
    void shouldReturnHearingsByCounrtCentreIdsAndDate() {
        final LocalDate now = LocalDate.now();
        final List<UUID> courtCentreIds = new ArrayList();
        courtCentreIds.add(randomUUID());
        final UUID hearingId = randomUUID();
        final Hearing hearing = buildHearing();

        final List<Object[]> hearingEventResult = new ArrayList<>();

        // Add arrays to the list
        hearingEventResult.add(new Object[]{randomUUID(), false, LocalDate.now(), ZonedDateTime.now(), randomUUID(), hearingId, randomUUID(), ZonedDateTime.now(), ""});

        final Set<UUID> activeHearingIds = new HashSet<>();
        activeHearingIds.add(randomUUID());

        final List<Hearing> hearings = new ArrayList<>();
        hearings.add(hearing);
        final Set<UUID> hearingEventRequiredDefinitionsIds = new HashSet<>();
        hearingEventRequiredDefinitionsIds.add(randomUUID());
        hearingEventRequiredDefinitionsIds.add(randomUUID());
        final uk.gov.justice.core.courts.Hearing hearinPojo = mock(uk.gov.justice.core.courts.Hearing.class);
        when(hearingJPAMapper.fromJPAWithCourtListRestrictions(hearing)).thenReturn(hearinPojo);
        when(hearingRepository.findHearingsByDateAndCourtCentreList(now, courtCentreIds)).thenReturn(hearings);
        when(hearingEventRepository.findLatestHearingsForThatDayByCourts(courtCentreIds, now, hearingEventRequiredDefinitionsIds)).thenReturn(hearingEventResult);

        final CurrentCourtStatus expectedCurrentCourtStatus = getCurrentCourtStatusWithMultipleCases(hearingEvent);
        when(hearingListXhibitResponseTransformer.transformFrom(any(HearingEventsToHearingMapper.class), any(LocalDate.class))).thenReturn(expectedCurrentCourtStatus);

        final Optional<CurrentCourtStatus> response = hearingService.getHearingsByDate(courtCentreIds, now, hearingEventRequiredDefinitionsIds);
        assertCurrentCourtStatus(response.get(), expectedCurrentCourtStatus);
        assertThat(response.get().getPageName(), is(expectedCurrentCourtStatus.getPageName()));
    }

    @Test
    void shouldGetHearingById() {
        final Hearing hearingStub = new Hearing();
        when(hearingRepository.findBy(Mockito.any(UUID.class))).thenReturn(hearingStub);
        final Optional<Hearing> optionalHearing = hearingService.getHearingById(randomUUID());

        verify(hearingRepository).findBy(Mockito.any(UUID.class));
        assertThat(optionalHearing.isPresent(), is(true));
        assertThat(hearingStub, is(optionalHearing.get()));
    }

    @Test
    void shouldNotGetHearingByNonExistingId() {
        when(hearingRepository.findBy(Mockito.any(UUID.class))).thenReturn(null);
        final Optional<Hearing> optionalHearing = hearingService.getHearingById(randomUUID());

        verify(hearingRepository).findBy(Mockito.any(UUID.class));
        assertThat(optionalHearing.isPresent(), is(false));
    }

    @Test
    void shouldGetHearingEvents() {
        final List<HearingEvent> hearingEventsStub = Arrays.asList(new HearingEvent());
        when(hearingEventRepository.findByHearingIdOrderByEventTimeAsc(Mockito.any(UUID.class), Mockito.any(LocalDate.class))).thenReturn(hearingEventsStub);
        when(hearingEventRepository.findHearingEvents(Mockito.any(UUID.class), Mockito.any(UUID.class), Mockito.any(LocalDate.class))).thenReturn(hearingEventsStub);
        final List<HearingEvent> firstHearingEventsList = hearingService.getHearingEvents(randomUUID(), LocalDate.now());
        final List<HearingEvent> secondHearingEventsList = hearingService.getHearingEvents(randomUUID(), randomUUID(), LocalDate.now());

        verify(hearingEventRepository).findByHearingIdOrderByEventTimeAsc(Mockito.any(UUID.class), Mockito.any(LocalDate.class));
        verify(hearingEventRepository).findHearingEvents(Mockito.any(UUID.class), Mockito.any(UUID.class), Mockito.any(LocalDate.class));
        assertThat(firstHearingEventsList, containsInAnyOrder(hearingEventsStub.toArray()));
        assertThat(secondHearingEventsList, containsInAnyOrder(hearingEventsStub.toArray()));
    }

    @Test
    void shouldGetHearingEventsAsEmptyListByNonExistingHearingId() {
        when(hearingEventRepository.findByHearingIdOrderByEventTimeAsc(Mockito.any(UUID.class), Mockito.any(LocalDate.class))).thenReturn(Collections.emptyList());
        when(hearingEventRepository.findHearingEvents(Mockito.any(UUID.class), Mockito.any(UUID.class), Mockito.any(LocalDate.class))).thenReturn(Collections.emptyList());
        final List<HearingEvent> firstHearingEventsList = hearingService.getHearingEvents(randomUUID(), LocalDate.now());
        final List<HearingEvent> secondHearingEventsList = hearingService.getHearingEvents(randomUUID(), randomUUID(), LocalDate.now());

        verify(hearingEventRepository).findByHearingIdOrderByEventTimeAsc(Mockito.any(UUID.class), Mockito.any(LocalDate.class));
        verify(hearingEventRepository).findHearingEvents(Mockito.any(UUID.class), Mockito.any(UUID.class), Mockito.any(LocalDate.class));
        assertThat(firstHearingEventsList.isEmpty(), is(true));
        assertThat(secondHearingEventsList.isEmpty(), is(true));
    }

    @Test
    void shouldGetHearingEventDefinition() {
        final HearingEventDefinition hearingEventDefinitionStub = new HearingEventDefinition();
        when(hearingEventDefinitionRepository.findBy(Mockito.any(UUID.class))).thenReturn(hearingEventDefinitionStub);
        final Optional<HearingEventDefinition> optionalHearingEventDefinition = hearingService.getHearingEventDefinition(randomUUID());

        verify(hearingEventDefinitionRepository).findBy(Mockito.any(UUID.class));
        assertThat(optionalHearingEventDefinition.isPresent(), is(true));
        assertThat(hearingEventDefinitionStub, is(optionalHearingEventDefinition.get()));
    }

    @Test
    void shouldNotGetHearingEventDefinitionByNonExistingHearingId() {
        when(hearingEventDefinitionRepository.findBy(Mockito.any(UUID.class))).thenReturn(null);
        final Optional<HearingEventDefinition> optionalHearingEventDefinition = hearingService.getHearingEventDefinition(randomUUID());

        verify(hearingEventDefinitionRepository).findBy(Mockito.any(UUID.class));
        assertThat(optionalHearingEventDefinition.isPresent(), is(false));
    }

    @Test
    void shouldGetHearingEventDefinitions() {
        final List<HearingEventDefinition> hearingEventDefinitionListStub = Arrays.asList(new HearingEventDefinition());
        when(hearingEventDefinitionRepository.findAllActiveOrderBySequenceTypeSequenceNumberAndActionLabel()).thenReturn(hearingEventDefinitionListStub);
        final List<HearingEventDefinition> hearingEventDefinitionList = hearingService.getHearingEventDefinitions();

        verify(hearingEventDefinitionRepository).findAllActiveOrderBySequenceTypeSequenceNumberAndActionLabel();
        assertThat(hearingEventDefinitionList, containsInAnyOrder(hearingEventDefinitionListStub.toArray()));
    }

    @Test
    void shouldGetHearingEventDefinitionsAsEmptyList() {
        when(hearingEventDefinitionRepository.findAllActiveOrderBySequenceTypeSequenceNumberAndActionLabel()).thenReturn(Collections.emptyList());
        final List<HearingEventDefinition> hearingEventDefinitionList = hearingService.getHearingEventDefinitions();

        verify(hearingEventDefinitionRepository).findAllActiveOrderBySequenceTypeSequenceNumberAndActionLabel();
        assertThat(hearingEventDefinitionList.isEmpty(), is(true));
    }

    @Test
    void shouldGetCourtCenterByHearingId() {
        final CourtCentre courtCentreStub = new CourtCentre();
        when(hearingRepository.findCourtCenterByHearingId(Mockito.any(UUID.class))).thenReturn(courtCentreStub);
        final Optional<CourtCentre> optionalCourtCentre = hearingService.getCourtCenterByHearingId(randomUUID());

        verify(hearingRepository).findCourtCenterByHearingId(Mockito.any(UUID.class));
        assertTrue(optionalCourtCentre.isPresent());
        assertThat(courtCentreStub, is(optionalCourtCentre.get()));
    }

    @Test
    void shouldNotGetCourtCenterByNonExistingHearingId() {
        when(hearingRepository.findCourtCenterByHearingId(Mockito.any(UUID.class))).thenReturn(null);
        final Optional<CourtCentre> optionalCourtCentre = hearingService.getCourtCenterByHearingId(randomUUID());

        verify(hearingRepository).findCourtCenterByHearingId(Mockito.any(UUID.class));
        assertThat(optionalCourtCentre.isPresent(), is(false));
    }

    @Test
    void shouldGetHearingDayByHearingIdAndDate() {
        final UUID hearingId = randomUUID();
        final LocalDate date = LocalDate.now();
        final HearingDay dayStub = new HearingDay();
        when(hearingRepository.findHearingDayByHearingIdAndDate(hearingId, date)).thenReturn(dayStub);

        final Optional<HearingDay> result = hearingService.getHearingDayByHearingIdAndDate(hearingId, date);

        verify(hearingRepository).findHearingDayByHearingIdAndDate(hearingId, date);
        assertTrue(result.isPresent());
        assertThat(dayStub, is(result.get()));
    }

    @Test
    void shouldReturnEmpty_whenHearingDayNotFound() {
        when(hearingRepository.findHearingDayByHearingIdAndDate(Mockito.any(UUID.class), Mockito.any(LocalDate.class))).thenReturn(null);

        final Optional<HearingDay> result = hearingService.getHearingDayByHearingIdAndDate(randomUUID(), LocalDate.now());

        assertThat(result.isPresent(), is(false));
    }

    @Test
    void shouldGetFutureHearingsByCaseIds() {
        final UUID caseId = randomUUID();
        final List<UUID> caseIdList = new ArrayList<>();
        caseIdList.add(caseId);
        final Hearing hearingEntity = HearingTestUtils.buildHearing();
        final List<Hearing> hearingList = new ArrayList<>();
        hearingList.add(hearingEntity);
        final uk.gov.justice.core.courts.Hearing hearingPojo = hearing().withProsecutionCases(Collections.singletonList(ProsecutionCase.prosecutionCase().build())).build();
        final UUID hearingSummaryId = randomUUID();
        final HearingSummaries.Builder hearingSummariesBuilder = HearingSummaries.hearingSummaries().withId(hearingSummaryId);

        when(hearingRepository.findHearingsByCaseIdsLaterThan(caseIdList, new UtcClock().now().toLocalDate())).thenReturn(hearingList);
        when(hearingJPAMapper.fromJPA(Mockito.any(Hearing.class))).thenReturn(hearingPojo);
        when(getHearingsTransformer.summary(hearingPojo)).thenReturn(hearingSummariesBuilder);

        final GetHearings response = hearingService.getFutureHearingsByCaseIds(caseIdList);

        assertNotNull(response.getHearingSummaries());
        assertThat(response.getHearingSummaries().size(), is(1));
        assertThat(response.getHearingSummaries().get(0).getId(), is(hearingSummaryId));
    }

    @Test
    void shouldNotGetFutureHearingsByCaseIdsEmptyCaseIdList() {
        final List<UUID> caseIdList = new ArrayList<>();

        final GetHearings response = hearingService.getFutureHearingsByCaseIds(caseIdList);

        assertNull(response.getHearingSummaries());
    }

    @Test
    void shouldNotGetFutureHearingsByCaseIdsNoDBRecord() {
        final UUID caseId = randomUUID();
        final List<UUID> caseIdList = new ArrayList<>();
        caseIdList.add(caseId);

        when(hearingRepository.findHearingsByCaseIdsLaterThan(caseIdList, new UtcClock().now().toLocalDate())).thenReturn(emptyList());

        final GetHearings response = hearingService.getFutureHearingsByCaseIds(caseIdList);

        assertNull(response.getHearingSummaries());
    }

    @Test
    void shouldFindHearingDetailsForDocumentByHearingId() {
        final UUID hearingId = randomUUID();
        final Hearing hearing = new Hearing();
        hearing.setId(hearingId);
        when(hearingRepository.findByHearingIdAndJurisdictionType(any(), eq(CROWN))).thenReturn(hearing);

        final Hearing result = hearingService.getHearingDetailsByHearingForDocuments(hearingId);

        verify(hearingRepository).findByHearingIdAndJurisdictionType(eq(hearingId), eq(CROWN));
        assertThat(result, is(hearing));
    }

    @Test
    void shouldFindHearingDetailsForDocumentByCaseId() {
        final UUID caseId = randomUUID();
        final Hearing hearing = new Hearing();
        hearing.setId(randomUUID());
        when(hearingRepository.findByCaseIdAndJurisdictionType(any(), eq(CROWN))).thenReturn(Arrays.asList(hearing));
        final List<Hearing> result = hearingService.getHearingDetailsByCaseForDocuments(caseId);

        verify(hearingRepository).findByCaseIdAndJurisdictionType(caseId, CROWN);
        assertThat(result, is(Arrays.asList(hearing)));
    }

    @Test
    void shouldFindHearingDetailsForDocumentByApplicationId() {
        final UUID applicationId = randomUUID();
        final Hearing hearing = new Hearing();
        hearing.setId(randomUUID());
        when(hearingRepository.findAllHearingsByApplicationIdAndJurisdictionType(applicationId, CROWN)).thenReturn(Arrays.asList(hearing));

        final List<Hearing> result = hearingService.getHearingDetailsByApplicationForDocuments(applicationId);

        verify(hearingRepository).findAllHearingsByApplicationIdAndJurisdictionType(applicationId, CROWN);
        assertThat(result, is(Arrays.asList(hearing)));
    }

    private void assertCasesByDefendant(final JsonArray prosecutionCases, final UUID caseId1, final UUID caseId2) {
        assertThat(getString(prosecutionCases.getJsonObject(0), "caseId").get(), is(caseId1.toString()));
        assertThat(getString(prosecutionCases.getJsonObject(0), "urn").get(), notNullValue());
        assertThat(getString(prosecutionCases.getJsonObject(1), "caseId").get(), is(caseId2.toString()));
        assertThat(getString(prosecutionCases.getJsonObject(1), "urn"), is(Optional.empty()));
    }

    @Test
    void shouldReturnProsecutionCaseResponseByHearingId() {
        Optional<ProsecutionCaseResponse> prosecutionCaseResponse = getProsecutionCaseResponse();
        List<uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase> prosecutionCases = getProsecutionCases();

        when(hearingRepository.findProsecutionCasesByHearingId(any())).thenReturn(prosecutionCases);
        when(prosecutionCaseJPAMapper.fromJPA(anySet())).thenReturn(prosecutionCaseResponse.get().getProsecutionCases());
        final ProsecutionCaseResponse targetListResponse = hearingService.getProsecutionCaseForHearings(randomUUID());

        assertThat(targetListResponse, isBean(ProsecutionCaseResponse.class)
                .with(t -> t.getProsecutionCases().size(), is(1))
        );

    }

    @Test
    void shouldReturnBothHearings_whenFirstHearingWithProsecutionCase_andSecondHearingWithProsecutionCaseAndCourtApplication() {

        final LocalDate startDateStartOfDay = LocalDate.of(2019, 7, 4);
        final UUID hearingSummaryId = randomUUID();
        final UUID secondHearingSummaryId = randomUUID();
        final UUID CourtApplicationSummaryId = randomUUID();

        final uk.gov.justice.core.courts.Hearing hearingPojo = hearing().withProsecutionCases(Collections.singletonList(ProsecutionCase.prosecutionCase().build())).build();

        final Hearing hearingEntity = HearingTestUtils.buildHearing();
        final Hearing hearingEntityWithCourtApplication = HearingTestUtils.buildHearingWithProsecutionCaseAndApplication(objectToJsonObjectConverter);

        final HearingSummaries.Builder hearingSummariesBuilder = HearingSummaries.hearingSummaries()
                .withId(hearingSummaryId);

        final HearingSummaries.Builder hearingSummariesBuilderWithCourtApplication = HearingSummaries.hearingSummaries()
                .withId(secondHearingSummaryId)
                .withCourtApplicationSummaries(asList(CourtApplicationSummaries.courtApplicationSummaries().withId(CourtApplicationSummaryId).build()));

        final List<Hearing> hearingList = new ArrayList<>();
        hearingList.add(hearingEntity);
        hearingList.add(hearingEntityWithCourtApplication);

        when(hearingRepository.findByUserFilters(startDateStartOfDay, hearingEntity.getJudicialRoles().stream().findFirst().get().getUserId())).thenReturn(hearingList);
        when(hearingJPAMapper.fromJPA(Mockito.any(Hearing.class))).thenReturn(hearingPojo);
        when(getHearingsTransformer.summaryForHearingsForToday(hearingPojo)).thenReturn(hearingSummariesBuilder).thenReturn(hearingSummariesBuilderWithCourtApplication);

        final GetHearings response = hearingService.getHearingsForToday(startDateStartOfDay,
                hearingEntity.getJudicialRoles().stream().findFirst().get().getUserId());

        assertTrue(!response.getHearingSummaries().isEmpty(), "response is empty");
        assertThat(response.getHearingSummaries().size(), is(2));
        assertThat(response.getHearingSummaries().get(0).getId(), is(hearingSummaryId));

        assertThat(response.getHearingSummaries().get(1).getId(), is(secondHearingSummaryId));
        assertThat(response.getHearingSummaries().get(1).getCourtApplicationSummaries().get(0).getId(), is(CourtApplicationSummaryId));
    }

    @Test
    void shouldReturnBothHearings_whenFirstHearingWithProsecutionCase_andSecondHearingWithProsecutionCaseAndWithoutCourtApplication() {

        final LocalDate startDateStartOfDay = LocalDate.of(2019, 7, 4);
        final UUID firstHearingSummaryId = randomUUID();
        final UUID secondHearingSummaryId = randomUUID();

        final uk.gov.justice.core.courts.Hearing hearingPojo = hearing().withProsecutionCases(Collections.singletonList(ProsecutionCase.prosecutionCase().build())).build();

        final Hearing hearingEntity = HearingTestUtils.buildHearing();
        final Hearing hearingEntityWithCourtApplication = HearingTestUtils.buildHearingWithProsecutionCaseAndNoCourtApplication();

        final HearingSummaries.Builder hearingSummariesBuilder = HearingSummaries.hearingSummaries()
                .withId(firstHearingSummaryId);

        final HearingSummaries.Builder hearingSummariesBuilderWithNoCourtApplication = HearingSummaries.hearingSummaries()
                .withId(secondHearingSummaryId)
                .withCourtApplicationSummaries(null);

        final List<Hearing> hearingList = new ArrayList<>();
        hearingList.add(hearingEntity);
        hearingList.add(hearingEntityWithCourtApplication);

        when(hearingRepository.findByUserFilters(startDateStartOfDay, hearingEntity.getJudicialRoles().stream().findFirst().get().getUserId())).thenReturn(hearingList);
        when(hearingJPAMapper.fromJPA(Mockito.any(Hearing.class))).thenReturn(hearingPojo);
        when(getHearingsTransformer.summaryForHearingsForToday(hearingPojo)).thenReturn(hearingSummariesBuilder).thenReturn(hearingSummariesBuilderWithNoCourtApplication);


        final GetHearings response = hearingService.getHearingsForToday(startDateStartOfDay,
                hearingEntity.getJudicialRoles().stream().findFirst().get().getUserId());

        assertTrue(!response.getHearingSummaries().isEmpty(), "response is empty");
        assertThat(response.getHearingSummaries().size(), is(2));
        assertThat(response.getHearingSummaries().get(0).getId(), is(firstHearingSummaryId));

        assertThat(response.getHearingSummaries().get(1).getId(), is(secondHearingSummaryId));
        assertThat(response.getHearingSummaries().get(1).getCourtApplicationSummaries(), is(nullValue()));
    }

    @Test
    void shouldReturnBothHearings_whenFirstHearingWithProsecutionCase_andSecondHearingWithoutProsecutionCaseAndWithCourtApplication() {

        final LocalDate startDateStartOfDay = LocalDate.of(2019, 7, 4);

        final UUID firstHearingSummaryId = randomUUID();
        final UUID secondHearingSummaryId = randomUUID();
        final UUID CourtApplicationSummaryId = randomUUID();

        final uk.gov.justice.core.courts.Hearing hearingPojo = hearing().withProsecutionCases(Collections.singletonList(ProsecutionCase.prosecutionCase().build())).build();

        final Hearing hearingEntity = HearingTestUtils.buildHearing();
        final Hearing hearingEntityWithCourtApplication = HearingTestUtils.buildHearingWithApplication(objectToJsonObjectConverter);

        final HearingSummaries.Builder hearingSummariesBuilder = HearingSummaries.hearingSummaries()
                .withId(firstHearingSummaryId);

        final HearingSummaries.Builder hearingSummariesBuilderWithCourtApplication = HearingSummaries.hearingSummaries()
                .withId(secondHearingSummaryId)
                .withCourtApplicationSummaries(asList(CourtApplicationSummaries.courtApplicationSummaries().withId(CourtApplicationSummaryId).build()));

        final List<Hearing> hearingList = new ArrayList<>();
        hearingList.add(hearingEntity);
        hearingList.add(hearingEntityWithCourtApplication);

        when(hearingRepository.findByUserFilters(startDateStartOfDay, hearingEntity.getJudicialRoles().stream().findFirst().get().getUserId())).thenReturn(hearingList);
        when(hearingJPAMapper.fromJPA(Mockito.any(Hearing.class))).thenReturn(hearingPojo);
        when(getHearingsTransformer.summaryForHearingsForToday(hearingPojo)).thenReturn(hearingSummariesBuilder).thenReturn(hearingSummariesBuilderWithCourtApplication);

        final GetHearings response = hearingService.getHearingsForToday(startDateStartOfDay,
                hearingEntity.getJudicialRoles().stream().findFirst().get().getUserId());

        assertTrue(!response.getHearingSummaries().isEmpty(), "response is empty");
        assertThat(response.getHearingSummaries().size(), is(2));
        assertThat(response.getHearingSummaries().get(0).getId(), is(firstHearingSummaryId));

        assertThat(response.getHearingSummaries().get(1).getId(), is(secondHearingSummaryId));
        assertThat(response.getHearingSummaries().get(1).getCourtApplicationSummaries().get(0).getId(), is(CourtApplicationSummaryId));
    }

    @Test
    void shouldReturnOneHearing_whenFirstHearingWithProsecutionCase_andSecondHearingWithoutProsecutionCaseAndWithoutCourtApplication() {

        final LocalDate startDateStartOfDay = LocalDate.of(2019, 7, 4);

        final uk.gov.justice.core.courts.Hearing hearingPojo = hearing().withProsecutionCases(Collections.singletonList(ProsecutionCase.prosecutionCase().build())).build();
        final UUID firstHearingSummaryId = randomUUID();
        final UUID secondHearingSummaryId = randomUUID();

        final Hearing hearingEntity = HearingTestUtils.buildHearing();
        final Hearing hearingEntityWithCourtApplication = HearingTestUtils.buildHearingWithoutProsecutionCaseAndCourtApplication();

        final HearingSummaries.Builder hearingSummariesBuilder = HearingSummaries.hearingSummaries()
                .withId(firstHearingSummaryId);

        final HearingSummaries.Builder hearingSummariesBuilderWithNoProsecutionCaseAndNoCourtApplication = HearingSummaries.hearingSummaries()
                .withId(secondHearingSummaryId)
                .withCourtApplicationSummaries(null);

        final List<Hearing> hearingList = new ArrayList<>();
        hearingList.add(hearingEntity);
        hearingList.add(hearingEntityWithCourtApplication);

        when(hearingRepository.findByUserFilters(startDateStartOfDay, hearingEntity.getJudicialRoles().stream().findFirst().get().getUserId())).thenReturn(hearingList);
        when(hearingJPAMapper.fromJPA(Mockito.any(Hearing.class))).thenReturn(hearingPojo);
        when(getHearingsTransformer.summaryForHearingsForToday(hearingPojo)).thenReturn(hearingSummariesBuilder).thenReturn(hearingSummariesBuilderWithNoProsecutionCaseAndNoCourtApplication);

        final GetHearings response = hearingService.getHearingsForToday(startDateStartOfDay,
                hearingEntity.getJudicialRoles().stream().findFirst().get().getUserId());

        assertTrue(!response.getHearingSummaries().isEmpty(), "response is empty");
        assertThat(response.getHearingSummaries().size(), is(1));
        assertThat(response.getHearingSummaries().get(0).getId(), is(firstHearingSummaryId));

    }

    @Test
    void shouldGetHearingEventLogCount() {
        when(hearingEventRepository.findEventLogCountByHearingId(any())).thenReturn(2L);
        when(hearingEventRepository.findEventLogCountByHearingIdAndEventDate(any(), any())).thenReturn(1L);

        final JsonObject responsePayload = hearingService.getHearingEventLogCount(randomUUID(), LocalDate.now());

        verify(hearingEventRepository).findEventLogCountByHearingId(any());
        verify(hearingEventRepository).findEventLogCountByHearingIdAndEventDate(any(), any());

        assertThat(responsePayload.toString(),
                CoreMatchers.allOf(hasJsonPath("$.eventLogCountByHearingIdAndDate", is(1)),
                        hasJsonPath("$.eventLogCountByHearingId", is(2))

                ));
    }

    @Test
    void shouldValidateUserPermissionForApplicationTypeAndThrowForbiddenRequestException() throws IOException {
        final UUID hearingId = randomUUID();
        final JsonObject jsonObject = createObjectBuilder()
                .add("hearingId", hearingId.toString()).build();
        final JsonEnvelope jsonEnvelope = envelopeFrom(
                metadataBuilder().withId(randomUUID()).withName("hearing.get.hearing").build(),
                jsonObject);
        final String eventPayloadString = getStringFromResource("court-applications.json");
        Hearing hearing = new Hearing();
        hearing.setCourtApplicationsJson(eventPayloadString);
        when(hearingRepository.findBy(hearingId)).thenReturn(hearing);
        when(courtApplicationsSerializer.courtApplications(anyString()))
                .thenReturn(List.of(courtApplication()
                        .withType(CourtApplicationType.courtApplicationType()
                                .withCode("PL302487").build())
                        .build()));
        final JsonObject responsePayload = createObjectBuilder()
                .add("hasPermission", false)
                .build();
        when(requester.request(any(), any())).thenReturn(Envelope.envelopeFrom(Envelope.metadataBuilder()
                .withName("hearing.get.hearing")
                .withId(randomUUID())
                .build(), responsePayload));
        assertThrows(ForbiddenRequestException.class, () -> hearingService.validateUserPermissionForApplicationType(jsonEnvelope));
    }

    @Test
    void shouldValidateUserPermissionForApplicationTypeIsTrueAndDoNotThrowForbiddenRequestException() throws IOException {
        final UUID hearingId = randomUUID();
        final JsonObject jsonObject = createObjectBuilder()
                .add("hearingId", hearingId.toString()).build();
        final JsonEnvelope jsonEnvelope = envelopeFrom(
                metadataBuilder().withId(randomUUID()).withName("hearing.get.hearing").build(),
                jsonObject);
        final String eventPayloadString = getStringFromResource("court-applications.json");
        Hearing hearing = new Hearing();
        hearing.setCourtApplicationsJson(eventPayloadString);
        when(hearingRepository.findBy(hearingId)).thenReturn(hearing);
        when(courtApplicationsSerializer.courtApplications(anyString()))
                .thenReturn(List.of(courtApplication()
                        .withType(CourtApplicationType.courtApplicationType()
                                .withCode("PL302487").build())
                        .build()));
        final JsonObject responsePayload = createObjectBuilder()
                .add("hasPermission", true)
                .build();
        when(requester.request(any(), any())).thenReturn(Envelope.envelopeFrom(Envelope.metadataBuilder()
                .withName("hearing.get.hearing")
                .withId(randomUUID())
                .build(), responsePayload));
        assertDoesNotThrow(() -> hearingService.validateUserPermissionForApplicationType(jsonEnvelope),
                "User has permission to view manage hearing of this application so not throwing any exception");
    }

    private void assertCurrentCourtStatus(final CurrentCourtStatus actual, final CurrentCourtStatus expected) {
        final Court actualCourt = actual.getCourt();
        final Court expectedCourt = expected.getCourt();
        assertCourt(actualCourt, expectedCourt);
    }

    private void assertCourt(final Court actualCourt, final Court expectedCourt) {
        assertThat(actualCourt.getCourtName(), is(expectedCourt.getCourtName()));
        final List<CourtSite> actualCourtCourtSites = actualCourt.getCourtSites();
        final List<CourtSite> expectedCourtSites = expectedCourt.getCourtSites();
        for (int i = 0; i < expectedCourtSites.size(); i++) {
            final CourtSite actualCourtSite = actualCourtCourtSites.get(i);
            final CourtSite expectedCourtSite = expectedCourtSites.get(i);
            assertThat(actualCourtSite.getCourtSiteName(), is(expectedCourtSite.getCourtSiteName()));
            assertThat(actualCourtSite.getId(), is(expectedCourtSite.getId()));
            assertCourtRooms(actualCourtSite, expectedCourtSite);
        }
    }

    private void assertCourtRooms(final CourtSite actualCourtSite, CourtSite expectedCourtSite) {
        final List<CourtRoom> actualCourtRooms = actualCourtSite.getCourtRooms();
        final List<CourtRoom> expectedCourtRooms = expectedCourtSite.getCourtRooms();
        for (int i = 0; i < expectedCourtRooms.size(); i++) {
            final CourtRoom actualCourtRoom = actualCourtRooms.get(i);
            final CourtRoom expectedCourtRoom = expectedCourtRooms.get(i);
            assertThat(actualCourtRoom.getCourtRoomName(), is(expectedCourtRoom.getCourtRoomName()));
            assertThat(actualCourtRoom.getCourtRoomId(), is(expectedCourtRoom.getCourtRoomId()));
            assertCourtCases(actualCourtRoom, expectedCourtRoom);
        }
    }

    private void assertCourtCases(final CourtRoom actualCourtRoom, final CourtRoom expectedCourtRoom) {
        final List<CaseDetail> actualCaseDetails = actualCourtRoom.getCases().getCasesDetails();
        final List<CaseDetail> expectedCaseDetails = expectedCourtRoom.getCases().getCasesDetails();
        for (int i = 0; i < expectedCaseDetails.size(); i++) {
            final CaseDetail actualCaseDetail = actualCaseDetails.get(i);
            final CaseDetail expectedCaseDetail = expectedCaseDetails.get(i);
            assertThat(actualCaseDetail.getCaseType(), is(expectedCaseDetail.getCaseType()));
            assertThat(actualCaseDetail.getCppUrn(), is(expectedCaseDetail.getCppUrn()));
            assertThat(actualCaseDetail.getHearingType(), is(expectedCaseDetail.getHearingType()));
            assertThat(actualCaseDetail.getCaseNumber(), is(expectedCaseDetail.getCaseNumber()));
            assertThat(actualCaseDetail.getActivecase(), is(expectedCaseDetail.getActivecase()));
            assertThat(actualCaseDetail.getDefenceCounsel(), is(expectedCaseDetail.getDefenceCounsel()));
            assertThat(actualCaseDetail.getNotBeforeTime(), is(expectedCaseDetail.getNotBeforeTime()));
            assertThat(actualCaseDetail.getHearingEvent(), is(expectedCaseDetail.getHearingEvent()));
            assertThat(actualCaseDetail.getLinkedCaseIds(), is(expectedCaseDetail.getLinkedCaseIds()));
            assertThat(actualCaseDetail.getDefendants(), is(expectedCaseDetail.getDefendants()));
        }
    }

    private Document buildDocument() {

        final Document document = new Document();
        document.setStartDate(LocalDate.of(2018, Month.JANUARY, 1));
        document.setId(randomUUID());
        document.setSubscriptions(asList(buildSubscription(), buildSubscription()));

        return document;
    }

    private uk.gov.moj.cpp.hearing.persist.entity.not.Subscription buildSubscription() {

        final uk.gov.moj.cpp.hearing.persist.entity.not.Subscription subscription = new uk.gov.moj.cpp.hearing.persist.entity.not.Subscription();
        subscription.setId(randomUUID());
        subscription.setChannel(STRING.next());
        subscription.setDestination(STRING.next());

        final Map<String, String> properties = new HashMap<>();
        properties.put(STRING.next(), STRING.next());
        properties.put(STRING.next(), STRING.next());
        properties.put(STRING.next(), STRING.next());
        subscription.setChannelProperties(properties);

        subscription.setUserGroups(asList(STRING.next(), STRING.next()));
        subscription.setNowTypeIds(asList(randomUUID(), randomUUID()));
        subscription.setCourtCentreIds(asList(randomUUID(), randomUUID()));

        return subscription;
    }

    private CrackedIneffectiveVacatedTrialTypes buildCrackedIneffectiveVacatedTrialTypes(final UUID trialTypeId) {
        final List<CrackedIneffectiveVacatedTrialType> trialList = new ArrayList<>();
        trialList.add(new CrackedIneffectiveVacatedTrialType(trialTypeId, "code", "InEffective", "", "fullDescription", null));

        return new CrackedIneffectiveVacatedTrialTypes().setCrackedIneffectiveVacatedTrialTypes(trialList);
    }

    private CrackedIneffectiveVacatedTrialTypes buildVacatedTrialTypes(final UUID vacatedTrialReasonId) {
        final List<CrackedIneffectiveVacatedTrialType> trialList = new ArrayList<>();
        trialList.add(new CrackedIneffectiveVacatedTrialType(vacatedTrialReasonId, "code", "Vacated", "", "fullDescription", null));

        return new CrackedIneffectiveVacatedTrialTypes().setCrackedIneffectiveVacatedTrialTypes(trialList);
    }

    private CurrentCourtStatus getCurrentCourtStatusWithMultipleCases(uk.gov.justice.core.courts.HearingEvent hearingEvent) {
        return currentCourtStatus()
                .withCourt(court()
                        .withCourtName("testCourtName")
                        .withCourtSites(Arrays.asList(courtSite()
                                .withId(randomUUID())
                                .withCourtSiteName("testCourtSiteName")
                                .withCourtRooms(Arrays.asList(courtRoom()
                                        .withCourtRoomName("courtRoomName")
                                        .withHearingEvent(hearingEvent)
                                        .withCases(cases().withCasesDetails(Arrays.asList(caseDetail2(), caseDetail3()))
                                                .build())
                                        .build()))
                                .build()))
                        .build()).build();
    }

    private CaseDetail caseDetail2() {
        return caseDetail()
                .withActivecase(valueOf(0))
                .withCaseNumber("1")
                .withCaseType("caseType")
                .withCppUrn("234")
                .withHearingType("hearingType")
                .withDefendants(Arrays.asList(defendant().withFirstName("Alexander").withMiddleName("de").withLastName("Jong").build()))
                .withJudgeName("Mr Lampard")
                .withNotBeforeTime("2020-02-09T15:00Z[UTC]")
                .build();
    }

    private void setUpTargets(final UUID hearingId, final UUID offenceId, final UUID defendantId, final UUID resultLineId, final Level level, final LocalDate orderedDate, final List<Prompt> prompts, final UUID resultDefinitionId, final LocalDate sharedDate, final LocalDate hearingDate, final String shortCode) {
        Target target = new Target();
        target.setResultLines(asSet(new uk.gov.moj.cpp.hearing.persist.entity.ha.ResultLine()));
        target.setOffenceId(offenceId);
        target.setDefendantId(defendantId);
        target.setResultLinesJson("{}");
        List<Target> targetList = singletonList(target);

        uk.gov.justice.core.courts.ResultLine2 resultLine = uk.gov.justice.core.courts.ResultLine2.resultLine2()
                .withResultLineId(resultLineId)
                .withOffenceId(offenceId)
                .withDefendantId(defendantId)
                .withLevel(level)
                .withOrderedDate(orderedDate)
                .withPrompts(prompts)
                .withResultDefinitionId(resultDefinitionId)
                .withSharedDate(sharedDate)
                .withIsDeleted(false)
                .withShortCode(shortCode)
                .withCategory("I")
                .withAutoPopulateBooleanResult(randomUUID())
                .withDisabled(true)
                .withNonStandaloneAncillaryResult(false)
                .build();
        when(hearingRepository.findTargetsByFilters(hearingId, hearingDate.toString()))
                .thenReturn(targetList);
        targetList.forEach(t -> when(resultLineJPAMapper.fromJPA2(anyString())).thenReturn(singletonList(resultLine)));
    }

    private CaseDetail caseDetail3() {
        return caseDetail()
                .withActivecase(valueOf(1))
                .withCaseNumber("1")
                .withCaseType("caseType")
                .withCppUrn("235")
                .withHearingType("hearingType")
                .withDefendants(Arrays.asList(defendant().withFirstName("Alexander").withMiddleName("de").withLastName("Jong").build()))
                .withJudgeName("Mr Lampard")
                .withNotBeforeTime("2020-02-09T15:00Z[UTC]")
                .build();
    }

    private Set<uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase> createProsecutionCases() {
        final uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase prosecutionCase = new uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase();
        final Defendant defendant = new Defendant();
        final Set<Defendant> defendants = asSet(defendant);
        prosecutionCase.setDefendants(defendants);
        return asSet(prosecutionCase);
    }

    private HearingDay plusTime(HearingDay hearingDay, long hour) {
        hearingDay.setSittingDay(hearingDay.getSittingDay().plusHours(hour));
        return hearingDay;
    }

    private Optional<ProsecutionCaseResponse> getProsecutionCaseResponse() {
        Address address = Address.address().withAddress1("addr1").withAddress2("addr2").withAddress3("addr3").
                withAddress4("addr4").withPostcode("AA1 1AA").build();

        List<ProsecutionCase> prosecutionCases = new ArrayList<ProsecutionCase>();
        final ProsecutionCase prosecutionCase = ProsecutionCase.prosecutionCase()
                .withDefendants(Arrays.asList(uk.gov.justice.core.courts.Defendant.defendant()
                        .withId(randomUUID())
                        .withPersonDefendant(PersonDefendant.personDefendant()
                                .withArrestSummonsNumber("")
                                .withPersonDetails(Person.person()
                                        .withAddress(address)
                                        .withDateOfBirth(toDate("12/11/1978"))
                                        .withFirstName("First Name")
                                        .withGender(Gender.MALE)
                                        .withLastName("Last Name").build())
                                .withEmployerOrganisation(Organisation.organisation()
                                        .withName("").build()).build()).build())).build();

        prosecutionCases.add(prosecutionCase);

        Optional<ProsecutionCaseResponse> prosecutionCaseResponse = Optional.of(new ProsecutionCaseResponse());
        prosecutionCaseResponse.get().setProsecutionCases(prosecutionCases);
        return prosecutionCaseResponse;
    }

    private List<uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase> getProsecutionCases() {
        uk.gov.moj.cpp.hearing.persist.entity.ha.Address address = new uk.gov.moj.cpp.hearing.persist.entity.ha.Address();
        address.setAddress1("addr1");
        address.setAddress2("addr2");
        address.setAddress4("addr3");
        address.setAddress4("addr4");
        address.setPostCode("AA1 1AA");
        uk.gov.moj.cpp.hearing.persist.entity.ha.Person person = new uk.gov.moj.cpp.hearing.persist.entity.ha.Person();
        person.setAddress(address);
        person.setDateOfBirth(toDate("12/11/1978"));
        person.setFirstName("First Name");
        person.setGender(Gender.MALE);
        person.setLastName("Last Name");

        uk.gov.moj.cpp.hearing.persist.entity.ha.Organisation organisation = new uk.gov.moj.cpp.hearing.persist.entity.ha.Organisation();
        organisation.setId(randomUUID());
        organisation.setName("");

        uk.gov.moj.cpp.hearing.persist.entity.ha.PersonDefendant personDefendant = new uk.gov.moj.cpp.hearing.persist.entity.ha.PersonDefendant();
        personDefendant.setArrestSummonsNumber("");
        personDefendant.setPersonDetails(person);
        personDefendant.setEmployerOrganisation(organisation);

        uk.gov.moj.cpp.hearing.persist.entity.ha.Defendant defendant = new Defendant();
        HearingSnapshotKey hearingSnapshotKey = new HearingSnapshotKey();
        hearingSnapshotKey.setHearingId(randomUUID());
        hearingSnapshotKey.setId(randomUUID());
        defendant.setId(hearingSnapshotKey);
        defendant.setPersonDefendant(personDefendant);

        Set<Defendant> defendants = new HashSet<>();
        defendants.add(defendant);

        List<uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase> prosecutionCases = new ArrayList<uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase>();

        final uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase prosecutionCase = new uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase();
        prosecutionCase.setId(new HearingSnapshotKey(randomUUID(), hearingSnapshotKey.getHearingId()));
        prosecutionCase.setDefendants(defendants);
        prosecutionCases.add(prosecutionCase);

        return prosecutionCases;
    }

    private LocalDate toDate(String strDate) {
        return LocalDate.parse(strDate, dateTimeFormatter);
    }

    // ── getHearingsForCheckIn ───────────────────────────────────────────────

    @Test
    void getHearingsForCheckIn_shouldReturnEmptyWhenDateIsNull() {
        final GetHearings result = hearingService.getHearingsForCheckIn(null, randomUUID(), null, emptyList(), false);

        assertNull(result.getHearingSummaries());
    }

    @Test
    void getHearingsForCheckIn_shouldReturnEmptyWhenCourtCentreIdIsNull() {
        final GetHearings result = hearingService.getHearingsForCheckIn(LocalDate.now(), null, null, emptyList(), false);

        assertNull(result.getHearingSummaries());
    }

    @Test
    void getHearingsForCheckIn_shouldReturnEmptyWhenNoHearingsFound() {
        final LocalDate date = START_DATE_1.toLocalDate();
        final UUID courtCentreId = randomUUID();
        when(hearingRepository.findHearings(date, courtCentreId)).thenReturn(emptyList());

        final GetHearings result = hearingService.getHearingsForCheckIn(date, courtCentreId, null, emptyList(), false);

        assertNull(result.getHearingSummaries());
    }

    @Test
    void getHearingsForCheckIn_shouldQueryByRoomIdWhenRoomIdProvided() {
        final LocalDate date = START_DATE_1.toLocalDate();
        final Hearing hearingEntity = buildHearing();
        final UUID courtCentreId = hearingEntity.getCourtCentre().getId();
        final UUID roomId = hearingEntity.getCourtCentre().getRoomId();

        when(hearingRepository.findByFilters(date, courtCentreId, roomId)).thenReturn(asList(hearingEntity));

        final uk.gov.justice.core.courts.Hearing hearingPojo = uk.gov.justice.core.courts.Hearing.hearing()
                .withProsecutionCases(singletonList(ProsecutionCase.prosecutionCase().build()))
                .build();
        final UUID summaryId = randomUUID();
        final HearingSummaries.Builder builder = HearingSummaries.hearingSummaries().withId(summaryId);
        when(hearingJPAMapper.fromJPA(hearingEntity)).thenReturn(hearingPojo);
        when(getHearingsTransformer.summaryForCheckIn(hearingPojo)).thenReturn(builder);

        final GetHearings result = hearingService.getHearingsForCheckIn(date, courtCentreId, roomId, emptyList(), false);

        assertThat(result.getHearingSummaries(), hasSize(1));
        assertThat(result.getHearingSummaries().get(0).getId(), is(summaryId));
    }

    @Test
    void getHearingsForCheckIn_shouldQueryWithoutRoomIdWhenRoomIdIsNull() {
        final LocalDate date = START_DATE_1.toLocalDate();
        final Hearing hearingEntity = buildHearing();
        final UUID courtCentreId = hearingEntity.getCourtCentre().getId();

        when(hearingRepository.findHearings(date, courtCentreId)).thenReturn(asList(hearingEntity));

        final uk.gov.justice.core.courts.Hearing hearingPojo = uk.gov.justice.core.courts.Hearing.hearing()
                .withProsecutionCases(singletonList(ProsecutionCase.prosecutionCase().build()))
                .build();
        final UUID summaryId = randomUUID();
        final HearingSummaries.Builder builder = HearingSummaries.hearingSummaries().withId(summaryId);
        when(hearingJPAMapper.fromJPA(hearingEntity)).thenReturn(hearingPojo);
        when(getHearingsTransformer.summaryForCheckIn(hearingPojo)).thenReturn(builder);

        final GetHearings result = hearingService.getHearingsForCheckIn(date, courtCentreId, null, emptyList(), false);

        assertThat(result.getHearingSummaries(), hasSize(1));
        assertThat(result.getHearingSummaries().get(0).getId(), is(summaryId));
    }

    @Test
    void getHearingsForCheckIn_shouldFilterHearingsForDDJorRecorder() {
        final LocalDate date = START_DATE_1.toLocalDate();
        final Hearing hearingEntity = buildHearing();
        final UUID courtCentreId = hearingEntity.getCourtCentre().getId();
        final List<UUID> accessibleIds = asList(randomUUID());

        when(hearingRepository.findHearings(date, courtCentreId)).thenReturn(asList(hearingEntity));
        when(filterHearingsBasedOnPermissions.filterHearings(asList(hearingEntity), accessibleIds))
                .thenReturn(emptyList());

        final GetHearings result = hearingService.getHearingsForCheckIn(date, courtCentreId, null, accessibleIds, true);

        assertNull(result.getHearingSummaries());
        verify(filterHearingsBasedOnPermissions).filterHearings(asList(hearingEntity), accessibleIds);
    }

    @Test
    void getHearingsForCheckIn_shouldExcludeHearingsWithNoProsecutionCasesAndNoCourtApplications() {
        final LocalDate date = START_DATE_1.toLocalDate();
        final Hearing hearingEntity = buildHearing();
        final UUID courtCentreId = hearingEntity.getCourtCentre().getId();

        when(hearingRepository.findHearings(date, courtCentreId)).thenReturn(asList(hearingEntity));

        // hearing with no prosecution cases and no court applications — should be filtered out
        final uk.gov.justice.core.courts.Hearing hearingPojo = uk.gov.justice.core.courts.Hearing.hearing()
                .withProsecutionCases(null)
                .withCourtApplications(null)
                .build();
        when(hearingJPAMapper.fromJPA(hearingEntity)).thenReturn(hearingPojo);

        final GetHearings result = hearingService.getHearingsForCheckIn(date, courtCentreId, null, emptyList(), false);

        assertThat(result.getHearingSummaries(), is(empty()));
        verify(getHearingsTransformer, never()).summaryForCheckIn(any());
    }

    // CAD-1609: an application hearing whose case has no active offences carries no
    // prosecutionCases at all — it must still surface for check-in via its courtApplications.
    @Test
    void getHearingsForCheckIn_shouldIncludeHearingWithCourtApplicationButNoProsecutionCases() {
        final LocalDate date = START_DATE_1.toLocalDate();
        final Hearing hearingEntity = buildHearing();
        final UUID courtCentreId = hearingEntity.getCourtCentre().getId();
        final UUID applicationId = randomUUID();
        final UUID summaryId = randomUUID();

        when(hearingRepository.findHearings(date, courtCentreId)).thenReturn(asList(hearingEntity));

        final uk.gov.justice.core.courts.Hearing hearingPojo = uk.gov.justice.core.courts.Hearing.hearing()
                .withProsecutionCases(null)
                .withCourtApplications(singletonList(courtApplication().withId(applicationId).build()))
                .build();
        when(hearingJPAMapper.fromJPA(hearingEntity)).thenReturn(hearingPojo);
        when(getHearingsTransformer.summaryForCheckIn(hearingPojo))
                .thenReturn(HearingSummaries.hearingSummaries().withId(summaryId));

        final GetHearings result = hearingService.getHearingsForCheckIn(date, courtCentreId, null, emptyList(), false);

        assertThat(result.getHearingSummaries(), hasSize(1));
        assertThat(result.getHearingSummaries().get(0).getId(), is(summaryId));
        verify(getHearingsTransformer).summaryForCheckIn(hearingPojo);
    }

    // CAD-1609: INACTIVE cases referenced only by a court application have no ha_case row for
    // this hearing — check-in must pull them in from other hearings' ha_case rows.
    @Test
    void getHearingsForCheckIn_shouldAddInactiveApplicationCaseNotPresentOnHearing() {
        final LocalDate date = START_DATE_1.toLocalDate();
        final Hearing hearingEntity = buildHearing();
        final UUID courtCentreId = hearingEntity.getCourtCentre().getId();
        final UUID inactiveCaseId = randomUUID();
        final uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase caseEntity = caseEntity(inactiveCaseId);
        final UUID offenceId = randomUUID();
        final ProsecutionCase mappedCase = caseWithDefendants(inactiveCaseId, defendantWithOffences(offenceId));

        when(hearingRepository.findHearings(date, courtCentreId)).thenReturn(asList(hearingEntity));
        final uk.gov.justice.core.courts.Hearing hearingPojo = uk.gov.justice.core.courts.Hearing.hearing()
                .withProsecutionCases(null)
                .withCourtApplications(singletonList(applicationWithCases(inactiveCaseWithOffences(inactiveCaseId, offenceId))))
                .build();
        when(hearingJPAMapper.fromJPA(hearingEntity)).thenReturn(hearingPojo);
        when(prosecutionCaseRepository.findByCaseIds(Set.of(inactiveCaseId))).thenReturn(singletonList(caseEntity));
        when(prosecutionCaseJPAMapper.fromJPA(Set.of(caseEntity))).thenReturn(singletonList(mappedCase));
        final ArgumentCaptor<uk.gov.justice.core.courts.Hearing> captor = ArgumentCaptor.forClass(uk.gov.justice.core.courts.Hearing.class);
        when(getHearingsTransformer.summaryForCheckIn(captor.capture()))
                .thenReturn(HearingSummaries.hearingSummaries().withId(randomUUID()));

        final GetHearings result = hearingService.getHearingsForCheckIn(date, courtCentreId, null, emptyList(), false);

        assertThat(result.getHearingSummaries(), hasSize(1));
        assertThat(captor.getValue().getProsecutionCases(), is(singletonList(mappedCase)));
        assertThat(captor.getValue().getCourtApplications(), is(hearingPojo.getCourtApplications()));
    }

    @Test
    void getHearingsForCheckIn_shouldKeepExistingCasesAndAppendInactiveApplicationCase() {
        final LocalDate date = START_DATE_1.toLocalDate();
        final Hearing hearingEntity = buildHearing();
        final UUID courtCentreId = hearingEntity.getCourtCentre().getId();
        final UUID inactiveCaseId = randomUUID();
        final ProsecutionCase existingCase = ProsecutionCase.prosecutionCase().withId(randomUUID()).build();
        final uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase caseEntity = caseEntity(inactiveCaseId);
        final UUID offenceId = randomUUID();
        final ProsecutionCase mappedCase = caseWithDefendants(inactiveCaseId, defendantWithOffences(offenceId));

        when(hearingRepository.findHearings(date, courtCentreId)).thenReturn(asList(hearingEntity));
        final uk.gov.justice.core.courts.Hearing hearingPojo = uk.gov.justice.core.courts.Hearing.hearing()
                .withProsecutionCases(singletonList(existingCase))
                .withCourtApplications(singletonList(applicationWithCases(inactiveCaseWithOffences(inactiveCaseId, offenceId))))
                .build();
        when(hearingJPAMapper.fromJPA(hearingEntity)).thenReturn(hearingPojo);
        when(prosecutionCaseRepository.findByCaseIds(Set.of(inactiveCaseId))).thenReturn(singletonList(caseEntity));
        when(prosecutionCaseJPAMapper.fromJPA(Set.of(caseEntity))).thenReturn(singletonList(mappedCase));
        final ArgumentCaptor<uk.gov.justice.core.courts.Hearing> captor = ArgumentCaptor.forClass(uk.gov.justice.core.courts.Hearing.class);
        when(getHearingsTransformer.summaryForCheckIn(captor.capture()))
                .thenReturn(HearingSummaries.hearingSummaries().withId(randomUUID()));

        hearingService.getHearingsForCheckIn(date, courtCentreId, null, emptyList(), false);

        assertThat(captor.getValue().getProsecutionCases(), is(asList(existingCase, mappedCase)));
    }

    @Test
    void getHearingsForCheckIn_shouldNotLookUpInactiveCaseAlreadyOnHearing() {
        final LocalDate date = START_DATE_1.toLocalDate();
        final Hearing hearingEntity = buildHearing();
        final UUID courtCentreId = hearingEntity.getCourtCentre().getId();
        final UUID caseId = randomUUID();

        when(hearingRepository.findHearings(date, courtCentreId)).thenReturn(asList(hearingEntity));
        final uk.gov.justice.core.courts.Hearing hearingPojo = uk.gov.justice.core.courts.Hearing.hearing()
                .withProsecutionCases(singletonList(ProsecutionCase.prosecutionCase().withId(caseId).build()))
                .withCourtApplications(singletonList(applicationWithCases(inactiveCase(caseId))))
                .build();
        when(hearingJPAMapper.fromJPA(hearingEntity)).thenReturn(hearingPojo);
        when(getHearingsTransformer.summaryForCheckIn(hearingPojo))
                .thenReturn(HearingSummaries.hearingSummaries().withId(randomUUID()));

        hearingService.getHearingsForCheckIn(date, courtCentreId, null, emptyList(), false);

        verify(prosecutionCaseRepository, never()).findByCaseIds(any());
        verify(getHearingsTransformer).summaryForCheckIn(hearingPojo);
    }

    // CAD-2010 D13: a linked case is eligible whenever progression left it off the hearing, whatever its status
    @Test
    void getHearingsForCheckIn_shouldLookUpLinkedCasesNotOnTheHearingWhateverTheirStatus() {
        final LocalDate date = START_DATE_1.toLocalDate();
        final Hearing hearingEntity = buildHearing();
        final UUID courtCentreId = hearingEntity.getCourtCentre().getId();
        final UUID activeCaseId = randomUUID();
        final UUID noStatusCaseId = randomUUID();

        when(hearingRepository.findHearings(date, courtCentreId)).thenReturn(asList(hearingEntity));
        final uk.gov.justice.core.courts.Hearing hearingPojo = uk.gov.justice.core.courts.Hearing.hearing()
                .withCourtApplications(singletonList(applicationWithCases(
                        applicationCase(activeCaseId, "ACTIVE"),
                        applicationCase(noStatusCaseId, null),
                        applicationCase(null, "INACTIVE"))))
                .build();
        when(hearingJPAMapper.fromJPA(hearingEntity)).thenReturn(hearingPojo);
        when(prosecutionCaseRepository.findByCaseIds(Set.of(activeCaseId, noStatusCaseId))).thenReturn(emptyList());
        when(getHearingsTransformer.summaryForCheckIn(hearingPojo))
                .thenReturn(HearingSummaries.hearingSummaries().withId(randomUUID()));

        final GetHearings result = hearingService.getHearingsForCheckIn(date, courtCentreId, null, emptyList(), false);

        assertThat(result.getHearingSummaries(), hasSize(1));
        verify(prosecutionCaseRepository).findByCaseIds(Set.of(activeCaseId, noStatusCaseId));
    }

    @Test
    void getHearingsForCheckIn_shouldMatchInactiveStatusIgnoringCase() {
        final LocalDate date = START_DATE_1.toLocalDate();
        final Hearing hearingEntity = buildHearing();
        final UUID courtCentreId = hearingEntity.getCourtCentre().getId();
        final UUID caseId = randomUUID();

        when(hearingRepository.findHearings(date, courtCentreId)).thenReturn(asList(hearingEntity));
        when(hearingJPAMapper.fromJPA(hearingEntity)).thenReturn(uk.gov.justice.core.courts.Hearing.hearing()
                .withCourtApplications(singletonList(applicationWithCases(applicationCase(caseId, "inactive"))))
                .build());
        when(prosecutionCaseRepository.findByCaseIds(Set.of(caseId))).thenReturn(emptyList());
        when(getHearingsTransformer.summaryForCheckIn(any()))
                .thenReturn(HearingSummaries.hearingSummaries().withId(randomUUID()));

        hearingService.getHearingsForCheckIn(date, courtCentreId, null, emptyList(), false);

        verify(prosecutionCaseRepository).findByCaseIds(Set.of(caseId));
    }

    @Test
    void getHearingsForCheckIn_shouldLeaveHearingUnchangedWhenInactiveCaseNotFound() {
        final LocalDate date = START_DATE_1.toLocalDate();
        final Hearing hearingEntity = buildHearing();
        final UUID courtCentreId = hearingEntity.getCourtCentre().getId();
        final UUID caseId = randomUUID();

        when(hearingRepository.findHearings(date, courtCentreId)).thenReturn(asList(hearingEntity));
        final uk.gov.justice.core.courts.Hearing hearingPojo = uk.gov.justice.core.courts.Hearing.hearing()
                .withCourtApplications(singletonList(applicationWithCases(inactiveCase(caseId))))
                .build();
        when(hearingJPAMapper.fromJPA(hearingEntity)).thenReturn(hearingPojo);
        when(prosecutionCaseRepository.findByCaseIds(Set.of(caseId))).thenReturn(emptyList());
        when(getHearingsTransformer.summaryForCheckIn(hearingPojo))
                .thenReturn(HearingSummaries.hearingSummaries().withId(randomUUID()));

        final GetHearings result = hearingService.getHearingsForCheckIn(date, courtCentreId, null, emptyList(), false);

        assertThat(result.getHearingSummaries(), hasSize(1));
        verify(prosecutionCaseJPAMapper, never()).fromJPA(anySet());
        verify(getHearingsTransformer).summaryForCheckIn(hearingPojo);
    }

    @Test
    void getHearingsForCheckIn_shouldKeepFirstRowWhenInactiveCaseExistsUnderSeveralHearings() {
        final LocalDate date = START_DATE_1.toLocalDate();
        final Hearing hearingEntity = buildHearing();
        final UUID courtCentreId = hearingEntity.getCourtCentre().getId();
        final UUID caseId = randomUUID();
        // repository returns the most recent hearing's row first (ordered by sitting day desc)
        final uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase latest = caseEntity(caseId);
        final uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase older = caseEntity(caseId);
        final UUID offenceId = randomUUID();
        final ProsecutionCase mappedCase = caseWithDefendants(caseId, defendantWithOffences(offenceId));

        when(hearingRepository.findHearings(date, courtCentreId)).thenReturn(asList(hearingEntity));
        when(hearingJPAMapper.fromJPA(hearingEntity)).thenReturn(uk.gov.justice.core.courts.Hearing.hearing()
                .withCourtApplications(singletonList(applicationWithCases(inactiveCaseWithOffences(caseId, offenceId))))
                .build());
        when(prosecutionCaseRepository.findByCaseIds(Set.of(caseId))).thenReturn(asList(latest, older));
        when(prosecutionCaseJPAMapper.fromJPA(Set.of(latest))).thenReturn(singletonList(mappedCase));
        final ArgumentCaptor<uk.gov.justice.core.courts.Hearing> captor = ArgumentCaptor.forClass(uk.gov.justice.core.courts.Hearing.class);
        when(getHearingsTransformer.summaryForCheckIn(captor.capture()))
                .thenReturn(HearingSummaries.hearingSummaries().withId(randomUUID()));

        hearingService.getHearingsForCheckIn(date, courtCentreId, null, emptyList(), false);

        assertThat(captor.getValue().getProsecutionCases(), hasSize(1));
        verify(prosecutionCaseJPAMapper).fromJPA(Set.of(latest));
    }

    @Test
    void getHearingsForCheckIn_shouldLookUpDistinctInactiveCasesAcrossMultipleApplications() {
        final LocalDate date = START_DATE_1.toLocalDate();
        final Hearing hearingEntity = buildHearing();
        final UUID courtCentreId = hearingEntity.getCourtCentre().getId();
        final UUID caseId1 = randomUUID();
        final UUID caseId2 = randomUUID();
        final uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase entity1 = caseEntity(caseId1);
        final uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase entity2 = caseEntity(caseId2);
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();
        final List<ProsecutionCase> mapped = asList(
                caseWithDefendants(caseId1, defendantWithOffences(offenceId1)),
                caseWithDefendants(caseId2, defendantWithOffences(offenceId2)));

        when(hearingRepository.findHearings(date, courtCentreId)).thenReturn(asList(hearingEntity));
        when(hearingJPAMapper.fromJPA(hearingEntity)).thenReturn(uk.gov.justice.core.courts.Hearing.hearing()
                .withCourtApplications(asList(
                        applicationWithCases(inactiveCaseWithOffences(caseId1, offenceId1), inactiveCaseWithOffences(caseId2, offenceId2)),
                        applicationWithCases(inactiveCaseWithOffences(caseId1, offenceId1))))
                .build());
        when(prosecutionCaseRepository.findByCaseIds(Set.of(caseId1, caseId2))).thenReturn(asList(entity1, entity2));
        when(prosecutionCaseJPAMapper.fromJPA(Set.of(entity1, entity2))).thenReturn(mapped);
        final ArgumentCaptor<uk.gov.justice.core.courts.Hearing> captor = ArgumentCaptor.forClass(uk.gov.justice.core.courts.Hearing.class);
        when(getHearingsTransformer.summaryForCheckIn(captor.capture()))
                .thenReturn(HearingSummaries.hearingSummaries().withId(randomUUID()));

        hearingService.getHearingsForCheckIn(date, courtCentreId, null, emptyList(), false);

        assertThat(captor.getValue().getProsecutionCases(), is(mapped));
    }

    @Test
    void getHearingsForCheckIn_shouldNotEnrichHearingWithoutCourtApplications() {
        final LocalDate date = START_DATE_1.toLocalDate();
        final Hearing hearingEntity = buildHearing();
        final UUID courtCentreId = hearingEntity.getCourtCentre().getId();

        when(hearingRepository.findHearings(date, courtCentreId)).thenReturn(asList(hearingEntity));
        final uk.gov.justice.core.courts.Hearing hearingPojo = uk.gov.justice.core.courts.Hearing.hearing()
                .withProsecutionCases(singletonList(ProsecutionCase.prosecutionCase().withId(randomUUID()).build()))
                .build();
        when(hearingJPAMapper.fromJPA(hearingEntity)).thenReturn(hearingPojo);
        when(getHearingsTransformer.summaryForCheckIn(hearingPojo))
                .thenReturn(HearingSummaries.hearingSummaries().withId(randomUUID()));

        hearingService.getHearingsForCheckIn(date, courtCentreId, null, emptyList(), false);

        verifyNoInteractions(prosecutionCaseRepository);
    }

    @Test
    void getHearingsForCheckIn_shouldKeepOnlyDefendantsWithOffenceInApplicationCase() {
        final UUID caseId = randomUUID();
        final UUID matchingOffenceId = randomUUID();
        final uk.gov.justice.core.courts.Defendant matching = defendantWithOffences(matchingOffenceId);
        final List<ProsecutionCase> cases = checkInInactiveCase(caseId,
                singletonList(applicationWithCases(inactiveCaseWithOffences(caseId, matchingOffenceId))),
                caseWithDefendants(caseId, matching, defendantWithOffences(randomUUID()), defendantWithOffences(randomUUID())));

        assertThat(cases, hasSize(1));
        assertThat(cases.get(0).getDefendants(), is(singletonList(matching)));
    }

    @Test
    void getHearingsForCheckIn_shouldKeepDefendantWhenOneOfSeveralOffencesMatches() {
        final UUID caseId = randomUUID();
        final UUID matchingOffenceId = randomUUID();
        final uk.gov.justice.core.courts.Defendant matching = defendantWithOffences(randomUUID(), matchingOffenceId);
        final List<ProsecutionCase> cases = checkInInactiveCase(caseId,
                singletonList(applicationWithCases(inactiveCaseWithOffences(caseId, matchingOffenceId))),
                caseWithDefendants(caseId, matching, defendantWithOffences(randomUUID())));

        assertThat(cases.get(0).getDefendants(), is(singletonList(matching)));
        assertThat(cases.get(0).getDefendants().get(0).getOffences(), hasSize(2));
    }

    @Test
    void getHearingsForCheckIn_shouldDropCaseWhenApplicationCaseHasNoOffences() {
        final UUID caseId = randomUUID();
        final List<ProsecutionCase> cases = checkInInactiveCase(caseId,
                singletonList(applicationWithCases(inactiveCase(caseId))),
                caseWithDefendants(caseId, defendantWithOffences(randomUUID()), defendantWithOffences(randomUUID())));

        assertThat(cases, hasSize(0));
    }

    @Test
    void getHearingsForCheckIn_shouldRemoveDefendantsWithoutOffences() {
        final UUID caseId = randomUUID();
        final UUID offenceId = randomUUID();
        final uk.gov.justice.core.courts.Defendant noOffences = uk.gov.justice.core.courts.Defendant.defendant()
                .withId(randomUUID()).build();
        final uk.gov.justice.core.courts.Defendant matching = defendantWithOffences(offenceId);
        final List<ProsecutionCase> cases = checkInInactiveCase(caseId,
                singletonList(applicationWithCases(inactiveCaseWithOffences(caseId, offenceId))),
                caseWithDefendants(caseId, noOffences, matching));

        assertThat(cases.get(0).getDefendants(), is(singletonList(matching)));
    }

    // CAD-2010 D13: offences listed on an ACTIVE link of a case left off the hearing also select its defendants
    @Test
    void getHearingsForCheckIn_shouldUseOffencesOfActiveApplicationCasesLeftOffTheHearing() {
        final UUID caseId = randomUUID();
        final UUID offenceId = randomUUID();
        final CourtApplicationCase activeCase = CourtApplicationCase.courtApplicationCase()
                .withProsecutionCaseId(caseId).withCaseStatus("ACTIVE")
                .withOffences(singletonList(uk.gov.justice.core.courts.Offence.offence().withId(offenceId).build())).build();
        final uk.gov.justice.core.courts.Defendant defendant = defendantWithOffences(offenceId);
        final List<ProsecutionCase> cases = checkInInactiveCase(caseId,
                singletonList(applicationWithCases(inactiveCase(caseId), activeCase)),
                caseWithDefendants(caseId, defendant));

        assertThat(cases, hasSize(1));
        assertThat(cases.get(0).getDefendants(), is(singletonList(defendant)));
    }

    // CAD-1609: all of D1's application offences concluded while D2 keeps the case ACTIVE —
    // progression sends the hearing with no case, so check-in must still pull it in.
    @Test
    void getHearingsForCheckIn_shouldAddActiveApplicationCaseWhenAllItsOffencesAreConcluded() {
        final UUID caseId = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();
        final uk.gov.justice.core.courts.Defendant d1 = defendantWithOffences(offenceId1, offenceId2);
        final List<ProsecutionCase> cases = checkInInactiveCase(caseId,
                singletonList(applicationWithCases(applicationCaseWithOffences(caseId, "ACTIVE",
                        offence(offenceId1, true), offence(offenceId2, true)))),
                caseWithDefendants(caseId, d1, defendantWithOffences(randomUUID())));

        assertThat(cases, hasSize(1));
        assertThat(cases.get(0).getDefendants(), is(singletonList(d1)));
    }

    // CAD-2010 D13: e.g. an NA application on an ACTIVE case whose defendant has no live offences
    @Test
    void getHearingsForCheckIn_shouldAddActiveApplicationCaseLeftOffTheHearingEvenWithLiveOffences() {
        final UUID caseId = randomUUID();
        final UUID concludedOffenceId = randomUUID();
        final UUID liveOffenceId = randomUUID();
        final uk.gov.justice.core.courts.Defendant defendant = defendantWithOffences(concludedOffenceId, liveOffenceId);
        final List<ProsecutionCase> cases = checkInInactiveCase(caseId,
                singletonList(applicationWithCases(applicationCaseWithOffences(caseId, "ACTIVE",
                        offence(concludedOffenceId, true), offence(liveOffenceId, false)))),
                caseWithDefendants(caseId, defendant));

        assertThat(cases, hasSize(1));
        assertThat(cases.get(0).getDefendants(), is(singletonList(defendant)));
    }

    @Test
    void getHearingsForCheckIn_shouldNotLookUpActiveApplicationCaseAlreadyOnTheHearing() {
        final LocalDate date = START_DATE_1.toLocalDate();
        final Hearing hearingEntity = buildHearing();
        final UUID courtCentreId = hearingEntity.getCourtCentre().getId();
        final UUID caseId = randomUUID();

        when(hearingRepository.findHearings(date, courtCentreId)).thenReturn(asList(hearingEntity));
        final uk.gov.justice.core.courts.Hearing hearingPojo = uk.gov.justice.core.courts.Hearing.hearing()
                .withProsecutionCases(singletonList(ProsecutionCase.prosecutionCase().withId(caseId).build()))
                .withCourtApplications(singletonList(applicationWithCases(applicationCase(caseId, "ACTIVE"))))
                .build();
        when(hearingJPAMapper.fromJPA(hearingEntity)).thenReturn(hearingPojo);
        when(getHearingsTransformer.summaryForCheckIn(hearingPojo))
                .thenReturn(HearingSummaries.hearingSummaries().withId(randomUUID()));

        hearingService.getHearingsForCheckIn(date, courtCentreId, null, emptyList(), false);

        verify(prosecutionCaseRepository, never()).findByCaseIds(any());
    }

    @Test
    void getHearingsForCheckIn_shouldMatchOffenceIdsStrictlyPerCase() {
        final UUID caseId1 = randomUUID();
        final UUID caseId2 = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();
        final LocalDate date = START_DATE_1.toLocalDate();
        final Hearing hearingEntity = buildHearing();
        final UUID courtCentreId = hearingEntity.getCourtCentre().getId();
        final uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase entity1 = caseEntity(caseId1);
        final uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase entity2 = caseEntity(caseId2);
        final uk.gov.justice.core.courts.Defendant own1 = defendantWithOffences(offenceId1);
        final uk.gov.justice.core.courts.Defendant own2 = defendantWithOffences(offenceId2);

        when(hearingRepository.findHearings(date, courtCentreId)).thenReturn(asList(hearingEntity));
        when(hearingJPAMapper.fromJPA(hearingEntity)).thenReturn(uk.gov.justice.core.courts.Hearing.hearing()
                .withCourtApplications(singletonList(applicationWithCases(
                        inactiveCaseWithOffences(caseId1, offenceId1), inactiveCaseWithOffences(caseId2, offenceId2))))
                .build());
        when(prosecutionCaseRepository.findByCaseIds(Set.of(caseId1, caseId2))).thenReturn(asList(entity1, entity2));
        when(prosecutionCaseJPAMapper.fromJPA(Set.of(entity1, entity2))).thenReturn(asList(
                caseWithDefendants(caseId1, own1, own2), caseWithDefendants(caseId2, own1, own2)));
        final ArgumentCaptor<uk.gov.justice.core.courts.Hearing> captor = ArgumentCaptor.forClass(uk.gov.justice.core.courts.Hearing.class);
        when(getHearingsTransformer.summaryForCheckIn(captor.capture()))
                .thenReturn(HearingSummaries.hearingSummaries().withId(randomUUID()));

        hearingService.getHearingsForCheckIn(date, courtCentreId, null, emptyList(), false);

        // each case keeps only defendants whose offences are listed under that case's own application case
        final List<ProsecutionCase> result = captor.getValue().getProsecutionCases();
        assertThat(result, hasSize(2));
        for (final ProsecutionCase pc : result) {
            assertThat(pc.getDefendants(), is(singletonList(pc.getId().equals(caseId1) ? own1 : own2)));
        }
    }

    @Test
    void getHearingsForCheckIn_shouldNotFilterDefendantsOfCasesAlreadyOnHearing() {
        final LocalDate date = START_DATE_1.toLocalDate();
        final Hearing hearingEntity = buildHearing();
        final UUID courtCentreId = hearingEntity.getCourtCentre().getId();
        final UUID inactiveCaseId = randomUUID();
        final UUID offenceId = randomUUID();
        final ProsecutionCase existingCase = caseWithDefendants(randomUUID(), defendantWithOffences(randomUUID()));
        final uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase caseEntity = caseEntity(inactiveCaseId);

        when(hearingRepository.findHearings(date, courtCentreId)).thenReturn(asList(hearingEntity));
        when(hearingJPAMapper.fromJPA(hearingEntity)).thenReturn(uk.gov.justice.core.courts.Hearing.hearing()
                .withProsecutionCases(singletonList(existingCase))
                .withCourtApplications(singletonList(applicationWithCases(inactiveCaseWithOffences(inactiveCaseId, offenceId))))
                .build());
        when(prosecutionCaseRepository.findByCaseIds(Set.of(inactiveCaseId))).thenReturn(singletonList(caseEntity));
        when(prosecutionCaseJPAMapper.fromJPA(Set.of(caseEntity)))
                .thenReturn(singletonList(caseWithDefendants(inactiveCaseId, defendantWithOffences(offenceId))));
        final ArgumentCaptor<uk.gov.justice.core.courts.Hearing> captor = ArgumentCaptor.forClass(uk.gov.justice.core.courts.Hearing.class);
        when(getHearingsTransformer.summaryForCheckIn(captor.capture()))
                .thenReturn(HearingSummaries.hearingSummaries().withId(randomUUID()));

        hearingService.getHearingsForCheckIn(date, courtCentreId, null, emptyList(), false);

        assertThat(captor.getValue().getProsecutionCases().get(0), is(existingCase));
    }

    @Test
    void getHearingsForCheckIn_shouldDropOnlyInactiveCasesWithNoMatchingDefendants() {
        final UUID keptCaseId = randomUUID();
        final UUID droppedCaseId = randomUUID();
        final UUID offenceId = randomUUID();
        final LocalDate date = START_DATE_1.toLocalDate();
        final Hearing hearingEntity = buildHearing();
        final UUID courtCentreId = hearingEntity.getCourtCentre().getId();
        final ProsecutionCase existingCase = caseWithDefendants(randomUUID(), defendantWithOffences(randomUUID()));
        final uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase keptEntity = caseEntity(keptCaseId);
        final uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase droppedEntity = caseEntity(droppedCaseId);
        final uk.gov.justice.core.courts.Defendant matching = defendantWithOffences(offenceId);

        when(hearingRepository.findHearings(date, courtCentreId)).thenReturn(asList(hearingEntity));
        when(hearingJPAMapper.fromJPA(hearingEntity)).thenReturn(uk.gov.justice.core.courts.Hearing.hearing()
                .withProsecutionCases(singletonList(existingCase))
                .withCourtApplications(singletonList(applicationWithCases(
                        inactiveCaseWithOffences(keptCaseId, offenceId), inactiveCase(droppedCaseId))))
                .build());
        when(prosecutionCaseRepository.findByCaseIds(Set.of(keptCaseId, droppedCaseId))).thenReturn(asList(keptEntity, droppedEntity));
        when(prosecutionCaseJPAMapper.fromJPA(Set.of(keptEntity, droppedEntity))).thenReturn(asList(
                caseWithDefendants(keptCaseId, matching),
                caseWithDefendants(droppedCaseId, defendantWithOffences(randomUUID()))));
        final ArgumentCaptor<uk.gov.justice.core.courts.Hearing> captor = ArgumentCaptor.forClass(uk.gov.justice.core.courts.Hearing.class);
        when(getHearingsTransformer.summaryForCheckIn(captor.capture()))
                .thenReturn(HearingSummaries.hearingSummaries().withId(randomUUID()));

        hearingService.getHearingsForCheckIn(date, courtCentreId, null, emptyList(), false);

        final List<ProsecutionCase> result = captor.getValue().getProsecutionCases();
        assertThat(result, hasSize(2));
        assertThat(result.get(0), is(existingCase));
        assertThat(result.get(1).getId(), is(keptCaseId));
    }

    @Test
    void getHearingsForCheckIn_shouldKeepDefendantLinkedByMasterDefendantCaseWhenInactiveCaseHasNoOffences() {
        final UUID caseId = randomUUID();
        final uk.gov.justice.core.courts.Defendant linked = defendantWithOffences(randomUUID());
        final uk.gov.justice.core.courts.Defendant other = defendantWithOffences(randomUUID());
        final CourtApplication application = courtApplication().withId(randomUUID())
                .withCourtApplicationCases(singletonList(inactiveCase(caseId)))
                .withSubject(partyWithDefendantCase(caseId, linked.getId()))
                .build();

        final List<ProsecutionCase> result = checkInInactiveCase(caseId, singletonList(application),
                caseWithDefendants(caseId, linked, other));

        assertThat(result, hasSize(1));
        assertThat(result.get(0).getDefendants(), is(singletonList(linked)));
    }

    @Test
    void getHearingsForCheckIn_shouldKeepDefendantLinkedByRespondentMasterDefendantCaseOrOffence() {
        final UUID caseId = randomUUID();
        final UUID offenceId = randomUUID();
        final uk.gov.justice.core.courts.Defendant linkedByCase = defendantWithOffences(randomUUID());
        final uk.gov.justice.core.courts.Defendant linkedByOffence = defendantWithOffences(offenceId);
        final uk.gov.justice.core.courts.Defendant other = defendantWithOffences(randomUUID());
        final CourtApplication application = courtApplication().withId(randomUUID())
                .withCourtApplicationCases(singletonList(inactiveCaseWithOffences(caseId, offenceId)))
                .withRespondents(singletonList(partyWithDefendantCase(caseId, linkedByCase.getId())))
                .build();

        final List<ProsecutionCase> result = checkInInactiveCase(caseId, singletonList(application),
                caseWithDefendants(caseId, linkedByCase, linkedByOffence, other));

        assertThat(result.get(0).getDefendants(), is(asList(linkedByCase, linkedByOffence)));
    }

    @Test
    void getHearingsForCheckIn_shouldUseCourtOrderOffencesWhenApplicationHasNoCourtApplicationCases() {
        final UUID caseId = randomUUID();
        final UUID offenceId = randomUUID();
        final uk.gov.justice.core.courts.Defendant linkedByOffence = defendantWithOffences(offenceId);
        final uk.gov.justice.core.courts.Defendant other = defendantWithOffences(randomUUID());
        final CourtApplication application = courtApplication().withId(randomUUID())
                .withCourtOrder(courtOrderFor(caseId, offenceId))
                .build();

        final List<ProsecutionCase> result = checkInInactiveCase(caseId, singletonList(application),
                caseWithDefendants(caseId, linkedByOffence, other));

        assertThat(result, hasSize(1));
        assertThat(result.get(0).getDefendants(), is(singletonList(linkedByOffence)));
    }

    @Test
    void getHearingsForCheckIn_shouldUseCourtOrderWhenCourtApplicationCasesEmptyAndKeepMasterDefendantCaseDefendant() {
        final UUID caseId = randomUUID();
        final uk.gov.justice.core.courts.Defendant linked = defendantWithOffences(randomUUID());
        final uk.gov.justice.core.courts.Defendant other = defendantWithOffences(randomUUID());
        final CourtApplication application = courtApplication().withId(randomUUID())
                .withCourtApplicationCases(emptyList())
                .withCourtOrder(courtOrderFor(caseId, randomUUID()))
                .withSubject(partyWithDefendantCase(caseId, linked.getId()))
                .build();

        final List<ProsecutionCase> result = checkInInactiveCase(caseId, singletonList(application),
                caseWithDefendants(caseId, linked, other));

        assertThat(result.get(0).getDefendants(), is(singletonList(linked)));
    }

    @Test
    void getHearingsForCheckIn_shouldIgnoreMasterDefendantCaseFromApplicationNotLinkingTheCase() {
        final UUID caseId = randomUUID();
        final uk.gov.justice.core.courts.Defendant defendant = defendantWithOffences(randomUUID());
        final CourtApplication linkingApplication = courtApplication().withId(randomUUID())
                .withCourtApplicationCases(singletonList(inactiveCase(caseId)))
                .build();
        // links no case itself, but its subject's defendantCase names the defendant on caseId
        final CourtApplication otherApplication = courtApplication().withId(randomUUID())
                .withSubject(partyWithDefendantCase(caseId, defendant.getId()))
                .build();

        final List<ProsecutionCase> result = checkInInactiveCase(caseId, asList(linkingApplication, otherApplication),
                caseWithDefendants(caseId, defendant));

        assertThat(result, is(empty()));
    }

    @Test
    void getHearingsForCheckIn_shouldIgnoreCourtOrderWhenApplicationHasCourtApplicationCases() {
        final LocalDate date = START_DATE_1.toLocalDate();
        final Hearing hearingEntity = buildHearing();
        final UUID courtCentreId = hearingEntity.getCourtCentre().getId();
        final UUID applicationCaseId = randomUUID();
        final CourtApplication application = courtApplication().withId(randomUUID())
                .withCourtApplicationCases(singletonList(applicationCase(applicationCaseId, "ACTIVE")))
                .withCourtOrder(courtOrderFor(randomUUID(), randomUUID()))
                .build();

        when(hearingRepository.findHearings(date, courtCentreId)).thenReturn(asList(hearingEntity));
        final uk.gov.justice.core.courts.Hearing hearingPojo = uk.gov.justice.core.courts.Hearing.hearing()
                .withCourtApplications(singletonList(application)).build();
        when(hearingJPAMapper.fromJPA(hearingEntity)).thenReturn(hearingPojo);
        when(prosecutionCaseRepository.findByCaseIds(Set.of(applicationCaseId))).thenReturn(emptyList());
        when(getHearingsTransformer.summaryForCheckIn(hearingPojo))
                .thenReturn(HearingSummaries.hearingSummaries().withId(randomUUID()));

        hearingService.getHearingsForCheckIn(date, courtCentreId, null, emptyList(), false);

        verify(prosecutionCaseRepository).findByCaseIds(Set.of(applicationCaseId));
    }

    private static uk.gov.justice.core.courts.CourtApplicationParty partyWithDefendantCase(final UUID caseId, final UUID defendantId) {
        return uk.gov.justice.core.courts.CourtApplicationParty.courtApplicationParty().withId(randomUUID())
                .withMasterDefendant(uk.gov.justice.core.courts.MasterDefendant.masterDefendant()
                        .withMasterDefendantId(defendantId)
                        .withDefendantCase(singletonList(uk.gov.justice.core.courts.DefendantCase.defendantCase()
                                .withCaseId(caseId).withDefendantId(defendantId).build()))
                        .build())
                .build();
    }

    private static uk.gov.justice.core.courts.CourtOrder courtOrderFor(final UUID caseId, final UUID offenceId) {
        return uk.gov.justice.core.courts.CourtOrder.courtOrder().withId(randomUUID())
                .withCourtOrderOffences(singletonList(uk.gov.justice.core.courts.CourtOrderOffence.courtOrderOffence()
                        .withProsecutionCaseId(caseId)
                        .withOffence(uk.gov.justice.core.courts.Offence.offence().withId(offenceId).build())
                        .build()))
                .build();
    }

    private List<ProsecutionCase> checkInInactiveCase(final UUID caseId, final List<CourtApplication> applications,
                                                final ProsecutionCase mappedCase) {
        final LocalDate date = START_DATE_1.toLocalDate();
        final Hearing hearingEntity = buildHearing();
        final UUID courtCentreId = hearingEntity.getCourtCentre().getId();
        final uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase caseEntity = caseEntity(caseId);

        when(hearingRepository.findHearings(date, courtCentreId)).thenReturn(asList(hearingEntity));
        when(hearingJPAMapper.fromJPA(hearingEntity)).thenReturn(uk.gov.justice.core.courts.Hearing.hearing()
                .withCourtApplications(applications).build());
        when(prosecutionCaseRepository.findByCaseIds(Set.of(caseId))).thenReturn(singletonList(caseEntity));
        when(prosecutionCaseJPAMapper.fromJPA(Set.of(caseEntity))).thenReturn(singletonList(mappedCase));
        final ArgumentCaptor<uk.gov.justice.core.courts.Hearing> captor = ArgumentCaptor.forClass(uk.gov.justice.core.courts.Hearing.class);
        when(getHearingsTransformer.summaryForCheckIn(captor.capture()))
                .thenReturn(HearingSummaries.hearingSummaries().withId(randomUUID()));

        hearingService.getHearingsForCheckIn(date, courtCentreId, null, emptyList(), false);

        return captor.getValue().getProsecutionCases();
    }

    private static CourtApplicationCase inactiveCaseWithOffences(final UUID caseId, final UUID... offenceIds) {
        return CourtApplicationCase.courtApplicationCase().withProsecutionCaseId(caseId).withCaseStatus("INACTIVE")
                .withOffences(java.util.Arrays.stream(offenceIds)
                        .map(id -> uk.gov.justice.core.courts.Offence.offence().withId(id).build())
                        .toList())
                .build();
    }

    private static uk.gov.justice.core.courts.Defendant defendantWithOffences(final UUID... offenceIds) {
        return uk.gov.justice.core.courts.Defendant.defendant().withId(randomUUID())
                .withOffences(java.util.Arrays.stream(offenceIds)
                        .map(id -> uk.gov.justice.core.courts.Offence.offence().withId(id).build())
                        .toList())
                .build();
    }

    private static ProsecutionCase caseWithDefendants(final UUID caseId, final uk.gov.justice.core.courts.Defendant... defendants) {
        return ProsecutionCase.prosecutionCase().withId(caseId).withDefendants(asList(defendants)).build();
    }

    private static uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase caseEntity(final UUID caseId) {
        final uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase entity = new uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase();
        entity.setId(new HearingSnapshotKey(caseId, randomUUID()));
        return entity;
    }

    private static CourtApplicationCase inactiveCase(final UUID caseId) {
        return applicationCase(caseId, "INACTIVE");
    }

    private static CourtApplicationCase applicationCase(final UUID caseId, final String status) {
        return CourtApplicationCase.courtApplicationCase().withProsecutionCaseId(caseId).withCaseStatus(status).build();
    }

    private static CourtApplicationCase applicationCaseWithOffences(final UUID caseId, final String status,
                                                                   final uk.gov.justice.core.courts.Offence... offences) {
        return CourtApplicationCase.courtApplicationCase().withProsecutionCaseId(caseId).withCaseStatus(status)
                .withOffences(asList(offences)).build();
    }

    private static uk.gov.justice.core.courts.Offence offence(final UUID offenceId, final boolean proceedingsConcluded) {
        return uk.gov.justice.core.courts.Offence.offence().withId(offenceId).withProceedingsConcluded(proceedingsConcluded).build();
    }

    private static CourtApplication applicationWithCases(final CourtApplicationCase... cases) {
        return courtApplication().withId(randomUUID()).withCourtApplicationCases(asList(cases)).build();
    }

    @Test
    void getHearingsForCheckIn_shouldNotApplyPermissionCheckForApplicationTypes() {
        final LocalDate date = START_DATE_1.toLocalDate();
        final Hearing hearingEntity = buildHearing();
        final UUID courtCentreId = hearingEntity.getCourtCentre().getId();

        when(hearingRepository.findHearings(date, courtCentreId)).thenReturn(asList(hearingEntity));
        final uk.gov.justice.core.courts.Hearing hearingPojo = uk.gov.justice.core.courts.Hearing.hearing()
                .withProsecutionCases(singletonList(ProsecutionCase.prosecutionCase().build()))
                .build();
        when(hearingJPAMapper.fromJPA(hearingEntity)).thenReturn(hearingPojo);
        when(getHearingsTransformer.summaryForCheckIn(hearingPojo))
                .thenReturn(HearingSummaries.hearingSummaries().withId(randomUUID()));

        hearingService.getHearingsForCheckIn(date, courtCentreId, null, emptyList(), false);

        // userDataService must never be consulted — no application-type gating for check-in
        verify(userDataService, never()).getUserPermissionForApplicationTypes(any());
    }


    // ── toBoolean ──────────────────────────────────────────────────────────

    @Test
    void toBoolean_shouldReturnFalse_whenNull() {
        assertFalse(HearingService.toBoolean(null));
    }

    @Test
    void toBoolean_shouldReturnTrue_whenBooleanTrue() {
        assertTrue(HearingService.toBoolean(Boolean.TRUE));
    }

    @Test
    void toBoolean_shouldReturnFalse_whenBooleanFalse() {
        assertFalse(HearingService.toBoolean(Boolean.FALSE));
    }

    @Test
    void toBoolean_shouldReturnFalse_whenNumberZero() {
        assertFalse(HearingService.toBoolean(0));
    }

    @Test
    void toBoolean_shouldReturnTrue_whenNumberNonZero() {
        assertTrue(HearingService.toBoolean(1));
        assertTrue(HearingService.toBoolean(-5));
    }

    @Test
    void toBoolean_shouldReturnTrue_whenStringTrueVariants() {
        assertTrue(HearingService.toBoolean("true"));
        assertTrue(HearingService.toBoolean("t"));
        assertTrue(HearingService.toBoolean("yes"));
        assertTrue(HearingService.toBoolean("y"));
        assertTrue(HearingService.toBoolean("1"));
        assertTrue(HearingService.toBoolean("  TRUE  "));
    }

    @Test
    void toBoolean_shouldReturnFalse_whenStringFalseVariants() {
        assertFalse(HearingService.toBoolean("false"));
        assertFalse(HearingService.toBoolean("no"));
        assertFalse(HearingService.toBoolean("0"));
    }

    @Test
    void toBoolean_shouldReturnFalse_whenUnrecognisedType() {
        assertFalse(HearingService.toBoolean(new Object()));
    }

    // ── getHearingDomainById ───────────────────────────────────────────────

    @Test
    void shouldReturnMappedDomainHearing_whenHearingFound() {
        final UUID hearingId = randomUUID();
        final Hearing hearingEntity = new Hearing();
        final uk.gov.justice.core.courts.Hearing domainHearing = hearing().build();
        when(hearingRepository.findBy(hearingId)).thenReturn(hearingEntity);
        when(hearingJPAMapper.fromJPA(hearingEntity)).thenReturn(domainHearing);

        final Optional<uk.gov.justice.core.courts.Hearing> result = hearingService.getHearingDomainById(hearingId);

        assertTrue(result.isPresent());
        assertThat(result.get(), is(domainHearing));
    }

    @Test
    void shouldReturnEmpty_whenHearingNotFound_getHearingDomainById() {
        final UUID hearingId = randomUUID();
        when(hearingRepository.findBy(hearingId)).thenReturn(null);

        final Optional<uk.gov.justice.core.courts.Hearing> result = hearingService.getHearingDomainById(hearingId);

        assertFalse(result.isPresent());
    }

    // ── fetchCrackedIneffectiveTrial ───────────────────────────────────────

    @Test
    void shouldReturnNull_whenTrialTypeIdIsNull() {
        assertNull(hearingService.fetchCrackedIneffectiveTrial(null, buildCrackedIneffectiveVacatedTrialTypes(randomUUID())));
    }

    @Test
    void shouldReturnNull_whenTrialTypeListIsEmpty() {
        final CrackedIneffectiveVacatedTrialTypes emptyTypes = new CrackedIneffectiveVacatedTrialTypes()
                .setCrackedIneffectiveVacatedTrialTypes(Collections.emptyList());

        assertNull(hearingService.fetchCrackedIneffectiveTrial(randomUUID(), emptyTypes));
    }

    @Test
    void shouldReturnNull_whenNoMatchingTrialTypeFound() {
        final CrackedIneffectiveVacatedTrialTypes types = buildCrackedIneffectiveVacatedTrialTypes(randomUUID());

        assertNull(hearingService.fetchCrackedIneffectiveTrial(randomUUID(), types));
    }

    @Test
    void shouldReturnCrackedIneffectiveTrial_whenMatchingTrialTypeFound() {
        final UUID trialTypeId = randomUUID();
        final CrackedIneffectiveVacatedTrialTypes types = buildCrackedIneffectiveVacatedTrialTypes(trialTypeId);

        final CrackedIneffectiveTrial result = hearingService.fetchCrackedIneffectiveTrial(trialTypeId, types);

        assertNotNull(result);
        assertThat(result.getCode(), is("code"));
        assertThat(result.getType(), is("InEffective"));
    }

    // ── getNows ────────────────────────────────────────────────────────────

    @Test
    void shouldReturnEmptyNowListResponse_whenNoNowsFound() {
        final UUID hearingId = randomUUID();
        when(nowRepository.findByHearingId(hearingId)).thenReturn(Collections.emptyList());

        final NowListResponse result = hearingService.getNows(hearingId);

        assertNotNull(result);
        assertNull(result.getNows());
    }

    @Test
    void shouldReturnNowListResponse_withMappedNows() {
        final UUID hearingId = randomUUID();
        final UUID nowId = randomUUID();
        final Now now = new Now();
        now.setId(nowId);
        now.setHearingId(hearingId);
        when(nowRepository.findByHearingId(hearingId)).thenReturn(singletonList(now));

        final NowListResponse result = hearingService.getNows(hearingId);

        assertThat(result.getNows(), hasSize(1));
        assertThat(result.getNows().get(0).getId(), is(nowId));
        assertThat(result.getNows().get(0).getHearingId(), is(hearingId));
    }

    // ── getDraftResult ─────────────────────────────────────────────────────

    @Test
    void shouldReturnDraftResultFromTargets_whenNoDraftResultInRepository() {
        final UUID hearingId = randomUUID();
        final String hearingDay = "1";
        when(draftResultRepository.findDraftResultByFilter(hearingId, hearingDay)).thenReturn(Collections.emptyList());
        when(hearingRepository.findTargetsByFilters(hearingId, hearingDay)).thenReturn(Collections.emptyList());
        when(hearingRepository.findProsecutionCasesByHearingId(hearingId)).thenReturn(Collections.emptyList());
        when(targetJPAMapper.fromJPA(anySet(), anySet())).thenReturn(Collections.emptyList());

        final DraftResultResponse result = hearingService.getDraftResult(hearingId, hearingDay);

        assertNotNull(result);
        assertTrue(result.isTarget());
        verify(draftResultRepository).findDraftResultByFilter(hearingId, hearingDay);
        verify(hearingRepository).findTargetsByFilters(hearingId, hearingDay);
    }

    @Test
    void shouldReturnDraftResultFromRepository_whenDraftResultExists() {
        final UUID hearingId = randomUUID();
        final String hearingDay = "1";
        final DraftResult draftResult = mock(DraftResult.class);
        when(draftResult.getDraftResultPayload()).thenReturn(objectMapper.createObjectNode().put("key", "value"));
        when(draftResultRepository.findDraftResultByFilter(hearingId, hearingDay)).thenReturn(singletonList(draftResult));

        final DraftResultResponse result = hearingService.getDraftResult(hearingId, hearingDay);

        assertNotNull(result);
        assertTrue(result.isTarget());
        verify(draftResultRepository).findDraftResultByFilter(hearingId, hearingDay);
        verify(hearingRepository, never()).findTargetsByFilters(any(), any());
    }

    // ── isUserHasPermissionForApplicationTypeCode ──────────────────────────

    @Test
    void shouldReturnTrue_whenPermissionResponsePayloadIsEmpty() {
        final Metadata metadata = DefaultJsonMetadata.metadataBuilder()
                .withId(randomUUID()).withName("hearing.get.hearing").build();
        when(requester.request(any(), any())).thenReturn(
                Envelope.envelopeFrom(Envelope.metadataBuilder().withId(randomUUID()).withName("test").build(),
                        createObjectBuilder().build()));

        assertTrue(HearingService.isUserHasPermissionForApplicationTypeCode(metadata, requester, "PL302487"));
    }

    @Test
    void shouldReturnTrue_whenHasPermissionIsTrue() {
        final Metadata metadata = DefaultJsonMetadata.metadataBuilder()
                .withId(randomUUID()).withName("hearing.get.hearing").build();
        when(requester.request(any(), any())).thenReturn(
                Envelope.envelopeFrom(Envelope.metadataBuilder().withId(randomUUID()).withName("test").build(),
                        createObjectBuilder().add("hasPermission", true).build()));

        assertTrue(HearingService.isUserHasPermissionForApplicationTypeCode(metadata, requester, "PL302487"));
    }

    @Test
    void shouldReturnFalse_whenHasPermissionIsFalse() {
        final Metadata metadata = DefaultJsonMetadata.metadataBuilder()
                .withId(randomUUID()).withName("hearing.get.hearing").build();
        when(requester.request(any(), any())).thenReturn(
                Envelope.envelopeFrom(Envelope.metadataBuilder().withId(randomUUID()).withName("test").build(),
                        createObjectBuilder().add("hasPermission", false).build()));

        assertFalse(HearingService.isUserHasPermissionForApplicationTypeCode(metadata, requester, "PL302487"));
    }

    // ── validateUserPermissionForApplicationType – missing branches ─────────

    @Test
    void shouldNotThrow_whenHearingIdIsAbsentFromPayload() {
        final JsonEnvelope envelope = envelopeFrom(
                metadataBuilder().withId(randomUUID()).withName("hearing.get.hearing").build(),
                createObjectBuilder().build());

        assertDoesNotThrow(() -> hearingService.validateUserPermissionForApplicationType(envelope));
        verify(hearingRepository, never()).findBy(any(UUID.class));
    }

    @Test
    void shouldNotThrow_whenHearingIsNull() {
        final UUID hearingId = randomUUID();
        final JsonEnvelope envelope = envelopeFrom(
                metadataBuilder().withId(randomUUID()).withName("hearing.get.hearing").build(),
                createObjectBuilder().add("hearingId", hearingId.toString()).build());
        when(hearingRepository.findBy(hearingId)).thenReturn(null);

        assertDoesNotThrow(() -> hearingService.validateUserPermissionForApplicationType(envelope));
        verify(courtApplicationsSerializer, never()).courtApplications(anyString());
    }

    // ── getHearingsByDate – missing branches ───────────────────────────────

    @Test
    void shouldReturnEmpty_whenCourtCentreListIsEmpty_getHearingsByDate() {
        final Optional<CurrentCourtStatus> result = hearingService.getHearingsByDate(
                Collections.emptyList(), LocalDate.now(), Collections.emptySet());

        assertFalse(result.isPresent());
    }

    @Test
    void shouldReturnEmpty_whenHearingListIsEmpty_getHearingsByDate() {
        final UUID courtCentreId = randomUUID();
        final LocalDate date = LocalDate.now();
        when(hearingEventRepository.findLatestHearingsForThatDayByCourts(any(), any(), any()))
                .thenReturn(Collections.emptyList());
        when(hearingRepository.findHearingsByDateAndCourtCentreList(any(), any()))
                .thenReturn(Collections.emptyList());
        when(hearingEventRepository.findBy(any(List.class), any(), anySet()))
                .thenReturn(Collections.emptyList());

        final Optional<CurrentCourtStatus> result = hearingService.getHearingsByDate(
                singletonList(courtCentreId), date, Collections.singleton(randomUUID()));

        assertFalse(result.isPresent());
    }

    // ── getHearingsForWebPage – missing branches ───────────────────────────

    @Test
    void shouldReturnEmpty_whenCourtCentreListIsEmpty_getHearingsForWebPage() {
        final Optional<CurrentCourtStatus> result = hearingService.getHearingsForWebPage(
                Collections.emptyList(), LocalDate.now(), Collections.emptySet());

        assertFalse(result.isPresent());
    }

    @Test
    void shouldReturnEmpty_whenNoActiveHearings_getHearingsForWebPage() {
        final UUID courtCentreId = randomUUID();
        when(hearingEventRepository.findLatestHearingsForThatDayByCourt(any(), any(), any()))
                .thenReturn(Collections.emptyList());

        final Optional<CurrentCourtStatus> result = hearingService.getHearingsForWebPage(
                singletonList(courtCentreId), LocalDate.now(), Collections.singleton(randomUUID()));

        assertFalse(result.isPresent());
    }

    // ── getTimelineHearingSummariesByApplicationId ──────────────────────────

    @Test
    void shouldReturnEmptyList_whenNoHearingsFoundForApplication() {
        final UUID applicationId = randomUUID();
        when(hearingRepository.findAllHearingsByApplicationId(applicationId)).thenReturn(Collections.emptyList());

        final List<TimelineHearingSummary> result = hearingService.getTimelineHearingSummariesByApplicationId(
                applicationId, buildCrackedIneffectiveVacatedTrialTypes(randomUUID()), createObjectBuilder().build());

        assertNotNull(result);
        assertTrue(result.isEmpty());
    }

    // ── findHearingCasesForDay ───────────────────────────────────────────────
    @Test
    void getHearingCasesForDay_shouldReturnEmptyWhenDateIsNull() {
        final HearingCasesForDay result = hearingService.getHearingCasesForDay(null);

        assertNull(result.getHearingCases());
    }

    @Test
    void getHearingCasesForDay_shouldReturnEmptyWhenNoHearingsFoundForTheDate() {
        final LocalDate date = LocalDate.now();
        when(hearingRepository.findHearingCaseRowsForDay(date)).thenReturn(emptyList());

        final HearingCasesForDay result = hearingService.getHearingCasesForDay(date);

        assertNull(result.getHearingCases());
    }

    @Test
    void getHearingCasesForDay_shouldReturnHearingCasesForTheDate() {
        final UUID hearingId = randomUUID();
        final UUID courtCentreId = randomUUID();
        final UUID roomId = randomUUID();
        final UUID caseId = randomUUID();

        final LocalDate date = LocalDate.now();
        when(hearingRepository.findHearingCaseRowsForDay(date)).thenReturn(List.of(
                new HearingCaseForDayRow(hearingId, courtCentreId, roomId, false, caseId, null, null)));

        final HearingCasesForDay result = hearingService.getHearingCasesForDay(date);

        assertNotNull(result.getHearingCases());
        assertThat(result.getHearingCases().size(), is(1));
        assertThat(result.getHearingCases().get(0).getHearingId(), is(hearingId));
        assertThat(result.getHearingCases().get(0).getCourtCentreId(), is(courtCentreId));
        assertThat(result.getHearingCases().get(0).getCourtRoomId(), is(roomId));
        assertThat(result.getHearingCases().get(0).getProsecutionCases(), is(List.of(caseId)));
        assertThat(result.getHearingCases().get(0).getHearingDate(), is(date.toString()));
    }

    @Test
    void getHearingCasesForDay_shouldGroupRowsByHearingPreservingRowOrder() {
        final UUID firstHearingId = randomUUID();
        final UUID secondHearingId = randomUUID();
        final UUID courtCentreId = randomUUID();
        final UUID roomId = randomUUID();
        final UUID firstCaseId = randomUUID();
        final UUID secondCaseId = randomUUID();
        final UUID thirdCaseId = randomUUID();

        final LocalDate date = LocalDate.now();
        when(hearingRepository.findHearingCaseRowsForDay(date)).thenReturn(List.of(
                new HearingCaseForDayRow(firstHearingId, courtCentreId, roomId, false, firstCaseId, null, null),
                new HearingCaseForDayRow(secondHearingId, courtCentreId, roomId, false, thirdCaseId, null, null),
                new HearingCaseForDayRow(firstHearingId, courtCentreId, roomId, false, secondCaseId, null, null)));

        final HearingCasesForDay result = hearingService.getHearingCasesForDay(date);

        assertThat(result.getHearingCases().size(), is(2));
        assertThat(result.getHearingCases().get(0).getHearingId(), is(firstHearingId));
        assertThat(result.getHearingCases().get(0).getProsecutionCases(), is(List.of(firstCaseId, secondCaseId)));
        assertThat(result.getHearingCases().get(1).getHearingId(), is(secondHearingId));
        assertThat(result.getHearingCases().get(1).getProsecutionCases(), is(List.of(thirdCaseId)));
    }

    @Test
    void getHearingCasesForDay_shouldApplyGroupProceedingsFilter() {
        final UUID hearingId = randomUUID();
        final UUID courtCentreId = randomUUID();
        final UUID roomId = randomUUID();
        final UUID masterCaseId = randomUUID();

        final LocalDate date = LocalDate.now();
        when(hearingRepository.findHearingCaseRowsForDay(date)).thenReturn(List.of(
                new HearingCaseForDayRow(hearingId, courtCentreId, roomId, true, masterCaseId, true, true),
                new HearingCaseForDayRow(hearingId, courtCentreId, roomId, true, randomUUID(), false, true)));

        final HearingCasesForDay result = hearingService.getHearingCasesForDay(date);

        assertThat(result.getHearingCases().get(0).getProsecutionCases(), is(List.of(masterCaseId)));
    }

    // ---- CHD-2687: display order of prosecution cases -----------------------------------------

    @Test
    void orderProsecutionCasesShouldPutApplicationCarriedCasesLast() {
        final UUID hearingOwnCaseId = randomUUID();
        final UUID applicationCaseId = randomUUID();

        // deliberately ordered application-case first, mimicking adverse Set iteration order
        final uk.gov.justice.core.courts.Hearing hearing = uk.gov.justice.core.courts.Hearing.hearing()
                .withId(randomUUID())
                .withProsecutionCases(new ArrayList<>(Arrays.asList(domainCase(applicationCaseId), domainCase(hearingOwnCaseId))))
                .withCourtApplications(singletonList(uk.gov.justice.core.courts.CourtApplication.courtApplication()
                        .withId(randomUUID())
                        .withCourtApplicationCases(singletonList(uk.gov.justice.core.courts.CourtApplicationCase.courtApplicationCase()
                                .withProsecutionCaseId(applicationCaseId)
                                .build()))
                        .build()))
                .build();

        hearingService.orderProsecutionCasesForDisplay(hearing);

        assertThat(hearing.getProsecutionCases().get(0).getId(), is(hearingOwnCaseId));
        assertThat(hearing.getProsecutionCases().get(1).getId(), is(applicationCaseId));
    }

    @Test
    void orderProsecutionCasesShouldTreatCourtOrderReferencedCaseAsApplicationCarried() {
        final UUID hearingOwnCaseId = randomUUID();
        final UUID courtOrderCaseId = randomUUID();

        final uk.gov.justice.core.courts.Hearing hearing = uk.gov.justice.core.courts.Hearing.hearing()
                .withId(randomUUID())
                .withProsecutionCases(new ArrayList<>(Arrays.asList(domainCase(courtOrderCaseId), domainCase(hearingOwnCaseId))))
                .withCourtApplications(singletonList(uk.gov.justice.core.courts.CourtApplication.courtApplication()
                        .withId(randomUUID())
                        .withCourtOrder(uk.gov.justice.core.courts.CourtOrder.courtOrder()
                                .withId(randomUUID())
                                .withCourtOrderOffences(singletonList(uk.gov.justice.core.courts.CourtOrderOffence.courtOrderOffence()
                                        .withProsecutionCaseId(courtOrderCaseId)
                                        .build()))
                                .build())
                        .build()))
                .build();

        hearingService.orderProsecutionCasesForDisplay(hearing);

        assertThat(hearing.getProsecutionCases().get(0).getId(), is(hearingOwnCaseId));
        assertThat(hearing.getProsecutionCases().get(1).getId(), is(courtOrderCaseId));
    }

    @Test
    void orderProsecutionCasesShouldLeaveOrderUntouchedWithoutApplications() {
        final UUID firstCaseId = randomUUID();
        final UUID secondCaseId = randomUUID();

        final uk.gov.justice.core.courts.Hearing hearing = uk.gov.justice.core.courts.Hearing.hearing()
                .withId(randomUUID())
                .withProsecutionCases(new ArrayList<>(Arrays.asList(domainCase(firstCaseId), domainCase(secondCaseId))))
                .build();

        hearingService.orderProsecutionCasesForDisplay(hearing);

        assertThat(hearing.getProsecutionCases().get(0).getId(), is(firstCaseId));
        assertThat(hearing.getProsecutionCases().get(1).getId(), is(secondCaseId));
    }

    @Test
    void orderProsecutionCasesShouldStayStableWhenAllCasesAreApplicationCarried() {
        final UUID firstCaseId = randomUUID();
        final UUID secondCaseId = randomUUID();

        final uk.gov.justice.core.courts.Hearing hearing = uk.gov.justice.core.courts.Hearing.hearing()
                .withId(randomUUID())
                .withProsecutionCases(new ArrayList<>(Arrays.asList(domainCase(firstCaseId), domainCase(secondCaseId))))
                .withCourtApplications(singletonList(uk.gov.justice.core.courts.CourtApplication.courtApplication()
                        .withId(randomUUID())
                        .withCourtApplicationCases(Arrays.asList(
                                uk.gov.justice.core.courts.CourtApplicationCase.courtApplicationCase().withProsecutionCaseId(firstCaseId).build(),
                                uk.gov.justice.core.courts.CourtApplicationCase.courtApplicationCase().withProsecutionCaseId(secondCaseId).build()))
                        .build()))
                .build();

        hearingService.orderProsecutionCasesForDisplay(hearing);

        assertThat(hearing.getProsecutionCases().get(0).getId(), is(firstCaseId));
        assertThat(hearing.getProsecutionCases().get(1).getId(), is(secondCaseId));
    }

    private static uk.gov.justice.core.courts.ProsecutionCase domainCase(final UUID caseId) {
        return uk.gov.justice.core.courts.ProsecutionCase.prosecutionCase().withId(caseId).build();
    }

    // ---- filterOutProsecutionCases -----------------------------------------

    @Test
    void filterOutProsecutionCasesShouldReturnUnchangedWhenNotAnApplicationHearing() {
        final uk.gov.justice.core.courts.Hearing hearing = hearing()
                .withProsecutionCases(singletonList(domainCase(randomUUID())))
                .build();
        final HearingDetailsResponse payload = new HearingDetailsResponse(hearing, null, null);

        final HearingDetailsResponse result = hearingService.filterOutProsecutionCases(payload);

        assertThat(result, is(payload));
        assertThat(result.getHearing().getProsecutionCases(), hasSize(1));
    }

    @Test
    void filterOutProsecutionCasesShouldReturnUnchangedWhenApplicationHasNullCourtApplicationCases() {
        final uk.gov.justice.core.courts.Hearing hearing = hearing()
                .withProsecutionCases(singletonList(domainCase(randomUUID())))
                .withCourtApplications(singletonList(courtApplication().withId(randomUUID()).build()))
                .build();
        final HearingDetailsResponse payload = new HearingDetailsResponse(hearing, null, null);

        final HearingDetailsResponse result = hearingService.filterOutProsecutionCases(payload);

        assertThat(result, is(payload));
        assertThat(result.getHearing().getProsecutionCases(), hasSize(1));
    }

    @Test
    void filterOutProsecutionCasesShouldReturnUnchangedWhenApplicationCasesHaveNoOffences() {
        final uk.gov.justice.core.courts.Hearing hearing = hearing()
                .withProsecutionCases(singletonList(domainCase(randomUUID())))
                .withCourtApplications(singletonList(courtApplication()
                        .withId(randomUUID())
                        .withCourtApplicationCases(singletonList(
                                uk.gov.justice.core.courts.CourtApplicationCase.courtApplicationCase()
                                        .withProsecutionCaseId(randomUUID())
                                        .withOffences(emptyList())
                                        .build()))
                        .build()))
                .build();
        final HearingDetailsResponse payload = new HearingDetailsResponse(hearing, null, null);

        final HearingDetailsResponse result = hearingService.filterOutProsecutionCases(payload);

        assertThat(result, is(payload));
        assertThat(result.getHearing().getProsecutionCases(), hasSize(1));
    }

    @Test
    void filterOutProsecutionCasesShouldRemoveProsecutionCasesWhenApplicationHasOffences() {
        final UUID hearingId = randomUUID();
        final uk.gov.justice.core.courts.CourtApplication courtApplication = courtApplication()
                .withId(randomUUID())
                .withCourtApplicationCases(singletonList(
                        uk.gov.justice.core.courts.CourtApplicationCase.courtApplicationCase()
                                .withProsecutionCaseId(randomUUID())
                                .withOffences(singletonList(uk.gov.justice.core.courts.Offence.offence().withId(randomUUID()).build()))
                                .build()))
                .build();
        final uk.gov.justice.core.courts.Hearing hearing = hearing()
                .withId(hearingId)
                .withProsecutionCases(singletonList(domainCase(randomUUID())))
                .withCourtApplications(singletonList(courtApplication))
                .build();
        final HearingDetailsResponse payload = new HearingDetailsResponse(hearing, null, null);

        final HearingDetailsResponse result = hearingService.filterOutProsecutionCases(payload);

        assertThat(result, is(payload));
        assertThat(result.getHearing().getProsecutionCases(), is(nullValue()));
        // other hearing values are preserved via withValuesFrom
        assertThat(result.getHearing().getId(), is(hearingId));
        assertThat(result.getHearing().getCourtApplications(), hasSize(1));
    }
}
