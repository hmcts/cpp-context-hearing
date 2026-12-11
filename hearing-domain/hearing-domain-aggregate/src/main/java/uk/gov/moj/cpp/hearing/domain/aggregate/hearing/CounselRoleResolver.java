package uk.gov.moj.cpp.hearing.domain.aggregate.hearing;

import static java.util.Collections.emptyList;
import static java.util.Objects.nonNull;
import static java.util.Optional.ofNullable;
import static org.apache.commons.collections.CollectionUtils.isEmpty;
import static org.apache.commons.collections.CollectionUtils.isNotEmpty;

import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.CourtApplicationCase;
import uk.gov.justice.core.courts.CourtApplicationParty;
import uk.gov.justice.core.courts.CourtOrderOffence;
import uk.gov.justice.core.courts.DefendantCase;
import uk.gov.justice.core.courts.Hearing;
import uk.gov.justice.core.courts.MasterDefendant;
import uk.gov.justice.core.courts.ProsecutionCaseIdentifier;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Decides which application parties a checked-in advocate represents (CAD-2010).
 * <p>
 * On an application-party hearing (court applications and no prosecution cases: progression left the linked cases
 * off because the defendant's proceedings are concluded) a check-in is recorded as applicant or respondent counsel
 * rather than defence or prosecution counsel. The defence advocate takes the side of the party holding the
 * defendant; the prosecution advocate takes the other side.
 */
final class CounselRoleResolver {

    private CounselRoleResolver() {
    }

    /**
     * The application parties a counsel is recorded against, split by side.
     */
    static final class PartyRoles {

        private final Set<UUID> applicantIds = new LinkedHashSet<>();

        private final Set<UUID> respondentIds = new LinkedHashSet<>();

        List<UUID> applicantIds() {
            return new ArrayList<>(applicantIds);
        }

        List<UUID> respondentIds() {
            return new ArrayList<>(respondentIds);
        }

        boolean isEmpty() {
            return applicantIds.isEmpty() && respondentIds.isEmpty();
        }
    }

    static boolean isApplicationPartyHearing(final Hearing hearing) {
        return nonNull(hearing) && isEmpty(hearing.getProsecutionCases()) && isNotEmpty(hearing.getCourtApplications());
    }

    /**
     * Per application: the applicant when it holds one of the defendants, otherwise the matching respondents,
     * otherwise the subject (recorded as respondent).
     */
    static PartyRoles defenceParties(final Hearing hearing, final Collection<UUID> defendantIds) {
        final PartyRoles roles = new PartyRoles();
        for (final CourtApplication application : courtApplications(hearing)) {
            for (final UUID defendantId : ofNullable(defendantIds).orElse(emptyList())) {
                addDefenceParty(roles, application, defendantId);
            }
        }
        return roles;
    }

    /**
     * Per application linked to one of the cases: the side opposite the case's defendant. The applicant side is the
     * applicant, whoever it is; the respondent side prefers prosecuting-authority respondents.
     */
    static PartyRoles prosecutionParties(final Hearing hearing, final Collection<UUID> prosecutionCaseIds) {
        final PartyRoles roles = new PartyRoles();
        for (final CourtApplication application : courtApplications(hearing)) {
            for (final UUID caseId : ofNullable(prosecutionCaseIds).orElse(emptyList())) {
                if (nonNull(caseId) && linksCase(application, caseId)) {
                    addProsecutionParties(roles, application, caseId);
                }
            }
        }
        return roles;
    }

    private static void addDefenceParty(final PartyRoles roles, final CourtApplication application, final UUID defendantId) {
        final CourtApplicationParty applicant = application.getApplicant();
        if (holdsDefendant(applicant, defendantId)) {
            roles.applicantIds.add(applicant.getId());
            return;
        }
        final List<UUID> respondentIds = respondents(application).stream()
                .filter(respondent -> holdsDefendant(respondent, defendantId))
                .map(CourtApplicationParty::getId)
                .toList();
        if (!respondentIds.isEmpty()) {
            roles.respondentIds.addAll(respondentIds);
            return;
        }
        final CourtApplicationParty subject = application.getSubject();
        if (holdsDefendant(subject, defendantId)) {
            roles.respondentIds.add(subject.getId());
        }
    }

    private static void addProsecutionParties(final PartyRoles roles, final CourtApplication application, final UUID caseId) {
        final CourtApplicationParty applicant = application.getApplicant();
        if (holdsCase(applicant, caseId)) {
            roles.respondentIds.addAll(prosecutionRespondentIds(application, caseId));
            return;
        }
        final boolean defendantIsRespondentOrSubject = holdsCase(application.getSubject(), caseId)
                || respondents(application).stream().anyMatch(respondent -> holdsCase(respondent, caseId));
        if (defendantIsRespondentOrSubject && nonNull(applicant) && nonNull(applicant.getId())) {
            roles.applicantIds.add(applicant.getId());
        }
    }

    /**
     * Prosecuting-authority respondents, narrowed to the case's prosecution authority when that leaves any;
     * all respondents when none is a prosecuting authority.
     */
    private static List<UUID> prosecutionRespondentIds(final CourtApplication application, final UUID caseId) {
        final List<CourtApplicationParty> respondents = respondents(application);
        final List<CourtApplicationParty> prosecutingAuthorities = respondents.stream()
                .filter(respondent -> nonNull(respondent.getProsecutingAuthority()))
                .toList();
        if (prosecutingAuthorities.isEmpty()) {
            return ids(respondents);
        }
        if (prosecutingAuthorities.size() > 1) {
            final Optional<UUID> caseAuthorityId = prosecutionAuthorityId(application, caseId);
            if (caseAuthorityId.isPresent()) {
                final List<CourtApplicationParty> caseAuthorities = prosecutingAuthorities.stream()
                        .filter(respondent -> caseAuthorityId.get().equals(respondent.getProsecutingAuthority().getProsecutionAuthorityId()))
                        .toList();
                if (!caseAuthorities.isEmpty()) {
                    return ids(caseAuthorities);
                }
            }
        }
        return ids(prosecutingAuthorities);
    }

    private static Optional<UUID> prosecutionAuthorityId(final CourtApplication application, final UUID caseId) {
        final Stream<ProsecutionCaseIdentifier> fromApplicationCases = ofNullable(application.getCourtApplicationCases()).orElse(emptyList()).stream()
                .filter(applicationCase -> caseId.equals(applicationCase.getProsecutionCaseId()))
                .map(CourtApplicationCase::getProsecutionCaseIdentifier);
        final Stream<ProsecutionCaseIdentifier> fromCourtOrder = courtOrderOffences(application).stream()
                .filter(offence -> caseId.equals(offence.getProsecutionCaseId()))
                .map(CourtOrderOffence::getProsecutionCaseIdentifier);
        return Stream.concat(fromApplicationCases, fromCourtOrder)
                .filter(Objects::nonNull)
                .map(ProsecutionCaseIdentifier::getProsecutionAuthorityId)
                .filter(Objects::nonNull)
                .findFirst();
    }

    private static boolean linksCase(final CourtApplication application, final UUID caseId) {
        return ofNullable(application.getCourtApplicationCases()).orElse(emptyList()).stream()
                .anyMatch(applicationCase -> caseId.equals(applicationCase.getProsecutionCaseId()))
                || courtOrderOffences(application).stream()
                .anyMatch(offence -> caseId.equals(offence.getProsecutionCaseId()));
    }

    private static boolean holdsDefendant(final CourtApplicationParty party, final UUID defendantId) {
        final MasterDefendant masterDefendant = masterDefendant(party);
        if (masterDefendant == null || defendantId == null) {
            return false;
        }
        return defendantId.equals(masterDefendant.getMasterDefendantId())
                || defendantCases(masterDefendant).stream().anyMatch(defendantCase -> defendantId.equals(defendantCase.getDefendantId()));
    }

    private static boolean holdsCase(final CourtApplicationParty party, final UUID caseId) {
        final MasterDefendant masterDefendant = masterDefendant(party);
        return masterDefendant != null
                && defendantCases(masterDefendant).stream().anyMatch(defendantCase -> caseId.equals(defendantCase.getCaseId()));
    }

    private static MasterDefendant masterDefendant(final CourtApplicationParty party) {
        return nonNull(party) && nonNull(party.getId()) ? party.getMasterDefendant() : null;
    }

    private static List<DefendantCase> defendantCases(final MasterDefendant masterDefendant) {
        return ofNullable(masterDefendant.getDefendantCase()).orElse(emptyList());
    }

    private static List<CourtOrderOffence> courtOrderOffences(final CourtApplication application) {
        return nonNull(application.getCourtOrder())
                ? ofNullable(application.getCourtOrder().getCourtOrderOffences()).orElse(emptyList())
                : emptyList();
    }

    private static List<CourtApplicationParty> respondents(final CourtApplication application) {
        return ofNullable(application.getRespondents()).orElse(emptyList()).stream()
                .filter(respondent -> nonNull(respondent) && nonNull(respondent.getId()))
                .toList();
    }

    private static List<UUID> ids(final List<CourtApplicationParty> parties) {
        return parties.stream().map(CourtApplicationParty::getId).toList();
    }

    private static List<CourtApplication> courtApplications(final Hearing hearing) {
        return hearing == null ? emptyList() : ofNullable(hearing.getCourtApplications()).orElse(emptyList());
    }
}
