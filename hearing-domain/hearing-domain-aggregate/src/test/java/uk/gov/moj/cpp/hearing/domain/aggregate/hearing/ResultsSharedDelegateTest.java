package uk.gov.moj.cpp.hearing.domain.aggregate.hearing;


import static java.util.Collections.emptyList;
import static java.util.Collections.singletonList;
import static java.util.Objects.isNull;
import static java.util.UUID.randomUUID;
import static java.util.stream.Collectors.toList;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.hamcrest.Matchers.sameInstance;
import static uk.gov.justice.core.courts.Target.target;
import static uk.gov.justice.services.test.utils.core.random.RandomGenerator.STRING;
import static uk.gov.justice.services.test.utils.core.reflection.ReflectionUtil.setField;
import static uk.gov.moj.cpp.hearing.domain.HearingState.SHARED;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.VariantDirectoryTemplates.standardVariantTemplate;

import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.CourtApplicationCase;
import uk.gov.justice.core.courts.Defendant;
import uk.gov.justice.core.courts.DelegatedPowers;
import uk.gov.justice.core.courts.Hearing;
import uk.gov.justice.core.courts.HearingDay;
import uk.gov.justice.core.courts.Offence;
import uk.gov.justice.core.courts.ProsecutionCase;
import uk.gov.justice.core.courts.Target;
import uk.gov.justice.core.courts.Target2;
import uk.gov.justice.core.courts.YouthCourt;
import uk.gov.moj.cpp.hearing.command.nowsdomain.variants.Variant;
import uk.gov.moj.cpp.hearing.command.result.NewAmendmentResult;
import uk.gov.moj.cpp.hearing.command.result.SharedResultLineId;
import uk.gov.moj.cpp.hearing.command.result.SharedResultsCommandPrompt;
import uk.gov.moj.cpp.hearing.command.result.SharedResultsCommandResultLineV2;
import uk.gov.moj.cpp.hearing.domain.HearingState;
import uk.gov.moj.cpp.hearing.domain.aggregate.HearingAggregate;
import uk.gov.moj.cpp.hearing.domain.event.CustodyTimeLimitClockStopped;
import uk.gov.moj.cpp.hearing.domain.event.HearingExtended;
import uk.gov.moj.cpp.hearing.domain.event.ApplicationFinalisedOnTargetUpdated;
import uk.gov.moj.cpp.hearing.domain.event.result.DaysResultLinesStatusUpdated;
import uk.gov.moj.cpp.hearing.domain.event.result.DraftResultDeletedV2;
import uk.gov.moj.cpp.hearing.domain.event.result.DraftResultSaved;
import uk.gov.moj.cpp.hearing.domain.event.result.HearingVacatedRequested;
import uk.gov.moj.cpp.hearing.domain.event.result.ResultsSharedSuccess;
import uk.gov.moj.cpp.hearing.domain.event.result.ResultsSharedV2;
import uk.gov.moj.cpp.hearing.domain.event.result.ResultsSharedV3;
import uk.gov.moj.cpp.hearing.test.FileResourceObjectMapper;

import java.io.IOException;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

public class ResultsSharedDelegateTest {

    public static final String OFFENCE = "OFFENCE";
    private HearingAggregateMomento hearingAggregateMomento;
    private ResultsSharedDelegate resultsSharedDelegate;
    private HearingAggregate hearingAggregate;
    private HearingDaySharedResults hearingDaySharedResults;

    private static final String HEARING_VACATED_RESULT_DEFINITION_ID = "8cdc7be1-fc94-485b-83ee-410e710f6665";
    private static final String VACATED_TRIAL_REASON_ID = "05d90ca2-2009-40aa-b5a1-5b7720807e54";

    protected static final FileResourceObjectMapper fileResourceObjectMapper = new FileResourceObjectMapper();


    @BeforeEach
    public void setup() {
        hearingDaySharedResults = new HearingDaySharedResults();
        hearingAggregateMomento = new HearingAggregateMomento();
        hearingAggregateMomento.setHearing(Hearing.hearing()
                .withHearingDays(Arrays.asList(HearingDay.hearingDay()
                        .withSittingDay(ZonedDateTime.now())
                        .build()))
                .build());
        resultsSharedDelegate = new ResultsSharedDelegate(hearingAggregateMomento);
        hearingAggregate = new HearingAggregate();
        setField(this.hearingAggregate, "resultsSharedDelegate", resultsSharedDelegate);
        setField(this.hearingAggregate, "momento", hearingAggregateMomento);
        setField(this.hearingAggregate, "hearingState", SHARED);
    }

    @Test
    public void shouldAddNewResultToNewAmendedResultsWhenAmendedDateIsAdded() {
        final UUID hearingId = randomUUID();
        final ZonedDateTime shared1Time = ZonedDateTime.now();
        final ZonedDateTime shared2Time = ZonedDateTime.now().plusMinutes(1);
        final UUID target1Id = randomUUID();
        final UUID target2Id = randomUUID();
        final UUID resultLine1Id = randomUUID();
        final UUID resultLine2Id = randomUUID();
        final SharedResultsCommandResultLineV2 resultLine1 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine1Id)
                .build();
        final SharedResultsCommandResultLineV2 resultLine2 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine2Id)
                .build();
        final List<SharedResultsCommandResultLineV2> resultLines = Arrays.asList(resultLine1, resultLine2);
        final DelegatedPowers courtClerk = DelegatedPowers.delegatedPowers().withFirstName(STRING.next())
                .withLastName(STRING.next())
                .withUserId(randomUUID())
                .build();
        hearingAggregateMomento.getNextHearingStartDates().put(randomUUID(), ZonedDateTime.now());
        final Stream<Object> eventStreams = resultsSharedDelegate.shareResultsV2(hearingId, courtClerk, shared1Time, resultLines, emptyList(), LocalDate.now());

        final List<Object> eventCollection = eventStreams.collect(toList());
        assertThat(eventCollection.size(), is(1));
        final ResultsSharedV2 resultsSharedV2 = (ResultsSharedV2) eventCollection.get(0);
        assertThat(resultsSharedV2.getNewAmendmentResults().size(), is(2));
        assertThat(resultsSharedV2.getNewAmendmentResults().stream().map(NewAmendmentResult::getId).collect(toList()).containsAll(Arrays.asList(resultLine1Id, resultLine2Id)), is(true));
        hearingAggregate.apply(resultsSharedV2);

        final SharedResultsCommandResultLineV2 resharedResultLine1 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine1Id)
                .build();
        final SharedResultsCommandResultLineV2 resharedResultLine2 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(shared2Time)
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine2Id)
                .build();
        final List<SharedResultsCommandResultLineV2> resharedResultLines = Arrays.asList(resharedResultLine1, resharedResultLine2);


        final Stream<Object> resharedEventStreams = resultsSharedDelegate.shareResultsV2(hearingId, courtClerk, shared1Time, resharedResultLines, emptyList(), LocalDate.now());

        final List<Object> resharedEventCollection = resharedEventStreams.collect(toList());
        assertThat(resharedEventCollection.size(), is(1));
        final ResultsSharedV2 resharedResultsSharedV2 = (ResultsSharedV2) resharedEventCollection.get(0);
        assertThat(resharedResultsSharedV2.getNewAmendmentResults().size(), is(1));
        assertThat(resharedResultsSharedV2.getNewAmendmentResults().stream().map(NewAmendmentResult::getId).collect(toList()).contains(resultLine2Id), is(true));
    }

    @Test
    public void shouldNotAddResultToNewAmendedResultsWhenResultIsAlreadySharedButNotAmended() {
        final UUID hearingId = randomUUID();
        final ZonedDateTime shared1Time = ZonedDateTime.now();
        final ZonedDateTime shared2Time = ZonedDateTime.now().plusMinutes(1);
        final UUID target1Id = randomUUID();
        final UUID target2Id = randomUUID();
        final UUID resultLine1Id = randomUUID();
        final UUID resultLine2Id = randomUUID();
        final SharedResultsCommandResultLineV2 resultLine1 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine1Id)
                .build();
        final SharedResultsCommandResultLineV2 resultLine2 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine2Id)
                .build();
        final List<SharedResultsCommandResultLineV2> resultLines = Arrays.asList(resultLine1, resultLine2);
        final DelegatedPowers courtClerk = getDelegatedPowers();
        hearingAggregateMomento.getNextHearingStartDates().put(randomUUID(), ZonedDateTime.now());
        final Stream<Object> eventStreams = resultsSharedDelegate.shareResultsV2(hearingId, courtClerk, shared1Time, resultLines, emptyList(), LocalDate.now());

        final List<Object> eventCollection = eventStreams.collect(toList());
        assertThat(eventCollection.size(), is(1));
        final ResultsSharedV2 resultsSharedV2 = (ResultsSharedV2) eventCollection.get(0);
        assertThat(resultsSharedV2.getNewAmendmentResults().size(), is(2));
        assertThat(resultsSharedV2.getNewAmendmentResults().stream().map(NewAmendmentResult::getId).collect(toList()).containsAll(Arrays.asList(resultLine1Id, resultLine2Id)), is(true));
        hearingAggregate.apply(resultsSharedV2);

        final SharedResultsCommandResultLineV2 resharedResultLine1 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine1Id)
                .build();
        final SharedResultsCommandResultLineV2 resharedResultLine2 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine2Id)
                .build();
        final List<SharedResultsCommandResultLineV2> resharedResultLines = Arrays.asList(resharedResultLine1, resharedResultLine2);


        final Stream<Object> resharedEventStreams = resultsSharedDelegate.shareResultsV2(hearingId, courtClerk, shared2Time, resharedResultLines, emptyList(), LocalDate.now());

        final List<Object> resharedEventCollection = resharedEventStreams.collect(toList());
        assertThat(resharedEventCollection.size(), is(1));
        final ResultsSharedV2 resharedResultsSharedV2 = (ResultsSharedV2) resharedEventCollection.get(0);
        assertThat(resharedResultsSharedV2.getNewAmendmentResults().size(), is(0));
    }

    @Test
    public void shouldAddResultToNewAmendedResultsWhenResultIsAlreadySharedAndAmendedDateIsChanged() {
        final UUID hearingId = randomUUID();
        final ZonedDateTime shared1Time = ZonedDateTime.now();
        final ZonedDateTime shared2Time = ZonedDateTime.now().plusMinutes(1);
        final ZonedDateTime shared3Time = ZonedDateTime.now().plusMinutes(3);
        final UUID target1Id = randomUUID();
        final UUID target2Id = randomUUID();
        final UUID resultLine1Id = randomUUID();
        final UUID resultLine2Id = randomUUID();
        final SharedResultsCommandResultLineV2 resultLine1 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine1Id)
                .build();
        final SharedResultsCommandResultLineV2 resultLine2 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine2Id)
                .build();
        final List<SharedResultsCommandResultLineV2> resultLines = Arrays.asList(resultLine1, resultLine2);
        final DelegatedPowers courtClerk = DelegatedPowers.delegatedPowers().withFirstName(STRING.next())
                .withLastName(STRING.next())
                .withUserId(randomUUID())
                .build();
        hearingAggregateMomento.getNextHearingStartDates().put(randomUUID(), ZonedDateTime.now());
        final Stream<Object> eventStreams = resultsSharedDelegate.shareResultsV2(hearingId, courtClerk, shared1Time, resultLines, emptyList(), LocalDate.now());

        final List<Object> eventCollection = eventStreams.collect(toList());
        assertThat(eventCollection.size(), is(1));
        final ResultsSharedV2 resultsSharedV2 = (ResultsSharedV2) eventCollection.get(0);
        assertThat(resultsSharedV2.getNewAmendmentResults().size(), is(2));
        assertThat(resultsSharedV2.getNewAmendmentResults().stream().map(NewAmendmentResult::getId).collect(toList()).containsAll(Arrays.asList(resultLine1Id, resultLine2Id)), is(true));
        hearingAggregate.apply(resultsSharedV2);

        final SharedResultsCommandResultLineV2 resharedResultLine1 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine1Id)
                .build();
        final SharedResultsCommandResultLineV2 resharedResultLine2 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine2Id)
                .build();
        final List<SharedResultsCommandResultLineV2> resharedResultLines = Arrays.asList(resharedResultLine1, resharedResultLine2);


        final Stream<Object> resharedEventStreams = resultsSharedDelegate.shareResultsV2(hearingId, courtClerk, shared2Time, resharedResultLines, emptyList(), LocalDate.now());

        final List<Object> resharedEventCollection = resharedEventStreams.collect(toList());
        assertThat(resharedEventCollection.size(), is(1));
        final ResultsSharedV2 resharedResultsSharedV2 = (ResultsSharedV2) resharedEventCollection.get(0);
        assertThat(resharedResultsSharedV2.getNewAmendmentResults().size(), is(0));

        final SharedResultsCommandResultLineV2 secondResharedResultLine1 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine1Id)
                .build();
        final SharedResultsCommandResultLineV2 secondResharedResultLine2 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(shared3Time)
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine2Id)
                .build();
        final List<SharedResultsCommandResultLineV2> secondResharedResultLines = Arrays.asList(secondResharedResultLine1, secondResharedResultLine2);


        final Stream<Object> secondResharedEventStreams = resultsSharedDelegate.shareResultsV2(hearingId, courtClerk, shared3Time, secondResharedResultLines, emptyList(), LocalDate.now());

        final List<Object> secondResharedEventCollection = secondResharedEventStreams.collect(toList());
        assertThat(secondResharedEventCollection.size(), is(1));
        final ResultsSharedV2 secondResharedResultsSharedV2 = (ResultsSharedV2) secondResharedEventCollection.get(0);
        assertThat(secondResharedResultsSharedV2.getNewAmendmentResults().size(), is(1));
        assertThat(secondResharedResultsSharedV2.getNewAmendmentResults().stream().map(NewAmendmentResult::getId).collect(toList()).contains(resultLine2Id), is(true));
    }

    @Test
    public void shouldAddRemoveDuplicateApplications() {
        final UUID hearingId = randomUUID();
        final UUID duplicatedApplicationId = randomUUID();
        final CourtApplication courtApplicationOne = CourtApplication.courtApplication()
                .withId(duplicatedApplicationId)
                .build();
        final CourtApplication courtApplicationTwo = CourtApplication.courtApplication()
                .withId(duplicatedApplicationId)
                .build();
        final CourtApplication courtApplicationThree = CourtApplication.courtApplication()
                .withId(duplicatedApplicationId)
                .build();
        hearingAggregateMomento.getHearing().setCourtApplications(Arrays.asList(courtApplicationOne, courtApplicationTwo, courtApplicationThree));
        final ZonedDateTime shared1Time = ZonedDateTime.now();
        final ZonedDateTime shared2Time = ZonedDateTime.now().plusMinutes(1);
        final ZonedDateTime shared3Time = ZonedDateTime.now().plusMinutes(3);
        final UUID resultLine1Id = randomUUID();
        final UUID resultLine2Id = randomUUID();
        final SharedResultsCommandResultLineV2 resultLine1 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine1Id)
                .build();
        final SharedResultsCommandResultLineV2 resultLine2 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine2Id)
                .build();
        final List<SharedResultsCommandResultLineV2> resultLines = Arrays.asList(resultLine1, resultLine2);
        final DelegatedPowers courtClerk = DelegatedPowers.delegatedPowers().withFirstName(STRING.next())
                .withLastName(STRING.next())
                .withUserId(randomUUID())
                .build();
        hearingAggregateMomento.getNextHearingStartDates().put(randomUUID(), ZonedDateTime.now());
        final Stream<Object> eventStreams = resultsSharedDelegate.shareResultsV2(hearingId, courtClerk, shared1Time, resultLines, emptyList(), LocalDate.now());

        final List<Object> eventCollection = eventStreams.collect(toList());
        assertThat(eventCollection.size(), is(1));
        final ResultsSharedV2 resultsSharedV2 = (ResultsSharedV2) eventCollection.get(0);
        assertThat(resultsSharedV2.getNewAmendmentResults().size(), is(2));
        assertThat(resultsSharedV2.getHearing().getCourtApplications().size(), is(1));

        assertThat(resultsSharedV2.getNewAmendmentResults().stream().map(NewAmendmentResult::getId).collect(toList()).containsAll(Arrays.asList(resultLine1Id, resultLine2Id)), is(true));
        hearingAggregate.apply(resultsSharedV2);

        final SharedResultsCommandResultLineV2 resharedResultLine1 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine1Id)
                .build();
        final SharedResultsCommandResultLineV2 resharedResultLine2 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine2Id)
                .build();
        final List<SharedResultsCommandResultLineV2> resharedResultLines = Arrays.asList(resharedResultLine1, resharedResultLine2);


        final Stream<Object> resharedEventStreams = resultsSharedDelegate.shareResultsV2(hearingId, courtClerk, shared2Time, resharedResultLines, emptyList(), LocalDate.now());

        final List<Object> resharedEventCollection = resharedEventStreams.collect(toList());
        assertThat(resharedEventCollection.size(), is(1));
        final ResultsSharedV2 resharedResultsSharedV2 = (ResultsSharedV2) resharedEventCollection.get(0);
        assertThat(resharedResultsSharedV2.getNewAmendmentResults().size(), is(0));

        final SharedResultsCommandResultLineV2 secondResharedResultLine1 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine1Id)
                .build();
        final SharedResultsCommandResultLineV2 secondResharedResultLine2 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(shared3Time)
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine2Id)
                .build();
        final List<SharedResultsCommandResultLineV2> secondResharedResultLines = Arrays.asList(secondResharedResultLine1, secondResharedResultLine2);


        final Stream<Object> secondResharedEventStreams = resultsSharedDelegate.shareResultsV2(hearingId, courtClerk, shared3Time, secondResharedResultLines, emptyList(), LocalDate.now());

        final List<Object> secondResharedEventCollection = secondResharedEventStreams.collect(toList());
        assertThat(secondResharedEventCollection.size(), is(1));
        final ResultsSharedV2 secondResharedResultsSharedV2 = (ResultsSharedV2) secondResharedEventCollection.get(0);
        assertThat(secondResharedResultsSharedV2.getNewAmendmentResults().size(), is(1));
        assertThat(secondResharedResultsSharedV2.getNewAmendmentResults().stream().map(NewAmendmentResult::getId).collect(toList()).contains(resultLine2Id), is(true));
    }

    @Test
    public void shouldDeleteDraftResult() {
        UUID userId = UUID.randomUUID();
        UUID hearingId = UUID.randomUUID();
        LocalDate hearingDay = LocalDate.now();

        Stream stream = resultsSharedDelegate.deleteDraftResultV2(hearingId, hearingDay, userId);
        assertThat(stream.findFirst().get().getClass().getCanonicalName(), is(DraftResultDeletedV2.class.getCanonicalName()));

    }


    @Test
    public void shouldAddNewResultsForTheGivenDay() {

        final UUID hearingId = randomUUID();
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
                .withResultDefinitionId(UUID.randomUUID())
                .build();

        final SharedResultsCommandResultLineV2 resultLine2 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(sharedTime)
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine2Id)
                .withResultDefinitionId(UUID.randomUUID())
                .build();

        final List<SharedResultsCommandResultLineV2> resultLines = Arrays.asList(resultLine1, resultLine2);

        final DelegatedPowers courtClerk = DelegatedPowers.delegatedPowers().withFirstName(STRING.next())
                .withLastName(STRING.next())
                .withUserId(randomUUID())
                .build();

        final Stream<Object> eventStreams = resultsSharedDelegate.shareResultForDay(hearingId, courtClerk, sharedTime, resultLines, emptyList(), emptyList(), youthCourt, hearingDay, 1);

        final List<Object> eventCollection = eventStreams.collect(toList());
        assertThat(eventCollection.size(), is(2));

        final ResultsSharedSuccess resultsSharedSuccess = (ResultsSharedSuccess) eventCollection.get(0);
        final ResultsSharedV3 resultsSharedV3 = (ResultsSharedV3) eventCollection.get(1);
        assertThat(resultsSharedV3.getHearingDay(), is(hearingDay));
        assertThat(resultsSharedV3.getTargets().size(), is(1));
        assertThat(resultsSharedV3.getTargets().get(0).getHearingDay(), is(hearingDay));
        assertThat(resultsSharedV3.getIsReshare(), is(false));
        assertNotNull(resultsSharedSuccess);

    }

    @Test
    void shouldAConvertAutoPopulateBooleanResultAndDisabled() {

        final UUID hearingId = randomUUID();
        final LocalDate hearingDay = LocalDate.of(2022, 02, 02);
        final ZonedDateTime sharedTime = ZonedDateTime.now();
        final YouthCourt youthCourt = YouthCourt.youthCourt()
                .withYouthCourtId(randomUUID())
                .build();

        final UUID resultLine1Id = randomUUID();
        final UUID resultLine2Id = randomUUID();

        final UUID autoPopulateBooleanResult = randomUUID();
        final SharedResultsCommandResultLineV2 resultLine1 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(sharedTime)
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine1Id)
                .withResultDefinitionId(UUID.randomUUID())
                .withAutoPopulateBooleanResult(autoPopulateBooleanResult)
                .withDisabled(true)
                .build();

        final SharedResultsCommandResultLineV2 resultLine2 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(sharedTime)
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine2Id)
                .withResultDefinitionId(UUID.randomUUID())
                .build();

        final List<SharedResultsCommandResultLineV2> resultLines = Arrays.asList(resultLine1, resultLine2);

        final DelegatedPowers courtClerk = DelegatedPowers.delegatedPowers().withFirstName(STRING.next())
                .withLastName(STRING.next())
                .withUserId(randomUUID())
                .build();

        final Stream<Object> eventStreams = resultsSharedDelegate.shareResultForDay(hearingId, courtClerk, sharedTime, resultLines, emptyList(), emptyList(), youthCourt, hearingDay, 1);

        final List<Object> eventCollection = eventStreams.collect(toList());
        assertThat(eventCollection.size(), is(2));

        final ResultsSharedSuccess resultsSharedSuccess = (ResultsSharedSuccess) eventCollection.get(0);
        final ResultsSharedV3 resultsSharedV3 = (ResultsSharedV3) eventCollection.get(1);
        assertThat(resultsSharedV3.getTargets().get(0).getResultLines().stream().filter(r -> r.getResultLineId().equals(resultLine1Id)).findFirst().get().getAutoPopulateBooleanResult(), is(autoPopulateBooleanResult));
        assertThat(resultsSharedV3.getTargets().get(0).getResultLines().stream().filter(r -> r.getResultLineId().equals(resultLine1Id)).findFirst().get().getDisabled(), is(true));
        assertThat(resultsSharedV3.getTargets().get(0).getResultLines().stream().filter(r -> r.getResultLineId().equals(resultLine2Id)).findFirst().get().getAutoPopulateBooleanResult(), nullValue());
        assertThat(resultsSharedV3.getTargets().get(0).getResultLines().stream().filter(r -> r.getResultLineId().equals(resultLine2Id)).findFirst().get().getDisabled(), nullValue());

    }

    @Test
    public void shouldAddNewResultsForHearingDayWhichWasSharedAlready() {

        final UUID hearingId = randomUUID();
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
                .withResultDefinitionId(UUID.randomUUID())
                .build();

        final SharedResultsCommandResultLineV2 resultLine2 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(sharedTime)
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine2Id)
                .withResultDefinitionId(UUID.randomUUID())
                .build();

        final List<SharedResultsCommandResultLineV2> resultLines = Arrays.asList(resultLine1, resultLine2);

        final DelegatedPowers courtClerk = DelegatedPowers.delegatedPowers().withFirstName(STRING.next())
                .withLastName(STRING.next())
                .withUserId(randomUUID())
                .build();


        Stream<Object> eventStreams = resultsSharedDelegate.shareResultForDay(hearingId, courtClerk, sharedTime, resultLines, emptyList(), emptyList(), youthCourt, hearingDay, 1);

        List<Object> eventCollection = eventStreams.collect(toList());
        assertThat(eventCollection.size(), is(2));

        ResultsSharedV3 resultsSharedV3 = (ResultsSharedV3) eventCollection.get(1);
        assertThat(resultsSharedV3.getHearingDay(), is(hearingDay));

        assertThat(resultsSharedV3.getTargets().size(), is(1));
        assertThat(resultsSharedV3.getTargets().get(0).getHearingDay(), is(hearingDay));

        // Not previously shared hence no saved targets and result line status
        assertThat(resultsSharedV3.getIsReshare(), is(false));
        assertThat(resultsSharedV3.getSavedTargets().size(), is(0));
        assertThat(resultsSharedV3.getCompletedResultLinesStatus().size(), is(0));

        DaysResultLinesStatusUpdated daysResultLinesStatusUpdated = DaysResultLinesStatusUpdated.builder()
                .withHearingDay(hearingDay)
                .withHearingId(hearingId)
                .withSharedResultLines(Arrays.asList(SharedResultLineId.builder()
                        .withSharedResultLineId(randomUUID())
                        .build()))
                .build();
        hearingAggregate.apply(resultsSharedV3);
        hearingAggregate.apply(daysResultLinesStatusUpdated);

        eventStreams = resultsSharedDelegate.shareResultForDay(hearingId, courtClerk, sharedTime, resultLines, emptyList(), emptyList(), youthCourt, hearingDay, 3);
        eventCollection = eventStreams.collect(toList());
        assertThat(eventCollection.size(), is(2));

        resultsSharedV3 = (ResultsSharedV3) eventCollection.get(1);
        assertThat(resultsSharedV3.getHearingDay(), is(hearingDay));

        assertThat(resultsSharedV3.getTargets().size(), is(1));
        assertThat(resultsSharedV3.getTargets().get(0).getHearingDay(), is(hearingDay));


        // Previously shared hence saved targets and result line status
        assertThat(resultsSharedV3.getIsReshare(), is(true));
        assertThat(resultsSharedV3.getSavedTargets().size(), is(1));
        assertThat(resultsSharedV3.getCompletedResultLinesStatus().size(), is(1));

    }

    @Test
    public void shouldAddMultipleDraftResultSavedThenMomentoShouldHaveMultipleTargets() {
        final UUID hearingId = randomUUID();
        final LocalDate hearingDay = LocalDate.parse("2019-12-18");
        final Target target = target().withTargetId(randomUUID())
                .withApplicationId(randomUUID())
                .withHearingId(hearingId)
                .withResultLines(new ArrayList<>())
                .withHearingDay(hearingDay)
                .build();
        final Target target2 = target().withTargetId(randomUUID())
                .withApplicationId(randomUUID())
                .withHearingId(hearingId)
                .withHearingDay(hearingDay)
                .withResultLines(new ArrayList<>())
                .build();

        final DraftResultSaved draftResultSaved = new DraftResultSaved(target, HearingState.SHARED, randomUUID());
        final DraftResultSaved draftResultSaved1 = new DraftResultSaved(target2, HearingState.SHARED, randomUUID());
        resultsSharedDelegate.handleDraftResultSaved(draftResultSaved);
        resultsSharedDelegate.handleDraftResultSaved(draftResultSaved1);
        assertThat(hearingAggregateMomento.getMultiDayTargets().get(hearingDay).size(), is(2));
        assertThat(hearingAggregateMomento.getMultiDayTargets().get(hearingDay).get(target.getTargetId()), notNullValue());
        assertThat(hearingAggregateMomento.getMultiDayTargets().get(hearingDay).get(target2.getTargetId()), notNullValue());
    }

    @Test
    public void shouldFilterDuplicateApplications() {
        final UUID duplicatedApplicationId = randomUUID();
        final CourtApplication courtApplicationOne = CourtApplication.courtApplication()
                .withId(duplicatedApplicationId)
                .build();
        final CourtApplication courtApplicationTwo = CourtApplication.courtApplication()
                .withId(duplicatedApplicationId)
                .build();
        final CourtApplication courtApplicationThree = CourtApplication.courtApplication()
                .withId(duplicatedApplicationId)
                .build();
        hearingAggregateMomento.getHearing().setCourtApplications(Arrays.asList(courtApplicationOne, courtApplicationTwo, courtApplicationThree));
        final UUID hearingId = randomUUID();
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
                .withResultDefinitionId(UUID.randomUUID())
                .build();

        final SharedResultsCommandResultLineV2 resultLine2 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(sharedTime)
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine2Id)
                .withResultDefinitionId(UUID.randomUUID())
                .build();

        final Target2 target = Target2.target2().withTargetId(randomUUID())
                .withApplicationId(randomUUID())
                .withHearingId(hearingId)
                .withResultLines(new ArrayList<>())
                .withHearingDay(hearingDay)
                .build();
        final Map<LocalDate, Map<UUID, Target2>> multiDayTargets = new HashMap<>();
        final Map<UUID, Target2> variantTarget = new HashMap<>();
        variantTarget.put(randomUUID(), target);
        multiDayTargets.put(hearingDay, variantTarget);
        final List<Variant> variantDirectory = singletonList(
                standardVariantTemplate(randomUUID(), hearingId, randomUUID()));
        hearingAggregateMomento.setVariantDirectory(variantDirectory);
        final List<SharedResultsCommandResultLineV2> resultLines = Arrays.asList(resultLine1, resultLine2);

        final DelegatedPowers courtClerk = DelegatedPowers.delegatedPowers().withFirstName(STRING.next())
                .withLastName(STRING.next())
                .withUserId(randomUUID())
                .build();

        final Stream<Object> eventStreams = resultsSharedDelegate.shareResultForDay(hearingId, courtClerk, sharedTime, resultLines, emptyList(), emptyList(), youthCourt, hearingDay, 1);

        final List<Object> eventCollection = eventStreams.collect(toList());
        assertThat(eventCollection.size(), is(2));

        final ResultsSharedSuccess resultsSharedSuccess = (ResultsSharedSuccess) eventCollection.get(0);
        final ResultsSharedV3 resultsSharedV3 = (ResultsSharedV3) eventCollection.get(1);
        assertThat(resultsSharedV3.getHearing().getCourtApplications().size(), is(1));
        assertThat(resultsSharedV3.getHearingDay(), is(hearingDay));
        assertThat(resultsSharedV3.getTargets().size(), is(1));
        assertThat(resultsSharedV3.getTargets().get(0).getHearingDay(), is(hearingDay));
        assertThat(resultsSharedV3.getIsReshare(), is(false));
        assertNotNull(resultsSharedSuccess);
    }

    @Test
    public void shouldFilterDuplicateApplicationsOnlyKeepingUniqueOnes() {
        final UUID duplicatedApplicationId = randomUUID();
        final UUID uniqueApplicationId = randomUUID();
        final CourtApplication courtApplicationOne = CourtApplication.courtApplication()
                .withId(duplicatedApplicationId)
                .build();
        final CourtApplication courtApplicationTwo = CourtApplication.courtApplication()
                .withId(uniqueApplicationId)
                .build();
        final CourtApplication courtApplicationThree = CourtApplication.courtApplication()
                .withId(duplicatedApplicationId)
                .build();
        hearingAggregateMomento.getHearing().setCourtApplications(Arrays.asList(courtApplicationOne, courtApplicationTwo, courtApplicationThree));
        final UUID hearingId = randomUUID();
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
                .withResultDefinitionId(UUID.randomUUID())
                .build();

        final SharedResultsCommandResultLineV2 resultLine2 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(sharedTime)
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine2Id)
                .withResultDefinitionId(UUID.randomUUID())
                .build();

        final List<SharedResultsCommandResultLineV2> resultLines = Arrays.asList(resultLine1, resultLine2);

        final DelegatedPowers courtClerk = DelegatedPowers.delegatedPowers().withFirstName(STRING.next())
                .withLastName(STRING.next())
                .withUserId(randomUUID())
                .build();

        final Stream<Object> eventStreams = resultsSharedDelegate.shareResultForDay(hearingId, courtClerk, sharedTime, resultLines, emptyList(), emptyList(), youthCourt, hearingDay, 1);

        final List<Object> eventCollection = eventStreams.collect(toList());
        assertThat(eventCollection.size(), is(2));

        final ResultsSharedSuccess resultsSharedSuccessV3 = (ResultsSharedSuccess) eventCollection.get(0);
        final ResultsSharedV3 resultsSharedV3 = (ResultsSharedV3) eventCollection.get(1);
        assertThat(resultsSharedV3.getHearing().getCourtApplications().size(), is(2));
        assertThat(resultsSharedV3.getHearing().getCourtApplications().get(0).getId(), is(duplicatedApplicationId));
        assertThat(resultsSharedV3.getHearing().getCourtApplications().get(1).getId(), is(uniqueApplicationId));
        assertThat(resultsSharedV3.getHearingDay(), is(hearingDay));
        assertThat(resultsSharedV3.getTargets().size(), is(1));
        assertThat(resultsSharedV3.getTargets().get(0).getHearingDay(), is(hearingDay));
        assertThat(resultsSharedV3.getIsReshare(), is(false));
        assertNotNull(resultsSharedSuccessV3);
    }

    @Test
    public void shouldIncludeAdditionalApplicationsWhenSharingResults() {
        final UUID existingAppId1 = randomUUID();
        final UUID existingAppId2 = randomUUID();
        final UUID newAppId = randomUUID();

        final CourtApplication existingApp1 = CourtApplication.courtApplication().withId(existingAppId1).build();
        final CourtApplication existingApp2 = CourtApplication.courtApplication().withId(existingAppId2).build();
        hearingAggregateMomento.getHearing().setCourtApplications(Arrays.asList(existingApp1, existingApp2));

        final CourtApplication additionalApp1 = CourtApplication.courtApplication().withId(existingAppId2).build();
        final CourtApplication additionalApp2 = CourtApplication.courtApplication().withId(newAppId).build();
        final List<CourtApplication> additionalApplications = Arrays.asList(additionalApp1, additionalApp2);

        final UUID hearingId = randomUUID();
        final LocalDate hearingDay = LocalDate.of(2025, 10, 10);
        final ZonedDateTime sharedTime = ZonedDateTime.now();
        final YouthCourt youthCourt = getYouthCourt();
        final DelegatedPowers courtClerk = getDelegatedPowers();
        final List<SharedResultsCommandResultLineV2> resultLines = getSharedResultsCommandResultLineV2s(sharedTime);

        final Stream<Object> eventStreams = resultsSharedDelegate.shareResultForDay(
                hearingId, courtClerk, sharedTime, resultLines, additionalApplications, emptyList(), youthCourt, hearingDay, 1
        );

        final List<Object> eventCollection = eventStreams.collect(toList());
        assertThat(eventCollection.size(), is(2));

        final ResultsSharedV3 resultsSharedV3 = (ResultsSharedV3) eventCollection.get(1);
        final List<CourtApplication> resultingApplications = resultsSharedV3.getHearing().getCourtApplications();

        assertThat(resultingApplications.size(), is(3));

        final List<UUID> resultingIds = resultingApplications.stream().map(CourtApplication::getId).collect(toList());
        assertThat(resultingIds.containsAll(Arrays.asList(existingAppId1, existingAppId2, newAppId)), is(true));
    }

    @Test
    public void shouldRaiseHearingVacatedRequestedEvent() {


        final UUID hearingId = randomUUID();
        final LocalDate hearingDay = LocalDate.of(2022, 02, 02);
        final ZonedDateTime sharedTime = ZonedDateTime.now();
        final YouthCourt youthCourt = YouthCourt.youthCourt()
                .withYouthCourtId(randomUUID())
                .build();

        final UUID resultLine1Id = randomUUID();
        final UUID resultLine2Id = randomUUID();
        final UUID APPLICATION_ID = randomUUID();
        final UUID HEARING_ID_TO_BE_VACATED = randomUUID();


        Hearing hearing = hearingAggregateMomento.getHearing();
        CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(APPLICATION_ID)
                .withHearingIdToBeVacated(HEARING_ID_TO_BE_VACATED)
                .build();
        hearing.setCourtApplications(Arrays.asList(courtApplication));


        final String REASON = "random reason";
        final SharedResultsCommandPrompt prompt = new SharedResultsCommandPrompt(UUID.fromString(VACATED_TRIAL_REASON_ID), null, null, REASON, null, null, "reasonForVacatingTrial");


        final SharedResultsCommandResultLineV2 resultLine1 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(sharedTime)
                .withLevel(OFFENCE)
                .withPrompts(singletonList(prompt))
                .withResultLineId(resultLine1Id)
                .withResultDefinitionId(UUID.fromString(HEARING_VACATED_RESULT_DEFINITION_ID))
                .withApplicationIds(APPLICATION_ID)
                .build();

        final SharedResultsCommandResultLineV2 resultLine2 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(sharedTime)
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine2Id)
                .withResultDefinitionId(UUID.randomUUID())
                .build();

        final List<SharedResultsCommandResultLineV2> resultLines = Arrays.asList(resultLine1, resultLine2);

        final DelegatedPowers courtClerk = DelegatedPowers.delegatedPowers().withFirstName(STRING.next())
                .withLastName(STRING.next())
                .withUserId(randomUUID())
                .build();

        final Stream<Object> eventStreams = resultsSharedDelegate.shareResultForDay(hearingId, courtClerk, sharedTime, resultLines, emptyList(), emptyList(), youthCourt, hearingDay, 1);

        final List<Object> eventCollection = eventStreams.collect(toList());
        assertThat(eventCollection.size(), is(3));

        final ResultsSharedSuccess resultsSharedSuccessV3 = (ResultsSharedSuccess) eventCollection.get(0);
        final ResultsSharedV3 resultsSharedV3 = (ResultsSharedV3) eventCollection.get(1);
        assertThat(resultsSharedV3.getHearingDay(), is(hearingDay));
        assertThat(resultsSharedV3.getTargets().size(), is(2));
        assertThat(resultsSharedV3.getTargets().get(0).getHearingDay(), is(hearingDay));
        assertThat(resultsSharedV3.getIsReshare(), is(false));

        final HearingVacatedRequested hearingVacatedRequested = (HearingVacatedRequested) eventCollection.get(2);
        assertThat(hearingVacatedRequested.getHearingIdToBeVacated(), is(HEARING_ID_TO_BE_VACATED));
        assertThat(hearingVacatedRequested.getVacatedTrialReasonShortDesc(), is(REASON));
        assertNotNull(resultsSharedSuccessV3);


    }

    @Test
    public void shouldNotRaiseHearingVacatedRequestedEventWhitOutApplication() {


        final UUID hearingId = randomUUID();
        final LocalDate hearingDay = LocalDate.of(2022, 02, 02);
        final ZonedDateTime sharedTime = ZonedDateTime.now();
        final YouthCourt youthCourt = YouthCourt.youthCourt()
                .withYouthCourtId(randomUUID())
                .build();

        final UUID resultLine1Id = randomUUID();
        final UUID resultLine2Id = randomUUID();
        final UUID APPLICATION_ID = randomUUID();


        final String REASON = "random reason";
        final SharedResultsCommandPrompt prompt = new SharedResultsCommandPrompt(UUID.fromString(VACATED_TRIAL_REASON_ID), null, null, REASON, null, null, "reasonForVacatingTrial");


        final SharedResultsCommandResultLineV2 resultLine1 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(sharedTime)
                .withLevel(OFFENCE)
                .withPrompts(Arrays.asList(prompt))
                .withResultLineId(resultLine1Id)
                .withResultDefinitionId(UUID.fromString(HEARING_VACATED_RESULT_DEFINITION_ID))
                .withApplicationIds(APPLICATION_ID)
                .build();

        final SharedResultsCommandResultLineV2 resultLine2 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(sharedTime)
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine2Id)
                .withResultDefinitionId(UUID.randomUUID())
                .build();

        final List<SharedResultsCommandResultLineV2> resultLines = Arrays.asList(resultLine1, resultLine2);

        final DelegatedPowers courtClerk = DelegatedPowers.delegatedPowers().withFirstName(STRING.next())
                .withLastName(STRING.next())
                .withUserId(randomUUID())
                .build();

        final Stream<Object> eventStreams = resultsSharedDelegate.shareResultForDay(hearingId, courtClerk, sharedTime, resultLines, emptyList(), emptyList(), youthCourt, hearingDay, 1);

        final List<Object> eventCollection = eventStreams.collect(toList());
        assertThat(eventCollection.size(), is(2));

        final ResultsSharedSuccess resultsSharedSuccess = (ResultsSharedSuccess) eventCollection.get(0);
        assertThat(resultsSharedSuccess.getHearingId(), is(hearingId));

        final ResultsSharedV3 resultsSharedV3 = (ResultsSharedV3) eventCollection.get(1);
        assertThat(resultsSharedV3.getHearingDay(), is(hearingDay));
        assertThat(resultsSharedV3.getTargets().size(), is(2));
        assertThat(resultsSharedV3.getTargets().get(0).getHearingDay(), is(hearingDay));
        assertThat(resultsSharedV3.getIsReshare(), is(false));


    }

    @Test
    public void shouldNotRaiseHearingVacatedRequestedEvent() {


        final UUID hearingId = randomUUID();
        final LocalDate hearingDay = LocalDate.of(2022, 02, 02);
        final ZonedDateTime sharedTime = ZonedDateTime.now();
        final YouthCourt youthCourt = YouthCourt.youthCourt()
                .withYouthCourtId(randomUUID())
                .build();

        final UUID resultLine1Id = randomUUID();
        final UUID resultLine2Id = randomUUID();
        final UUID APPLICATION_ID = randomUUID();
        final UUID HEARING_ID_TO_BE_VACATED = randomUUID();


        Hearing hearing = hearingAggregateMomento.getHearing();
        CourtApplication courtApplication = CourtApplication.courtApplication()
                .withId(APPLICATION_ID)
                .withHearingIdToBeVacated(HEARING_ID_TO_BE_VACATED)
                .build();
        hearing.setCourtApplications(Arrays.asList(courtApplication));


        final String REASON = "random reason";
        final SharedResultsCommandPrompt prompt = new SharedResultsCommandPrompt(UUID.fromString(VACATED_TRIAL_REASON_ID), null, null, REASON, null, null, "reasonForVacatingTrial");


        final SharedResultsCommandResultLineV2 resultLine1 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(sharedTime)
                .withLevel(OFFENCE)
                .withPrompts(Arrays.asList(prompt))
                .withResultLineId(resultLine1Id)
                .withResultDefinitionId(UUID.fromString(UUID.randomUUID().toString()))
                .withApplicationIds(APPLICATION_ID)
                .build();

        final SharedResultsCommandResultLineV2 resultLine2 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(sharedTime)
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine2Id)
                .withResultDefinitionId(UUID.randomUUID())
                .build();

        final List<SharedResultsCommandResultLineV2> resultLines = Arrays.asList(resultLine1, resultLine2);

        final DelegatedPowers courtClerk = DelegatedPowers.delegatedPowers().withFirstName(STRING.next())
                .withLastName(STRING.next())
                .withUserId(randomUUID())
                .build();

        final Stream<Object> eventStreams = resultsSharedDelegate.shareResultForDay(hearingId, courtClerk, sharedTime, resultLines, emptyList(), emptyList(), youthCourt, hearingDay, 1);

        final List<Object> eventCollection = eventStreams.collect(toList());
        assertThat(eventCollection.size(), is(2));

        final ResultsSharedSuccess resultsSharedSuccessV3 = (ResultsSharedSuccess) eventCollection.get(0);
        final ResultsSharedV3 resultsSharedV3 = (ResultsSharedV3) eventCollection.get(1);
        assertThat(resultsSharedV3.getHearingDay(), is(hearingDay));
        assertThat(resultsSharedV3.getTargets().size(), is(2));
        assertThat(resultsSharedV3.getTargets().get(0).getHearingDay(), is(hearingDay));
        assertThat(resultsSharedV3.getIsReshare(), is(false));
        assertNotNull(resultsSharedSuccessV3);

    }

    @Test
    public void shouldSetHearingDaySharedResultsV3TrueIfHearingDaySameAsSittingDay() {

        final UUID hearingId = randomUUID();
        final LocalDate hearingDay = LocalDate.now();

        final List<HearingDay> hearingDays = new ArrayList<>();
        hearingDays.add(HearingDay.hearingDay().withSittingDay(ZonedDateTime.now()).build());
        hearingDays.add(HearingDay.hearingDay().withSittingDay(ZonedDateTime.now().minusDays(1)).build());
        hearingAggregateMomento.getHearing().setHearingDays(hearingDays);

        final ZonedDateTime sharedTime = ZonedDateTime.now();

        final Stream<Object> eventStreams = resultsSharedDelegate.shareResultForDay(hearingId, getDelegatedPowers(), sharedTime, getSharedResultsCommandResultLineV2s(sharedTime), emptyList(), emptyList(), getYouthCourt(), hearingDay, 1);

        final List<Object> eventCollection = eventStreams.collect(toList());
        assertThat(eventCollection.size(), is(2));

        final ResultsSharedSuccess resultsSharedSuccessV3 = (ResultsSharedSuccess) eventCollection.get(0);
        final ResultsSharedV3 resultsSharedV3 = (ResultsSharedV3) eventCollection.get(1);
        assertThat(resultsSharedV3.getHearingDay(), is(hearingDay));
        assertThat(resultsSharedV3.getHearing().getHearingDays().get(0).getHasSharedResults(), is(true));
        assertThat(resultsSharedV3.getHearing().getHearingDays().get(1).getHasSharedResults(), is(false));
        assertNotNull(resultsSharedSuccessV3);
    }

    @Test
    public void shouldSetHearingDaySharedResultsV3TrueIfHearingDayDifferentToSittingDay() {

        final UUID hearingId = randomUUID();
        final LocalDate hearingDay = LocalDate.now().minusDays(10);

        final List<HearingDay> hearingDays = new ArrayList<>();
        hearingDays.add(HearingDay.hearingDay().withSittingDay(ZonedDateTime.now()).build());
        hearingDays.add(HearingDay.hearingDay().withSittingDay(ZonedDateTime.now().minusDays(1)).build());
        hearingAggregateMomento.getHearing().setHearingDays(hearingDays);

        final ZonedDateTime sharedTime = ZonedDateTime.now();

        final Stream<Object> eventStreams = resultsSharedDelegate.shareResultForDay(hearingId, getDelegatedPowers(), sharedTime, getSharedResultsCommandResultLineV2s(sharedTime), emptyList(), emptyList(), getYouthCourt(), hearingDay, 1);

        final List<Object> eventCollection = eventStreams.collect(toList());
        assertThat(eventCollection.size(), is(2));

        final ResultsSharedSuccess resultsSharedSuccess = (ResultsSharedSuccess) eventCollection.get(0);
        final ResultsSharedV3 resultsSharedV3 = (ResultsSharedV3) eventCollection.get(1);
        assertThat(resultsSharedV3.getHearingDay(), is(hearingDay));
        assertThat(resultsSharedV3.getHearing().getHearingDays().get(0).getHasSharedResults(), is(false));
        assertThat(resultsSharedV3.getHearing().getHearingDays().get(1).getHasSharedResults(), is(false));
        assertNotNull(resultsSharedSuccess);
    }

    @Test
    public void shouldSetHearingDaySharedResultsV2TrueIfHearingDaySameAsSittingDay() {

        final UUID hearingId = randomUUID();
        final LocalDate hearingDay = LocalDate.now();

        final List<HearingDay> hearingDays = new ArrayList<>();
        hearingDays.add(HearingDay.hearingDay().withSittingDay(ZonedDateTime.now()).build());
        hearingDays.add(HearingDay.hearingDay().withSittingDay(ZonedDateTime.now().minusDays(1)).build());
        hearingAggregateMomento.getHearing().setHearingDays(hearingDays);

        final ZonedDateTime sharedTime = ZonedDateTime.now();
        hearingAggregateMomento.getNextHearingStartDates().put(randomUUID(), ZonedDateTime.now());

        final Stream<Object> eventStreams = resultsSharedDelegate.shareResultsV2(hearingId, getDelegatedPowers(), sharedTime, getSharedResultsCommandResultLineV2s(sharedTime), emptyList(), hearingDay);

        final List<Object> eventCollection = eventStreams.collect(toList());
        assertThat(eventCollection.size(), is(1));

        final ResultsSharedV2 resultsSharedV2 = (ResultsSharedV2) eventCollection.get(0);
        assertThat(resultsSharedV2.getHearingDay(), is(hearingDay));
        assertThat(resultsSharedV2.getHearing().getHearingDays().get(0).getHasSharedResults(), is(true));
        assertThat(resultsSharedV2.getHearing().getHearingDays().get(1).getHasSharedResults(), is(false));
    }

    @Test
    public void shouldSetHearingDaySharedResultsV2TrueIfHearingDayDifferentToSittingDay() {

        final UUID hearingId = randomUUID();
        final LocalDate hearingDay = LocalDate.now().minusDays(10);

        final List<HearingDay> hearingDays = new ArrayList<>();
        hearingDays.add(HearingDay.hearingDay().withSittingDay(ZonedDateTime.now()).build());
        hearingDays.add(HearingDay.hearingDay().withSittingDay(ZonedDateTime.now().minusDays(1)).build());
        hearingAggregateMomento.getHearing().setHearingDays(hearingDays);

        final ZonedDateTime sharedTime = ZonedDateTime.now();

        hearingAggregateMomento.getNextHearingStartDates().put(randomUUID(), ZonedDateTime.now());
        final Stream<Object> eventStreams = resultsSharedDelegate.shareResultsV2(hearingId, getDelegatedPowers(), sharedTime, getSharedResultsCommandResultLineV2s(sharedTime), emptyList(), hearingDay);

        final List<Object> eventCollection = eventStreams.collect(toList());
        assertThat(eventCollection.size(), is(1));

        final ResultsSharedV2 resultsSharedV2 = (ResultsSharedV2) eventCollection.get(0);
        assertThat(resultsSharedV2.getHearingDay(), is(hearingDay));
        assertThat(resultsSharedV2.getHearing().getHearingDays().get(0).getHasSharedResults(), is(false));
        assertThat(resultsSharedV2.getHearing().getHearingDays().get(1).getHasSharedResults(), is(false));
    }

    @Test
    public void shouldSetShadowOffenceFlagWhenTargetBelongsApplication() {

        final UUID hearingId = randomUUID();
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
                .withOffenceId(randomUUID())
                .withPrompts(emptyList())
                .withResultLineId(resultLine1Id)
                .withResultDefinitionId(UUID.randomUUID())
                .withShadowListed(true)
                .build();

        final SharedResultsCommandResultLineV2 resultLine2 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(sharedTime)
                .withApplicationIds(randomUUID())
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine2Id)
                .withResultDefinitionId(UUID.randomUUID())
                .withShadowListed(true)
                .build();

        final List<SharedResultsCommandResultLineV2> resultLines = Arrays.asList(resultLine1, resultLine2);

        final DelegatedPowers courtClerk = DelegatedPowers.delegatedPowers().withFirstName(STRING.next())
                .withLastName(STRING.next())
                .withUserId(randomUUID())
                .build();

        final Stream<Object> eventStreams = resultsSharedDelegate.shareResultForDay(hearingId, courtClerk, sharedTime, resultLines, emptyList(), emptyList(), youthCourt, hearingDay, 1);

        final List<Object> eventCollection = eventStreams.collect(toList());
        assertThat(eventCollection.size(), is(2));

        final ResultsSharedSuccess resultsSharedSuccess = (ResultsSharedSuccess) eventCollection.get(0);
        final ResultsSharedV3 resultsSharedV3 = (ResultsSharedV3) eventCollection.get(1);
        assertThat(resultsSharedV3.getHearingDay(), is(hearingDay));
        assertThat(resultsSharedV3.getTargets().size(), is(2));
        assertThat(resultsSharedV3.getTargets().get(0).getHearingDay(), is(hearingDay));
        assertThat(resultsSharedV3.getIsReshare(), is(false));
        int applicationResultIndex;
        int caseResulIndex;
        if (Objects.nonNull(resultsSharedV3.getTargets().get(1).getApplicationId())) {
            applicationResultIndex = 1;
            caseResulIndex = 0;
        } else {
            applicationResultIndex = 0;
            caseResulIndex = 1;
        }
        assertThat(resultsSharedV3.getTargets().get(applicationResultIndex).getShadowListed(), is(false));
        assertThat(resultsSharedV3.getTargets().get(applicationResultIndex).getResultLines().get(0).getShadowListed(), is(false));
        assertThat(resultsSharedV3.getTargets().get(caseResulIndex).getShadowListed(), is(true));
        assertThat(resultsSharedV3.getTargets().get(caseResulIndex).getResultLines().get(0).getShadowListed(), is(true));
        assertNotNull(resultsSharedSuccess);

    }

    @ParameterizedTest
    @MethodSource("applicationResultsFinalisedStatus")
    public void shouldSetApplicationFinalisedFlagWhenTargetIsApplicationWithFinalResults(final String resultCategory, final Boolean finalisedStatus) {
        final UUID hearingId = randomUUID();
        final LocalDate hearingDay = LocalDate.of(2022, 02, 02);
        final ZonedDateTime sharedTime = ZonedDateTime.now();
        final YouthCourt youthCourt = YouthCourt.youthCourt()
                .withYouthCourtId(randomUUID())
                .build();

        final UUID resultLine1Id = randomUUID();
        final UUID resultLine2Id = randomUUID();
        final UUID applicationId = randomUUID();

        final SharedResultsCommandResultLineV2 resultLine1 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(sharedTime)
                .withApplicationIds(applicationId)
                .withOffenceId(randomUUID())
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine1Id)
                .withResultDefinitionId(UUID.randomUUID())
                .withShadowListed(true)
                .build();

        final SharedResultsCommandResultLineV2 resultLine2 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(sharedTime)
                .withApplicationIds(applicationId)
                .withLevel(OFFENCE)
                .withCategory(resultCategory)
                .withPrompts(emptyList())
                .withResultLineId(resultLine2Id)
                .withResultDefinitionId(UUID.randomUUID())
                .withShadowListed(true)
                .build();

        final List<SharedResultsCommandResultLineV2> resultLines = Arrays.asList(resultLine1, resultLine2);

        final DelegatedPowers courtClerk = DelegatedPowers.delegatedPowers().withFirstName(STRING.next())
                .withLastName(STRING.next())
                .withUserId(randomUUID())
                .build();

        final Stream<Object> eventStreams = resultsSharedDelegate.shareResultForDay(hearingId, courtClerk, sharedTime, resultLines, emptyList(), emptyList(), youthCourt, hearingDay, 1);

        final List<Object> eventCollection = eventStreams.toList();
        assertThat(eventCollection.size(), is(2));

        final ResultsSharedSuccess resultsSharedSuccess = (ResultsSharedSuccess) eventCollection.get(0);
        assertNotNull(resultsSharedSuccess);
        final ResultsSharedV3 resultsSharedV3 = (ResultsSharedV3) eventCollection.get(1);
        assertThat(resultsSharedV3.getHearingDay(), is(hearingDay));
        assertThat(resultsSharedV3.getTargets().size(), is(1));
        assertThat(resultsSharedV3.getTargets().get(0).getApplicationFinalised(), is(finalisedStatus));
    }

    @Test
    public void shouldNotSetApplicationFinalisedFlagWhenTargetIsOffenceOnly() {
        final UUID hearingId = randomUUID();
        final LocalDate hearingDay = LocalDate.of(2022, 02, 02);
        final ZonedDateTime sharedTime = ZonedDateTime.now();
        final YouthCourt youthCourt = YouthCourt.youthCourt()
                .withYouthCourtId(randomUUID())
                .build();

        final UUID resultLine1Id = randomUUID();
        final UUID resultLine2Id = randomUUID();

        final SharedResultsCommandResultLineV2 resultLine1 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(sharedTime)
                .withOffenceId(randomUUID())
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine1Id)
                .withResultDefinitionId(UUID.randomUUID())
                .withShadowListed(true)
                .build();

        final SharedResultsCommandResultLineV2 resultLine2 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(sharedTime)
                .withLevel(OFFENCE)
                .withCategory("F")
                .withPrompts(emptyList())
                .withResultLineId(resultLine2Id)
                .withResultDefinitionId(UUID.randomUUID())
                .withShadowListed(true)
                .build();

        final List<SharedResultsCommandResultLineV2> resultLines = Arrays.asList(resultLine1, resultLine2);

        final DelegatedPowers courtClerk = DelegatedPowers.delegatedPowers().withFirstName(STRING.next())
                .withLastName(STRING.next())
                .withUserId(randomUUID())
                .build();

        final Stream<Object> eventStreams = resultsSharedDelegate.shareResultForDay(hearingId, courtClerk, sharedTime, resultLines, emptyList(), emptyList(), youthCourt, hearingDay, 1);

        final List<Object> eventCollection = eventStreams.toList();
        assertThat(eventCollection.size(), is(2));

        final ResultsSharedSuccess resultsSharedSuccess = (ResultsSharedSuccess) eventCollection.get(0);
        assertNotNull(resultsSharedSuccess);
        final ResultsSharedV3 resultsSharedV3 = (ResultsSharedV3) eventCollection.get(1);
        assertThat(resultsSharedV3.getHearingDay(), is(hearingDay));
        assertThat(resultsSharedV3.getTargets().size(), is(2));
        assertThat(resultsSharedV3.getTargets().stream().noneMatch(t -> Boolean.TRUE.equals(t.getApplicationFinalised())), is(true));
    }

    @Test
    public void shouldSetApplicationFinalisedFlagNullWhenTargetApplicationResultLineDeleted() {
        final UUID hearingId = randomUUID();
        final LocalDate hearingDay = LocalDate.of(2022, 02, 02);
        final ZonedDateTime sharedTime = ZonedDateTime.now();
        final YouthCourt youthCourt = YouthCourt.youthCourt()
                .withYouthCourtId(randomUUID())
                .build();

        final UUID resultLine1Id = randomUUID();
        final UUID resultLine2Id = randomUUID();
        final UUID applicationId = randomUUID();

        final SharedResultsCommandResultLineV2 resultLine1 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(sharedTime)
                .withOffenceId(randomUUID())
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine1Id)
                .withResultDefinitionId(UUID.randomUUID())
                .withShadowListed(true)
                .build();

        final SharedResultsCommandResultLineV2 resultLine2 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(sharedTime)
                .withApplicationIds(applicationId)
                .withLevel(OFFENCE)
                .withCategory("F")
                .withIsDeleted(Boolean.TRUE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine2Id)
                .withResultDefinitionId(UUID.randomUUID())
                .withShadowListed(true)
                .build();

        final List<SharedResultsCommandResultLineV2> resultLines = Arrays.asList(resultLine1, resultLine2);

        final DelegatedPowers courtClerk = DelegatedPowers.delegatedPowers().withFirstName(STRING.next())
                .withLastName(STRING.next())
                .withUserId(randomUUID())
                .build();

        final Stream<Object> eventStreams = resultsSharedDelegate.shareResultForDay(hearingId, courtClerk, sharedTime, resultLines, emptyList(), emptyList(), youthCourt, hearingDay, 1);

        final List<Object> eventCollection = eventStreams.toList();
        assertThat(eventCollection.size(), is(2));

        final ResultsSharedSuccess resultsSharedSuccess = (ResultsSharedSuccess) eventCollection.get(0);
        assertNotNull(resultsSharedSuccess);
        final ResultsSharedV3 resultsSharedV3 = (ResultsSharedV3) eventCollection.get(1);
        assertThat(resultsSharedV3.getHearingDay(), is(hearingDay));
        assertThat(resultsSharedV3.getTargets().size(), is(2));
        assertThat(resultsSharedV3.getTargets().stream().allMatch(t -> isNull(t.getApplicationFinalised())), is(true));
    }

    @Test
    public void shouldSetApplicationFinalisedWhenApplicationInitiallyRefusedAndThenAmendedToGranted() {
        final UUID hearingId = randomUUID();
        final LocalDate hearingDay = LocalDate.of(2022, 02, 02);
        final ZonedDateTime sharedTime = ZonedDateTime.now();
        final YouthCourt youthCourt = YouthCourt.youthCourt()
                .withYouthCourtId(randomUUID())
                .build();

        final UUID applicationId = randomUUID();
        final UUID resultLineId = randomUUID();

        final SharedResultsCommandResultLineV2 resultLineApp = getResultLineAmended(applicationId, resultLineId, Boolean.FALSE, "rfsd");

        final SharedResultsCommandResultLineV2 resultLineOffence = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withApplicationIds(applicationId)
                .withLevel(OFFENCE)
                .withCategory("F")
                .withPrompts(emptyList())
                .withResultLineId(resultLineId)
                .withResultDefinitionId(UUID.randomUUID())
                .withOffenceId(randomUUID())
                .withShadowListed(true)
                .withShortCode("fo")
                .build();

        final List<SharedResultsCommandResultLineV2> resultLines = Arrays.asList(resultLineApp, resultLineOffence);
        final DelegatedPowers courtClerk = DelegatedPowers.delegatedPowers().withFirstName(STRING.next()).withLastName(STRING.next()).withUserId(randomUUID()).build();

        final Stream<Object> eventStreams = resultsSharedDelegate.shareResultForDay(hearingId, courtClerk, sharedTime, resultLines, emptyList(), emptyList(), youthCourt, hearingDay, 1);

        final List<Object> eventCollection = eventStreams.toList();
        assertThat(eventCollection.size(), is(2));
        final ResultsSharedV3 resultsSharedV3 = (ResultsSharedV3) eventCollection.get(1);
        assertThat(resultsSharedV3.getTargets().size(), is(1));
        assertThat(resultsSharedV3.getTargets().get(0).getApplicationFinalised(), is(true));

        final SharedResultsCommandResultLineV2 resultLineAmended = getResultLineAmended(applicationId, resultLineId, Boolean.TRUE, "rfsd");
        final SharedResultsCommandResultLineV2 resultLineGranted = getResultLineAmended(applicationId, resultLineId, Boolean.FALSE, "g");

        final List<SharedResultsCommandResultLineV2> resultLinesWithAmendment = Arrays.asList(resultLineAmended, resultLineGranted);

        final Stream<Object> eventStreamsForAmendment = resultsSharedDelegate.shareResultForDay(hearingId, courtClerk, sharedTime, resultLinesWithAmendment, emptyList(), emptyList(), youthCourt, hearingDay, 1);
        final List<Object> events = eventStreamsForAmendment.toList();
        assertThat(eventCollection.size(), is(2));
        final ResultsSharedV3 resultsSharedV3Amended = (ResultsSharedV3) events.get(1);
        assertThat(resultsSharedV3Amended.getTargets().size(), is(1));
        assertThat(resultsSharedV3Amended.getTargets().get(0).getApplicationFinalised(), is(true));
    }

    @Test
    public void handleResultsSharedV3ShouldCreateCustodyTimeLimitClockStoppedWhenGuiltyTypeVerdict() throws IOException {
        final ResultsSharedV3 resultsShared = fileResourceObjectMapper.convertFromFile("json/verdictResultsShared.json", ResultsSharedV3.class);
        resultsSharedDelegate.handleResultsSharedV3(resultsShared);
        final Stream<Object> eventStreams = hearingAggregate.stopCustodyTimeLimitClock(emptyList(), resultsShared.getHearing());
        final List<Object> eventCollection = eventStreams.collect(toList());
        assertThat(eventCollection.size(), is(1));
        final CustodyTimeLimitClockStopped custodyTimeLimitClockStopped = (CustodyTimeLimitClockStopped) eventCollection.get(0);
        assertThat(custodyTimeLimitClockStopped.getHearingId().toString(), is("1800ad1e-fed9-4921-a6d6-ed5d87cf2004"));
    }

    @Test
    void shouldHandleApplicationFinalisedOnTargetUpdated() {
        final UUID hearingId = randomUUID();
        final LocalDate hearingDay = LocalDate.now();
        final ZonedDateTime sharedTime = ZonedDateTime.now();
        final YouthCourt youthCourt = YouthCourt.youthCourt()
                .withYouthCourtId(randomUUID())
                .build();

        final UUID resultLine1Id = randomUUID();
        final UUID resultLine2Id = randomUUID();
        final UUID applicationId = randomUUID();

        final SharedResultsCommandResultLineV2 resultLine1 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(sharedTime)
                .withOffenceId(randomUUID())
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine1Id)
                .withResultDefinitionId(UUID.randomUUID())
                .withShadowListed(true)
                .build();

        final SharedResultsCommandResultLineV2 resultLine2 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(sharedTime)
                .withApplicationIds(applicationId)
                .withLevel(OFFENCE)
                .withCategory("F")
                .withPrompts(emptyList())
                .withResultLineId(resultLine2Id)
                .withResultDefinitionId(UUID.randomUUID())
                .withShortCode("g")
                .build();

        final SharedResultsCommandResultLineV2 resultLine3 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(sharedTime)
                .withApplicationIds(applicationId)
                .withLevel(OFFENCE)
                .withCategory("F")
                .withPrompts(emptyList())
                .withResultLineId(resultLine2Id)
                .withResultDefinitionId(UUID.randomUUID())
                .withShortCode("stdec")
                .build();

        final List<SharedResultsCommandResultLineV2> resultLines = Arrays.asList(resultLine1, resultLine2, resultLine3);

        final DelegatedPowers courtClerk = DelegatedPowers.delegatedPowers().withFirstName(STRING.next())
                .withLastName(STRING.next())
                .withUserId(randomUUID())
                .build();

        final Stream<Object> eventStreams = resultsSharedDelegate.shareResultForDay(hearingId, courtClerk, sharedTime, resultLines, emptyList(), emptyList(), youthCourt, hearingDay, 1);
        final List<Object> eventCollection = eventStreams.toList();
        final ResultsSharedV3 resultsSharedV3 = (ResultsSharedV3) eventCollection.get(1);
        resultsSharedDelegate.handleResultsSharedV3(resultsSharedV3);

        final UUID targetId = resultsSharedV3.getTargets().get(0).getTargetId();
        final UUID targetId2 = resultsSharedV3.getTargets().get(1).getTargetId();
        resultsSharedDelegate.handleApplicationFinalisedOnTargetUpdated(new ApplicationFinalisedOnTargetUpdated(targetId, hearingId, hearingDay, true ));
        resultsSharedDelegate.handleApplicationFinalisedOnTargetUpdated(new ApplicationFinalisedOnTargetUpdated(targetId2, hearingId, hearingDay, false ));

        assertThat(hearingAggregateMomento.getMultiDaySavedTargets().get(hearingDay).get(targetId).getApplicationFinalised(), is(true));
        assertThat(hearingAggregateMomento.getMultiDaySavedTargets().get(hearingDay).get(targetId2).getApplicationFinalised(), is(false));
    }

    @Test
    public void shouldOmitEmptyProsecutionCasesFromSharedHearingAndRestoreEmptyListOnApply() {
        final UUID hearingId = randomUUID();
        final UUID caseId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID offenceId = randomUUID();
        final List<ProsecutionCase> prosecutionCases = new ArrayList<>();
        prosecutionCases.add(prosecutionCaseWithOffence(caseId, defendantId, offenceId));
        hearingAggregateMomento.getHearing().setProsecutionCases(prosecutionCases);

        new HearingDelegate(hearingAggregateMomento).handleHearingExtended(new HearingExtended(hearingId, null, null, null,
                CourtApplication.courtApplication()
                        .withId(randomUUID())
                        .withCourtApplicationCases(singletonList(CourtApplicationCase.courtApplicationCase()
                                .withOffences(singletonList(Offence.offence().withId(offenceId).withProceedingsConcluded(true).build()))
                                .build()))
                        .build(),
                null, null));

        final List<ProsecutionCase> casesAfterExtend = hearingAggregateMomento.getHearing().getProsecutionCases();
        assertThat(casesAfterExtend.isEmpty(), is(true));

        final LocalDate hearingDay = LocalDate.now();
        final List<Object> eventCollection = resultsSharedDelegate.shareResultForDay(hearingId, getDelegatedPowers(), ZonedDateTime.now(),
                getSharedResultsCommandResultLineV2s(ZonedDateTime.now()), emptyList(), emptyList(), getYouthCourt(), hearingDay, 1).toList();
        final ResultsSharedV3 resultsSharedV3 = (ResultsSharedV3) eventCollection.get(1);

        assertThat(resultsSharedV3.getHearing().getProsecutionCases(), nullValue());
        assertThat(hearingAggregateMomento.getHearing().getProsecutionCases(), sameInstance(casesAfterExtend));

        resultsSharedDelegate.handleResultsSharedV3(resultsSharedV3);

        assertThat(resultsSharedV3.getHearing().getProsecutionCases(), nullValue());
        assertThat(hearingAggregateMomento.getHearing(), not(sameInstance(resultsSharedV3.getHearing())));
        assertThat(hearingAggregateMomento.getHearing().getProsecutionCases(), notNullValue());
        assertThat(hearingAggregateMomento.getHearing().getProsecutionCases().isEmpty(), is(true));
    }

    @Test
    public void shouldOmitEmptyProsecutionCasesFromResultsSharedV2() {
        final List<ProsecutionCase> prosecutionCases = new ArrayList<>();
        hearingAggregateMomento.getHearing().setProsecutionCases(prosecutionCases);

        final LocalDate hearingDay = LocalDate.now();
        final List<Object> eventCollection = resultsSharedDelegate.shareResultsV2(randomUUID(), getDelegatedPowers(), ZonedDateTime.now(),
                getSharedResultsCommandResultLineV2s(ZonedDateTime.now()), emptyList(), hearingDay).toList();
        final ResultsSharedV2 resultsSharedV2 = (ResultsSharedV2) eventCollection.get(0);

        assertThat(resultsSharedV2.getHearing().getProsecutionCases(), nullValue());
        assertThat(hearingAggregateMomento.getHearing().getProsecutionCases(), sameInstance(prosecutionCases));
    }

    @Test
    public void shouldKeepProsecutionCasesOnSharedHearingWhenCasesRemain() {
        final UUID caseId = randomUUID();
        hearingAggregateMomento.getHearing().setProsecutionCases(new ArrayList<>(singletonList(
                prosecutionCaseWithOffence(caseId, randomUUID(), randomUUID()))));

        final LocalDate hearingDay = LocalDate.now();
        final List<Object> eventCollection = resultsSharedDelegate.shareResultForDay(randomUUID(), getDelegatedPowers(), ZonedDateTime.now(),
                getSharedResultsCommandResultLineV2s(ZonedDateTime.now()), emptyList(), emptyList(), getYouthCourt(), hearingDay, 1).toList();
        final ResultsSharedV3 resultsSharedV3 = (ResultsSharedV3) eventCollection.get(1);

        assertThat(resultsSharedV3.getHearing().getProsecutionCases().size(), is(1));
        assertThat(resultsSharedV3.getHearing().getProsecutionCases().get(0).getId(), is(caseId));
    }

    private ProsecutionCase prosecutionCaseWithOffence(final UUID caseId, final UUID defendantId, final UUID offenceId) {
        final List<Offence> offences = new ArrayList<>();
        offences.add(Offence.offence().withId(offenceId).build());
        final List<Defendant> defendants = new ArrayList<>();
        defendants.add(Defendant.defendant()
                .withId(defendantId)
                .withOffences(offences)
                .build());
        return ProsecutionCase.prosecutionCase()
                .withId(caseId)
                .withDefendants(defendants)
                .build();
    }

    private YouthCourt getYouthCourt() {
        return YouthCourt.youthCourt()
                .withYouthCourtId(randomUUID())
                .build();
    }

    private DelegatedPowers getDelegatedPowers() {
        return DelegatedPowers.delegatedPowers().withFirstName(STRING.next())
                .withLastName(STRING.next())
                .withUserId(randomUUID())
                .build();
    }

    private List<SharedResultsCommandResultLineV2> getSharedResultsCommandResultLineV2s(final ZonedDateTime sharedTime) {
        final UUID resultLine1Id = randomUUID();
        final SharedResultsCommandResultLineV2 resultLine1 = SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(sharedTime)
                .withLevel(OFFENCE)
                .withPrompts(emptyList())
                .withResultLineId(resultLine1Id)
                .withResultDefinitionId(randomUUID())
                .build();


        final List<SharedResultsCommandResultLineV2> resultLines = Arrays.asList(resultLine1);
        return resultLines;
    }

    private static SharedResultsCommandResultLineV2 getResultLineAmended(final UUID applicationId, final UUID resultLineId, final boolean isDeleted, final String shortCode) {
        return SharedResultsCommandResultLineV2.sharedResultsCommandResultLine()
                .withAmendmentDate(ZonedDateTime.now())
                .withApplicationIds(applicationId)
                .withLevel(OFFENCE)
                .withCategory("F")
                .withIsDeleted(isDeleted)
                .withPrompts(emptyList())
                .withResultLineId(resultLineId)
                .withResultDefinitionId(UUID.randomUUID())
                .withShadowListed(true)
                .withShortCode(shortCode)
                .build();
    }

    public static Stream<Arguments> applicationResultsFinalisedStatus() {
        return Stream.of(
                Arguments.of("F", true),
                Arguments.of("I", null),
                Arguments.of("A", null)
        );
    }

}
