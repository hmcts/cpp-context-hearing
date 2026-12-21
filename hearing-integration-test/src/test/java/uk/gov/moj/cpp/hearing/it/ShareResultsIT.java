package uk.gov.moj.cpp.hearing.it;

import static com.jayway.jsonpath.matchers.JsonPathMatchers.isJson;
import static com.jayway.jsonpath.matchers.JsonPathMatchers.withJsonPath;
import static java.lang.Boolean.TRUE;
import static java.time.LocalDate.now;
import static java.time.format.DateTimeFormatter.ofPattern;
import static java.util.Arrays.asList;
import static java.util.Collections.singletonList;
import static java.util.Objects.nonNull;
import static java.util.UUID.fromString;
import static java.util.UUID.randomUUID;
import static javax.ws.rs.core.Response.Status.OK;
import static org.hamcrest.CoreMatchers.allOf;
import static org.hamcrest.CoreMatchers.containsString;
import static org.hamcrest.CoreMatchers.notNullValue;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.lessThan;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static uk.gov.justice.core.courts.AssociatedDefenceOrganisation.associatedDefenceOrganisation;
import static uk.gov.justice.core.courts.CustodialEstablishment.custodialEstablishment;
import static uk.gov.justice.core.courts.DelegatedPowers.delegatedPowers;
import static uk.gov.justice.core.courts.HearingLanguage.ENGLISH;
import static uk.gov.justice.core.courts.IndicatedPleaValue.INDICATED_GUILTY;
import static uk.gov.justice.core.courts.IndicatedPleaValue.INDICATED_NOT_GUILTY;
import static uk.gov.justice.core.courts.JurisdictionType.CROWN;
import static uk.gov.justice.services.messaging.JsonObjects.createArrayBuilder;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;
import static uk.gov.justice.services.test.utils.core.http.RequestParamsBuilder.requestParams;
import static uk.gov.justice.services.test.utils.core.matchers.ResponsePayloadMatcher.payload;
import static uk.gov.justice.services.test.utils.core.matchers.ResponseStatusMatcher.status;
import static uk.gov.justice.services.test.utils.core.random.RandomGenerator.INTEGER;
import static uk.gov.justice.services.test.utils.core.random.RandomGenerator.PAST_LOCAL_DATE;
import static uk.gov.justice.services.test.utils.core.random.RandomGenerator.STRING;
import static uk.gov.moj.cpp.hearing.it.Queries.getDraftResultsPollForMatch;
import static uk.gov.moj.cpp.hearing.it.Queries.getHearingPollForMatch;
import static uk.gov.moj.cpp.hearing.it.Queries.pollForHearing;
import static uk.gov.moj.cpp.hearing.it.UseCases.addProsecutionCounsel;
import static uk.gov.moj.cpp.hearing.it.UseCases.amendHearing;
import static uk.gov.moj.cpp.hearing.it.UseCases.requestApproval;
import static uk.gov.moj.cpp.hearing.it.UseCases.validateResultAmendments;
import static uk.gov.moj.cpp.hearing.domain.HearingState.APPROVAL_REQUESTED;
import static uk.gov.moj.cpp.hearing.domain.HearingState.SHARED_AMEND_LOCKED_USER_ERROR;
import static uk.gov.moj.cpp.hearing.domain.HearingState.VALIDATED;
import static uk.gov.moj.cpp.hearing.it.UseCases.initiateHearing;
import static uk.gov.moj.cpp.hearing.it.UseCases.setTrialType;
import static uk.gov.moj.cpp.hearing.it.UseCases.shareResults;
import static uk.gov.moj.cpp.hearing.it.UseCases.shareResultsPerDay;
import static uk.gov.moj.cpp.hearing.it.UseCases.updateDefendants;
import static uk.gov.moj.cpp.hearing.it.UseCases.updatePlea;
import static uk.gov.moj.cpp.hearing.it.UseCases.updatePleaNoAdditionalCheck;
import static uk.gov.moj.cpp.hearing.it.UseCases.updateVerdictNoAdditionalCheck;
import static uk.gov.moj.cpp.hearing.it.Utilities.RETRY_TIMEOUT_IN_MILLIS;
import static uk.gov.moj.cpp.hearing.it.Utilities.listenFor;
import static uk.gov.moj.cpp.hearing.it.Utilities.makeCommand;
import static uk.gov.moj.cpp.hearing.steps.HearingStepDefinitions.givenAUserHasLoggedInAsACourtClerk;
import static uk.gov.moj.cpp.hearing.test.CommandHelpers.h;
import static uk.gov.moj.cpp.hearing.test.CoreTestTemplates.CoreTemplateArguments.toMap;
import static uk.gov.moj.cpp.hearing.test.CoreTestTemplates.DefendantType.PERSON;
import static uk.gov.moj.cpp.hearing.test.CoreTestTemplates.associatedPerson;
import static uk.gov.moj.cpp.hearing.test.CoreTestTemplates.defaultArguments;
import static uk.gov.moj.cpp.hearing.test.CoreTestTemplates.defendant;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.AddProsecutionCounselCommandTemplates.addProsecutionCounselCommandTemplate;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.CaseDefendantOffencesChangedCommandTemplates.addOffencesForDefendantTemplate;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.CaseDefendantOffencesChangedCommandTemplates.updateOffencesForDefendantArguments;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.CaseDefendantOffencesChangedCommandTemplates.updateOffencesForDefendantTemplate;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.InitiateHearingCommandTemplates.standardInitiateHearingTemplate;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.InitiateHearingCommandTemplates.standardInitiateHearingTemplateForIndicatedPlea;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.InitiateHearingCommandTemplates.standardInitiateHearingTemplateWithConvictingCourt;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.InitiateHearingCommandTemplates.standardInitiateHearingTemplateWithDefendantJudicialResultsForMagistrates;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.InitiateHearingCommandTemplates.standardInitiateHearingTemplateWithOffenceDateCode;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.InitiateHearingCommandTemplates.standardInitiateHearingWithApplicationTemplate;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.InitiateHearingCommandTemplates.welshInitiateHearingTemplate;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.SaveDraftResultsCommandTemplates.saveDraftResultCommandForMultipleOffences;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.SaveDraftResultsCommandTemplates.saveDraftResultCommandTemplate;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.SaveDraftResultsCommandTemplates.saveDraftResultCommandTemplateForDeletedResult;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.SaveDraftResultsCommandTemplates.saveDraftResultCommandTemplateWithApplication;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.SaveDraftResultsCommandTemplates.saveDraftResultCommandTemplateWithApplicationAndOffence;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.SaveDraftResultsCommandTemplates.saveDraftResultCommandTemplateWithHmiSlotsAndNullShadowListed;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.SaveDraftResultsCommandTemplates.standardAmendedResultLineTemplate;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.SaveDraftResultsCommandTemplates.standardInitiateHearingTemplateWithDefendantJudicialResults;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.SaveDraftResultsCommandTemplates.standardResultLineTemplate;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.SaveDraftResultsCommandTemplates.standardResultLineTemplateNoWelsh;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.ShareResultsCommandTemplates.basicShareResultsCommandTemplate;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.ShareResultsCommandTemplates.basicShareResultsCommandV2Template;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.UpdateDefendantAttendanceCommandTemplates.updateDefendantAttendanceTemplate;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.UpdatePleaCommandTemplates.updatePleaTemplate;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.UpdateVerdictCommandTemplates.updateVerdictTemplate;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.VerdictCategoryType;
import static uk.gov.moj.cpp.hearing.test.TestUtilities.with;
import static uk.gov.moj.cpp.hearing.test.matchers.BeanMatcher.isBean;
import static uk.gov.moj.cpp.hearing.test.matchers.ElementAtListMatcher.first;
import static uk.gov.moj.cpp.hearing.test.matchers.MapStringToTypeMatcher.convertStringTo;
import static uk.gov.moj.cpp.hearing.utils.QueueUtil.getPublicTopicInstance;
import static uk.gov.moj.cpp.hearing.utils.ReferenceDataStub.INEFFECTIVE_TRIAL_TYPE;
import static uk.gov.moj.cpp.hearing.utils.ReferenceDataStub.INEFFECTIVE_TRIAL_TYPE_ID;
import static uk.gov.moj.cpp.hearing.utils.ReferenceDataStub.VERDICT_TYPE_GUILTY_CODE;
import static uk.gov.moj.cpp.hearing.utils.ReferenceDataStub.VERDICT_TYPE_GUILTY_ID;
import static uk.gov.moj.cpp.hearing.utils.ReferenceDataStub.stubGetAllNowsMetaData;
import static uk.gov.moj.cpp.hearing.utils.ReferenceDataStub.stubGetAllResultDefinitions;
import static uk.gov.moj.cpp.hearing.utils.ReferenceDataStub.stubGetReferenceDataCourtRooms;
import static uk.gov.moj.cpp.hearing.utils.ReferenceDataStub.stubGetReferenceDataResultDefinitionsWithDefaultValues;
import static uk.gov.moj.cpp.hearing.utils.ReferenceDataStub.stubOrganisationUnit;
import static uk.gov.moj.cpp.hearing.utils.ReferenceDataStub.stubReferenceDataResultDefinitionWithCategory;
import static uk.gov.moj.cpp.hearing.utils.RestUtils.DEFAULT_POLL_TIMEOUT_IN_SEC;
import static uk.gov.moj.cpp.hearing.utils.RestUtils.poll;
import static uk.gov.moj.cpp.hearing.utils.ResultDefinitionUtil.getCategoryForResultDefinition;
import static uk.gov.moj.cpp.hearing.utils.WireMockStubUtils.stubUsersAndGroupsForNames;

import uk.gov.justice.core.courts.Address;
import uk.gov.justice.core.courts.AllocationDecision;
import uk.gov.justice.core.courts.AssociatedDefenceOrganisation;
import uk.gov.justice.core.courts.AttendanceDay;
import uk.gov.justice.core.courts.AttendanceType;
import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.CourtApplicationCase;
import uk.gov.justice.core.courts.CourtApplicationType;
import uk.gov.justice.core.courts.CourtCentre;
import uk.gov.justice.core.courts.CrackedIneffectiveTrial;
import uk.gov.justice.core.courts.CustodialEstablishment;
import uk.gov.justice.core.courts.DefenceOrganisation;
import uk.gov.justice.core.courts.Defendant;
import uk.gov.justice.core.courts.DefendantAttendance;
import uk.gov.justice.core.courts.DelegatedPowers;
import uk.gov.justice.core.courts.FundingType;
import uk.gov.justice.core.courts.Hearing;
import uk.gov.justice.core.courts.HearingDay;
import uk.gov.justice.core.courts.HearingLanguage;
import uk.gov.justice.core.courts.HearingType;
import uk.gov.justice.core.courts.IndicatedPlea;
import uk.gov.justice.core.courts.IndicatedPleaValue;
import uk.gov.justice.core.courts.JudicialResult;
import uk.gov.justice.core.courts.JurisdictionType;
import uk.gov.justice.core.courts.Offence;
import uk.gov.justice.core.courts.Organisation;
import uk.gov.justice.core.courts.Person;
import uk.gov.justice.core.courts.PersonDefendant;
import uk.gov.justice.core.courts.Plea;
import uk.gov.justice.core.courts.PleaModel;
import uk.gov.justice.core.courts.Prompt;
import uk.gov.justice.core.courts.ProsecutionCase;
import uk.gov.justice.core.courts.ProsecutionCounsel;
import uk.gov.justice.core.courts.ResultLine;
import uk.gov.justice.core.courts.Source;
import uk.gov.justice.core.courts.Target;
import uk.gov.justice.core.courts.Verdict;
import uk.gov.justice.core.courts.VerdictType;
import uk.gov.justice.hearing.courts.AddProsecutionCounsel;
import uk.gov.justice.progression.events.CaseDefendantDetails;
import uk.gov.justice.services.common.converter.StringToJsonObjectConverter;
import uk.gov.justice.services.common.http.HeaderConstants;
import uk.gov.moj.cpp.hearing.command.TrialType;
import uk.gov.moj.cpp.hearing.command.initiate.InitiateHearingCommand;
import uk.gov.moj.cpp.hearing.command.result.SaveDraftResultCommand;
import uk.gov.moj.cpp.hearing.command.result.ShareDaysResultsCommand;
import uk.gov.moj.cpp.hearing.domain.event.result.PublicHearingResulted;
import uk.gov.moj.cpp.hearing.domain.event.result.PublicHearingResultedV2;
import uk.gov.moj.cpp.hearing.domain.updatepleas.UpdatePleaCommand;
import uk.gov.moj.cpp.hearing.event.PublicHearingDraftResultSaved;
import uk.gov.moj.cpp.hearing.event.PublicManageResultsFailed;
import uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.nows.AllNows;
import uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.nows.CrackedIneffectiveVacatedTrialType;
import uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.nows.NowDefinition;
import uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.nows.NowResultDefinitionRequirement;
import uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.resultdefinition.AllResultDefinitions;
import uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.resultdefinition.ResultDefinition;
import uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.resultdefinition.SecondaryCJSCode;
import uk.gov.moj.cpp.hearing.it.Utilities.EventListener;
import uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.HearingDetailsResponse;
import uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.TargetListResponse;
import uk.gov.moj.cpp.hearing.test.CommandHelpers;
import uk.gov.moj.cpp.hearing.test.CommandHelpers.AllNowsReferenceDataHelper;
import uk.gov.moj.cpp.hearing.test.CommandHelpers.AllResultDefinitionsReferenceDataHelper;
import uk.gov.moj.cpp.hearing.test.CommandHelpers.InitiateHearingCommandHelper;
import uk.gov.moj.cpp.hearing.test.CommandHelpers.UpdatePleaCommandHelper;
import uk.gov.moj.cpp.hearing.test.CommandHelpers.UpdateVerdictCommandHelper;
import uk.gov.moj.cpp.hearing.test.CoreTestTemplates;
import uk.gov.moj.cpp.hearing.test.HearingFactory;
import uk.gov.moj.cpp.hearing.test.TestUtilities;
import uk.gov.moj.cpp.hearing.test.matchers.BeanMatcher;
import uk.gov.moj.cpp.hearing.utils.QueueUtil;
import uk.gov.moj.cpp.hearing.utils.ReferenceDataStub;

import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import javax.annotation.concurrent.NotThreadSafe;
import javax.jms.MessageConsumer;
import javax.json.JsonObject;
import javax.json.JsonObjectBuilder;

import io.restassured.path.json.JsonPath;
import com.jayway.jsonpath.ReadContext;
import org.hamcrest.Matcher;
import org.apache.commons.lang3.tuple.Pair;
import org.hamcrest.Matchers;
import org.hamcrest.core.Is;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;


@SuppressWarnings({"squid:S2699"})
@NotThreadSafe
public class ShareResultsIT extends AbstractIT {

    private static final UUID NOTICE_OF_FINANCIAL_PENALTY_NOW_DEFINITION_ID = fromString("66cd749a-1d51-11e8-accf-0ed5f89f718b");
    private static final UUID ATTACHMENT_OF_EARNINGS_NOW_DEFINITION_ID = fromString("10115268-8efc-49fe-b8e8-feee216a03da");
    private static final UUID RD_FINE = fromString("969f150c-cd05-46b0-9dd9-30891efcc766");
    private static final UUID DISMISSED_RESULT_DEF_ID = fromString("14d66587-8fbe-424f-a369-b1144f1684e3");
    private static final UUID GUILTY_RESULT_DEF_ID = fromString("ce23a452-9015-4619-968f-1628d7a271c9");
    private static final UUID WITHDRAWN_RESULT_DEF_ID = fromString("eb2e4c4f-b738-4a4d-9cce-0572cecb7cb8");
    private static final UUID REMANDED_ON_CONDITIONAL_BAIL_ID = fromString("3a529001-2f43-45ba-a0a8-d3ced7e9e7ad");
    private static final String GUILTY = "GUILTY";
    private static final String STAT_DEC_APPLICATION_TYPE_CODE = "MC80527";
    private static final UUID STAT_DEC_GRANTED_G_RESULT_DEF_ID = fromString("2b3f7c20-8fc1-4fad-9076-df196c24b27e");
    private static final UUID STAT_DEC_REFUSED_RFSD_RESULT_DEF_ID = fromString("d3902789-4cc8-4753-a15f-7e26dd39f6ae");
    // the first share-days-results is sent with version 1 and results-shared-v3 records version 2; request-approval
    // and the amended re-share must carry that last shared version
    private static final int AMENDED_RESULT_VERSION = 2;
    private static final String APPLICATION_CLONED_VALUES_ADJUSTED = "hearing.events.application-cloned-values-adjusted";
    private static final String RESULTS_SHARED_V3 = "hearing.events.results-shared-v3";
    private static final String HEARING_EVENT_TOPIC = "hearing.event";
    private static final String PUBLIC_HEARING_DRAFT_RESULT_SAVED = "public.hearing.draft-result-saved";
    private static final String PUBLIC_HEARING_MANAGE_RESULTS_FAILED = "public.hearing.manage-results-failed";
    private static final MessageConsumer consumerForCustodyTimeClockStopped = getPublicTopicInstance().createConsumer("public.events.hearing.custody-time-limit-clock-stopped");

    @BeforeEach
    public void setup() {
        setupNowsReferenceData(now());
    }

    @Test
    public void testEmptyDraftResultWhenNoDraftResultSaved() {

        final InitiateHearingCommandHelper initiateHearingCommandHelper = h(initiateHearing(getRequestSpec(), standardInitiateHearingTemplate()));

        getDraftResultsPollForMatch(initiateHearingCommandHelper.getHearingId(), isBean(TargetListResponse.class)
                .with(TargetListResponse::getTargets, is(empty())));
    }

    @Test
    public void shouldShareResultsForHearingWithMultipleCases() {

        final LocalDate orderedDate = PAST_LOCAL_DATE.next();
        final UUID withDrawnResultDefId = fromString("14d66587-8fbe-424f-a369-b1144f1684e3");

        final CommandHelpers.InitiateHearingCommandHelper hearingCommand = getHearingCommand(getUuidMapForMultipleCaseStructure());
        final Hearing hearing = hearingCommand.getHearing();

        assertHearingWithMultipleCasesCreatedAndResultAreNotShared(hearing);

        stubCourtRoom(hearing);

        final AllNowsReferenceDataHelper allNows = setupNowsReferenceData(orderedDate);
        final uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.resultdefinition.Prompt
                now1MandatoryResultDefinitionPrompt = getMandatoryNowResultDefPrompt(orderedDate, withDrawnResultDefId, allNows);

        final SaveDraftResultCommand saveDraftResultCommand = saveDraftResultCommandTemplate(hearingCommand.it(), orderedDate, now());
        setPromptForSaveDraftResultCommand(now1MandatoryResultDefinitionPrompt, saveDraftResultCommand);

        final List<Target> targets = new ArrayList<>();
        targets.add(saveDraftResultCommand.getTarget());

        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        stubOrganisationUnit(hearing.getHearingDays()
                .stream()
                .map(HearingDay::getCourtCentreId)
                .map(UUID::toString)
                .collect(Collectors.joining()));

        hearing.getHearingDays()
                .stream()
                .map(HearingDay::getCourtCentreId)
                .map(UUID::toString)
                .forEach(ReferenceDataStub::stubOrganisationUnit);

        shareResultWithCourtClerk(hearing, targets);

        try (final EventListener publicEventResultedListener = listenFor("public.hearing.resulted")
                .withFilter(convertStringTo(PublicHearingResulted.class, isBean(PublicHearingResulted.class)
                        .with(PublicHearingResulted::getHearing, isBean(Hearing.class)
                                .with(Hearing::getId, is(hearing.getId())))))) {
            final JsonPath publicHearingResulted = publicEventResultedListener.waitFor();

            final List<Map<String, Object>> prosecutionCases = publicHearingResulted.getList("hearing.prosecutionCases");

            IntStream.range(0, prosecutionCases.size()).forEach(index -> {
                final Map<String, Object> prosecutionCase = prosecutionCases.get(index);

                final String convictionDate = now().minusDays(2).toString();
                final List<Map<String, Object>> defendants = (List<Map<String, Object>>) prosecutionCase.get("defendants");
                defendants.forEach(defendant -> {
                    final List<Map<String, Object>> offences = (List<Map<String, Object>>) defendant.get("offences");
                    offences.forEach(offence -> {
                        assertThat(offence.get("convictionDate"), is(convictionDate));
                        assertNotNull(offence.get("convictingCourt"));

                        final Map<String, Object> convictionCourt = (Map<String, Object>) offence.get("convictingCourt");

                        assertThat(convictionCourt.get("id"), is(hearing.getCourtCentre().getId().toString()));
                        assertThat(convictionCourt.get("roomId"), is(hearing.getCourtCentre().getRoomId().toString()));
                    });
                });

            });
        }

        assertHearingResultsAreShared(hearing);
    }

    @Test
    @Disabled("Temporarily disabled as Feature Toggle tests are not working on Jenkins master pipeline")
    public void shouldShareResultsForHearingWithMultipleCasesWithApplicationFeatureEnabled() {

        final LocalDate orderedDate = PAST_LOCAL_DATE.next();
        final LocalDate hearingDay = now();
        final UUID withDrawnResultDefId = fromString("14d66587-8fbe-424f-a369-b1144f1684e3");

        final CommandHelpers.InitiateHearingCommandHelper hearingCommand = getHearingCommand(getUuidMapForMultipleCaseStructure());
        final Hearing hearing = hearingCommand.getHearing();

        assertHearingWithMultipleCasesCreatedAndResultAreNotShared(hearing);

        stubCourtRoom(hearing);

        final AllNowsReferenceDataHelper allNows = setupNowsReferenceData(orderedDate);
        final uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.resultdefinition.Prompt
                now1MandatoryResultDefinitionPrompt = getMandatoryNowResultDefPrompt(orderedDate, withDrawnResultDefId, allNows);

        final SaveDraftResultCommand saveDraftResultCommand = saveDraftResultCommandTemplateWithApplication(hearingCommand.it(), orderedDate, hearingDay);
        setPromptForSaveDraftResultCommand(now1MandatoryResultDefinitionPrompt, saveDraftResultCommand);

        final List<Target> targets = new ArrayList<>();
        targets.add(saveDraftResultCommand.getTarget());

        saveDaysDraftResult(saveDraftResultCommand);

        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        shareDaysResultWithCourtClerk(hearing, targets, hearingDay);

        assertHearingResultsAreShared(hearing);

    }

    @Test
    public void shouldUpdateOffencesAndSubjectWhenApplicationCasesExist() {
        final LocalDate orderedDate = PAST_LOCAL_DATE.next();
        final UUID withDrawnResultDefId = fromString("14d66587-8fbe-424f-a369-b1144f1684e3");

        final CommandHelpers.InitiateHearingCommandHelper hearingCommand = getHearingCommandForApplicationCases(getUuidMapForMultipleCaseStructure());
        final Hearing hearing = hearingCommand.getHearing();

        final UUID hearingId = hearing.getId();
        final UUID offenceId = hearing.getCourtApplications().get(0).getCourtApplicationCases().get(0).getOffences().get(0).getId();
        final UUID courtApplicationId = hearing.getCourtApplications().get(0).getId();
        final UpdatePleaCommand hearingUpdatePleaCommand = updatePleaTemplate(hearing.getId(), offenceId,
                null, null, null, "NOT-GUILTY", false, null);
        updatePlea(getRequestSpec(), hearingId, offenceId,
                hearingUpdatePleaCommand, courtApplicationId
        );

        stubCourtRoomForApplication(hearing);


        final AllNowsReferenceDataHelper allNows = setupNowsReferenceData(orderedDate);
        final uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.resultdefinition.Prompt
                now1MandatoryResultDefinitionPrompt = getMandatoryNowResultDefPrompt(orderedDate, withDrawnResultDefId, allNows);

        final SaveDraftResultCommand saveDraftResultCommand = saveDraftResultCommandTemplateWithApplication(hearingCommand.it(), orderedDate);
        setPromptForSaveDraftResultCommand(now1MandatoryResultDefinitionPrompt, saveDraftResultCommand);

        final List<Target> targets = new ArrayList<>();
        targets.add(saveDraftResultCommand.getTarget());

        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        shareResultWithCourtClerk(hearing, targets);

        try (final EventListener publicEventResultedListener = listenFor("public.hearing.resulted")
                .withFilter(convertStringTo(PublicHearingResulted.class, isBean(PublicHearingResulted.class)
                        .with(PublicHearingResulted::getHearing, isBean(Hearing.class)
                                .with(Hearing::getId, is(hearing.getId())))))) {
            final JsonPath publicHearingResulted = publicEventResultedListener.waitFor();
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].courtApplicationCases[0].offences[0].aquittalDate"), is(orderedDate.format(ofPattern("yyyy-MM-dd"))));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].courtApplicationCases[0].offences[0].isDisposed"), is("true"));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailStatus.code"), is("B"));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailStatus.description"), is("Conditional Bail"));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailStatus.id"), is(notNullValue()));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailReasons"), is("value1"));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailConditions"), containsString("resultLabel"));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailConditions"), containsString("promptLabel : value1"));
        }
    }

    @Test
    public void shouldCarryForwardBailStatusToApplicationMasterDefendantFromProsecutionCaseOffenceInSameHearing() {
        final LocalDate orderDate = PAST_LOCAL_DATE.next();
        final UUID withDrawnResultDefId = fromString("14d66587-8fbe-424f-a369-b1144f1684e3");
        final UUID noBailStatusResultDefId = randomUUID();

        final CommandHelpers.InitiateHearingCommandHelper hearingCommand = getHearingCommandForApplicationCases(getUuidMapForMultipleCaseStructure());
        final Hearing hearing = hearingCommand.getHearing();

        stubCourtRoomForApplication(hearing);

        final AllNowsReferenceDataHelper allNows = setupNowsReferenceDataRemandedOnBailCondition(orderDate);
        final uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.resultdefinition.Prompt
                applicationBailPrompt = getMandatoryNowResultDefPrompt(orderDate, withDrawnResultDefId, allNows);

        final SaveDraftResultCommand applicationBailResult = saveDraftResultCommandTemplateWithApplication(hearingCommand.it(), orderDate);
        setPromptForSaveDraftResultCommand(applicationBailPrompt, applicationBailResult);

        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        try (final EventListener firstShareResultedListener = listenFor("public.hearing.resulted")
                .withFilter(convertStringTo(PublicHearingResulted.class, isBean(PublicHearingResulted.class)
                        .with(PublicHearingResulted::getHearing, isBean(Hearing.class)
                                .with(Hearing::getId, is(hearing.getId())))))) {

            shareResultWithCourtClerk(hearing, singletonList(applicationBailResult.getTarget()));

            final JsonPath firstPublicHearingResulted = firstShareResultedListener.waitFor();

            assertThat(firstPublicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailStatus.code"), is("B"));
            assertThat(firstPublicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailStatus.description"), is("Conditional Bail"));
        }

        final LocalDate applicationResultOrderDate = PAST_LOCAL_DATE.next();
        final AllResultDefinitionsReferenceDataHelper applicationRefData = setupResultDefinitionsReferenceDataWithoutBailStatus(applicationResultOrderDate, noBailStatusResultDefId);

        final SaveDraftResultCommand applicationResult = saveDraftResultCommandTemplateWithApplication(hearingCommand.it(), applicationResultOrderDate);
        setResultLine(applicationResult.getTarget().getResultLines().get(0), findPrompt(applicationRefData, noBailStatusResultDefId), noBailStatusResultDefId, applicationResultOrderDate);

        try (final EventListener publicEventResultedListener = listenFor("public.hearing.resulted")
                .withFilter(convertStringTo(PublicHearingResulted.class, isBean(PublicHearingResulted.class)
                        .with(PublicHearingResulted::getHearing, isBean(Hearing.class)
                                .with(Hearing::getId, is(hearing.getId())))))) {

            shareResultWithCourtClerk(hearing, singletonList(applicationResult.getTarget()));

            final JsonPath publicHearingResulted = publicEventResultedListener.waitFor();

            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailStatus.code"), is("B"));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailStatus.description"), is("Conditional Bail"));
        }
    }

    @Test
    @Disabled("Temporarily disabled as Feature Toggle tests are not working on Jenkins master pipeline")
    public void shouldUpdateOffencesAndSubjectWhenApplicationCasesExistFeatureEnabled() {
        final LocalDate orderedDate = PAST_LOCAL_DATE.next();
        final LocalDate hearingDay = now();

        final UUID withDrawnResultDefId = fromString("14d66587-8fbe-424f-a369-b1144f1684e3");

        final CommandHelpers.InitiateHearingCommandHelper hearingCommand = getHearingCommandForApplicationCases(getUuidMapForMultipleCaseStructure());
        final Hearing hearing = hearingCommand.getHearing();

        final UUID hearingId = hearing.getId();
        final UUID offenceId = hearing.getCourtApplications().get(0).getCourtApplicationCases().get(0).getOffences().get(0).getId();
        final UUID courtApplicationId = hearing.getCourtApplications().get(0).getId();
        final UpdatePleaCommand hearingUpdatePleaCommand = updatePleaTemplate(hearing.getId(), offenceId,
                null, null, null, "NOT-GUILTY", false, null);
        updatePlea(getRequestSpec(), hearingId, offenceId,
                hearingUpdatePleaCommand, courtApplicationId
        );

        stubCourtRoomForApplication(hearing);


        final AllNowsReferenceDataHelper allNows = setupNowsReferenceData(orderedDate);
        final uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.resultdefinition.Prompt
                now1MandatoryResultDefinitionPrompt = getMandatoryNowResultDefPrompt(orderedDate, withDrawnResultDefId, allNows);

        final SaveDraftResultCommand saveDraftResultCommand = saveDraftResultCommandTemplateWithApplication(hearingCommand.it(), orderedDate, hearingDay);
        setPromptForSaveDraftResultCommand(now1MandatoryResultDefinitionPrompt, saveDraftResultCommand);

        final List<Target> targets = new ArrayList<>();
        targets.add(saveDraftResultCommand.getTarget());

        saveDaysDraftResult(saveDraftResultCommand);

        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        shareDaysResultWithCourtClerk(hearing, targets, hearingDay);

        try (final EventListener publicEventResultedListener = listenFor("public.events.hearing.hearing-resulted")
                .withFilter(convertStringTo(PublicHearingResultedV2.class, isBean(PublicHearingResultedV2.class)
                        .with(PublicHearingResultedV2::getHearing, isBean(Hearing.class)
                                .with(Hearing::getId, is(hearing.getId())))))) {
            final JsonPath publicHearingResulted = publicEventResultedListener.waitFor();
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].courtApplicationCases[0].offences[0].aquittalDate"), is(orderedDate.format(ofPattern("yyyy-MM-dd"))));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].courtApplicationCases[0].offences[0].isDisposed"), is("true"));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailStatus.code"), is("B"));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailStatus.description"), is("Conditional Bail"));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailStatus.id"), is(notNullValue()));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailReasons"), is("value1"));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailConditions"), containsString("resultLabel"));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailConditions"), containsString("promptLabel : value1"));
        }
    }

    @Test
    public void shouldUpdateOffencesAndSubjectWhenApplicationCourtOrderExists() {
        final LocalDate orderedDate = PAST_LOCAL_DATE.next();
        final UUID withDrawnResultDefId = fromString("14d66587-8fbe-424f-a369-b1144f1684e3");

        final CommandHelpers.InitiateHearingCommandHelper hearingCommand = getHearingCommandForApplicationCourtOrder(getUuidMapForMultipleCaseStructure());
        final Hearing hearing = hearingCommand.getHearing();

        final UUID hearingId = hearing.getId();
        final UUID offenceId = hearing.getCourtApplications().get(0).getCourtOrder().getCourtOrderOffences().get(0).getOffence().getId();
        final UUID courtApplicationId = hearing.getCourtApplications().get(0).getId();
        final UpdatePleaCommand hearingUpdatePleaCommand = updatePleaTemplate(hearing.getId(), offenceId,
                null, null, null, "NOT-GUILTY", false, null);
        updatePlea(getRequestSpec(), hearingId, offenceId,
                hearingUpdatePleaCommand, courtApplicationId
        );

        stubCourtRoomForApplication(hearing);


        final AllNowsReferenceDataHelper allNows = setupNowsReferenceData(orderedDate);
        final uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.resultdefinition.Prompt
                now1MandatoryResultDefinitionPrompt = getMandatoryNowResultDefPrompt(orderedDate, withDrawnResultDefId, allNows);

        final SaveDraftResultCommand saveDraftResultCommand = saveDraftResultCommandTemplateWithApplication(hearingCommand.it(), orderedDate);
        setPromptForSaveDraftResultCommand(now1MandatoryResultDefinitionPrompt, saveDraftResultCommand);

        final List<Target> targets = new ArrayList<>();
        targets.add(saveDraftResultCommand.getTarget());

        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        shareResultWithCourtClerk(hearing, targets);

        try (final EventListener publicEventResultedListener = listenFor("public.hearing.resulted")
                .withFilter(convertStringTo(PublicHearingResulted.class, isBean(PublicHearingResulted.class)
                        .with(PublicHearingResulted::getHearing, isBean(Hearing.class)
                                .with(Hearing::getId, is(hearing.getId())))))) {
            final JsonPath publicHearingResulted = publicEventResultedListener.waitFor();
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].courtOrder.courtOrderOffences[0].offence.aquittalDate"), is(orderedDate.format(ofPattern("yyyy-MM-dd"))));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].courtOrder.courtOrderOffences[0].offence.isDisposed"), is("true"));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailStatus.code"), is("B"));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailStatus.description"), is("Conditional Bail"));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailStatus.id"), is(notNullValue()));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.defendantCase.defendantId"), is(notNullValue()));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.defendantCase.caseID"), is(notNullValue()));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailReasons"), is("value1"));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailConditions"), containsString("resultLabel"));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailConditions"), containsString("promptLabel : value1"));
        }
    }

    @Test
    @Disabled("Temporarily disabled as Feature Toggle tests are not working on Jenkins master pipeline")
    public void shouldUpdateOffencesAndSubjectWhenApplicationCourtOrderExistsFeatureEnabled() {
        final LocalDate orderedDate = PAST_LOCAL_DATE.next();
        final LocalDate hearingDay = now();
        final UUID withDrawnResultDefId = fromString("14d66587-8fbe-424f-a369-b1144f1684e3");

        final CommandHelpers.InitiateHearingCommandHelper hearingCommand = getHearingCommandForApplicationCourtOrder(getUuidMapForMultipleCaseStructure());
        final Hearing hearing = hearingCommand.getHearing();

        final UUID hearingId = hearing.getId();
        final UUID offenceId = hearing.getCourtApplications().get(0).getCourtOrder().getCourtOrderOffences().get(0).getOffence().getId();
        final UUID courtApplicationId = hearing.getCourtApplications().get(0).getId();
        final UpdatePleaCommand hearingUpdatePleaCommand = updatePleaTemplate(hearing.getId(), offenceId,
                null, null, null, "NOT-GUILTY", false, null);
        updatePlea(getRequestSpec(), hearingId, offenceId,
                hearingUpdatePleaCommand, courtApplicationId
        );

        stubCourtRoomForApplication(hearing);


        final AllNowsReferenceDataHelper allNows = setupNowsReferenceData(orderedDate);
        final uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.resultdefinition.Prompt
                now1MandatoryResultDefinitionPrompt = getMandatoryNowResultDefPrompt(orderedDate, withDrawnResultDefId, allNows);

        final SaveDraftResultCommand saveDraftResultCommand = saveDraftResultCommandTemplateWithApplication(hearingCommand.it(), orderedDate, hearingDay);
        setPromptForSaveDraftResultCommand(now1MandatoryResultDefinitionPrompt, saveDraftResultCommand);

        final List<Target> targets = new ArrayList<>();
        targets.add(saveDraftResultCommand.getTarget());

        saveDaysDraftResult(saveDraftResultCommand);

        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        shareDaysResultWithCourtClerk(hearing, targets, hearingDay);

        try (final EventListener publicEventResultedListener = listenFor("public.events.hearing.hearing-resulted")
                .withFilter(convertStringTo(PublicHearingResultedV2.class, isBean(PublicHearingResultedV2.class)
                        .with(PublicHearingResultedV2::getHearing, isBean(Hearing.class)
                                .with(Hearing::getId, is(hearing.getId())))))) {
            final JsonPath publicHearingResulted = publicEventResultedListener.waitFor();
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].courtOrder.courtOrderOffences[0].offence.aquittalDate"), is(orderedDate.format(ofPattern("yyyy-MM-dd"))));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].courtOrder.courtOrderOffences[0].offence.isDisposed"), is("true"));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailStatus.code"), is("B"));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailStatus.description"), is("Conditional Bail"));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailStatus.id"), is(notNullValue()));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.defendantCase.defendantId"), is(notNullValue()));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.defendantCase.caseID"), is(notNullValue()));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailReasons"), is("value1"));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailConditions"), containsString("resultLabel"));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailConditions"), containsString("promptLabel : value1"));
        }
    }

    @Test
    public void shouldShareResultsForHearingWithMultipleCasesWithApplicationAndOffence() {

        final LocalDate orderedDate = PAST_LOCAL_DATE.next();
        final UUID withDrawnResultDefId = fromString("14d66587-8fbe-424f-a369-b1144f1684e3");

        final CommandHelpers.InitiateHearingCommandHelper hearingCommand = getHearingCommand(getUuidMapForMultipleCaseStructure());
        final Hearing hearing = hearingCommand.getHearing();

        assertHearingWithMultipleCasesCreatedAndResultAreNotShared(hearing);

        stubCourtRoom(hearing);

        final AllNowsReferenceDataHelper allNows = setupNowsReferenceData(orderedDate);
        final uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.resultdefinition.Prompt
                now1MandatoryResultDefinitionPrompt = getMandatoryNowResultDefPrompt(orderedDate, withDrawnResultDefId, allNows);

        final SaveDraftResultCommand saveDraftResultCommand = saveDraftResultCommandTemplateWithApplicationAndOffence(hearingCommand.it(), orderedDate);
        setPromptForSaveDraftResultCommand(now1MandatoryResultDefinitionPrompt, saveDraftResultCommand);

        final List<Target> targets = new ArrayList<>();
        targets.add(saveDraftResultCommand.getTarget());

        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        shareResultWithCourtClerk(hearing, targets);

        assertHearingResultsAreShared(hearing);

    }

    @Test
    @Disabled("Temporarily disabled as Feature Toggle tests are not working on Jenkins master pipeline")
    public void shouldShareResultsForHearingWithMultipleCasesWithApplicationAndOffenceFeatureEnabled() {

        final LocalDate orderedDate = PAST_LOCAL_DATE.next();
        final UUID withDrawnResultDefId = fromString("14d66587-8fbe-424f-a369-b1144f1684e3");

        final CommandHelpers.InitiateHearingCommandHelper hearingCommand = getHearingCommand(getUuidMapForMultipleCaseStructure());
        final Hearing hearing = hearingCommand.getHearing();

        assertHearingWithMultipleCasesCreatedAndResultAreNotShared(hearing);

        stubCourtRoom(hearing);

        final AllNowsReferenceDataHelper allNows = setupNowsReferenceData(orderedDate);
        final uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.resultdefinition.Prompt
                now1MandatoryResultDefinitionPrompt = getMandatoryNowResultDefPrompt(orderedDate, withDrawnResultDefId, allNows);

        final SaveDraftResultCommand saveDraftResultCommand = saveDraftResultCommandTemplateWithApplicationAndOffence(hearingCommand.it(), orderedDate);
        setPromptForSaveDraftResultCommand(now1MandatoryResultDefinitionPrompt, saveDraftResultCommand);

        final List<Target> targets = new ArrayList<>();
        targets.add(saveDraftResultCommand.getTarget());

        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        shareResultWithCourtClerk(hearing, targets);

        assertHearingResultsAreShared(hearing);

    }

    @Test
    public void shouldShareResultsWithFullVerdictTypeInformation() {

        LocalDate orderDate = PAST_LOCAL_DATE.next();

        final AllNowsReferenceDataHelper allNows = setupNowsReferenceData(orderDate);

        final InitiateHearingCommandHelper initiateHearingCommandHelper = h(initiateHearing(getRequestSpec(), standardInitiateHearingTemplate()));

        updateDefendantAndChangeVerdict(initiateHearingCommandHelper);

        SaveDraftResultCommand saveDraftResultCommand = saveDraftResultCommandTemplate(initiateHearingCommandHelper.it(), orderDate, now());

        final uk.gov.justice.core.courts.Hearing hearing = initiateHearingCommandHelper.getHearing();

        stubCourtRoom(hearing);

        final UpdatePleaCommandHelper updatePleaCommand = updatePleaWithChangingConvictionDate(initiateHearingCommandHelper);

        final CrackedIneffectiveTrial expectedTrialType = getExpectedTrialType(initiateHearingCommandHelper, updatePleaCommand, updatePleaCommand.getFirstPleaDate());

        try (final EventListener publicEventResulted = listenFor("public.hearing.resulted")
                .withFilter(convertStringTo(PublicHearingResulted.class, isBean(PublicHearingResulted.class)
                        .with(PublicHearingResulted::getHearing, isBean(Hearing.class)
                                .with(Hearing::getId, is(initiateHearingCommandHelper.getHearingId()))
                                .with(Hearing::getCrackedIneffectiveTrial, is(expectedTrialType))
                                .with(Hearing::getProsecutionCases, first(isBean(ProsecutionCase.class)
                                        .with(ProsecutionCase::getDefendants, first(isBean(Defendant.class)
                                                .with(Defendant::getOffences, first(isBean(Offence.class)
                                                        .with(Offence::getJudicialResults, first(isBean(JudicialResult.class)
                                                                .with(JudicialResult::getCanBeSubjectOfBreach, is(true))
                                                                .with(JudicialResult::getLevel, is("O"))))))))))
                                .with(Hearing::getDefendantAttendance, first(isBean(DefendantAttendance.class)
                                        .with(DefendantAttendance::getAttendanceDays, first(isBean(AttendanceDay.class)
                                                .with(AttendanceDay::getAttendanceType, is(AttendanceType.IN_PERSON))))))
                                .with(Hearing::getCourtCentre, isBean(CourtCentre.class)
                                        .with(CourtCentre::getId, is(hearing.getCourtCentre().getId()))))))) {

            completeSetupAndShareResults(allNows, initiateHearingCommandHelper, saveDraftResultCommand, orderDate);
            assertPublicHearingResultedHasVerdictTypeInformation(publicEventResulted, expectedTrialType, hearing);
        }
    }

    @Test
    public void shouldShareResultsWithClearVerdictTypeInformation() {

        LocalDate orderDate = PAST_LOCAL_DATE.next();

        final AllNowsReferenceDataHelper allNows = setupNowsReferenceData(orderDate);

        final InitiateHearingCommandHelper initiateHearingCommandHelper = h(UseCases.initiateHearing(getRequestSpec(), standardInitiateHearingTemplate()));

        final CommandHelpers.UpdateVerdictCommandHelper updateVerdictCommandHelper = updateDefendantAndChangeVerdict(initiateHearingCommandHelper);

        SaveDraftResultCommand saveDraftResultCommand = saveDraftResultCommandTemplate(initiateHearingCommandHelper.it(), orderDate, LocalDate.now());

        final uk.gov.justice.core.courts.Hearing hearing = initiateHearingCommandHelper.getHearing();

        stubCourtRoom(hearing);

        final CommandHelpers.UpdatePleaCommandHelper updatePleaCommand = updatePleaWithChangingConvictionDate(initiateHearingCommandHelper);

        final CrackedIneffectiveTrial expectedTrialType = getExpectedTrialType(initiateHearingCommandHelper, updatePleaCommand , updatePleaCommand.getFirstPleaDate());

        try (final EventListener publicEventResulted = listenFor("public.hearing.resulted")
                .withFilter(convertStringTo(PublicHearingResulted.class, isBean(PublicHearingResulted.class)
                        .with(PublicHearingResulted::getHearing, isBean(Hearing.class)
                                .with(Hearing::getId, is(initiateHearingCommandHelper.getHearingId()))
                                .with(Hearing::getCrackedIneffectiveTrial, is(expectedTrialType))
                                .with(Hearing::getProsecutionCases, first(isBean(ProsecutionCase.class)
                                        .with(ProsecutionCase::getDefendants, first(isBean(Defendant.class)
                                                .with(Defendant::getOffences, first(isBean(Offence.class)
                                                        .with(Offence::getJudicialResults, first(isBean(JudicialResult.class)
                                                                .with(JudicialResult::getCanBeSubjectOfBreach, is(true))
                                                                .with(JudicialResult::getLevel, is("O"))))))))))
                                .with(Hearing::getDefendantAttendance, first(isBean(DefendantAttendance.class)
                                        .with(DefendantAttendance::getAttendanceDays, first(isBean(AttendanceDay.class)
                                                .with(AttendanceDay::getAttendanceType, is(AttendanceType.IN_PERSON))))))
                                .with(Hearing::getCourtCentre, isBean(CourtCentre.class)
                                        .with(CourtCentre::getId, is(hearing.getCourtCentre().getId()))))))) {

            completeSetupAndShareResults(allNows, initiateHearingCommandHelper, saveDraftResultCommand, orderDate);
            assertPublicHearingResultedHasVerdictTypeInformation(publicEventResulted, expectedTrialType, hearing);

        }

        final CommandHelpers.UpdateVerdictCommandHelper updateVerdict = h(UseCases.updateVerdict(getRequestSpec(), initiateHearingCommandHelper.getHearingId(),
                updateVerdictTemplate(
                        initiateHearingCommandHelper.getHearingId(),
                        initiateHearingCommandHelper.getFirstOffenceForFirstDefendantForFirstCase().getId()
                )));

        Queries.getHearingPollForMatch(initiateHearingCommandHelper.getHearingId(), DEFAULT_POLL_TIMEOUT_IN_SEC, isBean(HearingDetailsResponse.class)
                .with(HearingDetailsResponse::getHearing, isBean(Hearing.class)
                        .with(Hearing::getId, is(initiateHearingCommandHelper.getHearingId()))
                        .with(Hearing::getProsecutionCases, first(isBean(ProsecutionCase.class)
                                .with(ProsecutionCase::getDefendants, first(isBean(Defendant.class)
                                        .with(Defendant::getOffences, first(isBean(Offence.class)
                                                .with(Offence::getId, is(updateVerdict.getFirstVerdict().getOffenceId()))
                                                .with(Offence::getVerdict, is(nullValue()))
                                        ))
                                ))
                        ))
                )
        );
    }

    @Test
    @Disabled("Temporarily disabled as Feature Toggle tests are not working on Jenkins master pipeline")
    public void shouldShareResultsPerDay() {

        LocalDate orderDate = PAST_LOCAL_DATE.next();

        final AllNowsReferenceDataHelper allNows = setupNowsReferenceData(orderDate);

        final InitiateHearingCommandHelper initiateHearingCommandHelper = h(initiateHearing(getRequestSpec(), standardInitiateHearingTemplate()));

        final UpdateVerdictCommandHelper updateVerdictCommandHelper = updateDefendantAndChangeVerdict(initiateHearingCommandHelper);

        SaveDraftResultCommand saveDraftResultCommand = saveDraftResultCommandTemplate(initiateHearingCommandHelper.it(), orderDate, now());

        final uk.gov.justice.core.courts.Hearing hearing = initiateHearingCommandHelper.getHearing();

        hearing.getProsecutionCases().forEach(prosecutionCase -> stubLjaDetails(hearing.getCourtCentre(), prosecutionCase.getProsecutionCaseIdentifier().getProsecutionAuthorityId()));
        hearing.getCourtApplications().get(0).getCourtApplicationCases().forEach(prosecutionCase -> stubLjaDetails(hearing.getCourtCentre(), prosecutionCase.getProsecutionCaseIdentifier().getProsecutionAuthorityId()));
        hearing.getCourtApplications().get(0).getCourtOrder().getCourtOrderOffences().forEach(offence -> stubLjaDetails(hearing.getCourtCentre(), offence.getProsecutionCaseIdentifier().getProsecutionAuthorityId()));

        stubCourtRoom(hearing);

        final LocalDate convictionDateBasedOnVerdict = updateVerdictCommandHelper.getFirstVerdict().getVerdictDate();

        final CrackedIneffectiveTrial expectedTrialType = getExpectedTrialType(initiateHearingCommandHelper, updatePleaWithChangingConvictionDate(initiateHearingCommandHelper), convictionDateBasedOnVerdict);

        try (final EventListener publicEventResulted = listenFor("public.events.hearing.hearing-resulted")
                .withFilter(convertStringTo(PublicHearingResultedV2.class, isBean(PublicHearingResultedV2.class)
                        .with(PublicHearingResultedV2::getHearing, isBean(Hearing.class)
                                .with(Hearing::getId, is(initiateHearingCommandHelper.getHearingId()))
                                .with(Hearing::getCrackedIneffectiveTrial, is(expectedTrialType))
                                .with(Hearing::getDefendantAttendance, first(isBean(DefendantAttendance.class)
                                        .with(DefendantAttendance::getAttendanceDays, first(isBean(AttendanceDay.class)
                                                .with(AttendanceDay::getAttendanceType, is(AttendanceType.IN_PERSON))))))
                                .with(Hearing::getCourtCentre, isBean(CourtCentre.class)
                                        .with(CourtCentre::getId, is(hearing.getCourtCentre().getId()))))))) {

            completeSetupAndShareResultsPerDay(allNows, initiateHearingCommandHelper, saveDraftResultCommand, orderDate);
            assertPublicHearingResultedHasVerdictTypeInformationV2(publicEventResulted, expectedTrialType, hearing);
        }
    }

    @Test
    public void shouldShareResultsPerDayWithHmiSlotsWhenNullValuesInShadowListedOffences() {

        LocalDate orderDate = now();

        setupNowsReferenceData(orderDate);

        final InitiateHearingCommandHelper initiateHearingCommandHelper = h(initiateHearing(getRequestSpec(), standardInitiateHearingTemplate()));

        updateDefendantAndChangeVerdict(initiateHearingCommandHelper);

        SaveDraftResultCommand saveDraftResultCommandWithNullShadowList = saveDraftResultCommandTemplateWithHmiSlotsAndNullShadowListed(initiateHearingCommandHelper.it(), orderDate, now());

        final uk.gov.justice.core.courts.Hearing hearing = initiateHearingCommandHelper.getHearing();

        hearing.getProsecutionCases().forEach(prosecutionCase -> stubLjaDetails(hearing.getCourtCentre(), prosecutionCase.getProsecutionCaseIdentifier().getProsecutionAuthorityId()));
        hearing.getCourtApplications().get(0).getCourtApplicationCases().forEach(prosecutionCase -> stubLjaDetails(hearing.getCourtCentre(), prosecutionCase.getProsecutionCaseIdentifier().getProsecutionAuthorityId()));
        hearing.getCourtApplications().get(0).getCourtOrder().getCourtOrderOffences().forEach(offence -> stubLjaDetails(hearing.getCourtCentre(), offence.getProsecutionCaseIdentifier().getProsecutionAuthorityId()));

        stubCourtRoom(hearing);

        try (final EventListener publicEventResulted = listenFor("public.events.hearing.hearing-resulted")
                .withFilter(convertStringTo(PublicHearingResultedV2.class, isBean(PublicHearingResultedV2.class)
                        .with(PublicHearingResultedV2::getHearing, isBean(Hearing.class)
                                .with(Hearing::getId, is(initiateHearingCommandHelper.getHearingId()))
                                .with(Hearing::getCourtCentre, isBean(CourtCentre.class)
                                        .with(CourtCentre::getId, is(hearing.getCourtCentre().getId()))))))) {

            completeSetupAndShareResultsPerDayWithHmi(initiateHearingCommandHelper, saveDraftResultCommandWithNullShadowList);

            final JsonPath publicHearingResulted = publicEventResulted.waitFor();

            assertThat(publicHearingResulted.getBoolean("isReshare"), is(false));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].judicialResults[0].nextHearing.hmiSlots[0].startTime"), is("2020-08-25T10:00:00.000Z"));
            assertThat(publicHearingResulted.getList("shadowListedOffences"), hasSize(0));
        }
    }

    @Test
    public void shouldShareResultsWithIndicatedPleaInformationPopulatedFromIndicatedGuiltyPlea() {

        LocalDate orderDate = PAST_LOCAL_DATE.next();
        final AllNowsReferenceDataHelper allNows = setupNowsReferenceData(orderDate);

        final InitiateHearingCommandHelper initiateHearingCommandHelper = h(initiateHearing(getRequestSpec(), standardInitiateHearingTemplateForIndicatedPlea(null, false)));

        SaveDraftResultCommand saveDraftResultCommand = saveDraftResultCommandTemplate(initiateHearingCommandHelper.it(), orderDate, now());

        final uk.gov.justice.core.courts.Hearing hearing = initiateHearingCommandHelper.getHearing();

        stubCourtRoom(hearing);

        final UUID caseId = hearing.getProsecutionCases().get(0).getId();
        final UUID offenceId = hearing.getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getId();
        final UpdatePleaCommandHelper updatedPlea;
        try (final EventListener publicHearingPleaUpdatedListener = listenFor("public.hearing.hearing-offence-plea-updated")
                .withFilter(isJson(
                        withJsonPath("$.pleaModel.plea.offenceId", is(offenceId.toString())
                        )
                ))
        ) {

            updatedPlea = new UpdatePleaCommandHelper(
                    updatePleaNoAdditionalCheck(getRequestSpec(), hearing.getId(),
                            updatePleaTemplate(hearing.getId(), offenceId,
                                    hearing.getProsecutionCases().get(0).getDefendants().get(0).getId(), caseId, null, "INDICATED_GUILTY", false, null))
            );

            publicHearingPleaUpdatedListener.waitFor();
        }

        try (final EventListener publicEventResulted = listenFor("public.hearing.resulted")
                .withFilter(convertStringTo(PublicHearingResulted.class, isBean(PublicHearingResulted.class)
                        .with(PublicHearingResulted::getHearing, isBean(Hearing.class)
                                .with(Hearing::getId, is(initiateHearingCommandHelper.getHearingId()))
                                .with(Hearing::getCourtCentre, isBean(CourtCentre.class)
                                        .with(CourtCentre::getId, is(hearing.getCourtCentre().getId()))))))) {

            completeSetupAndShareResults(allNows, initiateHearingCommandHelper, saveDraftResultCommand, orderDate);
            assertPublicHearingResultedHasIndicatedPleaInformation(publicEventResulted, hearing, updatedPlea.getPlea());
        }
    }

    @Test
    public void shareResults_shouldPublishResults_andVariantsShouldBeDrivenFromCompletedResultLines_andShouldPersistNows() {

        LocalDate orderDate = PAST_LOCAL_DATE.next();

        shareResults_shouldPublishResults_andVariantsShouldBeDrivenFromCompletedResultLines_andShouldPersistNows(false, orderDate);
    }

    @Test
    public void shareResults_whenAllOffencesAreDismissedOrWithdrawnInSingleHearing_expectRaisePublicEventForDefendantCaseWithDrawnOrDismissed() {
        //Given
        //Hearing Initiated
        LocalDate orderDate = PAST_LOCAL_DATE.next();
        setupNowsReferenceData(orderDate);
        final Pair<InitiateHearingCommandHelper, List<Target>> returnValues = givenHearingInitiatedWithDismissedResultDef(asList(WITHDRAWN_RESULT_DEF_ID, DISMISSED_RESULT_DEF_ID), orderDate);
        final InitiateHearingCommandHelper initiateHearingCommandHelper = returnValues.getLeft();
        final List<Target> targets = returnValues.getRight();
        try (final EventListener publicEventForDefendantCaseWithdrawnOrDismissed = getPublicEventForDefendantCaseWithdrawnOrDismissed(initiateHearingCommandHelper)) {
            //When
            // Hearing result shared first with time with first offence as Dismissed and second offence result as adjourned.
            shareResults(getRequestSpec(), initiateHearingCommandHelper.getHearingId(), with(
                    basicShareResultsCommandTemplate(),
                    command -> command.setCourtClerk(getCourtClerk())
            ), targets);

            //Then
            publicEventForDefendantCaseWithdrawnOrDismissed.waitFor();
        }
    }

    @Test
    public void shareResults_whenAllOffencesAreDismissedInMultipleHearing_expectRaisePublicEventForDefendantCaseWithdrawnOrDismissed() {

        //Given
        // Hearing Initiated
        LocalDate orderDate = PAST_LOCAL_DATE.next();
        final AllNowsReferenceDataHelper allNows = setupNowsReferenceData(orderDate);
        final Pair<InitiateHearingCommandHelper, List<Target>> returnValues = givenHearingInitiatedWithDismissedResultDef(asList(allNows.getFirstPrimaryResultDefinitionId(), DISMISSED_RESULT_DEF_ID), orderDate);
        final InitiateHearingCommandHelper initiateHearingCommandHelper = returnValues.getLeft();
        final List<Target> targets = returnValues.getRight();
        try (final EventListener publicEventForDefendantCaseWithdrawnOrDismissed = getPublicEventForDefendantCaseWithdrawnOrDismissed(initiateHearingCommandHelper)) {

            //when
            // Hearing result shared first with time with first offence as Dismissed and second offence result as withdrawn.
            shareResults(getRequestSpec(), initiateHearingCommandHelper.getHearingId(), with(
                    basicShareResultsCommandTemplate(),
                    command -> command.setCourtClerk(getCourtClerk())
            ), targets);

            //Test data creation for another hearing result shared
            //given
            targets.clear();
            orderDate = PAST_LOCAL_DATE.next();

            setupNowsReferenceData(orderDate, allNows.it());

            final AllResultDefinitionsReferenceDataHelper refDataHelper = setupResultDefinitionsReferenceData(orderDate, singletonList(DISMISSED_RESULT_DEF_ID));

            final SaveDraftResultCommand saveDraftResultCommand = saveDraftResultCommandTemplate(initiateHearingCommandHelper.it(), orderDate, now());
            setResultLine(saveDraftResultCommand.getTarget().getResultLines().get(0), findPrompt(refDataHelper, DISMISSED_RESULT_DEF_ID), DISMISSED_RESULT_DEF_ID, orderDate);
            targets.add(saveDraftResultCommand.getTarget());

            //when
            shareResults(getRequestSpec(), initiateHearingCommandHelper.getHearingId(), with(
                    basicShareResultsCommandTemplate(),
                    command -> command.setCourtClerk(getCourtClerk())
            ), targets);

            //then
            publicEventForDefendantCaseWithdrawnOrDismissed.waitFor();
        }
    }

    /**
     * DDCH -Defendant details changed, if there are any changes to the defendant in name (Include
     * first name, last name, middle name) or Organisation name, address, date of birth ,
     * nationality from last hearing then when sharing results application should send "DDCH" result
     * in SPI OUT
     */
    @Test
    public void shareResultShouldNotPublishDDCHResultsWhenInitiateHearingHaveDDCHJudicialResult() {

        //Given and When
        InitiateHearingCommand initiateHearing = standardInitiateHearingTemplateWithDefendantJudicialResults();

        final List<Target> targets = new ArrayList<>();

        final InitiateHearingCommandHelper hearingOne = createInitiateHearingCommandHelper(initiateHearing, targets);

        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        //Then
        shareResultsShouldNotHaveDDCH(targets, hearingOne);

    }

    @Test
    public void shareResultShouldPublishDDCHResultsOnInitialShareAndNotForAmendAndReshare() throws Exception {

        //Given
        InitiateHearingCommand initiateHearing = standardInitiateHearingTemplate();

        LocalDate orderDate = PAST_LOCAL_DATE.next();
        final AllNowsReferenceDataHelper allNows = setupNowsReferenceData(orderDate);
        final UUID firstNowNonMandatoryResultDefinitionId = getResultDefinitionId(allNows, false);
        final UUID secondNowPrimaryResultDefinitionId = getResultDefinitionId(allNows, true);
        final AllResultDefinitionsReferenceDataHelper resultDefHelper = setupResultDefinitionsReferenceData(orderDate, asList(firstNowNonMandatoryResultDefinitionId, secondNowPrimaryResultDefinitionId));

        final List<Target> targets = new ArrayList<>();

        final InitiateHearingCommandHelper hearingOne = createInitiateHearingCommandHelper(initiateHearing, targets);

        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        //And
        updateDefendantDetails(initiateHearing, hearingOne, "Test", "Test");

        //And
        shareAndVerifyDDCH(targets, hearingOne);


        // Amend and reshare
        final SaveDraftResultCommand saveDraftResultCommand2 = saveDraftResultCommandTemplate(hearingOne.it(), orderDate, orderDate);

        saveDraftResultCommand2.getTarget().setResultLines(asList(
                getAmendedResultLine(firstNowNonMandatoryResultDefinitionId, findPrompt(resultDefHelper, firstNowNonMandatoryResultDefinitionId), orderDate),
                getAmendedResultLine(secondNowPrimaryResultDefinitionId, findPrompt(resultDefHelper, secondNowPrimaryResultDefinitionId), orderDate)
        ));
        saveDraftResultCommand2.getTarget().setTargetId(targets.get(0).getTargetId());
        targets.add(saveDraftResultCommand2.getTarget());

        amendResultsToShare(hearingOne, targets);

        shareResultsShouldNotHaveDDCH(targets, hearingOne);

        // Update defendant details and amend and reshare
        updateDefendantDetails(initiateHearing, hearingOne, "Test2", "Test");

        final SaveDraftResultCommand saveDraftResultCommand3 = saveDraftResultCommandTemplate(hearingOne.it(), orderDate, orderDate);

        saveDraftResultCommand3.getTarget().setResultLines(asList(
                getAmendedResultLine(firstNowNonMandatoryResultDefinitionId, findPrompt(resultDefHelper, firstNowNonMandatoryResultDefinitionId), orderDate),
                getAmendedResultLine(secondNowPrimaryResultDefinitionId, findPrompt(resultDefHelper, secondNowPrimaryResultDefinitionId), orderDate)
        ));
        saveDraftResultCommand3.getTarget().setTargetId(targets.get(0).getTargetId());
        targets.add(saveDraftResultCommand3.getTarget());

        shareResultsShouldNotHaveDDCH(targets, hearingOne);
    }

    @Test
    public void shareResultShouldPublishOffenceDateCode() throws Exception {

        //Given
        final Integer offenceDateCode = 4;
        InitiateHearingCommand initiateHearing = standardInitiateHearingTemplateWithOffenceDateCode(offenceDateCode);

        final List<Target> targets = new ArrayList<>();

        final InitiateHearingCommandHelper hearingOne = createInitiateHearingCommandHelper(initiateHearing, targets);

        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        //When
        updateDefendantDetails(initiateHearing, hearingOne, "Test", "Test");

        //Then
        shareAndVerifyOffenceDateCode(targets, hearingOne, offenceDateCode);

    }

    @Test
    public void shareResultShouldPublishAddDefendantOffenceDateCode() throws Exception {

        //Given
        final Integer offenceDateCode = 4;
        InitiateHearingCommand initiateHearing = standardInitiateHearingTemplateWithOffenceDateCode(offenceDateCode);

        HearingDay hearingDay = initiateHearing.getHearing().getHearingDays().get(0);
        hearingDay.setSittingDay(ZonedDateTime.now().plusDays(1));

        final List<Target> targets = new ArrayList<>();

        final InitiateHearingCommandHelper hearingOne = createInitiateHearingCommandHelper(initiateHearing, targets);

        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());
        final Integer newOffenceDateCode = 3;

        //When

        updateDefendantDetails(initiateHearing, hearingOne, "Test", "Test");

        addDefendant(hearingOne, newOffenceDateCode);

        //Then
        shareAndVerifyOffenceDateCode(targets, hearingOne, offenceDateCode, newOffenceDateCode);

    }

    @Test
    public void shareResultShouldPublishOffenceDateCodeAfterNewOffenceAdded() throws Exception {

        //Given

        final Integer offenceDateCode = 4;
        InitiateHearingCommand initiateHearing = standardInitiateHearingTemplateWithOffenceDateCode(offenceDateCode);

        final List<Target> targets = new ArrayList<>();

        final InitiateHearingCommandHelper hearingOne = createInitiateHearingCommandHelper(initiateHearing, targets);

        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        //When
        updateDefendantDetails(initiateHearing, hearingOne, "Test", "Test");

        final Integer newOffenceDateCode = 3;

        addOffence(hearingOne, newOffenceDateCode);

        //Then
        shareAndVerifyMultiOffenceOffenceDateCode(targets, hearingOne, offenceDateCode, newOffenceDateCode);

    }

    @Test
    public void shareResultShouldPublishOffenceDateCodeAfterOffenceUpdated() throws Exception {

        //Given
        final Integer offenceDateCode = 4;
        InitiateHearingCommand initiateHearing = standardInitiateHearingTemplateWithOffenceDateCode(offenceDateCode);

        final List<Target> targets = new ArrayList<>();

        final InitiateHearingCommandHelper hearingOne = createInitiateHearingCommandHelper(initiateHearing, targets);

        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        //When
        updateDefendantDetails(initiateHearing, hearingOne, "Test", "Test");

        final Integer newOffenceDateCode = 3;

        updateOffence(hearingOne, newOffenceDateCode);

        //Then
        shareAndVerifyMultiOffenceOffenceDateCode(targets, hearingOne, newOffenceDateCode);

    }

    @Test
    public void shareResultShouldPublishDefenceAssociationWhenDefenceAssociationAdded() throws Exception {

        //Given

        InitiateHearingCommand initiateHearing = standardInitiateHearingTemplate();

        final List<Target> targets = new ArrayList<>();

        final InitiateHearingCommandHelper hearingOne = createInitiateHearingCommandHelper(initiateHearing, targets);

        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        //When
        updateDefendantDetailsWithDefenceAssociation(initiateHearing, hearingOne, "Test", TRUE, "Test Ltd");

        //Then
        shareAndVerifyDefenceAssociation(targets, hearingOne);

    }

    //@Test
    public void shareResults_shouldSurfaceResultsLinesInGetHearings_resultLinesShouldBeAsLastSubmittedOnly() {

        LocalDate orderDate = PAST_LOCAL_DATE.next();
        final AllNowsReferenceDataHelper allNows = setupNowsReferenceData(orderDate);
        setupResultDefinitionsReferenceData(orderDate, singletonList(allNows.getFirstNowDefinitionFirstResultDefinitionId()));

        final InitiateHearingCommandHelper hearingOne = h(initiateHearing(getRequestSpec(), standardInitiateHearingTemplate()));

        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        final SaveDraftResultCommand saveDraftResultCommand = saveDraftResultCommandTemplate(hearingOne.it(), orderDate, orderDate);

        saveDraftResultCommand.getTarget().setResultLines(
                asList(standardResultLineTemplate(randomUUID(), randomUUID(), orderDate).build(),
                        standardResultLineTemplate(randomUUID(), randomUUID(), orderDate).build())
        );

        saveDraftResultCommand.getTarget().setResultLines(
                singletonList(saveDraftResultCommand.getTarget().getResultLines().get(0))
        );

        saveDraftResultCommand.getTarget().setDraftResult("draft result version 2");
    }

    @Test
    public void shouldShareResultsInWelsh() {

        //Given
        //Hearing Initiated

        LocalDate orderDate = PAST_LOCAL_DATE.next();
        setupNowsReferenceData(orderDate);

        final AllResultDefinitionsReferenceDataHelper refDataHelper = setupResultDefinitionsReferenceData(orderDate, singletonList(GUILTY_RESULT_DEF_ID));

        InitiateHearingCommand initiateHearingCommand = welshInitiateHearingTemplate();

        addOffenceToInitiateHearingCommand(initiateHearingCommand, INDICATED_GUILTY);

        final InitiateHearingCommandHelper hearingCommandHelper = h(initiateHearing(getRequestSpec(), initiateHearingCommand));

        final Hearing hearing = hearingCommandHelper.getHearing();

        stubCourtCentre(hearingCommandHelper.getHearing());

        final SaveDraftResultCommand saveDraftResultCommand = saveDraftResultCommandTemplate(hearingCommandHelper.it(), orderDate, orderDate);

        setResultLine(saveDraftResultCommand.getTarget().getResultLines().get(0), findPrompt(refDataHelper, GUILTY_RESULT_DEF_ID), GUILTY_RESULT_DEF_ID, orderDate);

        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        try (final EventListener publicEventResulted = listenFor("public.hearing.resulted")
                .withFilter(convertStringTo(PublicHearingResulted.class, isBean(PublicHearingResulted.class)
                        .with(PublicHearingResulted::getHearing, isBean(Hearing.class)
                                .with(Hearing::getId, is(hearingCommandHelper.getHearingId()))
                                .with(Hearing::getHearingLanguage, is(HearingLanguage.WELSH))
                                .with(Hearing::getType, isBean(HearingType.class)
                                        .with(HearingType::getWelshDescription, is(hearing.getType().getWelshDescription())))
                                .with(Hearing::getCourtCentre, isBean(CourtCentre.class)
                                        .with(CourtCentre::getId, is(hearing.getCourtCentre().getId()))
                                        .with(CourtCentre::getWelshRoomName, is(hearing.getCourtCentre().getWelshRoomName()))
                                        .with(CourtCentre::getWelshName, is(hearing.getCourtCentre().getWelshName()))))))) {


            shareResults(getRequestSpec(), hearingCommandHelper.getHearingId(), with(
                    basicShareResultsCommandTemplate(),
                    command -> command.setCourtClerk(getCourtClerk())
            ), singletonList(saveDraftResultCommand.getTarget()));

            final JsonPath jsonPath = publicEventResulted.waitFor();

            final List<HashMap> defendantReferralReasons = jsonPath.getList("hearing.defendantReferralReasons", HashMap.class);
            assertThat(defendantReferralReasons.get(0).get("welshDescription").toString(), is(hearing.getDefendantReferralReasons().get(0).getWelshDescription()));
            final String actualOffenceTitleWelsh = jsonPath.getString("hearing.prosecutionCases[0].defendants[0].offences[0].offenceTitleWelsh");
            final String expectedOffenceTitleWelsh = hearing.getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getOffenceTitleWelsh();
            assertThat(actualOffenceTitleWelsh, is(expectedOffenceTitleWelsh));
            assertThat(jsonPath.getString("hearing.prosecutionCases[0].defendants[0].offences[0].judicialResults[0].level"), is("O"));
            assertThat(jsonPath.getString("hearing.prosecutionCases[0].defendants[0].offences[0].judicialResults[0].canBeSubjectOfBreach"), is("true"));
            assertThat(jsonPath.getString("hearing.prosecutionCases[0].defendants[0].offences[0].judicialResults[0].canBeSubjectOfVariation"), is("true"));
        }
    }

    @Test
    public void shouldSaveDraftResultsForApplication() {

        LocalDate orderDate = PAST_LOCAL_DATE.next();
        final AllNowsReferenceDataHelper allNows = setupNowsReferenceData(orderDate);

        final AllResultDefinitionsReferenceDataHelper refDataHelper = setupResultDefinitionsReferenceData(orderDate, singletonList(allNows.getFirstPrimaryResultDefinitionId()));

        final List<CourtApplication> courtApplications = Collections.singletonList(new HearingFactory().courtApplication().build());

        final InitiateHearingCommandHelper hearingOne = h(initiateHearing(getRequestSpec(), standardInitiateHearingWithApplicationTemplate(courtApplications)));

        stubCourtCentre(hearingOne.getHearing());

        createFirstProsecutionCounsel(hearingOne);

        changeConvictionDate(hearingOne);

        final SaveDraftResultCommand saveDraftResultCommand = saveDraftResultCommandTemplateWithApplication(hearingOne.it(), orderDate);

        setResultLine(saveDraftResultCommand.getTarget().getResultLines().get(0), findPrompt(refDataHelper, allNows.getFirstPrimaryResultDefinitionId()), allNows.getFirstPrimaryResultDefinitionId(), orderDate);

        final List<Target> targets = new ArrayList<>();

        targets.add(saveDraftResultCommand.getTarget());

        testSaveDraftResult(saveDraftResultCommand);

        getDraftResultsPollForMatch(hearingOne.getHearing().getId(), isBean(TargetListResponse.class)
                .with(TargetListResponse::getTargets, first(isBean(Target.class).with(Target::getDraftResult, is("{}")))));
    }

    @Test
    @Disabled("Temporarily disabled as Feature Toggle tests are not working on Jenkins master pipeline")
    public void shouldSaveDraftResultsForApplicationFeatureEnabled() {

        final LocalDate orderDate = PAST_LOCAL_DATE.next();
        final LocalDate hearingDay = now();

        final AllNowsReferenceDataHelper allNows = setupNowsReferenceData(orderDate);

        final AllResultDefinitionsReferenceDataHelper refDataHelper = setupResultDefinitionsReferenceData(orderDate, singletonList(allNows.getFirstPrimaryResultDefinitionId()));

        final List<CourtApplication> courtApplications = Collections.singletonList(new HearingFactory().courtApplication().build());

        final InitiateHearingCommandHelper hearingOne = h(initiateHearing(getRequestSpec(), standardInitiateHearingWithApplicationTemplate(courtApplications)));

        stubCourtCentre(hearingOne.getHearing());

        createFirstProsecutionCounsel(hearingOne);

        changeConvictionDate(hearingOne);

        final SaveDraftResultCommand saveDraftResultCommand = saveDraftResultCommandTemplateWithApplication(hearingOne.it(), orderDate, hearingDay);

        setResultLine(saveDraftResultCommand.getTarget().getResultLines().get(0), findPrompt(refDataHelper, allNows.getFirstPrimaryResultDefinitionId()), allNows.getFirstPrimaryResultDefinitionId(), orderDate);

        final List<Target> targets = new ArrayList<>();

        targets.add(saveDraftResultCommand.getTarget());

        saveDaysDraftResult(saveDraftResultCommand);

        getDraftResultsPollForMatch(hearingOne.getHearing().getId(), isBean(TargetListResponse.class)
                .with(TargetListResponse::getTargets, first(isBean(Target.class).with(Target::getDraftResult, is("draft results content")))));
    }

    @Test
    public void shouldSaveDraftResultsForApplicationOffence() {

        LocalDate orderDate = PAST_LOCAL_DATE.next();
        final AllNowsReferenceDataHelper allNows = setupNowsReferenceData(orderDate);

        final AllResultDefinitionsReferenceDataHelper refDataHelper = setupResultDefinitionsReferenceData(orderDate, singletonList(allNows.getFirstPrimaryResultDefinitionId()));

        final List<CourtApplication> courtApplications = Collections.singletonList(new HearingFactory().courtApplication().build());

        final InitiateHearingCommandHelper hearingOne = h(initiateHearing(getRequestSpec(), standardInitiateHearingWithApplicationTemplate(courtApplications)));

        stubCourtCentre(hearingOne.getHearing());
        stubOrganisationUnit(hearingOne.getHearing().getHearingDays()
                .stream()
                .map(HearingDay::getCourtCentreId)
                .map(UUID::toString)
                .collect(Collectors.joining()));
        hearingOne.getHearing().getHearingDays()
                .stream()
                .map(HearingDay::getCourtCentreId)
                .map(UUID::toString)
                .forEach(ReferenceDataStub::stubOrganisationUnit);

        createFirstProsecutionCounsel(hearingOne);

        changeConvictionDate(hearingOne);

        final SaveDraftResultCommand saveDraftResultCommand = saveDraftResultCommandTemplateWithApplicationAndOffence(hearingOne.it(), orderDate);

        setResultLine(saveDraftResultCommand.getTarget().getResultLines().get(0), findPrompt(refDataHelper, allNows.getFirstPrimaryResultDefinitionId()), allNows.getFirstPrimaryResultDefinitionId(), orderDate);

        final List<Target> targets = new ArrayList<>();

        targets.add(saveDraftResultCommand.getTarget());

        testSaveDraftResult(saveDraftResultCommand);

        getDraftResultsPollForMatch(hearingOne.getHearing().getId(), isBean(TargetListResponse.class)
                .with(TargetListResponse::getTargets, first(isBean(Target.class).with(Target::getDraftResult, is("{}")))));
    }

    @Test
    @Disabled("Temporarily disabled as Feature Toggle tests are not working on Jenkins master pipeline")
    public void shouldSaveDraftResultsForApplicationOffenceFeatureEnabled() {

        final LocalDate orderDate = PAST_LOCAL_DATE.next();
        final LocalDate hearingDay = now();

        final AllNowsReferenceDataHelper allNows = setupNowsReferenceData(orderDate);

        final AllResultDefinitionsReferenceDataHelper refDataHelper = setupResultDefinitionsReferenceData(orderDate, singletonList(allNows.getFirstPrimaryResultDefinitionId()));

        final List<CourtApplication> courtApplications = Collections.singletonList(new HearingFactory().courtApplication().build());

        final InitiateHearingCommandHelper hearingOne = h(initiateHearing(getRequestSpec(), standardInitiateHearingWithApplicationTemplate(courtApplications)));

        stubCourtCentre(hearingOne.getHearing());

        createFirstProsecutionCounsel(hearingOne);

        changeConvictionDate(hearingOne);

        final SaveDraftResultCommand saveDraftResultCommand = saveDraftResultCommandTemplateWithApplicationAndOffence(hearingOne.it(), orderDate, hearingDay);

        setResultLine(saveDraftResultCommand.getTarget().getResultLines().get(0), findPrompt(refDataHelper, allNows.getFirstPrimaryResultDefinitionId()), allNows.getFirstPrimaryResultDefinitionId(), orderDate);

        final List<Target> targets = new ArrayList<>();

        targets.add(saveDraftResultCommand.getTarget());

        saveDaysDraftResult(saveDraftResultCommand);

        getDraftResultsPollForMatch(hearingOne.getHearing().getId(), isBean(TargetListResponse.class)
                .with(TargetListResponse::getTargets, first(isBean(Target.class).with(Target::getDraftResult, is("draft results content")))));
    }

    @Test
    public void shareResults_shouldPublishResults_andAmendAndReShareResultsAgain() {

        LocalDate orderDate = PAST_LOCAL_DATE.next();
        final AllNowsReferenceDataHelper allNows = setupNowsReferenceData(orderDate);

        final AllResultDefinitionsReferenceDataHelper refDataHelper = setupResultDefinitionsReferenceData(orderDate, singletonList(allNows.getFirstPrimaryResultDefinitionId()));

        final InitiateHearingCommandHelper hearingOne = h(initiateHearing(getRequestSpec(), standardInitiateHearingTemplate()));

        stubCourtCentre(hearingOne.getHearing());

        createFirstProsecutionCounsel(hearingOne);

        changeConvictionDate(hearingOne);

        final SaveDraftResultCommand saveDraftResultCommand = saveDraftResultCommandTemplate(hearingOne.it(), orderDate, orderDate);

        setResultLine(saveDraftResultCommand.getTarget().getResultLines().get(0), findPrompt(refDataHelper, allNows.getFirstPrimaryResultDefinitionId()), allNows.getFirstPrimaryResultDefinitionId(), orderDate);

        final List<Target> targets = new ArrayList<>();

        targets.add(saveDraftResultCommand.getTarget());

        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        final uk.gov.justice.core.courts.Hearing hearing = hearingOne.getHearing();
        try (final EventListener publicEventResulted = listenFor("public.hearing.resulted")
                .withFilter(convertStringTo(PublicHearingResulted.class, isBean(PublicHearingResulted.class)
                        .with(PublicHearingResulted::getHearing, isBean(Hearing.class)
                                .with(Hearing::getId, is(hearingOne.getHearingId()))
                                .with(Hearing::getProsecutionCases, first(isBean(ProsecutionCase.class)
                                        .with(ProsecutionCase::getDefendants, first(isBean(Defendant.class)
                                                .with(Defendant::getOffences, first(isBean(Offence.class)
                                                        .with(Offence::getJudicialResults, first(isBean(JudicialResult.class)
                                                                .with(JudicialResult::getLevel, is("O"))
                                                                .with(JudicialResult::getCanBeSubjectOfBreach, is(true))
                                                                .with(JudicialResult::getCanBeSubjectOfVariation, is(true))))))))))
                                .with(Hearing::getCourtCentre, isBean(CourtCentre.class)
                                        .with(CourtCentre::getId, is(hearing.getCourtCentre().getId()))))))) {

            shareResults(getRequestSpec(), hearingOne.getHearingId(), with(
                    basicShareResultsCommandTemplate(),
                    command -> command.setCourtClerk(getCourtClerk())
            ), targets);

            publicEventResulted.waitFor();


            orderDate = PAST_LOCAL_DATE.next();
            //setup reference data for second ordered date
            setupNowsReferenceData(orderDate, allNows.it());

            final UUID firstNowNonMandatoryResultDefinitionId = getResultDefinitionId(allNows, false);
            final UUID secondNowPrimaryResultDefinitionId = getResultDefinitionId(allNows, true);


            //need to get out prompt label here or put in to create draft label
            final AllResultDefinitionsReferenceDataHelper resultDefHelper = setupResultDefinitionsReferenceData(orderDate, asList(firstNowNonMandatoryResultDefinitionId, secondNowPrimaryResultDefinitionId));

            final SaveDraftResultCommand saveDraftResultCommand2 = saveDraftResultCommandTemplate(hearingOne.it(), orderDate, orderDate);

            saveDraftResultCommand2.getTarget().setResultLines(asList(
                    getAmendedResultLine(firstNowNonMandatoryResultDefinitionId, findPrompt(resultDefHelper, firstNowNonMandatoryResultDefinitionId), orderDate),
                    getAmendedResultLine(secondNowPrimaryResultDefinitionId, findPrompt(resultDefHelper, secondNowPrimaryResultDefinitionId), orderDate)
            ));
            saveDraftResultCommand2.getTarget().setTargetId(targets.get(0).getTargetId());
            targets.add(saveDraftResultCommand2.getTarget());

            shareResults(getRequestSpec(), hearingOne.getHearingId(), with(
                    basicShareResultsCommandTemplate(),
                    command -> command.setCourtClerk(getCourtClerk())
            ), targets);

            publicEventResulted.waitFor();

            getHearingPollForMatch(hearing.getId(), DEFAULT_POLL_TIMEOUT_IN_SEC, isBean(HearingDetailsResponse.class)
                    .with(HearingDetailsResponse::getHearing, isBean(Hearing.class)
                            .with(Hearing::getId, is(hearing.getId()))
                            .with(Hearing::getHasSharedResults, is(true))));
        }
    }

    @Test
    public void shouldShareResultForAGivenResultDefinitionIDAndLabelsCombination() {
        final List<Pair<UUID, List<String>>> resultCodeAndPromptLabels = generateResultDefinitionAndLabelCombination();
        resultCodeAndPromptLabels.forEach(resultCodeAndPromptLabelsItem -> shareResultWithResultDefinitionAndLabel(resultCodeAndPromptLabelsItem.getKey(), resultCodeAndPromptLabelsItem.getValue()));
    }

    @Test
    public void shouldShareResultsWithShadowListedOffence() throws Exception {
        LocalDate orderDate = PAST_LOCAL_DATE.next();
        stubGetReferenceDataResultDefinitionsWithDefaultValues();

        final InitiateHearingCommand initiateHearing = standardInitiateHearingTemplateWithDefendantJudicialResultsForMagistrates();
        final UUID targetId = randomUUID();
        final InitiateHearingCommandHelper hearing = createInitiateHearingCommandHelperForNextHearing(initiateHearing, orderDate);

        stubCourtCentre(hearing.getHearing(), "1810");
        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        saveDraftResultsWithShadowListedFlag(hearing, targetId);
        shareResultsAndValidateShadowListedOffences(hearing);
    }

    @Test
    public void saveDraftResult_AndRemoveTargetAsSystemUser() {

        //Given
        LocalDate orderDate = PAST_LOCAL_DATE.next();
        final AllNowsReferenceDataHelper allNows = setupNowsReferenceData(orderDate);
        final AllResultDefinitionsReferenceDataHelper refDataHelper = setupResultDefinitionsReferenceData(orderDate, singletonList(allNows.getFirstPrimaryResultDefinitionId()));
        InitiateHearingCommand initiateHearing = standardInitiateHearingTemplate();

        final InitiateHearingCommandHelper hearingOne = h(initiateHearing(getRequestSpec(), initiateHearing));

        final SaveDraftResultCommand saveDraftResultCommand = saveDraftResultCommandTemplateWithApplication(hearingOne.it(), orderDate);

        setResultLine(saveDraftResultCommand.getTarget().getResultLines().get(0), findPrompt(refDataHelper, allNows.getFirstPrimaryResultDefinitionId()), allNows.getFirstPrimaryResultDefinitionId(), orderDate);

        final List<Target> targets = new ArrayList<>();

        targets.add(saveDraftResultCommand.getTarget());

        testSaveDraftResult(saveDraftResultCommand);

        getDraftResultsPollForMatch(hearingOne.getHearingId(), isBean(TargetListResponse.class)
                .with(TargetListResponse::getTargets, hasSize(1))
        );

        removeDraftTarget(hearingOne.getHearingId(), targets.get(0).getTargetId());

        getDraftResultsPollForMatch(hearingOne.getHearingId(), isBean(TargetListResponse.class)
                .with(TargetListResponse::getTargets, is(empty())));

    }

    @Test
    public void shouldUpdateOffencesWithPleaAndVerdictWhenApplicationCasesExist() {
        final LocalDate orderedDate = PAST_LOCAL_DATE.next();
        final UUID withDrawnResultDefId = fromString("14d66587-8fbe-424f-a369-b1144f1684e3");

        final CommandHelpers.InitiateHearingCommandHelper hearingCommand = getHearingCommandForApplicationCases(getUuidMapForMultipleCaseStructure());
        final Hearing hearing = hearingCommand.getHearing();

        final UUID hearingId = hearing.getId();
        final UUID offenceId = hearing.getCourtApplications().get(0).getCourtApplicationCases().get(0).getOffences().get(0).getId();
        final UUID courtApplicationId = hearing.getCourtApplications().get(0).getId();
        final UpdatePleaCommand hearingUpdatePleaCommand = updatePleaTemplate(hearing.getId(), offenceId,
                null, null, null, "NOT-GUILTY", false, null);

        updatePlea(getRequestSpec(), hearingId, offenceId, hearingUpdatePleaCommand, courtApplicationId);

        changeVerdict(hearingCommand, fromString(VERDICT_TYPE_GUILTY_ID), VERDICT_TYPE_GUILTY_CODE, offenceId);

        stubCourtRoomForApplication(hearing);

        final AllNowsReferenceDataHelper allNows = setupNowsReferenceData(orderedDate);
        final uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.resultdefinition.Prompt
                now1MandatoryResultDefinitionPrompt = getMandatoryNowResultDefPrompt(orderedDate, withDrawnResultDefId, allNows);

        final SaveDraftResultCommand saveDraftResultCommand = saveDraftResultCommandTemplateWithApplication(hearingCommand.it(), orderedDate);
        setPromptForSaveDraftResultCommand(now1MandatoryResultDefinitionPrompt, saveDraftResultCommand);

        final List<Target> targets = new ArrayList<>();
        targets.add(saveDraftResultCommand.getTarget());

        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        shareResultWithCourtClerk(hearing, targets);

        try (final EventListener publicEventResultedListener = listenFor("public.hearing.resulted")
                .withFilter(convertStringTo(PublicHearingResulted.class, isBean(PublicHearingResulted.class)
                        .with(PublicHearingResulted::getHearing, isBean(Hearing.class)
                                .with(Hearing::getId, is(hearing.getId())))))) {
            final JsonPath publicHearingResulted = publicEventResultedListener.waitFor();
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].courtApplicationCases[0].offences[0].isDisposed"), is("true"));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].courtApplicationCases[0].offences[0].verdict.verdictType.category"), is("Guilty"));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailStatus.code"), is("B"));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailStatus.description"), is("Conditional Bail"));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailStatus.id"), is(notNullValue()));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailReasons"), is("value1"));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailConditions"), containsString("resultLabel"));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailConditions"), containsString("promptLabel : value1"));
        }
    }

    @Test
    @Disabled("Temporarily disabled as Feature Toggle tests are not working on Jenkins master pipeline")
    public void shouldUpdateOffencesWithPleaAndVerdictWhenApplicationCasesExistFeatureEnabled() {
        final LocalDate orderedDate = PAST_LOCAL_DATE.next();
        final LocalDate hearingDay = now();
        final UUID withDrawnResultDefId = fromString("14d66587-8fbe-424f-a369-b1144f1684e3");

        final CommandHelpers.InitiateHearingCommandHelper hearingCommand = getHearingCommandForApplicationCases(getUuidMapForMultipleCaseStructure());
        final Hearing hearing = hearingCommand.getHearing();

        final UUID hearingId = hearing.getId();
        final UUID offenceId = hearing.getCourtApplications().get(0).getCourtApplicationCases().get(0).getOffences().get(0).getId();
        final UUID courtApplicationId = hearing.getCourtApplications().get(0).getId();
        final UpdatePleaCommand hearingUpdatePleaCommand = updatePleaTemplate(hearing.getId(), offenceId,
                null, null, null, "NOT-GUILTY", false, null);
        updatePlea(getRequestSpec(), hearingId, offenceId,
                hearingUpdatePleaCommand, courtApplicationId
        );

        changeVerdict(hearingCommand, fromString(VERDICT_TYPE_GUILTY_ID), VERDICT_TYPE_GUILTY_CODE, offenceId);

        stubCourtRoomForApplication(hearing);


        final AllNowsReferenceDataHelper allNows = setupNowsReferenceData(orderedDate);
        final uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.resultdefinition.Prompt
                now1MandatoryResultDefinitionPrompt = getMandatoryNowResultDefPrompt(orderedDate, withDrawnResultDefId, allNows);

        final SaveDraftResultCommand saveDraftResultCommand = saveDraftResultCommandTemplateWithApplication(hearingCommand.it(), orderedDate, hearingDay);
        setPromptForSaveDraftResultCommand(now1MandatoryResultDefinitionPrompt, saveDraftResultCommand);

        final List<Target> targets = new ArrayList<>();
        targets.add(saveDraftResultCommand.getTarget());

        saveDaysDraftResult(saveDraftResultCommand);

        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        shareDaysResultWithCourtClerk(hearing, targets, hearingDay);

        try (final EventListener publicEventResultedListener = listenFor("public.events.hearing.hearing-resulted")
                .withFilter(convertStringTo(PublicHearingResultedV2.class, isBean(PublicHearingResultedV2.class)
                        .with(PublicHearingResultedV2::getHearing, isBean(Hearing.class)
                                .with(Hearing::getId, is(hearing.getId())))))) {
            final JsonPath publicHearingResulted = publicEventResultedListener.waitFor();
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].courtApplicationCases[0].offences[0].isDisposed"), is("true"));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].courtApplicationCases[0].offences[0].verdict.verdictType.category"), is("Guilty"));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailStatus.code"), is("B"));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailStatus.description"), is("Conditional Bail"));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailStatus.id"), is(notNullValue()));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailReasons"), is("value1"));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailConditions"), containsString("resultLabel"));
            assertThat(publicHearingResulted.getString("hearing.courtApplications[0].subject.masterDefendant.personDefendant.bailConditions"), containsString("promptLabel : value1"));
        }
    }

    @Test
    public void shouldSaveDraftResultV2() throws IOException {
        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        final UUID hearingId = randomUUID();
        final UUID resultLineId = randomUUID();
        final String hearingDay = "2021-03-01";

        final String eventPayloadString = getStringFromResource("hearing.save-draft-result-v2.json")
                .replaceAll("RESULT_LINE_ID", resultLineId.toString())
                .replaceAll("HEARING_ID", hearingId.toString())
                .replaceAll("CASE_ID", randomUUID().toString())
                .replaceAll("OFFENCE_ID", randomUUID().toString());

        try (final EventListener publicEventResulted = listenFor(PUBLIC_HEARING_DRAFT_RESULT_SAVED)
                .withFilter(convertStringTo(PublicHearingDraftResultSaved.class, isBean(PublicHearingDraftResultSaved.class)
                        .with(PublicHearingDraftResultSaved::getHearingId, is(hearingId))))) {
            makeCommand(getRequestSpec(), "hearing.save-draft-result-v2")
                    .ofType("application/vnd.hearing.save-draft-result-v2+json")
                    .withArgs(hearingId, hearingDay)
                    .withPayload(eventPayloadString)
                    .executeSuccessfully();

            publicEventResulted.waitFor();
        }

        poll(requestParams(getURL("hearing.get-draft-result-v2", hearingId, hearingDay), "application/vnd.hearing.get-draft-result-v2+json")
                .withHeader(HeaderConstants.USER_ID, AbstractIT.getLoggedInUser()).build())
                .timeout(DEFAULT_POLL_TIMEOUT_IN_SEC, TimeUnit.SECONDS)
                .until(status().is(OK),
                        print(),
                        payload().isJson(allOf(
                                withJsonPath("$.hearingId", is(hearingId.toString())),
                                withJsonPath("$.hearingDay", is(hearingDay))
                        )));
    }

    @Test
    public void shouldSavingDraftResultWhenVersionInSequence() throws IOException {
        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        final UUID hearingId = randomUUID();
        final UUID resultLineId = randomUUID();
        final String hearingDay = "2021-03-01";
        final int initVersion = 1;

        saveDraftResultsV2(resultLineId, hearingId, hearingDay, initVersion, PUBLIC_HEARING_DRAFT_RESULT_SAVED);
        saveDraftResultsV2(resultLineId, hearingId, hearingDay, initVersion + 1, PUBLIC_HEARING_DRAFT_RESULT_SAVED);


        poll(requestParams(getURL("hearing.get-draft-result-v2", hearingId, hearingDay), "application/vnd.hearing.get-draft-result-v2+json")
                .withHeader(HeaderConstants.USER_ID, AbstractIT.getLoggedInUser()).build())
                .timeout(DEFAULT_POLL_TIMEOUT_IN_SEC, TimeUnit.SECONDS)
                .until(status().is(OK),
                        print(),
                        payload().isJson(allOf(
                                withJsonPath("$.hearingId", is(hearingId.toString())),
                                withJsonPath("$.version", is(2)),
                                withJsonPath("$.hearingDay", is(hearingDay))
                        )));

    }

    @Test
    public void shouldReturnSavingDraftResultVersionErrorWhenVersionNotInSequence() throws IOException {
        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());
        stubUsersAndGroupsForNames(getLoggedInUser());
        final CommandHelpers.InitiateHearingCommandHelper hearingCommand = getHearingCommand(getUuidMapForMultipleCaseStructure());

        final UUID hearingId = hearingCommand.getHearingId();
        final String hearingDay = hearingCommand.getHearing().getHearingDays().get(0).getSittingDay().toLocalDate().toString();
        final UUID resultLineId = randomUUID();
        final int initVersion = 1;

        saveDraftResultsV2(resultLineId, hearingId, hearingDay, initVersion, PUBLIC_HEARING_DRAFT_RESULT_SAVED);
        saveDraftResultsV2(resultLineId, hearingId, hearingDay, initVersion + 2, PUBLIC_HEARING_MANAGE_RESULTS_FAILED);


        poll(requestParams(getURL("hearing.get-draft-result-v2", hearingId, hearingDay), "application/vnd.hearing.get-draft-result-v2+json")
                .withHeader(HeaderConstants.USER_ID, AbstractIT.getLoggedInUser()).build())
                .timeout(DEFAULT_POLL_TIMEOUT_IN_SEC, TimeUnit.SECONDS)
                .until(status().is(OK),
                        print(),
                        payload().isJson(allOf(
                                withJsonPath("$.hearingId", is(hearingId.toString())),
                                withJsonPath("$.version", is(1)),
                                withJsonPath("$.hearingDay", is(hearingDay))
                        )));

    }

    private void saveDraftResultsV2(final UUID resultLineId, final UUID hearingId, final String hearingDay, final Integer version, final String publicEvent) throws IOException {
        final String eventPayloadString = getStringFromResource("hearing.save-draft-result-v2.json")
                .replaceAll("RESULT_LINE_ID", resultLineId.toString())
                .replaceAll("HEARING_ID", hearingId.toString())
                .replaceAll("CASE_ID", randomUUID().toString())
                .replaceAll("OFFENCE_ID", randomUUID().toString());

        final JsonObject saveDraftResultJson = new StringToJsonObjectConverter().convert(eventPayloadString);
        JsonObjectBuilder builder = createObjectBuilder();
        saveDraftResultJson.forEach(builder::add);
        builder.add("version", version);
        final JsonObject draftResultWithVersionJson = builder.build();

        try (final EventListener publicEventResulted = listenFor(publicEvent)
                .withFilter(convertStringTo(PublicHearingDraftResultSaved.class, isBean(PublicHearingDraftResultSaved.class)
                        .with(PublicHearingDraftResultSaved::getHearingId, is(hearingId))))) {
            makeCommand(getRequestSpec(), "hearing.save-draft-result-v2")
                    .ofType("application/vnd.hearing.save-draft-result-v2+json")
                    .withArgs(hearingId, hearingDay)
                    .withPayload(draftResultWithVersionJson.toString())
                    .executeSuccessfully();

            publicEventResulted.waitFor();
        }
    }

    @Test
    public void shouldSavingDraftResultAndShareWhenVersionNotInSequence() throws IOException {
        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());
        stubUsersAndGroupsForNames(getLoggedInUser());

        final HashMap<UUID, Map<UUID, List<UUID>>> caseStructure = getUuidMapForCivilCaseStructure();
        final UUID masterProsecutionCaseId = caseStructure.keySet().iterator().next();
        final CommandHelpers.InitiateHearingCommandHelper hearingCommand = getHearingCommandForCivilCases(caseStructure, masterProsecutionCaseId);
        final Hearing hearing = hearingCommand.getHearing();


        final UUID hearingId = hearing.getId();
        final UUID resultLineId = randomUUID();
        final String hearingDay = "2021-03-01";
        final int initVersion = 1;

        saveDraftResultsV2(resultLineId, hearingId, hearingDay, initVersion, PUBLIC_HEARING_DRAFT_RESULT_SAVED);

        poll(requestParams(getURL("hearing.get-draft-result-v2", hearingId, hearingDay), "application/vnd.hearing.get-draft-result-v2+json")
                .withHeader(HeaderConstants.USER_ID, AbstractIT.getLoggedInUser()).build())
                .timeout(DEFAULT_POLL_TIMEOUT_IN_SEC, TimeUnit.SECONDS)
                .until(status().is(OK),
                        print(),
                        payload().isJson(allOf(
                                withJsonPath("$.hearingId", is(hearingId.toString())),
                                withJsonPath("$.version", is(1)),
                                withJsonPath("$.hearingDay", is(hearingDay))
                        )));

        try (final Utilities.EventListener publicEventListener = listenFor("public.hearing.manage-results-failed")
                .withFilter(convertStringTo(PublicManageResultsFailed.class, isBean(PublicManageResultsFailed.class)
                        .with(PublicManageResultsFailed::getHearingId, is(hearing.getId()))))) {

            ShareDaysResultsCommand shareDaysResultsCommand = basicShareResultsCommandV2Template(3);
            shareDaysResultsCommand.setHearingId(hearingId);
            shareDaysResultsCommand.setHearingDay(LocalDate.parse(hearingDay));
            shareResultsPerDay(getRequestSpec(), hearingId, shareDaysResultsCommand, getTargets(hearingId, resultLineId, hearingDay));

            final JsonPath publicHearingVersionError = publicEventListener.waitFor();
            assertThat(publicHearingVersionError.getString("hearingId"), is(hearing.getId().toString()));
            assertThat(publicHearingVersionError.getString("info.hearingDay"), is(hearingDay));
            assertThat(publicHearingVersionError.getString("info.version"), is("3"));
            assertThat(publicHearingVersionError.getString("info.lastUpdatedVersion"), is("1"));
        }

    }

    @Test
    public void shouldShareHearingWithCivilCases() {

        final LocalDate orderedDate = PAST_LOCAL_DATE.next();
        final UUID withDrawnResultDefId = fromString("14d66587-8fbe-424f-a369-b1144f1684e3");

        final HashMap<UUID, Map<UUID, List<UUID>>> caseStructure = getUuidMapForCivilCaseStructure();
        final UUID masterProsecutionCaseId = caseStructure.keySet().iterator().next();

        final CommandHelpers.InitiateHearingCommandHelper hearingCommand = getHearingCommandForCivilCases(caseStructure, masterProsecutionCaseId);
        final Hearing hearing = hearingCommand.getHearing();

        assertHearingWithMultipleCasesCreatedAndResultAreNotShared(hearing);

        stubCourtRoom(hearing);

        final AllNowsReferenceDataHelper allNows = setupNowsReferenceData(orderedDate);
        final uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.resultdefinition.Prompt
                now1MandatoryResultDefinitionPrompt = getMandatoryNowResultDefPrompt(orderedDate, withDrawnResultDefId, allNows);

        final SaveDraftResultCommand saveDraftResultCommand = saveDraftResultCommandTemplate(hearingCommand.it(), orderedDate, now());
        setPromptForSaveDraftResultCommand(now1MandatoryResultDefinitionPrompt, saveDraftResultCommand);

        final List<Target> targets = new ArrayList<>();
        targets.add(saveDraftResultCommand.getTarget());

        saveDaysDraftResult(saveDraftResultCommand);

        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        shareDaysResultWithCourtClerk(hearing, targets, now());

        assertPublicHearingResultedEventPublished(hearing);
    }

    @Test
    public void shouldCreateCTLClockStoppedWhenFinalResultIsShared() {
        final LocalDate orderedDate = PAST_LOCAL_DATE.next();
        final UUID withDrawnResultDefId = fromString("14d66587-8fbe-424f-a369-b1144f1684e3");

        final HashMap<UUID, Map<UUID, List<UUID>>> caseStructure = getUuidMapForCivilCaseStructure();
        final UUID masterProsecutionCaseId = caseStructure.keySet().iterator().next();

        final CommandHelpers.InitiateHearingCommandHelper hearingCommand = getHearingCommandForCivilCases(caseStructure, masterProsecutionCaseId);
        final Hearing hearing = hearingCommand.getHearing();

        assertHearingWithMultipleCasesCreatedAndResultAreNotShared(hearing);

        stubCourtRoom(hearing);

        stubReferenceDataResultDefinitionWithCategory();

        final AllNowsReferenceDataHelper allNows = setupNowsReferenceData(orderedDate);
        final uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.resultdefinition.Prompt
                now1MandatoryResultDefinitionPrompt = getMandatoryNowResultDefPrompt(orderedDate, withDrawnResultDefId, allNows);

        final SaveDraftResultCommand saveDraftResultCommand = saveDraftResultCommandTemplate(hearingCommand.it(), orderedDate, now());
        setPromptForSaveDraftResultCommand(now1MandatoryResultDefinitionPrompt, saveDraftResultCommand);

        final List<Target> targets = new ArrayList<>();
        targets.add(saveDraftResultCommand.getTarget());

        saveDaysDraftResult(saveDraftResultCommand);

        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        shareDaysResultWithCourtClerk(hearing, targets, now());

        assertPublicHearingResultedEventPublished(hearing);

        final JsonPath jsonPath = QueueUtil.retrieveMessage(consumerForCustodyTimeClockStopped);
        assertTrue(((List) jsonPath.get("offenceIds")).size() > 0);
        assertNotNull(jsonPath.get("hearingId"));
    }

    @Test
    public void shouldCreateCTLClockStoppedWhenRemandOnConditionalBail() {
        final LocalDate orderedDate = PAST_LOCAL_DATE.next();
        final UUID withDrawnResultDefId = fromString("14d66587-8fbe-424f-a369-b1144f1684e3");

        final HashMap<UUID, Map<UUID, List<UUID>>> caseStructure = getUuidMapForCivilCaseStructure();
        final UUID masterProsecutionCaseId = caseStructure.keySet().iterator().next();

        final CommandHelpers.InitiateHearingCommandHelper hearingCommand = getHearingCommandForCivilCases(caseStructure, masterProsecutionCaseId);
        final Hearing hearing = hearingCommand.getHearing();

        assertHearingWithMultipleCasesCreatedAndResultAreNotShared(hearing);

        stubCourtRoom(hearing);

        final AllNowsReferenceDataHelper allNows = setupNowsReferenceDataRemandedOnBailCondition(orderedDate);
        final uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.resultdefinition.Prompt
                now1MandatoryResultDefinitionPrompt = getMandatoryNowResultDefPrompt(orderedDate, withDrawnResultDefId, allNows);

        final SaveDraftResultCommand saveDraftResultCommand = saveDraftResultCommandTemplate(hearingCommand.it(), orderedDate, now());
        setPromptForSaveDraftResultCommand(now1MandatoryResultDefinitionPrompt, saveDraftResultCommand);

        final List<Target> targets = new ArrayList<>();
        targets.add(saveDraftResultCommand.getTarget());

        saveDaysDraftResult(saveDraftResultCommand);

        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        shareDaysResultWithCourtClerk(hearing, targets, now());

        assertPublicHearingResultedEventPublished(hearing);

        final JsonPath jsonPath = QueueUtil.retrieveMessage(consumerForCustodyTimeClockStopped);

        assertTrue(((List) jsonPath.get("offenceIds")).size() > 0);
        assertNotNull(jsonPath.get("hearingId"));
    }

    /**
     * A STAT DEC application (MC80527) whose offences carry plea, indicated plea, verdict and
     * conviction date cloned from an earlier hearing.
     * <ul>
     *   <li>Resulted GRANTED (G) and shared: {@code public.events.hearing.hearing-resulted} carries no plea,
     *   indicatedPlea, verdict or convictionDate on the application offences, exactly one private
     *   {@code hearing.events.application-cloned-values-adjusted} (CLEARED, caused by G) is raised before
     *   {@code hearing.events.results-shared-v3}, and {@code hearing.get.hearing} shows the same.</li>
     *   <li>Amended to refused (RFSD) through the per-day amend and approval workflow and re-shared: the re-shared
     *   {@code hearing-resulted} and {@code hearing.get.hearing} carry the restored cloned values, and the event is
     *   raised as RESTORED, caused by RFSD.</li>
     * </ul>
     */
    @Test
    public void shouldClearClonedValuesWhenStatDecGrantedAndRestoreThemWhenAmendedToRefused() {
        final ClonedStatDecHearing statDec = givenStatDecHearingWithClonedValues();
        final Hearing hearing = statDec.hearing;
        final LocalDate hearingDay = statDec.hearingDate;

        // the hearing UI re-submits an offence's cloned plea, its value unchanged, with the allocation decision it
        // fills in (CHD-3552): it is entered at this hearing, but its value is the cloned one, so it is still cleared
        // and restored below
        final UUID resubmittedOffenceId = statDec.offenceIds.get(0);
        resubmitClonedPleaAsTheHearingUiDoes(statDec, resubmittedOffenceId);

        final SaveDraftResultCommand grantedDraft = applicationLevelDraftResult(statDec, STAT_DEC_GRANTED_G_RESULT_DEF_ID);
        saveDaysDraftResult(grantedDraft);
        final Target grantedTarget = grantedDraft.getTarget();

        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        try (final EventListener hearingResultedListener = listenForHearingResulted(hearing.getId(), false);
             final EventListener clonedValuesAdjustedListener = listenFor(APPLICATION_CLONED_VALUES_ADJUSTED, HEARING_EVENT_TOPIC)
                     .withFilter(isJson(withJsonPath("$.hearingId", is(hearing.getId().toString()))));
             final EventListener resultsSharedV3Listener = listenFor(RESULTS_SHARED_V3, HEARING_EVENT_TOPIC)
                     .withFilter(isJson(allOf(
                             withJsonPath("$.hearingId", is(hearing.getId().toString())),
                             withJsonPath("$.hearingDay", is(hearingDay.toString())))))) {

            shareDaysResultWithCourtClerk(hearing, singletonList(grantedTarget), hearingDay);

            final JsonPath adjusted = clonedValuesAdjustedListener.waitFor();
            assertThat(adjusted.getString("hearingId"), is(hearing.getId().toString()));
            assertThat(adjusted.getString("hearingDay"), is(hearingDay.toString()));
            assertThat(adjusted.getString("applicationId"), is(statDec.applicationId.toString()));
            assertThat(adjusted.getString("applicationTypeCode"), is(STAT_DEC_APPLICATION_TYPE_CODE));
            assertThat(adjusted.getString("adjustment"), is("CLEARED"));
            assertThat(adjusted.getString("resultDefinitionId"), is(STAT_DEC_GRANTED_G_RESULT_DEF_ID.toString()));
            assertThat(adjusted.getList("offences.offenceId", String.class), containsInAnyOrder(statDec.offenceIdStrings()));
            for (final UUID offenceId : statDec.offenceIds) {
                final String offencePath = "offences.find { it.offenceId == '" + offenceId + "' }";
                assertThat(adjusted.getString(offencePath + ".previous.plea.pleaValue"), is(GUILTY));
                final UUID previousPleaOrigin = offenceId.equals(resubmittedOffenceId) ? hearing.getId() : statDec.clonedPleaOriginatingHearingId;
                assertThat(adjusted.getString(offencePath + ".previous.plea.originatingHearingId"), is(previousPleaOrigin.toString()));
                assertThat(adjusted.getString(offencePath + ".previous.indicatedPlea.indicatedPleaValue"), is(INDICATED_GUILTY.toString()));
                assertThat(adjusted.getString(offencePath + ".previous.indicatedPlea.originatingHearingId"), is(previousPleaOrigin.toString()));
                assertThat(adjusted.getString(offencePath + ".previous.verdict.originatingHearingId"), is(statDec.clonedVerdictOriginatingHearingId.toString()));
                assertThat(adjusted.getString(offencePath + ".previous.convictionDate"), is(statDec.clonedDate.toString()));
                final Map<String, Object> adjustedValues = adjusted.getMap(offencePath + ".adjusted");
                // every value is cleared, so the adjusted block is serialised with no keys (absent or empty)
                assertThat(adjustedValues == null || adjustedValues.isEmpty(), is(true));
            }

            final JsonPath resultsSharedV3 = resultsSharedV3Listener.waitFor();
            // both events are appended to the same hearing aggregate stream; the adjustment must precede results-shared-v3
            assertThat(adjusted.getLong("_metadata.stream.version"), lessThan(resultsSharedV3.getLong("_metadata.stream.version")));

            final JsonPath hearingResulted = hearingResultedListener.waitFor();
            for (final UUID offenceId : statDec.offenceIds) {
                final Map<String, Object> offence = applicationOffence(hearingResulted, statDec.applicationId, offenceId);
                assertThat(offence, is(notNullValue()));
                assertThat(offence, not(hasKey("plea")));
                assertThat(offence, not(hasKey("indicatedPlea")));
                assertThat(offence, not(hasKey("verdict")));
                assertThat(offence, not(hasKey("convictionDate")));
            }

            // exactly one adjustment event for this share
            clonedValuesAdjustedListener.expectNoneWithin(RETRY_TIMEOUT_IN_MILLIS);
        }

        // the view store shows what hearing-resulted carried
        pollForClonedValuesCleared(statDec, statDec.offenceIds);

        // per-day amend workflow: clerk locks the shared hearing for amendment and requests approval, a different
        // user approves the amendments (VALIDATED), then the amended results for the day can be re-shared
        final UUID amendingClerk = getLoggedInUser();
        amendHearing(getRequestSpec(), hearing.getId(), SHARED_AMEND_LOCKED_USER_ERROR);
        pollForHearing(hearing.getId().toString(), withJsonPath("$.hearingState", is(SHARED_AMEND_LOCKED_USER_ERROR.toString())));

        requestApproval(getRequestSpec(), hearing.getId(), hearingDay, AMENDED_RESULT_VERSION);
        pollForHearing(hearing.getId().toString(), withJsonPath("$.hearingState", is(APPROVAL_REQUESTED.toString())));

        final UUID approvingUser = randomUUID();
        givenAUserHasLoggedInAsACourtClerk(approvingUser);
        validateResultAmendments(getRequestSpec(), hearing.getId(), approvingUser, hearingDay, "APPROVE");
        pollForHearing(hearing.getId().toString(), withJsonPath("$.hearingState", is(VALIDATED.toString())));

        givenAUserHasLoggedInAsACourtClerk(amendingClerk);

        // amend: the G line is deleted and an amended RFSD line is added to the same application-level target
        grantedTarget.getResultLines().forEach(resultLine -> resultLine.setIsDeleted(true));
        final Target refusedTarget = applicationLevelDraftResult(statDec, STAT_DEC_REFUSED_RFSD_RESULT_DEF_ID).getTarget();
        refusedTarget.setTargetId(grantedTarget.getTargetId());
        refusedTarget.setResultLines(singletonList(getAmendedResultLine(STAT_DEC_REFUSED_RFSD_RESULT_DEF_ID,
                findPrompt(statDec.resultDefinitions, STAT_DEC_REFUSED_RFSD_RESULT_DEF_ID), statDec.hearingDate)));

        try (final EventListener reshareHearingResulted = listenForHearingResulted(hearing.getId(), true);
             final EventListener restoredListener = listenFor(APPLICATION_CLONED_VALUES_ADJUSTED, HEARING_EVENT_TOPIC)
                     .withFilter(isJson(allOf(
                             withJsonPath("$.hearingId", is(hearing.getId().toString())),
                             withJsonPath("$.adjustment", is("RESTORED")))))) {

            shareDaysResultWithCourtClerk(hearing, asList(grantedTarget, refusedTarget), hearingDay, basicShareResultsCommandV2Template(AMENDED_RESULT_VERSION));

            final JsonPath restored = restoredListener.waitFor();
            assertThat(restored.getString("hearingDay"), is(hearingDay.toString()));
            assertThat(restored.getString("applicationId"), is(statDec.applicationId.toString()));
            assertThat(restored.getString("applicationTypeCode"), is(STAT_DEC_APPLICATION_TYPE_CODE));
            assertThat(restored.getString("adjustment"), is("RESTORED"));
            assertThat(restored.getString("resultDefinitionId"), is(STAT_DEC_REFUSED_RFSD_RESULT_DEF_ID.toString()));
            assertThat(restored.getList("offences.offenceId", String.class), containsInAnyOrder(statDec.offenceIdStrings()));
            for (final UUID offenceId : statDec.offenceIds) {
                final String offencePath = "offences.find { it.offenceId == '" + offenceId + "' }";
                assertThat(restored.getString(offencePath + ".adjusted.plea.pleaValue"), is(GUILTY));
                assertThat(restored.getString(offencePath + ".adjusted.plea.originatingHearingId"), is(statDec.clonedPleaOriginatingHearingId.toString()));
                assertThat(restored.getString(offencePath + ".adjusted.indicatedPlea.indicatedPleaValue"), is(INDICATED_GUILTY.toString()));
                assertThat(restored.getString(offencePath + ".adjusted.indicatedPlea.originatingHearingId"), is(statDec.clonedPleaOriginatingHearingId.toString()));
                assertThat(restored.getString(offencePath + ".adjusted.verdict.originatingHearingId"), is(statDec.clonedVerdictOriginatingHearingId.toString()));
                assertThat(restored.getString(offencePath + ".adjusted.convictionDate"), is(statDec.clonedDate.toString()));
            }

            final JsonPath hearingResulted = reshareHearingResulted.waitFor();
            assertClonedValuesPresent(hearingResulted, statDec);
        }

        // the view store shows the restored values too
        pollForClonedValuesPresent(statDec, statDec.offenceIds);
    }

    private static List<Target> getTargets(final UUID hearingId, final UUID resultLineId, final String hearingDay) {
        final List<Target> targets = new ArrayList<>();
        targets.add(Target.target()
                .withHearingId(hearingId)
                .withDefendantId(randomUUID())
                .withDraftResult("{}")
                .withOffenceId(randomUUID())
                .withTargetId(UUID.randomUUID())
                .withResultLines(Collections.singletonList(standardResultLineTemplateNoWelsh(resultLineId, randomUUID(), LocalDate.now()).build()))
                .withShadowListed(TRUE)
                .withHearingDay(LocalDate.parse(hearingDay))
                .build());
        return targets;
    }

    private void assertPublicHearingResultedEventPublished(final Hearing hearing) {
        try (final EventListener publicEventResultedListener = listenFor("public.events.hearing.hearing-resulted")
                .withFilter(convertStringTo(PublicHearingResultedV2.class, isBean(PublicHearingResultedV2.class)
                        .with(PublicHearingResultedV2::getHearing, isBean(Hearing.class)
                                .with(Hearing::getId, is(hearing.getId()))
                                .with(Hearing::getIsGroupProceedings, is(true)))))) {

            final JsonPath publicHearingResulted = publicEventResultedListener.waitFor();
            assertThat(publicHearingResulted.getBoolean("hearing.prosecutionCases[0].isGroupMaster"), is(true));
            assertThat(publicHearingResulted.getJsonObject("hearing.prosecutionCases[0].defendants[0].offences[0].judicialResults"), is(notNullValue()));
            assertThat(publicHearingResulted.getBoolean("hearing.prosecutionCases[1].isGroupMaster"), is(false));
            assertThat(publicHearingResulted.getJsonObject("hearing.prosecutionCases[1].defendants[0].offences[0].judicialResults"), is(nullValue()));
            assertThat(publicHearingResulted.getBoolean("hearing.prosecutionCases[2].isGroupMaster"), is(false));
            assertThat(publicHearingResulted.getJsonObject("hearing.prosecutionCases[2].defendants[0].offences[0].judicialResults"), is(nullValue()));
        }
    }

    private UpdateVerdictCommandHelper updateDefendantAndChangeVerdict(InitiateHearingCommandHelper initiateHearingCommandHelper) {
        updateDefendantAttendance(initiateHearingCommandHelper);

        stubCourtCentre(initiateHearingCommandHelper.getHearing());

        createFirstProsecutionCounsel(initiateHearingCommandHelper);

        return changeVerdict(initiateHearingCommandHelper, fromString(VERDICT_TYPE_GUILTY_ID), VERDICT_TYPE_GUILTY_CODE, initiateHearingCommandHelper.getFirstOffenceForFirstDefendantForFirstCase().getId());
    }

    private List<Target> completeSetupAndShareResults(AllNowsReferenceDataHelper allNows, InitiateHearingCommandHelper initiateHearingCommandHelper, SaveDraftResultCommand saveDraftResultCommand, LocalDate orderDate) {
        setResultLine(saveDraftResultCommand.getTarget().getResultLines().get(0),
                findPrompt(setupResultDefinitionsReferenceData(orderDate, singletonList(allNows.getFirstPrimaryResultDefinitionId())),
                        allNows.getFirstPrimaryResultDefinitionId()), allNows.getFirstPrimaryResultDefinitionId(), orderDate);

        final List<Target> targets = new ArrayList<>();
        targets.add(saveDraftResultCommand.getTarget());

        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        shareResults(getRequestSpec(), initiateHearingCommandHelper.getHearingId(), with(
                basicShareResultsCommandTemplate(),
                command -> command.setCourtClerk(getCourtClerk())
        ), singletonList(saveDraftResultCommand.getTarget()));

        orderDate = PAST_LOCAL_DATE.next();
        //setup reference data for second ordered date
        setupNowsReferenceData(orderDate, allNows.it());
        return targets;
    }

    private List<Target> completeSetupAndShareResultsPerDay(AllNowsReferenceDataHelper allNows, InitiateHearingCommandHelper initiateHearingCommandHelper, SaveDraftResultCommand saveDraftResultCommand, LocalDate orderDate) {
        setResultLine(saveDraftResultCommand.getTarget().getResultLines().get(0),
                findPrompt(setupResultDefinitionsReferenceData(orderDate, singletonList(allNows.getFirstPrimaryResultDefinitionId())),
                        allNows.getFirstPrimaryResultDefinitionId()), allNows.getFirstPrimaryResultDefinitionId(), orderDate);

        final List<Target> targets = new ArrayList<>();
        targets.add(saveDraftResultCommand.getTarget());

        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        ShareDaysResultsCommand shareDaysResultsCommand = basicShareResultsCommandV2Template();
        shareDaysResultsCommand.setHearingDay(now());
        shareResultsPerDay(getRequestSpec(), initiateHearingCommandHelper.getHearingId(), with(
                shareDaysResultsCommand,
                command -> command.setCourtClerk(getCourtClerk())
        ), singletonList(saveDraftResultCommand.getTarget()));

        orderDate = PAST_LOCAL_DATE.next();
        //setup reference data for second ordered date
        setupNowsReferenceData(orderDate, allNows.it());
        return targets;
    }

    private List<Target> completeSetupAndShareResultsPerDayWithHmi(InitiateHearingCommandHelper initiateHearingCommandHelper, SaveDraftResultCommand saveDraftResultCommand) {

        final List<Target> targets = new ArrayList<>();
        targets.add(saveDraftResultCommand.getTarget());

        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        ShareDaysResultsCommand shareDaysResultsCommand = basicShareResultsCommandV2Template();
        shareDaysResultsCommand.setHearingDay(now());
        shareResultsPerDay(getRequestSpec(), initiateHearingCommandHelper.getHearingId(), with(
                shareDaysResultsCommand,
                command -> command.setCourtClerk(getCourtClerk())
        ), singletonList(saveDraftResultCommand.getTarget()));

        return targets;
    }

    private void assertPublicHearingResultedHasVerdictTypeInformation(final EventListener publicEventResultedListener, final CrackedIneffectiveTrial expectedTrialType, final Hearing hearing) {
        final JsonPath publicHearingResulted = publicEventResultedListener.waitFor();
        assertThat(publicHearingResulted.getString("hearing.prosecutionCases[0].defendants[0].offences[0].verdict.verdictType.id"), is(VERDICT_TYPE_GUILTY_ID));
        assertThat(publicHearingResulted.getString("hearing.prosecutionCases[0].defendants[0].offences[0].verdict.verdictType.verdictCode"), is(VERDICT_TYPE_GUILTY_CODE));
        assertThat(publicHearingResulted.getString("hearing.prosecutionCases[0].defendants[0].offences[0].verdict.verdictType.category"), is("Guilty"));
        assertThat(publicHearingResulted.getString("hearing.prosecutionCases[0].defendants[0].offences[0].verdict.verdictType.categoryType"), is("GUILTY_BY_JURY_CONVICTED"));
        assertThat(publicHearingResulted.getString("hearing.prosecutionCases[0].defendants[0].offences[0].verdict.verdictType.sequence"), is("1"));
        assertThat(publicHearingResulted.getString("hearing.prosecutionCases[0].defendants[0].offences[0].verdict.verdictType.description"), is("Guilty"));
        assertThat(publicHearingResulted.getString("hearing.prosecutionCases[0].defendants[0].offences[0].verdict.verdictType.cjsVerdictCode"), is("G"));
        assertThat(publicHearingResulted.getString("hearing.prosecutionCases[0].defendants[0].offences[0].judicialResults[0].level"), is("O"));
        assertThat(publicHearingResulted.getString("hearing.prosecutionCases[0].defendants[0].offences[0].judicialResults[0].canBeSubjectOfBreach"), is("true"));
        assertThat(publicHearingResulted.getString("hearing.prosecutionCases[0].defendants[0].offences[0].judicialResults[0].canBeSubjectOfVariation"), is("true"));
        assertThat(publicHearingResulted.getBoolean("hearing.prosecutionCases[0].defendants[0].offences[0].judicialResults[0].committedToCC"), is(TRUE));
        assertThat(publicHearingResulted.getBoolean("hearing.prosecutionCases[0].defendants[0].offences[0].judicialResults[0].sentToCC"), is(TRUE));

        assertHearingHasSharedResults(expectedTrialType, hearing);
    }

    private void assertPublicHearingResultedHasVerdictTypeInformationV2(final EventListener publicEventResultedListener, final CrackedIneffectiveTrial expectedTrialType, final Hearing hearing) {
        final JsonPath publicHearingResulted = publicEventResultedListener.waitFor();

        assertThat(publicHearingResulted.getBoolean("isReshare"), is(false));

        assertThat(publicHearingResulted.getString("hearing.prosecutionCases[0].defendants[0].offences[0].verdict.verdictType.id"), is(VERDICT_TYPE_GUILTY_ID));
        assertThat(publicHearingResulted.getString("hearing.prosecutionCases[0].defendants[0].offences[0].verdict.verdictType.verdictCode"), is(VERDICT_TYPE_GUILTY_CODE));
        assertThat(publicHearingResulted.getString("hearing.prosecutionCases[0].defendants[0].offences[0].verdict.verdictType.category"), is("Guilty"));
        assertThat(publicHearingResulted.getString("hearing.prosecutionCases[0].defendants[0].offences[0].verdict.verdictType.categoryType"), is("GUILTY_BY_JURY_CONVICTED"));
        assertThat(publicHearingResulted.getString("hearing.prosecutionCases[0].defendants[0].offences[0].verdict.verdictType.sequence"), is("1"));
        assertThat(publicHearingResulted.getString("hearing.prosecutionCases[0].defendants[0].offences[0].verdict.verdictType.description"), is("Guilty"));
        assertThat(publicHearingResulted.getString("hearing.prosecutionCases[0].defendants[0].offences[0].verdict.verdictType.cjsVerdictCode"), is("G"));

        assertHearingHasSharedResultsV2(expectedTrialType, hearing);
    }

    private void assertPublicHearingResultedHasIndicatedPleaInformation(final EventListener publicEventResultedListener, final Hearing hearing, final Plea updatedPlea) {
        final JsonPath publicHearingResulted = publicEventResultedListener.waitFor();
        final Offence offence = hearing.getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0);
        assertThat(publicHearingResulted.getString("hearing.prosecutionCases[0].defendants[0].offences[0].indicatedPlea.indicatedPleaDate"), is(updatedPlea.getPleaDate().toString()));
        assertThat(publicHearingResulted.getString("hearing.prosecutionCases[0].defendants[0].offences[0].indicatedPlea.indicatedPleaValue"), is(INDICATED_GUILTY.toString()));
        assertThat(publicHearingResulted.getString("hearing.prosecutionCases[0].defendants[0].offences[0].indicatedPlea.offenceId"), is(offence.getId().toString()));
        assertThat(publicHearingResulted.getString("hearing.prosecutionCases[0].defendants[0].offences[0].indicatedPlea.originatingHearingId"), is(hearing.getId().toString()));
        assertThat(publicHearingResulted.getString("hearing.prosecutionCases[0].defendants[0].offences[0].indicatedPlea.source"), is(Source.IN_COURT.toString()));

        assertHearingHasSharedResults(null, hearing);
    }

    private void shareResultWithCourtClerk(final Hearing hearing, final List<Target> targets) {
        final DelegatedPowers courtClerk1 = delegatedPowers()
                .withFirstName("Andrew").withLastName("Eldritch")
                .withUserId(randomUUID()).build();

        shareResults(getRequestSpec(), hearing.getId(), with(
                basicShareResultsCommandTemplate(),
                command -> command.setCourtClerk(courtClerk1)
        ), targets);
    }

    private void shareDaysResultWithCourtClerk(final Hearing hearing, final List<Target> targets, final LocalDate hearingDay) {
        shareDaysResultWithCourtClerk(hearing, targets, hearingDay, basicShareResultsCommandV2Template());
    }

    private void shareDaysResultWithCourtClerk(final Hearing hearing, final List<Target> targets, final LocalDate hearingDay,
                                               final ShareDaysResultsCommand shareDaysResultsCommand) {
        final DelegatedPowers courtClerk1 = delegatedPowers()
                .withFirstName("Andrew").withLastName("Eldritch")
                .withUserId(randomUUID()).build();
        shareDaysResultsCommand.setHearingDay(hearingDay);
        shareResultsPerDay(getRequestSpec(), hearing.getId(), with(
                shareDaysResultsCommand,
                command -> command.setCourtClerk(courtClerk1)
        ), targets);
    }

    private SaveDraftResultCommand setPromptForSaveDraftResultCommand(final uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.resultdefinition.Prompt now1MandatoryResultDefinitionPrompt, final SaveDraftResultCommand saveDraftResultCommand) {
        saveDraftResultCommand.getTarget().getResultLines().get(0).setPrompts(
                singletonList(Prompt.prompt()
                        .withLabel(now1MandatoryResultDefinitionPrompt.getLabel())
                        .withFixedListCode("fixedListCode")
                        .withValue("value1")
                        .withWelshValue("wvalue1")
                        .withId(now1MandatoryResultDefinitionPrompt.getId())
                        .build()));
        saveDraftResultCommand.getTarget().getResultLines().get(0).setResultDefinitionId(saveDraftResultCommand.getTarget().getResultLines().get(0).getPrompts().get(0).getId());
        return saveDraftResultCommand;
    }

    private uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.resultdefinition.Prompt getMandatoryNowResultDefPrompt(final LocalDate orderedDate, final UUID withDrawnResultDefId, final AllNowsReferenceDataHelper allNows) {
        final AllResultDefinitionsReferenceDataHelper refDataHelper1 = setupResultDefinitionsReferenceData(orderedDate, asList(allNows.getFirstPrimaryResultDefinitionId(), withDrawnResultDefId));

        final ResultDefinition now1MandatoryResultDefinition =
                refDataHelper1.it().getResultDefinitions().stream()
                        .filter(rd -> rd.getId().equals(allNows.getFirstPrimaryResultDefinitionId()))
                        .findFirst()
                        .orElseThrow(() -> new RuntimeException("invalid test data")
                        );

        return now1MandatoryResultDefinition.getPrompts().get(0);
    }

    private InitiateHearingCommandHelper getHearingCommand(final HashMap<UUID, Map<UUID, List<UUID>>> caseStructure) {
        return h(initiateHearing(getRequestSpec(),
                InitiateHearingCommand.initiateHearingCommand()
                        .setHearing(CoreTestTemplates.hearing(
                                defaultArguments().setStructure(caseStructure)
                                        .setDefendantType(PERSON)
                                        .setHearingLanguage(ENGLISH)
                                        .setJurisdictionType(CROWN), false, true
                        ).build())));
    }

    private InitiateHearingCommandHelper getHearingCommandForCivilCases(final HashMap<UUID, Map<UUID, List<UUID>>> caseStructure, final UUID masterProsecutionCaseID) {
        return h(initiateHearing(getRequestSpec(),
                InitiateHearingCommand.initiateHearingCommand()
                        .setHearing(CoreTestTemplates.hearing(
                                defaultArguments().setStructure(caseStructure)
                                        .setDefendantType(PERSON)
                                        .setHearingLanguage(ENGLISH)
                                        .setJurisdictionType(CROWN)
                                        .setIsGroupProceedings(true)
                                        .setNumberOfGroupCases(100)
                                        .setIsCivil(true)
                                        .setGroupId(randomUUID())
                                        .setIsGroupMember(true)
                                        .setMasterProsecutionCaseId(masterProsecutionCaseID)
                        ).build())));
    }

    private InitiateHearingCommandHelper getHearingCommandForApplicationCases(final HashMap<UUID, Map<UUID, List<UUID>>> caseStructure) {
        return h(initiateHearing(getRequestSpec(),
                InitiateHearingCommand.initiateHearingCommand()
                        .setHearing(CoreTestTemplates.hearing(
                                defaultArguments().setStructure(caseStructure)
                                        .setDefendantType(PERSON)
                                        .setHearingLanguage(ENGLISH)
                                        .setJurisdictionType(CROWN)
                        ).build()), true, false, false, true, false, false));
    }

    private InitiateHearingCommandHelper getHearingCommandForApplicationCourtOrder(final HashMap<UUID, Map<UUID, List<UUID>>> caseStructure) {
        return h(initiateHearing(getRequestSpec(),
                InitiateHearingCommand.initiateHearingCommand()
                        .setHearing(CoreTestTemplates.hearing(
                                defaultArguments().setStructure(caseStructure)
                                        .setDefendantType(PERSON)
                                        .setHearingLanguage(ENGLISH)
                                        .setJurisdictionType(CROWN)
                        ).build()), false, true, false, true, false, false));
    }

    private HashMap<UUID, Map<UUID, List<UUID>>> getUuidMapForMultipleCaseStructure() {
        final HashMap<UUID, Map<UUID, List<UUID>>> caseStructure = new HashMap<>();
        Map<UUID, List<UUID>> value = new HashMap<>();
        value.put(randomUUID(), TestUtilities.asList(randomUUID(), randomUUID()));
        value.put(randomUUID(), TestUtilities.asList(randomUUID()));
        caseStructure.put(randomUUID(), value);
        caseStructure.put(randomUUID(), toMap(randomUUID(), TestUtilities.asList(randomUUID(), randomUUID())));
        caseStructure.put(randomUUID(), toMap(randomUUID(), TestUtilities.asList(randomUUID())));
        return caseStructure;
    }

    private HashMap<UUID, Map<UUID, List<UUID>>> getUuidMapForCivilCaseStructure() {
        final HashMap<UUID, Map<UUID, List<UUID>>> caseStructure = new HashMap<>();
        caseStructure.put(randomUUID(), toMap(randomUUID(), TestUtilities.asList(randomUUID())));
        caseStructure.put(randomUUID(), toMap(randomUUID(), TestUtilities.asList(randomUUID())));
        caseStructure.put(randomUUID(), toMap(randomUUID(), TestUtilities.asList(randomUUID())));
        return caseStructure;
    }

    private void shareResultsShouldNotHaveDDCH(final List<Target> targets, final InitiateHearingCommandHelper hearingOne) {
        final DelegatedPowers courtClerk2 = delegatedPowers()
                .withFirstName("Siouxsie").withLastName("Sioux")
                .withUserId(randomUUID()).build();

        try (final EventListener publicEventResulted2 = listenFor("public.hearing.resulted")
                .withFilter(convertStringTo(PublicHearingResulted.class, isBean(PublicHearingResulted.class)
                        .with(PublicHearingResulted::getHearing, isBean(Hearing.class)
                                .with(Hearing::getId, is(hearingOne.getHearingId()))
                                .with(Hearing::getDefendantAttendance, first(isBean(DefendantAttendance.class)
                                        .with(DefendantAttendance::getAttendanceDays, first(isBean(AttendanceDay.class)
                                                .with(AttendanceDay::getAttendanceType, is(AttendanceType.IN_PERSON))))))
                                .with(Hearing::getCourtCentre, isBean(CourtCentre.class)))))) {

            //Then
            shareResults(getRequestSpec(), hearingOne.getHearingId(), with(
                    basicShareResultsCommandTemplate(),
                    command -> command.setCourtClerk(courtClerk2)
            ), targets);

            JsonPath hearingResulted = publicEventResulted2.waitFor();
            assertThat(hearingResulted.getString("hearing.prosecutionCases[0].defendants[0].defendantCaseJudicialResults"), nullValue());
            assertThat(hearingResulted.getString("hearing.prosecutionCases[0].defendants[0].offences[0].judicialResults[0].level"), is("O"));
            assertThat(hearingResulted.getString("hearing.prosecutionCases[0].defendants[0].offences[0].judicialResults[0].canBeSubjectOfBreach"), is("true"));
            assertThat(hearingResulted.getString("hearing.prosecutionCases[0].defendants[0].offences[0].judicialResults[0].canBeSubjectOfVariation"), is("true"));
        }

    }

    private void shareAndVerifyOffenceDateCode(final List<Target> targets, final InitiateHearingCommandHelper hearingOne, final Integer... offenceDateCodes) {
        final DelegatedPowers courtClerk1 = delegatedPowers()
                .withFirstName("Andrew").withLastName("Eldritch")
                .withUserId(randomUUID()).build();

        try (final EventListener publicEventResulted = listenFor("public.hearing.resulted")
                .withFilter(convertStringTo(PublicHearingResulted.class, isBean(PublicHearingResulted.class)
                        .with(PublicHearingResulted::getHearing, isBean(Hearing.class)
                                .with(Hearing::getId, is(hearingOne.getHearingId()))
                                .with(Hearing::getDefendantAttendance, first(isBean(DefendantAttendance.class)
                                        .with(DefendantAttendance::getAttendanceDays, first(isBean(AttendanceDay.class)
                                                .with(AttendanceDay::getAttendanceType, is(AttendanceType.IN_PERSON))))))
                                .with(Hearing::getCourtCentre, isBean(CourtCentre.class)))))) {

            shareResults(getRequestSpec(), hearingOne.getHearingId(), with(
                    basicShareResultsCommandTemplate(),
                    command -> command.setCourtClerk(courtClerk1)
            ), targets);

            JsonPath result = publicEventResulted.waitFor();
            assertThat(result.getString("hearing.prosecutionCases[0].defendants[0].defendantCaseJudicialResults[0].cjsCode"), is("4592"));
            assertThat(result.getString("hearing.prosecutionCases[0].defendants[0].defendantCaseJudicialResults[0].resultText"), is("Defendant's details changed"));
            assertThat(result.getString("hearing.prosecutionCases[0].defendants[0].defendantCaseJudicialResults[0].judicialResultTypeId"), is("8c67b30a-418c-11e8-842f-0ed5f89f718b"));
            assertThat(result.getString("hearing.prosecutionCases[0].defendants[0].offences[0].judicialResults[0].level"), is("O"));
            assertThat(result.getString("hearing.prosecutionCases[0].defendants[0].offences[0].judicialResults[0].canBeSubjectOfBreach"), is("true"));
            assertThat(result.getString("hearing.prosecutionCases[0].defendants[0].offences[0].judicialResults[0].canBeSubjectOfVariation"), is("true"));
            assertThat(result.getInt("hearing.prosecutionCases[0].defendants[0].offences[0].offenceDateCode"), is(offenceDateCodes[0]));
            assertThat(result.getString("hearing.prosecutionCases[0].defendants[0].offences[0].judicialResults[0].secondaryCJSCodes[0].cjsCode"), is("1234"));
            assertThat(result.getString("hearing.prosecutionCases[0].defendants[0].offences[0].judicialResults[0].secondaryCJSCodes[1].cjsCode"), is("5678"));
            assertThat(result.getString("hearing.prosecutionCases[0].defendants[0].offences[0].judicialResults[0].drivingTestStipulation"), is("1"));
            assertThat(result.getString("hearing.prosecutionCases[0].defendants[0].offences[0].judicialResults[0].dvlaCode"), is("C"));
            assertThat(result.getBoolean("hearing.prosecutionCases[0].defendants[0].offences[0].judicialResults[0].committedToCC"), is(TRUE));
            assertThat(result.getBoolean("hearing.prosecutionCases[0].defendants[0].offences[0].judicialResults[0].sentToCC"), is(TRUE));

            if (offenceDateCodes.length > 1) {
                assertThat(result.getInt("hearing.prosecutionCases[0].defendants[1].offences[0].offenceDateCode"), is(offenceDateCodes[1]));
            }
        }
    }

    private void shareAndVerifyMultiOffenceOffenceDateCode(final List<Target> targets, final InitiateHearingCommandHelper hearingOne, final Integer... offenceDateCodes) {
        final DelegatedPowers courtClerk1 = delegatedPowers()
                .withFirstName("Andrew").withLastName("Eldritch")
                .withUserId(randomUUID()).build();

        try (final EventListener publicEventResulted = listenFor("public.hearing.resulted")
                .withFilter(convertStringTo(PublicHearingResulted.class, isBean(PublicHearingResulted.class)
                        .with(PublicHearingResulted::getHearing, isBean(Hearing.class)
                                .with(Hearing::getId, is(hearingOne.getHearingId()))
                                .with(Hearing::getDefendantAttendance, first(isBean(DefendantAttendance.class)
                                        .with(DefendantAttendance::getAttendanceDays, first(isBean(AttendanceDay.class)
                                                .with(AttendanceDay::getAttendanceType, is(AttendanceType.IN_PERSON))))))
                                .with(Hearing::getCourtCentre, isBean(CourtCentre.class)))))) {

            shareResults(getRequestSpec(), hearingOne.getHearingId(), with(
                    basicShareResultsCommandTemplate(),
                    command -> command.setCourtClerk(courtClerk1)
            ), targets);

            JsonPath result = publicEventResulted.waitFor();
            assertThat(result.getString("hearing.prosecutionCases[0].defendants[0].defendantCaseJudicialResults[0].cjsCode"), is("4592"));
            assertThat(result.getString("hearing.prosecutionCases[0].defendants[0].defendantCaseJudicialResults[0].resultText"), is("Defendant's details changed"));
            assertThat(result.getString("hearing.prosecutionCases[0].defendants[0].defendantCaseJudicialResults[0].judicialResultTypeId"), is("8c67b30a-418c-11e8-842f-0ed5f89f718b"));
            assertThat(result.getInt("hearing.prosecutionCases[0].defendants[0].offences[0].offenceDateCode"), is(offenceDateCodes[0]));
            if (offenceDateCodes.length > 1) {
                assertThat(result.getInt("hearing.prosecutionCases[0].defendants[0].offences[1].offenceDateCode"), is(offenceDateCodes[1]));
            }
        }
    }

    private void addDefendant(final CommandHelpers.InitiateHearingCommandHelper hearingOne, final Integer offenceDateCode) throws Exception {
        UUID newDefendantId = randomUUID();
        CoreTestTemplates.CoreTemplateArguments args = defaultArguments();
        args.setStructure(toMap(newDefendantId, toMap(randomUUID(), TestUtilities.asList(randomUUID()))));
        args.setCourtProceedingsInitiated(ZonedDateTime.now(ZoneOffset.UTC));
        args.setOffenceDateCode(offenceDateCode);
        Defendant addNewDefendant = defendant(hearingOne.getFirstCase().getId(), args,
                new uk.gov.moj.cpp.hearing.test.Pair<>(newDefendantId, TestUtilities.asList(randomUUID())), false)
                .withAssociatedPersons(TestUtilities.asList(associatedPerson(defaultArguments()).build()))
                .withProsecutionCaseId(hearingOne.getFirstDefendantForFirstCase().getProsecutionCaseId())
                .build();

        UseCases.addDefendant(addNewDefendant);

        getHearingPollForMatch(hearingOne.getHearingId(), DEFAULT_POLL_TIMEOUT_IN_SEC, isBean(HearingDetailsResponse.class)
                .with(HearingDetailsResponse::getHearing, isBean(Hearing.class)
                        .with(Hearing::getId, is(hearingOne.getHearingId()))
                        .with(Hearing::getProsecutionCases, first(isBean(ProsecutionCase.class)
                                        .with(ProsecutionCase::getId, is(hearingOne.getFirstCase().getId()))
                                        .with(ProsecutionCase::getDefendants, hasItem(isBean(Defendant.class)))
                                        .with(p -> p.getDefendants().size(), is(2))
                                )
                        )));

    }

    private void addOffence(final CommandHelpers.InitiateHearingCommandHelper hearingOne, final Integer offenceDateCode) throws Exception {

        final CommandHelpers.UpdateOffencesForDefendantCommandHelper offenceAdded = h(UseCases.updateOffences(
                addOffencesForDefendantTemplate(
                        updateOffencesForDefendantArguments(
                                hearingOne.getFirstCase().getId(),
                                hearingOne.getFirstDefendantForFirstCase().getId()
                        )
                                .setOffencesToAdd(singletonList(randomUUID()))
                                .setOffenceDateCode(offenceDateCode)
                )
        ));

        getHearingPollForMatch(hearingOne.getHearingId(), DEFAULT_POLL_TIMEOUT_IN_SEC, isBean(HearingDetailsResponse.class)
                .with(HearingDetailsResponse::getHearing, isBean(Hearing.class)
                        .with(Hearing::getId, is(hearingOne.getHearingId()))
                        .with(Hearing::getProsecutionCases, first(isBean(ProsecutionCase.class)
                                .with(ProsecutionCase::getId, is(hearingOne.getFirstCase().getId()))
                                .with(ProsecutionCase::getDefendants, first(isBean(Defendant.class)
                                        .with(Defendant::getId, is(hearingOne.getFirstDefendantForFirstCase().getId()))
                                        .with(Defendant::getOffences, hasItems(isBean(Offence.class)
                                                .with(Offence::getId, is(hearingOne.getFirstOffenceIdForFirstDefendant()))
                                        ))
                                        .with(Defendant::getOffences, hasItem(isBean(Offence.class)
                                                .with(Offence::getId, is(offenceAdded.getFirstOffenceFromAddedOffences().getId()))
                                                .with(Offence::getOffenceCode, is(offenceAdded.getFirstOffenceFromAddedOffences().getOffenceCode()))
                                                .with(Offence::getWording, is(offenceAdded.getFirstOffenceFromAddedOffences().getWording()))
                                                .with(Offence::getStartDate, is(offenceAdded.getFirstOffenceFromAddedOffences().getStartDate()))
                                                .with(Offence::getEndDate, is(offenceAdded.getFirstOffenceFromAddedOffences().getEndDate()))
                                                .with(Offence::getCount, is(offenceAdded.getFirstOffenceFromAddedOffences().getCount()))
                                                .with(Offence::getConvictionDate, is(offenceAdded.getFirstOffenceFromAddedOffences().getConvictionDate()))
                                        ))
                                ))
                        ))
                )
        );
    }

    private void updateOffence(final CommandHelpers.InitiateHearingCommandHelper hearingOne, final Integer offenceDateCode) throws Exception {

        final CommandHelpers.UpdateOffencesForDefendantCommandHelper offenceUpdates = h(UseCases.updateOffences(
                updateOffencesForDefendantTemplate(
                        updateOffencesForDefendantArguments(
                                hearingOne.getFirstCase().getId(),
                                hearingOne.getFirstDefendantForFirstCase().getId()
                        )
                                .setOffencesToUpdate(singletonList(hearingOne.getFirstOffenceIdForFirstDefendant()))
                                .setOffenceDateCode(offenceDateCode)
                )
        ));

        getHearingPollForMatch(hearingOne.getHearingId(), DEFAULT_POLL_TIMEOUT_IN_SEC, isBean(HearingDetailsResponse.class)
                .with(HearingDetailsResponse::getHearing, isBean(Hearing.class)
                        .with(Hearing::getId, is(hearingOne.getHearingId()))
                        .with(Hearing::getProsecutionCases, first(isBean(ProsecutionCase.class)
                                .with(ProsecutionCase::getId, is(hearingOne.getFirstCase().getId()))
                                .with(ProsecutionCase::getDefendants, first(isBean(Defendant.class)
                                        .with(Defendant::getId, is(hearingOne.getFirstDefendantForFirstCase().getId()))
                                        .with(Defendant::getOffences, hasItem(isBean(Offence.class)
                                                .with(Offence::getId, is(offenceUpdates.getFirstOffenceFromUpdatedOffences().getId()))
                                                .with(Offence::getOffenceCode, is(offenceUpdates.getFirstOffenceFromUpdatedOffences().getOffenceCode()))
                                                .with(Offence::getWording, is(offenceUpdates.getFirstOffenceFromUpdatedOffences().getWording()))
                                                .with(Offence::getStartDate, is(offenceUpdates.getFirstOffenceFromUpdatedOffences().getStartDate()))
                                                .with(Offence::getEndDate, is(offenceUpdates.getFirstOffenceFromUpdatedOffences().getEndDate()))
                                                .with(Offence::getCount, is(offenceUpdates.getFirstOffenceFromUpdatedOffences().getCount()))
                                                .with(Offence::getLaaApplnReference, is(offenceUpdates.getFirstOffenceFromUpdatedOffences().getLaaApplnReference()))
                                                .with(Offence::getIsDiscontinued, is(offenceUpdates.getFirstOffenceFromUpdatedOffences().getIsDiscontinued()))
                                                .with(Offence::getIntroducedAfterInitialProceedings, is(offenceUpdates.getFirstOffenceFromUpdatedOffences().getIntroducedAfterInitialProceedings()))
                                                .with(Offence::getProceedingsConcluded, is(offenceUpdates.getFirstOffenceFromUpdatedOffences().getProceedingsConcluded()))

                                        ))
                                ))
                        ))
                )
        );
    }

    private void shareAndVerifyDDCH(final List<Target> targets, final InitiateHearingCommandHelper hearingOne) {
        final DelegatedPowers courtClerk1 = delegatedPowers()
                .withFirstName("Andrew").withLastName("Eldritch")
                .withUserId(randomUUID()).build();

        try (final EventListener publicEventResulted = listenFor("public.hearing.resulted")
                .withFilter(convertStringTo(PublicHearingResulted.class, isBean(PublicHearingResulted.class)
                        .with(PublicHearingResulted::getHearing, isBean(Hearing.class)
                                .with(Hearing::getId, is(hearingOne.getHearingId()))
                                .with(Hearing::getDefendantAttendance, first(isBean(DefendantAttendance.class)
                                        .with(DefendantAttendance::getAttendanceDays, first(isBean(AttendanceDay.class)
                                                .with(AttendanceDay::getAttendanceType, is(AttendanceType.IN_PERSON))))))
                                .with(Hearing::getCourtCentre, isBean(CourtCentre.class)))))) {

            shareResults(getRequestSpec(), hearingOne.getHearingId(), with(
                    basicShareResultsCommandTemplate(),
                    command -> command.setCourtClerk(courtClerk1)
            ), targets);

            JsonPath result = publicEventResulted.waitFor();
            assertThat(result.getString("hearing.prosecutionCases[0].defendants[0].defendantCaseJudicialResults[0].cjsCode"), is("4592"));
            assertThat(result.getString("hearing.prosecutionCases[0].defendants[0].defendantCaseJudicialResults[0].resultText"), is("Defendant's details changed"));
            assertThat(result.getString("hearing.prosecutionCases[0].defendants[0].defendantCaseJudicialResults[0].judicialResultTypeId"), is("8c67b30a-418c-11e8-842f-0ed5f89f718b"));
        }
    }

    private void shareAndVerifyDefenceAssociation(final List<Target> targets, final InitiateHearingCommandHelper hearingOne) {
        final DelegatedPowers courtClerk1 = delegatedPowers()
                .withFirstName("Andrew").withLastName("Eldritch")
                .withUserId(randomUUID()).build();

        try (final EventListener publicEventResulted = listenFor("public.hearing.resulted")
                .withFilter(convertStringTo(PublicHearingResulted.class, isBean(PublicHearingResulted.class)
                        .with(PublicHearingResulted::getHearing, isBean(Hearing.class)
                                .with(Hearing::getId, is(hearingOne.getHearingId()))
                                .with(Hearing::getDefendantAttendance, first(isBean(DefendantAttendance.class)
                                        .with(DefendantAttendance::getAttendanceDays, first(isBean(AttendanceDay.class)
                                                .with(AttendanceDay::getAttendanceType, is(AttendanceType.IN_PERSON))))))
                                .with(Hearing::getCourtCentre, isBean(CourtCentre.class)))))) {

            shareResults(getRequestSpec(), hearingOne.getHearingId(), with(
                    basicShareResultsCommandTemplate(),
                    command -> command.setCourtClerk(courtClerk1)
            ), targets);

            JsonPath result = publicEventResulted.waitFor();
            assertThat(result.getString("hearing.prosecutionCases[0].defendants[0].associatedDefenceOrganisation.applicationReference"), is("Test"));
            assertThat(result.getString("hearing.prosecutionCases[0].defendants[0].associatedDefenceOrganisation.defenceOrganisation.organisation.name"), is("Test Ltd"));
            assertThat(result.getBoolean("hearing.prosecutionCases[0].defendants[0].associatedDefenceOrganisation.isAssociatedByLAA"), is(true));
        }
    }

    private void saveDraftResultsWithShadowListedFlag(final InitiateHearingCommandHelper hearing, final UUID targetId) {
        final JsonObject saveDraftResultsCommand = createObjectBuilder()
                .add("draftResult", "draft results content")
                .add("hearingId", hearing.getHearing().toString())
                .add("offenceId", hearing.getFirstOffenceForFirstDefendantForFirstCase().getId().toString())
                .add("defendantId", hearing.getFirstDefendantForFirstCase().getId().toString())
                .add("targetId", targetId.toString())
                .add("shadowListed", true)
                .build();


        final BeanMatcher beanMatcher = isBean(PublicHearingDraftResultSaved.class)
                .with(PublicHearingDraftResultSaved::getHearingId, is(hearing.getHearingId()));

        final String expectedMetaDataContextUser = getLoggedInUser().toString();
        try (final EventListener publicEventResulted = listenFor(PUBLIC_HEARING_DRAFT_RESULT_SAVED)
                .withFilter(beanMatcher, PUBLIC_HEARING_DRAFT_RESULT_SAVED, expectedMetaDataContextUser)) {
            makeCommand(getRequestSpec(), "hearing.save-draft-result")
                    .ofType("application/vnd.hearing.save-draft-result+json")
                    .withArgs(hearing.getHearingId().toString())
                    .withPayload(saveDraftResultsCommand.toString())
                    .executeSuccessfully();

            publicEventResulted.waitFor();
        }
    }

    private void shareResultsAndValidateShadowListedOffences(final InitiateHearingCommandHelper hearing) throws IOException {
        final DateTimeFormatter dateFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd");

        final String eventPayloadString = getStringFromResource("hearing.share-results.json")
                .replaceAll("DEFENDANT_ID", hearing.getFirstDefendantForFirstCase().getId().toString())
                .replaceAll("OFFENCE_ID", hearing.getFirstOffenceForFirstDefendantForFirstCase().getId().toString())
                .replaceAll("SHARED_DATE", now().format(dateFormatter));

        try (final EventListener publicEventResulted = listenFor("public.hearing.resulted")
                .withFilter(convertStringTo(PublicHearingResulted.class, isBean(PublicHearingResulted.class)
                        .with(PublicHearingResulted::getHearing, isBean(Hearing.class)
                                .with(Hearing::getId, is(hearing.getHearingId()))
                                .with(Hearing::getCourtCentre, isBean(CourtCentre.class)))))) {

            makeCommand(getRequestSpec(), "hearing.share-results")
                    .ofType("application/vnd.hearing.share-results+json")
                    .withArgs(hearing.getHearingId())
                    .withPayload(eventPayloadString)
                    .executeSuccessfully();

            JsonPath result = publicEventResulted.waitFor();
            assertThat(result.getString("shadowListedOffences[0]"), is(hearing.getFirstOffenceForFirstDefendantForFirstCase().getId().toString()));
        }
    }

    private InitiateHearingCommandHelper createInitiateHearingCommandHelper(final InitiateHearingCommand initiateHearing, final List<Target> targets) {
        final LocalDate orderedDate = PAST_LOCAL_DATE.next();

        final AllNowsReferenceDataHelper allNows = setupNowsReferenceData(orderedDate);

        final AllResultDefinitionsReferenceDataHelper refDataHelper1 = setupResultDefinitionsReferenceData(orderedDate, singletonList(allNows.getFirstPrimaryResultDefinitionId()));

        final ResultDefinition now1MandatoryResultDefinition =
                nowsResultDefinition(refDataHelper1, allNows.getFirstPrimaryResultDefinitionId());

        final uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.resultdefinition.Prompt now1MandatoryResultDefinitionPrompt = now1MandatoryResultDefinition.getPrompts().get(0);

        initiateHearing.getHearing().getProsecutionCases().get(0).getDefendants().get(0)
                .getPersonDefendant().setCustodialEstablishment(
                        custodialEstablishment()
                                .withCustody("POLICE")
                                .withName("East Croydon Police Station")
                                .withId(randomUUID())
                                .build());

        final InitiateHearingCommandHelper hearingOne = h(initiateHearing(getRequestSpec(), initiateHearing));

        updateDefendantAttendance(hearingOne);

        final UpdatePleaCommandHelper pleaOne = createProsecutionCounsel(hearingOne);

        setCrackedIneffectiveTrial(hearingOne, pleaOne);

        saveDraftResult(orderedDate, allNows, now1MandatoryResultDefinitionPrompt, hearingOne, targets, saveDraftResultCommandTemplate(hearingOne.it(), orderedDate, now()));
        return hearingOne;
    }

    private InitiateHearingCommandHelper createInitiateHearingCommandHelperForNextHearing(final InitiateHearingCommand initiateHearing, final LocalDate orderDate) {
        final AllNowsReferenceDataHelper allNows = setupNowsReferenceData(orderDate);
        setupNowsReferenceData(now(), allNows.it());

        return h(initiateHearing(getRequestSpec(), initiateHearing));
    }

    private ResultDefinition nowsResultDefinition(final AllResultDefinitionsReferenceDataHelper refDataHelper1, final UUID firstPrimaryResultDefinitionId) {
        return refDataHelper1.it().getResultDefinitions().stream()
                .filter(rd -> rd.getId().equals(firstPrimaryResultDefinitionId))
                .findFirst()
                .orElseThrow(() -> new RuntimeException("invalid test data")
                );
    }

    private void amendResultsToShare(final InitiateHearingCommandHelper hearingOne, final List<Target> targets) {

        final LocalDate orderedDate2 = PAST_LOCAL_DATE.next();
        saveDraftResultCommandTemplate(hearingOne.it(), orderedDate2, now());
        final AllNowsReferenceDataHelper allNows = setupNowsReferenceData(orderedDate2);

        //setup reference data for second ordered date
        setupNowsReferenceData(orderedDate2, allNows.it());

        final NowResultDefinitionRequirement firstNowNonMandatoryResultDefinition = allNows.it().getNows().get(0).getResultDefinitions().stream()
                .filter(rd -> !rd.getMandatory())
                .findFirst().orElseThrow(() -> new RuntimeException("invalid test data"));
        final UUID secondNowPrimaryResultDefinitionId = allNows.it().getNows().get(1).getResultDefinitions().stream()
                .filter(NowResultDefinitionRequirement::getMandatory)
                .map(NowResultDefinitionRequirement::getId).findFirst().orElseThrow(() -> new RuntimeException("invalid test data"));

        final UUID firstNowNonMandatoryResultDefinitionId = firstNowNonMandatoryResultDefinition.getId();

        //need to get out prompt label here or put in to create draft label
        final AllResultDefinitionsReferenceDataHelper resultDefHelper = setupResultDefinitionsReferenceData(orderedDate2, asList(firstNowNonMandatoryResultDefinitionId, secondNowPrimaryResultDefinitionId));

        final uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.resultdefinition.Prompt firstNowNonMandatoryPrompt = resultDefHelper.it().getResultDefinitions().stream()
                .filter(rd -> firstNowNonMandatoryResultDefinitionId.equals(rd.getId())).findFirst().orElse(null)
                .getPrompts().get(0);

        final uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.resultdefinition.Prompt secondNowPrimaryPrompt = resultDefHelper.it().getResultDefinitions().stream()
                .filter(rd -> secondNowPrimaryResultDefinitionId.equals(rd.getId())).findFirst().orElse(null)
                .getPrompts().get(0);

        final SaveDraftResultCommand saveDraftResultCommand2 = saveDraftResultCommandTemplate(hearingOne.it(), orderedDate2, now());

        saveDraftResultCommand2.getTarget().setResultLines(asList(
                standardResultLineTemplate(randomUUID(), firstNowNonMandatoryResultDefinitionId, orderedDate2).withPrompts(
                        singletonList(Prompt.prompt().withId(firstNowNonMandatoryPrompt.getId()).withValue("val0").withWelshValue("wval0")
                                .withFixedListCode("fixedList0").withLabel(firstNowNonMandatoryPrompt.getLabel()).build())
                ).build(),
                standardResultLineTemplate(randomUUID(), secondNowPrimaryResultDefinitionId, orderedDate2).withPrompts(
                        singletonList(Prompt.prompt().withId(secondNowPrimaryPrompt.getId()).withValue("val1").withWelshValue("wval1")
                                .withFixedListCode("fixedList1").withLabel(secondNowPrimaryPrompt.getLabel()).build())
                ).build()
        ));
        saveDraftResultCommand2.getTarget().setTargetId(targets.get(0).getTargetId());

        targets.add(saveDraftResultCommand2.getTarget());
    }

    private CrackedIneffectiveTrial setCrackedIneffectiveTrial(final InitiateHearingCommandHelper hearingOne, final UpdatePleaCommandHelper pleaOne) {
        final CrackedIneffectiveVacatedTrialType crackedIneffectiveVacatedTrialType = INEFFECTIVE_TRIAL_TYPE;
        final UUID crackedIneffectiveSubReasonId = randomUUID();
        CrackedIneffectiveTrial expectedTrialType = new CrackedIneffectiveTrial(crackedIneffectiveVacatedTrialType.getReasonCode(), crackedIneffectiveSubReasonId, crackedIneffectiveVacatedTrialType.getDate(), crackedIneffectiveVacatedTrialType.getReasonFullDescription(), crackedIneffectiveVacatedTrialType.getId(), crackedIneffectiveVacatedTrialType.getTrialType());

        TrialType addTrialType = TrialType.builder()
                .withHearingId(hearingOne.getHearingId())
                .withTrialTypeId(INEFFECTIVE_TRIAL_TYPE_ID)
                .withCrackedIneffectiveSubReasonId(crackedIneffectiveSubReasonId)
                .build();

        setTrialType(getRequestSpec(), hearingOne.getHearingId(), addTrialType);

        getHearingPollForMatch(hearingOne.getHearingId(), DEFAULT_POLL_TIMEOUT_IN_SEC, isBean(HearingDetailsResponse.class)
                .with(HearingDetailsResponse::getHearing, isBean(Hearing.class)
                        .with(Hearing::getId, is(hearingOne.getHearingId()))
                        .with(Hearing::getCrackedIneffectiveTrial, Matchers.is(expectedTrialType))
                        .with(Hearing::getProsecutionCases, first(isBean(ProsecutionCase.class)
                                .with(ProsecutionCase::getDefendants, first(isBean(Defendant.class)
                                        .with(Defendant::getOffences, first(isBean(Offence.class)
                                                .with(Offence::getId, is(hearingOne.getFirstOffenceForFirstDefendantForFirstCase().getId()))
                                                .with(Offence::getPlea, isBean(Plea.class)
                                                        .with(Plea::getPleaDate, is(pleaOne.getFirstPleaDate()))
                                                        .with(Plea::getPleaValue, is(pleaOne.getFirstPleaValue())))
                                                .with(Offence::getIndicatedPlea, isBean(IndicatedPlea.class)
                                                        .with(IndicatedPlea::getIndicatedPleaValue, is(pleaOne.getFirstIndicatedPleaValue()))
                                                        .with(IndicatedPlea::getIndicatedPleaDate, is(pleaOne.getFirstIndicatedPleaDate())))
                                                .with(Offence::getAllocationDecision, isBean(AllocationDecision.class)
                                                        .with(AllocationDecision::getOffenceId, is(hearingOne.getFirstOffenceForFirstDefendantForFirstCase().getId())))
                                                .with(Offence::getConvictionDate, is(pleaOne.getFirstPleaDate()))))))))));
        return expectedTrialType;
    }

    private UpdatePleaCommandHelper createProsecutionCounsel(final InitiateHearingCommandHelper hearingOne) {
        CourtCentre courtCentre = hearingOne.getHearing().getCourtCentre();
        hearingOne.getHearing().getProsecutionCases().forEach(prosecutionCase -> stubLjaDetails(courtCentre, prosecutionCase.getProsecutionCaseIdentifier().getProsecutionAuthorityId()));
        stubGetReferenceDataCourtRooms(courtCentre, hearingOne.getHearing().getHearingLanguage(), ouId3, ouId4);

        createFirstProsecutionCounsel(hearingOne);

        try (final EventListener convictionDateListener = listenFor("public.hearing.offence-conviction-date-changed")
                .withFilter(isJson(allOf(
                                withJsonPath("$.offenceId", is(hearingOne.getFirstOffenceForFirstDefendantForFirstCase().getId().toString())),
                                withJsonPath("$.caseId", is(hearingOne.getFirstCase().getId().toString()))
                        ))
                )) {

            final UpdatePleaCommandHelper pleaOne = new UpdatePleaCommandHelper(
                    updatePlea(getRequestSpec(), hearingOne.getHearingId(), hearingOne.getFirstOffenceForFirstDefendantForFirstCase().getId(),
                            updatePleaTemplate(hearingOne.getHearingId(), hearingOne.getFirstOffenceForFirstDefendantForFirstCase().getId(),
                                    hearingOne.getFirstDefendantForFirstCase().getId(), hearingOne.getFirstCase().getId(), INDICATED_GUILTY, GUILTY, true, null))
            );

            convictionDateListener.waitFor();
            return pleaOne;
        }
    }

    private uk.gov.moj.cpp.hearing.command.defendant.Defendant convert(final Defendant currentDefendant, final String firstName) {

        uk.gov.moj.cpp.hearing.command.defendant.Defendant defendant = new uk.gov.moj.cpp.hearing.command.defendant.Defendant();
        defendant.setId(currentDefendant.getId());
        final PersonDefendant curPd = currentDefendant.getPersonDefendant();
        final Person cpd = curPd.getPersonDetails();
        Person person = new Person(cpd.getAdditionalNationalityCode(), cpd.getAdditionalNationalityDescription(), cpd.getAdditionalNationalityId(), cpd.getAddress(), cpd.getContact(), cpd.getDateOfBirth(),
                cpd.getDisabilityStatus(), cpd.getDocumentationLanguageNeeds(), cpd.getEthnicity(), firstName, cpd.getGender(), cpd.getHearingLanguageNeeds(), cpd.getInterpreterLanguageNeeds(), cpd.getIsAddressConfidential(),
                cpd.getLastName(), cpd.getMiddleName(), cpd.getNationalInsuranceNumber(), cpd.getNationalityCode(), cpd.getNationalityDescription(), cpd.getNationalityId(),
                cpd.getOccupation(), cpd.getOccupationCode(), cpd.getPersonMarkers(), cpd.getSpecificRequirements(), cpd.getTitle());

        final PersonDefendant newPersonDefendant = new PersonDefendant(curPd.getArrestSummonsNumber(), curPd.getBailConditions(),
                curPd.getBailReasons(), curPd.getBailStatus(), curPd.getCustodialEstablishment(), curPd.getCustodyTimeLimit(), curPd.getDriverLicenceCode(), curPd.getDriverLicenseIssue(),
                curPd.getDriverNumber(), curPd.getEmployerOrganisation(), curPd.getEmployerPayrollReference(),
                curPd.getPerceivedBirthYear(), person, curPd.getPoliceBailConditions(), curPd.getPoliceBailStatus(), curPd.getVehicleOperatorLicenceNumber());


        defendant.setPersonDefendant(newPersonDefendant);
        defendant.setProsecutionCaseId(currentDefendant.getProsecutionCaseId());
        defendant.setMasterDefendantId(randomUUID());
        return defendant;
    }

    private uk.gov.moj.cpp.hearing.command.defendant.Defendant convertWithDefenceAssociate(final Defendant currentDefendant, final AssociatedDefenceOrganisation associatedDefenceOrganisation) {

        uk.gov.moj.cpp.hearing.command.defendant.Defendant defendant = new uk.gov.moj.cpp.hearing.command.defendant.Defendant();
        defendant.setId(currentDefendant.getId());
        final PersonDefendant curPd = currentDefendant.getPersonDefendant();
        final Person cpd = curPd.getPersonDetails();
        Person person = new Person(cpd.getAdditionalNationalityCode(), cpd.getAdditionalNationalityDescription(), cpd.getAdditionalNationalityId(), cpd.getAddress(), cpd.getContact(), cpd.getDateOfBirth(),
                cpd.getDisabilityStatus(), cpd.getDocumentationLanguageNeeds(), cpd.getEthnicity(), cpd.getFirstName(), cpd.getGender(), cpd.getHearingLanguageNeeds(), cpd.getInterpreterLanguageNeeds(),cpd.getIsAddressConfidential(),
                cpd.getLastName(), cpd.getMiddleName(), cpd.getNationalInsuranceNumber(), cpd.getNationalityCode(), cpd.getNationalityDescription(), cpd.getNationalityId(),
                cpd.getOccupation(), cpd.getOccupationCode(), cpd.getPersonMarkers(), cpd.getSpecificRequirements(), cpd.getTitle());

        final PersonDefendant newPersonDefendant = new PersonDefendant(curPd.getArrestSummonsNumber(), curPd.getBailConditions(),
                curPd.getBailReasons(), curPd.getBailStatus(), curPd.getCustodialEstablishment(), curPd.getCustodyTimeLimit(), curPd.getDriverLicenceCode(), curPd.getDriverLicenseIssue(),
                curPd.getDriverNumber(), curPd.getEmployerOrganisation(), curPd.getEmployerPayrollReference(),
                curPd.getPerceivedBirthYear(), person, curPd.getPoliceBailConditions(), curPd.getPoliceBailStatus(), curPd.getVehicleOperatorLicenceNumber());


        defendant.setPersonDefendant(newPersonDefendant);
        defendant.setProsecutionCaseId(currentDefendant.getProsecutionCaseId());
        defendant.setMasterDefendantId(randomUUID());
        defendant.setAssociatedDefenceOrganisation(associatedDefenceOrganisation);
        return defendant;
    }

    private void shareResults_shouldPublishResults_andVariantsShouldBeDrivenFromCompletedResultLines_andShouldPersistNows(final boolean checkIfResultDeleted, LocalDate orderDate) {

        final AllNowsReferenceDataHelper allNows = setupNowsReferenceData(orderDate);

        final AllResultDefinitionsReferenceDataHelper refDataHelper = setupResultDefinitionsReferenceData(orderDate, singletonList(allNows.getFirstPrimaryResultDefinitionId()));

        final InitiateHearingCommandHelper initiateHearingCommandHelper = h(initiateHearing(getRequestSpec(), standardInitiateHearingTemplate()));

        updateDefendantAttendance(initiateHearingCommandHelper);

        stubCourtCentre(initiateHearingCommandHelper.getHearing());

        createFirstProsecutionCounsel(initiateHearingCommandHelper);

        final UpdatePleaCommandHelper pleaOne = changeConvictionDate(initiateHearingCommandHelper);

        final CrackedIneffectiveTrial expectedTrialType = getExpectedTrialType(initiateHearingCommandHelper, pleaOne, pleaOne.getFirstPleaDate());

        SaveDraftResultCommand saveDraftResultCommand;

        if (checkIfResultDeleted) {
            saveDraftResultCommand = saveDraftResultCommandTemplateForDeletedResult(initiateHearingCommandHelper.it(), orderDate);
        } else {
            saveDraftResultCommand = saveDraftResultCommandTemplate(initiateHearingCommandHelper.it(), orderDate, now());
        }

        setResultLine(saveDraftResultCommand.getTarget().getResultLines().get(0), findPrompt(refDataHelper, allNows.getFirstPrimaryResultDefinitionId()), allNows.getFirstPrimaryResultDefinitionId(), orderDate);

        final List<Target> targets = new ArrayList<>();
        targets.add(saveDraftResultCommand.getTarget());

        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        shareResults(getRequestSpec(), initiateHearingCommandHelper.getHearingId(), with(
                basicShareResultsCommandTemplate(),
                command -> command.setCourtClerk(getCourtClerk())
        ), singletonList(saveDraftResultCommand.getTarget()));


        orderDate = PAST_LOCAL_DATE.next();
        //setup reference data for second ordered date
        setupNowsReferenceData(orderDate, allNows.it());

        final UUID firstNowNonMandatoryResultDefinitionId = getResultDefinitionId(allNows, false);

        final UUID secondNowPrimaryResultDefinitionId = getResultDefinitionId(allNows, true);

        //need to get out prompt label here or put in to create draft label
        final AllResultDefinitionsReferenceDataHelper resultDefHelper = setupResultDefinitionsReferenceData(orderDate, asList(firstNowNonMandatoryResultDefinitionId, secondNowPrimaryResultDefinitionId));

        saveDraftResultCommand = saveDraftResultCommandTemplate(initiateHearingCommandHelper.it(), orderDate, now());

        saveDraftResultCommand.getTarget().setResultLines(asList(
                getResultLine(firstNowNonMandatoryResultDefinitionId, findPrompt(resultDefHelper, firstNowNonMandatoryResultDefinitionId), orderDate),
                getResultLine(secondNowPrimaryResultDefinitionId, findPrompt(resultDefHelper, secondNowPrimaryResultDefinitionId), orderDate)
        ));
        saveDraftResultCommand.getTarget().setTargetId(targets.get(0).getTargetId());


        targets.add(saveDraftResultCommand.getTarget());

        final uk.gov.justice.core.courts.Hearing hearing = initiateHearingCommandHelper.getHearing();

        try (final EventListener publicEventResulted = listenFor("public.hearing.resulted")
                .withFilter(convertStringTo(PublicHearingResulted.class, isBean(PublicHearingResulted.class)
                        .with(PublicHearingResulted::getHearing, isBean(Hearing.class)
                                .with(Hearing::getId, is(initiateHearingCommandHelper.getHearingId()))
                                .with(Hearing::getCrackedIneffectiveTrial, is(expectedTrialType))
                                .with(Hearing::getProsecutionCases, first(isBean(ProsecutionCase.class)
                                        .with(ProsecutionCase::getDefendants, first(isBean(Defendant.class)
                                                .with(Defendant::getOffences, first(isBean(Offence.class)
                                                        .with(Offence::getJudicialResults, first(isBean(JudicialResult.class)
                                                                .with(JudicialResult::getLevel, is("O"))
                                                                .with(JudicialResult::getCanBeSubjectOfBreach, is(true))
                                                                .with(JudicialResult::getCanBeSubjectOfVariation, is(true))))))))))
                                .with(Hearing::getDefendantAttendance, first(isBean(DefendantAttendance.class)
                                        .with(DefendantAttendance::getAttendanceDays, first(isBean(AttendanceDay.class)
                                                .with(AttendanceDay::getAttendanceType, is(AttendanceType.IN_PERSON))))))
                                .with(Hearing::getCourtCentre, isBean(CourtCentre.class)
                                        .with(CourtCentre::getId, is(hearing.getCourtCentre().getId()))))))) {

            shareResults(getRequestSpec(), initiateHearingCommandHelper.getHearingId(), with(
                    basicShareResultsCommandTemplate(),
                    command -> command.setCourtClerk(getCourtClerk())
            ), targets);

            publicEventResulted.waitFor();

        }

        getHearingPollForMatch(hearing.getId(), DEFAULT_POLL_TIMEOUT_IN_SEC, isBean(HearingDetailsResponse.class)
                .with(HearingDetailsResponse::getHearing, isBean(Hearing.class)
                        .with(Hearing::getId, is(hearing.getId()))
                        .with(Hearing::getCrackedIneffectiveTrial, is(expectedTrialType))
                        .with(Hearing::getHasSharedResults, is(true))));

    }

    private void testSaveDraftResult(final SaveDraftResultCommand saveDraftResultCommand) {
        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        final Target target = saveDraftResultCommand.getTarget();
        final List<ResultLine> resultLines = target.getResultLines();
        // currently not sending result lines in draft
        target.setResultLines(null);

        makeCommand(getRequestSpec(), "hearing.save-draft-result")
                .ofType("application/vnd.hearing.save-draft-result+json")
                .withArgs(saveDraftResultCommand.getTarget().getHearingId())
                .withPayload(saveDraftResultCommand.getTarget())
                .executeSuccessfully();

        target.setResultLines(resultLines);
    }

    private void saveDaysDraftResult(final SaveDraftResultCommand saveDraftResultCommand) {
        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        final Target target = saveDraftResultCommand.getTarget();
        final List<ResultLine> resultLines = target.getResultLines();
        // currently not sending result lines in draft
        target.setResultLines(null);
        final BeanMatcher<PublicHearingDraftResultSaved> beanMatcher = isBean(PublicHearingDraftResultSaved.class)
                .with(PublicHearingDraftResultSaved::getTargetId, is(target.getTargetId()))
                .with(PublicHearingDraftResultSaved::getHearingId, is(target.getHearingId()))
                .with(PublicHearingDraftResultSaved::getDefendantId, is(target.getDefendantId()))
                .with(PublicHearingDraftResultSaved::getOffenceId, is(target.getOffenceId()));


        final String expectedMetaDataContextUser = getLoggedInUser().toString();
        try (final EventListener publicEventResulted = listenFor(PUBLIC_HEARING_DRAFT_RESULT_SAVED)
                .withFilter(beanMatcher, PUBLIC_HEARING_DRAFT_RESULT_SAVED, expectedMetaDataContextUser)) {

            makeCommand(getRequestSpec(), "hearing.save-days-draft-result")
                    .ofType("application/vnd.hearing.draft-result+json")
                    .withArgs(target.getHearingId(), target.getHearingDay())
                    .withPayload(target)
                    .executeSuccessfully();

            publicEventResulted.waitFor();
        }
        target.setResultLines(resultLines);
    }

    private AllNowsReferenceDataHelper setupNowsReferenceData(final LocalDate referenceDate) {
        AllNows allnows = AllNows.allNows()
                .setNows(Arrays.asList(NowDefinition.now()
                                .setId(NOTICE_OF_FINANCIAL_PENALTY_NOW_DEFINITION_ID)
                                .setResultDefinitions(asList(NowResultDefinitionRequirement.resultDefinitions()
                                                .setId(RD_FINE)
                                                .setMandatory(true)
                                                .setWelshText("Welsh Text Primary")
                                                .setPrimary(true),
                                        NowResultDefinitionRequirement.resultDefinitions()
                                                .setId(randomUUID())
                                                .setMandatory(false)
                                                .setPrimary(false)
                                                .setWelshText("Welsh Text Not Primary")
                                ))
                                .setName(STRING.next())
                                .setText("NowLevel/" + STRING.next())
                                .setWelshText("NowLevel/" + STRING.next() + " Welsh")
                                .setWelshName("Welsh Name")
                                .setTemplateName(STRING.next())
                                .setRank(INTEGER.next())
                                .setJurisdiction("B")
                                .setRemotePrintingRequired(false),
                        NowDefinition.now()
                                .setId(ATTACHMENT_OF_EARNINGS_NOW_DEFINITION_ID)
                                .setResultDefinitions(asList(NowResultDefinitionRequirement.resultDefinitions()
                                                .setId(fromString("de946ddc-ad77-44b1-8480-8bbc251cdcfb")) // FIDICI
                                                .setWelshText("Welsh Text Primary")
                                                .setMandatory(true)
                                                .setPrimary(true),
                                        NowResultDefinitionRequirement.resultDefinitions()
                                                .setId(randomUUID())
                                                .setMandatory(false)
                                                .setPrimary(false)
                                                .setWelshText("Welsh Text Not Primary")
                                ))
                                .setName(STRING.next())
                                .setText("NowLevel/" + STRING.next())
                                .setTemplateName(STRING.next())
                                .setRank(INTEGER.next())
                                .setJurisdiction("B")
                                .setRemotePrintingRequired(false)
                                .setText(STRING.next())
                                .setWelshText("welshText")
                                .setWelshName("welshName")
                ));
        return setupNowsReferenceData(referenceDate, allnows);
    }

    private AllNowsReferenceDataHelper setupNowsReferenceDataRemandedOnBailCondition(final LocalDate referenceDate) {
        AllNows allnows = AllNows.allNows()
                .setNows(Arrays.asList(NowDefinition.now()
                                .setId(NOTICE_OF_FINANCIAL_PENALTY_NOW_DEFINITION_ID)
                                .setResultDefinitions(asList(NowResultDefinitionRequirement.resultDefinitions()
                                                .setId(REMANDED_ON_CONDITIONAL_BAIL_ID)
                                                .setMandatory(true)
                                                .setWelshText("Welsh Text Primary")
                                                .setPrimary(true),
                                        NowResultDefinitionRequirement.resultDefinitions()
                                                .setId(randomUUID())
                                                .setMandatory(false)
                                                .setPrimary(false)
                                                .setWelshText("Welsh Text Not Primary")
                                ))
                                .setName(STRING.next())
                                .setText("NowLevel/" + STRING.next())
                                .setWelshText("NowLevel/" + STRING.next() + " Welsh")
                                .setWelshName("Welsh Name")
                                .setTemplateName(STRING.next())
                                .setRank(INTEGER.next())
                                .setJurisdiction("B")
                                .setRemotePrintingRequired(false),
                        NowDefinition.now()
                                .setId(ATTACHMENT_OF_EARNINGS_NOW_DEFINITION_ID)
                                .setResultDefinitions(asList(NowResultDefinitionRequirement.resultDefinitions()
                                                .setId(fromString("de946ddc-ad77-44b1-8480-8bbc251cdcfb")) // FIDICI
                                                .setWelshText("Welsh Text Primary")
                                                .setMandatory(true)
                                                .setPrimary(true),
                                        NowResultDefinitionRequirement.resultDefinitions()
                                                .setId(randomUUID())
                                                .setMandatory(false)
                                                .setPrimary(false)
                                                .setWelshText("Welsh Text Not Primary")
                                ))
                                .setName(STRING.next())
                                .setText("NowLevel/" + STRING.next())
                                .setTemplateName(STRING.next())
                                .setRank(INTEGER.next())
                                .setJurisdiction("B")
                                .setRemotePrintingRequired(false)
                                .setText(STRING.next())
                                .setWelshText("welshText")
                                .setWelshName("welshName")
                ));
        return setupNowsReferenceData(referenceDate, allnows);
    }

    private AllNowsReferenceDataHelper setupNowsReferenceData(final LocalDate referenceDate, final AllNows data) {
        final AllNowsReferenceDataHelper allNows = h(data);
        stubGetAllNowsMetaData(referenceDate, allNows.it());
        return allNows;
    }

    private AllResultDefinitionsReferenceDataHelper setupResultDefinitionsReferenceData(LocalDate referenceDate, List<UUID> resultDefinitionIds) {
        final String LISTING_OFFICER_USER_GROUP = "Listing Officer";

        final AllResultDefinitionsReferenceDataHelper allResultDefinitions = h(AllResultDefinitions.allResultDefinitions()
                .setResultDefinitions(
                        resultDefinitionIds.stream().map(
                                resultDefinitionId ->
                                        ResultDefinition.resultDefinition()
                                                .setId(resultDefinitionId)
                                                .setRank(1)
                                                .setIsAvailableForCourtExtract(true)
                                                .setUserGroups(singletonList(LISTING_OFFICER_USER_GROUP))
                                                .setFinancial("Y")
                                                .setCategory(getCategoryForResultDefinition(resultDefinitionId))
                                                .setPrompts(singletonList(uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.resultdefinition.Prompt.prompt()
                                                                .setId(resultDefinitionId)
                                                                .setMandatory(true)
                                                                .setLabel("promptLabel")
                                                                .setWelshLabel(STRING.next())
                                                                .setUserGroups(singletonList(LISTING_OFFICER_USER_GROUP))
                                                                .setReference("bailConditionReason")
                                                        )
                                                )
                                                .setSecondaryCJSCodes(getSecondaryCjsCodes())
                                                .setLabel("resultLabel")
                                                .setDrivingTestStipulation(1)
                                                .setPointsDisqualificationCode("TT99")
                                                .setDvlaCode("C")
                                                .setWelshLabel(STRING.next())
                                                .setUserGroups(singletonList(LISTING_OFFICER_USER_GROUP))
                                                .setCanBeSubjectOfBreach(true)
                                                .setCanBeSubjectOfVariation(true)
                                                .setLevel("O")
                                                .setPostHearingCustodyStatus("B")
                                                .setResultDefinitionGroup("Bail Conditions")
                                                .setCommittedToCC(true)
                                                .setSentToCC(true)
                        ).collect(Collectors.toList())
                ));

        stubGetAllResultDefinitions(referenceDate, allResultDefinitions.it());
        return allResultDefinitions;
    }

    private AllResultDefinitionsReferenceDataHelper setupResultDefinitionsReferenceDataWithoutBailStatus(final LocalDate referenceDate, final UUID resultDefinitionId) {
        final String LISTING_OFFICER_USER_GROUP = "Listing Officer";

        final AllResultDefinitionsReferenceDataHelper allResultDefinitions = h(AllResultDefinitions.allResultDefinitions()
                .setResultDefinitions(singletonList(
                        ResultDefinition.resultDefinition()
                                .setId(resultDefinitionId)
                                .setRank(1)
                                .setIsAvailableForCourtExtract(true)
                                .setUserGroups(singletonList(LISTING_OFFICER_USER_GROUP))
                                .setFinancial("Y")
                                .setCategory(getCategoryForResultDefinition(resultDefinitionId))
                                .setPrompts(singletonList(uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.resultdefinition.Prompt.prompt()
                                                .setId(resultDefinitionId)
                                                .setMandatory(true)
                                                .setLabel("promptLabel")
                                                .setWelshLabel(STRING.next())
                                                .setUserGroups(singletonList(LISTING_OFFICER_USER_GROUP))
                                                .setReference("bailConditionReason")
                                        )
                                )
                                .setSecondaryCJSCodes(getSecondaryCjsCodes())
                                .setLabel("resultLabel")
                                .setDrivingTestStipulation(1)
                                .setPointsDisqualificationCode("TT99")
                                .setDvlaCode("C")
                                .setWelshLabel(STRING.next())
                                .setUserGroups(singletonList(LISTING_OFFICER_USER_GROUP))
                                .setCanBeSubjectOfBreach(true)
                                .setCanBeSubjectOfVariation(true)
                                .setLevel("O")
                                .setResultDefinitionGroup("No Bail Status")
                                .setCommittedToCC(true)
                                .setSentToCC(true)
                )));

        stubGetAllResultDefinitions(referenceDate, allResultDefinitions.it());
        return allResultDefinitions;
    }

    private uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.resultdefinition.Prompt findPrompt(final AllResultDefinitionsReferenceDataHelper refDataHelper, final UUID resultDefId) {
        final ResultDefinition resultDefinition =
                refDataHelper.it().getResultDefinitions().stream()
                        .filter(rd -> rd.getId().equals(resultDefId))
                        .findFirst()
                        .orElseThrow(() -> new RuntimeException("invalid test data")
                        );
        return resultDefinition.getPrompts().get(0);
    }

    private void setResultLine(final ResultLine resultLine, final uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.resultdefinition.Prompt prompt, final UUID resultDefId, final LocalDate orderDate) {
        resultLine.setResultLineId(randomUUID());
        resultLine.setResultDefinitionId(resultDefId);
        resultLine.setOrderedDate(orderDate);
        resultLine.setPrompts(singletonList(Prompt.prompt()
                .withLabel(prompt.getLabel())
                .withFixedListCode("fixedListCode")
                .withValue("value1")
                .withWelshValue("wvalue1")
                .withId(prompt.getId())
                .build()));
    }

    private DelegatedPowers getCourtClerk() {
        return delegatedPowers()
                .withFirstName(STRING.next()).withLastName(STRING.next())
                .withUserId(randomUUID()).build();
    }

    private Pair<InitiateHearingCommandHelper, List<Target>> givenHearingInitiatedWithDismissedResultDef(final List<UUID> resultDefinitionIds, final LocalDate orderDate) {

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplateWithConvictingCourt(true);

        addOffenceToInitiateHearingCommand(initiateHearingCommand, INDICATED_NOT_GUILTY);

        final InitiateHearingCommandHelper hearingCommandHelper = h(initiateHearing(getRequestSpec(), initiateHearingCommand));

        stubCourtCentre(hearingCommandHelper.getHearing());

        stubOrganisationUnit(hearingCommandHelper.getHearing().getHearingDays()
                .stream()
                .map(HearingDay::getCourtCentreId)
                .map(UUID::toString)
                .collect(Collectors.joining()));

        hearingCommandHelper.getHearing().getHearingDays()
                .stream()
                .map(HearingDay::getCourtCentreId)
                .map(UUID::toString)
                .forEach(ReferenceDataStub::stubOrganisationUnit);

        final List<SaveDraftResultCommand> saveDraftResultCommandList = saveDraftResultCommandForMultipleOffences(hearingCommandHelper.it(), orderDate, DISMISSED_RESULT_DEF_ID);

        final List<Target> targets = new ArrayList<>();
        saveDraftResultCommandList.forEach(saveDraftResultCommand -> targets.add(saveDraftResultCommand.getTarget()));

        final AllResultDefinitionsReferenceDataHelper refDataHelper = setupResultDefinitionsReferenceData(orderDate, resultDefinitionIds);

        for (int i = 0; i < saveDraftResultCommandList.size(); i++) {
            setResultLine(saveDraftResultCommandList.get(i).getTarget().getResultLines().get(0), findPrompt(refDataHelper, resultDefinitionIds.get(i)), resultDefinitionIds.get(i), orderDate);
        }

        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        return Pair.of(hearingCommandHelper, targets);
    }

    private EventListener getPublicEventForDefendantCaseWithdrawnOrDismissed(final InitiateHearingCommandHelper hearingCommandHelper) {
        return listenFor("public.hearing.defendant-case-withdrawn-or-dismissed")
                .withFilter(isJson(allOf(
                                withJsonPath("$.defendantId", is(hearingCommandHelper.getFirstDefendantForFirstCase().getId().toString())),
                                withJsonPath("$.caseId", is(hearingCommandHelper.getFirstCase().getId().toString()))
                        ))
                );
    }

    private void stubCourtCentre(final Hearing hearing) {
        stubCourtCentre(hearing, null);
    }

    private void stubCourtCentre(final Hearing hearing, final String ljaCode) {
        final CourtCentre courtCentre = hearing.getCourtCentre();
        hearing.getProsecutionCases().forEach(prosecutionCase -> stubLjaDetails(courtCentre, prosecutionCase.getProsecutionCaseIdentifier().getProsecutionAuthorityId(), ljaCode));
        stubGetReferenceDataCourtRooms(courtCentre, hearing.getHearingLanguage(), ouId3, ouId4);
    }

    private void addOffenceToInitiateHearingCommand(final InitiateHearingCommand initiateHearingCommand, final IndicatedPleaValue indicatedPleaValue) {
        final UUID offenceId = randomUUID();
        initiateHearingCommand.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().add(Offence.offence()
                .withId(offenceId)
                .withStartDate(PAST_LOCAL_DATE.next())
                .withEndDate(PAST_LOCAL_DATE.next())
                .withArrestDate(PAST_LOCAL_DATE.next())
                .withChargeDate(PAST_LOCAL_DATE.next())
                .withOffenceDefinitionId(randomUUID())
                .withOffenceTitle(STRING.next())
                .withOffenceCode(STRING.next())
                .withOffenceTitleWelsh(STRING.next())
                .withOffenceLegislation(STRING.next())
                .withOffenceLegislationWelsh(STRING.next())
                .withIndicatedPlea(CoreTestTemplates.indicatedPlea(offenceId, indicatedPleaValue).build())
                .withNotifiedPlea(CoreTestTemplates.notifiedPlea(offenceId).build())
                .withWording(STRING.next())
                .withCount(INTEGER.next())
                .withWordingWelsh(STRING.next())
                .withModeOfTrial(STRING.next())
                .withOrderIndex(INTEGER.next()).build());
    }

    private UpdatePleaCommandHelper changeConvictionDate(final InitiateHearingCommandHelper hearingOne) {

        return new UpdatePleaCommandHelper(
                updatePlea(getRequestSpec(), hearingOne.getHearingId(), hearingOne.getFirstOffenceForFirstDefendantForFirstCase().getId(),
                        updatePleaTemplate(hearingOne.getHearingId(), hearingOne.getFirstOffenceForFirstDefendantForFirstCase().getId(),
                                hearingOne.getFirstDefendantForFirstCase().getId(), hearingOne.getFirstCase().getId(), INDICATED_GUILTY, GUILTY, true, null))
        );
    }

    private UpdatePleaCommandHelper updatePleaWithChangingConvictionDate(final InitiateHearingCommandHelper hearingOne) {
        try (final EventListener hearingPleaUpdatedListener = listenFor("public.hearing.plea-updated")
                .withFilter(isJson(
                                withJsonPath("$.offenceId", is(hearingOne.getFirstOffenceForFirstDefendantForFirstCase().getId().toString()))
                        )
                );
             final EventListener convictionDateChangedListener = listenFor("public.hearing.offence-conviction-date-changed")
                     .withFilter(isJson(allOf(
                                     withJsonPath("$.offenceId", is(hearingOne.getFirstOffenceForFirstDefendantForFirstCase().getId().toString())),
                                     withJsonPath("$.caseId", is(hearingOne.getFirstCase().getId().toString()))
                             ))
                     )
        ) {

            final UpdatePleaCommandHelper pleaOne = new UpdatePleaCommandHelper(
                    updatePlea(getRequestSpec(), hearingOne.getHearingId(), hearingOne.getFirstOffenceForFirstDefendantForFirstCase().getId(),
                            updatePleaTemplate(hearingOne.getHearingId(), hearingOne.getFirstOffenceForFirstDefendantForFirstCase().getId(),
                                    hearingOne.getFirstDefendantForFirstCase().getId(), hearingOne.getFirstCase().getId(), INDICATED_GUILTY, GUILTY, true, null))
            );

            hearingPleaUpdatedListener.waitFor();
            convictionDateChangedListener.waitFor();
            return pleaOne;
        }
    }

    private void updateDefendantAttendance(final InitiateHearingCommandHelper hearingOne) {
        final UUID hearingId = hearingOne.getHearingId();
        final UUID defendantId = hearingOne.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getId();
        final LocalDate dateOfAttendance = hearingOne.getHearing().getHearingDays().get(0).getSittingDay().toLocalDate();

        h(UseCases.updateDefendantAttendance(getRequestSpec(), updateDefendantAttendanceTemplate(hearingId, defendantId, dateOfAttendance, AttendanceType.IN_PERSON)));

        getHearingPollForMatch(hearingId, DEFAULT_POLL_TIMEOUT_IN_SEC, isBean(HearingDetailsResponse.class)
                .with(HearingDetailsResponse::getHearing, isBean(Hearing.class)
                        .with(Hearing::getId, is(hearingId))
                        .with(Hearing::getDefendantAttendance, first(isBean(DefendantAttendance.class)
                                .with(DefendantAttendance::getDefendantId, is(defendantId))
                                .with(DefendantAttendance::getAttendanceDays, first(isBean(AttendanceDay.class)
                                        .with(AttendanceDay::getDay, is(dateOfAttendance))
                                        .with(AttendanceDay::getAttendanceType, is(AttendanceType.IN_PERSON))))))));

    }

    private UUID getResultDefinitionId(final AllNowsReferenceDataHelper allNows, final boolean mandatory) {
        return allNows.it().getNows().get(0).getResultDefinitions().stream()
                .filter(rd -> rd.getMandatory() == mandatory)
                .map(NowResultDefinitionRequirement::getId).findFirst().orElseThrow(() -> new RuntimeException("invalid test data"));
    }

    private ResultLine getResultLine(final UUID resultDefinitionId, final uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.resultdefinition.Prompt prompt, final LocalDate orderDate) {
        return standardResultLineTemplate(randomUUID(), resultDefinitionId, orderDate).withPrompts(
                singletonList(Prompt.prompt().withId(prompt.getId()).withValue("val0").withWelshValue("wval0")
                        .withFixedListCode("fixedList0").withLabel(prompt.getLabel()).build())
        ).build();
    }

    private ResultLine getAmendedResultLine(final UUID resultDefinitionId, final uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.resultdefinition.Prompt prompt, final LocalDate orderDate) {
        return standardAmendedResultLineTemplate(randomUUID(), resultDefinitionId, orderDate).withPrompts(
                singletonList(Prompt.prompt().withId(prompt.getId()).withValue("val0").withWelshValue("wval0")
                        .withFixedListCode("fixedList0").withLabel(prompt.getLabel()).build())
        ).build();
    }

    private CrackedIneffectiveTrial getExpectedTrialType(final InitiateHearingCommandHelper hearingOne, final UpdatePleaCommandHelper pleaOne, final LocalDate convictionDateToUse) {
        final CrackedIneffectiveVacatedTrialType crackedIneffectiveVacatedTrialType = INEFFECTIVE_TRIAL_TYPE;
        final UUID crackedIneffectiveSubReasonId = randomUUID();
        final CrackedIneffectiveTrial expectedTrialType = new CrackedIneffectiveTrial(crackedIneffectiveVacatedTrialType.getReasonCode(), crackedIneffectiveSubReasonId, crackedIneffectiveVacatedTrialType.getDate(), crackedIneffectiveVacatedTrialType.getReasonFullDescription(), crackedIneffectiveVacatedTrialType.getId(), crackedIneffectiveVacatedTrialType.getTrialType());

        final TrialType addTrialType = TrialType.builder()
                .withHearingId(hearingOne.getHearingId())
                .withTrialTypeId(INEFFECTIVE_TRIAL_TYPE_ID)
                .withCrackedIneffectiveSubReasonId(crackedIneffectiveSubReasonId)
                .build();

        setTrialType(getRequestSpec(), hearingOne.getHearingId(), addTrialType);

        getHearingPollForMatch(hearingOne.getHearingId(), DEFAULT_POLL_TIMEOUT_IN_SEC, isBean(HearingDetailsResponse.class)
                .with(HearingDetailsResponse::getHearing, isBean(Hearing.class)
                        .with(Hearing::getId, is(hearingOne.getHearingId()))
                        .with(Hearing::getCrackedIneffectiveTrial, Matchers.is(expectedTrialType))
                        .with(Hearing::getProsecutionCases, first(isBean(ProsecutionCase.class)
                                .with(ProsecutionCase::getDefendants, first(isBean(Defendant.class)
                                        .with(Defendant::getOffences, first(isBean(Offence.class)
                                                .with(Offence::getId, is(hearingOne.getFirstOffenceForFirstDefendantForFirstCase().getId()))
                                                .with(Offence::getPlea, isBean(Plea.class)
                                                        .with(Plea::getPleaDate, is(pleaOne.getFirstPleaDate()))
                                                        .with(Plea::getPleaValue, is(pleaOne.getFirstPleaValue())))
                                                .with(Offence::getIndicatedPlea, isBean(IndicatedPlea.class)
                                                        .with(IndicatedPlea::getIndicatedPleaValue, is(pleaOne.getFirstIndicatedPleaValue()))
                                                        .with(IndicatedPlea::getIndicatedPleaDate, is(pleaOne.getFirstIndicatedPleaDate())))
                                                .with(Offence::getAllocationDecision, isBean(AllocationDecision.class)
                                                        .with(AllocationDecision::getOffenceId, is(hearingOne.getFirstOffenceForFirstDefendantForFirstCase().getId())))
                                                ))))))));
        return expectedTrialType;
    }

    private void assertHearingWithMultipleCasesCreatedAndResultAreNotShared(final Hearing hearing) {
        final List<ProsecutionCase> prosecutionCases;
        if (nonNull(hearing.getIsGroupProceedings()) && hearing.getIsGroupProceedings()) {
            prosecutionCases = hearing.getProsecutionCases().stream().filter(ProsecutionCase::getIsGroupMaster).collect(Collectors.toList());
        } else {
            prosecutionCases = hearing.getProsecutionCases();
        }

        final HearingDay hearingDay = hearing.getHearingDays().get(0);
        getHearingPollForMatch(hearing.getId(), DEFAULT_POLL_TIMEOUT_IN_SEC, isBean(HearingDetailsResponse.class)
                .with(HearingDetailsResponse::getHearing, isBean(Hearing.class)
                        .with(Hearing::getId, is(hearing.getId()))
                        .with(Hearing::getType, isBean(HearingType.class)
                                .with(HearingType::getId, is(hearing.getType().getId())))
                        .with(Hearing::getJurisdictionType, is(JurisdictionType.CROWN))
                        .with(Hearing::getHearingLanguage, is(ENGLISH))
                        .with(Hearing::getCourtCentre, isBean(CourtCentre.class)
                                .with(CourtCentre::getId, is(hearing.getCourtCentre().getId()))
                                .with(CourtCentre::getName, is(hearing.getCourtCentre().getName())))
                        .with(Hearing::getHearingDays, first(isBean(HearingDay.class)
                                .with(HearingDay::getSittingDay, is(hearingDay.getSittingDay().withZoneSameLocal(ZoneId.of("UTC"))))
                                .with(HearingDay::getListingSequence, is(hearingDay.getListingSequence()))
                                .with(HearingDay::getListedDurationMinutes, is(hearingDay.getListedDurationMinutes()))))
                        .with(Hearing::getProsecutionCases, MatcherUtil.getProsecutionCasesMatchers(prosecutionCases))
                        .with(Hearing::getHasSharedResults, is(false))
                )
        );
    }

    private Hearing saveDraftResult(final LocalDate orderedDate, final AllNowsReferenceDataHelper allNows, final uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.resultdefinition.Prompt now1MandatoryResultDefinitionPrompt, final InitiateHearingCommandHelper hearingOne, final List<Target> targets, final SaveDraftResultCommand saveDraftResultCommand) {
        saveDraftResultCommand.getTarget().getResultLines().get(0).setPrompts(
                singletonList(Prompt.prompt()
                        .withLabel(now1MandatoryResultDefinitionPrompt.getLabel())
                        .withFixedListCode("fixedListCode")
                        .withValue("value1")
                        .withWelshValue("wvalue1")
                        .withId(now1MandatoryResultDefinitionPrompt.getId())
                        .build()));

        targets.add(saveDraftResultCommand.getTarget());

        final ResultLine resultLine1 = saveDraftResultCommand.getTarget().getResultLines().get(0);
        resultLine1.setResultLineId(randomUUID());
        resultLine1.setResultDefinitionId(allNows.getFirstPrimaryResultDefinitionId());
        resultLine1.setOrderedDate(orderedDate);

        return hearingOne.getHearing();
    }

    private void updateDefendantDetails(final InitiateHearingCommand initiateHearing, final InitiateHearingCommandHelper hearingOne, final String firstName, String firstNameToVerify) throws Exception {
        CaseDefendantDetails caseDefendantDetails = new CaseDefendantDetails();
        caseDefendantDetails.setDefendants(singletonList(convert(initiateHearing.getHearing().getProsecutionCases().get(0).getDefendants().get(0), firstName)));
        final CommandHelpers.CaseDefendantDetailsHelper defendantUpdates = h(updateDefendants(caseDefendantDetails));

        getHearingPollForMatch(hearingOne.getHearingId(), DEFAULT_POLL_TIMEOUT_IN_SEC, isBean(HearingDetailsResponse.class)
                .with(HearingDetailsResponse::getHearing, isBean(Hearing.class)
                        .with(Hearing::getId, is(hearingOne.getHearingId()))
                        .with(Hearing::getProsecutionCases, first(isBean(ProsecutionCase.class)
                                .with(ProsecutionCase::getId, is(hearingOne.getFirstCase().getId()))
                                .with(ProsecutionCase::getDefendants, first(isBean(Defendant.class)
                                        .with(Defendant::getId, is(defendantUpdates.getFirstDefendant().getId()))
                                        .with(Defendant::getProsecutionCaseId, is(defendantUpdates.getFirstDefendant().getProsecutionCaseId()))
                                        .with(Defendant::getNumberOfPreviousConvictionsCited, is(defendantUpdates.getFirstDefendant().getNumberOfPreviousConvictionsCited()))
                                        .with(Defendant::getProsecutionAuthorityReference, is(defendantUpdates.getFirstDefendant().getProsecutionAuthorityReference()))
                                        .with(Defendant::getWitnessStatement, is(defendantUpdates.getFirstDefendant().getWitnessStatement()))
                                        .with(Defendant::getWitnessStatementWelsh, is(defendantUpdates.getFirstDefendant().getWitnessStatementWelsh()))
                                        .with(Defendant::getMitigation, is(defendantUpdates.getFirstDefendant().getMitigation()))
                                        .with(Defendant::getMitigationWelsh, is(defendantUpdates.getFirstDefendant().getMitigationWelsh()))
                                        .with(Defendant::getIsYouth, is(defendantUpdates.getFirstDefendant().getIsYouth()))
                                        .with(Defendant::getPersonDefendant, isBean(PersonDefendant.class)
                                                .with(PersonDefendant::getArrestSummonsNumber, is(defendantUpdates.getFirstDefendant().getPersonDefendant().getArrestSummonsNumber()))
                                                .with(PersonDefendant::getBailStatus, is(defendantUpdates.getFirstDefendant().getPersonDefendant().getBailStatus()))
                                                .with(PersonDefendant::getCustodyTimeLimit, is(defendantUpdates.getFirstDefendant().getPersonDefendant().getCustodyTimeLimit()))
                                                .with(PersonDefendant::getDriverNumber, is(defendantUpdates.getFirstDefendant().getPersonDefendant().getDriverNumber()))
                                                .with(PersonDefendant::getEmployerPayrollReference, is(defendantUpdates.getFirstDefendant().getPersonDefendant().getEmployerPayrollReference()))
                                                .with(PersonDefendant::getPerceivedBirthYear, is(defendantUpdates.getFirstDefendant().getPersonDefendant().getPerceivedBirthYear()))
                                                .with(PersonDefendant::getCustodialEstablishment, isBean(CustodialEstablishment.class)
                                                        .with(CustodialEstablishment::getId, is(defendantUpdates.getFirstDefendant().getPersonDefendant().getCustodialEstablishment().getId()))
                                                )
                                                .with(PersonDefendant::getPersonDetails, isBean(Person.class)
                                                        .with(Person::getFirstName, is(firstNameToVerify))
                                                        .with(Person::getLastName, is(defendantUpdates.getFirstDefendant().getPersonDefendant().getPersonDetails().getLastName()))
                                                        .with(Person::getAddress, isBean(Address.class)
                                                                .with(Address::getAddress1, is(defendantUpdates.getFirstDefendant().getPersonDefendant().getPersonDetails().getAddress().getAddress1()))
                                                                .with(Address::getAddress2, is(defendantUpdates.getFirstDefendant().getPersonDefendant().getPersonDetails().getAddress().getAddress2()))
                                                                .with(Address::getAddress3, is(defendantUpdates.getFirstDefendant().getPersonDefendant().getPersonDetails().getAddress().getAddress3()))
                                                                .with(Address::getAddress4, is(defendantUpdates.getFirstDefendant().getPersonDefendant().getPersonDetails().getAddress().getAddress4()))
                                                                .with(Address::getPostcode, is(defendantUpdates.getFirstDefendant().getPersonDefendant().getPersonDetails().getAddress().getPostcode()))
                                                        )))
                                ))))));
    }

    private void updateDefendantDetailsWithDefenceAssociation(final InitiateHearingCommand initiateHearing, final InitiateHearingCommandHelper hearingOne, final String applicationReference, Boolean isLAARep, String organisationNumber) throws Exception {
        CaseDefendantDetails caseDefendantDetails = new CaseDefendantDetails();
        AssociatedDefenceOrganisation associatedDefenceOrganisation = associatedDefenceOrganisation()
                .withApplicationReference(applicationReference)
                .withIsAssociatedByLAA(isLAARep)
                .withFundingType(FundingType.REPRESENTATION_ORDER)
                .withAssociationStartDate(now())
                .withDefenceOrganisation(DefenceOrganisation.defenceOrganisation().withOrganisation(Organisation.organisation().withName(organisationNumber).build()).build())
                .build();
        caseDefendantDetails.setDefendants(asList(convertWithDefenceAssociate(initiateHearing.getHearing().getProsecutionCases().get(0).getDefendants().get(0), associatedDefenceOrganisation)));
        final CommandHelpers.CaseDefendantDetailsHelper defendantUpdates = h(updateDefendants(caseDefendantDetails));

        getHearingPollForMatch(hearingOne.getHearingId(), DEFAULT_POLL_TIMEOUT_IN_SEC, isBean(HearingDetailsResponse.class)
                .with(HearingDetailsResponse::getHearing, isBean(Hearing.class)
                        .with(Hearing::getId, is(hearingOne.getHearingId()))
                        .with(Hearing::getProsecutionCases, first(isBean(ProsecutionCase.class)
                                .with(ProsecutionCase::getId, is(hearingOne.getFirstCase().getId()))
                                .with(ProsecutionCase::getDefendants, first(isBean(Defendant.class)
                                        .with(Defendant::getId, is(defendantUpdates.getFirstDefendant().getId()))
                                        .with(Defendant::getProsecutionCaseId, is(defendantUpdates.getFirstDefendant().getProsecutionCaseId()))
                                        .with(Defendant::getAssociatedDefenceOrganisation, isBean(AssociatedDefenceOrganisation.class)
                                                .with(AssociatedDefenceOrganisation::getApplicationReference, is(applicationReference))
                                        )

                                ))))));
    }

    private UpdateVerdictCommandHelper changeVerdict(final InitiateHearingCommandHelper hearingOne, final UUID verdictTypeId, final String verdictCode, final UUID offenceId) {
        try (final EventListener offenceVerdictUpdatedPublicEventListener = listenFor("public.hearing.hearing-offence-verdict-updated")
                .withFilter(isJson(allOf(
                                withJsonPath("$.hearingId", is(hearingOne.getHearingId().toString())),
                                withJsonPath("$.verdict.offenceId", is(offenceId.toString()))
                        ))
                )
        ) {
            final UpdateVerdictCommandHelper updateVerdict = h(updateVerdictNoAdditionalCheck(getRequestSpec(), hearingOne.getHearingId(),
                    updateVerdictTemplate(
                            hearingOne.getHearingId(),
                            offenceId,
                            VerdictCategoryType.GUILTY,
                            verdictTypeId,
                            verdictCode)
            ));

            offenceVerdictUpdatedPublicEventListener.waitFor();
            return updateVerdict;
        }
    }

    private List<Pair<UUID, List<String>>> generateResultDefinitionAndLabelCombination() {

        List<Pair<UUID, List<String>>> resultCodeAndPromptLabels = new ArrayList<>();

        resultCodeAndPromptLabels.addAll(getFCOSTResultCodeAndPromptLabelPairs());
        resultCodeAndPromptLabels.addAll(getFCOMPResultCodeAndPromptLabelPairs());
        resultCodeAndPromptLabels.addAll(getTIMPResultCodeAndPromptLabelPairs());
        resultCodeAndPromptLabels.addAll(getCCCSUResultCodeAndPromptLabelPairs());
        resultCodeAndPromptLabels.addAll(getPARAOResultCodeAndPromptLabelPairs());

        return resultCodeAndPromptLabels;
    }

    private void shareResultWithResultDefinitionAndLabel(UUID resultDefinitionID, List<String> labels) {
        final LocalDate orderedDate = PAST_LOCAL_DATE.next();

        InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();

        updateHearingWithOffences(initiateHearingCommand);

        final InitiateHearingCommandHelper hearing = h(initiateHearing(getRequestSpec(), initiateHearingCommand));

        hearing.getHearing().getProsecutionCases().forEach(prosecutionCase -> stubLjaDetails(hearing.getHearing().getCourtCentre(), prosecutionCase.getProsecutionCaseIdentifier().getProsecutionAuthorityId()));

        final SaveDraftResultCommand saveDraftResultCommand = saveDraftResultCommandTemplate(hearing.it(), orderedDate, now());

        saveDraftResultCommand.getTarget().setResultLines(singletonList(
                standardResultLineTemplate(randomUUID(), resultDefinitionID, orderedDate)
                        .withPrompts(labels.stream().map(label -> Prompt.prompt()
                                        .withLabel(label)
                                        .withValue("randomValue")
                                        .withWelshValue("randomWelshValue")
                                        .withId(randomUUID())
                                        .build())
                                .collect(Collectors.toList()))
                        .build()));

        final List<Target> targets = singletonList(saveDraftResultCommand.getTarget());

        givenAUserHasLoggedInAsACourtClerk(getLoggedInUser());

        final DelegatedPowers courtClerk = delegatedPowers()
                .withFirstName("Andrew").withLastName("Eldritch")
                .withUserId(randomUUID()).build();

        getHearingPollForMatch(hearing.getHearingId(), DEFAULT_POLL_TIMEOUT_IN_SEC, isBean(HearingDetailsResponse.class)
                .with(HearingDetailsResponse::getHearing, isBean(Hearing.class)
                        .with(Hearing::getId, is(hearing.getHearingId()))
                        .with(Hearing::getHasSharedResults, is(false))));


        shareResults(getRequestSpec(), hearing.getHearingId(), with(
                basicShareResultsCommandTemplate(),
                command -> command.setCourtClerk(courtClerk)
        ), targets);

        getHearingPollForMatch(hearing.getHearingId(), DEFAULT_POLL_TIMEOUT_IN_SEC, isBean(HearingDetailsResponse.class)
                .with(HearingDetailsResponse::getHearing, isBean(Hearing.class)
                        .with(Hearing::getId, is(hearing.getHearingId()))
                        .with(Hearing::getHasSharedResults, is(true))));
    }

    private List<Pair<UUID, List<String>>> getFCOSTResultCodeAndPromptLabelPairs() {
        List<Pair<UUID, List<String>>> resultCodeAndPromptLabels = new ArrayList<>();
        UUID fcostResultCode = fromString("76d43772-0660-4a33-b5c6-8f8ccaf6b4e3");

        List<String> fcostOneOffAndRequiredPromptLabelCombination1 = new ArrayList<>();
        fcostOneOffAndRequiredPromptLabelCombination1.add("Amount of costs");
        fcostOneOffAndRequiredPromptLabelCombination1.add("Major creditor name");

        List<String> fcostOneOffAndRequiredPromptLabelCombination2 = new ArrayList<>();
        fcostOneOffAndRequiredPromptLabelCombination2.add("Amount of costs");
        fcostOneOffAndRequiredPromptLabelCombination2.add("Minor creditor title");

        List<String> fcostOneOffAndRequiredPromptLabelCombination3 = new ArrayList<>();
        fcostOneOffAndRequiredPromptLabelCombination3.add("Amount of costs");
        fcostOneOffAndRequiredPromptLabelCombination3.add("Minor creditor company name");

        resultCodeAndPromptLabels.add(Pair.of(fcostResultCode, fcostOneOffAndRequiredPromptLabelCombination1));
        resultCodeAndPromptLabels.add(Pair.of(fcostResultCode, fcostOneOffAndRequiredPromptLabelCombination2));
        resultCodeAndPromptLabels.add(Pair.of(fcostResultCode, fcostOneOffAndRequiredPromptLabelCombination3));

        return resultCodeAndPromptLabels;
    }

    private List<Pair<UUID, List<String>>> getFCOMPResultCodeAndPromptLabelPairs() {
        final List<Pair<UUID, List<String>>> resultCodeAndPromptLabels = new ArrayList<>();
        UUID fcompResultCode = fromString("ae89b99c-e0e3-47b5-b218-24d4fca3ca53");

        List<String> fcompOneOffAndRequiredPromptLabelCombination1 = new ArrayList<>();
        fcompOneOffAndRequiredPromptLabelCombination1.add("Amount of compensation");
        fcompOneOffAndRequiredPromptLabelCombination1.add("Major creditor name");

        List<String> fcompOneOffAndRequiredPromptLabelCombination2 = new ArrayList<>();
        fcompOneOffAndRequiredPromptLabelCombination2.add("Amount of compensation");
        fcompOneOffAndRequiredPromptLabelCombination2.add("Minor creditor title");

        resultCodeAndPromptLabels.add(Pair.of(fcompResultCode, fcompOneOffAndRequiredPromptLabelCombination1));
        resultCodeAndPromptLabels.add(Pair.of(fcompResultCode, fcompOneOffAndRequiredPromptLabelCombination2));

        return resultCodeAndPromptLabels;
    }

    private List<Pair<UUID, List<String>>> getTIMPResultCodeAndPromptLabelPairs() {
        final List<Pair<UUID, List<String>>> resultCodeAndPromptLabels = new ArrayList<>();
        UUID resultCode = fromString("6cb15971-c945-4398-b7c9-3f8b743a4de3");

        List<String> requiredPromptLabels = Arrays
                .asList("Prison Name",
                        "Prison address line 1",
                        "Probation team to be notified");
        List<String> oneOffAndRequiredPromptLabelCombination = new ArrayList<>(requiredPromptLabels);
        oneOffAndRequiredPromptLabelCombination.add("Total imprisonment period");

        resultCodeAndPromptLabels.add(Pair.of(resultCode, oneOffAndRequiredPromptLabelCombination));

        return resultCodeAndPromptLabels;
    }

    private List<Pair<UUID, List<String>>> getCCCSUResultCodeAndPromptLabelPairs() {
        final List<Pair<UUID, List<String>>> resultCodeAndPromptLabels = new ArrayList<>();
        UUID cccsuResultCode = fromString("3c03001c-56b3-4c64-bc0f-a3c57c3f424f");

        List<String> cccsuRequiredPromptLabels = new ArrayList<>();
        cccsuRequiredPromptLabels.add("Committed to the Crown Court");
        cccsuRequiredPromptLabels.add("Bail remand days to count (tagged days)");
        cccsuRequiredPromptLabels.add("PSR ordered?");

        List<String> cccsuOneOffAndRequiredPromptLabelCombination1 = new ArrayList<>(cccsuRequiredPromptLabels);
        cccsuOneOffAndRequiredPromptLabelCombination1.add("Victim personal statement to be presented to court by prosecutor or other person");

        resultCodeAndPromptLabels.add(Pair.of(cccsuResultCode, cccsuOneOffAndRequiredPromptLabelCombination1));

        return resultCodeAndPromptLabels;
    }

    private List<Pair<UUID, List<String>>> getPARAOResultCodeAndPromptLabelPairs() {
        final List<Pair<UUID, List<String>>> resultCodeAndPromptLabels = new ArrayList<>();
        UUID paraoResultCode = fromString("158f2196-fe4e-4e69-bdfb-eeaba8abb432");

        List<String> paraoRequiredPromptLabels = new ArrayList<>();
        paraoRequiredPromptLabels.add("This order lasts for");
        paraoRequiredPromptLabels.add("Order details");
        paraoRequiredPromptLabels.add("Responsible officer");

        List<String> paraoOneOffAndRequiredPromptLabelCombination1 = new ArrayList<>(paraoRequiredPromptLabels);
        paraoOneOffAndRequiredPromptLabelCombination1.add("This order is made because the parent/guardian has been convicted of failing to comply with a school attendance order");

        resultCodeAndPromptLabels.add(Pair.of(paraoResultCode, paraoOneOffAndRequiredPromptLabelCombination1));

        return resultCodeAndPromptLabels;
    }

    private void updateHearingWithOffences(final InitiateHearingCommand initiateHearingCommand) {
        final List<Offence> offences = getOffences(initiateHearingCommand);
        final UUID offenceId = randomUUID();
        offences.add(Offence.offence()
                .withId(offenceId)
                .withStartDate(PAST_LOCAL_DATE.next())
                .withEndDate(PAST_LOCAL_DATE.next())
                .withArrestDate(PAST_LOCAL_DATE.next())
                .withChargeDate(PAST_LOCAL_DATE.next())
                .withOffenceDefinitionId(randomUUID())
                .withOffenceTitle(STRING.next())
                .withOffenceCode(STRING.next())
                .withOffenceTitleWelsh(STRING.next())
                .withOffenceLegislation(STRING.next())
                .withOffenceLegislationWelsh(STRING.next())
                .withIndicatedPlea(CoreTestTemplates.indicatedPlea(offenceId, INDICATED_GUILTY).build())
                .withNotifiedPlea(CoreTestTemplates.notifiedPlea(offenceId).build())
                .withWording(STRING.next())
                .withCount(INTEGER.next())
                .withWordingWelsh(STRING.next())
                .withModeOfTrial(STRING.next())
                .withOrderIndex(INTEGER.next()).build());
    }

    private List<Offence> getOffences(final InitiateHearingCommand initiateHearingCommand) {
        return initiateHearingCommand.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences();
    }

    private void assertHearingHasSharedResults(final CrackedIneffectiveTrial expectedTrialType, final Hearing hearing) {
        getHearingPollForMatch(hearing.getId(), DEFAULT_POLL_TIMEOUT_IN_SEC, isBean(HearingDetailsResponse.class)
                .with(HearingDetailsResponse::getHearing, isBean(Hearing.class)
                        .with(Hearing::getId, is(hearing.getId()))
                        .with(Hearing::getCrackedIneffectiveTrial, is(expectedTrialType))
                        .with(Hearing::getHasSharedResults, is(true))));
    }

    private void assertHearingHasSharedResultsV2(final CrackedIneffectiveTrial expectedTrialType, final Hearing hearing) {
        getHearingPollForMatch(hearing.getId(), DEFAULT_POLL_TIMEOUT_IN_SEC, isBean(HearingDetailsResponse.class)
                .with(HearingDetailsResponse::getHearing, isBean(Hearing.class)
                        .with(Hearing::getId, is(hearing.getId()))
                        .with(Hearing::getCrackedIneffectiveTrial, is(expectedTrialType))
                        .with(Hearing::getHasSharedResults, is(true))));
    }

    private void assertHearingResultsAreShared(final Hearing hearing) {
        getHearingPollForMatch(hearing.getId(), DEFAULT_POLL_TIMEOUT_IN_SEC, isBean(HearingDetailsResponse.class)
                .with(HearingDetailsResponse::getHearing, isBean(Hearing.class)
                        .with(Hearing::getId, is(hearing.getId()))
                        .with(Hearing::getHasSharedResults, is(true))
                        .with(Hearing::getProsecutionCases, first(isBean(ProsecutionCase.class)
                                .with(ProsecutionCase::getDefendants, first(isBean(Defendant.class)
                                        .with(Defendant::getOffences, first(isBean(Offence.class)
                                                .with(Offence::getConvictionDate, is(now().minusDays(2)))))
                                ))
                        ))
                ));
    }

    private void removeDraftTarget(final UUID hearingId, final UUID targetId) {
        final JsonObject payload = createObjectBuilder().add("targetIds", createArrayBuilder().add(targetId.toString()).build()).build();
        makeCommand(getRequestSpec(), "hearing.remove-targets")
                .ofType("application/vnd.hearing.remove-targets+json")
                .withArgs(hearingId)
                .withCppUserId(USER_ID_VALUE_AS_ADMIN)
                .withPayload(payload.toString())
                .executeSuccessfully();
    }

    private List<SecondaryCJSCode> getSecondaryCjsCodes() {
        final List<SecondaryCJSCode> secondaryCJSCodes = new ArrayList<>();
        final SecondaryCJSCode firstSecondaryCJSCode = new SecondaryCJSCode();
        firstSecondaryCJSCode.setCjsCode("1234");
        firstSecondaryCJSCode.setText("SecondaryCJSCode text1");

        final SecondaryCJSCode secondSecondaryCJSCode = new SecondaryCJSCode();
        secondSecondaryCJSCode.setCjsCode("5678");
        secondSecondaryCJSCode.setText("SecondaryCJSCode text2");

        secondaryCJSCodes.add(firstSecondaryCJSCode);
        secondaryCJSCodes.add(secondSecondaryCJSCode);

        return secondaryCJSCodes;
    }

    private ProsecutionCounsel createFirstProsecutionCounsel(final InitiateHearingCommandHelper hearingOne) {
        final AddProsecutionCounsel firstProsecutionCounselCommand = addProsecutionCounsel(getRequestSpec(), hearingOne.getHearingId(),
                addProsecutionCounselCommandTemplate(hearingOne.getHearingId())
        );

        ProsecutionCounsel firstProsecutionCounsel = firstProsecutionCounselCommand.getProsecutionCounsel();
        pollForHearing(hearingOne.getHearingId().toString(),
                withJsonPath("$.hearing.prosecutionCounsels.[0].status", Is.is(firstProsecutionCounsel.getStatus())),
                withJsonPath("$.hearing.prosecutionCounsels.[0].firstName", Is.is(firstProsecutionCounsel.getFirstName())),
                withJsonPath("$.hearing.prosecutionCounsels.[0].lastName", Is.is(firstProsecutionCounsel.getLastName())),
                withJsonPath("$.hearing.prosecutionCounsels.[0].title", Is.is(firstProsecutionCounsel.getTitle())),
                withJsonPath("$.hearing.prosecutionCounsels.[0].middleName", Is.is(firstProsecutionCounsel.getMiddleName())),
                withJsonPath("$.hearing.prosecutionCounsels.[0].attendanceDays.[0]", Is.is(firstProsecutionCounsel.getAttendanceDays().get(0).toString())),
                withJsonPath("$.hearing.prosecutionCounsels.[0].prosecutionCases.[0]", Is.is(firstProsecutionCounsel.getProsecutionCases().get(0).toString()))
        );
        return firstProsecutionCounsel;

    }

    private EventListener listenForHearingResulted(final UUID hearingId, final boolean isReshare) {
        return listenFor("public.events.hearing.hearing-resulted")
                .withFilter(isJson(allOf(
                        withJsonPath("$.hearing.id", is(hearingId.toString())),
                        withJsonPath("$.isReshare", is(isReshare)))));
    }

    private static String applicationOffencePath(final UUID applicationId, final UUID offenceId) {
        return "hearing.courtApplications.find { it.id == '" + applicationId + "' }"
                + ".courtApplicationCases.offences.flatten().find { it.id == '" + offenceId + "' }";
    }

    private static Map<String, Object> applicationOffence(final JsonPath hearingResulted, final UUID applicationId, final UUID offenceId) {
        return hearingResulted.getMap(applicationOffencePath(applicationId, offenceId));
    }

    private static void assertClonedValuesPresent(final JsonPath hearingResulted, final ClonedStatDecHearing statDec) {
        for (final UUID offenceId : statDec.offenceIds) {
            final String offencePath = applicationOffencePath(statDec.applicationId, offenceId);
            assertThat(hearingResulted.getString(offencePath + ".plea.pleaValue"), is(GUILTY));
            assertThat(hearingResulted.getString(offencePath + ".plea.pleaDate"), is(statDec.clonedDate.toString()));
            assertThat(hearingResulted.getString(offencePath + ".plea.originatingHearingId"), is(statDec.clonedPleaOriginatingHearingId.toString()));
            assertThat(hearingResulted.getString(offencePath + ".indicatedPlea.indicatedPleaValue"), is(INDICATED_GUILTY.toString()));
            assertThat(hearingResulted.getString(offencePath + ".indicatedPlea.originatingHearingId"), is(statDec.clonedPleaOriginatingHearingId.toString()));
            assertThat(hearingResulted.getString(offencePath + ".verdict.verdictDate"), is(statDec.clonedDate.toString()));
            assertThat(hearingResulted.getString(offencePath + ".verdict.originatingHearingId"), is(statDec.clonedVerdictOriginatingHearingId.toString()));
            assertThat(hearingResulted.getString(offencePath + ".verdict.verdictType.categoryType"), is(GUILTY));
            assertThat(hearingResulted.getString(offencePath + ".convictionDate"), is(statDec.clonedDate.toString()));
        }
    }

    private static String applicationOffenceFieldPath(final UUID applicationId, final UUID offenceId, final String field) {
        return "$.hearing.courtApplications[?(@.id == '" + applicationId + "')].courtApplicationCases[*].offences[?(@.id == '" + offenceId + "')]." + field;
    }

    /** hearing.get.hearing: none of the cloned values on the given STAT DEC application offences. */
    private static void pollForClonedValuesCleared(final ClonedStatDecHearing statDec, final List<UUID> offenceIds) {
        final List<Matcher<? super ReadContext>> matchers = new ArrayList<>();
        for (final UUID offenceId : offenceIds) {
            for (final String field : asList("plea", "indicatedPlea", "verdict", "convictionDate")) {
                matchers.add(withJsonPath(applicationOffenceFieldPath(statDec.applicationId, offenceId, field), empty()));
            }
        }
        pollForHearing(statDec.hearing.getId().toString(), matchers.toArray(new Matcher[0]));
    }

    /** hearing.get.hearing: the values copied from the case on the given STAT DEC application offences. */
    private static void pollForClonedValuesPresent(final ClonedStatDecHearing statDec, final List<UUID> offenceIds) {
        final List<Matcher<? super ReadContext>> matchers = new ArrayList<>();
        for (final UUID offenceId : offenceIds) {
            matchers.add(withJsonPath(applicationOffenceFieldPath(statDec.applicationId, offenceId, "plea.pleaValue"), hasItem(GUILTY)));
            matchers.add(withJsonPath(applicationOffenceFieldPath(statDec.applicationId, offenceId, "plea.originatingHearingId"), hasItem(statDec.clonedPleaOriginatingHearingId.toString())));
            matchers.add(withJsonPath(applicationOffenceFieldPath(statDec.applicationId, offenceId, "indicatedPlea.indicatedPleaValue"), hasItem(INDICATED_GUILTY.toString())));
            matchers.add(withJsonPath(applicationOffenceFieldPath(statDec.applicationId, offenceId, "indicatedPlea.originatingHearingId"), hasItem(statDec.clonedPleaOriginatingHearingId.toString())));
            matchers.add(withJsonPath(applicationOffenceFieldPath(statDec.applicationId, offenceId, "verdict.originatingHearingId"), hasItem(statDec.clonedVerdictOriginatingHearingId.toString())));
            matchers.add(withJsonPath(applicationOffenceFieldPath(statDec.applicationId, offenceId, "convictionDate"), hasItem(statDec.clonedDate.toString())));
        }
        pollForHearing(statDec.hearing.getId().toString(), matchers.toArray(new Matcher[0]));
    }

    /**
     * Initiates a hearing whose first court application is a STAT DEC (MC80527) received 14 days before the
     * hearing, with every application offence carrying a plea, an Indicated guilty plea, a verdict and a conviction
     * date cloned from an earlier hearing (random originating hearing ids, dated one year before the hearing).
     */
    private ClonedStatDecHearing givenStatDecHearingWithClonedValues() {
        final InitiateHearingCommand initiateHearingCommand = InitiateHearingCommand.initiateHearingCommand()
                .setHearing(CoreTestTemplates.hearing(
                        defaultArguments().setStructure(getUuidMapForMultipleCaseStructure())
                                .setDefendantType(PERSON)
                                .setHearingLanguage(ENGLISH)
                                .setJurisdictionType(CROWN)
                ).build());
        final Hearing hearingToInitiate = initiateHearingCommand.getHearing();
        final LocalDate hearingDate = hearingToInitiate.getHearingDays().get(0).getSittingDay().toLocalDate();
        final LocalDate clonedDate = hearingDate.minusYears(1);
        final UUID clonedPleaOriginatingHearingId = randomUUID();
        final UUID clonedVerdictOriginatingHearingId = randomUUID();

        final CourtApplication statDecApplication = hearingToInitiate.getCourtApplications().get(0);
        statDecApplication.setApplicationReceivedDate(hearingDate.minusDays(14));
        statDecApplication.setType(CourtApplicationType.courtApplicationType()
                .withValuesFrom(statDecApplication.getType())
                .withCode(STAT_DEC_APPLICATION_TYPE_CODE)
                .build());

        final List<UUID> offenceIds = new ArrayList<>();
        statDecApplication.getCourtApplicationCases().stream()
                .flatMap(applicationCase -> applicationCase.getOffences().stream())
                .forEach(clonedOffence -> {
                    clonedOffence.setPlea(Plea.plea()
                            .withOffenceId(clonedOffence.getId())
                            .withOriginatingHearingId(clonedPleaOriginatingHearingId)
                            .withPleaDate(clonedDate)
                            .withPleaValue(GUILTY)
                            .build());
                    clonedOffence.setIndicatedPlea(IndicatedPlea.indicatedPlea()
                            .withOffenceId(clonedOffence.getId())
                            .withOriginatingHearingId(clonedPleaOriginatingHearingId)
                            .withIndicatedPleaDate(clonedDate)
                            .withIndicatedPleaValue(INDICATED_GUILTY)
                            .withSource(Source.IN_COURT)
                            .build());
                    clonedOffence.setVerdict(Verdict.verdict()
                            .withOffenceId(clonedOffence.getId())
                            .withOriginatingHearingId(clonedVerdictOriginatingHearingId)
                            .withVerdictDate(clonedDate)
                            .withVerdictType(VerdictType.verdictType()
                                    .withId(randomUUID())
                                    .withCategory("Guilty")
                                    .withCategoryType(GUILTY)
                                    .build())
                            .build());
                    clonedOffence.setConvictionDate(clonedDate);
                    offenceIds.add(clonedOffence.getId());
                });

        final InitiateHearingCommandHelper hearingHelper = h(initiateHearing(getRequestSpec(), initiateHearingCommand,
                true, false, false, true, false, false));

        getHearingPollForMatch(hearingHelper.getHearingId(), isBean(HearingDetailsResponse.class)
                .with(HearingDetailsResponse::getHearing, isBean(Hearing.class)
                        .with(Hearing::getCourtApplications, first(isBean(CourtApplication.class)
                                .with(CourtApplication::getCourtApplicationCases, first(isBean(CourtApplicationCase.class)
                                        .with(CourtApplicationCase::getOffences, first(isBean(Offence.class)
                                                .with(Offence::getId, is(offenceIds.get(0)))
                                                .with(Offence::getConvictionDate, is(clonedDate))
                                        ))))))));

        stubCourtRoomForApplication(hearingHelper.getHearing());
        setupNowsReferenceData(hearingDate);
        final AllResultDefinitionsReferenceDataHelper resultDefinitions = setupResultDefinitionsReferenceData(hearingDate, asList(
                STAT_DEC_GRANTED_G_RESULT_DEF_ID,
                STAT_DEC_REFUSED_RFSD_RESULT_DEF_ID));

        return new ClonedStatDecHearing(hearingHelper, statDecApplication.getId(), offenceIds, hearingDate, clonedDate,
                clonedPleaOriginatingHearingId, clonedVerdictOriginatingHearingId, resultDefinitions);
    }

    /**
     * Draft result for an APPLICATION-level target (applicationId set, offenceId null) on the STAT DEC hearing day.
     */
    private SaveDraftResultCommand applicationLevelDraftResult(final ClonedStatDecHearing statDec, final UUID resultDefinitionId) {
        final SaveDraftResultCommand draft = saveDraftResultCommandTemplateWithApplication(statDec.hearingHelper.it(),
                statDec.hearingDate, randomUUID(), resultDefinitionId, Boolean.FALSE, statDec.hearingDate);
        final Target target = draft.getTarget();
        target.setApplicationId(statDec.applicationId);
        target.setOffenceId(null);
        setResultLine(target.getResultLines().get(0), findPrompt(statDec.resultDefinitions, resultDefinitionId),
                resultDefinitionId, statDec.hearingDate);
        return draft;
    }

    /**
     * What the hearing UI sends for a cloned offence whose plea and indicated plea the adviser did not change: the
     * held plea and indicated plea dated the hearing date, with the allocation decision the form fills in.
     */
    private void resubmitClonedPleaAsTheHearingUiDoes(final ClonedStatDecHearing statDec, final UUID offenceId) {
        final UpdatePleaCommand resubmitted = UpdatePleaCommand.updatePleaCommand()
                .setHearingId(statDec.hearing.getId())
                .setPleas(singletonList(PleaModel.pleaModel()
                        .withOffenceId(offenceId)
                        .withAllocationDecision(CoreTestTemplates.allocationDecision(offenceId).build())
                        .withPlea(Plea.plea()
                                .withOffenceId(offenceId)
                                .withOriginatingHearingId(statDec.clonedPleaOriginatingHearingId)
                                .withPleaDate(statDec.hearingDate)
                                .withPleaValue(GUILTY)
                                .build())
                        .withIndicatedPlea(IndicatedPlea.indicatedPlea()
                                .withOffenceId(offenceId)
                                .withOriginatingHearingId(statDec.clonedPleaOriginatingHearingId)
                                .withIndicatedPleaDate(statDec.hearingDate)
                                .withIndicatedPleaValue(INDICATED_GUILTY)
                                .withSource(Source.IN_COURT)
                                .build())
                        .build()));
        updatePlea(getRequestSpec(), statDec.hearing.getId(), offenceId, resubmitted, statDec.applicationId);
    }

    private static final class ClonedStatDecHearing {
        private final InitiateHearingCommandHelper hearingHelper;
        private final Hearing hearing;
        private final UUID applicationId;
        private final List<UUID> offenceIds;
        private final LocalDate hearingDate;
        private final LocalDate clonedDate;
        private final UUID clonedPleaOriginatingHearingId;
        private final UUID clonedVerdictOriginatingHearingId;
        private final AllResultDefinitionsReferenceDataHelper resultDefinitions;

        private ClonedStatDecHearing(final InitiateHearingCommandHelper hearingHelper, final UUID applicationId,
                                     final List<UUID> offenceIds, final LocalDate hearingDate, final LocalDate clonedDate,
                                     final UUID clonedPleaOriginatingHearingId, final UUID clonedVerdictOriginatingHearingId,
                                     final AllResultDefinitionsReferenceDataHelper resultDefinitions) {
            this.hearingHelper = hearingHelper;
            this.hearing = hearingHelper.getHearing();
            this.applicationId = applicationId;
            this.offenceIds = offenceIds;
            this.hearingDate = hearingDate;
            this.clonedDate = clonedDate;
            this.clonedPleaOriginatingHearingId = clonedPleaOriginatingHearingId;
            this.clonedVerdictOriginatingHearingId = clonedVerdictOriginatingHearingId;
            this.resultDefinitions = resultDefinitions;
        }

        private String[] offenceIdStrings() {
            return offenceIds.stream().map(UUID::toString).toArray(String[]::new);
        }
    }

}
