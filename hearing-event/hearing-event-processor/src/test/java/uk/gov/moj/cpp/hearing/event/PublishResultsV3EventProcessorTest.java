package uk.gov.moj.cpp.hearing.event;

import static java.util.UUID.randomUUID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;
import static uk.gov.justice.services.test.utils.core.messaging.MetadataBuilderFactory.metadataWithRandomUUID;
import static uk.gov.moj.cpp.hearing.event.NowsTemplates.resultsSharedV3Template;
import static uk.gov.moj.cpp.hearing.test.CoreTestTemplates.resultLine2;

import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.CourtApplicationCase;
import uk.gov.justice.core.courts.CourtApplicationParty;
import uk.gov.justice.core.courts.CourtOrder;
import uk.gov.justice.core.courts.CourtOrderOffence;
import uk.gov.justice.core.courts.Defendant;
import uk.gov.justice.core.courts.HearingDay;
import uk.gov.justice.core.courts.JudicialResult;
import uk.gov.justice.core.courts.JudicialResultPrompt;
import uk.gov.justice.core.courts.Offence;
import uk.gov.justice.core.courts.ProsecutionCaseIdentifier;
import uk.gov.justice.core.courts.ResultLine2;
import uk.gov.justice.hearing.courts.referencedata.OrganisationalUnit;
import uk.gov.justice.services.common.converter.JsonObjectToObjectConverter;
import uk.gov.justice.services.common.converter.ObjectToJsonObjectConverter;
import uk.gov.justice.services.core.sender.Sender;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.justice.services.test.utils.framework.api.JsonObjectConvertersFactory;
import uk.gov.moj.cpp.hearing.common.ReferenceDataLoader;
import uk.gov.moj.cpp.hearing.domain.event.result.ResultsSharedSuccess;
import uk.gov.moj.cpp.hearing.domain.event.result.ResultsSharedV3;
import uk.gov.moj.cpp.hearing.event.delegates.PublishResultsDelegateV3;
import uk.gov.moj.cpp.hearing.event.delegates.UpdateDefendantWithApplicationDetailsDelegateV3;
import uk.gov.moj.cpp.hearing.event.delegates.UpdateResultLineStatusDelegateV3;
import uk.gov.moj.cpp.hearing.event.helper.TreeNode;
import uk.gov.moj.cpp.hearing.event.nowsdomain.referencedata.resultdefinition.ResultDefinition;
import uk.gov.moj.cpp.hearing.event.service.ReferenceDataService;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import javax.json.JsonArray;
import javax.json.JsonObject;
import javax.json.JsonObjectBuilder;

import org.hamcrest.CoreMatchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
public class PublishResultsV3EventProcessorTest {

    private static final String PRISON = "HMP Example";
    private static final String HOSPITAL = "Example Hospital";
    private static final String OTHER_PRISON = "HMP Sample";
    private static final LocalDate SHARED_DAY = LocalDate.now(ZoneOffset.UTC).plusDays(1);

    @Spy
    private JsonObjectToObjectConverter jsonObjectToObjectConverter = new JsonObjectConvertersFactory().jsonObjectToObjectConverter();

    @Spy
    private ObjectToJsonObjectConverter objectToJsonObjectConverter = new JsonObjectConvertersFactory().objectToJsonObjectConverter();

    @Mock
    private Sender sender;

    @Mock
    private UpdateResultLineStatusDelegateV3 updateResultLineStatusDelegate;

    @Mock
    private PublishResultsDelegateV3 publishResultsDelegate;

    @Mock
    private UpdateDefendantWithApplicationDetailsDelegateV3 updateDefendantWithApplicationDetailsDelegate;

    @Mock
    private ReferenceDataService referenceDataService;

    @Mock
    private ReferenceDataLoader referenceDataLoader;

    @Mock
    private NewTargetToLegacyTargetConverter newTargetToLegacyTargetConverter;

    @InjectMocks
    private PublishResultsV3EventProcessor publishResultsEventProcessor;

    @Captor
    private ArgumentCaptor<Sender> senderArgumentCaptor;

    @Captor
    private ArgumentCaptor<JsonEnvelope> eventArgumentCaptor;


    @BeforeEach
    public void initMocks() {
        MockitoAnnotations.initMocks(this);
    }

    @Test
    public void shouldHandleShareResult() {
        final ResultsSharedV3 resultsSharedV3 = resultsSharedV3Template();
        final JsonEnvelope event = envelopeFrom(metadataWithRandomUUID("hearing.events.results-shared-v3"),
                objectToJsonObjectConverter.convert(resultsSharedV3));

        final UUID resultDefinitionId = randomUUID();
        final ResultDefinition resultDefinition = new ResultDefinition();
        final TreeNode resultDefinitionTreeNode = new TreeNode(resultDefinitionId, resultDefinition);

        when(referenceDataLoader.getOrganisationUnitById(eq(resultsSharedV3.getHearing().getCourtCentre().getId()))).thenReturn(buildOrganisationalUnit());
        when(referenceDataService.getResultDefinitionTreeNodeById(any(), any(), any())).thenReturn(resultDefinitionTreeNode);
        when(jsonObjectToObjectConverter.convert(event.payloadAsJsonObject(), ResultsSharedV3.class)).thenReturn(resultsSharedV3);
        when(newTargetToLegacyTargetConverter.convert(any())).thenReturn((resultsSharedV3.getTargets()));
        publishResultsEventProcessor.resultsShared(event);

        verify(updateResultLineStatusDelegate).updateDaysResultLineStatus(sender, event, resultsSharedV3);
        verify(publishResultsDelegate).shareResults(any(), any(), any(), any());

    }

    @Test
    public void shouldHandleShareResultWithDeletedResultLines() {
        final ResultsSharedV3 resultsSharedV3 = resultsSharedV3Template();
        final ResultLine2 deletedResultLine = resultLine2(randomUUID());
        deletedResultLine.setIsDeleted(Boolean.TRUE);
        resultsSharedV3.getTargets().get(0).getResultLines().add(deletedResultLine);
        final TreeNode<ResultDefinition> resultDefinitionTreeNode = new TreeNode<>(randomUUID(), new ResultDefinition());

        final JsonEnvelope event = envelopeFrom(metadataWithRandomUUID("hearing.events.results-shared-v3"), objectToJsonObjectConverter.convert(resultsSharedV3));

        when(referenceDataLoader.getOrganisationUnitById(eq(resultsSharedV3.getHearing().getCourtCentre().getId()))).thenReturn(buildOrganisationalUnit());
        when(newTargetToLegacyTargetConverter.convert(any())).thenReturn((resultsSharedV3.getTargets()));
        when(jsonObjectToObjectConverter.convert(event.payloadAsJsonObject(), ResultsSharedV3.class)).thenReturn(resultsSharedV3);
        when(referenceDataService.getResultDefinitionTreeNodeById(any(), any(), any())).thenReturn(resultDefinitionTreeNode);

        publishResultsEventProcessor.resultsShared(event);

        verify(referenceDataService, times(2)).getResultDefinitionTreeNodeById(any(), any(), any());
        verify(publishResultsDelegate).shareResults(any(), any(), any(), any());
    }

    @Test
    public void shouldHandleShareResultSuccess() {
        final UUID hearingId = randomUUID();
        final ResultsSharedSuccess resultsSharedSuccess = ResultsSharedSuccess.builder()
                .withHearingId(hearingId).build();
        final JsonEnvelope event = envelopeFrom(metadataWithRandomUUID("hearing.events.results-shared-success"),
                objectToJsonObjectConverter.convert(resultsSharedSuccess));
        publishResultsEventProcessor.resultsSharedSuccess(event);

        verify(sender).send(eventArgumentCaptor.capture());
        final JsonEnvelope envelopeOut = this.eventArgumentCaptor.getValue();
        assertThat(envelopeOut.metadata().name(), CoreMatchers.is("public.events.hearing.hearing-resulted-success"));

    }

    @Test
    public void shouldRecordTheCaseDefendantsPrisonOnANewResultOfAMultiDayHearing() {
        final ResultsSharedV3 resultsSharedV3 = multiDayResultsShared();
        final Defendant defendant = firstDefendant(resultsSharedV3);
        defendant.getOffences().get(0).setJudicialResults(List.of(prisonResult(true, null)));

        shareResults(resultsSharedV3);

        final JsonObject payload = recordedCustodialEstablishmentPayload().orElseThrow();
        assertThat(payload.getString("hearingId"), is(resultsSharedV3.getHearing().getId().toString()));
        assertThat(payload.getString("hearingDay"), is(SHARED_DAY.toString()));
        assertThat(payload.getJsonArray("establishments").size(), is(1));
        final JsonObject establishment = payload.getJsonArray("establishments").getJsonObject(0);
        assertThat(establishment.getString("personId"), is(defendant.getId().toString()));
        assertThat(establishment.getString("establishment"), is(PRISON));
        assertThat(establishment.containsKey("applicationId"), is(false));
        // The public event then comes from the recorded event, not from this processor.
        assertThat(publicEstablishmentRecordedPayload().isPresent(), is(false));
    }

    /**
     * As in Progression, a case defendant's custodial establishment can also be a hospital.
     */
    @Test
    public void shouldRecordTheCaseDefendantsHospital() {
        final ResultsSharedV3 resultsSharedV3 = multiDayResultsShared();
        final Defendant defendant = firstDefendant(resultsSharedV3);
        defendant.getOffences().get(0).setJudicialResults(List.of(resultWithPrompt("hospitalOrganisationName", HOSPITAL, true, null)));

        shareResults(resultsSharedV3);

        final JsonObject establishment = recordedCustodialEstablishmentPayload().orElseThrow().getJsonArray("establishments").getJsonObject(0);
        assertThat(establishment.getString("personId"), is(defendant.getId().toString()));
        assertThat(establishment.getString("establishment"), is(HOSPITAL));
    }

    /**
     * As in Progression, one value per defendant: the first one found in offence, result and prompt
     * order.
     */
    @Test
    public void shouldRecordOnlyTheFirstEstablishmentFoundForADefendant() {
        final ResultsSharedV3 resultsSharedV3 = multiDayResultsShared();
        final Defendant defendant = firstDefendant(resultsSharedV3);
        defendant.getOffences().get(0).setJudicialResults(List.of(
                prisonResult(true, null),
                resultWithPrompt("hospitalOrganisationName", HOSPITAL, true, null)));

        shareResults(resultsSharedV3);

        final JsonObject payload = recordedCustodialEstablishmentPayload().orElseThrow();
        assertThat(payload.getJsonArray("establishments").size(), is(1));
        assertThat(payload.getJsonArray("establishments").getJsonObject(0).getString("establishment"), is(PRISON));
    }

    /**
     * A result's other prompts come before the establishment prompt, and a prompt's reference is
     * optional: a prompt without one is skipped, and the establishment prompt after it is still found.
     */
    @Test
    public void shouldFindTheEstablishmentAfterOtherPromptsIncludingOneWithoutAReference() {
        final ResultsSharedV3 resultsSharedV3 = multiDayResultsShared();
        final Defendant defendant = firstDefendant(resultsSharedV3);
        defendant.getOffences().get(0).setJudicialResults(List.of(JudicialResult.judicialResult()
                .withJudicialResultId(randomUUID())
                .withIsNewAmendment(true)
                .withJudicialResultPrompts(List.of(
                        JudicialResultPrompt.judicialResultPrompt().withValue("no reference").build(),
                        JudicialResultPrompt.judicialResultPrompt().withPromptReference("imprisonmentPeriod").withValue("6 months").build(),
                        JudicialResultPrompt.judicialResultPrompt().withPromptReference("prisonOrganisationName").withValue(PRISON).build()))
                .build()));

        shareResults(resultsSharedV3);

        final JsonObject establishment = recordedCustodialEstablishmentPayload().orElseThrow().getJsonArray("establishments").getJsonObject(0);
        assertThat(establishment.getString("personId"), is(defendant.getId().toString()));
        assertThat(establishment.getString("establishment"), is(PRISON));
    }

    /**
     * Every person resulted in the share goes in the one command: the case defendant without an
     * application id, the application subject with its application id.
     */
    @Test
    public void shouldRecordEveryPersonOfTheShareInOneCommand() {
        final ResultsSharedV3 resultsSharedV3 = multiDayResultsShared();
        final Defendant defendant = firstDefendant(resultsSharedV3);
        defendant.getOffences().get(0).setJudicialResults(List.of(prisonResult(true, null)));
        final UUID applicationId = randomUUID();
        final UUID subjectId = randomUUID();
        resultsSharedV3.getHearing().setCourtApplications(List.of(linkedApplication(resultsSharedV3, applicationId, subjectId,
                resultWithPrompt("prisonOrganisationName", OTHER_PRISON, true, null))));

        shareResults(resultsSharedV3);

        final JsonArray establishments = recordedCustodialEstablishmentPayload().orElseThrow().getJsonArray("establishments");
        assertThat(establishments.size(), is(2));
        assertThat(establishments.getJsonObject(0).getString("personId"), is(defendant.getId().toString()));
        assertThat(establishments.getJsonObject(0).getString("establishment"), is(PRISON));
        assertThat(establishments.getJsonObject(0).containsKey("applicationId"), is(false));
        assertThat(establishments.getJsonObject(1).getString("personId"), is(subjectId.toString()));
        assertThat(establishments.getJsonObject(1).getString("establishment"), is(OTHER_PRISON));
        assertThat(establishments.getJsonObject(1).getString("applicationId"), is(applicationId.toString()));
    }

    /**
     * As in Progression, the case route matches the prompt reference exactly, while the application
     * route ignores its case.
     */
    @Test
    public void shouldMatchThePromptReferenceExactlyForACaseDefendant() {
        final ResultsSharedV3 resultsSharedV3 = multiDayResultsShared();
        firstDefendant(resultsSharedV3).getOffences().get(0).setJudicialResults(List.of(resultWithPrompt("PRISONORGANISATIONNAME", PRISON, true, null)));

        shareResults(resultsSharedV3);

        assertRecordedWithNoEstablishment(resultsSharedV3);
    }

    @Test
    public void shouldMatchThePromptReferenceInAnyCaseForAnApplicationSubject() {
        final ResultsSharedV3 resultsSharedV3 = multiDayResultsShared();
        final UUID applicationId = randomUUID();
        final UUID subjectId = randomUUID();
        resultsSharedV3.getHearing().setCourtApplications(List.of(linkedApplication(resultsSharedV3, applicationId, subjectId,
                resultWithPrompt("PRISONORGANISATIONNAME", PRISON, true, null))));

        shareResults(resultsSharedV3);

        assertSubjectRecorded(subjectId, applicationId);
    }

    @Test
    public void shouldNotRecordAnUnchangedResend() {
        final ResultsSharedV3 resultsSharedV3 = multiDayResultsShared();
        firstDefendant(resultsSharedV3).getOffences().get(0).setJudicialResults(List.of(prisonResult(false, null)));

        shareResults(resultsSharedV3);

        assertRecordedWithNoEstablishment(resultsSharedV3);
    }

    /**
     * Amend & re-share is out of scope until CHD-2154: an amended line is new to this share but
     * carries an amendment date, so it is skipped.
     */
    @Test
    public void shouldNotRecordAnAmendedResult() {
        final ResultsSharedV3 resultsSharedV3 = multiDayResultsShared();
        firstDefendant(resultsSharedV3).getOffences().get(0).setJudicialResults(List.of(prisonResult(true, LocalDate.now())));

        shareResults(resultsSharedV3);

        assertRecordedWithNoEstablishment(resultsSharedV3);
    }

    @Test
    public void shouldNotRecordForASingleDayHearing() {
        final ResultsSharedV3 resultsSharedV3 = resultsSharedV3Template();
        resultsSharedV3.getHearing().setHearingDays(List.of(hearingDay(1)));
        firstDefendant(resultsSharedV3).getOffences().get(0).setJudicialResults(List.of(prisonResult(true, null)));

        shareResults(resultsSharedV3);

        assertThat(recordedCustodialEstablishmentPayload().isPresent(), is(false));
        assertThat(publicEstablishmentRecordedPayload().isPresent(), is(false));
    }

    /**
     * A court-order application (for example a breach) can result the order's offences rather
     * than the application itself; the prison prompt on such a result belongs to the subject.
     */
    @Test
    public void shouldRecordTheSubjectOfACourtOrderApplicationFromACourtOrderOffenceResult() {
        final ResultsSharedV3 resultsSharedV3 = multiDayResultsShared();
        final UUID applicationId = randomUUID();
        final UUID subjectId = randomUUID();
        resultsSharedV3.getHearing().setCourtApplications(List.of(CourtApplication.courtApplication()
                .withId(applicationId)
                .withSubject(CourtApplicationParty.courtApplicationParty().withId(subjectId).build())
                .withCourtOrder(CourtOrder.courtOrder()
                        .withId(randomUUID())
                        .withCourtOrderOffences(List.of(CourtOrderOffence.courtOrderOffence()
                                .withProsecutionCaseIdentifier(prosecutionCaseIdentifier(resultsSharedV3))
                                .withOffence(Offence.offence().withId(randomUUID()).withJudicialResults(List.of(prisonResult(true, null))).build())
                                .build()))
                        .build())
                .build()));

        shareResults(resultsSharedV3);

        assertSubjectRecorded(subjectId, applicationId);
    }

    @Test
    public void shouldRecordTheSubjectOfALinkedApplicationFromALinkedCaseOffenceResult() {
        final ResultsSharedV3 resultsSharedV3 = multiDayResultsShared();
        final UUID applicationId = randomUUID();
        final UUID subjectId = randomUUID();
        resultsSharedV3.getHearing().setCourtApplications(List.of(CourtApplication.courtApplication()
                .withId(applicationId)
                .withSubject(CourtApplicationParty.courtApplicationParty().withId(subjectId).build())
                .withCourtApplicationCases(List.of(CourtApplicationCase.courtApplicationCase()
                        .withProsecutionCaseId(randomUUID())
                        .withProsecutionCaseIdentifier(prosecutionCaseIdentifier(resultsSharedV3))
                        .withOffences(List.of(Offence.offence().withId(randomUUID()).withJudicialResults(List.of(prisonResult(true, null))).build()))
                        .build()))
                .build()));

        shareResults(resultsSharedV3);

        assertSubjectRecorded(subjectId, applicationId);
    }

    /**
     * As in Progression, an application with linked cases is read from the linked cases' offences
     * only: its court order's offences and its application-level results are not read.
     */
    @Test
    public void shouldReadOnlyTheLinkedCaseOffencesOfAnApplicationWithLinkedCases() {
        final ResultsSharedV3 resultsSharedV3 = multiDayResultsShared();
        resultsSharedV3.getHearing().setCourtApplications(List.of(CourtApplication.courtApplication()
                .withId(randomUUID())
                .withSubject(CourtApplicationParty.courtApplicationParty().withId(randomUUID()).build())
                .withJudicialResults(List.of(prisonResult(true, null)))
                .withCourtApplicationCases(List.of(CourtApplicationCase.courtApplicationCase()
                        .withProsecutionCaseId(randomUUID())
                        .withProsecutionCaseIdentifier(prosecutionCaseIdentifier(resultsSharedV3))
                        .build()))
                .withCourtOrder(CourtOrder.courtOrder()
                        .withId(randomUUID())
                        .withCourtOrderOffences(List.of(CourtOrderOffence.courtOrderOffence()
                                .withProsecutionCaseIdentifier(prosecutionCaseIdentifier(resultsSharedV3))
                                .withOffence(Offence.offence().withId(randomUUID()).withJudicialResults(List.of(prisonResult(true, null))).build())
                                .build()))
                        .build())
                .build()));

        shareResults(resultsSharedV3);

        assertRecordedWithNoEstablishment(resultsSharedV3);
    }

    /**
     * As in Progression, only the prison prompt is read for an application subject.
     */
    @Test
    public void shouldNotRecordAHospitalForAnApplicationSubject() {
        final ResultsSharedV3 resultsSharedV3 = multiDayResultsShared();
        resultsSharedV3.getHearing().setCourtApplications(List.of(CourtApplication.courtApplication()
                .withId(randomUUID())
                .withSubject(CourtApplicationParty.courtApplicationParty().withId(randomUUID()).build())
                .withCourtApplicationCases(List.of(CourtApplicationCase.courtApplicationCase()
                        .withProsecutionCaseId(randomUUID())
                        .withProsecutionCaseIdentifier(prosecutionCaseIdentifier(resultsSharedV3))
                        .withOffences(List.of(Offence.offence().withId(randomUUID())
                                .withJudicialResults(List.of(resultWithPrompt("hospitalOrganisationName", HOSPITAL, true, null))).build()))
                        .build()))
                .build()));

        shareResults(resultsSharedV3);

        assertRecordedWithNoEstablishment(resultsSharedV3);
    }

    @Test
    public void shouldNotRecordForAHearingWithoutHearingDays() {
        final ResultsSharedV3 resultsSharedV3 = multiDayResultsShared();
        resultsSharedV3.getHearing().setHearingDays(null);
        firstDefendant(resultsSharedV3).getOffences().get(0).setJudicialResults(List.of(prisonResult(true, null)));

        shareResults(resultsSharedV3);

        assertThat(recordedCustodialEstablishmentPayload().isPresent(), is(false));
        assertThat(publicEstablishmentRecordedPayload().isPresent(), is(false));
    }

    /**
     * The application route applies the same first-share filter as the case route: an unchanged
     * re-send and (until CHD-2154) an amended line raise nothing.
     */
    @Test
    public void shouldNotRecordAnUnchangedOrAmendedResultForAnApplicationSubject() {
        final ResultsSharedV3 resultsSharedV3 = multiDayResultsShared();
        resultsSharedV3.getHearing().setCourtApplications(List.of(
                linkedApplication(resultsSharedV3, randomUUID(), randomUUID(), prisonResult(false, null)),
                linkedApplication(resultsSharedV3, randomUUID(), randomUUID(), prisonResult(true, LocalDate.now()))));

        shareResults(resultsSharedV3);

        assertRecordedWithNoEstablishment(resultsSharedV3);
    }

    @Test
    public void shouldNotRecordForAStandaloneApplication() {
        final ResultsSharedV3 resultsSharedV3 = multiDayResultsShared();
        resultsSharedV3.getHearing().setCourtApplications(List.of(CourtApplication.courtApplication()
                .withId(randomUUID())
                .withSubject(CourtApplicationParty.courtApplicationParty().withId(randomUUID()).build())
                .withJudicialResults(List.of(prisonResult(true, null)))
                .build()));

        shareResults(resultsSharedV3);

        assertRecordedWithNoEstablishment(resultsSharedV3);
    }

    /**
     * A multi-day share with no establishment still sends the record command, with an empty list,
     * so the recorded event and the public event raised from it carry the hearing's full state.
     * This processor never raises the public event itself.
     */
    private void assertRecordedWithNoEstablishment(final ResultsSharedV3 resultsSharedV3) {
        final JsonObject payload = recordedCustodialEstablishmentPayload().orElseThrow();
        assertThat(payload.getString("hearingId"), is(resultsSharedV3.getHearing().getId().toString()));
        assertThat(payload.getString("hearingDay"), is(resultsSharedV3.getHearingDay().toString()));
        assertThat(payload.getJsonArray("establishments").isEmpty(), is(true));
        assertThat(publicEstablishmentRecordedPayload().isPresent(), is(false));
    }

    private void assertSubjectRecorded(final UUID subjectId, final UUID applicationId) {
        final JsonObject establishment = recordedCustodialEstablishmentPayload().orElseThrow().getJsonArray("establishments").getJsonObject(0);
        assertThat(establishment.getString("personId"), is(subjectId.toString()));
        assertThat(establishment.getString("applicationId"), is(applicationId.toString()));
        assertThat(establishment.getString("establishment"), is(PRISON));
    }

    /**
     * The standard template on a two-day hearing, shared on {@code SHARED_DAY}. The template has no
     * hearing day and the event has no setter, so the day is added through the JSON form.
     */
    private ResultsSharedV3 multiDayResultsShared() {
        final JsonObjectBuilder withHearingDay = createObjectBuilder();
        objectToJsonObjectConverter.convert(resultsSharedV3Template()).forEach(withHearingDay::add);
        withHearingDay.add("hearingDay", SHARED_DAY.toString());
        final ResultsSharedV3 resultsSharedV3 = jsonObjectToObjectConverter.convert(withHearingDay.build(), ResultsSharedV3.class);
        resultsSharedV3.getHearing().setHearingDays(List.of(hearingDay(1), hearingDay(2)));
        return resultsSharedV3;
    }

    private static CourtApplication linkedApplication(final ResultsSharedV3 resultsSharedV3, final UUID applicationId, final UUID subjectId, final JudicialResult judicialResult) {
        return CourtApplication.courtApplication()
                .withId(applicationId)
                .withSubject(CourtApplicationParty.courtApplicationParty().withId(subjectId).build())
                .withCourtApplicationCases(List.of(CourtApplicationCase.courtApplicationCase()
                        .withProsecutionCaseId(randomUUID())
                        .withProsecutionCaseIdentifier(prosecutionCaseIdentifier(resultsSharedV3))
                        .withOffences(List.of(Offence.offence().withId(randomUUID()).withJudicialResults(List.of(judicialResult)).build()))
                        .build()))
                .build();
    }

    private static HearingDay hearingDay(final int daysFromNow) {
        return HearingDay.hearingDay().withSittingDay(ZonedDateTime.now(ZoneOffset.UTC).plusDays(daysFromNow)).withListedDurationMinutes(60).build();
    }

    private static Defendant firstDefendant(final ResultsSharedV3 resultsSharedV3) {
        return resultsSharedV3.getHearing().getProsecutionCases().get(0).getDefendants().get(0);
    }

    private static ProsecutionCaseIdentifier prosecutionCaseIdentifier(final ResultsSharedV3 resultsSharedV3) {
        return resultsSharedV3.getHearing().getProsecutionCases().get(0).getProsecutionCaseIdentifier();
    }

    private static JudicialResult prisonResult(final Boolean isNewAmendment, final LocalDate amendmentDate) {
        return resultWithPrompt("prisonOrganisationName", PRISON, isNewAmendment, amendmentDate);
    }

    private static JudicialResult resultWithPrompt(final String promptReference, final String value, final Boolean isNewAmendment, final LocalDate amendmentDate) {
        return JudicialResult.judicialResult()
                .withJudicialResultId(randomUUID())
                .withIsNewAmendment(isNewAmendment)
                .withAmendmentDate(amendmentDate)
                .withJudicialResultPrompts(List.of(JudicialResultPrompt.judicialResultPrompt()
                        .withPromptReference(promptReference)
                        .withValue(value)
                        .build()))
                .build();
    }

    private void shareResults(final ResultsSharedV3 resultsSharedV3) {
        final JsonEnvelope event = envelopeFrom(metadataWithRandomUUID("hearing.events.results-shared-v3"), objectToJsonObjectConverter.convert(resultsSharedV3));
        when(referenceDataLoader.getOrganisationUnitById(eq(resultsSharedV3.getHearing().getCourtCentre().getId()))).thenReturn(buildOrganisationalUnit());
        when(referenceDataService.getResultDefinitionTreeNodeById(any(), any(), any())).thenReturn(new TreeNode<>(randomUUID(), new ResultDefinition()));
        when(jsonObjectToObjectConverter.convert(event.payloadAsJsonObject(), ResultsSharedV3.class)).thenReturn(resultsSharedV3);
        when(newTargetToLegacyTargetConverter.convert(any())).thenReturn(resultsSharedV3.getTargets());

        publishResultsEventProcessor.resultsShared(event);
    }

    /**
     * The payload of the record command, checking that the share sent it at most once.
     */
    private Optional<JsonObject> recordedCustodialEstablishmentPayload() {
        return sentAtMostOnce("hearing.command.record-hearing-day-custodial-establishment");
    }

    /**
     * The payload of the public event, if this processor sent one (it must not: the event comes
     * from the recorded event).
     */
    private Optional<JsonObject> publicEstablishmentRecordedPayload() {
        return sentAtMostOnce("public.hearing.hearing-day-custodial-establishment-recorded");
    }

    private Optional<JsonObject> sentAtMostOnce(final String name) {
        final List<JsonObject> payloads = mockingDetails(sender).getInvocations().stream()
                .filter(invocation -> "send".equals(invocation.getMethod().getName()))
                .map(invocation -> invocation.getArgument(0))
                .filter(JsonEnvelope.class::isInstance)
                .map(JsonEnvelope.class::cast)
                .filter(envelope -> name.equals(envelope.metadata().name()))
                .map(JsonEnvelope::payloadAsJsonObject)
                .toList();
        assertThat("one " + name + " per share at most", payloads.size() <= 1, is(true));
        return payloads.stream().findFirst();
    }

    private OrganisationalUnit buildOrganisationalUnit() {
        return OrganisationalUnit.organisationalUnit()
                .withOucode("123ABCD")
                .withIsWelsh(true)
                .withOucodeL3WelshName("Welsh Court Centre")
                .withWelshAddress1("Welsh 1")
                .withWelshAddress2("Welsh 2")
                .withWelshAddress3("Welsh 3")
                .withWelshAddress4("Welsh 4")
                .withWelshAddress5("Welsh 5")
                .withPostcode("LL55 2DF")
                .build();
    }
}
