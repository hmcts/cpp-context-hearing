package uk.gov.moj.cpp.hearing.domain.aggregate;

import static java.util.Arrays.asList;
import static java.util.Collections.singletonList;
import static java.util.UUID.randomUUID;
import static org.hamcrest.CoreMatchers.instanceOf;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.InitiateHearingCommandTemplates.standardInitiateHearingTemplate;

import uk.gov.justice.core.courts.ApplicantCounsel;
import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.CourtApplicationCase;
import uk.gov.justice.core.courts.CourtApplicationParty;
import uk.gov.justice.core.courts.CourtApplicationType;
import uk.gov.justice.core.courts.CourtOrder;
import uk.gov.justice.core.courts.CourtOrderOffence;
import uk.gov.justice.core.courts.DefenceCounsel;
import uk.gov.justice.core.courts.DefendantCase;
import uk.gov.justice.core.courts.Hearing;
import uk.gov.justice.core.courts.MasterDefendant;
import uk.gov.justice.core.courts.Offence;
import uk.gov.justice.core.courts.OffenceActiveOrder;
import uk.gov.justice.core.courts.Organisation;
import uk.gov.justice.core.courts.ProsecutingAuthority;
import uk.gov.justice.core.courts.ProsecutionCaseIdentifier;
import uk.gov.justice.core.courts.ProsecutionCounsel;
import uk.gov.justice.core.courts.RespondentCounsel;
import uk.gov.moj.cpp.hearing.domain.event.ApplicantCounselAdded;
import uk.gov.moj.cpp.hearing.domain.event.CounselCheckInRecorded;
import uk.gov.moj.cpp.hearing.domain.event.CounselCheckInRecorded.Outcome;
import uk.gov.moj.cpp.hearing.domain.event.CounselCheckInRecorded.RecordedAs;
import uk.gov.moj.cpp.hearing.domain.event.CounselCheckInRecorded.RequestedAs;
import uk.gov.moj.cpp.hearing.domain.event.CounselCheckInRecorded.Result;
import uk.gov.moj.cpp.hearing.domain.event.DefenceCounselAdded;
import uk.gov.moj.cpp.hearing.domain.event.DefenceCounselChangeIgnored;
import uk.gov.moj.cpp.hearing.domain.event.HearingInitiated;
import uk.gov.moj.cpp.hearing.domain.event.ProsecutionCounselAdded;
import uk.gov.moj.cpp.hearing.domain.event.RespondentCounselAdded;
import uk.gov.moj.cpp.hearing.domain.event.RespondentCounselUpdated;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * CAD-2010: a check-in on a hearing with court applications and no prosecution cases is recorded as applicant or
 * respondent counsel; the defence advocate takes the side of the party holding the defendant and the prosecution
 * advocate the other side. Scenarios follow the CAD-1599.xlsx test matrix.
 */
class HearingAggregateCounselCheckInTest {

    private static final LocalDate TODAY = LocalDate.now();

    private final UUID hearingId = randomUUID();
    private final UUID caseId = randomUUID();
    private final UUID defendantId = randomUUID();
    private final UUID prosecutionAuthorityId = randomUUID();

    // ── CAD-1599.xlsx matrix: one row per application type ─────────────────

    /**
     * The application shapes of the CAD-1599.xlsx test matrix (5 application types, re-opening from either side)
     * plus AC3 and D13. The hearing never holds the linked case, so every row is recorded as applicant or
     * respondent counsel: the defence advocate on the side of the party holding the defendant, the prosecution
     * advocate on the other side.
     */
    enum Scenario {
        STAT_DEC(RecordedAs.APPLICANT),
        APPEAL(RecordedAs.APPLICANT),
        REOPENING_BY_DEFENDANT(RecordedAs.APPLICANT),
        REOPENING_BY_PROSECUTION(RecordedAs.RESPONDENT),
        BREACH(RecordedAs.RESPONDENT),
        POCA(RecordedAs.RESPONDENT),
        /** AC3: NOT_APPLICABLE (special measures) on an inactive case, made by the defendant. */
        NOT_APPLICABLE_ON_INACTIVE_CASE(RecordedAs.APPLICANT),
        /** D13: NOT_APPLICABLE on an ACTIVE case that progression left off the hearing. */
        NOT_APPLICABLE_ON_ACTIVE_CASE_LEFT_OFF_THE_HEARING(RecordedAs.RESPONDENT);

        private final RecordedAs defenceSide;

        Scenario(final RecordedAs defenceSide) {
            this.defenceSide = defenceSide;
        }

        RecordedAs prosecutionSide() {
            return defenceSide == RecordedAs.APPLICANT ? RecordedAs.RESPONDENT : RecordedAs.APPLICANT;
        }
    }

    @ParameterizedTest
    @EnumSource(Scenario.class)
    void xlsxMatrix_defenceTakesTheDefendantsSideAndProsecutionTheOtherSide(final Scenario scenario) {
        final CourtApplicationParty defendant = defendantParty();
        final CourtApplicationParty otherSide = switch (scenario) {
            case BREACH -> organisationParty("Probation");
            default -> prosecutorParty(prosecutionAuthorityId);
        };
        final HearingAggregate aggregate = applicationHearing(scenarioApplication(scenario, defendant, otherSide));

        final List<Object> defence = aggregate.addDefenceCounsel(defenceCounsel("Max", "Patel", TODAY), hearingId).toList();
        final List<Object> prosecution = aggregate.addProsecutionCounsel(prosecutionCounsel("Fred", "Bloggs", TODAY), hearingId).toList();

        assertThat(partyIds(defence, scenario.defenceSide), is(singletonList(defendant.getId())));
        assertOutcome(defence, RequestedAs.DEFENCE, scenario.defenceSide, Result.ADDED);
        assertThat(partyIds(prosecution, scenario.prosecutionSide()), is(singletonList(otherSide.getId())));
        assertOutcome(prosecution, RequestedAs.PROSECUTION, scenario.prosecutionSide(), Result.ADDED);
    }

    @Test
    void childApplication_shouldRecordTheRoleOfTheDefendantInEachApplication() {
        final CourtApplicationParty applicantDefendant = defendantParty();
        final CourtApplicationParty respondentDefendant = defendantParty();
        final CourtApplicationParty probation = organisationParty("Probation");
        final CourtApplication parent = application(applicantDefendant, null, prosecutorParty(prosecutionAuthorityId));
        final CourtApplication child = CourtApplication.courtApplication()
                .withValuesFrom(courtOrderApplication(probation, respondentDefendant, respondentDefendant))
                .withParentApplicationId(parent.getId())
                .build();
        final HearingAggregate aggregate = applicationHearing(parent, child);

        final List<Object> defence = aggregate.addDefenceCounsel(defenceCounsel("Max", "Patel", TODAY), hearingId).toList();

        assertThat(applicantCounselAdded(defence).getApplicants(), is(singletonList(applicantDefendant.getId())));
        assertThat(respondentCounselAdded(defence).getRespondents(), is(singletonList(respondentDefendant.getId())));
        assertThat(checkInRecorded(defence).getOutcomes().stream().map(Outcome::getRecordedAs).toList(),
                containsInAnyOrder(RecordedAs.APPLICANT, RecordedAs.RESPONDENT));
    }

    @Test
    void childApplicationOnly_shouldRecordDefenceAsRespondentAndProsecutionAsApplicant() {
        final CourtApplicationParty defendant = defendantParty();
        final CourtApplicationParty probation = organisationParty("Probation");
        final CourtApplication child = CourtApplication.courtApplication()
                .withValuesFrom(courtOrderApplication(probation, defendant, defendant))
                .withParentApplicationId(randomUUID())
                .build();
        final HearingAggregate aggregate = applicationHearing(child);

        final List<Object> defence = aggregate.addDefenceCounsel(defenceCounsel("Max", "Patel", TODAY), hearingId).toList();
        final List<Object> prosecution = aggregate.addProsecutionCounsel(prosecutionCounsel("Fred", "Bloggs", TODAY), hearingId).toList();

        assertThat(respondentCounselAdded(defence).getRespondents(), is(singletonList(defendant.getId())));
        assertThat(applicantCounselAdded(prosecution).getApplicants(), is(singletonList(probation.getId())));
    }

    // ── defence and prosecution sides per application type ──────────────────

    @Test
    void statDec_defenceIsApplicantAndProsecutionIsRespondent() {
        final CourtApplicationParty defendant = defendantParty();
        final CourtApplicationParty prosecutor = prosecutorParty(prosecutionAuthorityId);
        final HearingAggregate aggregate = applicationHearing(application(defendant, null, prosecutor));

        final List<Object> defence = aggregate.addDefenceCounsel(defenceCounsel("Max", "Patel", TODAY), hearingId).toList();
        final List<Object> prosecution = aggregate.addProsecutionCounsel(prosecutionCounsel("Fred", "Bloggs", TODAY), hearingId).toList();

        assertThat(applicantCounselAdded(defence).getApplicants(), is(singletonList(defendant.getId())));
        assertOutcome(defence, RequestedAs.DEFENCE, RecordedAs.APPLICANT, Result.ADDED);
        assertThat(respondentCounselAdded(prosecution).getRespondents(), is(singletonList(prosecutor.getId())));
        assertOutcome(prosecution, RequestedAs.PROSECUTION, RecordedAs.RESPONDENT, Result.ADDED);
    }

    @Test
    void breach_defenceIsRespondentAndProsecutionIsTheApplicantWhoeverItIs() {
        final CourtApplicationParty probation = organisationParty("Probation");
        final CourtApplicationParty defendant = defendantParty();
        final HearingAggregate aggregate = applicationHearing(courtOrderApplication(probation, defendant, defendant));

        final List<Object> defence = aggregate.addDefenceCounsel(defenceCounsel("Max", "Patel", TODAY), hearingId).toList();
        final List<Object> prosecution = aggregate.addProsecutionCounsel(prosecutionCounsel("Fred", "Bloggs", TODAY), hearingId).toList();

        assertThat(respondentCounselAdded(defence).getRespondents(), is(singletonList(defendant.getId())));
        assertThat(applicantCounselAdded(prosecution).getApplicants(), is(singletonList(probation.getId())));
    }

    @Test
    void poca_defenceIsRespondentAndProsecutionIsApplicant() {
        final CourtApplicationParty prosecutor = prosecutorParty(prosecutionAuthorityId);
        final CourtApplicationParty defendant = defendantParty();
        final HearingAggregate aggregate = applicationHearing(application(prosecutor, null, defendant));

        final List<Object> defence = aggregate.addDefenceCounsel(defenceCounsel("Max", "Patel", TODAY), hearingId).toList();
        final List<Object> prosecution = aggregate.addProsecutionCounsel(prosecutionCounsel("Fred", "Bloggs", TODAY), hearingId).toList();

        assertThat(respondentCounselAdded(defence).getRespondents(), is(singletonList(defendant.getId())));
        assertThat(applicantCounselAdded(prosecution).getApplicants(), is(singletonList(prosecutor.getId())));
    }

    @Test
    void subjectOnly_defenceIsRespondentCounselForTheSubject() {
        final CourtApplicationParty probation = organisationParty("Probation");
        final CourtApplicationParty defendant = defendantParty();
        final HearingAggregate aggregate = applicationHearing(application(probation, defendant));

        final List<Object> defence = aggregate.addDefenceCounsel(defenceCounsel("Max", "Patel", TODAY), hearingId).toList();

        assertThat(respondentCounselAdded(defence).getRespondents(), is(singletonList(defendant.getId())));
    }

    @Test
    void shouldMatchDefendantByMasterDefendantId() {
        final CourtApplicationParty defendant = CourtApplicationParty.courtApplicationParty().withId(randomUUID())
                .withMasterDefendant(MasterDefendant.masterDefendant().withMasterDefendantId(defendantId).build())
                .build();
        final HearingAggregate aggregate = applicationHearing(application(defendant, null, prosecutorParty(prosecutionAuthorityId)));

        final List<Object> defence = aggregate.addDefenceCounsel(defenceCounsel("Max", "Patel", TODAY), hearingId).toList();

        assertThat(applicantCounselAdded(defence).getApplicants(), is(singletonList(defendant.getId())));
    }

    @Test
    void shouldCopyCounselDetailsWithoutMiddleNameOrUserId() {
        final HearingAggregate aggregate = applicationHearing(application(defendantParty(), null, prosecutorParty(prosecutionAuthorityId)));
        final DefenceCounsel defenceCounsel = defenceCounsel("Max", "Patel", TODAY);

        final ApplicantCounsel applicantCounsel = applicantCounselAdded(aggregate.addDefenceCounsel(defenceCounsel, hearingId).toList());

        assertThat(applicantCounsel.getId(), is(defenceCounsel.getId()));
        assertThat(applicantCounsel.getTitle(), is(defenceCounsel.getTitle()));
        assertThat(applicantCounsel.getFirstName(), is("Max"));
        assertThat(applicantCounsel.getLastName(), is("Patel"));
        assertThat(applicantCounsel.getMiddleName(), is((String) null));
        assertThat(applicantCounsel.getStatus(), is("Defence"));
        assertThat(applicantCounsel.getAttendanceDays(), is(singletonList(TODAY)));
    }

    // ── AC11: one defendant, different roles across applications ────────────

    @Test
    void shouldRecordEachRoleWhenTheDefendantHasDifferentRolesAcrossApplications() {
        final CourtApplicationParty applicantDefendant = defendantParty();
        final CourtApplicationParty respondentDefendant = defendantParty();
        final HearingAggregate aggregate = applicationHearing(
                application(applicantDefendant, null, prosecutorParty(prosecutionAuthorityId)),
                application(organisationParty("Probation"), null, respondentDefendant));

        final List<Object> events = aggregate.addDefenceCounsel(defenceCounsel("Max", "Patel", TODAY), hearingId).toList();

        assertThat(events, hasSize(3));
        assertThat(applicantCounselAdded(events).getApplicants(), is(singletonList(applicantDefendant.getId())));
        assertThat(respondentCounselAdded(events).getRespondents(), is(singletonList(respondentDefendant.getId())));
        final CounselCheckInRecorded recorded = checkInRecorded(events);
        assertThat(recorded.getOutcomes().stream().map(Outcome::getRecordedAs).toList(),
                containsInAnyOrder(RecordedAs.APPLICANT, RecordedAs.RESPONDENT));
    }

    // ── prosecution respondent choice (D5) ──────────────────────────────────

    @Test
    void prosecution_shouldPreferTheRespondentOfTheCaseProsecutionAuthority() {
        final CourtApplicationParty caseAuthority = prosecutorParty(prosecutionAuthorityId);
        final CourtApplicationParty otherAuthority = prosecutorParty(randomUUID());
        final HearingAggregate aggregate = applicationHearing(
                application(defendantParty(), null, otherAuthority, caseAuthority, organisationParty("Victim")));

        final List<Object> events = aggregate.addProsecutionCounsel(prosecutionCounsel("Fred", "Bloggs", TODAY), hearingId).toList();

        assertThat(respondentCounselAdded(events).getRespondents(), is(singletonList(caseAuthority.getId())));
    }

    @Test
    void prosecution_shouldUseEveryProsecutingAuthorityWhenNoneIsTheCaseAuthority() {
        final CourtApplicationParty firstAuthority = prosecutorParty(randomUUID());
        final CourtApplicationParty secondAuthority = prosecutorParty(randomUUID());
        final HearingAggregate aggregate = applicationHearing(
                application(defendantParty(), null, firstAuthority, organisationParty("Victim"), secondAuthority));

        final List<Object> events = aggregate.addProsecutionCounsel(prosecutionCounsel("Fred", "Bloggs", TODAY), hearingId).toList();

        assertThat(respondentCounselAdded(events).getRespondents(), is(asList(firstAuthority.getId(), secondAuthority.getId())));
    }

    @Test
    void prosecution_shouldUseEveryRespondentWhenNoneIsAProsecutingAuthority() {
        final CourtApplicationParty firstRespondent = organisationParty("Council");
        final CourtApplicationParty secondRespondent = organisationParty("Victim");
        final HearingAggregate aggregate = applicationHearing(
                application(defendantParty(), null, firstRespondent, secondRespondent));

        final List<Object> events = aggregate.addProsecutionCounsel(prosecutionCounsel("Fred", "Bloggs", TODAY), hearingId).toList();

        assertThat(respondentCounselAdded(events).getRespondents(), is(asList(firstRespondent.getId(), secondRespondent.getId())));
    }

    @Test
    void prosecution_shouldIgnoreCaseNotLinkedToAnyApplication() {
        final HearingAggregate aggregate = applicationHearing(application(defendantParty(), null, prosecutorParty(prosecutionAuthorityId)));
        final ProsecutionCounsel prosecutionCounsel = ProsecutionCounsel.prosecutionCounsel()
                .withValuesFrom(prosecutionCounsel("Fred", "Bloggs", TODAY))
                .withProsecutionCases(singletonList(randomUUID()))
                .build();

        final List<Object> events = aggregate.addProsecutionCounsel(prosecutionCounsel, hearingId).toList();

        assertThat(events, hasSize(1));
        assertThat(events.get(0), instanceOf(uk.gov.moj.cpp.hearing.domain.event.ProsecutionCounselChangeIgnored.class));
    }

    // ── AC10: duplicates (D9) ───────────────────────────────────────────────

    @Test
    void shouldReportAlreadyRecordedWhenTheSameAdvocateChecksInAgainTheSameDay() {
        final HearingAggregate aggregate = applicationHearing(application(defendantParty(), null, prosecutorParty(prosecutionAuthorityId)));
        final List<Object> first = aggregate.addDefenceCounsel(defenceCounsel("Max", "Patel", TODAY), hearingId).toList();

        final List<Object> again = aggregate.addDefenceCounsel(defenceCounsel(" max ", "PATEL", TODAY), hearingId).toList();

        assertThat(again, hasSize(1));
        assertOutcome(again, RequestedAs.DEFENCE, RecordedAs.APPLICANT, Result.ALREADY_RECORDED);
        assertThat(checkInRecorded(again).getOutcomes().get(0).getCounselId(), is(applicantCounselAdded(first).getId()));
    }

    @Test
    void shouldMergePartiesWhenAnotherRowMapsTheSameAdvocateToAnotherParty() {
        final UUID otherCaseId = randomUUID();
        final CourtApplicationParty firstAuthority = prosecutorParty(prosecutionAuthorityId);
        final CourtApplicationParty secondAuthority = prosecutorParty(randomUUID());
        final CourtApplication first = application(defendantParty(), null, firstAuthority);
        final CourtApplication second = CourtApplication.courtApplication().withValuesFrom(
                        application(defendantParty(otherCaseId), null, secondAuthority))
                .withCourtApplicationCases(singletonList(applicationCase(otherCaseId, randomUUID())))
                .build();
        final HearingAggregate aggregate = applicationHearing(first, second);
        aggregate.addProsecutionCounsel(prosecutionCounsel("Fred", "Bloggs", TODAY), hearingId).toList();

        final ProsecutionCounsel secondRow = ProsecutionCounsel.prosecutionCounsel()
                .withValuesFrom(prosecutionCounsel("Fred", "Bloggs", TODAY))
                .withProsecutionCases(singletonList(otherCaseId))
                .build();
        final List<Object> events = aggregate.addProsecutionCounsel(secondRow, hearingId).toList();

        assertThat(events, hasSize(2));
        final RespondentCounsel merged = ((RespondentCounselUpdated) events.get(0)).getRespondentCounsel();
        assertThat(merged.getRespondents(), is(asList(firstAuthority.getId(), secondAuthority.getId())));
        assertOutcome(events, RequestedAs.PROSECUTION, RecordedAs.RESPONDENT, Result.MERGED);
    }

    @Test
    void shouldRecordANewCounselWhenTheAdvocateChecksInOnAnotherDay() {
        final HearingAggregate aggregate = applicationHearing(application(defendantParty(), null, prosecutorParty(prosecutionAuthorityId)));
        aggregate.addDefenceCounsel(defenceCounsel("Max", "Patel", TODAY), hearingId).toList();

        final List<Object> nextDay = aggregate.addDefenceCounsel(defenceCounsel("Max", "Patel", TODAY.plusDays(1)), hearingId).toList();

        assertThat(nextDay.get(0), instanceOf(ApplicantCounselAdded.class));
        assertOutcome(nextDay, RequestedAs.DEFENCE, RecordedAs.APPLICANT, Result.ADDED);
    }

    // ── failures ────────────────────────────────────────────────────────────

    @Test
    void shouldIgnoreDefenceCounselWhenNoApplicationPartyHoldsTheDefendant() {
        final HearingAggregate aggregate = applicationHearing(application(defendantParty(), null, prosecutorParty(prosecutionAuthorityId)));
        final DefenceCounsel stranger = DefenceCounsel.defenceCounsel()
                .withValuesFrom(defenceCounsel("Max", "Patel", TODAY))
                .withDefendants(singletonList(randomUUID()))
                .build();

        final List<Object> events = aggregate.addDefenceCounsel(stranger, hearingId).toList();

        assertThat(events, hasSize(1));
        final DefenceCounselChangeIgnored ignored = (DefenceCounselChangeIgnored) events.get(0);
        assertThat(ignored.getReason(), startsWith("Defendant(s) not on hearing"));
        assertThat(ignored.getCaseURN(), is("APPREF1"));
    }

    // ── AC6 / AC7: active case on the hearing keeps defence and prosecution ─

    @Test
    void activeCaseApplicationHearing_shouldKeepDefenceAndProsecutionCounsel() {
        final Hearing caseHearing = standardInitiateHearingTemplate().getHearing();
        final Hearing hearing = Hearing.hearing().withValuesFrom(caseHearing)
                .withCourtApplications(singletonList(application(defendantParty(), null, prosecutorParty(prosecutionAuthorityId))))
                .build();
        final HearingAggregate aggregate = new HearingAggregate();
        aggregate.apply(new HearingInitiated(hearing));
        final UUID caseDefendantId = caseHearing.getProsecutionCases().get(0).getDefendants().get(0).getId();
        final DefenceCounsel defenceCounsel = DefenceCounsel.defenceCounsel()
                .withValuesFrom(defenceCounsel("Max", "Patel", TODAY))
                .withDefendants(singletonList(caseDefendantId))
                .build();
        final ProsecutionCounsel prosecutionCounsel = ProsecutionCounsel.prosecutionCounsel()
                .withValuesFrom(prosecutionCounsel("Fred", "Bloggs", TODAY))
                .withProsecutionCases(singletonList(caseHearing.getProsecutionCases().get(0).getId()))
                .build();

        final List<Object> defence = aggregate.addDefenceCounsel(defenceCounsel, hearingId).toList();
        final List<Object> prosecution = aggregate.addProsecutionCounsel(prosecutionCounsel, hearingId).toList();

        assertThat(defence, hasSize(2));
        assertThat(defence.get(0), instanceOf(DefenceCounselAdded.class));
        assertOutcome(defence, RequestedAs.DEFENCE, RecordedAs.DEFENCE, Result.ADDED);
        assertThat(prosecution, hasSize(2));
        assertThat(prosecution.get(0), instanceOf(ProsecutionCounselAdded.class));
        assertOutcome(prosecution, RequestedAs.PROSECUTION, RecordedAs.PROSECUTION, Result.ADDED);
    }

    // ── helpers ─────────────────────────────────────────────────────────────

    private HearingAggregate applicationHearing(final CourtApplication... applications) {
        final Hearing hearing = Hearing.hearing()
                .withValuesFrom(standardInitiateHearingTemplate().getHearing())
                .withId(hearingId)
                .withProsecutionCases(null)
                .withCourtApplications(asList(applications))
                .build();
        final HearingAggregate aggregate = new HearingAggregate();
        aggregate.apply(new HearingInitiated(hearing));
        return aggregate;
    }

    /**
     * An OFFENCE-type application on {@link #caseId}.
     */
    private CourtApplication application(final CourtApplicationParty applicant, final CourtApplicationParty subject,
                                         final CourtApplicationParty... respondents) {
        return CourtApplication.courtApplication()
                .withId(randomUUID())
                .withApplicationReference("APPREF1")
                .withApplicant(applicant)
                .withSubject(subject)
                .withRespondents(respondents.length == 0 ? null : asList(respondents))
                .withCourtApplicationCases(singletonList(applicationCase(caseId, prosecutionAuthorityId)))
                .build();
    }

    /**
     * A court-order application (breach): linked to {@link #caseId} through its court order offences only.
     */
    private CourtApplication courtOrderApplication(final CourtApplicationParty applicant, final CourtApplicationParty subject,
                                                   final CourtApplicationParty respondent) {
        return CourtApplication.courtApplication()
                .withId(randomUUID())
                .withApplicationReference("APPREF1")
                .withApplicant(applicant)
                .withSubject(subject)
                .withRespondents(singletonList(respondent))
                .withCourtOrder(CourtOrder.courtOrder().withId(randomUUID())
                        .withCourtOrderOffences(singletonList(CourtOrderOffence.courtOrderOffence()
                                .withProsecutionCaseId(caseId)
                                .withOffence(Offence.offence().withId(randomUUID()).build())
                                .build()))
                        .build())
                .build();
    }

    private CourtApplication scenarioApplication(final Scenario scenario, final CourtApplicationParty defendant,
                                                 final CourtApplicationParty otherSide) {
        return switch (scenario) {
            case STAT_DEC, REOPENING_BY_DEFENDANT -> typed(application(defendant, null, otherSide), OffenceActiveOrder.OFFENCE, false);
            case APPEAL -> typed(application(defendant, null, otherSide), OffenceActiveOrder.OFFENCE, true);
            case REOPENING_BY_PROSECUTION -> typed(application(otherSide, null, defendant), OffenceActiveOrder.OFFENCE, false);
            case BREACH -> typed(courtOrderApplication(otherSide, defendant, defendant), OffenceActiveOrder.COURT_ORDER, false);
            case POCA -> typed(courtOrderApplication(otherSide, null, defendant), OffenceActiveOrder.COURT_ORDER, false);
            case NOT_APPLICABLE_ON_INACTIVE_CASE -> typed(application(defendant, null, otherSide), OffenceActiveOrder.NOT_APPLICABLE, false);
            case NOT_APPLICABLE_ON_ACTIVE_CASE_LEFT_OFF_THE_HEARING -> CourtApplication.courtApplication()
                    .withValuesFrom(typed(application(otherSide, null, defendant), OffenceActiveOrder.NOT_APPLICABLE, false))
                    .withCourtApplicationCases(singletonList(CourtApplicationCase.courtApplicationCase()
                            .withValuesFrom(applicationCase(caseId, prosecutionAuthorityId))
                            .withCaseStatus("ACTIVE")
                            .build()))
                    .build();
        };
    }

    private static CourtApplication typed(final CourtApplication application, final OffenceActiveOrder offenceActiveOrder,
                                          final boolean appeal) {
        return CourtApplication.courtApplication()
                .withValuesFrom(application)
                .withType(CourtApplicationType.courtApplicationType()
                        .withId(randomUUID())
                        .withOffenceActiveOrder(offenceActiveOrder)
                        .withAppealFlag(appeal)
                        .withApplicantAppellantFlag(appeal)
                        .build())
                .build();
    }

    private static CourtApplicationCase applicationCase(final UUID prosecutionCaseId, final UUID authorityId) {
        return CourtApplicationCase.courtApplicationCase()
                .withProsecutionCaseId(prosecutionCaseId)
                .withCaseStatus("INACTIVE")
                .withProsecutionCaseIdentifier(ProsecutionCaseIdentifier.prosecutionCaseIdentifier()
                        .withProsecutionAuthorityId(authorityId)
                        .withCaseURN("CASEURN1")
                        .build())
                .build();
    }

    private CourtApplicationParty defendantParty() {
        return defendantParty(caseId);
    }

    private CourtApplicationParty defendantParty(final UUID onCaseId) {
        return CourtApplicationParty.courtApplicationParty()
                .withId(randomUUID())
                .withMasterDefendant(MasterDefendant.masterDefendant()
                        .withMasterDefendantId(randomUUID())
                        .withDefendantCase(singletonList(DefendantCase.defendantCase().withCaseId(onCaseId).withDefendantId(defendantId).build()))
                        .build())
                .build();
    }

    private static CourtApplicationParty prosecutorParty(final UUID authorityId) {
        return CourtApplicationParty.courtApplicationParty()
                .withId(randomUUID())
                .withProsecutingAuthority(ProsecutingAuthority.prosecutingAuthority().withProsecutionAuthorityId(authorityId).build())
                .build();
    }

    private static CourtApplicationParty organisationParty(final String name) {
        return CourtApplicationParty.courtApplicationParty()
                .withId(randomUUID())
                .withOrganisation(Organisation.organisation().withName(name).build())
                .build();
    }

    private DefenceCounsel defenceCounsel(final String firstName, final String lastName, final LocalDate day) {
        return DefenceCounsel.defenceCounsel()
                .withId(randomUUID())
                .withTitle("Mr")
                .withFirstName(firstName)
                .withMiddleName("J")
                .withLastName(lastName)
                .withStatus("Defence")
                .withDefendants(singletonList(defendantId))
                .withAttendanceDays(singletonList(day))
                .withUserId(randomUUID())
                .build();
    }

    private ProsecutionCounsel prosecutionCounsel(final String firstName, final String lastName, final LocalDate day) {
        return ProsecutionCounsel.prosecutionCounsel()
                .withId(randomUUID())
                .withTitle("Mr")
                .withFirstName(firstName)
                .withLastName(lastName)
                .withStatus("Prosecution")
                .withProsecutionCases(singletonList(caseId))
                .withAttendanceDays(singletonList(day))
                .build();
    }

    private static ApplicantCounsel applicantCounselAdded(final List<Object> events) {
        return events.stream().filter(ApplicantCounselAdded.class::isInstance).map(ApplicantCounselAdded.class::cast)
                .findFirst().orElseThrow().getApplicantCounsel();
    }

    private static RespondentCounsel respondentCounselAdded(final List<Object> events) {
        return events.stream().filter(RespondentCounselAdded.class::isInstance).map(RespondentCounselAdded.class::cast)
                .findFirst().orElseThrow().getRespondentCounsel();
    }

    private static List<UUID> partyIds(final List<Object> events, final RecordedAs recordedAs) {
        return recordedAs == RecordedAs.APPLICANT
                ? applicantCounselAdded(events).getApplicants()
                : respondentCounselAdded(events).getRespondents();
    }

    private static CounselCheckInRecorded checkInRecorded(final List<Object> events) {
        final Object last = events.get(events.size() - 1);
        assertThat(last, instanceOf(CounselCheckInRecorded.class));
        return (CounselCheckInRecorded) last;
    }

    private static void assertOutcome(final List<Object> events, final RequestedAs requestedAs, final RecordedAs recordedAs, final Result result) {
        final CounselCheckInRecorded recorded = checkInRecorded(events);
        assertThat(recorded.getRequestedAs(), is(requestedAs));
        assertThat(recorded.getOutcomes(), hasSize(1));
        assertThat(recorded.getOutcomes().get(0).getRecordedAs(), is(recordedAs));
        assertThat(recorded.getOutcomes().get(0).getResult(), is(result));
    }
}
