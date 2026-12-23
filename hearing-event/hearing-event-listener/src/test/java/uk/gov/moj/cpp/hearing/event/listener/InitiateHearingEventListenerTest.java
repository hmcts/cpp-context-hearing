package uk.gov.moj.cpp.hearing.event.listener;

import static java.util.Collections.singletonList;
import static java.util.UUID.randomUUID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.core.Is.is;
import static org.hamcrest.core.IsNull.notNullValue;
import static org.hamcrest.core.IsNull.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;
import static uk.gov.justice.services.messaging.JsonObjects.createReader;
import static uk.gov.justice.services.test.utils.core.matchers.JsonEnvelopeMatcher.jsonEnvelope;
import static uk.gov.justice.services.test.utils.core.messaging.MetadataBuilderFactory.metadataWithRandomUUID;
import static uk.gov.justice.services.test.utils.core.random.RandomGenerator.PAST_LOCAL_DATE;
import static uk.gov.justice.services.test.utils.core.random.RandomGenerator.STRING;
import static uk.gov.justice.services.test.utils.core.reflection.ReflectionUtil.setField;
import static uk.gov.moj.cpp.hearing.test.TestTemplates.InitiateHearingCommandTemplates.minimumInitiateHearingTemplate;
import static uk.gov.moj.cpp.hearing.test.matchers.BeanMatcher.isBean;

import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.CourtApplicationCase;
import uk.gov.justice.core.courts.CourtApplicationParty;
import uk.gov.justice.core.courts.BailStatus;
import uk.gov.justice.core.courts.Defendant;
import uk.gov.justice.core.courts.LaaReference;
import uk.gov.justice.core.courts.PersonDefendant;
import uk.gov.justice.core.courts.ProsecutionCase;
import uk.gov.justice.core.courts.Verdict;
import uk.gov.justice.core.courts.VerdictType;
import uk.gov.justice.services.common.converter.JsonObjectToObjectConverter;
import uk.gov.justice.services.common.converter.ObjectToJsonObjectConverter;
import uk.gov.justice.services.common.converter.jackson.ObjectMapperProducer;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.justice.services.messaging.Metadata;
import uk.gov.moj.cpp.hearing.command.initiate.InitiateHearingCommand;
import uk.gov.moj.cpp.hearing.domain.event.ApplicationDetailChanged;
import uk.gov.moj.cpp.hearing.domain.event.ApplicationLaareferenceUpdated;
import uk.gov.moj.cpp.hearing.domain.event.ConvictionDateAdded;
import uk.gov.moj.cpp.hearing.domain.event.ConvictionDateRemoved;
import uk.gov.moj.cpp.hearing.domain.event.ExistingHearingUpdated;
import uk.gov.moj.cpp.hearing.domain.event.HearingExtended;
import uk.gov.moj.cpp.hearing.domain.event.InheritedPlea;
import uk.gov.moj.cpp.hearing.domain.event.InheritedVerdictAdded;
import uk.gov.moj.cpp.hearing.mapping.CourtCentreJPAMapper;
import uk.gov.moj.cpp.hearing.mapping.HearingJPAMapper;
import uk.gov.moj.cpp.hearing.mapping.PleaJPAMapper;
import uk.gov.moj.cpp.hearing.mapping.ProsecutionCaseJPAMapper;
import uk.gov.moj.cpp.hearing.mapping.VerdictJPAMapper;
import uk.gov.moj.cpp.hearing.persist.entity.ha.DelegatedPowers;
import uk.gov.moj.cpp.hearing.persist.entity.ha.Hearing;
import uk.gov.moj.cpp.hearing.persist.entity.ha.HearingSnapshotKey;
import uk.gov.moj.cpp.hearing.persist.entity.ha.Offence;
import uk.gov.moj.cpp.hearing.persist.entity.ha.Plea;
import uk.gov.moj.cpp.hearing.repository.HearingApplicationRepository;
import uk.gov.moj.cpp.hearing.repository.HearingRepository;
import uk.gov.moj.cpp.hearing.repository.OffenceRepository;
import uk.gov.moj.cpp.hearing.repository.ProsecutionCaseRepository;

import java.io.IOException;
import java.io.StringReader;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;


import jakarta.json.JsonObject;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;
import org.hamcrest.CoreMatchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
public class InitiateHearingEventListenerTest {
    private static final String GUILTY = "GUILTY";

    private static final String CHANGE_TO_GUILTY_MAGISTRATES_COURT = "CHANGE_TO_GUILTY_MAGISTRATES_COURT";

    @Mock
    private HearingRepository hearingRepository;

    @Mock
    private HearingJPAMapper hearingJPAMapper;

    @Mock
    private CourtCentreJPAMapper courtCentreJPAMapper;

    @Mock
    private PleaJPAMapper pleaJPAMapper;

    @Mock
    private VerdictJPAMapper verdictJPAMapper;

    @Mock
    private ProsecutionCaseRepository prosecutionCaseRepository;

    @Mock
    private ProsecutionCaseJPAMapper prosecutionCaseJPAMapper;

    @Mock
    private OffenceRepository offenceRepository;

    @Mock
    private HearingApplicationRepository hearingApplicationRepository;

    @InjectMocks
    private InitiateHearingEventListener initiateHearingEventListener;

    @Spy
    private JsonObjectToObjectConverter jsonObjectToObjectConverter;

    @Spy
    private ObjectToJsonObjectConverter objectToJsonObjectConverter;

    @BeforeEach
    public void setup() {
        setField(this.jsonObjectToObjectConverter, "objectMapper", new ObjectMapperProducer().objectMapper());
        setField(this.objectToJsonObjectConverter, "mapper", new ObjectMapperProducer().objectMapper());
        reset(prosecutionCaseJPAMapper, prosecutionCaseRepository, hearingJPAMapper, offenceRepository, hearingRepository, offenceRepository);
    }

    @Test
    public void shouldInsertHearingWhenInitiatedWithoutApplication() {

        final InitiateHearingCommand command = minimumInitiateHearingTemplate();

        final uk.gov.justice.core.courts.Hearing hearing = command.getHearing();
        hearing.setCourtApplications(null);

        when(hearingJPAMapper.toJPA(any(uk.gov.justice.core.courts.Hearing.class))).thenReturn(new Hearing());

        initiateHearingEventListener.newHearingInitiated(getInitiateHearingJsonEnvelope(hearing));

        final ArgumentCaptor<Hearing> hearingExArgumentCaptor = ArgumentCaptor.forClass(Hearing.class);

        verify(hearingRepository, times(1)).save(hearingExArgumentCaptor.capture());
        verify(hearingApplicationRepository, never()).insertIfAbsent(any(), any());
    }

    @Test
    public void shouldInsertHearingWhenInitiatedWithApplication() {

        final InitiateHearingCommand command = minimumInitiateHearingTemplate();

        final uk.gov.justice.core.courts.Hearing hearing = command.getHearing();

        when(hearingJPAMapper.toJPA(any(uk.gov.justice.core.courts.Hearing.class))).thenReturn(new Hearing());

        initiateHearingEventListener.newHearingInitiated(getInitiateHearingJsonEnvelope(hearing));

        final ArgumentCaptor<Hearing> hearingExArgumentCaptor = ArgumentCaptor.forClass(Hearing.class);

        verify(hearingRepository, times(1)).save(hearingExArgumentCaptor.capture());
        verify(hearingApplicationRepository).insertIfAbsent(any(UUID.class), eq(hearing.getId()));
    }

    @Test
    public void shouldNotResaveHearingWhenInitRedeliveredButShouldEnsureLinkRowsPresent() {

        final InitiateHearingCommand command = minimumInitiateHearingTemplate();
        final uk.gov.justice.core.courts.Hearing hearing = command.getHearing();

        final Hearing existing = new Hearing();
        existing.setId(hearing.getId());
        when(hearingRepository.findOptionalBy(hearing.getId())).thenReturn(Optional.of(existing));

        initiateHearingEventListener.newHearingInitiated(getInitiateHearingJsonEnvelope(hearing));

        verify(hearingJPAMapper, never()).toJPA(any(uk.gov.justice.core.courts.Hearing.class));
        verify(hearingRepository, never()).save(any(Hearing.class));
        // ON CONFLICT DO NOTHING is called regardless — idempotency is handled at DB level
        verify(hearingApplicationRepository).insertIfAbsent(any(UUID.class), eq(hearing.getId()));
    }

    @Test
    public void shouldBeFullyIdempotentWhenHearingAndLinkRowsAlreadyExist() {

        final InitiateHearingCommand command = minimumInitiateHearingTemplate();
        final uk.gov.justice.core.courts.Hearing hearing = command.getHearing();

        final Hearing existing = new Hearing();
        existing.setId(hearing.getId());
        when(hearingRepository.findOptionalBy(hearing.getId())).thenReturn(Optional.of(existing));

        initiateHearingEventListener.newHearingInitiated(getInitiateHearingJsonEnvelope(hearing));

        verify(hearingRepository, never()).save(any(Hearing.class));
        // ON CONFLICT DO NOTHING means no exception and no duplicate row — DB enforces idempotency
        verify(hearingApplicationRepository).insertIfAbsent(any(UUID.class), eq(hearing.getId()));
    }

    @Test
    public void shouldExtendHearing() {

        final List<ProsecutionCase> prosecutionCases = new ArrayList<>();
        prosecutionCases.add(ProsecutionCase.prosecutionCase().withId(UUID.randomUUID()).build());
        final UUID hearingId = UUID.randomUUID();
        final UUID courtApplicationId = UUID.randomUUID();
        final HearingExtended hearingExtended = new HearingExtended(hearingId,null, null, null, CourtApplication.courtApplication().withId(courtApplicationId).build(), prosecutionCases, null);

        Hearing hearing = new Hearing();
        hearing.setId(hearingId);
        hearing.setCourtApplicationsJson("zyz");
        final String expectedUpdatedCourtApplicationJson = "abcdef";
        final Set<uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase> prosecutionCaseSet = new HashSet<>();
        uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase prosecutionCaseEntitiy = new uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase();
        prosecutionCaseSet.add(prosecutionCaseEntitiy);
        when(hearingRepository.findOptionalBy(hearingExtended.getHearingId())).thenReturn(Optional.of(hearing));
        when(hearingJPAMapper.addOrUpdateCourtApplication(hearing.getCourtApplicationsJson(), hearingExtended.getCourtApplication())).thenReturn(expectedUpdatedCourtApplicationJson);
        when(prosecutionCaseJPAMapper.toJPA(any(hearing.getClass()), any(ProsecutionCase.class))).thenReturn(prosecutionCaseEntitiy);
        when(prosecutionCaseRepository.save(any())).thenReturn(prosecutionCaseEntitiy);
        initiateHearingEventListener.hearingExtended(envelopeFrom((Metadata) null, objectToJsonObjectConverter.convert(hearingExtended)));
        final ArgumentCaptor<Hearing> hearingExArgumentCaptor = ArgumentCaptor.forClass(Hearing.class);

        verify(hearingRepository, times(1)).save(hearingExArgumentCaptor.capture());
        verify(prosecutionCaseRepository).save(any());

        final String updatedCourtApplicationsJson = hearingExArgumentCaptor.getValue().getCourtApplicationsJson();
        assertThat(updatedCourtApplicationsJson, is(expectedUpdatedCourtApplicationJson));

        verify(hearingApplicationRepository).insertIfAbsent(courtApplicationId, hearingId);
    }

    @Test
    public void shouldAddProsecutionCaseToTheExistingHearingWhenProsecutionCaseIsNotPresentInTheHearing() {

        final UUID hearingId = randomUUID();
        final UUID prosecutionCaseId1 = randomUUID();
        final UUID prosecutionCaseId2 = randomUUID();
        final UUID defendantId1 = randomUUID();
        final UUID defendantId2 = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();

        final ProsecutionCase prosecutionCaseInEvent = createProsecutionCase(prosecutionCaseId1, defendantId1, offenceId1);
        final List<ProsecutionCase> prosecutionCasesInEvent = new ArrayList<>();
        prosecutionCasesInEvent.add(prosecutionCaseInEvent);

        final HearingExtended hearingExtended = new HearingExtended(hearingId, null, null, null,null, prosecutionCasesInEvent, null);

        final Set<Offence> offencesEntities = new HashSet<>();
        final Offence offenceEntity = new Offence();
        offenceEntity.setId(new HearingSnapshotKey(offenceId2, hearingId));
        offencesEntities.add(offenceEntity);

        final Set<uk.gov.moj.cpp.hearing.persist.entity.ha.Defendant> defendantsEntities = new HashSet<>();
        final uk.gov.moj.cpp.hearing.persist.entity.ha.Defendant defendantEntity = new uk.gov.moj.cpp.hearing.persist.entity.ha.Defendant();
        defendantEntity.setId(new HearingSnapshotKey(defendantId2, hearingId));
        defendantEntity.setOffences(offencesEntities);
        defendantsEntities.add(defendantEntity);

        final Set<uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase> prosecutionCasesEntities = new HashSet<>();
        final uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase prosecutionCaseEntity = new uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase();
        prosecutionCaseEntity.setId(new HearingSnapshotKey(prosecutionCaseId2, hearingId));
        prosecutionCaseEntity.setDefendants(defendantsEntities);
        prosecutionCasesEntities.add(prosecutionCaseEntity);

        final ProsecutionCase prosecutionCaseInEntity = createProsecutionCase(prosecutionCaseId2, defendantId2, offenceId2);
        final List<ProsecutionCase> prosecutionCasesInEntity = new ArrayList<>();
        prosecutionCasesInEntity.add(prosecutionCaseInEntity);

        final Hearing hearing = new Hearing();
        hearing.setProsecutionCases(prosecutionCasesEntities);

        when(hearingRepository.findOptionalBy(hearingExtended.getHearingId())).thenReturn(Optional.of(hearing));
        when(prosecutionCaseJPAMapper.toJPA(any(hearing.getClass()), any(ProsecutionCase.class))).thenReturn(prosecutionCaseEntity);
        when(prosecutionCaseJPAMapper.fromJPA(anySet())).thenReturn(prosecutionCasesInEntity);
        when(prosecutionCaseRepository.save(any())).thenReturn(prosecutionCaseEntity);

        initiateHearingEventListener.hearingExtended(envelopeFrom((Metadata) null, objectToJsonObjectConverter.convert(hearingExtended)));

        final ArgumentCaptor<Hearing> hearingExArgumentCaptor = ArgumentCaptor.forClass(Hearing.class);
        final ArgumentCaptor<ProsecutionCase> prosecutionCaseArgumentCaptor = ArgumentCaptor.forClass(ProsecutionCase.class);

        verify(prosecutionCaseJPAMapper, times(1)).toJPA(hearingExArgumentCaptor.capture(), prosecutionCaseArgumentCaptor.capture());
        verify(prosecutionCaseRepository).save(any());

        final ProsecutionCase prosecutionCase = prosecutionCaseArgumentCaptor.getValue();

        assertThat(prosecutionCase.getDefendants().size(), is(1));
        assertThat(prosecutionCase.getId(), is(prosecutionCaseId1));
        assertThat(prosecutionCase.getDefendants().size(), is(1));

        assertThat(prosecutionCase.getDefendants().get(0).getId(), is(defendantId1));
        assertThat(prosecutionCase.getDefendants().get(0).getOffences().size(), is(1));
        assertThat(prosecutionCase.getDefendants().get(0).getOffences().get(0).getId(), is(offenceId1));

    }

    @Test
    public void shouldUpdateProsecutionCasesInExistingHearing() {

        final UUID hearingId = randomUUID();
        final UUID prosecutionCaseId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID offenceId = randomUUID();

        final ProsecutionCase prosecutionCaseInEvent = createProsecutionCase(prosecutionCaseId, defendantId, offenceId);
        final List<ProsecutionCase> prosecutionCasesInEvent = new ArrayList<>();
        prosecutionCasesInEvent.add(prosecutionCaseInEvent);

        final ExistingHearingUpdated existingHearingUpdated = new ExistingHearingUpdated(hearingId, prosecutionCasesInEvent, null);

        final Set<Offence> offencesEntities = new HashSet<>();
        final Offence offenceEntity = new Offence();
        offenceEntity.setId(new HearingSnapshotKey(offenceId, hearingId));
        offencesEntities.add(offenceEntity);

        final Set<uk.gov.moj.cpp.hearing.persist.entity.ha.Defendant> defendantsEntities = new HashSet<>();
        final uk.gov.moj.cpp.hearing.persist.entity.ha.Defendant defendantEntity = new uk.gov.moj.cpp.hearing.persist.entity.ha.Defendant();
        defendantEntity.setId(new HearingSnapshotKey(defendantId, hearingId));
        defendantEntity.setOffences(offencesEntities);
        defendantsEntities.add(defendantEntity);

        final Set<uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase> prosecutionCasesEntities = new HashSet<>();
        final uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase prosecutionCaseEntity = new uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase();
        prosecutionCaseEntity.setId(new HearingSnapshotKey(prosecutionCaseId, hearingId));
        prosecutionCaseEntity.setDefendants(defendantsEntities);
        prosecutionCasesEntities.add(prosecutionCaseEntity);

        final ProsecutionCase prosecutionCaseInEntity = createProsecutionCase(prosecutionCaseId, defendantId, offenceId);
        final List<ProsecutionCase> prosecutionCasesInEntity = new ArrayList<>();
        prosecutionCasesInEntity.add(prosecutionCaseInEntity);

        final Hearing hearing = new Hearing();
        hearing.setProsecutionCases(prosecutionCasesEntities);

        when(hearingRepository.findOptionalBy(existingHearingUpdated.getHearingId())).thenReturn(Optional.of(hearing));
        when(prosecutionCaseJPAMapper.toJPA(any(hearing.getClass()), any(ProsecutionCase.class))).thenReturn(prosecutionCaseEntity);
        when(prosecutionCaseJPAMapper.fromJPA(anySet())).thenReturn(prosecutionCasesInEntity);
        when(prosecutionCaseRepository.save(any())).thenReturn(prosecutionCaseEntity);

        initiateHearingEventListener.handleExistingHearingUpdatedEvent(envelopeFrom((Metadata) null, objectToJsonObjectConverter.convert(existingHearingUpdated)));

        final ArgumentCaptor<Hearing> hearingExArgumentCaptor = ArgumentCaptor.forClass(Hearing.class);
        final ArgumentCaptor<ProsecutionCase> prosecutionCaseArgumentCaptor = ArgumentCaptor.forClass(ProsecutionCase.class);

        verify(prosecutionCaseJPAMapper, times(1)).toJPA(hearingExArgumentCaptor.capture(), prosecutionCaseArgumentCaptor.capture());
        verify(prosecutionCaseRepository).save(any());

        final ProsecutionCase prosecutionCase = prosecutionCaseArgumentCaptor.getValue();

        assertThat(prosecutionCase.getDefendants().size(), is(1));
        assertThat(prosecutionCase.getId(), is(prosecutionCaseId));
        assertThat(prosecutionCase.getDefendants().size(), is(1));

        assertThat(prosecutionCase.getDefendants().get(0).getId(), is(defendantId));
        assertThat(prosecutionCase.getDefendants().get(0).getOffences().size(), is(1));
        assertThat(prosecutionCase.getDefendants().get(0).getOffences().get(0).getId(), is(offenceId));

    }

    @Test
    public void testHearingInheritedClearVerdictData() {

        final uk.gov.justice.core.courts.DelegatedPowers delegatedPowersPojo = uk.gov.justice.core.courts.DelegatedPowers.delegatedPowers()
                .withUserId(randomUUID())
                .withFirstName(STRING.next())
                .withLastName(STRING.next())
                .build();
        final uk.gov.justice.core.courts.Verdict verdictPojo = uk.gov.justice.core.courts.Verdict.verdict()
                .withOffenceId(randomUUID())
                .withOriginatingHearingId(randomUUID())
                .withVerdictDate(PAST_LOCAL_DATE.next())
                .build();

        final InheritedVerdictAdded event = new InheritedVerdictAdded()
                .setHearingId(randomUUID())
                .setVerdict(verdictPojo);

        final HearingSnapshotKey snapshotKey = new HearingSnapshotKey(event.getVerdict().getOffenceId(), event.getHearingId());

        final Offence offence = new Offence();
        offence.setId(snapshotKey);
        final LocalDate convictionDate = LocalDate.now();
        offence.setConvictionDate(convictionDate);
        when(offenceRepository.findBy(snapshotKey)).thenReturn(offence);

        final DelegatedPowers delegatedPowers = new DelegatedPowers();
        delegatedPowers.setDelegatedPowersUserId(delegatedPowersPojo.getUserId());
        delegatedPowers.setDelegatedPowersLastName(delegatedPowersPojo.getLastName());
        delegatedPowers.setDelegatedPowersFirstName(delegatedPowersPojo.getFirstName());

        final uk.gov.moj.cpp.hearing.persist.entity.ha.Verdict verdict = new uk.gov.moj.cpp.hearing.persist.entity.ha.Verdict();
        verdict.setOriginatingHearingId(verdictPojo.getOriginatingHearingId());
        verdict.setVerdictDate(verdictPojo.getVerdictDate());

        initiateHearingEventListener.hearingInitiatedVerdictData(envelopeFrom(metadataWithRandomUUID("hearing.events.inherited-verdict-added"),
                objectToJsonObjectConverter.convert(event)));

        verify(this.offenceRepository).save(offence);

        assertThat(offence, isBean(Offence.class)
                .with(Offence::getId, is(snapshotKey))
                .with(Offence::getVerdict, is(nullValue()))
        );
    }

    @Test
    public void testHearingInheritedVerdictData() {

        final uk.gov.justice.core.courts.DelegatedPowers delegatedPowersPojo = uk.gov.justice.core.courts.DelegatedPowers.delegatedPowers()
                .withUserId(randomUUID())
                .withFirstName(STRING.next())
                .withLastName(STRING.next())
                .build();
        final uk.gov.justice.core.courts.Verdict verdictPojo = Verdict.verdict()
                .withOffenceId(randomUUID())
                .withOriginatingHearingId(randomUUID())
                .withVerdictDate(PAST_LOCAL_DATE.next())
                .withVerdictType(VerdictType.verdictType().withId(randomUUID()).withCategory("category").withCategoryType("categoryType").build())
                .build();

        final InheritedVerdictAdded event = new InheritedVerdictAdded()
                .setHearingId(randomUUID())
                .setVerdict(verdictPojo);

        final HearingSnapshotKey snapshotKey = new HearingSnapshotKey(event.getVerdict().getOffenceId(), event.getHearingId());

        final Offence offence = new Offence();
        offence.setId(snapshotKey);
        final LocalDate convictionDate = LocalDate.now();
        offence.setConvictionDate(convictionDate);
        when(offenceRepository.findBy(snapshotKey)).thenReturn(offence);

        final DelegatedPowers delegatedPowers = new DelegatedPowers();
        delegatedPowers.setDelegatedPowersUserId(delegatedPowersPojo.getUserId());
        delegatedPowers.setDelegatedPowersLastName(delegatedPowersPojo.getLastName());
        delegatedPowers.setDelegatedPowersFirstName(delegatedPowersPojo.getFirstName());

        final uk.gov.moj.cpp.hearing.persist.entity.ha.Verdict verdict = new uk.gov.moj.cpp.hearing.persist.entity.ha.Verdict();
        verdict.setOriginatingHearingId(verdictPojo.getOriginatingHearingId());
        verdict.setVerdictDate(verdictPojo.getVerdictDate());

        when(verdictJPAMapper.toJPA(Mockito.any())).thenReturn(verdict);

        initiateHearingEventListener.hearingInitiatedVerdictData(envelopeFrom(metadataWithRandomUUID("hearing.events.inherited-verdict-added"),
                objectToJsonObjectConverter.convert(event)));

        verify(this.offenceRepository).save(offence);

        assertThat(offence, isBean(Offence.class)
                .with(Offence::getId, is(snapshotKey))
                .with(Offence::getVerdict, is(notNullValue()))
        );
    }

    @Test
    public void shouldAddDefendantToTheExistingProsecutionCaseWhenDefendantIsNotPresentInTheProsecutionCase() {

        final UUID hearingId = randomUUID();
        final UUID prosecutionCaseId = randomUUID();
        final UUID defendantId1 = randomUUID();
        final UUID defendantId2 = randomUUID();
        final UUID offenceId1 = randomUUID();
        final UUID offenceId2 = randomUUID();

        final ProsecutionCase prosecutionCaseInEvent = createProsecutionCase(prosecutionCaseId, defendantId1, offenceId1);
        final List<ProsecutionCase> prosecutionCasesInEvent = new ArrayList<>();
        prosecutionCasesInEvent.add(prosecutionCaseInEvent);

        final HearingExtended hearingExtended = new HearingExtended(hearingId, null, null, null,null, prosecutionCasesInEvent, null);

        final Set<Offence> offencesEntities = new HashSet<>();
        final Offence offenceEntity = new Offence();
        offenceEntity.setId(new HearingSnapshotKey(offenceId2, hearingId));
        offencesEntities.add(offenceEntity);

        final Set<uk.gov.moj.cpp.hearing.persist.entity.ha.Defendant> defendantsEntities = new HashSet<>();
        final uk.gov.moj.cpp.hearing.persist.entity.ha.Defendant defendantEntity = new uk.gov.moj.cpp.hearing.persist.entity.ha.Defendant();
        defendantEntity.setId(new HearingSnapshotKey(defendantId2, hearingId));
        defendantEntity.setOffences(offencesEntities);
        defendantsEntities.add(defendantEntity);

        final Set<uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase> prosecutionCasesEntities = new HashSet<>();
        final uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase prosecutionCaseEntity = new uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase();
        prosecutionCaseEntity.setId(new HearingSnapshotKey(prosecutionCaseId, hearingId));
        prosecutionCaseEntity.setDefendants(defendantsEntities);
        prosecutionCasesEntities.add(prosecutionCaseEntity);

        final ProsecutionCase prosecutionCaseInEntity = createProsecutionCase(prosecutionCaseId, defendantId2, offenceId2);
        final List<ProsecutionCase> prosecutionCasesInEntity = new ArrayList<>();
        prosecutionCasesInEntity.add(prosecutionCaseInEntity);

        final Hearing hearing = new Hearing();
        hearing.setProsecutionCases(prosecutionCasesEntities);

        when(hearingRepository.findOptionalBy(hearingExtended.getHearingId())).thenReturn(Optional.of(hearing));
        when(prosecutionCaseJPAMapper.toJPA(any(hearing.getClass()), any(ProsecutionCase.class))).thenReturn(prosecutionCaseEntity);
        when(prosecutionCaseJPAMapper.fromJPA(anySet())).thenReturn(prosecutionCasesInEntity);
        when(prosecutionCaseRepository.save(any())).thenReturn(prosecutionCaseEntity);

        initiateHearingEventListener.hearingExtended(envelopeFrom((Metadata) null, objectToJsonObjectConverter.convert(hearingExtended)));

        final ArgumentCaptor<Hearing> hearingExArgumentCaptor = ArgumentCaptor.forClass(Hearing.class);
        final ArgumentCaptor<ProsecutionCase> prosecutionCaseArgumentCaptor = ArgumentCaptor.forClass(ProsecutionCase.class);

        verify(prosecutionCaseJPAMapper, times(1)).toJPA(hearingExArgumentCaptor.capture(), prosecutionCaseArgumentCaptor.capture());
        verify(prosecutionCaseRepository).save(any());

        final ProsecutionCase prosecutionCase = prosecutionCaseArgumentCaptor.getValue();

        assertThat(prosecutionCase.getId(), is(prosecutionCaseId));
        assertThat(prosecutionCase.getDefendants().size(), is(2));

        assertThat(prosecutionCase.getDefendants().get(0).getId(), is(defendantId2));
        assertThat(prosecutionCase.getDefendants().get(0).getOffences().size(), is(1));
        assertThat(prosecutionCase.getDefendants().get(0).getOffences().get(0).getId(), is(offenceId2));

        assertThat(prosecutionCase.getDefendants().get(1).getId(), is(defendantId1));
        assertThat(prosecutionCase.getDefendants().get(1).getOffences().size(), is(1));
        assertThat(prosecutionCase.getDefendants().get(1).getOffences().get(0).getId(), is(offenceId1));

    }

    @Test
    public void shouldRemoveConcludedOffenceFromProsecutionSideOnHearingExtendedButKeepOthers() {
        final UUID hearingId = randomUUID();
        final UUID prosecutionCaseId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID offenceToRemove = randomUUID();
        final UUID offenceToKeep = randomUUID();

        final Hearing hearing = hearingWithSingleDefendantOffences(hearingId, prosecutionCaseId, defendantId, offenceToRemove, offenceToKeep);
        final uk.gov.moj.cpp.hearing.persist.entity.ha.Defendant defendantEntity =
                hearing.getProsecutionCases().iterator().next().getDefendants().iterator().next();

        when(hearingRepository.findOptionalBy(hearingId)).thenReturn(Optional.of(hearing));

        // the concluded application offence (offenceToRemove) is derived from the event's court application
        final HearingExtended hearingExtended = new HearingExtended(hearingId, null, null, null,
                applicationWithConcludedOffence(offenceToRemove), null, null);
        initiateHearingEventListener.hearingExtended(envelopeFrom((Metadata) null, objectToJsonObjectConverter.convert(hearingExtended)));

        assertThat(defendantEntity.getOffences().size(), is(1));
        assertThat(defendantEntity.getOffences().iterator().next().getId().getId(), is(offenceToKeep));
    }

    @Test
    public void shouldPruneEmptiedDefendantAndCaseOnHearingExtendedRemoval() {
        final UUID hearingId = randomUUID();
        final UUID prosecutionCaseId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID offenceToRemove = randomUUID();

        final Hearing hearing = hearingWithSingleDefendantOffences(hearingId, prosecutionCaseId, defendantId, offenceToRemove);

        when(hearingRepository.findOptionalBy(hearingId)).thenReturn(Optional.of(hearing));

        final HearingExtended hearingExtended = new HearingExtended(hearingId, null, null, null,
                applicationWithConcludedOffence(offenceToRemove), null, null);
        initiateHearingEventListener.hearingExtended(envelopeFrom((Metadata) null, objectToJsonObjectConverter.convert(hearingExtended)));

        assertThat(hearing.getProsecutionCases().isEmpty(), is(true));
    }

    private uk.gov.justice.core.courts.CourtApplication applicationWithConcludedOffence(final UUID offenceId) {
        return uk.gov.justice.core.courts.CourtApplication.courtApplication()
                .withId(randomUUID())
                .withCourtApplicationCases(java.util.List.of(uk.gov.justice.core.courts.CourtApplicationCase.courtApplicationCase()
                        .withOffences(java.util.List.of(uk.gov.justice.core.courts.Offence.offence().withId(offenceId).withProceedingsConcluded(true).build()))
                        .build()))
                .build();
    }

    private Hearing hearingWithSingleDefendantOffences(final UUID hearingId, final UUID prosecutionCaseId, final UUID defendantId, final UUID... offenceIds) {
        final Set<Offence> offences = new HashSet<>();
        for (final UUID offenceId : offenceIds) {
            final Offence offence = new Offence();
            offence.setId(new HearingSnapshotKey(offenceId, hearingId));
            offences.add(offence);
        }

        final uk.gov.moj.cpp.hearing.persist.entity.ha.Defendant defendantEntity = new uk.gov.moj.cpp.hearing.persist.entity.ha.Defendant();
        defendantEntity.setId(new HearingSnapshotKey(defendantId, hearingId));
        defendantEntity.setOffences(offences);

        final Set<uk.gov.moj.cpp.hearing.persist.entity.ha.Defendant> defendants = new HashSet<>();
        defendants.add(defendantEntity);

        final uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase prosecutionCaseEntity = new uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase();
        prosecutionCaseEntity.setId(new HearingSnapshotKey(prosecutionCaseId, hearingId));
        prosecutionCaseEntity.setDefendants(defendants);

        final Set<uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase> prosecutionCases = new HashSet<>();
        prosecutionCases.add(prosecutionCaseEntity);

        final Hearing hearing = new Hearing();
        hearing.setProsecutionCases(prosecutionCases);
        return hearing;
    }

    @Test
    public void shouldAddOffenceToTheExistingDefendantWhenOffenceIsNotPresentInTheDefendant() {

        final UUID hearingId = randomUUID();
        final UUID prosecutionCaseId = randomUUID();
        final UUID defendantId = randomUUID();
        final UUID offenceId = randomUUID();

        final ProsecutionCase prosecutionCaseInEvent = createProsecutionCase(prosecutionCaseId, defendantId, offenceId);
        final List<ProsecutionCase> prosecutionCasesInEvent = new ArrayList<>();
        prosecutionCasesInEvent.add(prosecutionCaseInEvent);

        final HearingExtended hearingExtended = new HearingExtended(hearingId, null, null, null,null, prosecutionCasesInEvent, null);

        final Set<Offence> offencesEntities = new HashSet<>();
        final Offence offenceEntity = new Offence();
        offenceEntity.setId(new HearingSnapshotKey(offenceId, hearingId));
        offencesEntities.add(offenceEntity);

        final Set<uk.gov.moj.cpp.hearing.persist.entity.ha.Defendant> defendantsEntities = new HashSet<>();
        final uk.gov.moj.cpp.hearing.persist.entity.ha.Defendant defendantEntity = new uk.gov.moj.cpp.hearing.persist.entity.ha.Defendant();
        defendantEntity.setId(new HearingSnapshotKey(defendantId, hearingId));
        defendantEntity.setOffences(offencesEntities);
        defendantsEntities.add(defendantEntity);

        final Set<uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase> prosecutionCasesEntities = new HashSet<>();
        final uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase prosecutionCaseEntity = new uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase();
        prosecutionCaseEntity.setId(new HearingSnapshotKey(prosecutionCaseId, hearingId));
        prosecutionCaseEntity.setDefendants(defendantsEntities);
        prosecutionCasesEntities.add(prosecutionCaseEntity);

        final ProsecutionCase prosecutionCaseInEntity = createProsecutionCase(prosecutionCaseId, defendantId, offenceId);
        final List<ProsecutionCase> prosecutionCasesInEntity = new ArrayList<>();
        prosecutionCasesInEntity.add(prosecutionCaseInEntity);

        final Hearing hearing = new Hearing();
        hearing.setProsecutionCases(prosecutionCasesEntities);

        when(hearingRepository.findOptionalBy(hearingExtended.getHearingId())).thenReturn(Optional.of(hearing));
        when(prosecutionCaseJPAMapper.toJPA(any(hearing.getClass()), any(ProsecutionCase.class))).thenReturn(prosecutionCaseEntity);
        when(prosecutionCaseJPAMapper.fromJPA(anySet())).thenReturn(prosecutionCasesInEntity);
        when(prosecutionCaseRepository.save(any())).thenReturn(prosecutionCaseEntity);

        initiateHearingEventListener.hearingExtended(envelopeFrom((Metadata) null, objectToJsonObjectConverter.convert(hearingExtended)));

        final ArgumentCaptor<Hearing> hearingExArgumentCaptor = ArgumentCaptor.forClass(Hearing.class);
        final ArgumentCaptor<ProsecutionCase> prosecutionCaseArgumentCaptor = ArgumentCaptor.forClass(ProsecutionCase.class);

        verify(prosecutionCaseJPAMapper, times(1)).toJPA(hearingExArgumentCaptor.capture(), prosecutionCaseArgumentCaptor.capture());
        verify(prosecutionCaseRepository).save(any());

        final ProsecutionCase prosecutionCase = prosecutionCaseArgumentCaptor.getValue();
        assertThat(prosecutionCase.getId(), is(prosecutionCaseId));
        assertThat(prosecutionCase.getRemovalReason(), is("removal reason"));
        assertThat(prosecutionCase.getDefendants().size(), is(1));
        assertThat(prosecutionCase.getDefendants().get(0).getId(), is(defendantId));
        assertThat(prosecutionCase.getDefendants().get(0).getWitnessStatement(), is("witness statement"));

        assertThat(prosecutionCase.getDefendants().get(0).getOffences().size(), is(1));
        assertThat(prosecutionCase.getDefendants().get(0).getOffences().get(0).getId(), is(offenceId));
        assertThat(prosecutionCase.getDefendants().get(0).getOffences().get(0).getOffenceLegislation(), is("offence legislation"));

    }

    private ProsecutionCase createProsecutionCase(final UUID prosecutionCaseId, final UUID defendantId, final UUID offenceId) {
        final List<Defendant> defendants = new ArrayList<>();
        defendants.add(createDefendant(defendantId, offenceId));
        return ProsecutionCase.prosecutionCase()
                .withId(prosecutionCaseId)
                .withRemovalReason("removal reason")
                .withDefendants(defendants)
                .build();
    }

    private Defendant createDefendant(final UUID defendantId, final UUID offenceId) {
        final List<uk.gov.justice.core.courts.Offence> offences = new ArrayList<>();
        offences.add(createOffence(offenceId));
        return Defendant.defendant()
                .withId(defendantId)
                .withWitnessStatement("witness statement")
                .withOffences(offences)
                .build();
    }

    private uk.gov.justice.core.courts.Offence createOffence(final UUID offenceId) {
        return uk.gov.justice.core.courts.Offence.offence()
                .withId(offenceId)
                .withOffenceLegislation("offence legislation")
                .build();
    }

    @Test
    public void shouldExtendHearing_whenProsecutionCaseIsNull() {

        final HearingExtended hearingExtended = new HearingExtended(UUID.randomUUID(), null, null, null,CourtApplication.courtApplication().withId(UUID.randomUUID()).build(), null, null);

        Hearing hearing = new Hearing();
        hearing.setCourtApplicationsJson("zyz");
        final String expectedUpdatedCourtApplicationJson = "abcdef";
        final Set<uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase> prosecutionCaseSet = new HashSet<>();
        uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase prosecutionCaseEntitiy = new uk.gov.moj.cpp.hearing.persist.entity.ha.ProsecutionCase();
        prosecutionCaseSet.add(prosecutionCaseEntitiy);
        when(hearingRepository.findOptionalBy(hearingExtended.getHearingId())).thenReturn(Optional.of(hearing));
        when(hearingJPAMapper.addOrUpdateCourtApplication(hearing.getCourtApplicationsJson(), hearingExtended.getCourtApplication())).thenReturn(expectedUpdatedCourtApplicationJson);
        initiateHearingEventListener.hearingExtended(envelopeFrom((Metadata) null, objectToJsonObjectConverter.convert(hearingExtended)));
        final ArgumentCaptor<Hearing> hearingExArgumentCaptor = ArgumentCaptor.forClass(Hearing.class);

        verify(hearingRepository, times(1)).save(hearingExArgumentCaptor.capture());
        verify(prosecutionCaseRepository,never()).save(any());

        final String updatedCourtApplicationsJson = hearingExArgumentCaptor.getValue().getCourtApplicationsJson();
        assertThat(updatedCourtApplicationsJson, is(expectedUpdatedCourtApplicationJson));
    }

    @Test
    public void shouldEDoNothing_whenThereIsNoHearing() {

        final HearingExtended hearingExtended = new HearingExtended(UUID.randomUUID(), null, null, null,CourtApplication.courtApplication().withId(UUID.randomUUID()).build(), null, null);

        when(hearingRepository.findOptionalBy(hearingExtended.getHearingId())).thenReturn(Optional.empty());
        initiateHearingEventListener.hearingExtended(envelopeFrom((Metadata) null, objectToJsonObjectConverter.convert(hearingExtended)));
        final ArgumentCaptor<Hearing> hearingExArgumentCaptor = ArgumentCaptor.forClass(Hearing.class);

        verify(hearingRepository, never()).save(hearingExArgumentCaptor.capture());
        verify(prosecutionCaseRepository,never()).save(any());

    }

    @Test
    public void shouldUpdateApplicationDetails() {

        final ApplicationDetailChanged applicationDetailChanged = new ApplicationDetailChanged(UUID.randomUUID(), CourtApplication.courtApplication().withId(UUID.randomUUID()).build());

        Hearing hearing = new Hearing();
        hearing.setId(UUID.randomUUID());
        hearing.setCourtApplicationsJson("zyz");
        final String expectedUpdatedCourtApplicationJson = "abcdef";
        when(hearingRepository.findOptionalBy(applicationDetailChanged.getHearingId())).thenReturn(Optional.of(hearing));
        when(hearingJPAMapper.addOrUpdateCourtApplication(hearing.getCourtApplicationsJson(), applicationDetailChanged.getCourtApplication())).thenReturn(expectedUpdatedCourtApplicationJson);

        initiateHearingEventListener.hearingApplicationDetailChanged(envelopeFrom((Metadata) null, objectToJsonObjectConverter.convert(applicationDetailChanged)));
        final ArgumentCaptor<Hearing> hearingExArgumentCaptor = ArgumentCaptor.forClass(Hearing.class);

        verify(hearingRepository, times(1)).save(hearingExArgumentCaptor.capture());
        final String updatedCourtApplicationsJson = hearingExArgumentCaptor.getValue().getCourtApplicationsJson();
        assertThat(updatedCourtApplicationsJson, is(expectedUpdatedCourtApplicationJson));
        verify(hearingApplicationRepository).insertIfAbsent(eq(applicationDetailChanged.getCourtApplication().getId()), any(UUID.class));
    }

    @Test
    public void shouldUpdateApplicationLaaReferenceDetails() {
        final UUID applicationId = randomUUID();
        final UUID offenceId = randomUUID();
        final UUID subjectId = randomUUID();
        final LaaReference laaReference = LaaReference.laaReference().withStatusDescription("desc").withApplicationReference("ref")
                .withStatusCode("G2").withStatusDate(LocalDate.now()).build();
        final ApplicationLaareferenceUpdated applicationDetailChanged = new ApplicationLaareferenceUpdated(UUID.randomUUID(), applicationId, subjectId, offenceId, laaReference);

        Hearing hearing = new Hearing();
        hearing.setId(UUID.randomUUID());
        hearing.setCourtApplicationsJson("zyz");
        final String expectedUpdatedCourtApplicationJson = "abcdef";
        CourtApplication persistedApplication = CourtApplication.courtApplication()
                .withId(applicationId)
                .withSubject(CourtApplicationParty.courtApplicationParty().withId(subjectId).build())
                .withCourtApplicationCases(buildCourtApplicationCases(offenceId, laaReference))
                .build();
        when(hearingRepository.findBy(applicationDetailChanged.getHearingId())).thenReturn(hearing);
        when(hearingJPAMapper.getCourtApplication(any(), eq(applicationDetailChanged.getApplicationId()))).thenReturn(Optional.of(persistedApplication));
        when(hearingJPAMapper.addOrUpdateCourtApplication(hearing.getCourtApplicationsJson(), persistedApplication)).thenReturn(expectedUpdatedCourtApplicationJson);

        initiateHearingEventListener.hearingApplicationLaaReferenceUpdated(envelopeFrom((Metadata) null, objectToJsonObjectConverter.convert(applicationDetailChanged)));
        final ArgumentCaptor<Hearing> hearingExArgumentCaptor = ArgumentCaptor.forClass(Hearing.class);

        verify(hearingRepository, times(1)).save(hearingExArgumentCaptor.capture());
        final String updatedCourtApplicationsJson = hearingExArgumentCaptor.getValue().getCourtApplicationsJson();
        assertThat(updatedCourtApplicationsJson, is(expectedUpdatedCourtApplicationJson));
        verify(hearingApplicationRepository).insertIfAbsent(eq(applicationId), any(UUID.class));
    }

    @Test
    public void shouldUpdateApplicationLaaReferenceDetailsWhenOffenceIdIsNull() {
        final UUID applicationId = randomUUID();
        final UUID offenceId = null;
        final UUID subjectId = randomUUID();
        final LaaReference laaReference = LaaReference.laaReference().withStatusDescription("desc").withApplicationReference("ref")
                .withStatusCode("G2").withStatusDate(LocalDate.now()).build();
        final ApplicationLaareferenceUpdated applicationDetailChanged = new ApplicationLaareferenceUpdated(UUID.randomUUID(), applicationId, subjectId, offenceId, laaReference);

        Hearing hearing = new Hearing();
        hearing.setCourtApplicationsJson("zyz");
        final String expectedUpdatedCourtApplicationJson = "abcdef";
        final CourtApplication persistedApplication = CourtApplication.courtApplication()
                .withSubject(CourtApplicationParty.courtApplicationParty().withId(subjectId).build())
                .build();

        final CourtApplication updatedApplication = CourtApplication.courtApplication()
                .withValuesFrom(persistedApplication)
                .withLaaApplnReference(laaReference)
                .build();

        when(hearingRepository.findBy(applicationDetailChanged.getHearingId())).thenReturn(hearing);
        when(hearingJPAMapper.getCourtApplication(any(), eq(applicationDetailChanged.getApplicationId()))).thenReturn(Optional.of(persistedApplication));
        when(hearingJPAMapper.addOrUpdateCourtApplication(hearing.getCourtApplicationsJson(), updatedApplication)).thenReturn(expectedUpdatedCourtApplicationJson);

        initiateHearingEventListener.hearingApplicationLaaReferenceUpdated(envelopeFrom((Metadata) null, objectToJsonObjectConverter.convert(applicationDetailChanged)));
        final ArgumentCaptor<Hearing> hearingExArgumentCaptor = ArgumentCaptor.forClass(Hearing.class);

        verify(hearingRepository, times(1)).save(hearingExArgumentCaptor.capture());
        final String updatedCourtApplicationsJson = hearingExArgumentCaptor.getValue().getCourtApplicationsJson();
        assertThat(updatedCourtApplicationsJson, is(expectedUpdatedCourtApplicationJson));
    }

    private List<CourtApplicationCase> buildCourtApplicationCases(UUID offenceId, LaaReference laaReference){
        uk.gov.justice.core.courts.Offence offence1 = uk.gov.justice.core.courts.Offence.offence().withId(offenceId).withLaaApplnReference(laaReference).build();
        uk.gov.justice.core.courts.Offence offence2 = uk.gov.justice.core.courts.Offence.offence().withId(UUID.randomUUID()).withLaaApplnReference(LaaReference.laaReference().withStatusCode("404").build()).build();
        uk.gov.justice.core.courts.Offence offence3 = uk.gov.justice.core.courts.Offence.offence().withId(UUID.randomUUID()).withLaaApplnReference(LaaReference.laaReference().withStatusCode("404").build()).build();
        uk.gov.justice.core.courts.Offence offence4 = uk.gov.justice.core.courts.Offence.offence().withId(UUID.randomUUID()).withLaaApplnReference(LaaReference.laaReference().withStatusCode("404").build()).build();

        CourtApplicationCase courtApplicationCase1 =CourtApplicationCase.courtApplicationCase().withOffences(List.of(offence1, offence2)).build();
        CourtApplicationCase courtApplicationCase2 =CourtApplicationCase.courtApplicationCase().withOffences(List.of(offence3)).build();
        CourtApplicationCase courtApplicationCase3 =CourtApplicationCase.courtApplicationCase().withOffences(List.of(offence4)).build();
        return List.of(courtApplicationCase1, courtApplicationCase2, courtApplicationCase3);
    }

    @Test
    public void shouldNotUpdateApplicationDetailsIfThereIsNoHearing() {

        final ApplicationDetailChanged applicationDetailChanged = new ApplicationDetailChanged(UUID.randomUUID(), CourtApplication.courtApplication().withId(UUID.randomUUID()).build());

        Hearing hearing = new Hearing();
        hearing.setCourtApplicationsJson("zyz");
        final String expectedUpdatedCourtApplicationJson = "abcdef";
        when(hearingRepository.findOptionalBy(applicationDetailChanged.getHearingId())).thenReturn(Optional.empty());

        initiateHearingEventListener.hearingApplicationDetailChanged(envelopeFrom((Metadata) null, objectToJsonObjectConverter.convert(applicationDetailChanged)));
        final ArgumentCaptor<Hearing> hearingExArgumentCaptor = ArgumentCaptor.forClass(Hearing.class);

        verify(hearingRepository, never()).save(hearingExArgumentCaptor.capture());

    }

    @Test
    public void convictionDateUpdated_shouldUpdateTheConvictionDate() {

        final UUID caseId = randomUUID();
        final UUID offenceId = randomUUID();
        final UUID hearingId = randomUUID();
        final HearingSnapshotKey snapshotKey = new HearingSnapshotKey(offenceId, hearingId);
        final ConvictionDateAdded convictionDateAdded = new ConvictionDateAdded(caseId, hearingId, offenceId, PAST_LOCAL_DATE.next(), null);

        final Offence offence = new Offence();
        offence.setId(snapshotKey);

        when(this.offenceRepository.findBy(snapshotKey)).thenReturn(offence);

        initiateHearingEventListener.convictionDateUpdated(envelopeFrom(metadataWithRandomUUID("hearing.conviction-date-added"),
                objectToJsonObjectConverter.convert(convictionDateAdded)));

        verify(this.offenceRepository).saveAndFlush(offence);

        assertThat(offence.getId().getId(), is(convictionDateAdded.getOffenceId()));
        assertThat(offence.getConvictionDate(), is(convictionDateAdded.getConvictionDate()));
    }

    @Test
    public void convictionDateNotUpdated_shouldUpdateTheConvictionDateIfThereIsNoHearing() {

        final UUID caseId = randomUUID();
        final UUID offenceId = randomUUID();
        final UUID hearingId = randomUUID();
        final HearingSnapshotKey snapshotKey = new HearingSnapshotKey(offenceId, hearingId);
        final ConvictionDateAdded convictionDateAdded = new ConvictionDateAdded(caseId, hearingId, offenceId, PAST_LOCAL_DATE.next(), null);

        final Offence offence = new Offence();
        offence.setId(snapshotKey);

        when(this.offenceRepository.findBy(snapshotKey)).thenReturn(null);

        initiateHearingEventListener.convictionDateUpdated(envelopeFrom(metadataWithRandomUUID("hearing.conviction-date-added"),
                objectToJsonObjectConverter.convert(convictionDateAdded)));

        verify(this.offenceRepository, never()).saveAndFlush(offence);

    }

    @Test
    public void convictionDateUpdated_shouldUpdateTheConvictionDateToOffenceUnderCourtApplication() {

        final UUID applicationId = randomUUID();
        final UUID hearingId = randomUUID();
        final ConvictionDateAdded convictionDateAdded = ConvictionDateAdded.convictionDateAdded()
                .setCourtApplicationId(applicationId)
                .setHearingId(hearingId)
                .setOffenceId(randomUUID())
                .setConvictionDate(PAST_LOCAL_DATE.next());

        final Hearing hearing = new Hearing();
        hearing.setCourtApplicationsJson("abc");


        when(this.hearingRepository.findOptionalBy(convictionDateAdded.getHearingId())).thenReturn(Optional.of(hearing));
        when(hearingJPAMapper.updateConvictedDateOnOffencesInCourtApplication(hearing.getCourtApplicationsJson(), convictionDateAdded.getCourtApplicationId(), convictionDateAdded.getOffenceId(), convictionDateAdded.getConvictionDate())).thenReturn("def");

        initiateHearingEventListener.convictionDateUpdated(envelopeFrom(metadataWithRandomUUID("hearing.conviction-date-added"),
                objectToJsonObjectConverter.convert(convictionDateAdded)));

        verify(this.hearingRepository).save(hearing);
        assertThat(hearing.getCourtApplicationsJson(), is("def"));

    }

    @Test
    public void convictionDateUpdated_shouldUpdateTheConvictionDateToCourtApplication() {

        final UUID applicationId = randomUUID();
        final UUID hearingId = randomUUID();
        final ConvictionDateAdded convictionDateAdded = ConvictionDateAdded.convictionDateAdded()
                .setCourtApplicationId(applicationId)
                .setHearingId(hearingId)
                .setConvictionDate(PAST_LOCAL_DATE.next());

        final Hearing hearingEntity = new Hearing();
        hearingEntity.setCourtApplicationsJson("abc");

        final uk.gov.justice.core.courts.Hearing hearing = uk.gov.justice.core.courts.Hearing.hearing()
                .withCourtApplications(Collections.singletonList(CourtApplication.courtApplication().withId(applicationId).build()))
                .build();

        when(this.hearingRepository.findOptionalBy(convictionDateAdded.getHearingId())).thenReturn(Optional.of(hearingEntity));
        when(hearingJPAMapper.fromJPA(any())).thenReturn(hearing);
        when(hearingJPAMapper.addOrUpdateCourtApplication(any(),any() )).thenReturn("def");

        initiateHearingEventListener.convictionDateUpdated(envelopeFrom(metadataWithRandomUUID("hearing.conviction-date-added"),
                objectToJsonObjectConverter.convert(convictionDateAdded)));

        verify(this.hearingRepository).save(hearingEntity);
        assertThat(hearingEntity.getCourtApplicationsJson(), is("def"));

        final ArgumentCaptor<CourtApplication> courtApplicationArgumentCaptor = ArgumentCaptor.forClass(CourtApplication.class);
        verify(hearingJPAMapper).addOrUpdateCourtApplication(any(), courtApplicationArgumentCaptor.capture());
        final CourtApplication updatedCourtApplication = courtApplicationArgumentCaptor.getValue();
        assertThat(updatedCourtApplication.getConvictionDate(), is(convictionDateAdded.getConvictionDate()));
    }

    @Test
    public void convictionDateRemoves_shouldRemoveTheConvictionDateFromCourtApplication() {

        final UUID applicationId = randomUUID();
        final UUID hearingId = randomUUID();
        final ConvictionDateRemoved convictionDateRemoved = ConvictionDateRemoved.convictionDateRemoved()
                .setCourtApplicationId(applicationId)
                .setHearingId(hearingId);

        final Hearing hearingEntity = new Hearing();
        hearingEntity.setCourtApplicationsJson("abc");

        final uk.gov.justice.core.courts.Hearing hearing = uk.gov.justice.core.courts.Hearing.hearing()
                .withCourtApplications(Collections.singletonList(CourtApplication.courtApplication().withId(applicationId).withConvictionDate(LocalDate.now()).build()))
                .build();

        when(this.hearingRepository.findOptionalBy(convictionDateRemoved.getHearingId())).thenReturn(Optional.of(hearingEntity));
        when(hearingJPAMapper.fromJPA(any())).thenReturn(hearing);
        when(hearingJPAMapper.addOrUpdateCourtApplication(any(),any() )).thenReturn("def");

        initiateHearingEventListener.convictionDateUpdated(envelopeFrom(metadataWithRandomUUID("hearing.conviction-date-added"),
                objectToJsonObjectConverter.convert(convictionDateRemoved)));

        verify(this.hearingRepository).save(hearingEntity);
        assertThat(hearingEntity.getCourtApplicationsJson(), is("def"));

        final ArgumentCaptor<CourtApplication> courtApplicationArgumentCaptor = ArgumentCaptor.forClass(CourtApplication.class);
        verify(hearingJPAMapper).addOrUpdateCourtApplication(any(), courtApplicationArgumentCaptor.capture());
        final CourtApplication updatedCourtApplication = courtApplicationArgumentCaptor.getValue();
        assertThat(updatedCourtApplication.getConvictionDate(), is(nullValue()));
    }

    @Test
    public void convictionDateRemoves_shouldSetNullConvictionDateToOffenceInCourtApplication() {

        final UUID applicationId = randomUUID();
        final UUID hearingId = randomUUID();
        final ConvictionDateRemoved convictionDateRemoved = ConvictionDateRemoved.convictionDateRemoved()
                .setCourtApplicationId(applicationId)
                .setOffenceId(randomUUID())
                .setHearingId(hearingId);

        final Hearing hearing = new Hearing();
        hearing.setCourtApplicationsJson("abc");


        when(this.hearingRepository.findOptionalBy(convictionDateRemoved.getHearingId())).thenReturn(Optional.of(hearing));
        when(hearingJPAMapper.updateConvictedDateOnOffencesInCourtApplication(any(), any(), any(), any())).thenReturn("def");

        initiateHearingEventListener.convictionDateRemoved(envelopeFrom(metadataWithRandomUUID("hearing.conviction-date-removed"),
                objectToJsonObjectConverter.convert(convictionDateRemoved)));

        verify(this.hearingRepository).save(hearing);
        assertThat(hearing.getCourtApplicationsJson(), is("def"));

    }

    @Test
    public void convictionDateNotRemoves_shouldSetNullConvictionDateToOffenceInCourtApplicationIfThereIsNoHearing() {

        final UUID applicationId = randomUUID();
        final UUID hearingId = randomUUID();
        final ConvictionDateRemoved convictionDateRemoved = ConvictionDateRemoved.convictionDateRemoved()
                .setCourtApplicationId(applicationId)
                .setOffenceId(randomUUID())
                .setHearingId(hearingId);

        final Hearing hearing = new Hearing();
        hearing.setCourtApplicationsJson("abc");


        when(this.hearingRepository.findOptionalBy(convictionDateRemoved.getHearingId())).thenReturn(Optional.empty());

        initiateHearingEventListener.convictionDateRemoved(envelopeFrom(metadataWithRandomUUID("hearing.conviction-date-removed"),
                objectToJsonObjectConverter.convert(convictionDateRemoved)));

        verify(this.hearingRepository, never()).save(hearing);


    }

    @Test
    public void convictionDateRemoved_shouldSetConvictionDateToNull() {

        final UUID caseId = randomUUID();
        final UUID offenceId = randomUUID();
        final UUID hearingId = randomUUID();
        final HearingSnapshotKey snapshotKey = new HearingSnapshotKey(offenceId, hearingId);

        final ConvictionDateRemoved convictionDateRemoved = new ConvictionDateRemoved(caseId, hearingId, offenceId, null);

        final Offence offence = new Offence();
        offence.setId(snapshotKey);

        when(offenceRepository.findBy(snapshotKey)).thenReturn(offence);

        initiateHearingEventListener.convictionDateRemoved(envelopeFrom(metadataWithRandomUUID("hearing.conviction-date-removed"),
                objectToJsonObjectConverter.convert(convictionDateRemoved)));

        verify(this.offenceRepository).saveAndFlush(offence);

        assertThat(offence.getId().getId(), is(offenceId));
        assertThat(offence.getId().getHearingId(), is(hearingId));
        assertThat(offence.getConvictionDate(), is(nullValue()));
    }

    @Test
    public void shouldPassSchemaValidationForValidPayloadOfConvictionDateAdded() {
        //given
        JsonEnvelope envelope = envelopeFrom(metadataWithRandomUUID("hearing.conviction-date-added"),
                createObjectBuilder()
                        .add("caseId", "30dd24a6-e383-48f6-afa0-e4b174ecb89c")
                        .add("hearingId", "c76ead4b-5ac8-48e0-b744-f4ade56c8198")
                        .add("offenceId", "0683dfed-f9a4-4661-aaa9-d43fda9ef93d")
                        .add("courtApplicationId", "a806495a-75c1-455a-9788-f069be3124d9")
                        .add("convictionDate", "2022-11-17")
                        .build());

        //then
        assertThat(envelope, jsonEnvelope().thatMatchesSchema());
    }

    @Test
    public void shouldPassSchemaValidationForValidPayloadOfConvictionDateRemoved() {
        //given
        JsonEnvelope envelope = envelopeFrom(metadataWithRandomUUID("hearing.conviction-date-removed"),
                createObjectBuilder()
                        .add("caseId", "30dd24a6-e383-48f6-afa0-e4b174ecb89c")
                        .add("hearingId", "c76ead4b-5ac8-48e0-b744-f4ade56c8198")
                        .add("offenceId", "0683dfed-f9a4-4661-aaa9-d43fda9ef93d")
                        .add("courtApplicationId", "a806495a-75c1-455a-9788-f069be3124d9")
                        .add("convictionDate", "2022-11-17")
                        .build());

        //then
        assertThat(envelope, jsonEnvelope().thatMatchesSchema());
    }

    @Test
    public void shouldFailSchemaValidationForInValidPayloadOfConvictionDateAdded() throws IOException {
        final ObjectMapper mapper = new ObjectMapper();


        JsonSchemaFactory factory = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V4);
        JsonSchema jsonSchema = factory.getSchema(
                InitiateHearingEventListenerTest.class.getResourceAsStream("/yaml/json/schema/hearing.conviction-date-added.json"));

        // Conviction date missing
        JsonNode jsonNode = mapper.readTree(
                InitiateHearingEventListenerTest.class.getResourceAsStream("/hearing.conviction-date-added-invalid.json"));

        Set<ValidationMessage> errors = jsonSchema.validate(jsonNode);
        assertThat(errors.size(), is(1));
        assertThat(errors.iterator().next().getMessage(), CoreMatchers.is("$.convictionDate: is missing but it is required"));

    }

    @Test
    public void shouldFailSchemaValidationForInValidPayloadOfConvictionDateRemoved() throws IOException {
        final ObjectMapper mapper = new ObjectMapper();


        JsonSchemaFactory factory = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V4);
        JsonSchema jsonSchema = factory.getSchema(
                InitiateHearingEventListenerTest.class.getResourceAsStream("/yaml/json/schema/hearing.conviction-date-removed.json"));

        // offence id missing
        JsonNode jsonNode = mapper.readTree(
                InitiateHearingEventListenerTest.class.getResourceAsStream("/hearing.conviction-date-removed-invalid.json"));

        Set<ValidationMessage> errors = jsonSchema.validate(jsonNode);
        assertThat(errors.size(), is(2));
        assertThat(errors.iterator().next().getMessage(), CoreMatchers.is("$.offenceId: is missing but it is required"));


    }

    @Test
    public void testHearingInitiatedPleaData() {

        final uk.gov.justice.core.courts.DelegatedPowers delegatedPowersPojo = uk.gov.justice.core.courts.DelegatedPowers.delegatedPowers()
                .withUserId(randomUUID())
                .withFirstName(STRING.next())
                .withLastName(STRING.next())
                .build();
        final uk.gov.justice.core.courts.Plea pleaPojo = uk.gov.justice.core.courts.Plea.plea()
                .withOffenceId(randomUUID())
                .withOriginatingHearingId(randomUUID())
                .withPleaDate(PAST_LOCAL_DATE.next())
                .withPleaValue(GUILTY)
                .withDelegatedPowers(delegatedPowersPojo)
                .build();

        final InheritedPlea event = new InheritedPlea()
                .setHearingId(randomUUID())
                .setPlea(pleaPojo);

        final HearingSnapshotKey snapshotKey = new HearingSnapshotKey(event.getPlea().getOffenceId(), event.getHearingId());

        final Offence offence = new Offence();
        offence.setId(snapshotKey);
        final LocalDate convictionDate = LocalDate.now();
        offence.setConvictionDate(convictionDate);
        when(offenceRepository.findBy(snapshotKey)).thenReturn(offence);

        final DelegatedPowers delegatedPowers = new DelegatedPowers();
        delegatedPowers.setDelegatedPowersUserId(delegatedPowersPojo.getUserId());
        delegatedPowers.setDelegatedPowersLastName(delegatedPowersPojo.getLastName());
        delegatedPowers.setDelegatedPowersFirstName(delegatedPowersPojo.getFirstName());

        final Plea plea = new Plea();
        plea.setPleaValue(pleaPojo.getPleaValue());
        plea.setPleaDate(pleaPojo.getPleaDate());
        plea.setOriginatingHearingId(pleaPojo.getOriginatingHearingId());
        plea.setDelegatedPowers(delegatedPowers);

        when(pleaJPAMapper.toJPA(Mockito.any())).thenReturn(plea);

        initiateHearingEventListener.hearingInitiatedPleaData(envelopeFrom(metadataWithRandomUUID("hearing.initiate-hearing-offence-plead"),
                objectToJsonObjectConverter.convert(event)));

        verify(this.offenceRepository).save(offence);

        assertThat(offence, isBean(Offence.class)
                .with(Offence::getId, is(snapshotKey))
                .with(Offence::getConvictionDate, is(convictionDate))
                .with(Offence::getPlea, isBean(Plea.class)
                        .with(Plea::getOriginatingHearingId, is(event.getPlea().getOriginatingHearingId()))
                        .with(Plea::getPleaDate, is(event.getPlea().getPleaDate()))
                        .with(Plea::getPleaValue, is(event.getPlea().getPleaValue()))
                        .with(Plea::getDelegatedPowers, isBean(DelegatedPowers.class)
                                .with(DelegatedPowers::getDelegatedPowersUserId, is(event.getPlea().getDelegatedPowers().getUserId()))
                                .with(DelegatedPowers::getDelegatedPowersFirstName, is(event.getPlea().getDelegatedPowers().getFirstName()))
                                .with(DelegatedPowers::getDelegatedPowersLastName, is(event.getPlea().getDelegatedPowers().getLastName()))
                        )
                )
        );
    }

    @Test
    public void convictionDateIsUnchangedForChangeToGuiltyMagistrateCourtOnInheritedPlea() {

        final uk.gov.justice.core.courts.DelegatedPowers delegatedPowersPojo = uk.gov.justice.core.courts.DelegatedPowers.delegatedPowers()
                .withUserId(randomUUID())
                .withFirstName(STRING.next())
                .withLastName(STRING.next())
                .build();
        final uk.gov.justice.core.courts.Plea pleaPojo = uk.gov.justice.core.courts.Plea.plea()
                .withOffenceId(randomUUID())
                .withOriginatingHearingId(randomUUID())
                .withPleaDate(PAST_LOCAL_DATE.next())
                .withPleaValue(CHANGE_TO_GUILTY_MAGISTRATES_COURT)
                .withDelegatedPowers(delegatedPowersPojo)
                .build();

        final InheritedPlea event = new InheritedPlea()
                .setHearingId(randomUUID())
                .setPlea(pleaPojo);

        final HearingSnapshotKey snapshotKey = new HearingSnapshotKey(event.getPlea().getOffenceId(), event.getHearingId());

        final Offence offence = new Offence();
        offence.setId(snapshotKey);
        final LocalDate convictionDate = LocalDate.now();
        offence.setConvictionDate(convictionDate);
        when(offenceRepository.findBy(snapshotKey)).thenReturn(offence);

        final DelegatedPowers delegatedPowers = new DelegatedPowers();
        delegatedPowers.setDelegatedPowersUserId(delegatedPowersPojo.getUserId());
        delegatedPowers.setDelegatedPowersLastName(delegatedPowersPojo.getLastName());
        delegatedPowers.setDelegatedPowersFirstName(delegatedPowersPojo.getFirstName());

        final Plea plea = new Plea();
        plea.setPleaValue(pleaPojo.getPleaValue());
        plea.setPleaDate(pleaPojo.getPleaDate());
        plea.setOriginatingHearingId(pleaPojo.getOriginatingHearingId());
        plea.setDelegatedPowers(delegatedPowers);

        when(pleaJPAMapper.toJPA(Mockito.any())).thenReturn(plea);

        initiateHearingEventListener.hearingInitiatedPleaData(envelopeFrom(metadataWithRandomUUID("hearing.initiate-hearing-offence-plead"),
                objectToJsonObjectConverter.convert(event)));

        verify(this.offenceRepository).save(offence);

        assertThat(offence, isBean(Offence.class)
                .with(Offence::getId, is(snapshotKey))
                .with(Offence::getConvictionDate, is(convictionDate))
                .with(Offence::getPlea, isBean(Plea.class)
                        .with(Plea::getOriginatingHearingId, is(event.getPlea().getOriginatingHearingId()))
                        .with(Plea::getPleaDate, is(event.getPlea().getPleaDate()))
                        .with(Plea::getPleaValue, is(event.getPlea().getPleaValue()))
                        .with(Plea::getDelegatedPowers, isBean(DelegatedPowers.class)
                                .with(DelegatedPowers::getDelegatedPowersUserId, is(event.getPlea().getDelegatedPowers().getUserId()))
                                .with(DelegatedPowers::getDelegatedPowersFirstName, is(event.getPlea().getDelegatedPowers().getFirstName()))
                                .with(DelegatedPowers::getDelegatedPowersLastName, is(event.getPlea().getDelegatedPowers().getLastName()))
                        )
                )
        );
    }

    @Test
    public void shouldSeedOffenceBailStatusFromDefendantPreHearingStatusOnCaseCreation() {
        // Scenario 15: case created (MCC/SPI-IN/CPPI) with defendant pre-hearing Conditional bail
        // → all offences should inherit Conditional bail
        final BailStatus conditionalBail = BailStatus.bailStatus().withCode("B").withDescription("Conditional Bail").withId(randomUUID()).build();
        final uk.gov.justice.core.courts.Offence offence1 = uk.gov.justice.core.courts.Offence.offence().withId(randomUUID()).build();
        final uk.gov.justice.core.courts.Offence offence2 = uk.gov.justice.core.courts.Offence.offence().withId(randomUUID()).build();
        final PersonDefendant personDefendant = PersonDefendant.personDefendant().withBailStatus(conditionalBail).build();
        final Defendant defendant = Defendant.defendant()
                .withOffences(List.of(offence1, offence2))
                .withPersonDefendant(personDefendant)
                .build();
        final uk.gov.justice.core.courts.Hearing hearing = uk.gov.justice.core.courts.Hearing.hearing()
                .withId(randomUUID())
                .withProsecutionCases(singletonList(ProsecutionCase.prosecutionCase()
                        .withDefendants(singletonList(defendant))
                        .build()))
                .build();

        final ArgumentCaptor<uk.gov.justice.core.courts.Hearing> hearingArgumentCaptor =
                ArgumentCaptor.forClass(uk.gov.justice.core.courts.Hearing.class);
        when(hearingJPAMapper.toJPA(hearingArgumentCaptor.capture())).thenReturn(new Hearing());

        initiateHearingEventListener.newHearingInitiated(getInitiateHearingJsonEnvelope(hearing));

        // offence1 and offence2 should have had bailStatus seeded
        final uk.gov.justice.core.courts.Hearing seededHearing = hearingArgumentCaptor.getValue();
        assertThat(findOffenceById(seededHearing, offence1.getId()).getBailStatus(), notNullValue());
        assertThat(findOffenceById(seededHearing, offence1.getId()).getBailStatus().getCode(), is("B"));
        assertThat(findOffenceById(seededHearing, offence2.getId()).getBailStatus(), notNullValue());
        assertThat(findOffenceById(seededHearing, offence2.getId()).getBailStatus().getCode(), is("B"));
    }

    @Test
    public void shouldNotSeedOffenceBailStatusWhenNoPreHearingBailStatus() {
        // Scenario 16 (AC3A): case created with no pre-hearing bail status → offences remain null
        final uk.gov.justice.core.courts.Offence offence = uk.gov.justice.core.courts.Offence.offence().withId(randomUUID()).build();
        final PersonDefendant personDefendant = PersonDefendant.personDefendant().build();
        final Defendant defendant = Defendant.defendant()
                .withOffences(singletonList(offence))
                .withPersonDefendant(personDefendant)
                .build();
        final uk.gov.justice.core.courts.Hearing hearing = uk.gov.justice.core.courts.Hearing.hearing()
                .withId(randomUUID())
                .withProsecutionCases(singletonList(ProsecutionCase.prosecutionCase()
                        .withDefendants(singletonList(defendant))
                        .build()))
                .build();

        final ArgumentCaptor<uk.gov.justice.core.courts.Hearing> hearingArgumentCaptor =
                ArgumentCaptor.forClass(uk.gov.justice.core.courts.Hearing.class);
        when(hearingJPAMapper.toJPA(hearingArgumentCaptor.capture())).thenReturn(new Hearing());

        initiateHearingEventListener.newHearingInitiated(getInitiateHearingJsonEnvelope(hearing));

        final uk.gov.justice.core.courts.Hearing seededHearing = hearingArgumentCaptor.getValue();
        assertThat(findOffenceById(seededHearing, offence.getId()).getBailStatus(), nullValue());
    }

    @Test
    public void shouldSeedOffenceBailStatusIndependentlyPerDefendantOnCaseCreation() {
        // Scenario 17: CPPI multi-defendant — Def1 Conditional bail, Def2 Custody → each defendant's offences seeded independently
        final BailStatus def1Status = BailStatus.bailStatus().withCode("B").withDescription("Conditional Bail").withId(randomUUID()).build();
        final BailStatus def2Status = BailStatus.bailStatus().withCode("C").withDescription("Custody").withId(randomUUID()).build();

        final uk.gov.justice.core.courts.Offence def1Offence = uk.gov.justice.core.courts.Offence.offence().withId(randomUUID()).build();
        final uk.gov.justice.core.courts.Offence def2Offence = uk.gov.justice.core.courts.Offence.offence().withId(randomUUID()).build();

        final Defendant defendant1 = Defendant.defendant()
                .withOffences(singletonList(def1Offence))
                .withPersonDefendant(PersonDefendant.personDefendant().withBailStatus(def1Status).build())
                .build();
        final Defendant defendant2 = Defendant.defendant()
                .withOffences(singletonList(def2Offence))
                .withPersonDefendant(PersonDefendant.personDefendant().withBailStatus(def2Status).build())
                .build();

        final uk.gov.justice.core.courts.Hearing hearing = uk.gov.justice.core.courts.Hearing.hearing()
                .withId(randomUUID())
                .withProsecutionCases(singletonList(ProsecutionCase.prosecutionCase()
                        .withDefendants(List.of(defendant1, defendant2))
                        .build()))
                .build();

        final ArgumentCaptor<uk.gov.justice.core.courts.Hearing> hearingArgumentCaptor =
                ArgumentCaptor.forClass(uk.gov.justice.core.courts.Hearing.class);
        when(hearingJPAMapper.toJPA(hearingArgumentCaptor.capture())).thenReturn(new Hearing());

        initiateHearingEventListener.newHearingInitiated(getInitiateHearingJsonEnvelope(hearing));

        final uk.gov.justice.core.courts.Hearing seededHearing = hearingArgumentCaptor.getValue();
        assertThat(findOffenceById(seededHearing, def1Offence.getId()).getBailStatus().getCode(), is("B"));
        assertThat(findOffenceById(seededHearing, def2Offence.getId()).getBailStatus().getCode(), is("C"));
    }

    @Test
    public void shouldNotOverwriteExistingOffenceBailStatusOnCaseCreation() {
        // Offence already has a bail status — must not be overwritten by defendant's pre-hearing status
        final BailStatus existing = BailStatus.bailStatus().withCode("C").withDescription("Custody").withId(randomUUID()).build();
        final BailStatus preHearing = BailStatus.bailStatus().withCode("B").withDescription("Conditional Bail").withId(randomUUID()).build();

        final uk.gov.justice.core.courts.Offence offence = uk.gov.justice.core.courts.Offence.offence().withId(randomUUID()).withBailStatus(existing).build();
        final Defendant defendant = Defendant.defendant()
                .withOffences(singletonList(offence))
                .withPersonDefendant(PersonDefendant.personDefendant().withBailStatus(preHearing).build())
                .build();

        final uk.gov.justice.core.courts.Hearing hearing = uk.gov.justice.core.courts.Hearing.hearing()
                .withId(randomUUID())
                .withProsecutionCases(singletonList(ProsecutionCase.prosecutionCase()
                        .withDefendants(singletonList(defendant))
                        .build()))
                .build();

        final ArgumentCaptor<uk.gov.justice.core.courts.Hearing> hearingArgumentCaptor =
                ArgumentCaptor.forClass(uk.gov.justice.core.courts.Hearing.class);
        when(hearingJPAMapper.toJPA(hearingArgumentCaptor.capture())).thenReturn(new Hearing());

        initiateHearingEventListener.newHearingInitiated(getInitiateHearingJsonEnvelope(hearing));

        // existing bail status must not be overwritten
        final uk.gov.justice.core.courts.Hearing seededHearing = hearingArgumentCaptor.getValue();
        assertThat(findOffenceById(seededHearing, offence.getId()).getBailStatus().getCode(), is("C"));
    }

    private JsonEnvelope getInitiateHearingJsonEnvelope(final uk.gov.justice.core.courts.Hearing hearing) {

        final InitiateHearingCommand document = new InitiateHearingCommand(hearing);

        final ObjectMapper objectMapper = new ObjectMapperProducer().objectMapper();

        String strJsonDocument;
        try {
            strJsonDocument = objectMapper.writer().writeValueAsString(document);
        } catch (final JsonProcessingException jpe) {
            throw new RuntimeException("failed ot serialise " + document, jpe);
        }
        final JsonObject jsonObject = createReader(new StringReader(strJsonDocument)).readObject();

        return envelopeFrom((Metadata) null, jsonObject);
    }

    private uk.gov.justice.core.courts.Offence findOffenceById(final uk.gov.justice.core.courts.Hearing hearing,
                                                                 final java.util.UUID offenceId) {
        return hearing.getProsecutionCases().stream()
                .flatMap(prosecutionCase -> prosecutionCase.getDefendants().stream())
                .flatMap(defendant -> defendant.getOffences().stream())
                .filter(offence -> offence.getId().equals(offenceId))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No offence found with id " + offenceId));
    }

    @Test
    public void inheritedPleaListenerDoesNotSetConvictionDateWhenOffenceHasNoConvictionDate() {

        final uk.gov.justice.core.courts.DelegatedPowers delegatedPowersPojo = uk.gov.justice.core.courts.DelegatedPowers.delegatedPowers()
                .withUserId(randomUUID())
                .withFirstName(STRING.next())
                .withLastName(STRING.next())
                .build();
        final uk.gov.justice.core.courts.Plea pleaPojo = uk.gov.justice.core.courts.Plea.plea()
                .withOffenceId(randomUUID())
                .withOriginatingHearingId(randomUUID())
                .withPleaDate(PAST_LOCAL_DATE.next())
                .withPleaValue(GUILTY)
                .withDelegatedPowers(delegatedPowersPojo)
                .build();

        final InheritedPlea event = new InheritedPlea()
                .setHearingId(randomUUID())
                .setPlea(pleaPojo);

        final HearingSnapshotKey snapshotKey = new HearingSnapshotKey(event.getPlea().getOffenceId(), event.getHearingId());

        final Offence offence = new Offence();
        offence.setId(snapshotKey);
        offence.setConvictionDate(null);
        when(offenceRepository.findBy(snapshotKey)).thenReturn(offence);

        final Plea plea = new Plea();
        plea.setPleaValue(pleaPojo.getPleaValue());
        plea.setPleaDate(pleaPojo.getPleaDate());
        plea.setOriginatingHearingId(pleaPojo.getOriginatingHearingId());
        when(pleaJPAMapper.toJPA(Mockito.any())).thenReturn(plea);

        initiateHearingEventListener.hearingInitiatedPleaData(envelopeFrom(metadataWithRandomUUID("hearing.events.inherited-plea"),
                objectToJsonObjectConverter.convert(event)));

        verify(this.offenceRepository).save(offence);
        assertThat(offence.getConvictionDate(), is(nullValue()));
        assertThat(offence.getPlea().getPleaValue(), is(GUILTY));
    }

    @Test
    public void inheritedPleaListenerDoesNotClearConvictionDateForNotGuiltyPlea() {

        final uk.gov.justice.core.courts.DelegatedPowers delegatedPowersPojo = uk.gov.justice.core.courts.DelegatedPowers.delegatedPowers()
                .withUserId(randomUUID())
                .withFirstName(STRING.next())
                .withLastName(STRING.next())
                .build();
        final uk.gov.justice.core.courts.Plea pleaPojo = uk.gov.justice.core.courts.Plea.plea()
                .withOffenceId(randomUUID())
                .withOriginatingHearingId(randomUUID())
                .withPleaDate(PAST_LOCAL_DATE.next())
                .withPleaValue("NOT_GUILTY")
                .withDelegatedPowers(delegatedPowersPojo)
                .build();

        final InheritedPlea event = new InheritedPlea()
                .setHearingId(randomUUID())
                .setPlea(pleaPojo);

        final HearingSnapshotKey snapshotKey = new HearingSnapshotKey(event.getPlea().getOffenceId(), event.getHearingId());

        final Offence offence = new Offence();
        offence.setId(snapshotKey);
        final LocalDate existingConvictionDate = PAST_LOCAL_DATE.next();
        offence.setConvictionDate(existingConvictionDate);
        when(offenceRepository.findBy(snapshotKey)).thenReturn(offence);

        final Plea plea = new Plea();
        plea.setPleaValue(pleaPojo.getPleaValue());
        plea.setPleaDate(pleaPojo.getPleaDate());
        plea.setOriginatingHearingId(pleaPojo.getOriginatingHearingId());
        when(pleaJPAMapper.toJPA(Mockito.any())).thenReturn(plea);

        initiateHearingEventListener.hearingInitiatedPleaData(envelopeFrom(metadataWithRandomUUID("hearing.events.inherited-plea"),
                objectToJsonObjectConverter.convert(event)));

        verify(this.offenceRepository).save(offence);
        assertThat(offence.getConvictionDate(), is(existingConvictionDate));
        assertThat(offence.getPlea().getPleaValue(), is("NOT_GUILTY"));
    }

}
