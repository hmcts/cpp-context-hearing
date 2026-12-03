package uk.gov.moj.cpp.hearing.command.handler.service.validation;

import static java.util.stream.Collectors.toList;

import uk.gov.justice.core.courts.BailStatus;
import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.CourtApplicationCase;
import uk.gov.justice.core.courts.CourtApplicationParty;
import uk.gov.justice.core.courts.CourtCivilApplication;
import uk.gov.justice.core.courts.CourtOrder;
import uk.gov.justice.core.courts.CourtOrderOffence;
import uk.gov.justice.core.courts.Defendant;
import uk.gov.justice.core.courts.DefendantCase;
import uk.gov.justice.core.courts.Hearing;
import uk.gov.justice.core.courts.LegalEntityDefendant;
import uk.gov.justice.core.courts.Marker;
import uk.gov.justice.core.courts.MasterDefendant;
import uk.gov.justice.core.courts.Offence;
import uk.gov.justice.core.courts.Organisation;
import uk.gov.justice.core.courts.Person;
import uk.gov.justice.core.courts.PersonDefendant;
import uk.gov.justice.core.courts.ProsecutionCase;
import uk.gov.justice.core.courts.ProsecutionCaseIdentifier;
import uk.gov.justice.core.courts.Verdict;
import uk.gov.moj.cpp.hearing.command.result.ShareDaysResultsCommand;
import uk.gov.moj.cpp.hearing.command.result.SharedResultsCommandPrompt;
import uk.gov.moj.cpp.hearing.command.result.SharedResultsCommandResultLineV2;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.DefendantDto;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.DraftValidationRequest;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.OffenceDto;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.Prompt;
import uk.gov.moj.cpp.hearing.domain.common.resultsvalidator.ResultLineDto;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import javax.enterprise.context.ApplicationScoped;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@ApplicationScoped
public class ValidationRequestMapper {

    private static final Logger LOGGER = LoggerFactory.getLogger(ValidationRequestMapper.class);
    private static final String EMPTY_NAME = "";

    public DraftValidationRequest toValidationRequest(final ShareDaysResultsCommand command, final Hearing hearing) {

        final Map<String, DefendantDto> defendants = new LinkedHashMap<>();
        final Map<String, OffenceDto> offences = new LinkedHashMap<>();
        mapProsecutionCases(hearing, defendants, offences);
        mapCourtApplications(hearing, indexCaseMarkers(hearing), defendants, offences);

        final List<SharedResultsCommandResultLineV2> commandLines =
                command.getResultLines() != null ? command.getResultLines() : List.of();

        final List<ResultLineDto> resultLines = commandLines.stream()
                .filter(line -> !line.getIsDeleted())
                .filter(line -> line.getDefendantId() != null && line.getOffenceId() != null)
                .map(this::toResultLineDto)
                .collect(toList());

        return new DraftValidationRequest()
                .hearingId(uuidToString(command.getHearingId()))
                .hearingDay(command.getHearingDay())
                .courtType(toCourtType(hearing))
                .caseId(extractCaseId(commandLines))
                .resultLines(resultLines)
                .offences(new ArrayList<>(offences.values()))
                .defendants(new ArrayList<>(defendants.values()));
    }

    private void mapProsecutionCases(final Hearing hearing,
                                     final Map<String, DefendantDto> defendants,
                                     final Map<String, OffenceDto> offences) {
        if (hearing.getProsecutionCases() == null) {
            return;
        }
        hearing.getProsecutionCases()
                .forEach(prosecutionCase -> mapProsecutionCase(prosecutionCase, defendants, offences));
    }

    /**
     * Court application cases carry no markers of their own, so application offences take the
     * markers of the hearing's prosecution case they relate to: matched by case id, falling back to
     * case URN (empty when that case is not part of the hearing).
     */
    private CaseMarkerIndex indexCaseMarkers(final Hearing hearing) {
        final Map<UUID, List<String>> byCaseId = new HashMap<>();
        final Map<String, List<String>> byCaseUrn = new HashMap<>();
        if (hearing.getProsecutionCases() != null) {
            hearing.getProsecutionCases().stream()
                    .filter(Objects::nonNull)
                    .forEach(prosecutionCase -> {
                        final List<String> caseMarkers = toCaseMarkerCodes(prosecutionCase.getCaseMarkers());
                        if (prosecutionCase.getId() != null) {
                            byCaseId.putIfAbsent(prosecutionCase.getId(), caseMarkers);
                        }
                        final String caseUrn = extractCaseUrn(prosecutionCase);
                        if (caseUrn != null) {
                            byCaseUrn.putIfAbsent(caseUrn, caseMarkers);
                        }
                    });
        }
        return new CaseMarkerIndex(byCaseId, byCaseUrn);
    }

    private record CaseMarkerIndex(Map<UUID, List<String>> byCaseId, Map<String, List<String>> byCaseUrn) {

        List<String> lookup(final DefendantCase defendantCase) {
            if (defendantCase == null) {
                return List.of();
            }
            if (defendantCase.getCaseId() != null && byCaseId.containsKey(defendantCase.getCaseId())) {
                return byCaseId.get(defendantCase.getCaseId());
            }
            final String caseReference = defendantCase.getCaseReference();
            return caseReference != null ? byCaseUrn.getOrDefault(caseReference, List.of()) : List.of();
        }
    }

    private void mapCourtApplications(final Hearing hearing,
                                      final CaseMarkerIndex caseMarkerIndex,
                                      final Map<String, DefendantDto> defendants,
                                      final Map<String, OffenceDto> offences) {
        if (hearing.getCourtApplications() == null) {
            return;
        }
        hearing.getCourtApplications().stream()
                .filter(Objects::nonNull)
                .forEach(courtApplication -> mapCourtApplication(courtApplication, caseMarkerIndex, defendants, offences));
    }

    private void mapCourtApplication(final CourtApplication courtApplication,
                                     final CaseMarkerIndex caseMarkerIndex,
                                     final Map<String, DefendantDto> defendants,
                                     final Map<String, OffenceDto> offences) {
        final MasterDefendant masterDefendant = extractMasterDefendant(courtApplication.getSubject());
        if (masterDefendant == null) {
            return;
        }
        final DefendantCase defendantCase = extractFirstDefendantCase(masterDefendant);
        final String defendantId = defendantCase != null ? uuidToString(defendantCase.getDefendantId()) : null;
        final String caseUrn = defendantCase != null ? defendantCase.getCaseReference() : null;
        final boolean isCivil = isCivilApplication(courtApplication);
        final List<String> caseMarkers = caseMarkerIndex.lookup(defendantCase);

        defendants.putIfAbsent(defendantId, toDefendantDto(masterDefendant, defendantId));
        extractApplicationOffences(courtApplication)
                .forEach(offence -> addOffence(offence, caseUrn, caseMarkers, defendantId, isCivil, offences));
    }

    private List<Offence> extractApplicationOffences(final CourtApplication courtApplication) {
        final List<Offence> offences = new ArrayList<>();
        if (courtApplication.getCourtApplicationCases() != null) {
            courtApplication.getCourtApplicationCases().stream()
                    .filter(Objects::nonNull)
                    .map(CourtApplicationCase::getOffences)
                    .filter(Objects::nonNull)
                    .forEach(offences::addAll);
        }
        final CourtOrder courtOrder = courtApplication.getCourtOrder();
        if (courtOrder != null && courtOrder.getCourtOrderOffences() != null) {
            courtOrder.getCourtOrderOffences().stream()
                    .filter(Objects::nonNull)
                    .map(CourtOrderOffence::getOffence)
                    .forEach(offences::add);
        }
        return offences.stream().filter(Objects::nonNull).collect(toList());
    }

    private DefendantCase extractFirstDefendantCase(final MasterDefendant masterDefendant) {
        final List<DefendantCase> defendantCases = masterDefendant.getDefendantCase();
        return defendantCases != null && !defendantCases.isEmpty() ? defendantCases.get(0) : null;
    }

    private DefendantDto toDefendantDto(final MasterDefendant masterDefendant, final String defendantId) {
        return toDefendantDto(defendantId, uuidToString(masterDefendant.getMasterDefendantId()),
                masterDefendant.getPersonDefendant(), masterDefendant.getLegalEntityDefendant());
    }

    private void mapProsecutionCase(final ProsecutionCase prosecutionCase,
                                    final Map<String, DefendantDto> defendants,
                                    final Map<String, OffenceDto> offences) {
        if (prosecutionCase.getDefendants() == null) {
            return;
        }
        final String caseUrn = extractCaseUrn(prosecutionCase);
        final boolean isCivil = Boolean.TRUE.equals(prosecutionCase.getIsCivil());
        final List<String> caseMarkers = toCaseMarkerCodes(prosecutionCase.getCaseMarkers());
        prosecutionCase.getDefendants()
                .forEach(defendant -> {
                    final String defendantId = uuidToString(defendant.getId());
                    defendants.putIfAbsent(defendantId, toDefendantDto(defendant));
                    if (defendant.getOffences() != null) {
                        defendant.getOffences()
                                .forEach(offence -> addOffence(offence, caseUrn, caseMarkers, defendantId, isCivil, offences));
                    }
                });
    }

    private DefendantDto toDefendantDto(final Defendant defendant) {
        return toDefendantDto(uuidToString(defendant.getId()), uuidToString(defendant.getMasterDefendantId()),
                defendant.getPersonDefendant(), defendant.getLegalEntityDefendant());
    }

    /**
     * Mirrors cpp-ui-hearing: person defendants use their names, organisation defendants send the
     * organisation name as firstName, and any missing name is sent as "" because the validator
     * requires both fields.
     */
    private DefendantDto toDefendantDto(final String defendantId,
                                        final String masterDefendantId,
                                        final PersonDefendant personDefendant,
                                        final LegalEntityDefendant legalEntityDefendant) {
        final Person personDetails = personDefendant != null ? personDefendant.getPersonDetails() : null;
        final String firstName;
        final String lastName;
        if (personDetails != null) {
            firstName = personDetails.getFirstName();
            lastName = personDetails.getLastName();
        } else {
            firstName = extractOrganisationName(legalEntityDefendant);
            lastName = null;
        }
        return new DefendantDto()
                .defendantId(defendantId)
                .firstName(firstName != null ? firstName : EMPTY_NAME)
                .lastName(lastName != null ? lastName : EMPTY_NAME)
                .dateOfBirth(personDetails != null ? personDetails.getDateOfBirth() : null)
                .masterDefendantId(masterDefendantId);
    }

    private static String extractOrganisationName(final LegalEntityDefendant legalEntityDefendant) {
        final Organisation organisation = legalEntityDefendant != null ? legalEntityDefendant.getOrganisation() : null;
        return organisation != null ? organisation.getName() : null;
    }

    private void addOffence(final Offence offence, final String caseUrn, final List<String> caseMarkers,
                            final String defendantId, final boolean isCivil, final Map<String, OffenceDto> offences) {
        offences.putIfAbsent(uuidToString(offence.getId()), toOffenceDto(offence, caseUrn, caseMarkers, defendantId, isCivil));
    }

    private OffenceDto toOffenceDto(final Offence offence, final String caseUrn, final List<String> caseMarkers,
                                    final String defendantId, final boolean isCivil) {
        return new OffenceDto()
                .offenceId(uuidToString(offence.getId()))
                .offenceCode(offence.getOffenceCode())
                .offenceTitle(offence.getOffenceTitle())
                .orderIndex(offence.getOrderIndex())
                .caseUrn(caseUrn)
                .defendantId(defendantId)
                .bailStatus(toBailStatus(offence.getBailStatus()))
                .isConvicted(isConvicted(offence))
                .caseMarkers(new ArrayList<>(caseMarkers))
                .hasExistingCtlRecord(hasExistingCustodyTimeLimit(offence))
                .isCivil(isCivil);
    }

    private boolean isCivilApplication(final CourtApplication courtApplication) {
        final CourtCivilApplication courtCivilApplication = courtApplication.getCourtCivilApplication();
        return courtCivilApplication != null && Boolean.TRUE.equals(courtCivilApplication.getIsCivil());
    }

    private List<String> toCaseMarkerCodes(final List<Marker> markers) {
        if (markers == null) {
            return List.of();
        }
        return markers.stream()
                .filter(Objects::nonNull)
                .map(Marker::getMarkerTypeCode)
                .filter(code -> code != null && !code.isBlank())
                .distinct()
                .toList();
    }

    private boolean isConvicted(final Offence offence) {
        return offence.getConvictionDate() != null && !isVerdictDeleted(offence.getVerdict());
    }

    private boolean isVerdictDeleted(final Verdict verdict) {
        return verdict != null && Boolean.TRUE.equals(verdict.getIsDeleted());
    }

    private boolean hasExistingCustodyTimeLimit(final Offence offence) {
        return offence.getCustodyTimeLimit() != null
                && offence.getCustodyTimeLimit().getTimeLimit() != null;
    }

    private ResultLineDto toResultLineDto(final SharedResultsCommandResultLineV2 line) {
        return new ResultLineDto()
                .resultLineId(uuidToString(line.getResultLineId()))
                .shortCode(line.getShortCode())
                .label(line.getResultLabel())
                .defendantId(uuidToString(line.getDefendantId()))
                .offenceId(uuidToString(line.getOffenceId()))
                .consecutiveToOffence(extractConsecutiveToOffence(line.getPrompts()))
                .category(toCategory(line.getCategory()))
                .isConcurrent(extractIsConcurrent(line.getPrompts()))
                .prompts(mapPrompts(line.getPrompts()));
    }

    private List<Prompt> mapPrompts(final List<SharedResultsCommandPrompt> prompts) {
        if (prompts == null) {
            return null;
        }
        return prompts.stream()
                .map(p -> new Prompt().promptRef(p.getPromptRef()).promptValue(p.getValue()))
                .toList();
    }


    private String extractCaseId(final List<SharedResultsCommandResultLineV2> lines) {
        return lines.stream()
                .map(SharedResultsCommandResultLineV2::getCaseId)
                .filter(Objects::nonNull)
                .findFirst()
                .map(Object::toString)
                .orElse(null);
    }

    private static DraftValidationRequest.CourtTypeEnum toCourtType(final Hearing hearing) {
        return hearing.getJurisdictionType() != null
                ? toCourtType(hearing.getJurisdictionType().name())
                : null;
    }

    private static DraftValidationRequest.CourtTypeEnum toCourtType(final String courtType) {
        try {
            return DraftValidationRequest.CourtTypeEnum.fromValue(courtType);
        } catch (final IllegalArgumentException ex) {
            LOGGER.warn("Unrecognised court type '{}' for results validation, sending null", courtType);
            return null;
        }
    }

    private static OffenceDto.BailStatusEnum toBailStatus(final BailStatus bailStatus) {
        if (bailStatus == null || bailStatus.getCode() == null) {
            return null;
        }
        try {
            return OffenceDto.BailStatusEnum.fromValue(bailStatus.getCode());
        } catch (final IllegalArgumentException ex) {
            LOGGER.warn("Unrecognised bail status '{}' for results validation, sending null", bailStatus.getCode());
            return null;
        }
    }

    private static ResultLineDto.CategoryEnum toCategory(final String category) {
        if (category == null) {
            return null;
        }
        try {
            return ResultLineDto.CategoryEnum.fromValue(category);
        } catch (final IllegalArgumentException ex) {
            LOGGER.warn("Unrecognised result line category '{}' for results validation, sending null", category);
            return null;
        }
    }

    private MasterDefendant extractMasterDefendant(final CourtApplicationParty subject) {
        return subject != null ? subject.getMasterDefendant() : null;
    }

    private String extractCaseUrn(final ProsecutionCase prosecutionCase) {
        return extractCaseUrn(prosecutionCase.getProsecutionCaseIdentifier());
    }

    private String extractCaseUrn(final ProsecutionCaseIdentifier identifier) {
        return identifier != null ? identifier.getCaseURN() : null;
    }

    private String uuidToString(final UUID uuid) {
        return uuid != null ? uuid.toString() : null;
    }

    private Boolean extractIsConcurrent(final List<SharedResultsCommandPrompt> prompts) {
        if (prompts == null) {
            return null;
        }
        return prompts.stream()
                .filter(p -> "concurrent".equals(p.getPromptRef()))
                .findFirst()
                .map(p -> "true".equalsIgnoreCase(p.getValue()))
                .orElse(null);
    }

    private String extractConsecutiveToOffence(final List<SharedResultsCommandPrompt> prompts) {
        if (prompts == null) {
            return null;
        }
        return prompts.stream()
                .filter(p -> "consecutiveToOffenceNumber".equals(p.getPromptRef()))
                .findFirst()
                .map(SharedResultsCommandPrompt::getValue)
                .filter(v -> v != null && !v.isBlank())
                .orElse(null);
    }
}
