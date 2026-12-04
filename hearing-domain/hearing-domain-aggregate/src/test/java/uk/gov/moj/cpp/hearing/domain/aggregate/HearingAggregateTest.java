package uk.gov.moj.cpp.hearing.domain.aggregate;

import static com.google.common.collect.ImmutableSet.of;
import static com.google.common.collect.Lists.newArrayList;
import static com.jayway.jsonassert.JsonAssert.with;
import static java.time.ZonedDateTime.now;
import static java.util.Collections.emptyList;
import static java.util.Collections.emptyMap;
import static java.util.Collections.singletonList;
import static java.util.Optional.ofNullable;
import static java.util.UUID.fromString;
import static java.util.UUID.randomUUID;
import static java.util.stream.Collectors.toList;
import static java.util.stream.Collectors.toSet;
import static uk.gov.justice.services.messaging.JsonObjects.createArrayBuilder;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;
import static org.codehaus.groovy.runtime.InvokerHelper.asList;
import static org.hamcrest.CoreMatchers.instanceOf;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.not;
import static org.hamcrest.CoreMatchers.notNullValue;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static uk.gov.moj.cpp.hearing.domain.event.ReleaseProvisionalHearingSlots.Reason.DROPPED_FROM_DRAFT;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.fail;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static uk.gov.justice.core.courts.Target.target;
import static uk.gov.justice.core.courts.Target2.target2;
import static uk.gov.justice.services.test.utils.core.random.RandomGenerator.*;
import static uk.gov.justice.services.test.utils.core.reflection.ReflectionUtil.setField;
import static uk.gov.moj.cpp.hearing.domain.HearingState.APPROVAL_REQUESTED;
import static uk.gov.moj.cpp.hearing.domain.HearingState.INITIALISED;
import static uk.gov.moj.cpp.hearing.domain.HearingState.SHARED;
import static uk.gov.moj.cpp.hearing.domain.HearingState.SHARED_AMEND_LOCKED_ADMIN_ERROR;
import static uk.gov.moj.cpp.hearing.domain.HearingState.SHARED_AMEND_LOCKED_USER_ERROR;
import static uk.gov.moj.cpp.hearing.domain.HearingState.VALIDATED;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.InitiateHearingCommandTemplates.initiateHearingTemplateForMagistrates;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.InitiateHearingCommandTemplates.standardInitiateHearingTemplate;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.InitiateHearingCommandTemplates.standardInitiateHearingTemplateWithAllLevelJudicialResults;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.InitiateHearingCommandTemplates.standardInitiateHearingTemplateWithIsBoxHearing;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.InitiateHearingCommandTemplates.standardInitiateHearingTemplateWithOffenceIndicatedPlea;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.InitiateHearingCommandTemplates.standardInitiateHearingTemplateWithOffencePlea;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.InitiateHearingCommandTemplates.standardInitiateHearingTemplateWithOffenceVerdict;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.SaveDraftResultsCommandTemplates.saveDraftResultCommandTemplate;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.initiateDefendantCommandTemplate;
import static uk.gov.moj.cpp.hearing.test.TestUtilities.asList;
import static uk.gov.moj.cpp.hearing.test.TestUtilities.with;
import static uk.gov.moj.cpp.hearing.domain.aggregate.util.PleaTypeUtil.guiltyPleaTypes;

import uk.gov.justice.core.courts.CourtCentre;
import uk.gov.justice.core.courts.CustodyTimeLimit;
import uk.gov.justice.core.courts.DefenceCounsel;
import uk.gov.justice.core.courts.Defendant;
import uk.gov.justice.core.courts.DelegatedPowers;
import uk.gov.justice.core.courts.Hearing;
import uk.gov.justice.core.courts.HearingDay;
import uk.gov.justice.core.courts.Person;
import uk.gov.justice.core.courts.PersonDefendant;
import uk.gov.justice.core.courts.IndicatedPlea;
import uk.gov.justice.core.courts.IndicatedPleaValue;
import uk.gov.justice.core.courts.Level;
import uk.gov.justice.core.courts.Offence;
import uk.gov.justice.core.courts.Plea;
import uk.gov.justice.core.courts.ProsecutionCase;
import uk.gov.justice.core.courts.ProsecutionCounsel;
import uk.gov.justice.core.courts.ResultLine;
import uk.gov.justice.core.courts.ResultLine2;
import uk.gov.justice.core.courts.Source;
import uk.gov.justice.core.courts.Target;
import uk.gov.justice.core.courts.Target2;
import uk.gov.justice.core.courts.Verdict;
import uk.gov.justice.core.courts.VerdictType;
import uk.gov.justice.core.courts.YouthCourt;
import uk.gov.justice.core.courts.JurisdictionType;
import uk.gov.justice.hearing.courts.CourtListRestricted;
import uk.gov.justice.services.test.utils.core.reflection.ReflectionUtil;
import uk.gov.moj.cpp.hearing.command.bookprovisional.ProvisionalHearingSlotInfo;
import uk.gov.moj.cpp.hearing.command.defendant.CaseDefendantDetailsWithHearingCommand;
import uk.gov.moj.cpp.hearing.command.hearing.details.HearingAmendCommand;
import uk.gov.moj.cpp.hearing.command.initiate.InitiateHearingCommand;
import uk.gov.moj.cpp.hearing.command.initiate.UpdateHearingWithInheritedPleaCommand;
import uk.gov.moj.cpp.hearing.command.logEvent.CorrectLogEventCommand;
import uk.gov.moj.cpp.hearing.command.logEvent.LogEventCommand;
import uk.gov.moj.cpp.hearing.command.result.NewAmendmentResult;
import uk.gov.moj.cpp.hearing.command.result.SaveDraftResultCommand;
import uk.gov.moj.cpp.hearing.command.result.SharedResultsCommandPrompt;
import uk.gov.moj.cpp.hearing.command.result.SharedResultsCommandResultLine;
import uk.gov.moj.cpp.hearing.command.result.SharedResultsCommandResultLineV2;
import uk.gov.moj.cpp.hearing.command.updateEvent.HearingEvent;
import uk.gov.moj.cpp.hearing.command.updateEvent.UpdateHearingEventsCommand;
import uk.gov.moj.cpp.hearing.domain.HearingState;
import uk.gov.moj.cpp.hearing.domain.ResultsError;
import uk.gov.moj.cpp.hearing.domain.aggregate.hearing.HearingAggregateMomento;
import uk.gov.moj.cpp.hearing.domain.event.BookProvisionalHearingSlots;
import uk.gov.moj.cpp.hearing.domain.event.CaseDefendantsUpdatedForHearing;
import uk.gov.moj.cpp.hearing.domain.event.ConvictionDateAdded;
import uk.gov.moj.cpp.hearing.domain.event.CustodyTimeLimitClockStopped;
import uk.gov.moj.cpp.hearing.domain.event.DefenceCounselAdded;
import uk.gov.moj.cpp.hearing.domain.event.DefenceCounselChangeIgnored;
import uk.gov.moj.cpp.hearing.domain.event.DefendantDetailsUpdated;
import uk.gov.moj.cpp.hearing.domain.event.DefendantsInYouthCourtUpdated;
import uk.gov.moj.cpp.hearing.domain.event.HearingAmended;
import uk.gov.moj.cpp.hearing.domain.event.PtphDetailSaved;
import uk.gov.moj.cpp.hearing.domain.event.PtphDetailFinalised;
import uk.gov.moj.cpp.hearing.domain.event.PtphDetailDeleted;
import uk.gov.moj.cpp.hearing.domain.event.HearingChangeIgnored;
import uk.gov.moj.cpp.hearing.domain.event.HearingDaysWithoutCourtCentreCorrected;
import uk.gov.moj.cpp.hearing.domain.event.CourtApplicationHearingDeleted;
import uk.gov.moj.cpp.hearing.domain.event.HearingMarkedAsDuplicate;
import uk.gov.moj.cpp.hearing.domain.event.HearingDeleted;
import uk.gov.moj.cpp.hearing.domain.event.HearingEffectiveTrial;
import uk.gov.moj.cpp.hearing.domain.event.HearingEventDeleted;
import uk.gov.moj.cpp.hearing.domain.event.HearingEventIgnored;
import uk.gov.moj.cpp.hearing.domain.event.HearingEventLogged;
import uk.gov.moj.cpp.hearing.domain.event.HearingEventsUpdated;
import uk.gov.moj.cpp.hearing.domain.event.HearingExtended;
import uk.gov.moj.cpp.hearing.domain.event.HearingInitiated;
import uk.gov.moj.cpp.hearing.domain.event.HearingLocked;
import uk.gov.moj.cpp.hearing.domain.event.HearingLockedByOtherUser;
import uk.gov.moj.cpp.hearing.domain.event.HearingUnallocated;
import uk.gov.moj.cpp.hearing.domain.event.HearingUnlocked;
import uk.gov.moj.cpp.hearing.domain.event.HearingUserAddedToJudiciary;
import uk.gov.moj.cpp.hearing.domain.event.IndicatedPleaUpdated;
import uk.gov.moj.cpp.hearing.domain.event.InheritedPlea;
import uk.gov.moj.cpp.hearing.domain.event.InheritedVerdictAdded;
import uk.gov.moj.cpp.hearing.domain.event.OffenceUpdated;
import uk.gov.moj.cpp.hearing.domain.event.OffenceUpdatedV2;
import uk.gov.moj.cpp.hearing.domain.event.OffencesRemovedFromExistingHearing;
import uk.gov.moj.cpp.hearing.domain.event.ProsecutionCounselAdded;
import uk.gov.moj.cpp.hearing.domain.event.ProsecutionCounselChangeIgnored;
import uk.gov.moj.cpp.hearing.domain.event.ReusableInfoSaved;
import uk.gov.moj.cpp.hearing.domain.event.ApplicationFinalisedOnTargetUpdated;
import uk.gov.moj.cpp.hearing.domain.event.VerdictUpsert;
import uk.gov.moj.cpp.hearing.domain.event.WitnessAddedToHearing;
import uk.gov.moj.cpp.hearing.domain.event.ReleaseProvisionalHearingSlots;
import uk.gov.moj.cpp.hearing.domain.event.result.ApprovalRequested;
import uk.gov.moj.cpp.hearing.domain.event.result.ApprovalRequestedV2;
import uk.gov.moj.cpp.hearing.domain.event.result.DraftResultDeletedV2;
import uk.gov.moj.cpp.hearing.domain.event.result.DraftResultSavedV2;
import uk.gov.moj.cpp.hearing.domain.event.result.ManageResultsFailed;
import uk.gov.moj.cpp.hearing.domain.event.result.MultipleDraftResultsSaved;
import uk.gov.moj.cpp.hearing.domain.event.result.ResultAmendmentsCancelledV2;
import uk.gov.moj.cpp.hearing.domain.event.result.ResultAmendmentsRejectedV2;
import uk.gov.moj.cpp.hearing.domain.event.result.ResultAmendmentsValidated;
import uk.gov.moj.cpp.hearing.domain.event.result.ResultsShared;
import uk.gov.moj.cpp.hearing.domain.event.result.ResultsSharedSuccess;
import uk.gov.moj.cpp.hearing.domain.event.result.ResultsSharedV3;
import uk.gov.moj.cpp.hearing.domain.event.result.SaveDraftResultFailed;
import uk.gov.moj.cpp.hearing.domain.event.result.ShareResultsFailed;
import uk.gov.moj.cpp.hearing.test.CoreTestTemplates;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;


import javax.json.JsonObject;

import org.apache.commons.lang3.SerializationException;
import org.apache.commons.lang3.SerializationUtils;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterEach;

public class HearingAggregateTest {

    private static final String GUILTY = "GUILTY";
    private static final String NOT_GUILTY = "NOT_GUILTY";
    private static final HearingAggregate HEARING_AGGREGATE = new HearingAggregate();
    public static final String OFFENCE = "OFFENCE";
    public static final String HEARING = "Hearing";

    public static final UUID USER_ID = randomUUID();
    private static final String RECORDED_LABEL_HEARING_END = "Hearing ended";

    @AfterEach
    public void teardown() {
        try {
            // ensure aggregate is serializable
            SerializationUtils.serialize(HEARING_AGGREGATE);
        } catch (final SerializationException e) {
            fail("Aggregate should be serializable");
        }
    }

    @Test
    void shouldInitiateHearing() {
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplateWithAllLevelJudicialResults();

        final HearingInitiated result = (HearingInitiated) new HearingAggregate().initiate(initiateHearingCommand.getHearing()).collect(Collectors.toList()).get(0);

        assertThat(result.getHearing().getId(), is(initiateHearingCommand.getHearing().getId()));
    }

    @Test
    void shouldNotUpdateHearingEventsNoHearing() {

        final UUID hearingId = randomUUID();

        final UpdateHearingEventsCommand updateHearingEventsCommand = UpdateHearingEventsCommand.builder()
                .withHearingId(hearingId)
                .withHearingEvents(singletonList(
                        HearingEvent.builder()
                                .withHearingEventId(randomUUID())
                                .withRecordedLabel(STRING.next())
                                .build()))
                .build();

        final HearingEventIgnored result = (HearingEventIgnored) new HearingAggregate()
                .updateHearingEvents(updateHearingEventsCommand.getHearingId(), updateHearingEventsCommand.getHearingEvents()).findFirst().orElse(null);

        assertNotNull(result);
        assertThat(result.getHearingId(), is(updateHearingEventsCommand.getHearingId()));
    }


    @Test
    void shouldRaiseSaveDraftResultsFailedEventWhenTargetIsInvalid() {
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplateWithAllLevelJudicialResults();

        final HearingAggregate hearingAggregate = new HearingAggregate();
        final HearingInitiated result = (HearingInitiated) hearingAggregate.initiate(initiateHearingCommand.getHearing()).collect(Collectors.toList()).get(0);

        final LocalDate hearingDay = result.getHearing().getHearingDays().get(0).getSittingDay().toLocalDate();
        final UUID hearingId = result.getHearing().getId();

        final List<Target> invalidTargets = Arrays.asList(Target.target()
                .withHearingId(hearingId)
                .withDefendantId(null)
                .withDraftResult(null)
                .withOffenceId(null)
                .withTargetId(randomUUID())
                .withShadowListed(null)
                .withHearingDay(hearingDay)
                .build());

        final SaveDraftResultFailed saveDraftResultFailed = (SaveDraftResultFailed) hearingAggregate.saveMultipleDraftResultsForHearingDay(invalidTargets, hearingDay, randomUUID()).collect(Collectors.toList()).get(0);

        assertThat(saveDraftResultFailed.getTarget().getHearingId(), is(hearingId));
    }

    @Test
    void shouldSaveMultipleDraftResultsForHearingDay() {
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplateWithAllLevelJudicialResults();

        final HearingAggregate hearingAggregate = new HearingAggregate();
        final HearingInitiated result = (HearingInitiated) hearingAggregate.initiate(initiateHearingCommand.getHearing()).collect(Collectors.toList()).get(0);

        final LocalDate hearingDay = result.getHearing().getHearingDays().get(0).getSittingDay().toLocalDate();
        final UUID hearingId = result.getHearing().getId();

        final List<Target> invalidTargets = Collections.emptyList();

        final MultipleDraftResultsSaved multipleDraftResultsSaved = (MultipleDraftResultsSaved) hearingAggregate.saveMultipleDraftResultsForHearingDay(invalidTargets, hearingDay, randomUUID()).collect(Collectors.toList()).get(0);

        assertThat(multipleDraftResultsSaved.getNumberOfTargets(), is(0));
    }

    @Test
    void shouldInitiateHearingWithAllResultsCleanedUp() {
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplateWithAllLevelJudicialResults();

        final HearingInitiated result = (HearingInitiated) new HearingAggregate().initiate(initiateHearingCommand.getHearing()).collect(Collectors.toList()).get(0);

        final Hearing targetHearing = result.getHearing();
        assertThat(targetHearing.getId(), is(initiateHearingCommand.getHearing().getId()));
        assertThat(targetHearing.getDefendantJudicialResults(), nullValue());
        assertThat(targetHearing.getProsecutionCases(), hasSize(greaterThanOrEqualTo(1)));
        targetHearing.getProsecutionCases().forEach(pc -> {
            assertThat(pc.getDefendants(), hasSize(greaterThanOrEqualTo(1)));
            pc.getDefendants().forEach(d -> {
                assertThat(d.getDefendantCaseJudicialResults(), nullValue());
                assertThat(d.getOffences(), hasSize(greaterThanOrEqualTo(1)));
                d.getOffences().forEach(o -> {
                    assertThat(o.getJudicialResults(), nullValue());
                });
            });
        });
    }

    @Test
    void shouldInitiateHearingOffencePlea() {

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        HEARING_AGGREGATE.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        final UUID offenceId = initiateHearingCommand.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getId();
        final LocalDate pleaDate = PAST_LOCAL_DATE.next();
        final UpdateHearingWithInheritedPleaCommand command = new UpdateHearingWithInheritedPleaCommand(
                randomUUID(),
                Plea.plea()
                        .withPleaValue(GUILTY)
                        .withPleaDate(pleaDate)
                        .withOffenceId(offenceId)
                        .withOriginatingHearingId(randomUUID())
                        .withDelegatedPowers(DelegatedPowers.delegatedPowers()
                                .withUserId(randomUUID())
                                .withFirstName(STRING.next())
                                .withLastName(STRING.next())
                                .build())
                        .build());

        final List<Object> events = HEARING_AGGREGATE.inheritPlea(initiateHearingCommand.getHearing().getId(), command.getPlea(), guiltyPleaTypes()).collect(Collectors.toList());

        final InheritedPlea event = (InheritedPlea) events.get(0);
        assertThat(event.getHearingId(), is(initiateHearingCommand.getHearing().getId()));
        assertThat(event.getPlea().getOffenceId(), is(command.getPlea().getOffenceId()));
        assertThat(event.getPlea().getPleaDate(), is(command.getPlea().getPleaDate()));
        assertThat(event.getPlea().getPleaValue(), is(command.getPlea().getPleaValue()));
        assertThat(event.getPlea().getDelegatedPowers().getUserId(), is(command.getPlea().getDelegatedPowers().getUserId()));
        assertThat(event.getPlea().getDelegatedPowers().getFirstName(), is(command.getPlea().getDelegatedPowers().getFirstName()));
        assertThat(event.getPlea().getDelegatedPowers().getLastName(), is(command.getPlea().getDelegatedPowers().getLastName()));

        final ConvictionDateAdded convictionDateAdded = (ConvictionDateAdded) events.get(1);
        assertThat(convictionDateAdded.getHearingId(), is(initiateHearingCommand.getHearing().getId()));
        assertThat(convictionDateAdded.getOffenceId(), is(offenceId));
        assertThat(convictionDateAdded.getConvictionDate(), is(pleaDate));
    }

    @Test
    void shouldRemoveConvictionDateWhenInheritingNotGuiltyPlea() {
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final UUID offenceId = initiateHearingCommand.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getId();
        final LocalDate existingConvictionDate = PAST_LOCAL_DATE.next();
        initiateHearingCommand.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0)
                .setConvictionDate(existingConvictionDate);

        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        final LocalDate pleaDate = PAST_LOCAL_DATE.next();
        final Plea plea = Plea.plea()
                .withPleaValue(NOT_GUILTY)
                .withPleaDate(pleaDate)
                .withOffenceId(offenceId)
                .withOriginatingHearingId(randomUUID())
                .build();

        final List<Object> events = hearingAggregate.inheritPlea(initiateHearingCommand.getHearing().getId(), plea, guiltyPleaTypes()).collect(Collectors.toList());

        assertThat(events.size(), is(2));
        assertThat(events.get(0), instanceOf(InheritedPlea.class));
        assertThat(events.get(1), instanceOf(uk.gov.moj.cpp.hearing.domain.event.ConvictionDateRemoved.class));

        final uk.gov.moj.cpp.hearing.domain.event.ConvictionDateRemoved convictionDateRemoved =
                (uk.gov.moj.cpp.hearing.domain.event.ConvictionDateRemoved) events.get(1);
        assertThat(convictionDateRemoved.getHearingId(), is(initiateHearingCommand.getHearing().getId()));
        assertThat(convictionDateRemoved.getOffenceId(), is(offenceId));
    }

    @Test
    void shouldOnlyRaiseInheritedPleaWhenInheritingNotGuiltyWithoutConvictionDate() {
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        HEARING_AGGREGATE.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        final UUID offenceId = initiateHearingCommand.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getId();
        final Plea plea = Plea.plea()
                .withPleaValue(NOT_GUILTY)
                .withPleaDate(PAST_LOCAL_DATE.next())
                .withOffenceId(offenceId)
                .withOriginatingHearingId(randomUUID())
                .build();

        final List<Object> events = HEARING_AGGREGATE.inheritPlea(initiateHearingCommand.getHearing().getId(), plea, guiltyPleaTypes()).collect(Collectors.toList());

        assertThat(events.size(), is(1));
        assertThat(events.get(0), instanceOf(InheritedPlea.class));
    }

    @Test
    void shouldNotInitiateHearingOffencePleaWhenHearingDateHasPassedPleaDate() {

        final UpdateHearingWithInheritedPleaCommand command = new UpdateHearingWithInheritedPleaCommand(
                randomUUID(),
                Plea.plea()
                        .withPleaValue(GUILTY)
                        .withPleaDate(LocalDate.now())
                        .withOffenceId(randomUUID())
                        .withOriginatingHearingId(randomUUID())
                        .withDelegatedPowers(DelegatedPowers.delegatedPowers()
                                .withUserId(randomUUID())
                                .withFirstName(STRING.next())
                                .withLastName(STRING.next())
                                .build())
                        .build());
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        HEARING_AGGREGATE.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        final Stream<Object> results =  HEARING_AGGREGATE.inheritPlea(initiateHearingCommand.getHearing().getId(), command.getPlea(), guiltyPleaTypes());

        assertTrue(results.findAny().isEmpty(), "Should return empty stream for shared hearing state");

    }

    @Test
    void updateHearingWithIndicatedPlea_shouldReturnWarning_whenHearingStateIsShared() {
        UUID hearingId = randomUUID();
        IndicatedPlea indicatedPlea = mock(IndicatedPlea.class);

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();

        final CaseDefendantDetailsWithHearingCommand command = with(
                initiateDefendantCommandTemplate(initiateHearingCommand.getHearing().getId()),
                template -> template.getDefendant().setId(initiateHearingCommand.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getId()));


        HEARING_AGGREGATE.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        HEARING_AGGREGATE.apply(ResultsShared.builder().withHearing(Hearing.hearing().withId(randomUUID()).build()).build());

        Stream<Object> result = HEARING_AGGREGATE.updateHearingWithIndicatedPlea(hearingId, indicatedPlea);

        assertTrue(result.findAny().isEmpty(), "Should return empty stream for shared hearing state");
    }

    @Test
    void shouldNotRaiseInheritedPleaEventWhenInheritPleaCalledWithHearingResultShared() {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final UUID hearingId = randomUUID();
        final Plea plea = Plea.plea()
                .withPleaValue(GUILTY)
                .withPleaDate(PAST_LOCAL_DATE.next())
                .withOffenceId(randomUUID())
                .withOriginatingHearingId(randomUUID())
                .withDelegatedPowers(DelegatedPowers.delegatedPowers()
                        .withUserId(randomUUID())
                        .withFirstName(STRING.next())
                        .withLastName(STRING.next())
                        .build())
                .build();
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();

        final CaseDefendantDetailsWithHearingCommand command = with(
                initiateDefendantCommandTemplate(initiateHearingCommand.getHearing().getId()),
                template -> template.getDefendant().setId(initiateHearingCommand.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getId()));


        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        hearingAggregate.apply(ResultsShared.builder().withHearing(Hearing.hearing().withId(randomUUID()).build()).build());


        final Stream<Object> eventStream = hearingAggregate.inheritPlea(hearingId, plea, guiltyPleaTypes());
        final List<Object> events = eventStream.collect(Collectors.toList());

        assertThat(events.size(), is(0));

    }

    @Test
    void shouldUpdateOffenceWithIndicatedPleaRetained() {

        final HearingAggregate hearingAggregate = new HearingAggregate();
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplateWithOffenceIndicatedPlea();

        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        final Hearing hearing = hearingAggregate.getHearing();
        final UUID offenceId = hearing.getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getId();
        final UUID defendantId = hearing.getProsecutionCases().get(0).getDefendants().get(0).getId();
        final Offence offence = hearing.getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0);

        assertThat(offence.getIndicatedPlea().getIndicatedPleaValue(), is(IndicatedPleaValue.INDICATED_GUILTY));

        final Offence offenceWithOutIndicatedPlea = Offence.offence()
                .withValuesFrom(offence)
                .withIndicatedPlea(null)
                .build();

        final Stream<Object> eventStreams = hearingAggregate.updateOffence(hearing.getId(), defendantId, offenceWithOutIndicatedPlea);

        final List<Object> eventCollection = eventStreams.collect(toList());
        assertThat(eventCollection.size(), Matchers.is(1));

        final OffenceUpdated offenceUpdated = (OffenceUpdated) eventCollection.get(0);

        assertThat(offenceUpdated.getHearingId(), is(hearing.getId()));
        assertThat(offenceUpdated.getDefendantId(), is(defendantId));
        assertThat(offenceUpdated.getOffence().getId(), is(offenceId));
        assertThat(offenceUpdated.getOffence().getIndicatedPlea().getIndicatedPleaValue(), is(IndicatedPleaValue.INDICATED_GUILTY));


    }

    @Test
    void shouldUpdateOffenceWithIndicatedPleaRetainedV2() {

        final HearingAggregate hearingAggregate = new HearingAggregate();
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplateWithOffenceIndicatedPlea();

        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        final Hearing hearing = hearingAggregate.getHearing();
        final UUID offenceId = hearing.getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getId();
        final UUID defendantId = hearing.getProsecutionCases().get(0).getDefendants().get(0).getId();
        final Offence offence = hearing.getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0);

        assertThat(offence.getIndicatedPlea().getIndicatedPleaValue(), is(IndicatedPleaValue.INDICATED_GUILTY));

        final Offence offenceWithOutIndicatedPlea = Offence.offence()
                .withValuesFrom(offence)
                .withIndicatedPlea(null)
                .build();

        final Stream<Object> eventStreams = hearingAggregate.updateOffenceV2(hearing.getId(), defendantId, singletonList(offenceWithOutIndicatedPlea));

        final List<Object> eventCollection = eventStreams.collect(toList());
        assertThat(eventCollection.size(), Matchers.is(1));

        final OffenceUpdatedV2 offenceUpdated = (OffenceUpdatedV2) eventCollection.get(0);

        assertThat(offenceUpdated.getHearingId(), is(hearing.getId()));
        assertThat(offenceUpdated.getDefendantId(), is(defendantId));
        assertThat(offenceUpdated.getOffences().get(0).getId(), is(offenceId));
        assertThat(offenceUpdated.getOffences().get(0).getIndicatedPlea().getIndicatedPleaValue(), is(IndicatedPleaValue.INDICATED_GUILTY));

    }

    @Test
    void  shouldUpdateExistingPleaIfInheritHearingOffencePleaReceived() {

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplateWithOffencePlea();

        HEARING_AGGREGATE.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        final Hearing hearing = HEARING_AGGREGATE.getHearing();
        final UUID offenceId = hearing.getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getId();
        final Offence offence = hearing.getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0);

        assertThat(offence.getPlea().getPleaValue(), is(NOT_GUILTY));


        final InheritedPlea inheritedPlea = InheritedPlea.inheritedPlea()
                .setPlea(Plea.plea()
                        .withPleaValue(GUILTY)
                        .withPleaDate(PAST_LOCAL_DATE.next())
                        .withOffenceId(offenceId)
                        .withOriginatingHearingId(hearing.getId())
                        .withDelegatedPowers(DelegatedPowers.delegatedPowers()
                                .withUserId(randomUUID())
                                .withFirstName(STRING.next())
                                .withLastName(STRING.next())
                                .build())
                        .build())
                .setHearingId(hearing.getId());

        HEARING_AGGREGATE.apply(inheritedPlea);

        final LocalDate hearingDay = LocalDate.of(2023, 02, 02);
        final ZonedDateTime sharedTime = ZonedDateTime.now();
        final YouthCourt youthCourt = YouthCourt.youthCourt()
                .withYouthCourtId(randomUUID())
                .build();

        final UUID resultLine1Id = randomUUID();
        final UUID resultLine2Id = randomUUID();

        final SharedResultsCommandResultLineV2 resultLine1 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(sharedTime)
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine1Id)
                .withResultDefinitionId(randomUUID())
                .build();

        final SharedResultsCommandResultLineV2 resultLine2 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(sharedTime)
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine2Id)
                .withResultDefinitionId(randomUUID())
                .build();

        final List<SharedResultsCommandResultLineV2> resultLines = Arrays.asList(resultLine1, resultLine2);

        final DelegatedPowers courtClerk = DelegatedPowers.delegatedPowers().withFirstName(STRING.next())
                .withLastName(STRING.next())
                .withUserId(randomUUID())
                .build();

        final Stream<Object> eventStreams = HEARING_AGGREGATE.shareResultForDay(hearing.getId(), courtClerk, sharedTime, resultLines, emptyList(), HearingState.SHARED, youthCourt, hearingDay, USER_ID, 1);

        final List<Object> eventCollection = eventStreams.collect(toList());
        assertThat(eventCollection.size(), Matchers.is(2));

        final ResultsSharedSuccess resultsSharedSuccess = (ResultsSharedSuccess) eventCollection.get(0);
        final ResultsSharedV3 resultsSharedV3 = (ResultsSharedV3) eventCollection.get(1);
        final Hearing updatedHearing = resultsSharedV3.getHearing();
        final Offence updatedOffence = updatedHearing.getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0);
        assertThat(resultsSharedV3.getHearingDay(), Matchers.is(hearingDay));
        assertThat(resultsSharedV3.getTargets().size(), Matchers.is(1));
        assertThat(resultsSharedV3.getTargets().get(0).getHearingDay(), Matchers.is(hearingDay));
        assertNotNull(resultsSharedSuccess);
        assertThat(updatedOffence.getPlea().getPleaValue(), is(GUILTY));

    }

    @Test
    void  shouldUpdateExistingVerdictIfInheritHearingOffenceVerdictReceived() {

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplateWithOffenceVerdict();

        HEARING_AGGREGATE.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        final Hearing hearing = HEARING_AGGREGATE.getHearing();
        final UUID offenceId = hearing.getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getId();
        final Offence offence = hearing.getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0);

        assertThat(offence.getVerdict().getVerdictType().getCategoryType(), is(NOT_GUILTY));

        final InheritedVerdictAdded inheritedVerdictAdded = new InheritedVerdictAdded(hearing.getId(), Verdict.verdict()
                .withVerdictType(VerdictType.verdictType()
                        .withId(randomUUID())
                        .withCategoryType(GUILTY)
                        .withCategory("Guilty")
                        .build())
                .withOffenceId(offenceId)
                .withVerdictDate(LocalDate.now())
                .build());
        HEARING_AGGREGATE.apply(inheritedVerdictAdded);

        final LocalDate hearingDay = LocalDate.now();
        final ZonedDateTime sharedTime = ZonedDateTime.now();
        final YouthCourt youthCourt = YouthCourt.youthCourt()
                .withYouthCourtId(randomUUID())
                .build();

        final UUID resultLine1Id = randomUUID();
        final UUID resultLine2Id = randomUUID();

        final SharedResultsCommandResultLineV2 resultLine1 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(sharedTime)
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine1Id)
                .withResultDefinitionId(randomUUID())
                .build();

        final SharedResultsCommandResultLineV2 resultLine2 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(sharedTime)
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine2Id)
                .withResultDefinitionId(randomUUID())
                .build();

        final List<SharedResultsCommandResultLineV2> resultLines = Arrays.asList(resultLine1, resultLine2);

        final DelegatedPowers courtClerk = DelegatedPowers.delegatedPowers().withFirstName(STRING.next())
                .withLastName(STRING.next())
                .withUserId(randomUUID())
                .build();

        final Stream<Object> eventStreams = HEARING_AGGREGATE.shareResultForDay(hearing.getId(), courtClerk, sharedTime, resultLines, emptyList(), HearingState.SHARED, youthCourt, hearingDay, USER_ID, 1);

        final List<Object> eventCollection = eventStreams.toList();
        assertThat(eventCollection.size(), Matchers.is(2));

        final ResultsSharedSuccess resultsSharedSuccess = (ResultsSharedSuccess) eventCollection.get(0);
        final ResultsSharedV3 resultsSharedV3 = (ResultsSharedV3) eventCollection.get(1);
        final Hearing updatedHearing = resultsSharedV3.getHearing();
        final Offence updatedOffence = updatedHearing.getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0);
        assertThat(resultsSharedV3.getHearingDay(), Matchers.is(hearingDay));
        assertThat(resultsSharedV3.getTargets().size(), Matchers.is(1));
        assertThat(resultsSharedV3.getTargets().get(0).getHearingDay(), Matchers.is(hearingDay));
        assertNotNull(resultsSharedSuccess);
        assertThat(updatedOffence.getVerdict().getVerdictType().getCategoryType(), is(GUILTY));
        assertThat(updatedOffence.getVerdict().getVerdictType().getCategory(), is("Guilty"));

    }


    @Test
    void  shouldClearExistingVerdictIfInheritHearingOffenceVerdictReceived() {

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplateWithOffenceVerdict();

        HEARING_AGGREGATE.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        final Hearing hearing = HEARING_AGGREGATE.getHearing();
        final UUID offenceId = hearing.getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getId();
        final Offence offence = hearing.getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0);

        assertThat(offence.getVerdict().getVerdictType().getCategoryType(), is(NOT_GUILTY));


        final InheritedVerdictAdded inheritedVerdictAdded = new InheritedVerdictAdded(hearing.getId(), Verdict.verdict()
                .withVerdictType(VerdictType.verdictType()
                        .withCategoryType(GUILTY)
                        .withCategory("Guilty")
                        .build())
                .withOffenceId(offenceId)
                .withVerdictDate(LocalDate.now())
                .withIsDeleted(true)
                .build());


        HEARING_AGGREGATE.apply(inheritedVerdictAdded);

        final LocalDate hearingDay = LocalDate.of(2022, 02, 02);
        final ZonedDateTime sharedTime = ZonedDateTime.now();
        final YouthCourt youthCourt = YouthCourt.youthCourt()
                .withYouthCourtId(randomUUID())
                .build();

        final UUID resultLine1Id = randomUUID();
        final UUID resultLine2Id = randomUUID();

        final SharedResultsCommandResultLineV2 resultLine1 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(sharedTime)
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine1Id)
                .withResultDefinitionId(randomUUID())
                .build();

        final SharedResultsCommandResultLineV2 resultLine2 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(sharedTime)
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine2Id)
                .withResultDefinitionId(randomUUID())
                .build();

        final List<SharedResultsCommandResultLineV2> resultLines = Arrays.asList(resultLine1, resultLine2);

        final DelegatedPowers courtClerk = DelegatedPowers.delegatedPowers().withFirstName(STRING.next())
                .withLastName(STRING.next())
                .withUserId(randomUUID())
                .build();

        final Stream<Object> eventStreams = HEARING_AGGREGATE.shareResultForDay(hearing.getId(), courtClerk, sharedTime, resultLines, emptyList(), HearingState.SHARED, youthCourt, hearingDay, USER_ID, 1);

        final List<Object> eventCollection = eventStreams.collect(toList());
        assertThat(eventCollection.size(), Matchers.is(2));

        final ResultsSharedSuccess resultsSharedSuccess = (ResultsSharedSuccess) eventCollection.get(0);
        final ResultsSharedV3 resultsSharedV3 = (ResultsSharedV3) eventCollection.get(1);
        final Hearing updatedHearing = resultsSharedV3.getHearing();
        final Offence updatedOffence = updatedHearing.getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0);
        assertThat(resultsSharedV3.getHearingDay(), Matchers.is(hearingDay));
        assertThat(resultsSharedV3.getTargets().size(), Matchers.is(1));
        assertThat(resultsSharedV3.getTargets().get(0).getHearingDay(), Matchers.is(hearingDay));
        assertNotNull(resultsSharedSuccess);
        assertThat(updatedOffence.getVerdict(), is(nullValue()));

    }


    @Test
    void  shouldClearExistingVerdictIfUpdateHearingOffenceVerdictReceived() {

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplateWithOffenceVerdict();

        HEARING_AGGREGATE.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        final Hearing hearing = HEARING_AGGREGATE.getHearing();
        final UUID offenceId = hearing.getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getId();
        final Offence offence = hearing.getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0);

        assertThat(offence.getVerdict().getVerdictType().getCategoryType(), is(NOT_GUILTY));

        final VerdictUpsert verdictUpsert = new VerdictUpsert();
        verdictUpsert.setHearingId(hearing.getId());
        verdictUpsert.setVerdict(Verdict.verdict().withOffenceId(offenceId).withOriginatingHearingId(hearing.getId())
                .withVerdictType(VerdictType.verdictType().withCategoryType("").withCategory("").build()).withIsDeleted(true).build());

        HEARING_AGGREGATE.apply(verdictUpsert);

        final LocalDate hearingDay = LocalDate.of(2022, 12, 02);
        final ZonedDateTime sharedTime = ZonedDateTime.now();
        final YouthCourt youthCourt = YouthCourt.youthCourt()
                .withYouthCourtId(randomUUID())
                .build();

        final UUID resultLine1Id = randomUUID();
        final UUID resultLine2Id = randomUUID();

        final SharedResultsCommandResultLineV2 resultLine1 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(sharedTime)
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine1Id)
                .withResultDefinitionId(randomUUID())
                .build();

        final SharedResultsCommandResultLineV2 resultLine2 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(sharedTime)
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine2Id)
                .withResultDefinitionId(randomUUID())
                .build();

        final List<SharedResultsCommandResultLineV2> resultLines = Arrays.asList(resultLine1, resultLine2);

        final DelegatedPowers courtClerk = DelegatedPowers.delegatedPowers().withFirstName(STRING.next())
                .withLastName(STRING.next())
                .withUserId(randomUUID())
                .build();

        final Stream<Object> eventStreams = HEARING_AGGREGATE.shareResultForDay(hearing.getId(), courtClerk, sharedTime, resultLines, emptyList(), HearingState.SHARED, youthCourt, hearingDay, USER_ID, 1);

        final List<Object> eventCollection = eventStreams.collect(toList());
        assertThat(eventCollection.size(), Matchers.is(2));

        final ResultsSharedSuccess resultsSharedSuccess = (ResultsSharedSuccess) eventCollection.get(0);
        final ResultsSharedV3 resultsSharedV3 = (ResultsSharedV3) eventCollection.get(1);
        final Hearing updatedHearing = resultsSharedV3.getHearing();
        final Offence updatedOffence = updatedHearing.getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0);
        assertThat(resultsSharedV3.getHearingDay(), Matchers.is(hearingDay));
        assertThat(resultsSharedV3.getTargets().size(), Matchers.is(1));
        assertThat(resultsSharedV3.getTargets().get(0).getHearingDay(), Matchers.is(hearingDay));
        assertNotNull(resultsSharedSuccess);
        assertThat(updatedOffence.getVerdict(), is(nullValue()));

    }

    @Test
    void shouldIgnoreLogHearingEventGivenNoPreviousHearing() {

        final LogEventCommand logEventCommand = LogEventCommand.builder()
                .withHearingEventId(randomUUID())
                .withHearingId(randomUUID())
                .withEventTime(PAST_ZONED_DATE_TIME.next())
                .withLastModifiedTime(PAST_ZONED_DATE_TIME.next())
                .withRecordedLabel(STRING.next())
                .withHearingEventDefinitionId(randomUUID())
                .withAlterable(false)
                .build();
        final uk.gov.moj.cpp.hearing.eventlog.HearingEvent hearingEvent = uk.gov.moj.cpp.hearing.eventlog.HearingEvent.builder()
                .withHearingEventId(logEventCommand.getHearingEventId())
                .withEventTime(logEventCommand.getEventTime())
                .withLastModifiedTime(logEventCommand.getLastModifiedTime())
                .withRecordedLabel(logEventCommand.getRecordedLabel()).build();

        final HearingEventIgnored hearingEventIgnored = (HearingEventIgnored) new HearingAggregate()
                .logHearingEvent(logEventCommand.getHearingId(), logEventCommand.getHearingEventDefinitionId(), logEventCommand.getAlterable(), logEventCommand.getDefenceCounselId(), hearingEvent, Arrays.asList(randomUUID()), randomUUID()).collect(Collectors.toList()).get(0);

        assertThat(hearingEventIgnored.getReason(), is("Hearing not found"));
        assertThat(hearingEventIgnored.getHearingId(), is(logEventCommand.getHearingId()));
        assertThat(hearingEventIgnored.getEventTime(), is(logEventCommand.getEventTime()));
        assertThat(hearingEventIgnored.getRecordedLabel(), is(logEventCommand.getRecordedLabel()));
        assertThat(hearingEventIgnored.getHearingEventDefinitionId(), is(logEventCommand.getHearingEventDefinitionId()));
        assertThat(hearingEventIgnored.getHearingEventId(), is(logEventCommand.getHearingEventId()));
        assertThat(hearingEventIgnored.isAlterable(), is(false));

    }

    @Test
    void shouldIgnoreLogHearingEventGivenAPreviousEventId() {

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();

        final LogEventCommand logEventCommand = LogEventCommand.builder()
                .withHearingEventId(randomUUID())
                .withHearingId(randomUUID())
                .withEventTime(PAST_ZONED_DATE_TIME.next())
                .withLastModifiedTime(PAST_ZONED_DATE_TIME.next())
                .withRecordedLabel(STRING.next())
                .withHearingEventDefinitionId(randomUUID())
                .withAlterable(false)
                .build();

        final uk.gov.moj.cpp.hearing.eventlog.HearingEvent hearingEvent = uk.gov.moj.cpp.hearing.eventlog.HearingEvent.builder()
                .withHearingEventId(logEventCommand.getHearingEventId())
                .withEventTime(logEventCommand.getEventTime())
                .withLastModifiedTime(logEventCommand.getLastModifiedTime())
                .withRecordedLabel(logEventCommand.getRecordedLabel()).build();

        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        hearingAggregate.logHearingEvent(logEventCommand.getHearingId(), logEventCommand.getHearingEventDefinitionId(), logEventCommand.getAlterable(), logEventCommand.getDefenceCounselId(), hearingEvent, Arrays.asList(randomUUID()), randomUUID()).collect(Collectors.toList()).get(0);

        final HearingEventIgnored hearingEventIgnored = (HearingEventIgnored) hearingAggregate
                .logHearingEvent(logEventCommand.getHearingId(), logEventCommand.getHearingEventDefinitionId(), logEventCommand.getAlterable(), logEventCommand.getDefenceCounselId(), hearingEvent, Arrays.asList(randomUUID()), randomUUID()).collect(Collectors.toList()).get(0);

        assertThat(hearingEventIgnored.getReason(), is("Already logged"));
        assertThat(hearingEventIgnored.getHearingId(), is(logEventCommand.getHearingId()));
        assertThat(hearingEventIgnored.getEventTime(), is(logEventCommand.getEventTime()));
        assertThat(hearingEventIgnored.getRecordedLabel(), is(logEventCommand.getRecordedLabel()));
        assertThat(hearingEventIgnored.getHearingEventDefinitionId(), is(logEventCommand.getHearingEventDefinitionId()));
        assertThat(hearingEventIgnored.getHearingEventId(), is(logEventCommand.getHearingEventId()));
        assertThat(hearingEventIgnored.isAlterable(), is(false));

    }

    @Test
    void shouldIgnoreLogHearingEventGivenHearingIsBoxHearing() {
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplateWithIsBoxHearing(true);

        final LogEventCommand logEventCommand = LogEventCommand.builder()
                .withHearingEventId(randomUUID())
                .withHearingId(randomUUID())
                .withEventTime(PAST_ZONED_DATE_TIME.next())
                .withLastModifiedTime(PAST_ZONED_DATE_TIME.next())
                .withRecordedLabel(STRING.next())
                .withHearingEventDefinitionId(randomUUID())
                .withAlterable(false)
                .build();

        final uk.gov.moj.cpp.hearing.eventlog.HearingEvent hearingEvent = uk.gov.moj.cpp.hearing.eventlog.HearingEvent.builder()
                .withHearingEventId(logEventCommand.getHearingEventId())
                .withEventTime(logEventCommand.getEventTime())
                .withLastModifiedTime(logEventCommand.getLastModifiedTime())
                .withRecordedLabel(logEventCommand.getRecordedLabel()).build();

        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        final HearingEventIgnored hearingEventIgnored = (HearingEventIgnored) hearingAggregate
                .logHearingEvent(logEventCommand.getHearingId(), logEventCommand.getHearingEventDefinitionId(), logEventCommand.getAlterable(), logEventCommand.getDefenceCounselId(), hearingEvent, Arrays.asList(randomUUID()), randomUUID()).collect(Collectors.toList()).get(0);

        assertThat(hearingEventIgnored.getReason(), is("Hearing Event Log not allowed for Box Hearing"));
        assertThat(hearingEventIgnored.getHearingId(), is(logEventCommand.getHearingId()));
        assertThat(hearingEventIgnored.getEventTime(), is(logEventCommand.getEventTime()));
        assertThat(hearingEventIgnored.getRecordedLabel(), is(logEventCommand.getRecordedLabel()));
        assertThat(hearingEventIgnored.getHearingEventDefinitionId(), is(logEventCommand.getHearingEventDefinitionId()));
        assertThat(hearingEventIgnored.getHearingEventId(), is(logEventCommand.getHearingEventId()));
        assertThat(hearingEventIgnored.isAlterable(), is(false));
    }

    @Test
    void shouldAmendHearing() {

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final HearingAmendCommand hearingAmendCommand = new HearingAmendCommand(randomUUID(),SHARED_AMEND_LOCKED_ADMIN_ERROR);
        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));
        final HearingAmended hearingAmended = (HearingAmended) hearingAggregate
                .amendHearing(hearingAmendCommand.getHearingId(), hearingAmendCommand.getHearingId(), hearingAmendCommand.getNewHearingState()).collect(Collectors.toList()).get(0);
        assertThat(hearingAmended.getHearingId(), is(hearingAmendCommand.getHearingId()));
        assertThat(hearingAmended.getNewHearingState(), is(hearingAmendCommand.getNewHearingState()));
    }

    @Test
    void shouldLoglogHearingEvent() {

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();

        final LogEventCommand logEventCommand = LogEventCommand.builder()
                .withHearingEventId(randomUUID())
                .withHearingId(randomUUID())
                .withEventTime(PAST_ZONED_DATE_TIME.next())
                .withLastModifiedTime(PAST_ZONED_DATE_TIME.next())
                .withRecordedLabel(STRING.next())
                .withHearingEventDefinitionId(randomUUID())
                .withAlterable(false)
                .build();
        final uk.gov.moj.cpp.hearing.eventlog.HearingEvent hearingEvent = uk.gov.moj.cpp.hearing.eventlog.HearingEvent.builder()
                .withHearingEventId(logEventCommand.getHearingEventId())
                .withEventTime(logEventCommand.getEventTime())
                .withLastModifiedTime(logEventCommand.getLastModifiedTime())
                .withRecordedLabel(logEventCommand.getRecordedLabel()).build();

        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        final HearingEventLogged hearingEventLogged = (HearingEventLogged) hearingAggregate
                .logHearingEvent(logEventCommand.getHearingId(), logEventCommand.getHearingEventDefinitionId(), logEventCommand.getAlterable(), logEventCommand.getDefenceCounselId(), hearingEvent, Arrays.asList(randomUUID()), randomUUID()).collect(Collectors.toList()).get(0);

        assertHearingEventLogged(hearingEventLogged, logEventCommand, initiateHearingCommand);
    }

    @Test
    void shouldLogHearingEvent() {

        final UUID previousHearingEventId = randomUUID();

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();

        final CorrectLogEventCommand correctLogEventCommand = CorrectLogEventCommand.builder()
                .withHearingEventId(previousHearingEventId)
                .withLastestHearingEventId(randomUUID())
                .withHearingId(randomUUID())
                .withEventTime(PAST_ZONED_DATE_TIME.next())
                .withLastModifiedTime(PAST_ZONED_DATE_TIME.next())
                .withRecordedLabel(STRING.next())
                .withHearingEventDefinitionId(randomUUID())
                .withAlterable(false)
                .withDefenceCounselId(randomUUID())
                .build();
        final uk.gov.moj.cpp.hearing.eventlog.HearingEvent hearingEventCorrection = uk.gov.moj.cpp.hearing.eventlog.HearingEvent.builder()
                .withHearingEventId(correctLogEventCommand.getHearingEventId())
                .withEventTime(correctLogEventCommand.getEventTime())
                .withLastModifiedTime(correctLogEventCommand.getLastModifiedTime())
                .withRecordedLabel(correctLogEventCommand.getRecordedLabel()).build();

        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));
        final LogEventCommand logEventCommand = LogEventCommand.builder()
                .withHearingEventId(previousHearingEventId)
                .withHearingId(randomUUID())
                .withEventTime(PAST_ZONED_DATE_TIME.next())
                .withLastModifiedTime(PAST_ZONED_DATE_TIME.next())
                .withRecordedLabel(STRING.next())
                .withHearingEventDefinitionId(randomUUID())
                .withAlterable(false)
                .build();
        final uk.gov.moj.cpp.hearing.eventlog.HearingEvent hearingEvent = uk.gov.moj.cpp.hearing.eventlog.HearingEvent.builder()
                .withHearingEventId(logEventCommand.getHearingEventId())
                .withEventTime(logEventCommand.getEventTime())
                .withLastModifiedTime(logEventCommand.getLastModifiedTime())
                .withRecordedLabel(logEventCommand.getRecordedLabel()).build();

        hearingAggregate.logHearingEvent(logEventCommand.getHearingId(), logEventCommand.getHearingEventDefinitionId(), logEventCommand.getAlterable(), logEventCommand.getDefenceCounselId(), hearingEvent, Arrays.asList(randomUUID()), randomUUID());


        final List<Object> events = hearingAggregate.correctHearingEvent(correctLogEventCommand.getLatestHearingEventId(),
                correctLogEventCommand.getHearingId(),
                correctLogEventCommand.getHearingEventDefinitionId(),
                correctLogEventCommand.getAlterable(),
                correctLogEventCommand.getDefenceCounselId(),
                hearingEventCorrection,
                randomUUID()).collect(Collectors.toList());

        final HearingEventDeleted hearingEventDeleted = (HearingEventDeleted) events.get(0);
        assertThat(hearingEventDeleted.getHearingEventId(), is(previousHearingEventId));


        final HearingEventLogged hearingEventLogged = (HearingEventLogged) events.get(1);

        assertThat(hearingEventLogged.getHearingEventId(), is(correctLogEventCommand.getLatestHearingEventId()));
        assertThat(hearingEventLogged.getLastHearingEventId(), is(previousHearingEventId));
        assertThat(hearingEventLogged.getHearingId(), is(correctLogEventCommand.getHearingId()));
        assertThat(hearingEventLogged.getEventTime(), is(correctLogEventCommand.getEventTime()));
        assertThat(hearingEventLogged.getLastModifiedTime(), is(correctLogEventCommand.getLastModifiedTime()));
        assertThat(hearingEventLogged.getRecordedLabel(), is(correctLogEventCommand.getRecordedLabel()));
        assertThat(hearingEventLogged.getHearingEventDefinitionId(), is(correctLogEventCommand.getHearingEventDefinitionId()));
        assertThat(hearingEventLogged.isAlterable(), is(false));
        assertThat(hearingEventLogged.getCourtCentre().getId(), is(initiateHearingCommand.getHearing().getCourtCentre().getId()));
        assertThat(hearingEventLogged.getCourtCentre().getName(), is(initiateHearingCommand.getHearing().getCourtCentre().getName()));
        assertThat(hearingEventLogged.getCourtCentre().getRoomId(), is(initiateHearingCommand.getHearing().getCourtCentre().getRoomId()));
        assertThat(hearingEventLogged.getCourtCentre().getRoomName(), is(initiateHearingCommand.getHearing().getCourtCentre().getRoomName()));
        assertThat(hearingEventLogged.getCaseURN(), is(initiateHearingCommand.getHearing().getProsecutionCases().get(0).getProsecutionCaseIdentifier().getCaseURN()));
        assertThat(hearingEventLogged.getHearingType().getId(), is(initiateHearingCommand.getHearing().getType().getId()));
        assertThat(hearingEventLogged.getHearingType().getDescription(), is(initiateHearingCommand.getHearing().getType().getDescription()));
        assertThat(hearingEventLogged.getDefenceCounselId(), is(correctLogEventCommand.getDefenceCounselId()));
    }

    @Test
    void shouldRaiseStopCustodyTimeLimitEventAfterResultIsShared () {

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();

        final ZonedDateTime sittingDay = ZonedDateTime.now(ZoneOffset.UTC).minusDays(2);

        final CourtCentre courtCentre = CoreTestTemplates.courtCentre().build();


        final UUID defendantId1 = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID defendantId2 = randomUUID();
        final UUID offenceId2 = randomUUID();
        final UUID caseId = randomUUID();


        final Defendant defendant1 = Defendant.defendant()
                .withId(defendantId1)
                .withOffences(asList(uk.gov.justice.core.courts.Offence.offence()
                        .withId(offenceId1)
                        .withPlea(Plea.plea()
                                .withOffenceId(offenceId1)
                                .withPleaValue("GUILTY")
                                .build())
                        .withCustodyTimeLimit(CustodyTimeLimit.custodyTimeLimit()
                                .withTimeLimit(LocalDate.now())
                                .withDaysSpent(10)
                                .build())
                        .build()))
                .build();

        final Defendant defendant2 = Defendant.defendant()
                .withId(defendantId2)
                .withOffences(asList(uk.gov.justice.core.courts.Offence.offence()
                        .withId(offenceId2).build()))
                .build();
        final Hearing hearing = Hearing.hearing()
                .withHasSharedResults(true)
                .withId(initiateHearingCommand.getHearing().getId())
                .withProsecutionCases(asList(ProsecutionCase.prosecutionCase()
                        .withDefendants(asList(defendant1, defendant2)

                        ).build()))
                .withHearingDays(asList(CoreTestTemplates.hearingDay(sittingDay, courtCentre).build()))
                .build();

        hearing.setHasSharedResults(false);


        final HearingAggregate hearingAggregate = new HearingAggregate();

        hearingAggregate.apply(new HearingInitiated(hearing));


        final LocalDate hearingDay = LocalDate.of(2022, 02, 02);


        final Target2 target1 = target2().withTargetId(randomUUID())
                .withDefendantId(defendantId1)
                .withOffenceId(offenceId1)
                .withCaseId(caseId)
                .withHearingId(hearing.getId())
                .withResultLines(asList(ResultLine2.resultLine2()
                        .withResultLineId(randomUUID())
                        .withDefendantId(defendantId1)
                        .withCaseId(caseId)
                        .withLevel(Level.OFFENCE)
                        .withOffenceId(offenceId1)
                        .withNonStandaloneAncillaryResult(false)
                        .withAutoPopulateBooleanResult(randomUUID())
                        .withCategory("I")
                        .build()))
                .withHearingDay(hearingDay)
                .build();
        final Target2 target2 = target2().withTargetId(randomUUID())
                .withDefendantId(defendantId2)
                .withOffenceId(offenceId2)
                .withCaseId(caseId)
                .withHearingId(hearing.getId())
                .withHearingDay(hearingDay)
                .withResultLines(asList(ResultLine2.resultLine2()
                        .withResultLineId(randomUUID())
                        .withDefendantId(defendantId2)
                        .withCaseId(caseId)
                        .withLevel(Level.OFFENCE)
                        .withOffenceId(offenceId2)
                        .withNonStandaloneAncillaryResult(false)
                        .withCategory("I")
                        .withAutoPopulateBooleanResult(randomUUID())
                        .build()))
                .build();


        hearingAggregate.apply(ResultsSharedV3.builder()
                .withNewAmendmentResults(asList(new NewAmendmentResult(randomUUID(), ZonedDateTime.now())))
                .withTargets(asList(target1, target2))
                .withHearingDay(hearingDay)
                .withHearing(hearing)
                .build()

        );

        final ArrayList<UUID> referenceResultIds = new ArrayList<>(Arrays.asList(fromString("eb2e4c4f-b738-4a4d-9cce-0572cecb7cb8")));
        final Stream<Object> stream = hearingAggregate.stopCustodyTimeLimitClock(referenceResultIds, hearing);

        final List<Object> events = stream.collect(Collectors.toList());
        assertThat(events.size(), Matchers.is(1));

        final CustodyTimeLimitClockStopped custodyTimeLimitClockStopped = (CustodyTimeLimitClockStopped) events.get(0);
        assertThat(custodyTimeLimitClockStopped.getHearingId(), Matchers.is(hearing.getId()));
        assertThat(custodyTimeLimitClockStopped.getOffenceIds().size(), Matchers.is(1));
        assertThat(custodyTimeLimitClockStopped.getOffenceIds().containsAll(Arrays.asList(offenceId1)), Matchers.is(true));

    }


    @Test
    void shouldNotRaiseStopCustodyTimeLimitEventWhenResultISNotShared () {

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();

        final ZonedDateTime sittingDay = ZonedDateTime.now(ZoneOffset.UTC).minusDays(2);

        final CourtCentre courtCentre = CoreTestTemplates.courtCentre().build();


        final UUID defendantId1 = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID defendantId2 = randomUUID();
        final UUID offenceId2 = randomUUID();


        final Defendant defendant1 = Defendant.defendant()
                .withId(defendantId1)
                .withOffences(asList(uk.gov.justice.core.courts.Offence.offence()
                        .withId(offenceId1)
                        .withPlea(Plea.plea()
                                .withOffenceId(offenceId1)
                                .withPleaValue("GUILTY")
                                .build())
                        .withCustodyTimeLimit(CustodyTimeLimit.custodyTimeLimit()
                                .withTimeLimit(LocalDate.now())
                                .withDaysSpent(10)
                                .build())
                        .build()))
                .build();

        final Defendant defendant2 = Defendant.defendant()
                .withId(defendantId2)
                .withOffences(asList(uk.gov.justice.core.courts.Offence.offence()
                        .withId(offenceId2).build()))
                .build();
        final Hearing hearing = Hearing.hearing()
                .withHasSharedResults(true)
                .withId(initiateHearingCommand.getHearing().getId())
                .withProsecutionCases(asList(ProsecutionCase.prosecutionCase()
                        .withDefendants(asList(defendant1, defendant2)

                        ).build()))
                .withHearingDays(asList(CoreTestTemplates.hearingDay(sittingDay, courtCentre).build()))
                .build();

        hearing.setHasSharedResults(false);


        final HearingAggregate hearingAggregate = new HearingAggregate();

        hearingAggregate.apply(new HearingInitiated(hearing));


        final LocalDate hearingDay = LocalDate.of(2022, 02, 02);

        final ArrayList<UUID> referenceResultIds = new ArrayList<>(Arrays.asList(fromString("eb2e4c4f-b738-4a4d-9cce-0572cecb7cb8")));

        final Stream<Object> stream = hearingAggregate.stopCustodyTimeLimitClock(referenceResultIds, hearing);

        final List<Object> events = stream.collect(Collectors.toList());
        checkHearingEventIgnored(events);
    }



    @Test
    void shouldNotRaiseCTLClockStoppedEventForNewtonHearing() {

        final UUID previousHearingEventId = randomUUID();

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        initiateHearingCommand.getHearing().getType().setId(fromString("b4352aac-5c07-30c5-a7f5-7d123c80775a"));

        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));
        final LogEventCommand logEventCommand = LogEventCommand.builder()
                .withHearingEventId(previousHearingEventId)
                .withHearingId(randomUUID())
                .withEventTime(PAST_ZONED_DATE_TIME.next())
                .withLastModifiedTime(PAST_ZONED_DATE_TIME.next())
                .withRecordedLabel(STRING.next())
                .withHearingEventDefinitionId(randomUUID())
                .withAlterable(false)
                .build();

        final uk.gov.moj.cpp.hearing.eventlog.HearingEvent hearingEvent = uk.gov.moj.cpp.hearing.eventlog.HearingEvent.builder()
                .withHearingEventId(logEventCommand.getHearingEventId())
                .withEventTime(logEventCommand.getEventTime())
                .withLastModifiedTime(logEventCommand.getLastModifiedTime())
                .withRecordedLabel(logEventCommand.getRecordedLabel()).build();

        final List<Object> events = hearingAggregate.logHearingEvent(logEventCommand.getHearingId(), logEventCommand.getHearingEventDefinitionId(), logEventCommand.getAlterable(), logEventCommand.getDefenceCounselId(), hearingEvent, Arrays.asList(randomUUID()), randomUUID()).collect(Collectors.toList());
        assertThat(events.size(), is(1));

    }

    @Test
    void shouldIgnoreCorrectHearingEventGivenInvalidPreviousEventId() {

        final UUID previousHearingEventId = randomUUID();

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();

        final CorrectLogEventCommand correctLogEventCommand = CorrectLogEventCommand.builder()
                .withHearingEventId(previousHearingEventId)
                .withLastestHearingEventId(randomUUID())
                .withHearingId(randomUUID())
                .withEventTime(PAST_ZONED_DATE_TIME.next())
                .withLastModifiedTime(PAST_ZONED_DATE_TIME.next())
                .withRecordedLabel(STRING.next())
                .withHearingEventDefinitionId(randomUUID())
                .withAlterable(false)
                .build();
        final uk.gov.moj.cpp.hearing.eventlog.HearingEvent hearingEventCorrection = uk.gov.moj.cpp.hearing.eventlog.HearingEvent.builder()
                .withHearingEventId(correctLogEventCommand.getHearingEventId())
                .withEventTime(correctLogEventCommand.getEventTime())
                .withLastModifiedTime(correctLogEventCommand.getLastModifiedTime())
                .withRecordedLabel(correctLogEventCommand.getRecordedLabel()).build();

        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        final HearingEventIgnored hearingEventIgnored = (HearingEventIgnored) hearingAggregate
                .correctHearingEvent(correctLogEventCommand.getLatestHearingEventId(),
                        correctLogEventCommand.getHearingId(),
                        correctLogEventCommand.getHearingEventDefinitionId(),
                        correctLogEventCommand.getAlterable(),
                        correctLogEventCommand.getDefenceCounselId(),
                        hearingEventCorrection,
                        randomUUID()).collect(Collectors.toList()).get(0);

        assertThat(hearingEventIgnored.getReason(), is("Hearing event not found"));
        assertThat(hearingEventIgnored.getHearingId(), is(correctLogEventCommand.getHearingId()));
        assertThat(hearingEventIgnored.getEventTime(), is(correctLogEventCommand.getEventTime()));
        assertThat(hearingEventIgnored.getRecordedLabel(), is(correctLogEventCommand.getRecordedLabel()));
        assertThat(hearingEventIgnored.getHearingEventDefinitionId(), is(correctLogEventCommand.getHearingEventDefinitionId()));
        assertThat(hearingEventIgnored.getHearingEventId(), is(correctLogEventCommand.getHearingEventId()));
        assertThat(hearingEventIgnored.isAlterable(), is(false));
    }

    @Test
    void shouldIgnorelogHearingEventGivenEventHasBeenDeleted() {

        final UUID previousHearingEventId = randomUUID();

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();

        final HearingAggregate hearingAggregate = new HearingAggregate();

        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        final LogEventCommand logEventCommandArbitrary = LogEventCommand.builder()
                .withHearingEventId(previousHearingEventId)
                .withHearingId(randomUUID())
                .withEventTime(PAST_ZONED_DATE_TIME.next())
                .withLastModifiedTime(PAST_ZONED_DATE_TIME.next())
                .withRecordedLabel(STRING.next())
                .withHearingEventDefinitionId(randomUUID())
                .withAlterable(false)
                .build();
        final uk.gov.moj.cpp.hearing.eventlog.HearingEvent hearingEventArbitrary = uk.gov.moj.cpp.hearing.eventlog.HearingEvent.builder()
                .withHearingEventId(logEventCommandArbitrary.getHearingEventId())
                .withEventTime(logEventCommandArbitrary.getEventTime())
                .withLastModifiedTime(logEventCommandArbitrary.getLastModifiedTime())
                .withRecordedLabel(logEventCommandArbitrary.getRecordedLabel()).build();

        hearingAggregate.logHearingEvent(logEventCommandArbitrary.getHearingId(), logEventCommandArbitrary.getHearingEventDefinitionId(), logEventCommandArbitrary.getAlterable(), logEventCommandArbitrary.getDefenceCounselId(), hearingEventArbitrary, Arrays.asList(randomUUID()), randomUUID());

        final CorrectLogEventCommand logEventCommandCorrectionArbitrary = CorrectLogEventCommand.builder()
                .withHearingEventId(previousHearingEventId)
                .withLastestHearingEventId(randomUUID())
                .withHearingId(randomUUID())
                .withEventTime(PAST_ZONED_DATE_TIME.next())
                .withLastModifiedTime(PAST_ZONED_DATE_TIME.next())
                .withRecordedLabel(STRING.next())
                .withHearingEventDefinitionId(randomUUID())
                .withAlterable(false)
                .build();
        final uk.gov.moj.cpp.hearing.eventlog.HearingEvent hearingEventCorrectionArbitrary = uk.gov.moj.cpp.hearing.eventlog.HearingEvent.builder()
                .withHearingEventId(logEventCommandCorrectionArbitrary.getHearingEventId())
                .withEventTime(logEventCommandCorrectionArbitrary.getEventTime())
                .withLastModifiedTime(logEventCommandCorrectionArbitrary.getLastModifiedTime())
                .withRecordedLabel(logEventCommandCorrectionArbitrary.getRecordedLabel()).build();

        hearingAggregate.correctHearingEvent(logEventCommandCorrectionArbitrary.getLatestHearingEventId(), logEventCommandCorrectionArbitrary.getHearingId(), logEventCommandCorrectionArbitrary.getHearingEventDefinitionId(), logEventCommandCorrectionArbitrary.getAlterable(), logEventCommandCorrectionArbitrary.getDefenceCounselId(), hearingEventCorrectionArbitrary, randomUUID());

        hearingAggregate.logHearingEvent(logEventCommandArbitrary.getHearingId(), logEventCommandArbitrary.getHearingEventDefinitionId(), logEventCommandArbitrary.getAlterable(), logEventCommandArbitrary.getDefenceCounselId(), hearingEventArbitrary, Arrays.asList(randomUUID()), randomUUID());

        final LogEventCommand logEventCommand = LogEventCommand.builder()
                .withHearingEventId(previousHearingEventId)
                .withHearingId(randomUUID())
                .withEventTime(PAST_ZONED_DATE_TIME.next())
                .withLastModifiedTime(PAST_ZONED_DATE_TIME.next())
                .withRecordedLabel(STRING.next())
                .withHearingEventDefinitionId(randomUUID())
                .withAlterable(false)
                .build();
        final uk.gov.moj.cpp.hearing.eventlog.HearingEvent hearingEvent = uk.gov.moj.cpp.hearing.eventlog.HearingEvent.builder()
                .withHearingEventId(logEventCommand.getHearingEventId())
                .withEventTime(logEventCommand.getEventTime())
                .withLastModifiedTime(logEventCommand.getLastModifiedTime())
                .withRecordedLabel(logEventCommand.getRecordedLabel()).build();


        final HearingEventIgnored hearingEventIgnored = (HearingEventIgnored) hearingAggregate
                .logHearingEvent(logEventCommand.getHearingId(), logEventCommand.getHearingEventDefinitionId(), logEventCommand.getAlterable(), logEventCommand.getDefenceCounselId(), hearingEvent, Arrays.asList(randomUUID()), randomUUID()).collect(Collectors.toList()).get(0);

        assertThat(hearingEventIgnored.getReason(), is("Already deleted"));
        assertThat(hearingEventIgnored.getHearingId(), is(logEventCommand.getHearingId()));
        assertThat(hearingEventIgnored.getEventTime(), is(logEventCommand.getEventTime()));
        assertThat(hearingEventIgnored.getRecordedLabel(), is(logEventCommand.getRecordedLabel()));
        assertThat(hearingEventIgnored.getHearingEventDefinitionId(), is(logEventCommand.getHearingEventDefinitionId()));
        assertThat(hearingEventIgnored.getHearingEventId(), is(logEventCommand.getHearingEventId()));
        assertThat(hearingEventIgnored.isAlterable(), is(false));
    }


    @Test
    void shouldHearingEventNotIgnoredGivenEventHasPreivouslyBeenDeleted() {

        final UUID previousHearingEventId = randomUUID();

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();

        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        final LogEventCommand logEventCommandArbitrary = LogEventCommand.builder()
                .withHearingEventId(previousHearingEventId)
                .withHearingId(randomUUID())
                .withEventTime(PAST_ZONED_DATE_TIME.next())
                .withLastModifiedTime(PAST_ZONED_DATE_TIME.next())
                .withRecordedLabel(STRING.next())
                .withHearingEventDefinitionId(randomUUID())
                .withAlterable(false)
                .build();
        final uk.gov.moj.cpp.hearing.eventlog.HearingEvent hearingEventArbitrary = uk.gov.moj.cpp.hearing.eventlog.HearingEvent.builder()
                .withHearingEventId(logEventCommandArbitrary.getHearingEventId())
                .withEventTime(logEventCommandArbitrary.getEventTime())
                .withLastModifiedTime(logEventCommandArbitrary.getLastModifiedTime())
                .withRecordedLabel(logEventCommandArbitrary.getRecordedLabel()).build();


        hearingAggregate.logHearingEvent(logEventCommandArbitrary.getHearingId(),
                logEventCommandArbitrary.getHearingEventDefinitionId(),
                logEventCommandArbitrary.getAlterable(),
                logEventCommandArbitrary.getDefenceCounselId(), hearingEventArbitrary, Arrays.asList(randomUUID()), randomUUID());

        final CorrectLogEventCommand correctLogEventCommand = CorrectLogEventCommand.builder()
                .withHearingEventId(previousHearingEventId)
                .withLastestHearingEventId(randomUUID())
                .withHearingId(randomUUID())
                .withEventTime(PAST_ZONED_DATE_TIME.next())
                .withLastModifiedTime(PAST_ZONED_DATE_TIME.next())
                .withRecordedLabel(STRING.next())
                .withHearingEventDefinitionId(randomUUID())
                .withAlterable(false)
                .build();
        final uk.gov.moj.cpp.hearing.eventlog.HearingEvent hearingEventCorrection = uk.gov.moj.cpp.hearing.eventlog.HearingEvent.builder()
                .withHearingEventId(correctLogEventCommand.getHearingEventId())
                .withEventTime(correctLogEventCommand.getEventTime())
                .withLastModifiedTime(correctLogEventCommand.getLastModifiedTime())
                .withRecordedLabel(correctLogEventCommand.getRecordedLabel()).build();

        hearingAggregate.correctHearingEvent(correctLogEventCommand.getLatestHearingEventId(),
                correctLogEventCommand.getHearingId(),
                correctLogEventCommand.getHearingEventDefinitionId(),
                correctLogEventCommand.getAlterable(),
                correctLogEventCommand.getDefenceCounselId(),
                hearingEventCorrection,
                randomUUID());

        final HearingEventIgnored hearingEventIgnored = (HearingEventIgnored) hearingAggregate
                .correctHearingEvent(correctLogEventCommand.getLatestHearingEventId(),
                        correctLogEventCommand.getHearingId(),
                        correctLogEventCommand.getHearingEventDefinitionId(),
                        correctLogEventCommand.getAlterable(),
                        correctLogEventCommand.getDefenceCounselId(),
                        hearingEventCorrection,
                        randomUUID()).collect(Collectors.toList()).get(0);

        assertThat(hearingEventIgnored.getReason(), is("Already deleted"));
        assertThat(hearingEventIgnored.getHearingId(), is(correctLogEventCommand.getHearingId()));
        assertThat(hearingEventIgnored.getEventTime(), is(correctLogEventCommand.getEventTime()));
        assertThat(hearingEventIgnored.getRecordedLabel(), is(correctLogEventCommand.getRecordedLabel()));
        assertThat(hearingEventIgnored.getHearingEventDefinitionId(), is(correctLogEventCommand.getHearingEventDefinitionId()));
        assertThat(hearingEventIgnored.getHearingEventId(), is(correctLogEventCommand.getHearingEventId()));
        assertThat(hearingEventIgnored.isAlterable(), is(false));
    }

    @Test
    void shouldUpdateDefendantDetailsNotIgnoreWhenResultShared() {

        final int expected = 0;

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();

        final CaseDefendantDetailsWithHearingCommand command = with(
                initiateDefendantCommandTemplate(initiateHearingCommand.getHearing().getId()),
                template -> template.getDefendant().setId(initiateHearingCommand.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getId()));

        final HearingAggregate hearingAggregate = new HearingAggregate();

        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        hearingAggregate.apply(ResultsShared.builder().withHearing(Hearing.hearing().withId(randomUUID()).build()).build());

        final Stream<Object> stream = hearingAggregate.updateDefendantDetails(command.getHearingId(), command.getDefendant());

        assertEquals(expected, stream.count());
    }

    @Test
    void shouldUpdateDefendantDetailsWhenResultNotShared() {

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();

        final Hearing hearing = initiateHearingCommand.getHearing();

        final CaseDefendantDetailsWithHearingCommand command = with(
                initiateDefendantCommandTemplate(hearing.getId()),
                template -> {
                    template.getDefendant().setId(hearing.getProsecutionCases().get(0).getDefendants().get(0).getId());
                    template.getDefendant().setMasterDefendantId(hearing.getProsecutionCases().get(0).getDefendants().get(0).getMasterDefendantId());
                    template.getDefendant().setProsecutionCaseId(hearing.getProsecutionCases().get(0).getDefendants().get(0).getProsecutionCaseId());
                });

        final HearingAggregate hearingAggregate = new HearingAggregate();

        hearingAggregate.apply(new HearingInitiated(hearing));

        final DefendantDetailsUpdated result = (DefendantDetailsUpdated) hearingAggregate.updateDefendantDetails(command.getHearingId(), command.getDefendant()).collect(Collectors.toList()).get(0);

        assertThat(hearingAggregate.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getPersonDefendant().getPersonDetails().getFirstName(), Matchers.is(result.getDefendant().getPersonDefendant().getPersonDetails().getFirstName()));
        assertThat(hearingAggregate.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getMasterDefendantId(), Matchers.is(result.getDefendant().getMasterDefendantId()));
        assertThat(hearingAggregate.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getPersonDefendant().getPersonDetails().getLastName(), Matchers.is(result.getDefendant().getPersonDefendant().getPersonDetails().getLastName()));

    }

    @Test
    void shouldEmitCourtListRestrictedWhenDefendantDetailsUpdatedAndDefendantIsUnderEighteen() {
        final LocalDate hearingDate = LocalDate.of(2024, 6, 1);
        final ZonedDateTime sittingDay = hearingDate.atStartOfDay(ZoneOffset.UTC);
        final UUID hearingId = randomUUID();
        final UUID prosecutionCaseId = randomUUID();
        final UUID defendantId = randomUUID();
        final LocalDate underAgeDob = LocalDate.of(2010, 6, 2);

        final Defendant hearingDefendant = Defendant.defendant()
                .withId(defendantId)
                .withProsecutionCaseId(prosecutionCaseId)
                .withPersonDefendant(PersonDefendant.personDefendant()
                        .withPersonDetails(Person.person()
                                .withFirstName("John")
                                .withLastName("Doe")
                                .build())
                        .build())
                .build();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(sittingDay).build()))
                .withProsecutionCases(singletonList(ProsecutionCase.prosecutionCase()
                        .withId(prosecutionCaseId)
                        .withDefendants(singletonList(hearingDefendant))
                        .build()))
                .withHasSharedResults(false)
                .build();

        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(hearing));

        final uk.gov.moj.cpp.hearing.command.defendant.Defendant commandDefendant = new uk.gov.moj.cpp.hearing.command.defendant.Defendant();
        commandDefendant.setId(defendantId);
        commandDefendant.setProsecutionCaseId(prosecutionCaseId);
        commandDefendant.setPersonDefendant(PersonDefendant.personDefendant()
                .withPersonDetails(Person.person()
                        .withFirstName("Young")
                        .withLastName("Minor")
                        .withDateOfBirth(underAgeDob)
                        .build())
                .build());

        final List<Object> events = hearingAggregate.updateDefendantDetails(hearingId, commandDefendant)
                .collect(Collectors.toList());

        assertThat(events, hasSize(2));
        assertThat(events.get(0), instanceOf(DefendantDetailsUpdated.class));
        assertThat(events.get(1), instanceOf(uk.gov.moj.cpp.hearing.domain.event.CourtListRestricted.class));

        final uk.gov.moj.cpp.hearing.domain.event.CourtListRestricted restrictedEvent =
                (uk.gov.moj.cpp.hearing.domain.event.CourtListRestricted) events.get(1);
        assertThat(restrictedEvent.getHearingId(), is(hearingId));
        assertThat(restrictedEvent.getDefendantIds(), hasSize(1));
        assertThat(restrictedEvent.getDefendantIds().get(0), is(defendantId));
        assertThat(restrictedEvent.getRestrictCourtList(), is(true));
    }

    @Test
    void shouldNotEmitCourtListRestrictedWhenDefendantDetailsUpdatedAndDefendantIsOverEighteen() {
        final LocalDate hearingDate = LocalDate.of(2024, 6, 1);
        final ZonedDateTime sittingDay = hearingDate.atStartOfDay(ZoneOffset.UTC);
        final UUID hearingId = randomUUID();
        final UUID prosecutionCaseId = randomUUID();
        final UUID defendantId = randomUUID();
        final LocalDate adultDob = LocalDate.of(2000, 1, 1);

        final Defendant hearingDefendant = Defendant.defendant()
                .withId(defendantId)
                .withProsecutionCaseId(prosecutionCaseId)
                .withPersonDefendant(PersonDefendant.personDefendant()
                        .withPersonDetails(Person.person()
                                .withFirstName("Adult")
                                .withLastName("Defendant")
                                .build())
                        .build())
                .build();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(sittingDay).build()))
                .withProsecutionCases(singletonList(ProsecutionCase.prosecutionCase()
                        .withId(prosecutionCaseId)
                        .withDefendants(singletonList(hearingDefendant))
                        .build()))
                .withHasSharedResults(false)
                .build();

        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(hearing));

        final uk.gov.moj.cpp.hearing.command.defendant.Defendant commandDefendant = new uk.gov.moj.cpp.hearing.command.defendant.Defendant();
        commandDefendant.setId(defendantId);
        commandDefendant.setProsecutionCaseId(prosecutionCaseId);
        commandDefendant.setPersonDefendant(PersonDefendant.personDefendant()
                .withPersonDetails(Person.person()
                        .withFirstName("Updated")
                        .withLastName("Adult")
                        .withDateOfBirth(adultDob)
                        .build())
                .build());

        final List<Object> events = hearingAggregate.updateDefendantDetails(hearingId, commandDefendant)
                .collect(Collectors.toList());

        assertThat(events, hasSize(1));
        assertThat(events.get(0), instanceOf(DefendantDetailsUpdated.class));
    }

    @Test
    void shouldNotEmitCourtListRestrictedWhenDefendantDetailsUpdatedAndDefendantHasNoDob() {
        final LocalDate hearingDate = LocalDate.of(2024, 6, 1);
        final ZonedDateTime sittingDay = hearingDate.atStartOfDay(ZoneOffset.UTC);
        final UUID hearingId = randomUUID();
        final UUID prosecutionCaseId = randomUUID();
        final UUID defendantId = randomUUID();

        final Defendant hearingDefendant = Defendant.defendant()
                .withId(defendantId)
                .withProsecutionCaseId(prosecutionCaseId)
                .withPersonDefendant(PersonDefendant.personDefendant()
                        .withPersonDetails(Person.person()
                                .withFirstName("John")
                                .withLastName("Doe")
                                .build()) // no dateOfBirth
                        .build())
                .build();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(sittingDay).build()))
                .withProsecutionCases(singletonList(ProsecutionCase.prosecutionCase()
                        .withId(prosecutionCaseId)
                        .withDefendants(singletonList(hearingDefendant))
                        .build()))
                .withHasSharedResults(false)
                .build();

        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(hearing));

        final uk.gov.moj.cpp.hearing.command.defendant.Defendant commandDefendant = new uk.gov.moj.cpp.hearing.command.defendant.Defendant();
        commandDefendant.setId(defendantId);
        commandDefendant.setProsecutionCaseId(prosecutionCaseId);
        commandDefendant.setPersonDefendant(PersonDefendant.personDefendant()
                .withPersonDetails(Person.person()
                        .withFirstName("John")
                        .withLastName("Doe")
                        .build()) // no dateOfBirth
                .build());

        final List<Object> events = hearingAggregate.updateDefendantDetails(hearingId, commandDefendant)
                .collect(Collectors.toList());

        assertThat(events, hasSize(1));
        assertThat(events.get(0), instanceOf(DefendantDetailsUpdated.class));
    }


    @Test
    void shouldUpdateHearingEvents() {

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();

        final UpdateHearingEventsCommand updateHearingEventsCommand = UpdateHearingEventsCommand.builder()
                .withHearingId(initiateHearingCommand.getHearing().getId())
                .withHearingEvents(singletonList(HearingEvent.builder()
                        .withHearingEventId(randomUUID())
                        .withRecordedLabel(STRING.next())
                        .build()))
                .build();

        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        final HearingEventsUpdated result = (HearingEventsUpdated) hearingAggregate.updateHearingEvents(updateHearingEventsCommand.getHearingId(), updateHearingEventsCommand.getHearingEvents()).findFirst().orElse(null);

        assertNotNull(result);
        assertThat(result.getHearingEvents().get(0).getHearingEventId(), is(updateHearingEventsCommand.getHearingEvents().get(0).getHearingEventId()));
        assertThat(result.getHearingEvents().get(0).getRecordedLabel(), is(updateHearingEventsCommand.getHearingEvents().get(0).getRecordedLabel()));
        assertThat(result.getHearingId(), is(updateHearingEventsCommand.getHearingId()));
    }


    @Test
    void shouldNotLogPauseHearingEventIfNoActiveHearingsReturned() {

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();

        final LogEventCommand logEventCommand = LogEventCommand.builder()
                .withHearingEventId(randomUUID())
                .withHearingId(randomUUID())
                .withEventTime(PAST_ZONED_DATE_TIME.next())
                .withLastModifiedTime(PAST_ZONED_DATE_TIME.next())
                .withRecordedLabel(STRING.next())
                .withHearingEventDefinitionId(randomUUID())
                .withAlterable(false)
                .build();
        final uk.gov.moj.cpp.hearing.eventlog.HearingEvent hearingEvent = uk.gov.moj.cpp.hearing.eventlog.HearingEvent.builder()
                .withHearingEventId(logEventCommand.getHearingEventId())
                .withEventTime(logEventCommand.getEventTime())
                .withLastModifiedTime(logEventCommand.getLastModifiedTime())
                .withRecordedLabel(logEventCommand.getRecordedLabel()).build();

        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        final List<Object> events = hearingAggregate
                .logHearingEvent(logEventCommand.getHearingId(), logEventCommand.getHearingEventDefinitionId(), logEventCommand.getAlterable(), logEventCommand.getDefenceCounselId(), hearingEvent, Arrays.asList(randomUUID()), randomUUID()).collect(Collectors.toList());

        final HearingEventLogged startHearingEventLogged = (HearingEventLogged) events.get(0);
        assertHearingEventLogged(startHearingEventLogged, logEventCommand, initiateHearingCommand);
    }

    @Test
    void shouldNotRaiseEventWhenHearingResultHasAlreadyShared() {


        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();

        final Hearing hearing = initiateHearingCommand.getHearing();
        hearing.setHasSharedResults(false);


        final HearingAggregate hearingAggregate = new HearingAggregate();

        hearingAggregate.apply(new HearingInitiated(hearing));


        final LocalDate hearingDay = LocalDate.of(2022, 02, 02);


        hearingAggregate.apply(ResultsSharedV3.builder()
                .withNewAmendmentResults(asList(new NewAmendmentResult(randomUUID(), ZonedDateTime.now())))
                .withHearingDay(hearingDay)
                .withHearing(Hearing.hearing()
                        .withHasSharedResults(true)
                        .withId(hearing.getId())
                        .build()
                )
                .build()
        );

        final Stream<Object> stream = hearingAggregate.addOrUpdateCaseDefendantsForHearing(initiateHearingCommand.getHearing().getId(), ProsecutionCase.prosecutionCase().build());
        checkHearingEventIgnored(stream.toList());
    }

    @Test
    void shouldNotRaiseEventWhenHearingIsUnAllocated() {


        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();

        final Hearing hearing = initiateHearingCommand.getHearing();

        final HearingAggregate hearingAggregate = new HearingAggregate();

        hearingAggregate.apply(new HearingInitiated(hearing));


        hearingAggregate.apply(new HearingUnallocated(asList(randomUUID()), asList(randomUUID()), asList(randomUUID()), hearing.getId()));

        final Stream<Object> stream = hearingAggregate.addOrUpdateCaseDefendantsForHearing(initiateHearingCommand.getHearing().getId(), ProsecutionCase.prosecutionCase().build());
        checkHearingEventIgnored(stream.toList());
    }


    @Test
    void shouldRaiseEventWhenHearingResultHasNotAlreadyShared() {
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        hearing.setHasSharedResults(Boolean.FALSE);

        hearingAggregate.apply(new HearingInitiated(hearing));

        final CaseDefendantsUpdatedForHearing caseDefendantsUpdatedForHearing = (CaseDefendantsUpdatedForHearing)
                hearingAggregate.addOrUpdateCaseDefendantsForHearing(hearing.getId(), ProsecutionCase.prosecutionCase().build())
                        .findFirst()
                        .orElse(null);

        assertThat(caseDefendantsUpdatedForHearing.getHearingId(), is(hearing.getId()));
    }

    @Test
    void shouldRaiseEventWhenNewDefendantAddedToHearing() {
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        hearing.setHasSharedResults(Boolean.FALSE);

        UUID prosecutionCaseId = randomUUID();
        UUID defendantId = randomUUID();
        UUID offenceId = randomUUID();
        Offence offence = Offence.offence().withId(offenceId).build();
        Defendant defendant = Defendant.defendant().withId(defendantId).withOffences(singletonList(offence)).build();
        ProsecutionCase prosecutionCase = ProsecutionCase.prosecutionCase()
                .withId(prosecutionCaseId)
                .withDefendants(singletonList(defendant))
                .build();
        hearing.setProsecutionCases(singletonList(prosecutionCase));

        hearingAggregate.apply(new HearingInitiated(hearing));

        UUID newDefendantId = randomUUID();
        Defendant newDefendant = Defendant.defendant().withId(newDefendantId).withOffences(singletonList(offence)).build();
        ProsecutionCase updatedProsecutionCase = ProsecutionCase.prosecutionCase()
                .withId(prosecutionCaseId)
                .withDefendants(singletonList(newDefendant))
                .build();

        final Stream<Object> stream = hearingAggregate.addOrUpdateCaseDefendantsForHearing(hearing.getId(), updatedProsecutionCase);
        final List<Object> objectList = stream.collect(Collectors.toList());
        assertThat(objectList, hasSize(1));

        CaseDefendantsUpdatedForHearing caseDefendantsUpdatedForHearing = (CaseDefendantsUpdatedForHearing) objectList.get(0);
        assertThat(caseDefendantsUpdatedForHearing.getHearingId(), is(hearing.getId()));
    }


    private void assertHearingEventLogged(final HearingEventLogged hearingEventLogged, final LogEventCommand logEventCommand, final InitiateHearingCommand initiateHearingCommand) {
        assertThat(hearingEventLogged.getHearingEventId(), is(logEventCommand.getHearingEventId()));
        assertThat(hearingEventLogged.getLastHearingEventId(), is(nullValue()));
        assertThat(hearingEventLogged.getHearingId(), is(logEventCommand.getHearingId()));
        assertThat(hearingEventLogged.getEventTime(), is(logEventCommand.getEventTime()));
        assertThat(hearingEventLogged.getLastModifiedTime(), is(logEventCommand.getLastModifiedTime()));
        assertThat(hearingEventLogged.getRecordedLabel(), is(logEventCommand.getRecordedLabel()));
        assertThat(hearingEventLogged.getHearingEventDefinitionId(), is(logEventCommand.getHearingEventDefinitionId()));
        assertThat(hearingEventLogged.isAlterable(), is(false));
        assertThat(hearingEventLogged.getCourtCentre().getId(), is(initiateHearingCommand.getHearing().getCourtCentre().getId()));
        assertThat(hearingEventLogged.getCourtCentre().getName(), is(initiateHearingCommand.getHearing().getCourtCentre().getName()));
        assertThat(hearingEventLogged.getCourtCentre().getRoomId(), is(initiateHearingCommand.getHearing().getCourtCentre().getRoomId()));
        assertThat(hearingEventLogged.getCourtCentre().getRoomName(), is(initiateHearingCommand.getHearing().getCourtCentre().getRoomName()));
        assertThat(hearingEventLogged.getCaseURN(), is(initiateHearingCommand.getHearing().getProsecutionCases().get(0).getProsecutionCaseIdentifier().getCaseURN()));
        assertThat(hearingEventLogged.getHearingType().getId(), is(initiateHearingCommand.getHearing().getType().getId()));
        assertThat(hearingEventLogged.getHearingType().getDescription(), is(initiateHearingCommand.getHearing().getType().getDescription()));
    }


    @Test
    void shouldAddDefenceCounselBeforeHearingEnded() {
        final LogEventCommand logEventCommand = LogEventCommand.builder()
                .withHearingEventId(randomUUID())
                .withHearingId(randomUUID())
                .withEventTime(PAST_ZONED_DATE_TIME.next())
                .withLastModifiedTime(PAST_ZONED_DATE_TIME.next())
                .withRecordedLabel("Hearing Started")
                .withHearingEventDefinitionId(randomUUID())
                .withAlterable(false)
                .build();
        final uk.gov.moj.cpp.hearing.eventlog.HearingEvent hearingEvent = uk.gov.moj.cpp.hearing.eventlog.HearingEvent.builder()
                .withHearingEventId(logEventCommand.getHearingEventId())
                .withEventTime(logEventCommand.getEventTime())
                .withLastModifiedTime(logEventCommand.getLastModifiedTime())
                .withRecordedLabel(logEventCommand.getRecordedLabel()).build();
        final List<UUID> defendantIds = getDefendantIdsOnHearing(HEARING_AGGREGATE.getHearing());
        final DefenceCounsel defenceCounsel = new DefenceCounsel(new ArrayList<>(), defendantIds,
                "Margaret", randomUUID(), "Brown", "H", "Y", "Ms", randomUUID());

        final List<Object> events = HEARING_AGGREGATE.addDefenceCounsel(defenceCounsel, logEventCommand.getHearingId()).collect(Collectors.toList());
        final DefenceCounselAdded defenceCounselAdded = (DefenceCounselAdded) events.get(0);

        assertThat(events, notNullValue());
        assertThat(defenceCounselAdded.getHearingId(), is(logEventCommand.getHearingId()));
    }

    @Test
    void shouldNotAllowedToAddDefenceCounsel_afterHearingEnded_forSPICases() {
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();

        final LogEventCommand logEventCommand = LogEventCommand.builder()
                .withHearingEventId(randomUUID())
                .withHearingId(randomUUID())
                .withEventTime(PAST_ZONED_DATE_TIME.next())
                .withLastModifiedTime(PAST_ZONED_DATE_TIME.next())
                .withRecordedLabel("Hearing ended")
                .withHearingEventDefinitionId(randomUUID())
                .withAlterable(false)
                .build();
        final uk.gov.moj.cpp.hearing.eventlog.HearingEvent hearingEvent = uk.gov.moj.cpp.hearing.eventlog.HearingEvent.builder()
                .withHearingEventId(logEventCommand.getHearingEventId())
                .withEventTime(logEventCommand.getEventTime())
                .withLastModifiedTime(logEventCommand.getLastModifiedTime())
                .withRecordedLabel(logEventCommand.getRecordedLabel()).build();

        final List<UUID> defendantIds = getDefendantIdsOnHearing(initiateHearingCommand.getHearing());

        final DefenceCounsel defenceCounsel = new DefenceCounsel(new ArrayList<>(), defendantIds,
                "Leigh", randomUUID(), "Ann", "H", "Y", "Ms", randomUUID());

        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        hearingAggregate.logHearingEvent(logEventCommand.getHearingId(), logEventCommand.getHearingEventDefinitionId(), logEventCommand.getAlterable(), logEventCommand.getDefenceCounselId(), hearingEvent, Arrays.asList(randomUUID()), randomUUID()).collect(Collectors.toList()).get(0);

        final List<Object> events = hearingAggregate.addDefenceCounsel(defenceCounsel, logEventCommand.getHearingId()).collect(Collectors.toList());
        final DefenceCounselChangeIgnored defenceCounselChangeIgnored = (DefenceCounselChangeIgnored) events.get(0);

        assertThat(events, notNullValue());
        assertThat(defenceCounselChangeIgnored.getHearingId(), is(logEventCommand.getHearingId()));
        assertThat(defenceCounselChangeIgnored.getCaseURN(), is(initiateHearingCommand.getHearing().getProsecutionCases().get(0).getProsecutionCaseIdentifier().getCaseURN()));
    }

    @Test
    void shouldNotAllowedToAddDefenceCounsel_afterHearingEnded_forSJPCases() {
        final InitiateHearingCommand initiateHearingCommand = initiateHearingTemplateForMagistrates();

        final LogEventCommand logEventCommand = LogEventCommand.builder()
                .withHearingEventId(randomUUID())
                .withHearingId(randomUUID())
                .withEventTime(PAST_ZONED_DATE_TIME.next())
                .withLastModifiedTime(PAST_ZONED_DATE_TIME.next())
                .withRecordedLabel("Hearing ended")
                .withHearingEventDefinitionId(randomUUID())
                .withAlterable(false)
                .build();
        final uk.gov.moj.cpp.hearing.eventlog.HearingEvent hearingEvent = uk.gov.moj.cpp.hearing.eventlog.HearingEvent.builder()
                .withHearingEventId(logEventCommand.getHearingEventId())
                .withEventTime(logEventCommand.getEventTime())
                .withLastModifiedTime(logEventCommand.getLastModifiedTime())
                .withRecordedLabel(logEventCommand.getRecordedLabel()).build();

        final List<UUID> defendantIds = getDefendantIdsOnHearing(initiateHearingCommand.getHearing());

        final DefenceCounsel defenceCounsel = new DefenceCounsel(new ArrayList<>(), defendantIds,
                "Leigh", randomUUID(), "Ann", "H", "Y", "Ms", randomUUID());

        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        hearingAggregate.logHearingEvent(logEventCommand.getHearingId(), logEventCommand.getHearingEventDefinitionId(), logEventCommand.getAlterable(), logEventCommand.getDefenceCounselId(), hearingEvent, Arrays.asList(randomUUID()), randomUUID()).collect(Collectors.toList()).get(0);

        final List<Object> events = hearingAggregate.addDefenceCounsel(defenceCounsel, logEventCommand.getHearingId()).collect(Collectors.toList());
        final DefenceCounselChangeIgnored defenceCounselChangeIgnored = (DefenceCounselChangeIgnored) events.get(0);

        assertThat(events, notNullValue());
        assertThat(defenceCounselChangeIgnored.getHearingId(), is(logEventCommand.getHearingId()));
        assertThat(defenceCounselChangeIgnored.getCaseURN(), is(initiateHearingCommand.getHearing().getProsecutionCases().get(0).getProsecutionCaseIdentifier().getProsecutionAuthorityReference()));
    }

    @Test
    void shouldAddProsecutionCounselBeforeHearingEnded() {
        final LogEventCommand logEventCommand = LogEventCommand.builder()
                .withHearingEventId(randomUUID())
                .withHearingId(randomUUID())
                .withEventTime(PAST_ZONED_DATE_TIME.next())
                .withLastModifiedTime(PAST_ZONED_DATE_TIME.next())
                .withRecordedLabel("Hearing Started")
                .withHearingEventDefinitionId(randomUUID())
                .withAlterable(false)
                .build();
        final uk.gov.moj.cpp.hearing.eventlog.HearingEvent hearingEvent = uk.gov.moj.cpp.hearing.eventlog.HearingEvent.builder()
                .withHearingEventId(logEventCommand.getHearingEventId())
                .withEventTime(logEventCommand.getEventTime())
                .withLastModifiedTime(logEventCommand.getLastModifiedTime())
                .withRecordedLabel(logEventCommand.getRecordedLabel()).build();

        final ProsecutionCounsel prosecutionCounsel = new ProsecutionCounsel(
                singletonList(LocalDate.now()),
                STRING.next(),
                randomUUID(),
                STRING.next(),
                STRING.next(),
                singletonList(randomUUID()),
                STRING.next(),
                STRING.next(),
                randomUUID()

        );

        final List<Object> events = HEARING_AGGREGATE.addProsecutionCounsel(prosecutionCounsel, logEventCommand.getHearingId()).collect(Collectors.toList());
        final ProsecutionCounselAdded prosecutionCounselAdded = (ProsecutionCounselAdded) events.get(0);

        assertThat(events, notNullValue());
        assertThat(prosecutionCounselAdded.getHearingId(), is(logEventCommand.getHearingId()));
    }

    @Test
    void shouldNotAllowedToAddProsecutionCounsel_afterHearingEnded_forSPICases() {
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();

        final LogEventCommand logEventCommand = LogEventCommand.builder()
                .withHearingEventId(randomUUID())
                .withHearingId(randomUUID())
                .withEventTime(PAST_ZONED_DATE_TIME.next())
                .withLastModifiedTime(PAST_ZONED_DATE_TIME.next())
                .withRecordedLabel("Hearing ended")
                .withHearingEventDefinitionId(randomUUID())
                .withAlterable(false)
                .build();
        final uk.gov.moj.cpp.hearing.eventlog.HearingEvent hearingEvent = uk.gov.moj.cpp.hearing.eventlog.HearingEvent.builder()
                .withHearingEventId(logEventCommand.getHearingEventId())
                .withEventTime(logEventCommand.getEventTime())
                .withLastModifiedTime(logEventCommand.getLastModifiedTime())
                .withRecordedLabel(logEventCommand.getRecordedLabel()).build();

        final ProsecutionCounsel prosecutionCounsel = new ProsecutionCounsel(
                singletonList(LocalDate.now()),
                STRING.next(),
                randomUUID(),
                STRING.next(),
                STRING.next(),
                singletonList(randomUUID()),
                STRING.next(),
                STRING.next(),
                randomUUID()

        );

        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        hearingAggregate.logHearingEvent(logEventCommand.getHearingId(), logEventCommand.getHearingEventDefinitionId(), logEventCommand.getAlterable(), logEventCommand.getDefenceCounselId(), hearingEvent, Arrays.asList(randomUUID()), randomUUID()).collect(Collectors.toList()).get(0);

        final List<Object> events = hearingAggregate.addProsecutionCounsel(prosecutionCounsel, logEventCommand.getHearingId()).collect(Collectors.toList());
        final ProsecutionCounselChangeIgnored prosecutionCounselChangeIgnored = (ProsecutionCounselChangeIgnored) events.get(0);

        assertThat(events, notNullValue());
        assertThat(prosecutionCounselChangeIgnored.getHearingId(), is(logEventCommand.getHearingId()));
        assertThat(prosecutionCounselChangeIgnored.getCaseURN(), is(initiateHearingCommand.getHearing().getProsecutionCases().get(0).getProsecutionCaseIdentifier().getCaseURN()));
    }

    @Test
    void shouldNotAllowedToAddProsecutionCounsel_afterHearingEnded_forSJPCases() {
        final InitiateHearingCommand initiateHearingCommand = initiateHearingTemplateForMagistrates();

        final LogEventCommand logEventCommand = LogEventCommand.builder()
                .withHearingEventId(randomUUID())
                .withHearingId(randomUUID())
                .withEventTime(PAST_ZONED_DATE_TIME.next())
                .withLastModifiedTime(PAST_ZONED_DATE_TIME.next())
                .withRecordedLabel("Hearing ended")
                .withHearingEventDefinitionId(randomUUID())
                .withAlterable(false)
                .build();
        final uk.gov.moj.cpp.hearing.eventlog.HearingEvent hearingEvent = uk.gov.moj.cpp.hearing.eventlog.HearingEvent.builder()
                .withHearingEventId(logEventCommand.getHearingEventId())
                .withEventTime(logEventCommand.getEventTime())
                .withLastModifiedTime(logEventCommand.getLastModifiedTime())
                .withRecordedLabel(logEventCommand.getRecordedLabel()).build();

        final ProsecutionCounsel prosecutionCounsel = new ProsecutionCounsel(
                singletonList(LocalDate.now()),
                STRING.next(),
                randomUUID(),
                STRING.next(),
                STRING.next(),
                singletonList(randomUUID()),
                STRING.next(),
                STRING.next(),
                randomUUID()

        );

        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        hearingAggregate.logHearingEvent(logEventCommand.getHearingId(), logEventCommand.getHearingEventDefinitionId(), logEventCommand.getAlterable(), logEventCommand.getDefenceCounselId(), hearingEvent, Arrays.asList(randomUUID()), randomUUID()).collect(Collectors.toList()).get(0);

        final List<Object> events = hearingAggregate.addProsecutionCounsel(prosecutionCounsel, logEventCommand.getHearingId()).collect(Collectors.toList());
        final ProsecutionCounselChangeIgnored prosecutionCounselChangeIgnored = (ProsecutionCounselChangeIgnored) events.get(0);

        assertThat(events, notNullValue());
        assertThat(prosecutionCounselChangeIgnored.getHearingId(), is(logEventCommand.getHearingId()));
        assertThat(prosecutionCounselChangeIgnored.getCaseURN(), is(initiateHearingCommand.getHearing().getProsecutionCases().get(0).getProsecutionCaseIdentifier().getProsecutionAuthorityReference()));
    }

    @Test
    void shouldBookProvisionalHearingSlots() {
        final UUID courtScheduleId1 = randomUUID();
        final UUID courtScheduleId2 = randomUUID();
        final List<ProvisionalHearingSlotInfo> provisionalHearingSlotInfos = asList(
                new ProvisionalHearingSlotInfo(courtScheduleId1),
                new ProvisionalHearingSlotInfo(courtScheduleId2));

        final UUID hearingId = randomUUID();

        final HearingAggregate hearingAggregate = new HearingAggregate();
        final Stream<Object> stream = hearingAggregate.bookProvisionalHearingSlots(hearingId, provisionalHearingSlotInfos, null, null, null, null);

        final List<Object> objectList = stream.collect(Collectors.toList());
        assertThat(objectList, hasSize(1));

        final BookProvisionalHearingSlots bookProvisionalHearingSlots = (BookProvisionalHearingSlots) objectList.get(0);
        assertThat(bookProvisionalHearingSlots.getHearingId(), is(hearingId));

        final List<ProvisionalHearingSlotInfo> slots = bookProvisionalHearingSlots.getSlots();
        assertThat(slots.size(), is(provisionalHearingSlotInfos.size()));
        assertThat(slots.get(0).getCourtScheduleId(), is(courtScheduleId1));
        assertThat(slots.get(1).getCourtScheduleId(), is(courtScheduleId2));
    }


    @Test
    void shouldRaiseMultipleDraftResultsSavedWhenAllTargetsAreValidDefendantOffence() {

        final HearingAggregate hearingAggregate = new HearingAggregate();
        final UUID hearingId = randomUUID();
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        hearingAggregate.apply(new HearingInitiated(hearing));

        final Target target = target().withTargetId(randomUUID())
                .withDefendantId(randomUUID())
                .withHearingId(hearingId)
                .withResultLines(new ArrayList<>())
                .withOffenceId(randomUUID())
                .build();
        final Target target2 = target().withTargetId(randomUUID())
                .withDefendantId(randomUUID())
                .withHearingId(hearingId)
                .withResultLines(new ArrayList<>())
                .withOffenceId(randomUUID())
                .build();
        final List<Target> targetList = new ArrayList<>();
        targetList.add(target);
        targetList.add(target2);
        final Stream<Object> eventStream = hearingAggregate.saveAllDraftResults(targetList, randomUUID());
        final Optional<MultipleDraftResultsSaved> multipleDraftResultsSaved = eventStream.filter(x -> x instanceof MultipleDraftResultsSaved).map(x -> (MultipleDraftResultsSaved) x).findFirst();
        assertThat("multipleDraftResultsSaved is present", multipleDraftResultsSaved.isPresent());

    }

    @Test
    void shouldRaiseMultipleDraftResultsSavedWhenAllTargetsAreValidApplication() {

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final UUID hearingId = initiateHearingCommand.getHearing().getId();
        final UUID targetId = randomUUID();
        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        final Target target = target().withTargetId(randomUUID())
                .withApplicationId(randomUUID())
                .withHearingId(hearingId)
                .withResultLines(new ArrayList<>())
                .build();
        final Target target2 = target().withTargetId(randomUUID())
                .withApplicationId(randomUUID())
                .withHearingId(hearingId)
                .withResultLines(new ArrayList<>())
                .build();
        final List<Target> targetList = new ArrayList<>();
        targetList.add(target);
        targetList.add(target2);
        final Stream<Object> eventStream = hearingAggregate.saveAllDraftResults(targetList, randomUUID());
        final Optional<MultipleDraftResultsSaved> multipleDraftResultsSaved = eventStream.filter(x -> x instanceof MultipleDraftResultsSaved).map(x -> (MultipleDraftResultsSaved) x).findFirst();
        assertThat("MultipleDraftResultsSaved present", multipleDraftResultsSaved.isPresent());

    }

    @Test
    void shouldRaiseMultipleDraftResultsSavedWhenAllTargetsAreValidApplicationOffence() {
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final UUID hearingId = initiateHearingCommand.getHearing().getId();
        final UUID targetId = randomUUID();
        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        final Target target = target().withTargetId(randomUUID())
                .withApplicationId(randomUUID())
                .withHearingId(hearingId)
                .withOffenceId(randomUUID())
                .withResultLines(new ArrayList<>())
                .build();
        final Target target2 = target().withTargetId(randomUUID())
                .withApplicationId(randomUUID())
                .withHearingId(hearingId)
                .withOffenceId(randomUUID())
                .withResultLines(new ArrayList<>())
                .build();
        final List<Target> targetList = new ArrayList<>();
        targetList.add(target);
        targetList.add(target2);
        final Stream<Object> eventStream = hearingAggregate.saveAllDraftResults(targetList, randomUUID());
        final Optional<MultipleDraftResultsSaved> multipleDraftResultsSaved = eventStream.filter(x -> x instanceof MultipleDraftResultsSaved).map(x -> (MultipleDraftResultsSaved) x).findFirst();
        assertThat("MultipleDraftResultsSaved present", multipleDraftResultsSaved.isPresent());

    }

    @Test
    void shouldNotRaiseMultipleDraftResultsSavedWhenAnyTargetIsNotValid() {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        hearingAggregate.apply(new HearingInitiated(hearing));

        final UUID defendantId = randomUUID();
        final UUID offenceId = randomUUID();
        final UUID hearingId = randomUUID();
        final Target target = target().withTargetId(randomUUID())
                .withDefendantId(defendantId)
                .withHearingId(hearingId)
                .withResultLines(new ArrayList<>())
                .withOffenceId(offenceId)
                .build();
        final Target invalidTarget = target().withTargetId(randomUUID())
                .withHearingId(hearingId)
                .withResultLines(new ArrayList<>())
                .withOffenceId(randomUUID())
                .build();
        final List<Target> targetList = new ArrayList<>();
        targetList.add(target);
        targetList.add(invalidTarget);
        final Stream<Object> eventStream = hearingAggregate.saveAllDraftResults(targetList, randomUUID());
        final Optional<MultipleDraftResultsSaved> multipleDraftResultsSaved = eventStream.filter(x -> x instanceof MultipleDraftResultsSaved).map(x -> (MultipleDraftResultsSaved) x).findFirst();
        assertThat("MultipleDraftResultsSaved not present", not(multipleDraftResultsSaved.isPresent()));

    }

    @Test
    void shouldNotRaiseMultipleDraftResultsSavedWhenNotMatchedWithAnExistingTargetDefendantOffence() {
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final UUID hearingId = initiateHearingCommand.getHearing().getId();
        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        final UUID targetId = randomUUID();
        final Target target = target()
                .withTargetId(targetId)
                .withDefendantId(randomUUID())
                .withHearingId(hearingId)
                .withResultLines(new ArrayList<>())
                .withOffenceId(randomUUID())
                .build();
        final Target dupTarget = target()
                .withTargetId(targetId)
                .withDefendantId(randomUUID())
                .withHearingId(hearingId)
                .withResultLines(new ArrayList<>())
                .withOffenceId(randomUUID())
                .build();
        final List<Target> targetList = new ArrayList<>();
        targetList.add(target);
        targetList.add(dupTarget);

        final Stream<Object> eventStream = hearingAggregate.saveAllDraftResults(targetList, randomUUID());

        final Optional<MultipleDraftResultsSaved> multipleDraftResultsSaved = eventStream.filter(x -> x instanceof MultipleDraftResultsSaved).map(x -> (MultipleDraftResultsSaved) x).findFirst();
        assertThat("MultipleDraftResultsSaved not present", !multipleDraftResultsSaved.isPresent());
    }

    @Test
    void shouldNotRaiseMultipleDraftResultsSavedWhenNotMatchedWithAnExistingTargetApplication() {
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final UUID hearingId = initiateHearingCommand.getHearing().getId();
        final UUID targetId = randomUUID();
        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        final Target target = target()
                .withTargetId(targetId)
                .withHearingId(hearingId)
                .withApplicationId(randomUUID())
                .withResultLines(new ArrayList<>())
                .build();
        final Target dupTarget = target().withTargetId(targetId)
                .withApplicationId(randomUUID())
                .withHearingId(hearingId)
                .withResultLines(new ArrayList<>())
                .build();
        final List<Target> targetList = new ArrayList<>();
        targetList.add(target);
        targetList.add(dupTarget);
        final Stream<Object> eventStream = hearingAggregate.saveAllDraftResults(targetList, randomUUID());
        final Optional<MultipleDraftResultsSaved> multipleDraftResultsSaved = eventStream.filter(x -> x instanceof MultipleDraftResultsSaved).map(x -> (MultipleDraftResultsSaved) x).findFirst();
        assertThat("MultipleDraftResultsSaved not present", not(multipleDraftResultsSaved.isPresent()));

    }

    @Test
    void shouldNotRaiseMultipleDraftResultsSavedWhenNotMatchedWithAnExistingTargetApplicationOffence() {
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final UUID hearingId = initiateHearingCommand.getHearing().getId();
        final UUID targetId = randomUUID();
        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        final Target target = target()
                .withTargetId(targetId)
                .withHearingId(hearingId)
                .withApplicationId(randomUUID())
                .withOffenceId(randomUUID())
                .withResultLines(new ArrayList<>())
                .build();
        final Target dupTarget = target()
                .withTargetId(targetId)
                .withHearingId(hearingId)
                .withApplicationId(randomUUID())
                .withOffenceId(randomUUID())
                .withResultLines(new ArrayList<>())
                .build();
        final List<Target> targetList = new ArrayList<>();
        targetList.add(target);
        targetList.add(dupTarget);
        final Stream<Object> eventStream = hearingAggregate.saveAllDraftResults(targetList, randomUUID());
        final Optional<MultipleDraftResultsSaved> multipleDraftResultsSaved = eventStream.filter(x -> x instanceof MultipleDraftResultsSaved).map(x -> (MultipleDraftResultsSaved) x).findFirst();
        assertThat("MultipleDraftResultsSaved not present", not(multipleDraftResultsSaved.isPresent()));

    }

    @Test
    void shouldNotRaiseMultipleDraftResultsSavedWhenNewTargetIsNotValid() {
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final UUID hearingId = initiateHearingCommand.getHearing().getId();
        final UUID targetId = randomUUID();
        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        final Target target = target()
                .withTargetId(randomUUID())
                .withDefendantId(randomUUID())
                .withHearingId(randomUUID())
                .withResultLines(new ArrayList<>())
                .withOffenceId(randomUUID())
                .withApplicationId(randomUUID())
                .build();
        final List<Target> targetList = new ArrayList<>();
        targetList.add(target);
        final Stream<Object> eventStream = hearingAggregate.saveAllDraftResults(targetList, randomUUID());
        final Optional<MultipleDraftResultsSaved> multipleDraftResultsSaved = eventStream.filter(x -> x instanceof MultipleDraftResultsSaved).map(x -> (MultipleDraftResultsSaved) x).findFirst();
        assertThat("MultipleDraftResultsSaved not present", not(multipleDraftResultsSaved.isPresent()));

    }

    @Test
    void shouldNotRaiseMultipleDraftResultsSavedWhenAllTargetsAreNotValid() {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        hearingAggregate.apply(new HearingInitiated(hearing));
        final UUID defendantId = randomUUID();
        final UUID offenceId = randomUUID();
        final UUID hearingId = randomUUID();
        final Target validTarget = target().withTargetId(randomUUID())
                .withDefendantId(defendantId)
                .withHearingId(hearingId)
                .withResultLines(new ArrayList<>())
                .withOffenceId(offenceId)
                .build();
        final Target inValidTarget = target().withTargetId(randomUUID())
                .withDefendantId(randomUUID())
                .withHearingId(hearingId)
                .withResultLines(new ArrayList<>())
                .withOffenceId(offenceId)
                .withApplicationId(randomUUID())
                .build();
        final List<Target> targetList = new ArrayList<>();
        targetList.add(validTarget);
        targetList.add(inValidTarget);
        final Stream<Object> eventStream = hearingAggregate.saveAllDraftResults(targetList, randomUUID());
        final Optional<MultipleDraftResultsSaved> multipleDraftResultsSaved = eventStream.filter(x -> x instanceof MultipleDraftResultsSaved).map(x -> (MultipleDraftResultsSaved) x).findFirst();
        assertThat("MultipleDraftResultsSaved not present", not(multipleDraftResultsSaved.isPresent()));

    }

    @Test
    void shouldRaiseSaveDraftResultFailedWhenAnyTargetIsInvalid() {
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final UUID hearingId = initiateHearingCommand.getHearing().getId();
        final UUID targetId = randomUUID();
        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        final UUID defendantId = randomUUID();
        final UUID offenceId = randomUUID();
        final UUID applicationId = randomUUID();

        final Target target = target().withTargetId(randomUUID())
                .withDefendantId(defendantId)
                .withHearingId(randomUUID())
                .withResultLines(new ArrayList<>())
                .withOffenceId(offenceId)
                .withApplicationId(applicationId)
                .build();
        final List<Target> targets = new ArrayList<>();
        targets.add(target);
        final Stream<Object> eventStream = hearingAggregate.saveAllDraftResults(targets, randomUUID());
        final Optional<SaveDraftResultFailed> saveDraftResultFailed = eventStream.filter(x -> x instanceof SaveDraftResultFailed).map(x -> (SaveDraftResultFailed) x).findFirst();
        assertThat("SaveDraftResultFailed present", saveDraftResultFailed.isPresent());
    }

    @Test
    void shouldRaiseSaveDraftResultFailedWhenDefenceOffenceIsAlreadyUsedInAnotherTarget() {
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final UUID hearingId = initiateHearingCommand.getHearing().getId();
        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));
        final UUID defendantId = randomUUID();
        final UUID offenceId = randomUUID();

        final Target target = target().withTargetId(randomUUID())
                .withDefendantId(defendantId)
                .withHearingId(hearingId)
                .withResultLines(new ArrayList<>())
                .withOffenceId(offenceId)
                .build();

        final Target target2 = target().withTargetId(randomUUID())
                .withDefendantId(defendantId)
                .withHearingId(hearingId)
                .withResultLines(new ArrayList<>())
                .withOffenceId(offenceId)
                .build();
        final List<Target> targets = new ArrayList<>();
        targets.add(target);
        targets.add(target2);

        final Stream<Object> eventStream = hearingAggregate.saveAllDraftResults(targets, randomUUID());
        final Optional<SaveDraftResultFailed> saveDraftResultFailed = eventStream.filter(x -> x instanceof SaveDraftResultFailed).map(x -> (SaveDraftResultFailed) x).findFirst();
        assertThat("SaveDraftResultFailed is present", saveDraftResultFailed.isPresent());
    }

    @Test
    void shouldRaiseSaveDraftResultFailedWhenApplicationOffenceIsAlreadyUsedInAnotherTarget() {
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final UUID hearingId = initiateHearingCommand.getHearing().getId();
        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        final UUID applicationId = randomUUID();
        final UUID offenceId = randomUUID();

        final Target target = target().withTargetId(randomUUID())
                .withApplicationId(applicationId)
                .withHearingId(hearingId)
                .withResultLines(new ArrayList<>())
                .withOffenceId(offenceId)
                .build();

        final Target target2 = target().withTargetId(randomUUID())
                .withApplicationId(applicationId)
                .withHearingId(hearingId)
                .withResultLines(new ArrayList<>())
                .withOffenceId(offenceId)
                .build();
        final List<Target> targets = new ArrayList<>();
        targets.add(target);
        targets.add(target2);

        final Stream<Object> eventStream = hearingAggregate.saveAllDraftResults(targets, randomUUID());
        final Optional<SaveDraftResultFailed> saveDraftResultFailed = eventStream.filter(x -> x instanceof SaveDraftResultFailed).map(x -> (SaveDraftResultFailed) x).findFirst();
        assertThat("SaveDraftResultFailed is present", saveDraftResultFailed.isPresent());
    }

    @Test
    void shouldRaiseSaveDraftResultFailedWhenApplicationIsAlreadyUsedInAnotherTarget() {
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final UUID hearingId = initiateHearingCommand.getHearing().getId();
        final UUID targetId = randomUUID();
        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        final UUID applicationId = randomUUID();

        final Target target = target().withTargetId(randomUUID())
                .withApplicationId(applicationId)
                .withHearingId(hearingId)
                .withResultLines(new ArrayList<>())
                .build();

        final Target target2 = target().withTargetId(randomUUID())
                .withApplicationId(applicationId)
                .withHearingId(hearingId)
                .withResultLines(new ArrayList<>())
                .build();
        final List<Target> targets = new ArrayList<>();
        targets.add(target);
        targets.add(target2);

        final Stream<Object> eventStream = hearingAggregate.saveAllDraftResults(targets, randomUUID());
        final Optional<SaveDraftResultFailed> saveDraftResultFailed = eventStream.filter(x -> x instanceof SaveDraftResultFailed).map(x -> (SaveDraftResultFailed) x).findFirst();
        assertThat("SaveDraftResultFailed is present", saveDraftResultFailed.isPresent());
    }

    @Test
    void shouldNotDeleteDraftResultWhenHearingIsNotLocked() {

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final UUID hearingId = initiateHearingCommand.getHearing().getId();

        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));
        final UUID userId = randomUUID();
        final LocalDate hearingDay = LocalDate.now();
        hearingAggregate.amendHearing(hearingId, userId, INITIALISED);
        final Stream stream = hearingAggregate.deleteDraftResultV2(userId, hearingId, hearingDay);
        assertThat(stream.findFirst().get().getClass().getCanonicalName(), Matchers.is(HearingLockedByOtherUser.class.getCanonicalName()));

    }

    @Test
    void shouldDeleteDraftResultWhenHearingIsLocked() {
        final UUID userId = randomUUID();
        final UUID hearingId = randomUUID();
        final LocalDate hearingDay = LocalDate.now();
        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.amendHearing(hearingId, userId, SHARED_AMEND_LOCKED_ADMIN_ERROR);

        final Stream stream = hearingAggregate.deleteDraftResultV2(userId, hearingId, hearingDay);
        assertThat(stream.findFirst().get().getClass().getCanonicalName(), Matchers.is(DraftResultDeletedV2.class.getCanonicalName()));
    }

    @Test
    public void shouldNotRaiseHearingAmendedEventWhenHearingIsBeingAmendedByDifferentUser() {
        final UUID userId = randomUUID();
        final UUID hearingId = randomUUID();
        final HearingAggregate hearingAggregate = new HearingAggregate();

        //amended by user 1
        final Stream<Object> eventStream = hearingAggregate.amendHearing(hearingId, userId, SHARED_AMEND_LOCKED_ADMIN_ERROR);
        assertThat(eventStream.findFirst().get().getClass().getName(), Matchers.is(HearingAmended.class.getName()));

        //amended by user 2
        final List<Object> events = hearingAggregate.amendHearing(hearingId, randomUUID(), SHARED_AMEND_LOCKED_USER_ERROR).toList();
        assertThat(events.size(), is(1));
        final ManageResultsFailed manageResultsFailed = (ManageResultsFailed) events.get(0);
        assertEquals(hearingId, manageResultsFailed.getHearingId());
        assertEquals(SHARED_AMEND_LOCKED_ADMIN_ERROR, manageResultsFailed.getHearingState());
        assertEquals(ResultsError.ErrorType.STATE, manageResultsFailed.getResultsError().getType());
        assertEquals("206", manageResultsFailed.getResultsError().getCode());
    }

    @Test
    public void shouldNotPermitAmendHearingWhenHearingIsInValidatedState() {
        final UUID userId = randomUUID();
        final UUID hearingId = randomUUID();
        final HearingAggregate hearingAggregate = new HearingAggregate();

        hearingAggregate.apply(ResultAmendmentsValidated.resultAmendmentsRequested()
                .withHearingId(hearingId)
                .withUserId(userId)
                .withValidateResultAmendmentsTime(now())
                .build());

        hearingAggregate.amendHearing(hearingId, userId, SHARED_AMEND_LOCKED_ADMIN_ERROR);

        final List<Object> events = hearingAggregate.amendHearing(hearingId, randomUUID(), SHARED_AMEND_LOCKED_USER_ERROR).toList();
        assertThat(events.size(), is(1));
        final ManageResultsFailed manageResultsFailed = (ManageResultsFailed) events.get(0);
        assertEquals(hearingId, manageResultsFailed.getHearingId());
        assertEquals(VALIDATED, manageResultsFailed.getHearingState());
        assertEquals(ResultsError.ErrorType.STATE, manageResultsFailed.getResultsError().getType());
        assertEquals("206", manageResultsFailed.getResultsError().getCode());
    }

    @Test
    public void shouldNotPermitAmendHearingWhenHearingIsInRequestForApproval() {
        final UUID userId = randomUUID();
        final UUID hearingId = randomUUID();
        final HearingAggregate hearingAggregate = new HearingAggregate();

        hearingAggregate.apply(new ApprovalRequestedV2(hearingId, userId));

        hearingAggregate.amendHearing(hearingId, userId, SHARED_AMEND_LOCKED_ADMIN_ERROR);

        final List<Object> events = hearingAggregate.amendHearing(hearingId, randomUUID(), SHARED_AMEND_LOCKED_USER_ERROR).toList();
        assertThat(events.size(), is(1));
        final ManageResultsFailed manageResultsFailed = (ManageResultsFailed) events.get(0);
        assertEquals(hearingId, manageResultsFailed.getHearingId());
        assertEquals(APPROVAL_REQUESTED, manageResultsFailed.getHearingState());
        assertEquals(ResultsError.ErrorType.STATE, manageResultsFailed.getResultsError().getType());
        assertEquals("206", manageResultsFailed.getResultsError().getCode());
    }

    @Test
    void shouldCorrectHearingDaysWithoutCourtCentreIfNotAlreadySet() {

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        initiateHearingCommand
                .getHearing()
                .getHearingDays()
                .forEach(hearingDay -> {
                    hearingDay.setCourtRoomId(null);
                    hearingDay.setCourtCentreId(null);
                });

        HearingAggregate hearingAggregate = new HearingAggregate();

        final HearingInitiated result = (HearingInitiated) hearingAggregate.initiate(initiateHearingCommand.getHearing()).collect(Collectors.toList()).get(0);
        assertThat(result.getHearing(), is(initiateHearingCommand.getHearing()));

        final HearingDaysWithoutCourtCentreCorrected event = new HearingDaysWithoutCourtCentreCorrected();
        event.setId(randomUUID());
        final UUID courtCentreId = randomUUID();
        final UUID courtRoomId = randomUUID();

        HearingDay hearingDay = new HearingDay(courtCentreId, courtRoomId, false, false, 0, 0, ZonedDateTime.now());
        event.setHearingDays(asList(hearingDay));
        hearingAggregate.apply(event);

        final List<HearingDay> actualHearingDays = result.getHearing().getHearingDays();
        assertThat(actualHearingDays.stream().map(HearingDay::getCourtCentreId).collect(toSet()), is(of(courtCentreId)));
        assertThat(actualHearingDays.stream().map(HearingDay::getCourtRoomId).collect(toSet()), is(of(courtRoomId)));
    }

    @Test
    void shouldRaiseEventOnRequestApprovalRejectedCommand() {
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final HearingAggregate hearingAggregate = new HearingAggregate();

        final Hearing hearing = initiateHearingCommand.getHearing();
        hearing.setHasSharedResults(Boolean.TRUE);
        hearingAggregate.apply(new HearingInitiated(hearing));

        final UUID userId = randomUUID();
        final LocalDate hearingDay = hearing.getHearingDays().get(0).getSittingDay().toLocalDate();
        final Integer version = 2;
        Target target = Target.target()
                .withHearingId(hearing.getId())

                .build();

        final ManageResultsFailed manageResultsFailed = (ManageResultsFailed)
                hearingAggregate.approvalRequest(hearing.getId(), userId, hearingDay, version)
                        .findFirst()
                        .orElse(null);
        assertThat(manageResultsFailed, notNullValue());
        assertThat(manageResultsFailed.getHearingId(), is(hearing.getId()));
        assertThat(manageResultsFailed.getUserId(), is(userId));
    }

    @Test
    void shouldRaiseEventOnRequestApprovalCommand() {
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final HearingAggregate hearingAggregate = new HearingAggregate();

        final Hearing hearing = initiateHearingCommand.getHearing();
        final LocalDate hearingDay = hearing.getHearingDays().get(0).getSittingDay().toLocalDate();
        final Integer version = 2;

        hearing.setHasSharedResults(Boolean.TRUE);
        hearingAggregate.apply(new HearingInitiated(hearing));

        final UUID userId = randomUUID();
        ReflectionUtil.setField(hearingAggregate, "amendingSharedHearingUserId", userId);
        ReflectionUtil.setField(hearingAggregate, "hearingState", SHARED_AMEND_LOCKED_ADMIN_ERROR);
        final List<Object> events = hearingAggregate.approvalRequest(hearing.getId(), userId, hearingDay, version).collect(toList());
        final ApprovalRequestedV2 approvalRequestedV2 = (ApprovalRequestedV2)
                events.get(0);
        assertThat(approvalRequestedV2, notNullValue());
        assertThat(approvalRequestedV2.getHearingId(), is(hearing.getId()));
        assertThat(approvalRequestedV2.getUserId(), is(userId));
        final ApprovalRequested approvalRequested = (ApprovalRequested)
                events.get(1);
        assertThat(approvalRequested, notNullValue());
        assertThat(approvalRequested.getHearingId(), is(hearing.getId()));
        assertThat(approvalRequested.getUserId(), is(userId));

    }

    @Test
    void shouldRaiseSaveDraftResultErrorWhenAllTargetsAreNotValid() {
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final LocalDate hearingDay = initiateHearingCommand.getHearing().getHearingDays().stream()
                .findFirst()
                .orElseThrow(() -> new RuntimeException("Hearing Day is not present"))
                .getSittingDay()
                .toLocalDate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        final HearingAggregate hearingAggregate = new HearingAggregate();

        Map<UUID, Target2> existingTargets = new HashMap<>();

        final Target2 previousTarget = target2().withTargetId(randomUUID())
                .withDefendantId(randomUUID())
                .withHearingId(randomUUID())
                .withResultLines(new ArrayList<>())
                .withOffenceId(randomUUID())
                .build();

        existingTargets.put(randomUUID(), previousTarget);

        HearingAggregateMomento hearingAggregateMomento = mock(HearingAggregateMomento.class);
        when(hearingAggregateMomento.getMultiDayTargets().get(hearingDay)).thenReturn(existingTargets);
        when(hearingAggregateMomento.getHearing()).thenReturn(hearing);

        setField(hearingAggregate, "momento", hearingAggregateMomento);
        final UUID defendantId = randomUUID();
        final UUID offenceId = randomUUID();
        final Target target = target().withTargetId(randomUUID())
                .withDefendantId(defendantId)
                .withHearingId(randomUUID())
                .withResultLines(new ArrayList<>())
                .withOffenceId(offenceId)
                .build();
        final Target dupTarget = target().withTargetId(randomUUID())
                .withDefendantId(defendantId)
                .withHearingId(randomUUID())
                .withResultLines(new ArrayList<>())
                .withOffenceId(offenceId)
                .build();
        final List<Target> targetList = new ArrayList<>();
        targetList.add(target);
        targetList.add(dupTarget);
        final Stream<Object> eventStream = hearingAggregate.saveAllDraftResults(targetList, randomUUID());
        final Optional<SaveDraftResultFailed> saveDraftResultFailed = eventStream.filter(x -> x instanceof SaveDraftResultFailed).map(x -> (SaveDraftResultFailed) x).findFirst();
        assertThat("SaveDraftResultFailed not present", saveDraftResultFailed.orElse(null), nullValue());

    }

    @Test
    void shouldRaiseEventOnValidateResultAmendmentsCommand() {
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        hearing.setHasSharedResults(Boolean.TRUE);
        hearingAggregate.apply(new HearingInitiated(hearing));
        final UUID userId = randomUUID();
        final LocalDate hearingDay = LocalDate.now();
        final ManageResultsFailed validationFailed = (ManageResultsFailed)
                hearingAggregate.validateResultsAmendments(hearing.getId(), userId, "APPROVE", hearingDay)
                        .findFirst()
                        .orElse(null);
        assertThat(validationFailed, notNullValue());
        assertThat(validationFailed.getHearingId(), is(hearing.getId()));
    }

    @Test
    void shouldRaiseEventResultAmendmentsValidatedWithValidateActionApprove() {
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        hearing.setHasSharedResults(Boolean.TRUE);
        hearingAggregate.apply(new HearingInitiated(hearing));
        final UUID userId = randomUUID();
        final LocalDate hearingDay = LocalDate.now();
        ReflectionUtil.setField(hearingAggregate, "hearingState", APPROVAL_REQUESTED);
        ReflectionUtil.setField(hearingAggregate, "amendingSharedHearingUserId", randomUUID());
        final ResultAmendmentsValidated resultAmendmentsValidated = (ResultAmendmentsValidated)
                hearingAggregate.validateResultsAmendments(hearing.getId(), userId, "APPROVE", hearingDay)
                        .findFirst()
                        .orElse(null);
        assertThat(resultAmendmentsValidated, notNullValue());
        assertThat(resultAmendmentsValidated.getHearingId(), is(hearing.getId()));
    }

    @Test
    void shouldRaiseEventResultAmendmentsRejectedV2WithValidateActionNotApprove() {
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        hearing.setHasSharedResults(Boolean.TRUE);
        hearingAggregate.apply(new HearingInitiated(hearing));
        final UUID userId = randomUUID();
        final LocalDate hearingDay = LocalDate.now();
        ReflectionUtil.setField(hearingAggregate, "hearingState", APPROVAL_REQUESTED);
        ReflectionUtil.setField(hearingAggregate, "amendingSharedHearingUserId", randomUUID());
        final ResultAmendmentsRejectedV2 resultAmendmentsRejectedV2 = (ResultAmendmentsRejectedV2)
                hearingAggregate.validateResultsAmendments(hearing.getId(), userId, "NOT_APPROVE", hearingDay)
                        .findFirst()
                        .orElse(null);
        assertThat(resultAmendmentsRejectedV2, notNullValue());
        assertThat(resultAmendmentsRejectedV2.getHearingId(), is(hearing.getId()));
    }

    @Test
    public void shouldAllowSaveDraftResultsAfterAmendmentsValidateActionIsNotApproved() {

        final UUID caseId = randomUUID();
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        final LocalDate hearingDay = hearing.getHearingDays().get(0).getSittingDay().toLocalDate();
        final UUID defendantId = randomUUID();
        final UUID offence1Id = randomUUID();
        final Offence offence1 = Offence.offence().withId(offence1Id).build();
        ofNullable(hearing.getProsecutionCases().stream()).orElseGet(Stream::empty)
                .forEach(prosecutionCase -> prosecutionCase.getDefendants().forEach(defendant -> {
                    defendant.getOffences().add(offence1);
                }));

        final Integer version = 1;
        hearingAggregate.apply(new HearingInitiated(hearing));
        final Target2 target1 = target2().withTargetId(randomUUID())
                .withDefendantId(defendantId)
                .withOffenceId(offence1Id)
                .withCaseId(caseId)
                .withHearingId(hearing.getId())
                .withHearingDay(hearingDay)
                .withResultLines(asList(ResultLine2.resultLine2()
                        .withResultLineId(randomUUID())
                        .withDefendantId(defendantId)
                        .withCaseId(caseId)
                        .withLevel(Level.OFFENCE)
                        .withOffenceId(offence1Id)
                        .withNonStandaloneAncillaryResult(false)
                        .withCategory("I")
                        .build()))
                .build();
        hearingAggregate.apply(ResultsSharedV3.builder()
                .withNewAmendmentResults(asList(new NewAmendmentResult(randomUUID(), ZonedDateTime.now())))
                .withTargets(asList(target1))
                .withHearingDay(hearingDay)
                .withHearing(hearing)
                .build());

        final UUID userId = randomUUID();
        ReflectionUtil.setField(hearingAggregate, "hearingState", APPROVAL_REQUESTED);
        ReflectionUtil.setField(hearingAggregate, "amendingSharedHearingUserId", randomUUID());
        final ResultAmendmentsRejectedV2 resultAmendmentsRejectedV2 = (ResultAmendmentsRejectedV2)
                hearingAggregate.validateResultsAmendments(hearing.getId(), userId, "NOT_APPROVE", hearingDay)
                        .findFirst()
                        .orElse(null);
        assertThat(resultAmendmentsRejectedV2, notNullValue());
        assertThat(resultAmendmentsRejectedV2.getHearingId(), is(hearing.getId()));

        //save draft results ALLOWED when isResetResult flag true
        //after cancel / reject / unlock amendments results are set to pre amended state and hearing state = SHARED
        final Map<UUID, JsonObject> resultLineMap = Map.of(randomUUID(), createObjectBuilder().add("offenceId", offence1Id.toString()).build());
        final DraftResultSavedV2 draftResultSavedV2 = (DraftResultSavedV2) hearingAggregate.saveDraftResultV2(userId, null, hearing.getId(), hearingDay, 1, resultLineMap, true)
                .toList().get(0);
        assertEquals(hearing.getId(), draftResultSavedV2.getHearingId());
    }

    @Test
    void shouldRaiseEventHearingDeleted() {

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        hearingAggregate.apply(new HearingInitiated(hearing));

        final UUID hearingId = hearing.getId();

        final List<Object> eventStream = hearingAggregate.deleteHearing(hearingId).collect(toList());

        assertThat(eventStream.size(), is(1));
        final HearingDeleted hearingDeleted = (HearingDeleted) eventStream.get(0);
        assertThat(hearingDeleted.getHearingId(), is(hearingId));
        assertThat(hearingDeleted.getProsecutionCaseIds().size(), is(1));
        assertThat(hearingDeleted.getDefendantIds().size(), is(1));
        assertThat(hearingDeleted.getOffenceIds().size(), is(1));
        assertThat(hearingDeleted.getCourtApplicationIds().size(), is(1));
    }

    @Test
    void shouldNotRaiseEventHearingUnallocatedWhenAlreadyShared() {

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();

        final ZonedDateTime sittingDay = ZonedDateTime.now(ZoneOffset.UTC).minusDays(2);

        final CourtCentre courtCentre = CoreTestTemplates.courtCentre().build();


        final UUID defendantId1 = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID defendantId2 = randomUUID();
        final UUID offenceId2 = randomUUID();
        final UUID caseId = randomUUID();


        final Defendant defendant1 = Defendant.defendant()
                .withId(defendantId1)
                .withOffences(asList(uk.gov.justice.core.courts.Offence.offence()
                        .withId(offenceId1)
                        .withPlea(Plea.plea()
                                .withOffenceId(offenceId1)
                                .withPleaValue("GUILTY")
                                .build())
                        .withCustodyTimeLimit(CustodyTimeLimit.custodyTimeLimit()
                                .withTimeLimit(LocalDate.now())
                                .withDaysSpent(10)
                                .build())
                        .build()))
                .build();

        final Defendant defendant2 = Defendant.defendant()
                .withId(defendantId2)
                .withOffences(asList(uk.gov.justice.core.courts.Offence.offence()
                        .withId(offenceId2).build()))
                .build();
        final Hearing hearing = Hearing.hearing()
                .withHasSharedResults(true)
                .withId(initiateHearingCommand.getHearing().getId())
                .withProsecutionCases(asList(ProsecutionCase.prosecutionCase()
                        .withDefendants(asList(defendant1, defendant2)

                        ).build()))
                .withHearingDays(asList(CoreTestTemplates.hearingDay(sittingDay, courtCentre).build()))
                .build();

        hearing.setHasSharedResults(false);


        final HearingAggregate hearingAggregate = new HearingAggregate();

        hearingAggregate.apply(new HearingInitiated(hearing));


        final LocalDate hearingDay = LocalDate.of(2022, 02, 02);


        final Target2 target1 = target2().withTargetId(randomUUID())
                .withDefendantId(defendantId1)
                .withOffenceId(offenceId1)
                .withCaseId(caseId)
                .withHearingId(hearing.getId())
                .withResultLines(asList(ResultLine2.resultLine2()
                        .withResultLineId(randomUUID())
                        .withDefendantId(defendantId1)
                        .withCaseId(caseId)
                        .withLevel(Level.OFFENCE)
                        .withOffenceId(offenceId1)
                        .withNonStandaloneAncillaryResult(false)
                        .withCategory("I")
                        .build()))
                .withHearingDay(hearingDay)
                .build();
        final Target2 target2 = target2().withTargetId(randomUUID())
                .withDefendantId(defendantId2)
                .withOffenceId(offenceId2)
                .withCaseId(caseId)
                .withHearingId(hearing.getId())
                .withHearingDay(hearingDay)
                .withResultLines(asList(ResultLine2.resultLine2()
                        .withResultLineId(randomUUID())
                        .withDefendantId(defendantId2)
                        .withCaseId(caseId)
                        .withLevel(Level.OFFENCE)
                        .withOffenceId(offenceId2)
                        .withNonStandaloneAncillaryResult(false)
                        .withCategory("I")
                        .build()))
                .build();


        hearingAggregate.apply(ResultsSharedV3.builder()
                .withNewAmendmentResults(asList(new NewAmendmentResult(randomUUID(), ZonedDateTime.now())))
                .withTargets(asList(target1, target2))
                .withHearingDay(hearingDay)
                .withHearing(hearing)
                .build());

        final List<Object> eventStream = hearingAggregate.unAllocateHearing(hearing.getId(), new ArrayList<>()).collect(toList());

        assertThat(eventStream.size(), is(1));
        assertThat(eventStream.get(0), instanceOf(HearingChangeIgnored.class));
    }

    @Test
    void shouldNotRaiseEventHearingDeletedWhenAlreadyShared() {

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();

        final ZonedDateTime sittingDay = ZonedDateTime.now(ZoneOffset.UTC).minusDays(2);

        final CourtCentre courtCentre = CoreTestTemplates.courtCentre().build();


        final UUID defendantId1 = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID defendantId2 = randomUUID();
        final UUID offenceId2 = randomUUID();
        final UUID caseId = randomUUID();


        final Defendant defendant1 = Defendant.defendant()
                .withId(defendantId1)
                .withOffences(asList(uk.gov.justice.core.courts.Offence.offence()
                        .withId(offenceId1)
                        .withPlea(Plea.plea()
                                .withOffenceId(offenceId1)
                                .withPleaValue("GUILTY")
                                .build())
                        .withCustodyTimeLimit(CustodyTimeLimit.custodyTimeLimit()
                                .withTimeLimit(LocalDate.now())
                                .withDaysSpent(10)
                                .build())
                        .build()))
                .build();

        final Defendant defendant2 = Defendant.defendant()
                .withId(defendantId2)
                .withOffences(asList(uk.gov.justice.core.courts.Offence.offence()
                        .withId(offenceId2).build()))
                .build();
        final Hearing hearing = Hearing.hearing()
                .withHasSharedResults(true)
                .withId(initiateHearingCommand.getHearing().getId())
                .withProsecutionCases(asList(ProsecutionCase.prosecutionCase()
                        .withDefendants(asList(defendant1, defendant2)

                        ).build()))
                .withHearingDays(asList(CoreTestTemplates.hearingDay(sittingDay, courtCentre).build()))
                .build();

        hearing.setHasSharedResults(false);


        final HearingAggregate hearingAggregate = new HearingAggregate();

        hearingAggregate.apply(new HearingInitiated(hearing));


        final LocalDate hearingDay = LocalDate.of(2022, 02, 02);


        final Target2 target1 = target2().withTargetId(randomUUID())
                .withDefendantId(defendantId1)
                .withOffenceId(offenceId1)
                .withCaseId(caseId)
                .withHearingId(hearing.getId())
                .withResultLines(asList(ResultLine2.resultLine2()
                        .withResultLineId(randomUUID())
                        .withDefendantId(defendantId1)
                        .withCaseId(caseId)
                        .withLevel(Level.OFFENCE)
                        .withOffenceId(offenceId1)
                        .withNonStandaloneAncillaryResult(false)
                        .withCategory("I")
                        .build()))
                .withHearingDay(hearingDay)
                .build();
        final Target2 target2 = target2().withTargetId(randomUUID())
                .withDefendantId(defendantId2)
                .withOffenceId(offenceId2)
                .withCaseId(caseId)
                .withHearingId(hearing.getId())
                .withHearingDay(hearingDay)
                .withResultLines(asList(ResultLine2.resultLine2()
                        .withResultLineId(randomUUID())
                        .withDefendantId(defendantId2)
                        .withCaseId(caseId)
                        .withLevel(Level.OFFENCE)
                        .withOffenceId(offenceId2)
                        .withNonStandaloneAncillaryResult(false)
                        .withCategory("I")
                        .build()))
                .build();


        hearingAggregate.apply(ResultsSharedV3.builder()
                .withNewAmendmentResults(asList(new NewAmendmentResult(randomUUID(), ZonedDateTime.now())))
                .withTargets(asList(target1, target2))
                .withHearingDay(hearingDay)
                .withHearing(hearing)
                .build());

        final List<Object> eventStream = hearingAggregate.deleteHearing(hearing.getId()).collect(toList());

        assertThat(eventStream.size(), is(1));
        assertThat(eventStream.get(0), instanceOf(HearingChangeIgnored.class));
    }

    @Test
    void shouldRaiseHearingIgnoreEventforHearingDeletedIfNoHearingExist() {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final UUID hearingId = randomUUID();

        final List<Object> eventStream = hearingAggregate.deleteHearing(hearingId).collect(toList());
        assertThat(eventStream.size(), is(1));
        final HearingChangeIgnored hearingChangeIgnored = (HearingChangeIgnored) eventStream.get(0);
        assertThat(hearingChangeIgnored.getHearingId(), is(hearingId));
    }


    @Test
    void shouldRaiseHearingIgnoreEventForNextHearingDateChangedIfNoHearingExist() {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final UUID hearingId = randomUUID();

        final Stream<Object> stream = hearingAggregate.changeNextHearingStartDate(hearingId, randomUUID(), ZonedDateTime.now());

        final List<Object> objectList = stream.collect(Collectors.toList());
        assertThat(objectList, hasSize(1));
        final HearingChangeIgnored hearingChangeIgnored = (HearingChangeIgnored) objectList.get(0);
        assertThat(hearingChangeIgnored.getHearingId(), is(hearingId));
    }

    @Test
    void shouldNotRaiseEventHearingUnallocatedWhenHearingWasDeleted() {

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        hearingAggregate.apply(new HearingInitiated(hearing));

        final UUID hearingId = hearing.getId();
        final UUID offenceId = hearing.getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getId();
        final UUID defendantId = hearing.getProsecutionCases().get(0).getDefendants().get(0).getId();
        final UUID caseId = hearing.getProsecutionCases().get(0).getId();
        hearingAggregate.apply(new HearingDeleted(asList(caseId), asList(defendantId), asList(offenceId), emptyList(), hearingId));

        final List<Object> eventStream = hearingAggregate.unAllocateHearing(hearingId, Arrays.asList(offenceId)).collect(toList());

       checkHearingEventIgnored(eventStream);
    }

    @Test
    void shouldRaiseEventHearingUnallocated() {

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        hearingAggregate.apply(new HearingInitiated(hearing));

        final UUID hearingId = hearing.getId();
        final UUID offenceId = hearing.getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getId();
        final List<Object> eventStream = hearingAggregate.unAllocateHearing(hearingId, Arrays.asList(offenceId)).collect(toList());

        assertThat(eventStream.size(), is(1));
        final HearingUnallocated hearingUnallocated = (HearingUnallocated) eventStream.get(0);
        assertThat(hearingUnallocated.getHearingId(), is(hearingId));
        assertThat(hearingUnallocated.getProsecutionCaseIds().size(), is(1));
        assertThat(hearingUnallocated.getDefendantIds().size(), is(1));
        assertThat(hearingUnallocated.getOffenceIds().size(), is(1));
    }

    @Test
    void shouldRaiseHearingIgnoredForHearingUnallocatedIfNoHearingExist() {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final UUID hearingId = randomUUID();
        final List<Object> eventStream = hearingAggregate.unAllocateHearing(hearingId, Arrays.asList(randomUUID())).collect(toList());
        checkHearingEventIgnored(eventStream);
    }

    @Test
    void shouldRestrictCourtList() {
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final HearingAggregate hearingAggregate = new HearingAggregate();

        final Hearing hearing = initiateHearingCommand.getHearing();
        hearingAggregate.apply(new HearingInitiated(hearing));

        final UUID hearingId = hearing.getId();

        final List<UUID> caseIds = Arrays.asList(randomUUID(), randomUUID());
        final CourtListRestricted courtListRestricted = CourtListRestricted.courtListRestricted()
                .withHearingId(hearingId)
                .withCaseIds(caseIds).build();

        final Stream<Object> stream = hearingAggregate.courtListRestrictions(courtListRestricted);

        final List<Object> objectList = stream.collect(Collectors.toList());
        assertThat(objectList, hasSize(1));

        final uk.gov.moj.cpp.hearing.domain.event.CourtListRestricted courtListRestrictedEvent = (uk.gov.moj.cpp.hearing.domain.event.CourtListRestricted) objectList.get(0);
        assertThat(courtListRestrictedEvent.getHearingId(), is(hearingId));

        assertThat(caseIds.size(), is(courtListRestrictedEvent.getCaseIds().size()));
        assertThat(caseIds.get(0), is(courtListRestrictedEvent.getCaseIds().get(0)));
        assertThat(caseIds.get(1), is(courtListRestrictedEvent.getCaseIds().get(1)));
    }

    @Test
    void shouldRaiseHearingIgnoredForRestrictCourtListIfNoHearingExist() {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final UUID hearingId = randomUUID();
        final List<UUID> caseIds = Arrays.asList(randomUUID(), randomUUID());
        final CourtListRestricted courtListRestricted = CourtListRestricted.courtListRestricted()
                .withHearingId(hearingId)
                .withCaseIds(caseIds).build();
        final Stream<Object> stream = hearingAggregate.courtListRestrictions(courtListRestricted);

        final List<Object> objectList = stream.collect(Collectors.toList());
        assertThat(objectList, hasSize(1));
        final HearingChangeIgnored hearingChangeIgnored = (HearingChangeIgnored) objectList.get(0);
        assertThat(hearingChangeIgnored.getHearingId(), is(hearingId));
    }

    @Test
    void shouldEmitCourtListRestrictedWhenDefendantIsUnderEighteenAtHearingDate() {
        final LocalDate hearingDate = LocalDate.of(2024, 6, 1);
        final ZonedDateTime sittingDay = hearingDate.atStartOfDay(ZoneOffset.UTC);
        final UUID hearingId = randomUUID();
        final UUID prosecutionCaseId = randomUUID();
        final UUID underAgeDefendantId = randomUUID();
        final LocalDate underAgeDob = LocalDate.of(2010, 6, 2);

        final Defendant underAgeDefendant = Defendant.defendant()
                .withId(underAgeDefendantId)
                .withMasterDefendantId(underAgeDefendantId)
                .withProsecutionCaseId(prosecutionCaseId)
                .withPersonDefendant(PersonDefendant.personDefendant()
                        .withPersonDetails(Person.person()
                                .withFirstName("Young")
                                .withLastName("Defendant")
                                .withDateOfBirth(underAgeDob)
                                .build())
                        .build())
                .withOffences(singletonList(Offence.offence().withId(randomUUID()).build()))
                .build();

        final ProsecutionCase prosecutionCase = ProsecutionCase.prosecutionCase()
                .withId(prosecutionCaseId)
                .withDefendants(singletonList(underAgeDefendant))
                .build();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(sittingDay).build()))
                .withProsecutionCases(singletonList(prosecutionCase))
                .withHasSharedResults(false)
                .build();

        final List<Object> events = new HearingAggregate().initiate(hearing).collect(Collectors.toList());

        assertThat(events, hasSize(2));
        assertThat(events.get(0), instanceOf(HearingInitiated.class));
        assertThat(events.get(1), instanceOf(uk.gov.moj.cpp.hearing.domain.event.CourtListRestricted.class));

        final uk.gov.moj.cpp.hearing.domain.event.CourtListRestricted restrictedEvent =
                (uk.gov.moj.cpp.hearing.domain.event.CourtListRestricted) events.get(1);
        assertThat(restrictedEvent.getHearingId(), is(hearingId));
        assertThat(restrictedEvent.getDefendantIds(), hasSize(1));
        assertThat(restrictedEvent.getDefendantIds().get(0), is(underAgeDefendantId));
        assertThat(restrictedEvent.getRestrictCourtList(), is(true));
    }

    @Test
    void shouldNotEmitCourtListRestrictedWhenAllDefendantsAreOverEighteen() {
        final LocalDate hearingDate = LocalDate.of(2024, 6, 1);
        final ZonedDateTime sittingDay = hearingDate.atStartOfDay(ZoneOffset.UTC);
        final UUID hearingId = randomUUID();
        final UUID prosecutionCaseId = randomUUID();
        final UUID adultDefendantId = randomUUID();
        final LocalDate adultDob = LocalDate.of(2000, 1, 1);

        final Defendant adultDefendant = Defendant.defendant()
                .withId(adultDefendantId)
                .withMasterDefendantId(adultDefendantId)
                .withProsecutionCaseId(prosecutionCaseId)
                .withPersonDefendant(PersonDefendant.personDefendant()
                        .withPersonDetails(Person.person()
                                .withFirstName("Adult")
                                .withLastName("Defendant")
                                .withDateOfBirth(adultDob)
                                .build())
                        .build())
                .withOffences(singletonList(Offence.offence().withId(randomUUID()).build()))
                .build();

        final ProsecutionCase prosecutionCase = ProsecutionCase.prosecutionCase()
                .withId(prosecutionCaseId)
                .withDefendants(singletonList(adultDefendant))
                .build();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(sittingDay).build()))
                .withProsecutionCases(singletonList(prosecutionCase))
                .withHasSharedResults(false)
                .build();

        final List<Object> events = new HearingAggregate().initiate(hearing).collect(Collectors.toList());

        assertThat(events, hasSize(1));
        assertThat(events.get(0), instanceOf(HearingInitiated.class));
    }

    @Test
    void shouldOnlyRestrictUnderEighteenDefendantsWhenMixedAges() {
        final LocalDate hearingDate = LocalDate.of(2024, 6, 1);
        final ZonedDateTime sittingDay = hearingDate.atStartOfDay(ZoneOffset.UTC);
        final UUID hearingId = randomUUID();
        final UUID prosecutionCaseId = randomUUID();
        final UUID underAgeDefendantId = randomUUID();
        final UUID adultDefendantId = randomUUID();

        final Defendant underAgeDefendant = Defendant.defendant()
                .withId(underAgeDefendantId)
                .withMasterDefendantId(underAgeDefendantId)
                .withProsecutionCaseId(prosecutionCaseId)
                .withPersonDefendant(PersonDefendant.personDefendant()
                        .withPersonDetails(Person.person()
                                .withFirstName("Young")
                                .withLastName("Defendant")
                                .withDateOfBirth(LocalDate.of(2010, 6, 2))
                                .build())
                        .build())
                .withOffences(singletonList(Offence.offence().withId(randomUUID()).build()))
                .build();

        final Defendant adultDefendant = Defendant.defendant()
                .withId(adultDefendantId)
                .withMasterDefendantId(adultDefendantId)
                .withProsecutionCaseId(prosecutionCaseId)
                .withPersonDefendant(PersonDefendant.personDefendant()
                        .withPersonDetails(Person.person()
                                .withFirstName("Adult")
                                .withLastName("Defendant")
                                .withDateOfBirth(LocalDate.of(2000, 1, 1))
                                .build())
                        .build())
                .withOffences(singletonList(Offence.offence().withId(randomUUID()).build()))
                .build();

        final ProsecutionCase prosecutionCase = ProsecutionCase.prosecutionCase()
                .withId(prosecutionCaseId)
                .withDefendants(Arrays.asList(underAgeDefendant, adultDefendant))
                .build();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(sittingDay).build()))
                .withProsecutionCases(singletonList(prosecutionCase))
                .withHasSharedResults(false)
                .build();

        final List<Object> events = new HearingAggregate().initiate(hearing).collect(Collectors.toList());

        assertThat(events, hasSize(2));
        assertThat(events.get(0), instanceOf(HearingInitiated.class));
        assertThat(events.get(1), instanceOf(uk.gov.moj.cpp.hearing.domain.event.CourtListRestricted.class));

        final uk.gov.moj.cpp.hearing.domain.event.CourtListRestricted restrictedEvent =
                (uk.gov.moj.cpp.hearing.domain.event.CourtListRestricted) events.get(1);
        assertThat(restrictedEvent.getDefendantIds(), hasSize(1));
        assertThat(restrictedEvent.getDefendantIds().get(0), is(underAgeDefendantId));
    }

    @Test
    void shouldNotEmitCourtListRestrictedWhenDefendantTurnsEighteenOnHearingDate() {
        final LocalDate hearingDate = LocalDate.of(2024, 6, 1);
        final ZonedDateTime sittingDay = hearingDate.atStartOfDay(ZoneOffset.UTC);
        final UUID hearingId = randomUUID();
        final UUID prosecutionCaseId = randomUUID();
        final UUID defendantId = randomUUID();
        final LocalDate dobTurns18OnHearingDate = LocalDate.of(2006, 6, 1);

        final Defendant defendant = Defendant.defendant()
                .withId(defendantId)
                .withMasterDefendantId(defendantId)
                .withProsecutionCaseId(prosecutionCaseId)
                .withPersonDefendant(PersonDefendant.personDefendant()
                        .withPersonDetails(Person.person()
                                .withFirstName("Exact")
                                .withLastName("Eighteen")
                                .withDateOfBirth(dobTurns18OnHearingDate)
                                .build())
                        .build())
                .withOffences(singletonList(Offence.offence().withId(randomUUID()).build()))
                .build();

        final ProsecutionCase prosecutionCase = ProsecutionCase.prosecutionCase()
                .withId(prosecutionCaseId)
                .withDefendants(singletonList(defendant))
                .build();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(sittingDay).build()))
                .withProsecutionCases(singletonList(prosecutionCase))
                .withHasSharedResults(false)
                .build();

        final List<Object> events = new HearingAggregate().initiate(hearing).collect(Collectors.toList());

        assertThat(events, hasSize(1));
        assertThat(events.get(0), instanceOf(HearingInitiated.class));
    }

    @Test
    void shouldSkipDefendantWithNullDateOfBirthAndNotCrash() {
        final LocalDate hearingDate = LocalDate.of(2024, 6, 1);
        final ZonedDateTime sittingDay = hearingDate.atStartOfDay(ZoneOffset.UTC);
        final UUID hearingId = randomUUID();
        final UUID prosecutionCaseId = randomUUID();
        final UUID defendantNoDobId = randomUUID();
        final UUID underAgeDefendantId = randomUUID();

        final Defendant defendantNoDob = Defendant.defendant()
                .withId(defendantNoDobId)
                .withMasterDefendantId(defendantNoDobId)
                .withProsecutionCaseId(prosecutionCaseId)
                .withPersonDefendant(PersonDefendant.personDefendant()
                        .withPersonDetails(Person.person()
                                .withFirstName("NoDob")
                                .withLastName("Defendant")
                                .build())
                        .build())
                .withOffences(singletonList(Offence.offence().withId(randomUUID()).build()))
                .build();

        final Defendant underAgeDefendant = Defendant.defendant()
                .withId(underAgeDefendantId)
                .withMasterDefendantId(underAgeDefendantId)
                .withProsecutionCaseId(prosecutionCaseId)
                .withPersonDefendant(PersonDefendant.personDefendant()
                        .withPersonDetails(Person.person()
                                .withFirstName("Young")
                                .withLastName("Defendant")
                                .withDateOfBirth(LocalDate.of(2010, 6, 2))
                                .build())
                        .build())
                .withOffences(singletonList(Offence.offence().withId(randomUUID()).build()))
                .build();

        final ProsecutionCase prosecutionCase = ProsecutionCase.prosecutionCase()
                .withId(prosecutionCaseId)
                .withDefendants(Arrays.asList(defendantNoDob, underAgeDefendant))
                .build();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(sittingDay).build()))
                .withProsecutionCases(singletonList(prosecutionCase))
                .withHasSharedResults(false)
                .build();

        final List<Object> events = new HearingAggregate().initiate(hearing).collect(Collectors.toList());

        assertThat(events, hasSize(2));
        assertThat(events.get(0), instanceOf(HearingInitiated.class));
        assertThat(events.get(1), instanceOf(uk.gov.moj.cpp.hearing.domain.event.CourtListRestricted.class));

        final uk.gov.moj.cpp.hearing.domain.event.CourtListRestricted restrictedEvent =
                (uk.gov.moj.cpp.hearing.domain.event.CourtListRestricted) events.get(1);
        assertThat(restrictedEvent.getDefendantIds(), hasSize(1));
        assertThat(restrictedEvent.getDefendantIds().get(0), is(underAgeDefendantId));
    }

    @Test
    void shouldSkipDefendantWithNullPersonDefendantAndNotCrash() {
        final LocalDate hearingDate = LocalDate.of(2024, 6, 1);
        final ZonedDateTime sittingDay = hearingDate.atStartOfDay(ZoneOffset.UTC);
        final UUID hearingId = randomUUID();
        final UUID prosecutionCaseId = randomUUID();
        final UUID orgDefendantId = randomUUID();

        final Defendant orgDefendant = Defendant.defendant()
                .withId(orgDefendantId)
                .withMasterDefendantId(orgDefendantId)
                .withProsecutionCaseId(prosecutionCaseId)
                .withPersonDefendant(null)
                .withOffences(singletonList(Offence.offence().withId(randomUUID()).build()))
                .build();

        final ProsecutionCase prosecutionCase = ProsecutionCase.prosecutionCase()
                .withId(prosecutionCaseId)
                .withDefendants(singletonList(orgDefendant))
                .build();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withHearingDays(singletonList(HearingDay.hearingDay().withSittingDay(sittingDay).build()))
                .withProsecutionCases(singletonList(prosecutionCase))
                .withHasSharedResults(false)
                .build();

        final List<Object> events = new HearingAggregate().initiate(hearing).collect(Collectors.toList());

        assertThat(events, hasSize(1));
        assertThat(events.get(0), instanceOf(HearingInitiated.class));
    }

    @Test
    void shouldRaiseHearingIgnoredForRemoveOffencesFromExistingHearingIfNoHearingExist() {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final UUID hearingId = randomUUID();

        final Stream<Object> stream = hearingAggregate.removeOffencesFromExistingHearing(hearingId, Arrays.asList(randomUUID()), HEARING);

        final List<Object> objectList = stream.collect(Collectors.toList());
        assertThat(objectList, hasSize(1));
        final HearingChangeIgnored hearingChangeIgnored = (HearingChangeIgnored) objectList.get(0);
        assertThat(hearingChangeIgnored.getHearingId(), is(hearingId));
    }


    @Test
    void shouldRaiseHearingIgnoredForUpdateHearingVacateTrialDetailsIfNoHearingExist() {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final UUID hearingId = randomUUID();

        final Stream<Object> stream = hearingAggregate.updateHearingVacateTrialDetails(hearingId, true, randomUUID());
        final List<Object> objectList = stream.collect(Collectors.toList());
        assertThat(objectList, hasSize(1));
        final HearingChangeIgnored hearingChangeIgnored = (HearingChangeIgnored) objectList.get(0);
        assertThat(hearingChangeIgnored.getHearingId(), is(hearingId));

    }

    @Test
    void shouldRaiseHearingIgnoredForUpdateExistingHearingIfNoHearingExist() {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final UUID hearingId = randomUUID();
        final List<UUID> shadowListedOffences = Arrays.asList(randomUUID(),  randomUUID());

        final Stream<Object> stream = hearingAggregate.updateExistingHearing(hearingId, null, shadowListedOffences);
        final List<Object> objectList = stream.collect(Collectors.toList());
        assertThat(objectList, hasSize(1));
        final HearingChangeIgnored hearingChangeIgnored = (HearingChangeIgnored) objectList.get(0);
        assertThat(hearingChangeIgnored.getHearingId(), is(hearingId));

    }
    @Test
    void shouldRaiseOffencesRemovedFromExistingHearingWhenNotAllOffencesPassedForHearing() {

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        final UUID offence2Id = randomUUID();
        final Offence offence2 = Offence.offence().withId(offence2Id).build();
        ofNullable(hearing.getProsecutionCases().stream()).orElseGet(Stream::empty)
                .forEach(prosecutionCase -> {
                    prosecutionCase.getDefendants().forEach(defendant -> {
                        defendant.getOffences().add(offence2);
                    });
                });

        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(hearing));

        final Stream<Object> stream = hearingAggregate.removeOffencesFromExistingHearing(hearing.getId(), Arrays.asList(offence2Id), HEARING);

        final List<Object> objectList = stream.collect(Collectors.toList());
        assertThat(objectList, hasSize(1));
        final OffencesRemovedFromExistingHearing offencesRemovedFromExistingHearing = (OffencesRemovedFromExistingHearing) objectList.get(0);
        assertThat(offencesRemovedFromExistingHearing.getHearingId(), is(hearing.getId()));
        assertThat(offencesRemovedFromExistingHearing.getOffenceIds().get(0), is(offence2Id));
        assertThat(offencesRemovedFromExistingHearing.getDefendantIds().size(), is(0));
        assertThat(offencesRemovedFromExistingHearing.getProsecutionCaseIds().size(), is(0));
        assertThat(offencesRemovedFromExistingHearing.getSourceContext(), is(HEARING));


    }

    @Test
    void shouldRaiseHearingDeletedWhenAllOffencesPassedForHearing() {

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        final UUID offence2Id = randomUUID();
        final Offence offence2 = Offence.offence().withId(offence2Id).build();
        ofNullable(hearing.getProsecutionCases().stream()).orElseGet(Stream::empty)
                .forEach(prosecutionCase -> {
                    prosecutionCase.getDefendants().forEach(defendant -> {
                        defendant.getOffences().add(offence2);
                    });
                });

        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(hearing));


        final List<UUID> offenceIds = ofNullable(hearing.getProsecutionCases().stream()).orElseGet(Stream::empty)
                .flatMap(prosecutionCase -> prosecutionCase.getDefendants().stream())
                .flatMap(defendant -> defendant.getOffences().stream())
                .map(Offence::getId)
                .collect(toList());

        final Stream<Object> stream = hearingAggregate.removeOffencesFromExistingHearing(hearing.getId(), offenceIds, HEARING);

        final List<Object> objectList = stream.collect(Collectors.toList());
        assertThat(objectList, hasSize(1));
        final HearingDeleted hearingDeleted = (HearingDeleted) objectList.get(0);
        assertThat(hearingDeleted.getHearingId(), is(hearing.getId()));
        assertThat(hearingDeleted.getOffenceIds().size(), is(2));
        assertThat(hearingDeleted.getProsecutionCaseIds().size(), is(1));
        assertThat(hearingDeleted.getDefendantIds().size(), is(1));


    }

    @Test
    void shouldCheckOffencesOfHearingWhenOneofItisDeletedInOffencesRemovedFromHearing() {
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        final UUID offence2Id = randomUUID();
        final Offence offence2 = Offence.offence().withId(offence2Id).build();
        ofNullable(hearing.getProsecutionCases().stream()).orElseGet(Stream::empty)
                .forEach(prosecutionCase -> {
                    prosecutionCase.getDefendants().forEach(defendant -> {
                        defendant.getOffences().add(offence2);
                    });
                });

        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(hearing));

        hearingAggregate.removeOffencesFromExistingHearing(hearing.getId(), Arrays.asList(offence2Id), HEARING);

        final DelegatedPowers courtClerk1 = DelegatedPowers.delegatedPowers()
                .withFirstName("Andrew").withLastName("Eldritch")
                .withUserId(randomUUID()).build();

        final SaveDraftResultCommand saveDraftResultCommand = saveDraftResultCommandTemplate(initiateHearingCommand, LocalDate.now(), LocalDate.now());
        final Target targetDraft = saveDraftResultCommand.getTarget();
        final ResultLine resultLineIn = targetDraft.getResultLines().get(0);
        targetDraft.setResultLines(null);
        final SharedResultsCommandResultLine sharedResultsCommandResultLine = new SharedResultsCommandResultLine(resultLineIn.getDelegatedPowers(),
                resultLineIn.getOrderedDate(),
                resultLineIn.getSharedDate(),
                resultLineIn.getResultLineId(),
                targetDraft.getOffenceId(),
                targetDraft.getDefendantId(),
                resultLineIn.getResultDefinitionId(),
                resultLineIn.getPrompts().stream().map(p -> new SharedResultsCommandPrompt(p.getId(), p.getLabel(),
                        p.getFixedListCode(), p.getValue(), p.getWelshValue(), p.getWelshLabel(), p.getPromptRef())).collect(Collectors.toList()),
                resultLineIn.getResultLabel(),
                resultLineIn.getLevel().name(),
                resultLineIn.getIsModified(),
                resultLineIn.getIsComplete(),
                targetDraft.getApplicationId(),
                resultLineIn.getAmendmentReasonId(),
                resultLineIn.getAmendmentReason(),
                resultLineIn.getAmendmentDate(),
                resultLineIn.getFourEyesApproval(),
                resultLineIn.getApprovedDate(),
                resultLineIn.getIsDeleted(),
                null,
                null,
                targetDraft.getShadowListed(),
                targetDraft.getDraftResult()
        );
        final ResultsShared resultsShared = (ResultsShared) hearingAggregate.shareResults(hearing.getId(), courtClerk1, ZonedDateTime.now(), newArrayList(sharedResultsCommandResultLine), HearingState.SHARED, null)
                .collect(Collectors.toList()).get(0);

        assertEquals(1, resultsShared.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().size());
        assertEquals(1, resultsShared.getHearing().getProsecutionCases().get(0).getDefendants().size());
        assertEquals(1, resultsShared.getHearing().getProsecutionCases().size());
        assertEquals(hearing.getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getId(), resultsShared.getHearing().getProsecutionCases().get(0).getDefendants().get(0).getOffences().get(0).getId());

    }

    @Test
    void shouldReturShareResultsFailedWhenNewHearingStateIsInitialisedAndResultsAlreadyShared() {
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        final UUID offence2Id = randomUUID();
        final Offence offence2 = Offence.offence().withId(offence2Id).build();
        ofNullable(hearing.getProsecutionCases().stream()).orElseGet(Stream::empty)
                .forEach(prosecutionCase -> {
                    prosecutionCase.getDefendants().forEach(defendant -> {
                        defendant.getOffences().add(offence2);
                    });
                });

        final HearingAggregate hearingAggregate = new HearingAggregate();
        ReflectionUtil.setField(hearingAggregate, "hearingState", SHARED);
        hearingAggregate.removeOffencesFromExistingHearing(hearing.getId(), Arrays.asList(offence2Id), HEARING);

        final DelegatedPowers courtClerk1 = DelegatedPowers.delegatedPowers()
                .withFirstName("Andrew").withLastName("Eldritch")
                .withUserId(randomUUID()).build();

        final SaveDraftResultCommand saveDraftResultCommand = saveDraftResultCommandTemplate(initiateHearingCommand, LocalDate.now(), LocalDate.now());
        final Target targetDraft = saveDraftResultCommand.getTarget();
        final ResultLine resultLineIn = targetDraft.getResultLines().get(0);
        targetDraft.setResultLines(null);
        final SharedResultsCommandResultLine sharedResultsCommandResultLine = new SharedResultsCommandResultLine(resultLineIn.getDelegatedPowers(),
                resultLineIn.getOrderedDate(),
                resultLineIn.getSharedDate(),
                resultLineIn.getResultLineId(),
                targetDraft.getOffenceId(),
                targetDraft.getDefendantId(),
                resultLineIn.getResultDefinitionId(),
                resultLineIn.getPrompts().stream().map(p -> new SharedResultsCommandPrompt(p.getId(), p.getLabel(),
                        p.getFixedListCode(), p.getValue(), p.getWelshValue(), p.getWelshLabel(), p.getPromptRef())).collect(Collectors.toList()),
                resultLineIn.getResultLabel(),
                resultLineIn.getLevel().name(),
                resultLineIn.getIsModified(),
                resultLineIn.getIsComplete(),
                targetDraft.getApplicationId(),
                resultLineIn.getAmendmentReasonId(),
                resultLineIn.getAmendmentReason(),
                resultLineIn.getAmendmentDate(),
                resultLineIn.getFourEyesApproval(),
                resultLineIn.getApprovedDate(),
                resultLineIn.getIsDeleted(),
                null,
                null,
                targetDraft.getShadowListed(),
                targetDraft.getDraftResult()
        );
        final ShareResultsFailed resultsSharedFailed = (ShareResultsFailed) hearingAggregate.shareResults(hearing.getId(), courtClerk1, ZonedDateTime.now(), newArrayList(sharedResultsCommandResultLine), INITIALISED, null)
                .collect(Collectors.toList()).get(0);

        assertEquals(SHARED, resultsSharedFailed.getHearingState());
    }

    @Test
    void shouldShareResultsForDay() {
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        final UUID offence2Id = randomUUID();
        final Offence offence2 = Offence.offence().withId(offence2Id).build();
        ofNullable(hearing.getProsecutionCases().stream()).orElseGet(Stream::empty)
                .forEach(prosecutionCase -> {
                    prosecutionCase.getDefendants().forEach(defendant -> {
                        defendant.getOffences().add(offence2);
                    });
                });

        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(hearing));

        hearingAggregate.removeOffencesFromExistingHearing(hearing.getId(), Arrays.asList(offence2Id), HEARING);

        final DelegatedPowers courtClerk1 = DelegatedPowers.delegatedPowers()
                .withFirstName("Andrew").withLastName("Eldritch")
                .withUserId(randomUUID()).build();

        final SaveDraftResultCommand saveDraftResultCommand = saveDraftResultCommandTemplate(initiateHearingCommand, LocalDate.now(), LocalDate.now());
        final Target targetDraft = saveDraftResultCommand.getTarget();
        final ResultLine resultLineIn = targetDraft.getResultLines().get(0);
        targetDraft.setResultLines(null);
        final SharedResultsCommandResultLineV2 sharedResultsCommandResultLine = getSharedResultsCommandResultLineV2(resultLineIn, targetDraft, "I", false);
        final ResultsSharedSuccess resultsShared = (ResultsSharedSuccess) hearingAggregate.shareResultForDay(hearing.getId(), courtClerk1, ZonedDateTime.now(), newArrayList(sharedResultsCommandResultLine), emptyList(), HearingState.SHARED, null, LocalDate.now(), USER_ID, 1)
                .toList().get(0);

        assertEquals(hearing.getId(), resultsShared.getHearingId());
    }

    private static SharedResultsCommandResultLineV2 getSharedResultsCommandResultLineV2(final ResultLine resultLineIn, final Target targetDraft, final String I, final boolean nonStandaloneAncillaryResult) {
        return new SharedResultsCommandResultLineV2(
                "sc1",
                resultLineIn.getDelegatedPowers(),
                resultLineIn.getOrderedDate(),
                resultLineIn.getSharedDate(),
                resultLineIn.getResultLineId(),
                targetDraft.getOffenceId(),
                targetDraft.getDefendantId(),
                randomUUID(),
                resultLineIn.getResultDefinitionId(),
                resultLineIn.getPrompts().stream().map(p -> new SharedResultsCommandPrompt(p.getId(), p.getLabel(),
                        p.getFixedListCode(), p.getValue(), p.getWelshValue(), p.getWelshLabel(), p.getPromptRef())).collect(Collectors.toList()),
                resultLineIn.getResultLabel(),
                resultLineIn.getLevel().name(),
                resultLineIn.getIsModified(),
                resultLineIn.getIsComplete(),
                targetDraft.getApplicationId(),
                randomUUID(),
                resultLineIn.getAmendmentReasonId(),
                resultLineIn.getAmendmentReason(),
                ZonedDateTime.now(),
                resultLineIn.getFourEyesApproval(),
                resultLineIn.getApprovedDate(),
                resultLineIn.getIsDeleted(),
                null,
                null,
                targetDraft.getShadowListed(),
                targetDraft.getDraftResult(),
                "log",
                I,
                nonStandaloneAncillaryResult,
                null,
                false
        );
    }

    @Test
    void shouldNotRaiseVerdictInheritedEventWhenHearingResultIsShared() {
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        final UUID offence2Id = randomUUID();
        final Offence offence2 = Offence.offence().withId(offence2Id).build();
        ofNullable(hearing.getProsecutionCases().stream()).orElseGet(Stream::empty)
                .forEach(prosecutionCase -> {
                    prosecutionCase.getDefendants().forEach(defendant -> {
                        defendant.getOffences().add(offence2);
                    });
                });

        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(hearing));

        hearingAggregate.removeOffencesFromExistingHearing(hearing.getId(), Arrays.asList(offence2Id), Source.IN_COURT.name());

        final DelegatedPowers courtClerk1 = DelegatedPowers.delegatedPowers()
                .withFirstName("Andrew").withLastName("Eldritch")
                .withUserId(randomUUID()).build();

        final SaveDraftResultCommand saveDraftResultCommand = saveDraftResultCommandTemplate(initiateHearingCommand, LocalDate.now(), LocalDate.now());
        final Target targetDraft = saveDraftResultCommand.getTarget();
        final ResultLine resultLineIn = targetDraft.getResultLines().get(0);
        targetDraft.setResultLines(null);
        final SharedResultsCommandResultLineV2 sharedResultsCommandResultLine = getSharedResultsCommandResultLineV2(resultLineIn, targetDraft, "I", false);
        final ResultsSharedSuccess resultsShared = (ResultsSharedSuccess) hearingAggregate.shareResultForDay(hearing.getId(), courtClerk1, ZonedDateTime.now(), newArrayList(sharedResultsCommandResultLine), emptyList(), HearingState.SHARED, null, LocalDate.now(), USER_ID, 1)
                .collect(Collectors.toList()).get(0);

        assertEquals(hearing.getId(), resultsShared.getHearingId());

        final Verdict verdict = Verdict.verdict()
                .withVerdictType
                        (VerdictType.verdictType()
                                .withId(randomUUID())
                                .withCategory("Guilty")
                                .build())
                .withVerdictDate(LocalDate.now())
                .withOffenceId(offence2Id)
                .build();


        final Stream<Object> objectStream = hearingAggregate.inheritVerdict(hearing.getId(), verdict, Collections.emptySet());
        final List<Object> objectList = objectStream.collect(Collectors.toList());
        assertThat(objectList, hasSize(0));


    }

    @Test
    void shouldRaiseVerdictInheritedEventWhenHearingResultIsNotShared() {
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        final UUID offence2Id = randomUUID();
        final Offence offence2 = Offence.offence().withId(offence2Id).build();
        ofNullable(hearing.getProsecutionCases().stream()).orElseGet(Stream::empty)
                .forEach(prosecutionCase -> {
                    prosecutionCase.getDefendants().forEach(defendant -> {
                        defendant.getOffences().add(offence2);
                    });
                });

        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(hearing));


        final Verdict verdict = Verdict.verdict()
                .withVerdictType
                        (VerdictType.verdictType()
                                .withId(randomUUID())
                                .withCategory("Guilty")
                                .build())
                .withVerdictDate(LocalDate.now())
                .withOffenceId(offence2Id)
                .build();


        final Stream<Object> objectStream = hearingAggregate.inheritVerdict(hearing.getId(), verdict, Collections.emptySet());
        final List<Object> objectList = objectStream.collect(Collectors.toList());

        assertThat(objectList, hasSize(1));
        final InheritedVerdictAdded inheritedVerdictAdded = (InheritedVerdictAdded) objectList.get(0);

        assertThat(inheritedVerdictAdded.getHearingId(), is(hearing.getId()));
        assertThat(inheritedVerdictAdded.getVerdict().getOffenceId(), is(offence2Id));
        assertThat(inheritedVerdictAdded.getVerdict().getVerdictType().getCategory(), is("Guilty"));
        assertThat(inheritedVerdictAdded.getVerdict().getVerdictDate(), is(LocalDate.now()));


    }


    @Test
    void shouldReturShareResultsFailedForDayWhenNewHearingStateIsInitialisedAndResultsAlreadyShared() {
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        final UUID offence2Id = randomUUID();
        final Offence offence2 = Offence.offence().withId(offence2Id).build();
        ofNullable(hearing.getProsecutionCases().stream()).orElseGet(Stream::empty)
                .forEach(prosecutionCase -> {
                    prosecutionCase.getDefendants().forEach(defendant -> {
                        defendant.getOffences().add(offence2);
                    });
                });

        final HearingAggregate hearingAggregate = new HearingAggregate();
        ReflectionUtil.setField(hearingAggregate, "hearingState", SHARED);

        hearingAggregate.removeOffencesFromExistingHearing(hearing.getId(), Arrays.asList(offence2Id), HEARING);

        final DelegatedPowers courtClerk1 = DelegatedPowers.delegatedPowers()
                .withFirstName("Andrew").withLastName("Eldritch")
                .withUserId(randomUUID()).build();

        final SaveDraftResultCommand saveDraftResultCommand = saveDraftResultCommandTemplate(initiateHearingCommand, LocalDate.now(), LocalDate.now());
        final Target targetDraft = saveDraftResultCommand.getTarget();
        final ResultLine resultLineIn = targetDraft.getResultLines().get(0);
        targetDraft.setResultLines(null);
        final SharedResultsCommandResultLineV2 sharedResultsCommandResultLine = getSharedResultsCommandResultLineV2(resultLineIn, targetDraft, "A", true);
        final ManageResultsFailed resultsShared = (ManageResultsFailed) hearingAggregate.shareResultForDay(hearing.getId(), courtClerk1, ZonedDateTime.now(), newArrayList(sharedResultsCommandResultLine), emptyList(), INITIALISED, null, LocalDate.now(), USER_ID, 1)
                .collect(Collectors.toList()).get(0);

        assertEquals(hearing.getId(), resultsShared.getHearingId());

    }

    @Test
    void shouldRaiseResultsSharedV3EventWhenSharedResultLinesHaveOffencesNotSharedPreviouslyForAHearingDay() {
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        final LocalDate hearingDay = hearing.getHearingDays().get(0).getSittingDay().toLocalDate();
        final UUID offence1Id = randomUUID();
        final Offence offence1 = Offence.offence().withId(offence1Id).build();
        final UUID offence2Id = randomUUID();
        final Offence offence2 = Offence.offence().withId(offence2Id).build();
        ofNullable(hearing.getProsecutionCases().stream()).orElseGet(Stream::empty)
                .forEach(prosecutionCase -> {
                    prosecutionCase.getDefendants().forEach(defendant -> {
                        defendant.getOffences().add(offence1);
                        defendant.getOffences().add(offence2);
                    });
                });

        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(hearing));

        final DelegatedPowers courtClerk1 = DelegatedPowers.delegatedPowers()
                .withFirstName("Andrew").withLastName("Eldritch")
                .withUserId(randomUUID()).build();
        final SaveDraftResultCommand saveDraftResultCommand = saveDraftResultCommandTemplate(initiateHearingCommand, LocalDate.now(), LocalDate.now());
        final Target targetDraft = saveDraftResultCommand.getTarget();
        final ResultLine resultLineIn = targetDraft.getResultLines().get(0);
        resultLineIn.setIsComplete(true);
        final SharedResultsCommandResultLineV2 sharedResultsCommandResultLine = getSharedResultsCommandResultLine(resultLineIn, targetDraft);

        final ResultsSharedSuccess resultsSharedSuccess = (ResultsSharedSuccess) hearingAggregate.shareResultForDay(hearing.getId(), courtClerk1, ZonedDateTime.now(),
                newArrayList(sharedResultsCommandResultLine), emptyList(), INITIALISED, null, hearingDay, USER_ID, 1).toList().get(0);
        assertEquals(hearing.getId(), resultsSharedSuccess.getHearingId());

        final Target targetDraft2 = saveDraftResultCommand.getTarget();
        final ResultLine resultLineIn2 = targetDraft2.getResultLines().get(0);
        resultLineIn.setIsComplete(true);
        targetDraft2.setOffenceId(offence2Id);
        targetDraft2.setResultLines(null);

        final SharedResultsCommandResultLineV2 sharedResultsCommandResultLine2 = getSharedResultsCommandResultLine(resultLineIn2, targetDraft2);

        final ResultsSharedSuccess resultsSharedSuccess2 = (ResultsSharedSuccess) hearingAggregate.shareResultForDay(hearing.getId(), courtClerk1, ZonedDateTime.now(), newArrayList(sharedResultsCommandResultLine2), emptyList(), SHARED, null, hearingDay, USER_ID, 2)
                .toList().get(0);
        assertEquals(hearing.getId(), resultsSharedSuccess2.getHearingId());

        final ManageResultsFailed manageResultsFailed = (ManageResultsFailed) hearingAggregate.shareResultForDay(hearing.getId(), courtClerk1, ZonedDateTime.now(), newArrayList(sharedResultsCommandResultLine2), emptyList(), SHARED, null, hearingDay, USER_ID, 1)
                .toList().get(0);
        assertEquals(hearing.getId(), manageResultsFailed.getHearingId());
        assertEquals(SHARED, manageResultsFailed.getHearingState());
        assertEquals(ResultsError.ErrorType.STATE, manageResultsFailed.getResultsError().getType());
        assertEquals("207", manageResultsFailed.getResultsError().getCode());
    }

    @Test
    void shouldRaiseHearingIgnoredForAddOffenceIfNoHearingExist() {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final UUID hearingId = randomUUID();

        final Stream<Object> stream = hearingAggregate.addOffence(hearingId, randomUUID(), randomUUID(), Offence.offence().build());
        final List<Object> objectList = stream.collect(Collectors.toList());
        assertThat(objectList, hasSize(1));
        final HearingChangeIgnored hearingChangeIgnored = (HearingChangeIgnored) objectList.get(0);
        assertThat(hearingChangeIgnored.getHearingId(), is(hearingId));

    }

    @Test
    void shouldIgnoreHearingEventForAddOffenceIfNoHearingExist() {

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        hearingAggregate.apply(new HearingInitiated(hearing));
        final UUID hearingId = hearing.getId();
        hearingAggregate.deleteHearing(hearingId);

        final Stream<Object> stream = hearingAggregate.addOffence(hearingId, randomUUID(), randomUUID(), Offence.offence().build());
        final List<Object> objectList = stream.collect(Collectors.toList());
        checkHearingEventIgnored(objectList);
    }

    @Test
    void shouldRaiseHearingIgnoredForAddOffenceIfNoHearingExistV2() {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final UUID hearingId = randomUUID();

        final Stream<Object> stream = hearingAggregate.addOffenceV2(hearingId, randomUUID(), randomUUID(), singletonList(Offence.offence().build()));
        final List<Object> objectList = stream.collect(Collectors.toList());
        assertThat(objectList, hasSize(1));
        final HearingChangeIgnored hearingChangeIgnored = (HearingChangeIgnored) objectList.get(0);
        assertThat(hearingChangeIgnored.getHearingId(), is(hearingId));

    }

    @Test
    void shouldIgnoreHearingEventForAddOffenceIfNoHearingExistV2() {

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        hearingAggregate.apply(new HearingInitiated(hearing));
        final UUID hearingId = hearing.getId();
        hearingAggregate.deleteHearing(hearingId);

        final Stream<Object> stream = hearingAggregate.addOffenceV2(hearingId, randomUUID(), randomUUID(), singletonList(Offence.offence().build()));
        final List<Object> objectList = stream.collect(Collectors.toList());
        checkHearingEventIgnored(objectList);

    }

    @Test
    void updateHearingWithIndicatedPlea() {

        final UUID hearingId = randomUUID();
        final IndicatedPlea indicatedPlea = IndicatedPlea.indicatedPlea()
                .withIndicatedPleaDate(LocalDate.now().minusMonths(3))
                .withOriginatingHearingId(hearingId)
                .withIndicatedPleaValue(IndicatedPleaValue.INDICATED_GUILTY).build();
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        HEARING_AGGREGATE.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        final IndicatedPleaUpdated event = (IndicatedPleaUpdated) HEARING_AGGREGATE.updateHearingWithIndicatedPlea(indicatedPlea.getOriginatingHearingId(), indicatedPlea).collect(Collectors.toList()).get(0);

        assertThat(event.getIndicatedPlea().getIndicatedPleaValue(), is(IndicatedPleaValue.INDICATED_GUILTY));
        assertThat(event.getHearingId(), is(indicatedPlea.getOriginatingHearingId()));
    }

    @Test
    void shouldNotUpdateHearingWithIndicatedPleaWhenHearingDateHasPassedPleaDate() {

        final UUID hearingId = randomUUID();
        final IndicatedPlea indicatedPlea = IndicatedPlea.indicatedPlea()
                .withIndicatedPleaDate(LocalDate.now())
                .withOriginatingHearingId(hearingId)
                .withIndicatedPleaValue(IndicatedPleaValue.INDICATED_GUILTY).build();
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        HEARING_AGGREGATE.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        Stream<Object> result = HEARING_AGGREGATE.updateHearingWithIndicatedPlea(hearingId, indicatedPlea);

        assertTrue(result.findAny().isEmpty(), "Should return empty stream for shared hearing state");
    }

    @Test
    void shouldRemoveProsecutionCounselSuccessfully(){
        UUID hearingId = randomUUID();
        UUID prosecutionCounselId = randomUUID();
        final ProsecutionCounsel prosecutionCounsel = new ProsecutionCounsel(
                singletonList(LocalDate.now()),
                STRING.next(),
                prosecutionCounselId,
                STRING.next(),
                STRING.next(),
                singletonList(randomUUID()),
                STRING.next(),
                STRING.next(),
                randomUUID()

        );

        HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(standardInitiateHearingTemplate().getHearing()));
        hearingAggregate.apply(new ProsecutionCounselAdded(prosecutionCounsel, hearingId));

        final Stream<Object> objectStream = hearingAggregate.removeProsecutionCounsel(prosecutionCounselId, hearingId);
        final List<Object> objectList = objectStream.collect(Collectors.toList());
        assertThat(objectList.size(), is(1));
    }



    @Test
    public void shouldNotRemoveProsecutionCounselWhenHearingEnded() {
        // Arrange
        UUID hearingId = randomUUID();
        UUID prosecutionCounselId = randomUUID();
        final ProsecutionCounsel prosecutionCounsel = new ProsecutionCounsel(
                singletonList(LocalDate.now()),
                STRING.next(),
                prosecutionCounselId,
                STRING.next(),
                STRING.next(),
                singletonList(randomUUID()),
                STRING.next(),
                STRING.next(),
                randomUUID()

        );

        HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(standardInitiateHearingTemplate().getHearing()));
        hearingAggregate.apply(new ProsecutionCounselAdded(prosecutionCounsel, hearingId));

        hearingAggregate.apply(new HearingEventLogged(randomUUID(), null, randomUUID(), randomUUID(),
                randomUUID(), RECORDED_LABEL_HEARING_END, convertZonedDate(PAST_ZONED_DATE_TIME.next()), convertZonedDate(PAST_ZONED_DATE_TIME.next()), BOOLEAN.next(),
                new uk.gov.moj.cpp.hearing.domain.CourtCentre(randomUUID(), STRING.next(), randomUUID(), STRING.next(), STRING.next(), STRING.next()),
                new uk.gov.moj.cpp.hearing.domain.HearingType(STRING.next(), randomUUID()), STRING.next(), JurisdictionType.CROWN, STRING.next(), randomUUID()));

        // Act
        List<Object> events = hearingAggregate.removeDefenceCounsel(prosecutionCounselId, hearingId).collect(Collectors.toList());

        // Assert
        assertThat(events, hasSize(0));

    }

    @Test
    void shouldUpdateProsecutionCounsel(){
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final UUID hearingId = randomUUID();
        final ProsecutionCounsel prosecutionCounsel = new ProsecutionCounsel(
                singletonList(LocalDate.now()),
                STRING.next(),
                randomUUID(),
                STRING.next(),
                STRING.next(),
                singletonList(randomUUID()),
                STRING.next(),
                STRING.next(),
                randomUUID());
        final Stream<Object> objectStream = hearingAggregate.updateProsecutionCounsel(prosecutionCounsel, hearingId);
        final List<Object> objectList = objectStream.collect(Collectors.toList());
        assertThat(objectList.size(), is(1));
    }

    @Test
    void shouldRemoveDefenceCounselSuccessfully(){
        // Arrange
        UUID hearingId = randomUUID();
        UUID defenceCounselId = randomUUID();
        DefenceCounsel defenceCounsel = new DefenceCounsel(
                new ArrayList<>(),
                new ArrayList<>(),
                "John",
                defenceCounselId,
                "Doe",
                "H",
                "Y",
                "Mr",
                randomUUID()
        );

        HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(standardInitiateHearingTemplate().getHearing()));
        hearingAggregate.apply(new DefenceCounselAdded(defenceCounsel, hearingId));

        final Stream<Object> objectStream = hearingAggregate.removeDefenceCounsel(defenceCounselId, hearingId);
        final List<Object> objectList = objectStream.collect(Collectors.toList());
        assertThat(objectList.size(), is(1));
    }

    @Test
    public void shouldNotRemoveDefenceCounselWhenHearingEnded() {
        // Arrange
        UUID hearingId = randomUUID();
        UUID defenceCounselId = randomUUID();
        DefenceCounsel defenceCounsel = new DefenceCounsel(
                new ArrayList<>(),
                new ArrayList<>(),
                "John",
                defenceCounselId,
                "Doe",
                "H",
                "Y",
                "Mr",
                randomUUID()
        );

        HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(standardInitiateHearingTemplate().getHearing()));

        hearingAggregate.addDefenceCounsel(defenceCounsel, hearingId).collect(Collectors.toList());

        hearingAggregate.apply(new HearingEventLogged(randomUUID(), null, randomUUID(), randomUUID(),
                randomUUID(), RECORDED_LABEL_HEARING_END, convertZonedDate(PAST_ZONED_DATE_TIME.next()), convertZonedDate(PAST_ZONED_DATE_TIME.next()), BOOLEAN.next(),
                new uk.gov.moj.cpp.hearing.domain.CourtCentre(randomUUID(), STRING.next(), randomUUID(), STRING.next(), STRING.next(), STRING.next()),
                new uk.gov.moj.cpp.hearing.domain.HearingType(STRING.next(), randomUUID()), STRING.next(), JurisdictionType.CROWN, STRING.next(), randomUUID()));

        // Act
        List<Object> events = hearingAggregate.removeDefenceCounsel(defenceCounselId, hearingId).collect(Collectors.toList());

        // Assert
        assertThat(events, hasSize(0));

    }

    @Test
    public void shouldNotUpdateProsecutionCounselWhenHearingEnded() {
        // Arrange
        UUID hearingId = randomUUID();
        UUID prosecutionCounselId = randomUUID();
        final ProsecutionCounsel prosecutionCounsel = new ProsecutionCounsel(
                singletonList(LocalDate.now()),
                STRING.next(),
                prosecutionCounselId,
                STRING.next(),
                STRING.next(),
                singletonList(randomUUID()),
                STRING.next(),
                STRING.next(),
                randomUUID()

        );

        HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(standardInitiateHearingTemplate().getHearing()));
        hearingAggregate.apply(new ProsecutionCounselAdded(prosecutionCounsel, hearingId));

        hearingAggregate.apply(new HearingEventLogged(randomUUID(), null, randomUUID(), randomUUID(),
                randomUUID(), RECORDED_LABEL_HEARING_END, convertZonedDate(PAST_ZONED_DATE_TIME.next()), convertZonedDate(PAST_ZONED_DATE_TIME.next()), BOOLEAN.next(),
                new uk.gov.moj.cpp.hearing.domain.CourtCentre(randomUUID(), STRING.next(), randomUUID(), STRING.next(), STRING.next(), STRING.next()),
                new uk.gov.moj.cpp.hearing.domain.HearingType(STRING.next(), randomUUID()), STRING.next(), JurisdictionType.CROWN, STRING.next(), randomUUID()));

        // Act
        List<Object> events = hearingAggregate.updateProsecutionCounsel(prosecutionCounsel, hearingId).collect(Collectors.toList());

        // Assert
        assertThat(events, hasSize(0));

    }

    @Test
    public void shouldNotUpdateDefenceCounselWhenHearingEnded() {
        // Arrange
        UUID hearingId = randomUUID();
        UUID defenceCounselId = randomUUID();
        DefenceCounsel defenceCounsel = new DefenceCounsel(
                new ArrayList<>(),
                new ArrayList<>(),
                "John",
                defenceCounselId,
                "Doe",
                "H",
                "Y",
                "Mr",
                randomUUID()
        );

        HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(standardInitiateHearingTemplate().getHearing()));

        hearingAggregate.addDefenceCounsel(defenceCounsel, hearingId).collect(Collectors.toList());

        hearingAggregate.apply(new HearingEventLogged(randomUUID(), null, randomUUID(), randomUUID(),
                randomUUID(), RECORDED_LABEL_HEARING_END, convertZonedDate(PAST_ZONED_DATE_TIME.next()), convertZonedDate(PAST_ZONED_DATE_TIME.next()), BOOLEAN.next(),
                new uk.gov.moj.cpp.hearing.domain.CourtCentre(randomUUID(), STRING.next(), randomUUID(), STRING.next(), STRING.next(), STRING.next()),
                new uk.gov.moj.cpp.hearing.domain.HearingType(STRING.next(), randomUUID()), STRING.next(), JurisdictionType.CROWN, STRING.next(), randomUUID()));

        // Act
        List<Object> events = hearingAggregate.updateDefenceCounsel(defenceCounsel, hearingId).collect(Collectors.toList());

        // Assert
        assertThat(events, hasSize(0));

    }

    @Test
    void shouldUpdateDefenceCounsel(){
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final UUID hearingId = randomUUID();
        final DefenceCounsel defenceCounsel = new DefenceCounsel(new ArrayList<>(), new ArrayList<>(),
                "Margaret", randomUUID(), "Brown", "H", "Y", "Ms", randomUUID());
        final Stream<Object> objectStream = hearingAggregate.updateDefenceCounsel(defenceCounsel, hearingId);
        final List<Object> objectList = objectStream.collect(Collectors.toList());
        assertThat(objectList.size(), is(1));
    }

    @Test
    void shouldExtend(){
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final UUID hearingId = randomUUID();
        final Stream<Object> objectStream = hearingAggregate.extend(hearingId, Collections.emptyList(), null, null, null, Collections.emptyList(), Collections.emptyList());
        final List<Object> objectList = objectStream.collect(Collectors.toList());
        assertThat(objectList.size(), is(1));
    }

    @Test
    void shouldRecordGroupMasterWhenGroupMasterCaseExtendedOntoHearing() {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));
        final UUID groupId = randomUUID();
        final ProsecutionCase groupMaster = groupCase(groupId, Boolean.TRUE);

        hearingAggregate.apply(extendedWith(initiateHearingCommand.getHearing().getId(), groupMaster));

        assertThat(hearingAggregate.getGroupAndMaster().get(groupId), is(groupMaster.getId()));
    }

    @Test
    void shouldKeepExistingGroupMasterWhenGroupExtendedOntoHearingAgain() {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final UUID hearingId = initiateHearingCommand.getHearing().getId();
        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));
        final UUID groupId = randomUUID();
        final ProsecutionCase firstMaster = groupCase(groupId, Boolean.TRUE);

        hearingAggregate.apply(extendedWith(hearingId, firstMaster));
        hearingAggregate.apply(extendedWith(hearingId, groupCase(groupId, Boolean.TRUE)));

        assertThat(hearingAggregate.getGroupAndMaster().get(groupId), is(firstMaster.getId()));
    }

    @Test
    void shouldNotRecordGroupMasterWhenExtendedCaseIsNotGroupMaster() {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));
        final UUID groupId = randomUUID();

        hearingAggregate.apply(extendedWith(initiateHearingCommand.getHearing().getId(), groupCase(groupId, Boolean.FALSE)));

        assertThat(hearingAggregate.getGroupAndMaster().containsKey(groupId), is(false));
    }

    @Test
    void shouldNotRecordGroupMasterWhenExtendedGroupMasterHasNoGroupId() {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));
        final Map<UUID, UUID> groupAndMasterBefore = new HashMap<>(hearingAggregate.getGroupAndMaster());

        hearingAggregate.apply(extendedWith(initiateHearingCommand.getHearing().getId(), groupCase(null, Boolean.TRUE)));

        assertThat(hearingAggregate.getGroupAndMaster(), is(groupAndMasterBefore));
    }

    private static ProsecutionCase groupCase(final UUID groupId, final Boolean isGroupMaster) {
        final ProsecutionCase template = standardInitiateHearingTemplate().getHearing().getProsecutionCases().get(0);
        return ProsecutionCase.prosecutionCase()
                .withValuesFrom(template)
                .withGroupId(groupId)
                .withIsGroupMember(Boolean.TRUE)
                .withIsGroupMaster(isGroupMaster)
                .build();
    }

    private static HearingExtended extendedWith(final UUID hearingId, final ProsecutionCase prosecutionCase) {
        return new HearingExtended(hearingId, emptyList(), null, null, null, new ArrayList<>(singletonList(prosecutionCase)), emptyList());
    }

    @Test
    void shouldRejectUpdateHearingDetailsWhenHearingNotFound(){
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final UUID hearingId = randomUUID();

        final Stream<Object> stream = hearingAggregate.updateHearingDetails(hearingId,
                null, null, null, "reportingRestrictionReason", null, emptyList(), emptyList());
        final List<Object> objectList = stream.toList();
        final HearingChangeIgnored hearingChangeIgnored = (HearingChangeIgnored) objectList.get(0);
        assertThat(hearingChangeIgnored.getHearingId(), is(hearingId));
    }

    @Test
    void shouldReturnResultAmendmentsCancelledV2WhenResetHearingIsTrue(){
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final UUID hearingId = randomUUID();
        final UUID userId = randomUUID();
        final LocalDate hearingDay = LocalDate.now();
        Map<UUID, Target2> existingTargets = new HashMap<>();

        final Target2 previousTarget = target2().withTargetId(randomUUID())
                .withDefendantId(randomUUID())
                .withHearingId(randomUUID())
                .withResultLines(new ArrayList<>())
                .withOffenceId(randomUUID())
                .build();

        existingTargets.put(randomUUID(), previousTarget);

        HearingAggregateMomento hearingAggregateMomento = mock(HearingAggregateMomento.class);
        ReflectionUtil.setField(hearingAggregate, "momento", hearingAggregateMomento);
        when(hearingAggregateMomento.getSharedTargets()).thenReturn(existingTargets);

        final Stream<Object> objectStream = hearingAggregate.cancelAmendmentsSincePreviousShare(hearingId, userId, true, hearingDay);
        final ResultAmendmentsCancelledV2 resultAmendmentsCancelledV2 = (ResultAmendmentsCancelledV2) objectStream.collect(toList()).get(0);
        assertThat(resultAmendmentsCancelledV2.getHearingId(), is(hearingId));
        assertThat(resultAmendmentsCancelledV2.getUserId(), is(userId));
        assertThat(resultAmendmentsCancelledV2.getLatestSharedTargets().size(), is(1));
    }

    @Test
    void shouldReturnResultAmendmentsCancelledV2WhenItIsSameUserWhoIsAmendingSharedHearing(){
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final UUID hearingId = randomUUID();
        final UUID userId = randomUUID();
        final LocalDate hearingDay = LocalDate.now();
        Map<UUID, Target2> existingTargets = new HashMap<>();

        final Target2 previousTarget = target2().withTargetId(randomUUID())
                .withDefendantId(randomUUID())
                .withHearingId(randomUUID())
                .withResultLines(new ArrayList<>())
                .withOffenceId(randomUUID())
                .build();

        existingTargets.put(randomUUID(), previousTarget);

        HearingAggregateMomento hearingAggregateMomento = mock(HearingAggregateMomento.class);
        ReflectionUtil.setField(hearingAggregate, "momento", hearingAggregateMomento);
        ReflectionUtil.setField(hearingAggregate, "amendingSharedHearingUserId", userId);
        ReflectionUtil.setField(hearingAggregate, "hearingState", SHARED_AMEND_LOCKED_ADMIN_ERROR);
        when(hearingAggregateMomento.getSharedTargets()).thenReturn(existingTargets);

        final Stream<Object> objectStream = hearingAggregate.cancelAmendmentsSincePreviousShare(hearingId, userId, false, hearingDay);
        final ResultAmendmentsCancelledV2 resultAmendmentsCancelledV2 = (ResultAmendmentsCancelledV2) objectStream.collect(toList()).get(0);
        assertThat(resultAmendmentsCancelledV2.getHearingId(), is(hearingId));
        assertThat(resultAmendmentsCancelledV2.getUserId(), is(userId));
        assertThat(resultAmendmentsCancelledV2.getLatestSharedTargets().size(), is(1));
    }

    @Test
    void shouldUnlockHearing(){
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final UUID hearingId = randomUUID();
        final UUID userId = randomUUID();
        final LocalDate hearingDay = LocalDate.now();

        Map<UUID, Target2> existingTargets = new HashMap<>();

        final Target2 previousTarget = target2().withTargetId(randomUUID())
                .withDefendantId(randomUUID())
                .withHearingId(randomUUID())
                .withResultLines(new ArrayList<>())
                .withOffenceId(randomUUID())
                .build();

        existingTargets.put(randomUUID(), previousTarget);

        HearingAggregateMomento hearingAggregateMomento = mock(HearingAggregateMomento.class);
        ReflectionUtil.setField(hearingAggregate, "momento", hearingAggregateMomento);
        ReflectionUtil.setField(hearingAggregate, "amendingSharedHearingUserId", randomUUID());
        ReflectionUtil.setField(hearingAggregate, "hearingState", SHARED_AMEND_LOCKED_ADMIN_ERROR);
        when(hearingAggregateMomento.getSharedTargets()).thenReturn(existingTargets);

        final Stream<Object> objectStream = hearingAggregate.unlockHearing(hearingId, hearingDay, userId);
        final List<Object> objList = objectStream.toList();

        final HearingUnlocked hearingUnlocked = (HearingUnlocked) objList.get(0);
        assertThat(hearingUnlocked.getHearingId(), is(hearingId));
        assertThat(hearingUnlocked.getUserId(), is(userId));

        final ResultAmendmentsCancelledV2 resultAmendmentsCancelledV2 = (ResultAmendmentsCancelledV2) objList.get(1);
        assertThat(resultAmendmentsCancelledV2.getHearingId(), is(hearingId));
        assertThat(resultAmendmentsCancelledV2.getUserId(), is(userId));
        assertThat(resultAmendmentsCancelledV2.getLatestSharedTargets().size(), is(1));
    }

    @Test
    void shouldReturnHearingLockedByOtherUserWhenSavingDraftResults() {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        hearingAggregate.apply(new HearingInitiated(hearing));
        ReflectionUtil.setField(hearingAggregate, "hearingState", SHARED_AMEND_LOCKED_ADMIN_ERROR);
        final UUID defendantId = randomUUID();
        final UUID offenceId = randomUUID();
        final UUID hearingId = randomUUID();
        final Target target = target().withTargetId(randomUUID())
                .withDefendantId(defendantId)
                .withHearingId(hearingId)
                .withResultLines(new ArrayList<>())
                .withOffenceId(offenceId)
                .build();
        final Target invalidTarget = target().withTargetId(randomUUID())
                .withHearingId(hearingId)
                .withResultLines(new ArrayList<>())
                .withOffenceId(randomUUID())
                .build();
        final List<Target> targetList = new ArrayList<>();
        targetList.add(target);
        targetList.add(invalidTarget);
        final Stream<Object> eventStream = hearingAggregate.saveAllDraftResults(targetList, randomUUID());
        final List<Object> eventList = eventStream.collect(toList());
        final HearingLockedByOtherUser hearingLockedByOtherUser = (HearingLockedByOtherUser) eventList.get(0);
        assertThat(hearingLockedByOtherUser.getHearingId(), is(hearingId));
    }

    @Test
    void shouldReturnHearingLockedWhenSavingDraftResults() {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        hearingAggregate.apply(new HearingInitiated(hearing));
        ReflectionUtil.setField(hearingAggregate, "hearingState", APPROVAL_REQUESTED);
        final UUID defendantId = randomUUID();
        final UUID offenceId = randomUUID();
        final UUID hearingId = randomUUID();
        final Target target = target().withTargetId(randomUUID())
                .withDefendantId(defendantId)
                .withHearingId(hearingId)
                .withResultLines(new ArrayList<>())
                .withOffenceId(offenceId)
                .build();
        final Target invalidTarget = target().withTargetId(randomUUID())
                .withHearingId(hearingId)
                .withResultLines(new ArrayList<>())
                .withOffenceId(randomUUID())
                .build();
        final List<Target> targetList = new ArrayList<>();
        targetList.add(target);
        targetList.add(invalidTarget);
        final Stream<Object> eventStream = hearingAggregate.saveAllDraftResults(targetList, randomUUID());
        final List<Object> eventList = eventStream.collect(toList());
        final HearingLocked hearingLocked = (HearingLocked) eventList.get(0);
        assertThat(hearingLocked.getHearingId(), is(hearingId));
    }

    @Test
    void shouldReturnHearingLockedWhenSavingDraftResultsV2WithHearingStateApprovalRequested() {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        final Integer version = 1;
        hearingAggregate.apply(new HearingInitiated(hearing));
        ReflectionUtil.setField(hearingAggregate, "hearingState", APPROVAL_REQUESTED);
        final UUID hearingId = randomUUID();
        final UUID userId = randomUUID();
        final Stream<Object> eventStream = hearingAggregate.saveDraftResultV2(userId, null, hearingId, LocalDate.now(), version, emptyMap(), null);
        final List<Object> eventList = eventStream.collect(toList());
        final ManageResultsFailed manageResultsFailed = (ManageResultsFailed) eventList.get(0);
        assertThat(manageResultsFailed.getHearingId(), is(hearingId));
    }

    @Test
    void shouldReturnHearingLockedByOtherUserWhenSavingDraftResultsV2WithIsSharedHearingBeingAmended() {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        final Integer version = 1;
        hearingAggregate.apply(new HearingInitiated(hearing));
        ReflectionUtil.setField(hearingAggregate, "hearingState", SHARED_AMEND_LOCKED_ADMIN_ERROR);
        ReflectionUtil.setField(hearingAggregate, "amendingSharedHearingUserId", randomUUID());
        final UUID hearingId = randomUUID();
        final UUID userId = randomUUID();
        final Stream<Object> eventStream = hearingAggregate.saveDraftResultV2(userId, null, hearingId, LocalDate.now(), version, emptyMap(), null);
        final List<Object> eventList = eventStream.toList();
        final ManageResultsFailed manageResultsFailed = (ManageResultsFailed) eventList.get(0);
        assertThat(manageResultsFailed.getHearingId(), is(hearingId));
    }

    @Test
    void shouldReturnDraftResultSavedV2WhenSavingDraftResultsV2() {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        final Integer version = 1;
        hearingAggregate.apply(new HearingInitiated(hearing));
        final UUID hearingId = randomUUID();
        final UUID userId = randomUUID();
        final Stream<Object> eventStream = hearingAggregate.saveDraftResultV2(userId, null, hearingId, LocalDate.now(), version, emptyMap(), null);
        final List<Object> eventList = eventStream.collect(toList());
        final DraftResultSavedV2 draftResultSavedV2 = (DraftResultSavedV2) eventList.get(0);
        assertThat(draftResultSavedV2.getHearingId(), is(hearingId));
    }

    // ── D1 ────────────────────────────────────────────────────────────────────
    // Week-commencing booking on a draft line; clerk removes the line on the
    // next save.  The aggregate must emit ReleaseProvisionalHearingSlots so the
    // unconfirmed hold is given back to courtscheduler.
    @Test
    void shouldReleaseBookingWhenWcLineIsDroppedFromDraft() {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final Hearing hearing = standardInitiateHearingTemplate().getHearing();
        final UUID hearingId = hearing.getId();
        final LocalDate hearingDay = LocalDate.now();
        final UUID userId = randomUUID();
        final String bookingId = randomUUID().toString();
        hearingAggregate.apply(new HearingInitiated(hearing));

        // First save: NHCCS line carrying the week-commencing bookingReference.
        hearingAggregate.saveDraftResultV2(userId, buildDraftWithBooking(randomUUID().toString(), bookingId),
                hearingId, hearingDay, 1, emptyMap(), null)
                .collect(toList()); // consume to apply DraftResultSavedV2 → state updated

        // Second save: no draft (line dropped) → bookingId disappears from tracked references.
        final List<Object> events = hearingAggregate
                .saveDraftResultV2(userId, null, hearingId, hearingDay, 2, emptyMap(), null)
                .collect(toList());

        final List<ReleaseProvisionalHearingSlots> released = events.stream()
                .filter(ReleaseProvisionalHearingSlots.class::isInstance)
                .map(ReleaseProvisionalHearingSlots.class::cast)
                .collect(toList());
        assertThat(released, hasSize(1));
        assertThat(released.get(0).getHearingId(), is(hearingId));
        assertThat(released.get(0).getBookingIds(), hasItem(bookingId));
        assertThat(released.get(0).getReason(), is(DROPPED_FROM_DRAFT));
    }

    // ── D2 ────────────────────────────────────────────────────────────────────
    // Clerk switches an NHCCS line from fixed-date to week-commencing (or vice
    // versa) but keeps the same bookingId.  The hold must NOT be released because
    // the booking is still in use; only the prompt type changed.
    @Test
    void shouldNotReleaseBookingWhenSameBookingIdRetainedAcrossDateTypeChange() {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final Hearing hearing = standardInitiateHearingTemplate().getHearing();
        final UUID hearingId = hearing.getId();
        final LocalDate hearingDay = LocalDate.now();
        final UUID userId = randomUUID();
        final String bookingId = randomUUID().toString();
        hearingAggregate.apply(new HearingInitiated(hearing));

        // First save: fixed-date line with bookingReference.
        hearingAggregate.saveDraftResultV2(userId, buildDraftWithBooking(randomUUID().toString(), bookingId),
                hearingId, hearingDay, 1, emptyMap(), null)
                .collect(toList());

        // Second save: week-commencing line with the identical bookingId.
        final List<Object> events = hearingAggregate
                .saveDraftResultV2(userId, buildDraftWithBooking(randomUUID().toString(), bookingId),
                        hearingId, hearingDay, 2, emptyMap(), null)
                .collect(toList());

        assertThat(events.stream().anyMatch(ReleaseProvisionalHearingSlots.class::isInstance), is(false));
    }

    // ── D3 ────────────────────────────────────────────────────────────────────
    // Two offence lines share one bookingId (copied result).  Removing one line
    // must NOT release the hold because the other line still carries the reference.
    @Test
    void shouldNotReleaseBookingWhenRemovedFromOneOffenceButAnotherStillCarriesIt() {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final Hearing hearing = standardInitiateHearingTemplate().getHearing();
        final UUID hearingId = hearing.getId();
        final LocalDate hearingDay = LocalDate.now();
        final UUID userId = randomUUID();
        final String bookingId = randomUUID().toString();
        hearingAggregate.apply(new HearingInitiated(hearing));

        // First save: two offence lines both referencing the same bookingId.
        final JsonObject draftWithTwoLines = createObjectBuilder()
                .add("resultLines", createArrayBuilder()
                        .add(buildLineWithBooking(randomUUID().toString(), bookingId))
                        .add(buildLineWithBooking(randomUUID().toString(), bookingId))
                        .build())
                .build();
        hearingAggregate.saveDraftResultV2(userId, draftWithTwoLines, hearingId, hearingDay, 1, emptyMap(), null)
                .collect(toList());

        // Second save: first offence dropped; second offence still holds the bookingId.
        final List<Object> events = hearingAggregate
                .saveDraftResultV2(userId, buildDraftWithBooking(randomUUID().toString(), bookingId),
                        hearingId, hearingDay, 2, emptyMap(), null)
                .collect(toList());

        assertThat(events.stream().anyMatch(ReleaseProvisionalHearingSlots.class::isInstance), is(false));
    }

    @Test
    public void shouldReturnErrorEventWhenSavingDraftResultsV2WithAllOffencesAlreadySharedAndHearingInSharedState() {

        final UUID caseId = randomUUID();
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        final LocalDate hearingDay = hearing.getHearingDays().get(0).getSittingDay().toLocalDate();
        final UUID defendantId = randomUUID();
        final UUID offence1Id = randomUUID();
        final Offence offence1 = Offence.offence().withId(offence1Id).build();
        final UUID offence2Id = randomUUID();
        final Offence offence2 = Offence.offence().withId(offence2Id).build();
        ofNullable(hearing.getProsecutionCases().stream()).orElseGet(Stream::empty)
                .forEach(prosecutionCase -> prosecutionCase.getDefendants().forEach(defendant -> {
                    defendant.getOffences().add(offence1);
                    defendant.getOffences().add(offence2);
                }));
        final UUID userId = randomUUID();
        final Integer version = 1;

        hearingAggregate.apply(new HearingInitiated(hearing));

        final Target2 target1 = target2().withTargetId(randomUUID())
                .withDefendantId(defendantId)
                .withOffenceId(offence1Id)
                .withCaseId(caseId)
                .withHearingId(hearing.getId())
                .withHearingDay(hearingDay)
                .withResultLines(asList(ResultLine2.resultLine2()
                        .withResultLineId(randomUUID())
                        .withDefendantId(defendantId)
                        .withCaseId(caseId)
                        .withLevel(Level.OFFENCE)
                        .withOffenceId(offence1Id)
                        .withNonStandaloneAncillaryResult(false)
                        .withCategory("I")
                        .build()))
                .build();
        hearingAggregate.apply(ResultsSharedV3.builder()
                .withNewAmendmentResults(asList(new NewAmendmentResult(randomUUID(), ZonedDateTime.now())))
                .withTargets(asList(target1))
                .withHearingDay(hearingDay)
                .withHearing(hearing)
                .build());

        final UUID hearingId = hearing.getId();
        final JsonObject draftResultsPayload = createObjectBuilder().add("resultLines", createArrayBuilder()
                .add(createObjectBuilder().add("offenceId", offence1Id.toString()).build())
                .add(createObjectBuilder().add("offenceId", offence2Id.toString()).build())
                .build()
        ).build();

        final Map<UUID, JsonObject> resultLineMap = Map.of(randomUUID(), createObjectBuilder().add("offenceId", offence1Id.toString()).build(),
                randomUUID(), createObjectBuilder().add("offenceId", offence2Id.toString()).build());

        //save draft results for both offences - ALLOWED
        final Stream<Object> eventStream = hearingAggregate.saveDraftResultV2(userId, draftResultsPayload, hearingId, hearingDay, version, resultLineMap, null);
        final List<Object> eventList = eventStream.toList();
        final DraftResultSavedV2 draftResultSavedV2 = (DraftResultSavedV2) eventList.get(0);
        assertThat(draftResultSavedV2.getHearingId(), is(hearingId));

        final Target2 target2 = target2().withTargetId(randomUUID())
                .withDefendantId(defendantId)
                .withOffenceId(offence2Id)
                .withCaseId(caseId)
                .withHearingId(hearing.getId())
                .withHearingDay(hearingDay)
                .withResultLines(asList(ResultLine2.resultLine2()
                        .withResultLineId(randomUUID())
                        .withDefendantId(defendantId)
                        .withCaseId(caseId)
                        .withLevel(Level.OFFENCE)
                        .withOffenceId(offence2Id)
                        .withNonStandaloneAncillaryResult(false)
                        .withCategory("I")
                        .build()))
                .build();
        //all offences shared
        hearingAggregate.apply(ResultsSharedV3.builder()
                .withNewAmendmentResults(asList(new NewAmendmentResult(randomUUID(), ZonedDateTime.now())))
                .withTargets(asList(target1, target2))
                .withHearingDay(hearingDay)
                .withHearing(hearing)
                .build());

        //save draft results for both offences - NOT ALLOWED
        final ManageResultsFailed manageResultsFailed = (ManageResultsFailed) hearingAggregate.saveDraftResultV2(userId, draftResultsPayload, hearingId, hearingDay, version + 1, resultLineMap, null)
                .toList().get(0);
        assertEquals(hearing.getId(), manageResultsFailed.getHearingId());
        assertEquals(SHARED, manageResultsFailed.getHearingState());
        assertEquals(ResultsError.ErrorType.STATE, manageResultsFailed.getResultsError().getType());
        assertEquals("201", manageResultsFailed.getResultsError().getCode());
    }

    @Test
    public void shouldAllowOffenceSaveDraftResultsAfterApplicationResulted() {

        final UUID caseId = randomUUID();
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        final LocalDate hearingDay = hearing.getHearingDays().get(0).getSittingDay().toLocalDate();
        final UUID defendantId = randomUUID();
        final UUID offence1Id = randomUUID();
        final Offence offence1 = Offence.offence().withId(offence1Id).build();
        final UUID offence2Id = randomUUID();
        final Offence offence2 = Offence.offence().withId(offence2Id).build();
        ofNullable(hearing.getProsecutionCases().stream()).orElseGet(Stream::empty)
                .forEach(prosecutionCase -> prosecutionCase.getDefendants().forEach(defendant -> {
                    defendant.getOffences().add(offence1);
                    defendant.getOffences().add(offence2);
                }));
        final UUID userId = randomUUID();
        final Integer version = 1;

        hearingAggregate.apply(new HearingInitiated(hearing));

        final java.util.UUID applicationId = randomUUID();

        final Target2 target1 = target2().withTargetId(randomUUID())
                .withDefendantId(defendantId)
                .withApplicationId(applicationId)
                .withCaseId(caseId)
                .withHearingId(hearing.getId())
                .withHearingDay(hearingDay)
                .withResultLines(asList(ResultLine2.resultLine2()
                        .withResultLineId(randomUUID())
                        .withDefendantId(defendantId)
                        .withCaseId(caseId)
                        .withLevel(Level.OFFENCE)
                        .withApplicationId(applicationId)
                        .withNonStandaloneAncillaryResult(false)
                        .withCategory("F")
                        .build()))
                .build();
        hearingAggregate.apply(ResultsSharedV3.builder()
                .withNewAmendmentResults(asList(new NewAmendmentResult(randomUUID(), ZonedDateTime.now())))
                .withTargets(asList(target1))
                .withHearingDay(hearingDay)
                .withHearing(hearing)
                .build());

        final UUID hearingId = hearing.getId();
        final JsonObject draftResultsPayload = createObjectBuilder().add("resultLines", createArrayBuilder()
                .add(createObjectBuilder().add("applicationId", applicationId.toString()).build())
                .add(createObjectBuilder().add("offenceId", offence1Id.toString()).build())
                .build()
        ).build();

        final Map<UUID, JsonObject> resultLineMap = Map.of(randomUUID(), createObjectBuilder().add("applicationId", applicationId.toString()).build(),
                randomUUID(), createObjectBuilder().add("offenceId", offence1Id.toString()).build());

        final Stream<Object> eventStream = hearingAggregate.saveDraftResultV2(userId, draftResultsPayload, hearingId, hearingDay, version, resultLineMap, null);
        final List<Object> eventList = eventStream.toList();
        final DraftResultSavedV2 draftResultSavedV2 = (DraftResultSavedV2) eventList.get(0);
        assertThat(draftResultSavedV2.getHearingId(), is(hearingId));
    }
    @Test
    public void givenHearingWithApplicationAndClonedOffences_whenOffencesAreAlreadyShared_whenApplicationIsSharedAfterShouldGetResultsSharedV3Event() {

        final UUID caseId = randomUUID();
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        final LocalDate hearingDay = hearing.getHearingDays().get(0).getSittingDay().toLocalDate();
        final UUID defendantId = randomUUID();
        final java.util.UUID applicationId = randomUUID();
        final UUID offence1Id = randomUUID();
        final Offence offence1 = Offence.offence().withId(offence1Id).build();
        final UUID offence2Id = randomUUID();
        final Offence offence2 = Offence.offence().withId(offence2Id).build();
        ofNullable(hearing.getProsecutionCases().stream()).orElseGet(Stream::empty)
                .forEach(prosecutionCase -> prosecutionCase.getDefendants().forEach(defendant -> {
                    defendant.getOffences().add(offence1);
                    defendant.getOffences().add(offence2);
                }));
        final UUID userId = randomUUID();

        hearingAggregate.apply(new HearingInitiated(hearing));

        final Target2 target1 = target2().withTargetId(randomUUID())
                .withDefendantId(defendantId)
                .withApplicationId(applicationId)
                .withOffenceId(offence1Id)
                .withCaseId(caseId)
                .withHearingId(hearing.getId())
                .withHearingDay(hearingDay)
                .withResultLines(List.of(ResultLine2.resultLine2()
                        .withResultLineId(randomUUID())
                        .withDefendantId(defendantId)
                        .withCaseId(caseId)
                        .withLevel(Level.OFFENCE)
                        .withApplicationId(applicationId)
                        .withNonStandaloneAncillaryResult(false)
                        .withCategory("F")
                        .withApplicationId(applicationId).withOffenceId(offence1Id).build()))
                .build();
        final Target2 target2 = target2().withTargetId(randomUUID())
                .withDefendantId(defendantId)
                .withApplicationId(applicationId)
                .withOffenceId(offence2Id)
                .withCaseId(caseId)
                .withHearingId(hearing.getId())
                .withHearingDay(hearingDay)
                .withResultLines(List.of(ResultLine2.resultLine2()
                        .withResultLineId(randomUUID())
                        .withDefendantId(defendantId)
                        .withCaseId(caseId)
                        .withLevel(Level.OFFENCE)
                        .withApplicationId(applicationId)
                        .withNonStandaloneAncillaryResult(false)
                        .withCategory("F")
                        .withApplicationId(applicationId).withOffenceId(offence2Id).build()))
                .build();
        hearingAggregate.apply(ResultsSharedV3.builder()
                .withNewAmendmentResults(asList(new NewAmendmentResult(randomUUID(), ZonedDateTime.now())))
                .withTargets(asList(target1, target2))
                .withHearingDay(hearingDay)
                .withHearing(hearing)
                .build());
        hearingAggregate.apply(new HearingAmended(hearing.getId(), userId, SHARED_AMEND_LOCKED_ADMIN_ERROR));
        hearingAggregate.apply(new DraftResultSavedV2(hearing.getId(), hearingDay, createObjectBuilder().build(), userId, 3));
        hearingAggregate.apply(new ResultAmendmentsValidated(hearing.getId(), userId, ZonedDateTime.now()));

        assertThat(hearingAggregate.getHearingDaySharedOffencesMap().get(hearingDay).size(), is(2));
        assertThat(hearingAggregate.getHearingDaySharedApplicationsMap().get(hearingDay), is(nullValue()));

        final SharedResultsCommandResultLineV2 resultLine1 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withLevel(OFFENCE)
                .withApplicationIds(applicationId)
                .withOffenceId(offence1Id)
                .withPrompts(emptyList())
                .withResultLineId(randomUUID())
                .withResultDefinitionId(randomUUID())
                .build();
        final SharedResultsCommandResultLineV2 resultLine2 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withApplicationIds(applicationId)
                .withOffenceId(offence2Id)
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(randomUUID())
                .withResultDefinitionId(randomUUID())
                .build();
        final SharedResultsCommandResultLineV2 resultLine3 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withApplicationIds(applicationId)
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(randomUUID())
                .withResultDefinitionId(randomUUID())
                .build();

        final List<SharedResultsCommandResultLineV2> resultLines = Arrays.asList(resultLine1, resultLine2, resultLine3);
        final YouthCourt youthCourt = YouthCourt.youthCourt()
                .withYouthCourtId(randomUUID())
                .build();
        final DelegatedPowers courtClerk = DelegatedPowers.delegatedPowers().withFirstName(STRING.next())
                .withLastName(STRING.next())
                .withUserId(randomUUID())
                .build();

        final Stream<Object> eventStreams = hearingAggregate.shareResultForDay(hearing.getId(), courtClerk, ZonedDateTime.now(), resultLines, emptyList(), HearingState.SHARED, youthCourt, hearingDay, USER_ID, 3);
        final List<Object> eventList = eventStreams.toList();
        final ResultsSharedSuccess resultsSharedSuccess = (ResultsSharedSuccess) eventList.get(0);
        assertThat(resultsSharedSuccess.getHearingId(), is(hearing.getId()));
        assertThat(hearingAggregate.getHearingDaySharedOffencesMap().get(hearingDay).size(), is(2));
        assertThat(hearingAggregate.getHearingDaySharedApplicationsMap().get(hearingDay).size(), is(1));
    }

    @Test
    void shouldReturnHearingLockedWhenSaveDraftResultForHearingDay() {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        hearingAggregate.apply(new HearingInitiated(hearing));
        ReflectionUtil.setField(hearingAggregate, "hearingState", APPROVAL_REQUESTED);
        final UUID defendantId = randomUUID();
        final UUID offenceId = randomUUID();
        final UUID hearingId = randomUUID();
        final UUID userId = randomUUID();
        final Target target = target().withTargetId(randomUUID())
                .withDefendantId(defendantId)
                .withHearingId(hearingId)
                .withResultLines(new ArrayList<>())
                .withOffenceId(offenceId)
                .build();
        final Stream<Object> eventStream = hearingAggregate.saveDraftResultForHearingDay(userId, target);
        final List<Object> eventList = eventStream.collect(toList());
        final HearingLocked hearingLocked = (HearingLocked) eventList.get(0);
        assertThat(hearingLocked.getHearingId(), is(hearingId));
    }

    @Test
    void shouldReturnHearingLockedByOtherUserWhenSaveDraftResultForHearingDay() {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        hearingAggregate.apply(new HearingInitiated(hearing));
        ReflectionUtil.setField(hearingAggregate, "hearingState", SHARED_AMEND_LOCKED_ADMIN_ERROR);
        ReflectionUtil.setField(hearingAggregate, "amendingSharedHearingUserId", randomUUID());
        final UUID defendantId = randomUUID();
        final UUID offenceId = randomUUID();
        final UUID hearingId = randomUUID();
        final UUID userId = randomUUID();
        final Target target = target().withTargetId(randomUUID())
                .withDefendantId(defendantId)
                .withHearingId(hearingId)
                .withResultLines(new ArrayList<>())
                .withOffenceId(offenceId)
                .build();
        final Stream<Object> eventStream = hearingAggregate.saveDraftResultForHearingDay(userId, target);
        final List<Object> eventList = eventStream.collect(toList());
        final HearingLockedByOtherUser hearingLockedByOtherUser = (HearingLockedByOtherUser) eventList.get(0);
        assertThat(hearingLockedByOtherUser.getHearingId(), is(hearingId));
    }

    @Test
    void shouldSetTrialType(){
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final UUID hearingId = randomUUID();
        final Stream<Object> objectStream = hearingAggregate.setTrialType(new HearingEffectiveTrial(hearingId, false));
        final HearingEffectiveTrial hearingEffectiveTrial = (HearingEffectiveTrial) objectStream.collect(toList()).get(0);
        assertThat(hearingEffectiveTrial.getHearingId(), is(hearingId));
        assertThat(hearingEffectiveTrial.getIsEffectiveTrial(), is(false));
    }

    @Test
    void shouldReturnEmptyStreamWhenHearingStateIsShared(){
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final UUID hearingId = randomUUID();
        ReflectionUtil.setField(hearingAggregate, "hearingState", SHARED);
        final Stream<Object> objectStream = hearingAggregate.updateApplicationDefendantsForHearing(hearingId, null);
        checkHearingEventIgnored(objectStream.toList());
    }

    @Test
    void shouldCancelHearingDays(){
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final UUID hearingId = randomUUID();
        ReflectionUtil.setField(hearingAggregate, "hearingState", SHARED);
        final Stream<Object> objectStream = hearingAggregate.cancelHearingDays(hearingId, Collections.emptyList());
        assertThat(objectStream.collect(toList()).size(), is(1));
    }

    @Test
    void shouldUserAddedToJudiciary() {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final UUID judiciaryId = randomUUID();
        final String emailId = "abc@cde.com";
        final UUID cpUserId = randomUUID();
        final UUID hearingId = randomUUID();
        final UUID id = randomUUID();

        final Stream<Object> objectStream = hearingAggregate.userAddedToJudiciary(
                judiciaryId,
                emailId,
                cpUserId,
                hearingId,
                id);
        assertThat(((HearingUserAddedToJudiciary) objectStream.collect(toList()).get(0)).getHearingId(), is(hearingId));
    }

    @Test
    void shouldReturnEventReusableInfoSaved(){
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final UUID hearingId = randomUUID();
        final Stream<Object> objectStream = hearingAggregate.saveReusableInfo(hearingId, Collections.emptyList(), Collections.emptyList());
        assertThat(((ReusableInfoSaved) objectStream.collect(toList()).get(0)).getHearingId(), is(hearingId));
    }

    @Test
    void shouldReturnEventDefendantsInYouthCourtUpdated(){
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final UUID hearingId = randomUUID();
        HearingAggregateMomento hearingAggregateMomento = mock(HearingAggregateMomento.class);
        ReflectionUtil.setField(hearingAggregate, "momento", hearingAggregateMomento);
        when(hearingAggregateMomento.getHearing()).thenReturn(new Hearing.Builder().withId(hearingId).build());
        final Stream<Object> objectStream = hearingAggregate.receiveDefendantsPartOfYouthCourtHearing(Arrays.asList(randomUUID(), randomUUID()));
        assertThat(((DefendantsInYouthCourtUpdated)objectStream.collect(toList()).get(0)).getHearingId(), is(hearingId));
    }

    @Test
    void shouldReturnEventWitnessAddedToHearing(){
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final UUID hearingId = randomUUID();
        HearingAggregateMomento hearingAggregateMomento = mock(HearingAggregateMomento.class);
        ReflectionUtil.setField(hearingAggregate, "momento", hearingAggregateMomento);
        when(hearingAggregateMomento.getHearing()).thenReturn(new Hearing.Builder().withId(hearingId).build());
        final Stream<Object> objectStream = hearingAggregate.addWitnessToHearing(hearingId, "Test witness");
        final Object event = objectStream.collect(toList()).get(0);
        assertThat(((WitnessAddedToHearing) event).getHearingId(), is(hearingId));
        assertThat(((WitnessAddedToHearing) event).getWitness(), is("Test witness"));
    }

    @Test
    void ShouldRemoveDefenceCounselsOnOffencesRemovedFromExistingHearing() {
        UUID prosecutionCaseId = randomUUID();
        UUID defendantId1 = randomUUID();
        UUID defendantId2 = randomUUID();
        UUID offenceId1 = randomUUID();
        UUID offenceId2 = randomUUID();
        UUID defenceCounselId1 = randomUUID();
        UUID defenceCounselId2 = randomUUID();

        Offence offence1 = Offence.offence().withId(offenceId1).build();
        Offence offence2 = Offence.offence().withId(offenceId2).build();
        Defendant defendant1 = Defendant.defendant().withId(defendantId1).withOffences(singletonList(offence1)).build();
        Defendant defendant2 = Defendant.defendant().withId(defendantId2).withOffences(singletonList(offence2)).build();

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        hearing.setHasSharedResults(Boolean.FALSE);

        ProsecutionCase prosecutionCase = ProsecutionCase.prosecutionCase()
                .withId(prosecutionCaseId)
                .withDefendants(Arrays.asList(defendant1, defendant2))
                .build();
        hearing.setProsecutionCases(singletonList(prosecutionCase));

        List<UUID> defendantForDefenceCounsel1 = new ArrayList<>();
        defendantForDefenceCounsel1.add(defendantId1);
        List<UUID> defendantForDefenceCounsel2 = new ArrayList<>();
        defendantForDefenceCounsel2.add(defendantId2);
        DefenceCounsel defenceCounsel1 = getDefenceCounsel(defendantForDefenceCounsel1, defenceCounselId1);
        DefenceCounsel defenceCounsel2 = getDefenceCounsel(defendantForDefenceCounsel2, defenceCounselId2);

        List<DefenceCounsel> defenceCounsels = new ArrayList<>();
        defenceCounsels.add(defenceCounsel1);
        defenceCounsels.add(defenceCounsel2);
        hearing.setDefenceCounsels(defenceCounsels);

        hearingAggregate.apply(new HearingInitiated(hearing));

        assertThat(hearing.getDefenceCounsels(), hasSize(2));
        // Offence removed from hearing
        hearingAggregate.apply(new OffencesRemovedFromExistingHearing(hearing.getId(), emptyList(), singletonList(defendantId1),
                singletonList(offenceId1), HEARING));

        assertThat(hearing.getDefenceCounsels(), hasSize(1));
        assertThat(hearing.getDefenceCounsels().get(0).getId(), is(defenceCounselId2));
        assertThat(hearing.getDefenceCounsels().get(0).getDefendants().get(0), is(defendantId2));
    }

    @Test
    void ShouldRemoveDefendantFromDefenceCounselsOnOffencesRemovedFromExistingHearing() {
        UUID prosecutionCaseId = randomUUID();
        UUID defendantId1 = randomUUID();
        UUID defendantId2 = randomUUID();
        UUID defendantId3 = randomUUID();
        UUID offenceId1 = randomUUID();
        UUID offenceId2 = randomUUID();
        UUID offenceId3 = randomUUID();
        UUID defenceCounselId1 = randomUUID();
        UUID defenceCounselId2 = randomUUID();

        Offence offence1 = Offence.offence().withId(offenceId1).build();
        Offence offence2 = Offence.offence().withId(offenceId2).build();
        Offence offence3 = Offence.offence().withId(offenceId3).build();
        Defendant defendant1 = Defendant.defendant().withId(defendantId1).withOffences(singletonList(offence1)).build();
        Defendant defendant2 = Defendant.defendant().withId(defendantId3).withOffences(singletonList(offence2)).build();
        Defendant defendant3 = Defendant.defendant().withId(defendantId2).withOffences(singletonList(offence3)).build();

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        hearing.setHasSharedResults(Boolean.FALSE);

        ProsecutionCase prosecutionCase = ProsecutionCase.prosecutionCase()
                .withId(prosecutionCaseId)
                .withDefendants(Arrays.asList(defendant1, defendant2, defendant3))
                .build();
        hearing.setProsecutionCases(singletonList(prosecutionCase));
        List<UUID> defendantForDefenceCounsel1 = new ArrayList<>();
        defendantForDefenceCounsel1.add(defendantId1);
        defendantForDefenceCounsel1.add(defendantId3);
        List<UUID> defendantForDefenceCounsel2 = new ArrayList<>();
        defendantForDefenceCounsel2.add(defendantId2);
        DefenceCounsel defenceCounsel1 = getDefenceCounsel(defendantForDefenceCounsel1, defenceCounselId1);
        DefenceCounsel defenceCounsel2 = getDefenceCounsel(defendantForDefenceCounsel2, defenceCounselId2);

        List<DefenceCounsel> defenceCounsels = new ArrayList<>();
        defenceCounsels.add(defenceCounsel1);
        defenceCounsels.add(defenceCounsel2);
        hearing.setDefenceCounsels(defenceCounsels);

        hearingAggregate.apply(new HearingInitiated(hearing));

        assertThat(hearing.getDefenceCounsels(), hasSize(2));
        // Offence removed from hearing
        hearingAggregate.apply(new OffencesRemovedFromExistingHearing(hearing.getId(), emptyList(), singletonList(defendantId1),
                singletonList(offenceId1), HEARING));

        assertThat(hearing.getDefenceCounsels(), hasSize(2));
        assertThat(hearing.getDefenceCounsels().get(0).getDefendants(), hasSize(1));
        assertThat(hearing.getDefenceCounsels().get(1).getDefendants(), hasSize(1));
    }

    @Test
    void ShouldOffencesRemovedFromExistingHearingWithNoDefenceCounsels() {
        UUID prosecutionCaseId = randomUUID();
        UUID defendantId1 = randomUUID();
        UUID defendantId2 = randomUUID();
        UUID defendantId3 = randomUUID();
        UUID offenceId1 = randomUUID();
        UUID offenceId2 = randomUUID();
        UUID offenceId3 = randomUUID();

        Offence offence1 = Offence.offence().withId(offenceId1).build();
        Offence offence2 = Offence.offence().withId(offenceId2).build();
        Offence offence3 = Offence.offence().withId(offenceId3).build();
        Defendant defendant1 = Defendant.defendant().withId(defendantId1).withOffences(singletonList(offence1)).build();
        Defendant defendant2 = Defendant.defendant().withId(defendantId3).withOffences(singletonList(offence2)).build();
        Defendant defendant3 = Defendant.defendant().withId(defendantId2).withOffences(singletonList(offence3)).build();

        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final Hearing hearing = initiateHearingCommand.getHearing();
        hearing.setHasSharedResults(Boolean.FALSE);

        ProsecutionCase prosecutionCase = ProsecutionCase.prosecutionCase()
                .withId(prosecutionCaseId)
                .withDefendants(Arrays.asList(defendant1, defendant2, defendant3))
                .build();
        hearing.setProsecutionCases(singletonList(prosecutionCase));

        hearingAggregate.apply(new HearingInitiated(hearing));
        // Offence removed from hearing
        hearingAggregate.apply(new OffencesRemovedFromExistingHearing(hearing.getId(), emptyList(), singletonList(defendantId1),
                singletonList(offenceId1), HEARING));

        assertThat(hearing.getDefenceCounsels(), is(nullValue()));
    }

    @Test
    void shouldNotRaiseEventAddDefenceCounsel_WhenDefendantIsNotOnHearing() {
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplate();

        final LogEventCommand logEventCommand = LogEventCommand.builder()
                .withHearingEventId(randomUUID())
                .withHearingId(randomUUID())
                .withEventTime(PAST_ZONED_DATE_TIME.next())
                .withLastModifiedTime(PAST_ZONED_DATE_TIME.next())
                .withRecordedLabel("Hearing ended")
                .withHearingEventDefinitionId(randomUUID())
                .withAlterable(false)
                .build();
        final uk.gov.moj.cpp.hearing.eventlog.HearingEvent hearingEvent = uk.gov.moj.cpp.hearing.eventlog.HearingEvent.builder()
                .withHearingEventId(logEventCommand.getHearingEventId())
                .withEventTime(logEventCommand.getEventTime())
                .withLastModifiedTime(logEventCommand.getLastModifiedTime())
                .withRecordedLabel(logEventCommand.getRecordedLabel()).build();

        final List<UUID> defendantIds = asList(randomUUID()); // Defendant Id not on hearing

        final DefenceCounsel defenceCounsel = new DefenceCounsel(new ArrayList<>(), defendantIds,
                "Leigh", randomUUID(), "Ann", "H", "Y", "Ms", randomUUID());

        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));

        hearingAggregate.logHearingEvent(logEventCommand.getHearingId(), logEventCommand.getHearingEventDefinitionId(), logEventCommand.getAlterable(), logEventCommand.getDefenceCounselId(), hearingEvent, Arrays.asList(randomUUID()), randomUUID()).collect(Collectors.toList()).get(0);

        final List<Object> events = hearingAggregate.addDefenceCounsel(defenceCounsel, logEventCommand.getHearingId()).collect(Collectors.toList());
        assertThat(events, empty());
    }

    @Test
    void shouldUpdateApplicationFinalisedOnTarget() {
        final UUID targetId = randomUUID();
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplateWithOffencePlea();
        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));
        final Hearing hearing = hearingAggregate.getHearing();
        final LocalDate hearingDay = LocalDate.now();
        final ZonedDateTime sharedTime = ZonedDateTime.now();
        final YouthCourt youthCourt = YouthCourt.youthCourt().withYouthCourtId(randomUUID()).build();
        final UUID resultLine1Id = randomUUID();
        final SharedResultsCommandResultLineV2 resultLine1 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(sharedTime)
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine1Id)
                .withResultDefinitionId(randomUUID())
                .withOffenceId(targetId)
                .build();

        final List<SharedResultsCommandResultLineV2> resultLines = List.of(resultLine1);
        final DelegatedPowers courtClerk = DelegatedPowers.delegatedPowers().withUserId(randomUUID()).build();
        final List<Object> eventCollection = hearingAggregate.shareResultForDay(hearing.getId(), courtClerk, sharedTime, resultLines, emptyList(), HearingState.SHARED, youthCourt, hearingDay, USER_ID, 1).toList();
        final ResultsSharedV3 resultsSharedV3 = (ResultsSharedV3) eventCollection.stream().filter(o->o.getClass().equals(ResultsSharedV3.class)).findFirst().get();
        final List<Target2> targets = resultsSharedV3.getTargets();
        assertThat(targets.size(), Matchers.is(1));
        final Target2 target2 = targets.get(0);
        assertThat(target2.getApplicationFinalised(), nullValue());
        hearingAggregate.apply(resultsSharedV3);

        final  List<Object> events = hearingAggregate.updateApplicationFinalisedOnTarget(targetId, hearing.getId(), hearingDay, true).collect(toList());;
        assertThat(events.size(), Matchers.is(1));
        final ApplicationFinalisedOnTargetUpdated event = (ApplicationFinalisedOnTargetUpdated) events.get(0);
        assertThat(event.getHearingDay(), is(hearingDay));
        assertThat(event.getHearingId(), is(hearing.getId()));
        assertThat(event.getId(), is(targetId));
        assertThat(event.isApplicationFinalised(), is(true));
    }

    @Test
    void shouldUpdateApplicationFinalisedOnTargetWhenHaveDifferentHearingDay() {
        final UUID targetId = randomUUID();
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final InitiateHearingCommand initiateHearingCommand = standardInitiateHearingTemplateWithOffencePlea();
        hearingAggregate.apply(new HearingInitiated(initiateHearingCommand.getHearing()));
        final Hearing hearing = hearingAggregate.getHearing();
        final LocalDate hearingDay = LocalDate.now();
        final LocalDate hearingDay1 = LocalDate.now().plusDays(1);
        final ZonedDateTime sharedTime = ZonedDateTime.now();
        final YouthCourt youthCourt = YouthCourt.youthCourt().withYouthCourtId(randomUUID()).build();
        final UUID resultLine1Id = randomUUID();
        final SharedResultsCommandResultLineV2 resultLine1 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(sharedTime)
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine1Id)
                .withResultDefinitionId(randomUUID())
                .withOffenceId(targetId)
                .build();

        final List<SharedResultsCommandResultLineV2> resultLines = List.of(resultLine1);
        final DelegatedPowers courtClerk = DelegatedPowers.delegatedPowers().withUserId(randomUUID()).build();
        final List<Object> eventCollection = hearingAggregate.shareResultForDay(hearing.getId(), courtClerk, sharedTime, resultLines, emptyList(), HearingState.SHARED, youthCourt, hearingDay, USER_ID, 1).toList();
        final ResultsSharedV3 resultsSharedV3 = (ResultsSharedV3) eventCollection.stream().filter(o->o.getClass().equals(ResultsSharedV3.class)).findFirst().get();
        final List<Target2> targets = resultsSharedV3.getTargets();
        assertThat(targets.size(), Matchers.is(1));
        final Target2 target2 = targets.get(0);
        assertThat(target2.getApplicationFinalised(), nullValue());
        hearingAggregate.apply(resultsSharedV3);

        final  List<Object> events = hearingAggregate.updateApplicationFinalisedOnTarget(targetId, hearing.getId(), hearingDay1, true).collect(toList());;
        assertThat(events.size(), Matchers.is(1));
        final ApplicationFinalisedOnTargetUpdated event = (ApplicationFinalisedOnTargetUpdated) events.get(0);
        assertThat(event.getHearingDay(), is(hearingDay1));
        assertThat(event.getHearingId(), is(hearing.getId()));
        assertThat(event.getId(), is(targetId));
        assertThat(event.isApplicationFinalised(), is(true));
    }



    private static SharedResultsCommandResultLineV2 getSharedResultsCommandResultLine(final ResultLine resultLineIn, final Target targetDraft) {
        return getSharedResultsCommandResultLineV2(resultLineIn, targetDraft, "A", true);
    }

    private DefenceCounsel getDefenceCounsel(final List<UUID> defendantIds, final UUID defenceCounselId) {
        return DefenceCounsel.defenceCounsel()
                .withId(defenceCounselId)
                .withDefendants((defendantIds))
                .build();
    }

    private List<UUID> getDefendantIdsOnHearing(final Hearing hearing) {
        return hearing.getProsecutionCases().stream()
                .map(ProsecutionCase::getDefendants)
                .flatMap(Collection::stream)
                .collect(Collectors.toList()).stream().map(Defendant::getId).collect(toList());
    }

    private static ZonedDateTime convertZonedDate(final ZonedDateTime datetime)
    {
        var dateString = datetime.format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'"));
        return ZonedDateTime.ofInstant(ZonedDateTime.parse(dateString, DateTimeFormatter.ISO_DATE_TIME).toInstant(), ZoneId.of("UTC"));
    }

    private static void setAsDeletedAndDuplicate(final HearingAggregate hearingAggregate) {
        final HearingAggregateMomento momento = ReflectionUtil.getValueOfField(hearingAggregate, "momento", HearingAggregateMomento.class);
        momento.setDuplicate(true);
        momento.setDeleted(true);
    }


    // ---------------------------------------------------------------------------------
    // PTPH detail (LPT-2400-2404): every command must be rejected when the hearing does not
    // exist. The framework's getStreamById creates a stream for any UUID, so without these
    // guards a command for an unknown id would open a new stream and record tier/list type
    // against a hearing that was never initiated.
    // ---------------------------------------------------------------------------------

    @Test
    public void shouldRejectSavePtphDetailWhenHearingNotFound() {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final UUID hearingId = randomUUID();

        final List<Object> events = hearingAggregate
                .savePtphDetail(new PtphDetailSaved(hearingId, "TIER_2", "TYPE_1_FIXED", "reason"))
                .collect(toList());

        assertThat(events.size(), is(1));
        assertTrue(events.get(0) instanceof HearingChangeIgnored);
        final HearingChangeIgnored ignored = (HearingChangeIgnored) events.get(0);
        assertThat(ignored.getHearingId(), is(hearingId));
        assertThat(ignored.getReason(), is("Rejecting 'hearing.save-ptph-detail' event as hearing not found"));
    }

    @Test
    public void shouldRejectFinalisePtphDetailWhenHearingNotFound() {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final UUID hearingId = randomUUID();

        final List<Object> events = hearingAggregate
                .finalisePtphDetail(new PtphDetailFinalised(hearingId))
                .collect(toList());

        assertThat(events.size(), is(1));
        assertTrue(events.get(0) instanceof HearingChangeIgnored);
        assertThat(((HearingChangeIgnored) events.get(0)).getReason(),
                is("Rejecting 'hearing.finalise-ptph-detail' event as hearing not found"));
    }

    @Test
    public void shouldRejectDeletePtphDetailWhenHearingNotFound() {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final UUID hearingId = randomUUID();

        final List<Object> events = hearingAggregate
                .deletePtphDetail(new PtphDetailDeleted(hearingId))
                .collect(toList());

        assertThat(events.size(), is(1));
        assertTrue(events.get(0) instanceof HearingChangeIgnored);
        assertThat(((HearingChangeIgnored) events.get(0)).getReason(),
                is("Rejecting 'hearing.delete-ptph-detail' event as hearing not found"));
    }

    /**
     * The counterpart: with an initiated hearing the command proceeds and emits its own event,
     * so the guard cannot be satisfied by rejecting everything.
     */
    @Test
    public void shouldSavePtphDetailWhenHearingExists() {
        final HearingAggregate hearingAggregate = aggregateWithHearing(crownPtphHearing());
        final UUID hearingId = randomUUID();

        final List<Object> events = hearingAggregate
                .savePtphDetail(new PtphDetailSaved(hearingId, "TIER_2", "TYPE_1_FIXED", "reason"))
                .collect(toList());

        assertThat(events.size(), is(1));
        assertTrue(events.get(0) instanceof PtphDetailSaved);
    }

    // ---------------------------------------------------------------------------------
    // PTPH detail eligibility: tier and list type are a Crown Court concept, so only a Crown
    // hearing may acquire a record. The hearing *type* is deliberately not part of the rule -
    // the court may record a tier at any Crown hearing. Save is the only command that creates
    // a record, so guarding it means an ineligible hearing can never hold one at all.
    // ---------------------------------------------------------------------------------

    /** Reference-data id of hearing type PTP, "Plea and Trial Preparation". */
    private static final UUID PTPH_TYPE_ID = fromString("06b0c2bf-3f98-46ed-ab7e-56efaf9ecced");

    private static uk.gov.justice.core.courts.Hearing crownPtphHearing() {
        return hearingOf(JurisdictionType.CROWN, PTPH_TYPE_ID);
    }

    private static uk.gov.justice.core.courts.Hearing hearingOf(final JurisdictionType jurisdictionType, final UUID typeId) {
        final uk.gov.justice.core.courts.Hearing.Builder builder = uk.gov.justice.core.courts.Hearing.hearing()
                .withId(randomUUID())
                .withJurisdictionType(jurisdictionType);
        if (typeId != null) {
            builder.withType(uk.gov.justice.core.courts.HearingType.hearingType()
                    .withId(typeId).withDescription("desc").build());
        }
        return builder.build();
    }

    private static HearingAggregate aggregateWithHearing(final uk.gov.justice.core.courts.Hearing hearing) {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final HearingAggregateMomento momento = new HearingAggregateMomento();
        momento.setHearing(hearing);
        setField(hearingAggregate, "momento", momento);
        return hearingAggregate;
    }

    private static void assertRejectedAsNotCrown(final List<Object> events, final UUID hearingId) {
        assertThat(events.size(), is(1));
        assertTrue(events.get(0) instanceof HearingChangeIgnored);
        final HearingChangeIgnored ignored = (HearingChangeIgnored) events.get(0);
        assertThat(ignored.getHearingId(), is(hearingId));
        assertThat(ignored.getReason(), is("Rejecting 'hearing.save-ptph-detail' event as hearing is not in the Crown Court"));
    }

    private static void assertSaved(final List<Object> events) {
        assertThat(events.size(), is(1));
        assertTrue(events.get(0) instanceof PtphDetailSaved);
    }

    @Test
    public void shouldRejectSavePtphDetailForAMagistratesPtphHearing() {
        final HearingAggregate hearingAggregate = aggregateWithHearing(hearingOf(JurisdictionType.MAGISTRATES, PTPH_TYPE_ID));
        final UUID hearingId = randomUUID();

        assertRejectedAsNotCrown(hearingAggregate
                .savePtphDetail(new PtphDetailSaved(hearingId, "TIER_2", "TYPE_1_FIXED", "reason"))
                .collect(toList()), hearingId);
    }

    /** Jurisdiction is the whole rule, so a magistrates hearing is refused whatever its type. */
    @Test
    public void shouldRejectSavePtphDetailForAMagistratesHearingOfAnyOtherType() {
        final HearingAggregate hearingAggregate = aggregateWithHearing(hearingOf(JurisdictionType.MAGISTRATES, randomUUID()));
        final UUID hearingId = randomUUID();

        assertRejectedAsNotCrown(hearingAggregate
                .savePtphDetail(new PtphDetailSaved(hearingId, "TIER_2", "TYPE_1_FIXED", "reason"))
                .collect(toList()), hearingId);
    }

    /**
     * The type is not part of the rule: the court may record a tier at any Crown hearing, not
     * only at a Plea and Trial Preparation one.
     */
    @Test
    public void shouldSavePtphDetailForACrownHearingThatIsNotAPtph() {
        final HearingAggregate hearingAggregate = aggregateWithHearing(hearingOf(JurisdictionType.CROWN, randomUUID()));

        assertSaved(hearingAggregate
                .savePtphDetail(new PtphDetailSaved(randomUUID(), "TIER_2", "TYPE_1_FIXED", "reason"))
                .collect(toList()));
    }

    /** A Crown hearing that carries no type at all is still eligible. */
    @Test
    public void shouldSavePtphDetailWhenTheCrownHearingHasNoType() {
        final HearingAggregate hearingAggregate = aggregateWithHearing(hearingOf(JurisdictionType.CROWN, null));

        assertSaved(hearingAggregate
                .savePtphDetail(new PtphDetailSaved(randomUUID(), "TIER_2", "TYPE_1_FIXED", "reason"))
                .collect(toList()));
    }

    /** A hearing with no jurisdiction cannot be confirmed as Crown, so it is not eligible. */
    @Test
    public void shouldRejectSavePtphDetailWhenTheHearingHasNoJurisdiction() {
        final HearingAggregate hearingAggregate = aggregateWithHearing(hearingOf(null, PTPH_TYPE_ID));
        final UUID hearingId = randomUUID();

        assertRejectedAsNotCrown(hearingAggregate
                .savePtphDetail(new PtphDetailSaved(hearingId, "TIER_2", "TYPE_1_FIXED", "reason"))
                .collect(toList()), hearingId);
    }

    // ---------------------------------------------------------------------------------
    // PTPH detail state rules. These were RuntimeExceptions thrown from the delegate, which
    // dead-lettered the hearing's command queue for what are ordinary user actions - a double
    // submit, finalising too early. Each must now drop the command as HearingChangeIgnored so
    // the stream stays healthy, and each is reachable without corrupting anything.
    // ---------------------------------------------------------------------------------

    private static HearingAggregate crownAggregateWithPtphState(final String tier,
                                                                final String listType,
                                                                final boolean finalised) {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final HearingAggregateMomento momento = new HearingAggregateMomento();
        momento.setHearing(crownPtphHearing());
        momento.setTier(tier);
        momento.setListType(listType);
        momento.setPtphDetailFinalised(finalised);
        setField(hearingAggregate, "momento", momento);
        return hearingAggregate;
    }

    private static void assertIgnoredWithReason(final List<Object> events, final UUID hearingId, final String reason) {
        assertThat(events.size(), is(1));
        assertTrue(events.get(0) instanceof HearingChangeIgnored);
        final HearingChangeIgnored ignored = (HearingChangeIgnored) events.get(0);
        assertThat(ignored.getHearingId(), is(hearingId));
        assertThat(ignored.getReason(), is(reason));
    }

    @Test
    public void shouldIgnoreRatherThanThrowWhenSavingOverAFinalisedPtphDetail() {
        final HearingAggregate hearingAggregate = crownAggregateWithPtphState("TIER_2", "TYPE_2_FLEXIBLE", true);
        final UUID hearingId = randomUUID();

        assertIgnoredWithReason(hearingAggregate
                        .savePtphDetail(new PtphDetailSaved(hearingId, "TIER_3", null, null))
                        .collect(toList()),
                hearingId,
                "Rejecting 'hearing.save-ptph-detail' event as tier and list type are finalised and cannot be changed");
    }

    @Test
    public void shouldIgnoreRatherThanThrowWhenFinalisingWithoutAListType() {
        final HearingAggregate hearingAggregate = crownAggregateWithPtphState("TIER_2", null, false);
        final UUID hearingId = randomUUID();

        assertIgnoredWithReason(hearingAggregate
                        .finalisePtphDetail(new PtphDetailFinalised(hearingId))
                        .collect(toList()),
                hearingId,
                "Rejecting 'hearing.finalise-ptph-detail' event as both tier and list type are required to finalise");
    }

    @Test
    public void shouldIgnoreRatherThanThrowWhenFinalisingWithoutATier() {
        final HearingAggregate hearingAggregate = crownAggregateWithPtphState(null, "TYPE_2_FLEXIBLE", false);
        final UUID hearingId = randomUUID();

        assertIgnoredWithReason(hearingAggregate
                        .finalisePtphDetail(new PtphDetailFinalised(hearingId))
                        .collect(toList()),
                hearingId,
                "Rejecting 'hearing.finalise-ptph-detail' event as both tier and list type are required to finalise");
    }

    /** A double submit of finalise is the likeliest real cause of a dead letter. */
    @Test
    public void shouldIgnoreRatherThanThrowWhenFinalisingTwice() {
        final HearingAggregate hearingAggregate = crownAggregateWithPtphState("TIER_2", "TYPE_2_FLEXIBLE", true);
        final UUID hearingId = randomUUID();

        assertIgnoredWithReason(hearingAggregate
                        .finalisePtphDetail(new PtphDetailFinalised(hearingId))
                        .collect(toList()),
                hearingId,
                "Rejecting 'hearing.finalise-ptph-detail' event as tier and list type are already finalised");
    }

    @Test
    public void shouldFinalisePtphDetailWhenTierAndListTypeArePresent() {
        final List<Object> events = crownAggregateWithPtphState("TIER_2", "TYPE_2_FLEXIBLE", false)
                .finalisePtphDetail(new PtphDetailFinalised(randomUUID()))
                .collect(toList());

        assertThat(events.size(), is(1));
        assertTrue(events.get(0) instanceof PtphDetailFinalised);
    }

    /** Delete stays unconditional on a real hearing: repeating it must not throw either. */
    @Test
    public void shouldDeletePtphDetailWhenAlreadyFinalisedAndWhenNothingIsRecorded() {
        assertThat(crownAggregateWithPtphState("TIER_2", "TYPE_1_FIXED", true)
                .deletePtphDetail(new PtphDetailDeleted(randomUUID())).collect(toList()).get(0),
                instanceOf(PtphDetailDeleted.class));

        assertThat(crownAggregateWithPtphState(null, null, false)
                .deletePtphDetail(new PtphDetailDeleted(randomUUID())).collect(toList()).get(0),
                instanceOf(PtphDetailDeleted.class));
    }

    // ---------------------------------------------------------------------------------
    // A deleted or duplicated hearing keeps its momento.hearing - handleHearingDeleted and
    // handleHearingMarkedAsDuplicate only raise a flag. The existence guard alone therefore let a
    // late command through, and a save would recreate the ha_ptph_detail row that
    // HearingDeletedEventListener had just removed.
    // ---------------------------------------------------------------------------------

    private static HearingAggregate crownAggregateThatIs(final boolean deleted, final boolean duplicate) {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        final HearingAggregateMomento momento = new HearingAggregateMomento();
        momento.setHearing(crownPtphHearing());
        momento.setTier("TIER_2");
        momento.setListType("TYPE_2_FLEXIBLE");
        momento.setDeleted(deleted);
        momento.setDuplicate(duplicate);
        setField(hearingAggregate, "momento", momento);
        return hearingAggregate;
    }

    @Test
    public void shouldRejectSavePtphDetailForADeletedHearing() {
        final UUID hearingId = randomUUID();
        assertIgnoredWithReason(crownAggregateThatIs(true, false)
                        .savePtphDetail(new PtphDetailSaved(hearingId, "TIER_3", "TYPE_2_FLEXIBLE", null))
                        .collect(toList()),
                hearingId, "Rejecting 'hearing.save-ptph-detail' event as hearing is deleted or a duplicate");
    }

    @Test
    public void shouldRejectSavePtphDetailForADuplicatedHearing() {
        final UUID hearingId = randomUUID();
        assertIgnoredWithReason(crownAggregateThatIs(false, true)
                        .savePtphDetail(new PtphDetailSaved(hearingId, "TIER_3", "TYPE_2_FLEXIBLE", null))
                        .collect(toList()),
                hearingId, "Rejecting 'hearing.save-ptph-detail' event as hearing is deleted or a duplicate");
    }

    @Test
    public void shouldRejectFinalisePtphDetailForADeletedHearing() {
        final UUID hearingId = randomUUID();
        assertIgnoredWithReason(crownAggregateThatIs(true, false)
                        .finalisePtphDetail(new PtphDetailFinalised(hearingId))
                        .collect(toList()),
                hearingId, "Rejecting 'hearing.finalise-ptph-detail' event as hearing is deleted or a duplicate");
    }

    @Test
    public void shouldRejectDeletePtphDetailForADeletedHearing() {
        final UUID hearingId = randomUUID();
        assertIgnoredWithReason(crownAggregateThatIs(true, false)
                        .deletePtphDetail(new PtphDetailDeleted(hearingId))
                        .collect(toList()),
                hearingId, "Rejecting 'hearing.delete-ptph-detail' event as hearing is deleted or a duplicate");
    }

    /**
     * The view store drops ha_ptph_detail when the hearing row goes, so the aggregate must not keep
     * claiming a tier for a hearing that no longer exists. Asserted through apply() rather than the
     * delegate so it covers the actual replay path.
     */
    /**
     * Reads the aggregate's OWN momento rather than injecting one: hearingPtphDetailDelegate
     * captures the momento reference when the aggregate is constructed, so replacing the field by
     * reflection leaves the delegate writing to the original and the assertions would pass
     * vacuously against an untouched copy.
     */
    private static HearingAggregateMomento momentoOf(final HearingAggregate hearingAggregate) {
        return ReflectionUtil.getValueOfField(hearingAggregate, "momento", HearingAggregateMomento.class);
    }

    @Test
    public void shouldClearPtphDetailWhenTheHearingIsDeleted() {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new PtphDetailSaved(randomUUID(), "TIER_3", "TYPE_1_FIXED", "reason"));
        hearingAggregate.apply(new PtphDetailFinalised(randomUUID()));

        assertThat(momentoOf(hearingAggregate).getTier(), is("TIER_3"));
        assertThat(momentoOf(hearingAggregate).isPtphDetailFinalised(), is(true));

        hearingAggregate.apply(new HearingDeleted(emptyList(), emptyList(), emptyList(), emptyList(), randomUUID()));

        final HearingAggregateMomento momento = momentoOf(hearingAggregate);
        assertThat(momento.getTier(), is(nullValue()));
        assertThat(momento.getListType(), is(nullValue()));
        assertThat(momento.getPtphDetailKeyReason(), is(nullValue()));
        assertThat(momento.isPtphDetailFinalised(), is(false));
    }

    @Test
    public void shouldClearPtphDetailWhenTheHearingIsMarkedAsDuplicate() {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new PtphDetailSaved(randomUUID(), "TIER_3", "TYPE_1_FIXED", "reason"));

        assertThat(momentoOf(hearingAggregate).getTier(), is("TIER_3"));

        hearingAggregate.apply(new HearingMarkedAsDuplicate(emptyList(), emptyList(), emptyList(), randomUUID(), randomUUID(), "duplicate"));

        assertThat(momentoOf(hearingAggregate).getTier(), is(nullValue()));
        assertThat(momentoOf(hearingAggregate).getListType(), is(nullValue()));
    }

    /** The court-application deletion path shares handleHearingDeleted, so it must clear it too. */
    @Test
    public void shouldClearPtphDetailWhenTheCourtApplicationHearingIsDeleted() {
        final HearingAggregate hearingAggregate = new HearingAggregate();
        hearingAggregate.apply(new PtphDetailSaved(randomUUID(), "TIER_3", "TYPE_1_FIXED", "reason"));
        hearingAggregate.apply(new PtphDetailFinalised(randomUUID()));

        assertThat(momentoOf(hearingAggregate).getTier(), is("TIER_3"));
        assertThat(momentoOf(hearingAggregate).isPtphDetailFinalised(), is(true));

        hearingAggregate.apply(CourtApplicationHearingDeleted.courtApplicationHearingDeleted()
                .withHearingId(randomUUID()).build());

        assertThat(momentoOf(hearingAggregate).getTier(), is(nullValue()));
        assertThat(momentoOf(hearingAggregate).isPtphDetailFinalised(), is(false));
    }

    /** The counterpart: a live hearing in the same state still accepts all three. */
    @Test
    public void shouldStillAcceptPtphDetailCommandsForALiveHearing() {
        assertSaved(crownAggregateThatIs(false, false)
                .savePtphDetail(new PtphDetailSaved(randomUUID(), "TIER_3", "TYPE_2_FLEXIBLE", null))
                .collect(toList()));

        assertThat(crownAggregateThatIs(false, false)
                        .finalisePtphDetail(new PtphDetailFinalised(randomUUID())).collect(toList()).get(0),
                instanceOf(PtphDetailFinalised.class));

        assertThat(crownAggregateThatIs(false, false)
                        .deletePtphDetail(new PtphDetailDeleted(randomUUID())).collect(toList()).get(0),
                instanceOf(PtphDetailDeleted.class));
    }

    private static void checkHearingEventIgnored(final List<Object> events) {
        assertThat(events, is(empty()));
    }

    private static JsonObject buildDraftWithBooking(final String offenceId, final String bookingId) {
        return createObjectBuilder()
                .add("resultLines", createArrayBuilder()
                        .add(buildLineWithBooking(offenceId, bookingId))
                        .build())
                .build();
    }

    private static JsonObject buildLineWithBooking(final String offenceId, final String bookingId) {
        return createObjectBuilder()
                .add("offenceId", offenceId)
                .add("resultPrompts", createArrayBuilder()
                        .add(createObjectBuilder()
                                .add("promptRef", "bookingReference")
                                .add("value", bookingId)
                                .build())
                        .build())
                .build();
    }
}
