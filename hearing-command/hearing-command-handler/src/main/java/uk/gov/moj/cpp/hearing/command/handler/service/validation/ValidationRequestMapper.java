package uk.gov.moj.cpp.hearing.command.handler.service.validation;

import static java.util.stream.Collectors.toList;
import static java.util.stream.Collectors.toSet;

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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import javax.enterprise.context.ApplicationScoped;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@ApplicationScoped
public class ValidationRequestMapper {

    private static final Logger LOGGER = LoggerFactory.getLogger(ValidationRequestMapper.class);
    private static final String EMPTY_NAME = "";

    /**
     * Yes/No "Is electronic monitoring required" results. cpp-ui-hearing records "Yes" only by adding
     * the Yes child result line (e.g. NORDR under ELMONDET) and "No" by adding none. The validator
     * sees no parent/child links, so the answer is sent as a prompt keyed by the parent's short code
     * (DR-EMON-017 continuing-EM check), matching what cpp-ui-hearing sends on "Save and continue".
     * Assumes none of these definitions adds a child result for "No".
     */
    private static final Set<String> ELECTRONIC_MONITORING_REQUIRED_SHORT_CODES =
            Set.of("ELMONDET", "EMREQ", "EMREQV", "EMSO");
    private static final String YES = "Yes";
    private static final String NO = "No";

    public DraftValidationRequest toValidationRequest(final ShareDaysResultsCommand command, final Hearing hearing) {

        final Map<String, DefendantDto> defendants = new LinkedHashMap<>();
        final Map<String, OffenceDto> offences = new LinkedHashMap<>();
        mapProsecutionCases(hearing, defendants, offences);
        mapCourtApplications(hearing, defendants, offences);

        final List<SharedResultsCommandResultLineV2> commandLines =
                command.getResultLines() != null ? command.getResultLines() : List.of();

        final Set<UUID> activeResultLineIds = commandLines.stream()
                .filter(line -> !line.getIsDeleted())
                .map(SharedResultsCommandResultLineV2::getResultLineId)
                .filter(Objects::nonNull)
                .collect(toSet());

        final List<ResultLineDto> resultLines = commandLines.stream()
                .filter(line -> !line.getIsDeleted())
                .filter(line -> line.getDefendantId() != null && line.getOffenceId() != null)
                .map(line -> toResultLineDto(line, activeResultLineIds))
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

    private void mapCourtApplications(final Hearing hearing,
                                      final Map<String, DefendantDto> defendants,
                                      final Map<String, OffenceDto> offences) {
        if (hearing.getCourtApplications() == null) {
            return;
        }
        hearing.getCourtApplications().stream()
                .filter(Objects::nonNull)
                .forEach(courtApplication -> mapCourtApplication(courtApplication, defendants, offences));
    }

    private void mapCourtApplication(final CourtApplication courtApplication,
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

        defendants.putIfAbsent(defendantId, toDefendantDto(masterDefendant, defendantId));
        extractApplicationOffences(courtApplication)
                .forEach(offence -> addOffence(offence, caseUrn, defendantId, isCivil, offences));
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
        prosecutionCase.getDefendants()
                .forEach(defendant -> {
                    final String defendantId = uuidToString(defendant.getId());
                    defendants.putIfAbsent(defendantId, toDefendantDto(defendant));
                    if (defendant.getOffences() != null) {
                        defendant.getOffences()
                                .forEach(offence -> addOffence(offence, caseUrn, defendantId, isCivil, offences));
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

    private void addOffence(final Offence offence, final String caseUrn, final String defendantId,
                            final boolean isCivil, final Map<String, OffenceDto> offences) {
        offences.putIfAbsent(uuidToString(offence.getId()), toOffenceDto(offence, caseUrn, defendantId, isCivil));
    }

    private OffenceDto toOffenceDto(final Offence offence, final String caseUrn, final String defendantId,
                                    final boolean isCivil) {
        return new OffenceDto()
                .offenceId(uuidToString(offence.getId()))
                .offenceCode(offence.getOffenceCode())
                .offenceTitle(offence.getOffenceTitle())
                .orderIndex(offence.getOrderIndex())
                .caseUrn(caseUrn)
                .defendantId(defendantId)
                .bailStatus(toBailStatus(offence.getBailStatus()))
                .isConvicted(isConvicted(offence))
                .hasExistingCtlRecord(hasExistingCustodyTimeLimit(offence))
                .isCivil(isCivil);
    }

    private boolean isCivilApplication(final CourtApplication courtApplication) {
        final CourtCivilApplication courtCivilApplication = courtApplication.getCourtCivilApplication();
        return courtCivilApplication != null && Boolean.TRUE.equals(courtCivilApplication.getIsCivil());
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

    private ResultLineDto toResultLineDto(final SharedResultsCommandResultLineV2 line,
                                          final Set<UUID> activeResultLineIds) {
        final ResultLineDto dto = new ResultLineDto()
                .resultLineId(uuidToString(line.getResultLineId()))
                .shortCode(line.getShortCode())
                .label(line.getResultLabel())
                .defendantId(uuidToString(line.getDefendantId()))
                .offenceId(uuidToString(line.getOffenceId()))
                .consecutiveToOffence(extractConsecutiveToOffence(line.getPrompts()))
                .category(toCategory(line.getCategory()))
                .isConcurrent(extractIsConcurrent(line.getPrompts()))
                .prompts(mapPrompts(line.getPrompts()));
        addElectronicMonitoringRequiredAnswer(line, activeResultLineIds, dto);
        return dto;
    }

    private static void addElectronicMonitoringRequiredAnswer(final SharedResultsCommandResultLineV2 line,
                                                              final Set<UUID> activeResultLineIds,
                                                              final ResultLineDto dto) {
        final String shortCode = line.getShortCode() != null ? line.getShortCode().toUpperCase(Locale.ROOT) : null;
        if (shortCode == null || !ELECTRONIC_MONITORING_REQUIRED_SHORT_CODES.contains(shortCode)) {
            return;
        }
        final List<UUID> childIds = line.getChildResultLineIds() != null ? line.getChildResultLineIds() : List.of();
        final boolean yes = childIds.stream().anyMatch(activeResultLineIds::contains);
        final List<Prompt> prompts = dto.getPrompts() != null ? new ArrayList<>(dto.getPrompts()) : new ArrayList<>();
        prompts.add(new Prompt().promptRef(shortCode).promptValue(yes ? YES : NO));
        dto.setPrompts(prompts);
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
                .map(SharedResultsCommandPrompt::getValue) // Optional.map turns a null value into empty
                .filter(v -> !v.isBlank())
                .orElse(null);
    }
}
