package uk.gov.moj.cpp.hearing.query.view.service;

import static java.lang.Boolean.TRUE;
import static java.time.ZonedDateTime.now;
import static java.util.Collections.emptyList;
import static java.util.UUID.fromString;
import static java.util.UUID.randomUUID;
import static org.hamcrest.CoreMatchers.equalTo;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static uk.gov.justice.core.courts.HearingLanguage.ENGLISH;
import static uk.gov.justice.core.courts.JurisdictionType.CROWN;
import static uk.gov.moj.cpp.hearing.test.CoreTestTemplates.DefendantType.PERSON;
import static uk.gov.moj.cpp.hearing.test.CoreTestTemplates.NUMBER_OF_GROUP_CASES;
import static uk.gov.moj.cpp.hearing.test.CoreTestTemplates.defaultArguments;
import static uk.gov.moj.cpp.hearing.test.TestUtilities.asList;
import static uk.gov.moj.cpp.hearing.test.matchers.BeanMatcher.isBean;
import static uk.gov.moj.cpp.hearing.test.matchers.ElementAtListMatcher.first;

import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.CourtApplicationCase;
import uk.gov.justice.core.courts.CourtApplicationParty;
import uk.gov.justice.core.courts.CourtCentre;
import uk.gov.justice.core.courts.CourtOrder;
import uk.gov.justice.core.courts.Defendant;
import uk.gov.justice.core.courts.Hearing;
import uk.gov.justice.core.courts.HearingDay;
import uk.gov.justice.core.courts.LegalEntityDefendant;
import uk.gov.justice.core.courts.MasterDefendant;
import uk.gov.justice.core.courts.Offence;
import uk.gov.justice.core.courts.Organisation;
import uk.gov.justice.core.courts.Person;
import uk.gov.justice.core.courts.PersonDefendant;
import uk.gov.justice.core.courts.ProsecutingAuthority;
import uk.gov.justice.core.courts.ProsecutionCase;
import uk.gov.justice.core.courts.ProsecutionCaseIdentifier;
import uk.gov.justice.core.courts.ReportingRestriction;
import uk.gov.justice.hearing.courts.Applicant;
import uk.gov.justice.hearing.courts.CaseSummaries;
import uk.gov.justice.hearing.courts.CourtApplicationSummaries;
import uk.gov.justice.hearing.courts.Defendants;
import uk.gov.justice.hearing.courts.HearingSummaries;
import uk.gov.justice.hearing.courts.Offences;
import uk.gov.justice.hearing.courts.ProsecutionCaseSummaries;
import uk.gov.justice.hearing.courts.Respondents;
import uk.gov.justice.hearing.courts.Subject;
import uk.gov.moj.cpp.hearing.test.CoreTestTemplates;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Optional;
import java.util.UUID;

import org.hamcrest.CoreMatchers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.junit.jupiter.MockitoExtension;


@ExtendWith(MockitoExtension.class)
public class GetHearingsTransformerTest {

    private final GetHearingsTransformer target = new GetHearingsTransformer();

    @Test
    public void shouldTransformHearing() {
        final Hearing hearing = CoreTestTemplates.hearing(CoreTestTemplates.defaultArguments()).build();
        final CourtApplication courtApplication = hearing.getCourtApplications().get(0);
        courtApplication.setParentApplicationId(UUID.randomUUID());
        final HearingSummaries hearingSummary = target.summary(hearing).build();
        final CourtApplicationParty applicant = courtApplication.getApplicant();
        final ProsecutionCase prosecutionCase = hearing.getProsecutionCases().get(0);
        final Defendant defendant = prosecutionCase.getDefendants().get(0);
        final CourtApplicationParty courtApplicationRespondent = courtApplication.getRespondents().get(0);
        final Person respondentPerson = courtApplicationRespondent.getPersonDetails();
        final CourtApplicationParty courtApplicationParty = courtApplication.getRespondents().get(0);
        final Person respondantPerson = courtApplicationParty.getPersonDetails();

        assertThat(hearingSummary, isBean(HearingSummaries.class)
                .withValue(HearingSummaries::getId, hearing.getId())
                .withValue(HearingSummaries::getHearingLanguage, hearing.getHearingLanguage().name())
                .withValue(HearingSummaries::getNumberOfGroupCases, hearing.getNumberOfGroupCases())
                .withValue(hs -> hs.getType().getId(), hearing.getType().getId())
                .withValue(HearingSummaries::getHearingDays, hearing.getHearingDays())
                .withValue(hs -> hs.getJurisdictionType().name(), hearing.getJurisdictionType().name())
                .withValue(HearingSummaries::getHasSharedResults, hearing.getHasSharedResults())
                .withValue(HearingSummaries::getReportingRestrictionReason, hearing.getReportingRestrictionReason())
                .with(HearingSummaries::getCourtApplicationSummaries, first(isBean(CourtApplicationSummaries.class)
                        .withValue(CourtApplicationSummaries::getId, courtApplication.getId())
                        .with(CourtApplicationSummaries::getApplicant, isBean(Applicant.class)
                                .withValue(Applicant::getFirstName, applicant.getPersonDetails().getFirstName())
                                .withValue(Applicant::getMiddleName, applicant.getPersonDetails().getMiddleName())
                                .withValue(Applicant::getLastName, applicant.getPersonDetails().getLastName())
                                .withValue(Applicant::getId, applicant.getId())
                                .withValue(Applicant::getOrganisationName, applicant.getOrganisation().getName())
                                .withValue(Applicant::getSynonym, applicant.getSynonym())
                        )
                        .with(CourtApplicationSummaries::getRespondents, first(isBean(Respondents.class)
                                .withValue(Respondents::getFirstName, respondantPerson.getFirstName())
                                .withValue(Respondents::getMiddleName, respondantPerson.getMiddleName())
                                .withValue(Respondents::getLastName, respondantPerson.getLastName())
                                .withValue(Respondents::getOrganisationName, courtApplicationParty.getOrganisation().getName())
                                .withValue(Respondents::getFirstName, respondentPerson.getFirstName())
                                .withValue(Respondents::getMiddleName, respondentPerson.getMiddleName())
                                .withValue(Respondents::getLastName, respondentPerson.getLastName())
                                .withValue(Respondents::getOrganisationName, courtApplicationRespondent.getOrganisation().getName())
                        ))
                ))
                .with(HearingSummaries::getProsecutionCaseSummaries, first(isBean(ProsecutionCaseSummaries.class)
                        .withValue(ProsecutionCaseSummaries::getId, prosecutionCase.getId())
                        .withValue(ProsecutionCaseSummaries::getProsecutionCaseIdentifier, prosecutionCase.getProsecutionCaseIdentifier())
                        .with(ProsecutionCaseSummaries::getDefendants, first(isBean(Defendants.class)
                                .withValue(Defendants::getMasterDefendantId, defendant.getMasterDefendantId())
                                .withValue(Defendants::getCourtProceedingsInitiated, defendant.getCourtProceedingsInitiated())))
                ))
        );


    }

    @Test
    public void shouldIncludeOffenceIdInOffenceSummaryWhenTransformingHearing() {
        final Hearing hearing = CoreTestTemplates.hearing(CoreTestTemplates.defaultArguments()).build();
        final Defendant defendant = hearing.getProsecutionCases().get(0).getDefendants().get(0);
        final Offence offence = defendant.getOffences().get(0);

        final HearingSummaries hearingSummary = target.summary(hearing).build();

        final Offences offenceSummary = hearingSummary.getProsecutionCaseSummaries().get(0)
                .getDefendants().get(0).getOffences().get(0);

        assertThat(offenceSummary, isBean(Offences.class)
                .withValue(Offences::getId, offence.getId())
                .withValue(Offences::getOffenceTitle, offence.getOffenceTitle())
                .withValue(Offences::getWordingWelsh, offence.getWordingWelsh())
        );
    }

    @Test
    public void shouldTransformHearingWhenPersonDetailsInMasterDefendant() {
        final Hearing hearing = CoreTestTemplates.hearing(CoreTestTemplates.defaultArguments()).build();
        final CourtApplication courtApplication = hearing.getCourtApplications().get(0);
        courtApplication.setParentApplicationId(UUID.randomUUID());
        final CourtApplicationParty applicant = courtApplication.getApplicant();
        final CourtApplicationParty courtApplicationRespondent = courtApplication.getRespondents().get(0);
        final Person respondentPerson = courtApplicationRespondent.getPersonDetails();
        final Hearing hearingPersonDetailsInMasterDefendant = Hearing.hearing().withValuesFrom(hearing)
                .withCourtApplications(asList(CourtApplication.courtApplication()
                        .withValuesFrom(courtApplication)
                        .withApplicant(CourtApplicationParty.courtApplicationParty()
                                .withValuesFrom(applicant)
                                .withPersonDetails(null)
                                .withOrganisation(null)
                                .withProsecutingAuthority(null)
                                .withMasterDefendant(MasterDefendant.masterDefendant()
                                        .withLegalEntityDefendant(LegalEntityDefendant.legalEntityDefendant()
                                                .withOrganisation(applicant.getOrganisation())
                                                .build())
                                        .withPersonDefendant(PersonDefendant.personDefendant()
                                                .withPersonDetails(applicant.getPersonDetails())
                                                .build())
                                        .build())
                                .build())
                        .withRespondents(asList(CourtApplicationParty.courtApplicationParty()
                                .withValuesFrom(hearing.getCourtApplications().get(0).getRespondents().get(0))
                                .withPersonDetails(null)
                                .withOrganisation(null)
                                .withMasterDefendant(MasterDefendant.masterDefendant()
                                        .withMasterDefendantId(randomUUID())
                                        .withLegalEntityDefendant(LegalEntityDefendant.legalEntityDefendant()
                                                .withOrganisation(courtApplicationRespondent.getOrganisation())
                                                .build())
                                        .withPersonDefendant(PersonDefendant.personDefendant()
                                                .withPersonDetails(respondentPerson)
                                                .build())
                                        .build())
                                .build()))
                        .build()))
                .build();


        final HearingSummaries hearingSummary = target.summary(hearingPersonDetailsInMasterDefendant).build();

        assertThat(hearingSummary, isBean(HearingSummaries.class)
                .with(HearingSummaries::getCourtApplicationSummaries, first(isBean(CourtApplicationSummaries.class)
                        .withValue(CourtApplicationSummaries::getId, courtApplication.getId())
                        .with(CourtApplicationSummaries::getApplicant, isBean(Applicant.class)
                                .withValue(Applicant::getFirstName, applicant.getPersonDetails().getFirstName())
                                .withValue(Applicant::getMiddleName, applicant.getPersonDetails().getMiddleName())
                                .withValue(Applicant::getLastName, applicant.getPersonDetails().getLastName())
                                .withValue(Applicant::getId, applicant.getId())
                                .withValue(Applicant::getOrganisationName, applicant.getOrganisation().getName())
                                .withValue(Applicant::getSynonym, applicant.getSynonym())
                        )
                        .with(CourtApplicationSummaries::getRespondents, first(isBean(Respondents.class)
                                .withValue(Respondents::getFirstName, respondentPerson.getFirstName())
                                .withValue(Respondents::getMiddleName, respondentPerson.getMiddleName())
                                .withValue(Respondents::getLastName, respondentPerson.getLastName())
                                .withValue(Respondents::getOrganisationName, courtApplicationRespondent.getOrganisation().getName())
                                .withValue(Respondents::getFirstName, respondentPerson.getFirstName())
                                .withValue(Respondents::getMiddleName, respondentPerson.getMiddleName())
                                .withValue(Respondents::getLastName, respondentPerson.getLastName())
                                .withValue(Respondents::getOrganisationName, courtApplicationRespondent.getOrganisation().getName())
                        ))
                ))

        );
    }

    @Test
    public void shouldTransformSubjectWithPersonDefendantInMasterDefendant() {
        final Hearing hearing = CoreTestTemplates.hearing(CoreTestTemplates.defaultArguments()).build();
        final CourtApplication courtApplication = hearing.getCourtApplications().get(0);
        final CourtApplicationParty subject = courtApplication.getSubject();
        final Person personDetails = courtApplication.getApplicant().getPersonDetails();
        final UUID masterDefendantId = randomUUID();

        final Hearing hearingWithSubjectMasterDefendant = Hearing.hearing().withValuesFrom(hearing)
                .withCourtApplications(asList(CourtApplication.courtApplication()
                        .withValuesFrom(courtApplication)
                        .withSubject(CourtApplicationParty.courtApplicationParty()
                                .withValuesFrom(subject)
                                .withPersonDetails(null)
                                .withOrganisation(null)
                                .withProsecutingAuthority(null)
                                .withMasterDefendant(MasterDefendant.masterDefendant()
                                        .withMasterDefendantId(masterDefendantId)
                                        .withPersonDefendant(PersonDefendant.personDefendant()
                                                .withPersonDetails(personDetails)
                                                .build())
                                        .build())
                                .build())
                        .build()))
                .build();

        final HearingSummaries hearingSummary = target.summary(hearingWithSubjectMasterDefendant).build();

        assertThat(hearingSummary, isBean(HearingSummaries.class)
                .with(HearingSummaries::getCourtApplicationSummaries, first(isBean(CourtApplicationSummaries.class)
                        .with(CourtApplicationSummaries::getSubject, isBean(Subject.class)
                                .withValue(Subject::getId, subject.getId())
                                .withValue(Subject::getMasterDefendantId, masterDefendantId)
                                .withValue(Subject::getFirstName, personDetails.getFirstName())
                                .withValue(Subject::getMiddleName, personDetails.getMiddleName())
                                .withValue(Subject::getLastName, personDetails.getLastName())
                        )
                ))
        );
    }

    @Test
    public void shouldTransformSubjectWithLegalEntityDefendantInMasterDefendant() {
        final Hearing hearing = CoreTestTemplates.hearing(CoreTestTemplates.defaultArguments()).build();
        final CourtApplication courtApplication = hearing.getCourtApplications().get(0);
        final CourtApplicationParty subject = courtApplication.getSubject();
        final Organisation organisation = courtApplication.getApplicant().getOrganisation();
        final UUID masterDefendantId = randomUUID();

        final Hearing hearingWithSubjectMasterDefendant = Hearing.hearing().withValuesFrom(hearing)
                .withCourtApplications(asList(CourtApplication.courtApplication()
                        .withValuesFrom(courtApplication)
                        .withSubject(CourtApplicationParty.courtApplicationParty()
                                .withValuesFrom(subject)
                                .withPersonDetails(null)
                                .withOrganisation(null)
                                .withProsecutingAuthority(null)
                                .withMasterDefendant(MasterDefendant.masterDefendant()
                                        .withMasterDefendantId(masterDefendantId)
                                        .withLegalEntityDefendant(LegalEntityDefendant.legalEntityDefendant()
                                                .withOrganisation(organisation)
                                                .build())
                                        .build())
                                .build())
                        .build()))
                .build();

        final HearingSummaries hearingSummary = target.summary(hearingWithSubjectMasterDefendant).build();

        assertThat(hearingSummary, isBean(HearingSummaries.class)
                .with(HearingSummaries::getCourtApplicationSummaries, first(isBean(CourtApplicationSummaries.class)
                        .with(CourtApplicationSummaries::getSubject, isBean(Subject.class)
                                .withValue(Subject::getId, subject.getId())
                                .withValue(Subject::getMasterDefendantId, masterDefendantId)
                                .withValue(Subject::getOrganisationName, organisation.getName())
                        )
                ))
        );
    }

    @Test
    public void shouldTransformHearingWhenOrganisationInProsecutionAuthorityName() {
        final Hearing hearing = CoreTestTemplates.hearing(CoreTestTemplates.defaultArguments()).build();
        final CourtApplication courtApplication = hearing.getCourtApplications().get(0);
        courtApplication.setParentApplicationId(UUID.randomUUID());

        final CourtApplicationParty courtApplicationRespondent = courtApplication.getRespondents().get(0);
        final Person respondentPerson = courtApplicationRespondent.getPersonDetails();
        final CourtApplicationParty applicant = courtApplication.getApplicant();

        final CourtApplicationParty respondentParty = hearing.getCourtApplications().get(0).getRespondents().get(0);
        final Hearing hearingOrganisationInProsecutionAuthority = Hearing.hearing().withValuesFrom(hearing)
                .withCourtApplications(asList(CourtApplication.courtApplication()
                        .withValuesFrom(courtApplication)
                        .withApplicant(CourtApplicationParty.courtApplicationParty()
                                .withValuesFrom(applicant)
                                .withOrganisation(null)
                                .withMasterDefendant(null)
                                .withProsecutingAuthority(ProsecutingAuthority.prosecutingAuthority()
                                        .withName(applicant.getOrganisation().getName())
                                        .withProsecutionAuthorityId(applicant.getProsecutingAuthority().getProsecutionAuthorityId())
                                        .build())
                                .build())
                        .withRespondents(asList(CourtApplicationParty.courtApplicationParty()
                                .withValuesFrom(respondentParty)
                                .withOrganisation(null)
                                .withMasterDefendant(null)
                                .withProsecutingAuthority(ProsecutingAuthority.prosecutingAuthority()
                                        .withName(respondentParty.getOrganisation().getName())
                                        .build())
                                .build()))
                        .build()))
                .build();

        final HearingSummaries hearingSummary = target.summary(hearingOrganisationInProsecutionAuthority).build();

        assertThat(hearingSummary, isBean(HearingSummaries.class)
                .with(HearingSummaries::getCourtApplicationSummaries, first(isBean(CourtApplicationSummaries.class)
                        .withValue(CourtApplicationSummaries::getId, courtApplication.getId())
                        .with(CourtApplicationSummaries::getApplicant, isBean(Applicant.class)
                                .withValue(Applicant::getFirstName, applicant.getPersonDetails().getFirstName())
                                .withValue(Applicant::getMiddleName, applicant.getPersonDetails().getMiddleName())
                                .withValue(Applicant::getLastName, applicant.getPersonDetails().getLastName())
                                .withValue(Applicant::getId, applicant.getId())
                                .withValue(Applicant::getOrganisationName, applicant.getOrganisation().getName())
                                .withValue(Applicant::getSynonym, applicant.getSynonym())
                        )
                        .with(CourtApplicationSummaries::getRespondents, first(isBean(Respondents.class)
                                .withValue(Respondents::getFirstName, respondentPerson.getFirstName())
                                .withValue(Respondents::getMiddleName, respondentPerson.getMiddleName())
                                .withValue(Respondents::getLastName, respondentPerson.getLastName())
                                .withValue(Respondents::getOrganisationName, courtApplicationRespondent.getOrganisation().getName())
                                .withValue(Respondents::getFirstName, respondentPerson.getFirstName())
                                .withValue(Respondents::getMiddleName, respondentPerson.getMiddleName())
                                .withValue(Respondents::getLastName, respondentPerson.getLastName())
                                .withValue(Respondents::getOrganisationName, respondentParty.getOrganisation().getName())
                                .withValue(Respondents::getOrganisationCode, respondentParty.getOrganisation().getId())
                        ))
                ))

        );


    }

    @Test
    public void shouldTransformHearingWhenOrganisationInRepresentationOrganisation() {
        final Hearing hearing = CoreTestTemplates.hearing(CoreTestTemplates.defaultArguments()).build();
        final CourtApplication courtApplication = hearing.getCourtApplications().get(0);
        courtApplication.setParentApplicationId(UUID.randomUUID());
        final CourtApplicationParty courtApplicationParty = courtApplication.getRespondents().get(0);
        final Person personDetails = courtApplicationParty.getPersonDetails();
        final CourtApplicationParty courtApplicationRespondent = courtApplication.getRespondents().get(0);
        final Person respondentPerson = courtApplicationRespondent.getPersonDetails();
        final Organisation respondentOrganisation = courtApplicationRespondent.getOrganisation();
        final CourtApplicationParty applicant = courtApplication.getApplicant();
        final Organisation applicantOrganisation = applicant.getOrganisation();

        final Hearing hearingOrganisationInProsecutionAuthority = Hearing.hearing().withValuesFrom(hearing)
                .withCourtApplications(asList(CourtApplication.courtApplication()
                        .withValuesFrom(courtApplication)
                        .withApplicant(CourtApplicationParty.courtApplicationParty()
                                .withValuesFrom(applicant)
                                .withOrganisation(null)
                                .withMasterDefendant(null)
                                .withProsecutingAuthority(null)
                                .withRepresentationOrganisation(applicantOrganisation)
                                .build())
                        .withRespondents(asList(CourtApplicationParty.courtApplicationParty()
                                .withValuesFrom(hearing.getCourtApplications().get(0).getRespondents().get(0))
                                .withOrganisation(null)
                                .withMasterDefendant(null)
                                .withProsecutingAuthority(null)
                                .withRepresentationOrganisation(respondentOrganisation)
                                .build()))
                        .build()))
                .build();

        final HearingSummaries hearingSummary = target.summary(hearingOrganisationInProsecutionAuthority).build();

        assertThat(hearingSummary, isBean(HearingSummaries.class)
                .with(HearingSummaries::getCourtApplicationSummaries, first(isBean(CourtApplicationSummaries.class)
                        .withValue(CourtApplicationSummaries::getId, courtApplication.getId())
                        .with(CourtApplicationSummaries::getApplicant, isBean(Applicant.class)
                                .withValue(Applicant::getFirstName, applicant.getPersonDetails().getFirstName())
                                .withValue(Applicant::getMiddleName, applicant.getPersonDetails().getMiddleName())
                                .withValue(Applicant::getLastName, applicant.getPersonDetails().getLastName())
                                .withValue(Applicant::getId, applicant.getId())
                                .withValue(Applicant::getOrganisationName, applicantOrganisation.getName())
                                .withValue(Applicant::getSynonym, applicant.getSynonym())
                        )
                        .with(CourtApplicationSummaries::getRespondents, first(isBean(Respondents.class)
                                .withValue(Respondents::getFirstName, personDetails.getFirstName())
                                .withValue(Respondents::getMiddleName, personDetails.getMiddleName())
                                .withValue(Respondents::getLastName, personDetails.getLastName())
                                .withValue(Respondents::getOrganisationName, courtApplicationParty.getOrganisation().getName())
                                .withValue(Respondents::getFirstName, respondentPerson.getFirstName())
                                .withValue(Respondents::getMiddleName, respondentPerson.getMiddleName())
                                .withValue(Respondents::getLastName, respondentPerson.getLastName())
                                .withValue(Respondents::getOrganisationName, respondentOrganisation.getName())
                        ))
                ))
        );


    }

    @Test
    public void shouldGetSummaryForHearingsForToday() {
        final Hearing hearing = CoreTestTemplates.hearing(CoreTestTemplates.defaultArguments()).build();
        final CourtApplication courtApplication = hearing.getCourtApplications().get(0);
        courtApplication.setParentApplicationId(UUID.randomUUID());
        final HearingSummaries hearingSummary = target.summaryForHearingsForToday(hearing).build();
        final CourtApplicationParty applicant = courtApplication.getApplicant();
        final ProsecutionCase prosecutionCase = hearing.getProsecutionCases().get(0);
        final Defendant defendant = prosecutionCase.getDefendants().get(0);
        final CourtApplicationParty courtApplicationRespondent = courtApplication.getRespondents().get(0);
        final Person respondentPerson = courtApplicationRespondent.getPersonDetails();
        final CourtApplicationParty courtApplicationParty = courtApplication.getRespondents().get(0);
        final Person respondantPerson = courtApplicationParty.getPersonDetails();

        assertThat(hearingSummary, isBean(HearingSummaries.class)
                .withValue(HearingSummaries::getId, hearing.getId())
                .withValue(HearingSummaries::getHearingLanguage, hearing.getHearingLanguage().name())
                .withValue(hs -> hs.getType().getId(), hearing.getType().getId())
                .withValue(hs -> hs.getJurisdictionType().name(), hearing.getJurisdictionType().name())
                .withValue(HearingSummaries::getHasSharedResults, hearing.getHasSharedResults())
                .withValue(HearingSummaries::getReportingRestrictionReason, hearing.getReportingRestrictionReason())
                .with(HearingSummaries::getCourtApplicationSummaries, first(isBean(CourtApplicationSummaries.class)
                        .withValue(CourtApplicationSummaries::getId, courtApplication.getId())
                        .with(CourtApplicationSummaries::getApplicant, isBean(Applicant.class)
                                .withValue(Applicant::getFirstName, applicant.getPersonDetails().getFirstName())
                                .withValue(Applicant::getMiddleName, applicant.getPersonDetails().getMiddleName())
                                .withValue(Applicant::getLastName, applicant.getPersonDetails().getLastName())
                                .withValue(Applicant::getId, applicant.getId())
                                .withValue(Applicant::getOrganisationName, applicant.getOrganisation().getName())
                                .withValue(Applicant::getSynonym, applicant.getSynonym())
                        )
                        .with(CourtApplicationSummaries::getRespondents, first(isBean(Respondents.class)
                                .withValue(Respondents::getFirstName, respondantPerson.getFirstName())
                                .withValue(Respondents::getMiddleName, respondantPerson.getMiddleName())
                                .withValue(Respondents::getLastName, respondantPerson.getLastName())
                                .withValue(Respondents::getOrganisationName, courtApplicationParty.getOrganisation().getName())
                                .withValue(Respondents::getFirstName, respondentPerson.getFirstName())
                                .withValue(Respondents::getMiddleName, respondentPerson.getMiddleName())
                                .withValue(Respondents::getLastName, respondentPerson.getLastName())
                                .withValue(Respondents::getOrganisationName, courtApplicationRespondent.getOrganisation().getName())
                        ))
                ))
                .with(HearingSummaries::getProsecutionCaseSummaries, first(isBean(ProsecutionCaseSummaries.class)
                        .withValue(ProsecutionCaseSummaries::getId, prosecutionCase.getId())
                        .withValue(ProsecutionCaseSummaries::getProsecutionCaseIdentifier, prosecutionCase.getProsecutionCaseIdentifier())
                        .with(ProsecutionCaseSummaries::getDefendants, first(isBean(Defendants.class)
                                .withValue(Defendants::getId, defendant.getId())))
                ))
        );
    }

    @Test
    public void shouldGetSummaryForHearingsForFuture() {
        final Hearing hearing = CoreTestTemplates.hearing(CoreTestTemplates.defaultArguments()).build();
        final CourtApplication courtApplication = hearing.getCourtApplications().get(0);
        courtApplication.setParentApplicationId(UUID.randomUUID());
        final HearingSummaries hearingSummary = target.summaryForHearingsForFuture(hearing).build();
        final CourtApplicationParty applicant = courtApplication.getApplicant();
        final ProsecutionCase prosecutionCase = hearing.getProsecutionCases().get(0);
        final Defendant defendant = prosecutionCase.getDefendants().get(0);
        final CourtApplicationParty courtApplicationRespondent = courtApplication.getRespondents().get(0);
        final Person respondentPerson = courtApplicationRespondent.getPersonDetails();
        final CourtApplicationParty courtApplicationParty = courtApplication.getRespondents().get(0);
        final Person respondantPerson = courtApplicationParty.getPersonDetails();

        assertThat(hearingSummary, isBean(HearingSummaries.class)
                .withValue(HearingSummaries::getId, hearing.getId())
                .withValue(HearingSummaries::getHearingLanguage, hearing.getHearingLanguage().name())
                .withValue(hs -> hs.getType().getId(), hearing.getType().getId())
                .withValue(hs -> hs.getJurisdictionType().name(), hearing.getJurisdictionType().name())
                .withValue(HearingSummaries::getHasSharedResults, hearing.getHasSharedResults())
                .withValue(HearingSummaries::getReportingRestrictionReason, hearing.getReportingRestrictionReason())
                .with(HearingSummaries::getCourtApplicationSummaries, first(isBean(CourtApplicationSummaries.class)
                        .withValue(CourtApplicationSummaries::getId, courtApplication.getId())
                        .with(CourtApplicationSummaries::getApplicant, isBean(Applicant.class)
                                .withValue(Applicant::getFirstName, applicant.getPersonDetails().getFirstName())
                                .withValue(Applicant::getMiddleName, applicant.getPersonDetails().getMiddleName())
                                .withValue(Applicant::getLastName, applicant.getPersonDetails().getLastName())
                                .withValue(Applicant::getId, applicant.getId())
                                .withValue(Applicant::getOrganisationName, applicant.getOrganisation().getName())
                                .withValue(Applicant::getSynonym, applicant.getSynonym())
                        )
                        .with(CourtApplicationSummaries::getRespondents, first(isBean(Respondents.class)
                                .withValue(Respondents::getFirstName, respondantPerson.getFirstName())
                                .withValue(Respondents::getMiddleName, respondantPerson.getMiddleName())
                                .withValue(Respondents::getLastName, respondantPerson.getLastName())
                                .withValue(Respondents::getOrganisationName, courtApplicationParty.getOrganisation().getName())
                                .withValue(Respondents::getFirstName, respondentPerson.getFirstName())
                                .withValue(Respondents::getMiddleName, respondentPerson.getMiddleName())
                                .withValue(Respondents::getLastName, respondentPerson.getLastName())
                                .withValue(Respondents::getOrganisationName, courtApplicationRespondent.getOrganisation().getName())
                        ))
                ))
                .with(HearingSummaries::getProsecutionCaseSummaries, first(isBean(ProsecutionCaseSummaries.class)
                        .withValue(ProsecutionCaseSummaries::getId, prosecutionCase.getId())
                        .withValue(ProsecutionCaseSummaries::getProsecutionCaseIdentifier, prosecutionCase.getProsecutionCaseIdentifier())
                        .with(ProsecutionCaseSummaries::getDefendants, first(isBean(Defendants.class)
                                .withValue(Defendants::getId, defendant.getId())))
                ))
        );
    }

    @Test
    public void shouldTransformHearingWithCourtApplicationCases() throws Exception {
        ZonedDateTime localDate = now().withZoneSameLocal(ZoneId.of("UTC"));
        final Hearing hearing = CoreTestTemplates.hearingWithParam(defaultArguments()
                        .setDefendantType(PERSON)
                        .setHearingLanguage(ENGLISH)
                        .setJurisdictionType(CROWN)
                        .setMinimumAssociatedPerson(true)
                        .setMinimumDefenceOrganisation(true), fromString(CoreTestTemplates.COURT_CENTRE_ID), randomUUID(), "CourtRoom 1",
                localDate.toLocalDate(), randomUUID(), randomUUID(), Optional.of(fromString("9cc41e45-b594-4ba6-906e-1a4626b08fed"))).build();
        final CourtApplication courtApplication = hearing.getCourtApplications().get(0);
        final CourtApplicationParty applicant = courtApplication.getApplicant();
        final ProsecutionCase prosecutionCase = hearing.getProsecutionCases().get(0);
        final Defendant defendant = prosecutionCase.getDefendants().get(0);
        final CourtApplicationParty courtApplicationParty = courtApplication.getRespondents().get(0);
        final Person respondantPerson = courtApplicationParty.getPersonDetails();
        final CourtApplicationCase applicationCase = courtApplication.getCourtApplicationCases().get(0);

        final HearingSummaries hearingSummary = target.summary(hearing).build();


        assertThat(hearingSummary, isBean(HearingSummaries.class)
                .with(HearingSummaries::getProsecutionCaseSummaries, first(isBean(ProsecutionCaseSummaries.class)
                        .withValue(ProsecutionCaseSummaries::getId, prosecutionCase.getId())
                        .withValue(ProsecutionCaseSummaries::getProsecutionCaseIdentifier, prosecutionCase.getProsecutionCaseIdentifier())
                        .with(ProsecutionCaseSummaries::getDefendants, first(isBean(Defendants.class)
                                .withValue(Defendants::getMasterDefendantId, defendant.getMasterDefendantId())
                                .withValue(Defendants::getCourtProceedingsInitiated, defendant.getCourtProceedingsInitiated())))
                ))
                .with(HearingSummaries::getCourtApplicationSummaries, first(isBean(CourtApplicationSummaries.class)
                        .withValue(CourtApplicationSummaries::getId, courtApplication.getId())
                        .with(CourtApplicationSummaries::getApplicant, isBean(Applicant.class)
                                .withValue(Applicant::getFirstName, applicant.getPersonDetails().getFirstName())
                                .withValue(Applicant::getMiddleName, applicant.getPersonDetails().getMiddleName())
                                .withValue(Applicant::getLastName, applicant.getPersonDetails().getLastName())
                                .withValue(Applicant::getId, applicant.getId())
                                .withValue(Applicant::getOrganisationName, applicant.getOrganisation().getName())
                                .withValue(Applicant::getSynonym, applicant.getSynonym())
                        )
                        .with(CourtApplicationSummaries::getRespondents, first(isBean(Respondents.class)
                                .withValue(Respondents::getFirstName, respondantPerson.getFirstName())
                                .withValue(Respondents::getMiddleName, respondantPerson.getMiddleName())
                                .withValue(Respondents::getLastName, respondantPerson.getLastName())
                                .withValue(Respondents::getOrganisationName, courtApplicationParty.getOrganisation().getName())
                        ))
                        .with(CourtApplicationSummaries::getCaseSummaries, first(isBean(CaseSummaries.class)
                                .withValue(CaseSummaries::getId, applicationCase.getProsecutionCaseId())
                                .with(CaseSummaries::getProsecutionCaseIdentifier, isBean(ProsecutionCaseIdentifier.class)
                                        .withValue(ProsecutionCaseIdentifier::getCaseURN, applicationCase.getProsecutionCaseIdentifier().getCaseURN())
                                        .withValue(ProsecutionCaseIdentifier::getProsecutionAuthorityId, applicationCase.getProsecutionCaseIdentifier().getProsecutionAuthorityId())
                                        .withValue(ProsecutionCaseIdentifier::getProsecutionAuthorityCode, applicationCase.getProsecutionCaseIdentifier().getProsecutionAuthorityCode()))))
                        .with(CourtApplicationSummaries::getSubject, isBean(Subject.class)
                                .withValue(Subject::getId, courtApplication.getSubject().getId())
                                .withValue(Subject::getFirstName, courtApplication.getSubject().getPersonDetails().getFirstName())
                                .withValue(Subject::getLastName, courtApplication.getSubject().getPersonDetails().getLastName())
                                .withValue(Subject::getMiddleName, courtApplication.getSubject().getPersonDetails().getMiddleName())
                                .withValue(Subject::getOrganisationName, courtApplication.getSubject().getOrganisation().getName()))
                )));
    }

    @Test
    public void shouldTransformHearingWithCourtApplicationsWithCourtOrder() throws Exception {
        ZonedDateTime localDate = now().withZoneSameLocal(ZoneId.of("UTC"));
        final Hearing hearing = CoreTestTemplates.hearingWithCourtOrder(defaultArguments()
                        .setDefendantType(PERSON)
                        .setHearingLanguage(ENGLISH)
                        .setJurisdictionType(CROWN)
                        .setMinimumAssociatedPerson(true)
                        .setMinimumDefenceOrganisation(true), randomUUID(),
                randomUUID(), "CourtRoom 1", localDate.toLocalDate(), randomUUID(), randomUUID(),
                Optional.of(fromString("9cc41e45-b594-4ba6-906e-1a4626b08fed"))).build();
        final CourtApplication courtApplication = hearing.getCourtApplications().get(0);
        final CourtApplicationParty applicant = courtApplication.getApplicant();
        final ProsecutionCase prosecutionCase = hearing.getProsecutionCases().get(0);
        final Defendant defendant = prosecutionCase.getDefendants().get(0);
        final CourtApplicationParty courtApplicationParty = courtApplication.getRespondents().get(0);
        final Person respondantPerson = courtApplicationParty.getPersonDetails();
        final CourtOrder courtOrder = courtApplication.getCourtOrder();
        final HearingSummaries hearingSummary = target.summary(hearing).build();

        assertThat(hearingSummary, isBean(HearingSummaries.class)
                .with(HearingSummaries::getProsecutionCaseSummaries, first(isBean(ProsecutionCaseSummaries.class)
                        .withValue(ProsecutionCaseSummaries::getId, prosecutionCase.getId())
                        .withValue(ProsecutionCaseSummaries::getProsecutionCaseIdentifier, prosecutionCase.getProsecutionCaseIdentifier())
                        .with(ProsecutionCaseSummaries::getDefendants, first(isBean(Defendants.class)
                                .withValue(Defendants::getMasterDefendantId, defendant.getMasterDefendantId())
                                .withValue(Defendants::getCourtProceedingsInitiated, defendant.getCourtProceedingsInitiated())))
                ))
                .with(HearingSummaries::getCourtApplicationSummaries, first(isBean(CourtApplicationSummaries.class)
                        .withValue(CourtApplicationSummaries::getId, courtApplication.getId())
                        .with(CourtApplicationSummaries::getApplicant, isBean(Applicant.class)
                                .withValue(Applicant::getFirstName, applicant.getPersonDetails().getFirstName())
                                .withValue(Applicant::getMiddleName, applicant.getPersonDetails().getMiddleName())
                                .withValue(Applicant::getLastName, applicant.getPersonDetails().getLastName())
                                .withValue(Applicant::getId, applicant.getId())
                                .withValue(Applicant::getOrganisationName, applicant.getOrganisation().getName())
                                .withValue(Applicant::getSynonym, applicant.getSynonym())
                        )
                        .with(CourtApplicationSummaries::getRespondents, first(isBean(Respondents.class)
                                .withValue(Respondents::getFirstName, respondantPerson.getFirstName())
                                .withValue(Respondents::getMiddleName, respondantPerson.getMiddleName())
                                .withValue(Respondents::getLastName, respondantPerson.getLastName())
                                .withValue(Respondents::getOrganisationName, courtApplicationParty.getOrganisation().getName())
                        ))
                        .with(CourtApplicationSummaries::getCaseSummaries, first(isBean(CaseSummaries.class)
                                .withValue(CaseSummaries::getId, courtOrder.getCourtOrderOffences().get(0).getProsecutionCaseId())
                                .with(CaseSummaries::getProsecutionCaseIdentifier, isBean(ProsecutionCaseIdentifier.class)
                                        .withValue(ProsecutionCaseIdentifier::getCaseURN, courtOrder.getCourtOrderOffences().get(0).getProsecutionCaseIdentifier().getCaseURN())
                                        .withValue(ProsecutionCaseIdentifier::getProsecutionAuthorityId, courtOrder.getCourtOrderOffences().get(0).getProsecutionCaseIdentifier().getProsecutionAuthorityId())
                                        .withValue(ProsecutionCaseIdentifier::getProsecutionAuthorityCode, courtOrder.getCourtOrderOffences().get(0).getProsecutionCaseIdentifier().getProsecutionAuthorityCode()))))
                        .with(CourtApplicationSummaries::getSubject, isBean(Subject.class)
                                .withValue(Subject::getId, courtApplication.getSubject().getId())
                                .withValue(Subject::getFirstName, courtApplication.getSubject().getPersonDetails().getFirstName())
                                .withValue(Subject::getLastName, courtApplication.getSubject().getPersonDetails().getLastName())
                                .withValue(Subject::getMiddleName, courtApplication.getSubject().getPersonDetails().getMiddleName())
                                .withValue(Subject::getOrganisationName, courtApplication.getSubject().getOrganisation().getName()))
                )));
    }

    @Test
    public void shouldTransformHearingWithCivilBulkCases_WhenSomeCasesRemoved() {
        final UUID groupId = randomUUID();

        final ProsecutionCase prosecutionCase1 = ProsecutionCase.prosecutionCase()
                .withId(randomUUID())
                .withIsCivil(true)
                .withGroupId(groupId)
                .withIsGroupMember(true)
                .withIsGroupMaster(true)
                .build();

        final ProsecutionCase prosecutionCase2 = ProsecutionCase.prosecutionCase()
                .withId(randomUUID())
                .withIsCivil(true)
                .withGroupId(groupId)
                .withIsGroupMember(true)
                .withIsGroupMaster(false)
                .build();

        final ProsecutionCase prosecutionCase3 = ProsecutionCase.prosecutionCase()
                .withId(randomUUID())
                .withIsCivil(true)
                .withGroupId(groupId)
                .withIsGroupMember(false)
                .withIsGroupMaster(false)
                .build();

        final ProsecutionCase prosecutionCase4 = ProsecutionCase.prosecutionCase()
                .withId(randomUUID())
                .withIsCivil(true)
                .withGroupId(groupId)
                .withIsGroupMember(true)
                .withIsGroupMaster(false)
                .build();

        final Hearing hearing = CoreTestTemplates.hearing(CoreTestTemplates.defaultArguments())
                .withIsGroupProceedings(TRUE)
                .withNumberOfGroupCases(NUMBER_OF_GROUP_CASES)
                .withProsecutionCases(asList(prosecutionCase1, prosecutionCase2, prosecutionCase3, prosecutionCase4))
                .build();

        final HearingSummaries hearingSummary = target.summary(hearing).build();
        assertThat(hearingSummary.getNumberOfGroupCases().intValue(), CoreMatchers.equalTo(NUMBER_OF_GROUP_CASES));
        assertThat(hearingSummary.getProsecutionCaseSummaries().size(), equalTo(2));
        assertThat(hearingSummary.getProsecutionCaseSummaries().get(0).getIsCivil(), equalTo(true));

        final HearingSummaries hearingSummaryForToday = target.summaryForHearingsForToday(hearing).build();
        assertThat(hearingSummaryForToday.getIsGroupProceedings(), CoreMatchers.equalTo(TRUE));
        assertThat(hearingSummaryForToday.getNumberOfGroupCases().intValue(), CoreMatchers.equalTo(NUMBER_OF_GROUP_CASES));
        assertThat(hearingSummaryForToday.getProsecutionCaseSummaries().size(), equalTo(2));
        assertThat(hearingSummaryForToday.getProsecutionCaseSummaries().get(0).getIsCivil(), equalTo(true));
    }

    @Test
    public void shouldTransformHearingWithCivilBulkCases_WhenAllCasesRemoved() {
        final UUID groupId = randomUUID();

        final ProsecutionCase prosecutionCase1 = ProsecutionCase.prosecutionCase()
                .withId(randomUUID())
                .withIsCivil(true)
                .withGroupId(groupId)
                .withIsGroupMember(false)
                .withIsGroupMaster(false)
                .build();

        final ProsecutionCase prosecutionCase2 = ProsecutionCase.prosecutionCase()
                .withId(randomUUID())
                .withIsCivil(true)
                .withGroupId(groupId)
                .withIsGroupMember(false)
                .withIsGroupMaster(false)
                .build();

        final ProsecutionCase prosecutionCase3 = ProsecutionCase.prosecutionCase()
                .withId(randomUUID())
                .withIsCivil(true)
                .withGroupId(groupId)
                .withIsGroupMember(false)
                .withIsGroupMaster(false)
                .build();

        final Hearing hearing = CoreTestTemplates.hearing(CoreTestTemplates.defaultArguments())
                .withIsGroupProceedings(TRUE)
                .withNumberOfGroupCases(NUMBER_OF_GROUP_CASES)
                .withProsecutionCases(asList(prosecutionCase1, prosecutionCase2, prosecutionCase3))
                .build();

        final HearingSummaries hearingSummary = target.summary(hearing).build();
        assertThat(hearingSummary.getNumberOfGroupCases().intValue(), CoreMatchers.equalTo(NUMBER_OF_GROUP_CASES));
        assertThat(hearingSummary.getProsecutionCaseSummaries().size(), equalTo(3));
        assertThat(hearingSummary.getProsecutionCaseSummaries().get(0).getIsCivil(), equalTo(true));

        final HearingSummaries hearingSummaryForToday = target.summaryForHearingsForToday(hearing).build();
        assertThat(hearingSummaryForToday.getNumberOfGroupCases().intValue(), CoreMatchers.equalTo(NUMBER_OF_GROUP_CASES));
        assertThat(hearingSummaryForToday.getProsecutionCaseSummaries().size(), equalTo(3));
        assertThat(hearingSummaryForToday.getProsecutionCaseSummaries().get(0).getIsCivil(), equalTo(true));
    }

    @Test
    public void shouldRemoveHearingDaysVulnerableFields() {
        final UUID groupId = randomUUID();

        final ProsecutionCase prosecutionCase1 = ProsecutionCase.prosecutionCase()
                .withId(randomUUID())
                .withIsCivil(true)
                .withGroupId(groupId)
                .withIsGroupMember(false)
                .withIsGroupMaster(false)
                .build();

        final Hearing hearing = CoreTestTemplates.hearing(defaultArguments())
                .withIsGroupProceedings(TRUE)
                .withNumberOfGroupCases(NUMBER_OF_GROUP_CASES)
                .withProsecutionCases(asList(prosecutionCase1))
                .withHearingDays(asList(HearingDay.hearingDay().withCourtCentreId(randomUUID())
                        .withCourtRoomId(randomUUID()).withSittingDay(now())
                        .withIsCancelled(false)
                        .withListedDurationMinutes(3).build()))
                .build();

        final HearingSummaries hearingSummaryForToday = target.summaryForHearingsForToday(hearing).build();
        assertThat(hearingSummaryForToday.getNumberOfGroupCases().intValue(), CoreMatchers.equalTo(NUMBER_OF_GROUP_CASES));
        assertThat(hearingSummaryForToday.getProsecutionCaseSummaries().size(), equalTo(1));
        assertThat(hearingSummaryForToday.getProsecutionCaseSummaries().get(0).getIsCivil(), equalTo(true));
        assertThat(hearingSummaryForToday.getHearingDays().get(0).getCourtCentreId(),is(nullValue()));
        assertThat(hearingSummaryForToday.getHearingDays().get(0).getCourtRoomId(),is(nullValue()));
        assertThat(hearingSummaryForToday.getHearingDays().get(0).getIsCancelled(),is(nullValue()));
        assertThat(hearingSummaryForToday.getHearingDays().get(0).getListedDurationMinutes(),is(nullValue()));
    }

    // ── summaryForCheckIn ──────────────────────────────────────────────────────

    @Test
    public void summaryForCheckIn_shouldMapIdAndRoomNameOnly() {
        final UUID hearingId = randomUUID();
        final String roomName = "Courtroom 01";

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withCourtCentre(CourtCentre.courtCentre().withRoomName(roomName).build())
                .withProsecutionCases(emptyList())
                .build();

        final HearingSummaries result = target.summaryForCheckIn(hearing).build();

        assertThat(result.getId(), is(hearingId));
        assertThat(result.getCourtCentre().getRoomName(), is(roomName));
        // fields from full summary that must NOT be populated
        assertNull(result.getHearingDays());
        assertNull(result.getJurisdictionType());
        assertNull(result.getType());
        assertNull(result.getCourtApplicationSummaries());
        assertThat(result.getProsecutionCaseSummaries(), is(empty()));
    }

    @Test
    public void summaryForCheckIn_shouldMapProsecutionCaseSummaryWithCaseUrnAndDefendants() {
        final UUID hearingId = randomUUID();
        final UUID caseId = randomUUID();
        final UUID defendantId = randomUUID();
        final String caseUrn = "63GD4414126";
        final String prosecutionAuthorityReference = "Y25D24123";
        final String firstName = "Glennie";
        final String middleName = "PersonGivenName20A PersonGivenName30A";
        final String lastName = "Bailey";

        final Person personDetails = Person.person()
                .withFirstName(firstName)
                .withMiddleName(middleName)
                .withLastName(lastName)
                .build();

        final Defendant defendant = uk.gov.justice.core.courts.Defendant.defendant()
                .withId(defendantId)
                .withPersonDefendant(PersonDefendant.personDefendant().withPersonDetails(personDetails).build())
                .build();

        final ProsecutionCase prosecutionCase = ProsecutionCase.prosecutionCase()
                .withId(caseId)
                .withProsecutionCaseIdentifier(
                        ProsecutionCaseIdentifier.prosecutionCaseIdentifier()
                                .withCaseURN(caseUrn)
                                .withProsecutionAuthorityReference(prosecutionAuthorityReference)
                                .build())
                .withDefendants(asList(defendant))
                .build();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withCourtCentre(CourtCentre.courtCentre().withRoomName("Courtroom 01").build())
                .withProsecutionCases(asList(prosecutionCase))
                .build();

        final HearingSummaries result = target.summaryForCheckIn(hearing).build();

        assertThat(result.getId(), is(hearingId));
        assertThat(result.getProsecutionCaseSummaries(), hasSize(1));

        final ProsecutionCaseSummaries pcSummary = result.getProsecutionCaseSummaries().get(0);
        assertThat(pcSummary.getId(), is(caseId));
        assertThat(pcSummary.getProsecutionCaseIdentifier().getCaseURN(), is(caseUrn));
        assertThat(pcSummary.getProsecutionCaseIdentifier().getProsecutionAuthorityReference(), is(prosecutionAuthorityReference));
        // group/civil flags must NOT be set
        assertNull(pcSummary.getIsCivil());
        assertNull(pcSummary.getGroupId());

        assertThat(pcSummary.getDefendants(), hasSize(1));
        final Defendants d = pcSummary.getDefendants().get(0);
        assertThat(d.getId(), is(defendantId));
        assertThat(d.getFirstName(), is(firstName));
        assertThat(d.getMiddleName(), is(middleName));
        assertThat(d.getLastName(), is(lastName));
        // fields not in check-in response must NOT be set
        assertNull(d.getMasterDefendantId());
        assertNull(d.getSynonym());
        assertThat(d.getOffences(), is(nullValue()));
    }

    @Test
    public void summaryForCheckIn_shouldMapOrganisationNameForLegalEntityDefendant() {
        final UUID hearingId = randomUUID();
        final UUID caseId = randomUUID();
        final UUID defendantId = randomUUID();
        final String organisationName = "Acme Legal Entities Ltd";

        final Defendant defendant = uk.gov.justice.core.courts.Defendant.defendant()
                .withId(defendantId)
                .withLegalEntityDefendant(LegalEntityDefendant.legalEntityDefendant()
                        .withOrganisation(Organisation.organisation()
                                .withName(organisationName)
                                .build())
                        .build())
                .build();

        final ProsecutionCase prosecutionCase = ProsecutionCase.prosecutionCase()
                .withId(caseId)
                .withProsecutionCaseIdentifier(
                        ProsecutionCaseIdentifier.prosecutionCaseIdentifier()
                                .withCaseURN("63GD9999999")
                                .build())
                .withDefendants(asList(defendant))
                .build();

        final Hearing hearing = Hearing.hearing()
                .withId(hearingId)
                .withCourtCentre(CourtCentre.courtCentre().withRoomName("Courtroom 02").build())
                .withProsecutionCases(asList(prosecutionCase))
                .build();

        final HearingSummaries result = target.summaryForCheckIn(hearing).build();

        assertThat(result.getProsecutionCaseSummaries(), hasSize(1));
        final Defendants d = result.getProsecutionCaseSummaries().get(0).getDefendants().get(0);
        assertThat(d.getId(), is(defendantId));
        assertThat(d.getOrganisationName(), is(organisationName));
        // person name fields must NOT be set for a legal entity
        assertNull(d.getFirstName());
        assertNull(d.getMiddleName());
        assertNull(d.getLastName());
    }

    @Test
    public void summaryForCheckIn_shouldHandleNullCourtCentre() {
        final Hearing hearing = Hearing.hearing()
                .withId(randomUUID())
                .withCourtCentre(null)
                .withProsecutionCases(emptyList())
                .build();

        final HearingSummaries result = target.summaryForCheckIn(hearing).build();

        assertNull(result.getCourtCentre());
    }

    @Test
    public void summaryForCheckIn_shouldHandleNullProsecutionCaseIdentifier() {
        final ProsecutionCase prosecutionCase = ProsecutionCase.prosecutionCase()
                .withId(randomUUID())
                .withProsecutionCaseIdentifier(null)
                .withDefendants(emptyList())
                .build();

        final Hearing hearing = Hearing.hearing()
                .withId(randomUUID())
                .withCourtCentre(CourtCentre.courtCentre().withRoomName("Room 1").build())
                .withProsecutionCases(asList(prosecutionCase))
                .build();

        final HearingSummaries result = target.summaryForCheckIn(hearing).build();

        assertNull(result.getProsecutionCaseSummaries().get(0).getProsecutionCaseIdentifier());
    }

    @Test
    public void summaryForCheckIn_shouldHandleDefendantWithNoPersonDetails() {
        final UUID defendantId = randomUUID();

        final Defendant defendant = uk.gov.justice.core.courts.Defendant.defendant()
                .withId(defendantId)
                .withPersonDefendant(null)
                .build();

        final ProsecutionCase prosecutionCase = ProsecutionCase.prosecutionCase()
                .withId(randomUUID())
                .withDefendants(asList(defendant))
                .build();

        final Hearing hearing = Hearing.hearing()
                .withId(randomUUID())
                .withCourtCentre(CourtCentre.courtCentre().withRoomName("Room 1").build())
                .withProsecutionCases(asList(prosecutionCase))
                .build();

        final HearingSummaries result = target.summaryForCheckIn(hearing).build();

        final Defendants d = result.getProsecutionCaseSummaries().get(0).getDefendants().get(0);
        assertThat(d.getId(), is(defendantId));
        assertNull(d.getFirstName());
        assertNull(d.getMiddleName());
        assertNull(d.getLastName());
    }

    @Test
    public void summaryForCheckIn_shouldReturnEmptyProsecutionCasesWhenNullList() {
        final Hearing hearing = Hearing.hearing()
                .withId(randomUUID())
                .withCourtCentre(CourtCentre.courtCentre().withRoomName("Room 1").build())
                .withProsecutionCases(null)
                .build();

        final HearingSummaries result = target.summaryForCheckIn(hearing).build();

        assertNotNull(result.getProsecutionCaseSummaries());
        assertThat(result.getProsecutionCaseSummaries(), is(empty()));
    }
}
