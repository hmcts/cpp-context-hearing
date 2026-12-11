package uk.gov.moj.cpp.hearing.domain.aggregate.hearing;

import static java.util.Collections.emptyList;
import static java.util.Optional.ofNullable;
import static uk.gov.moj.cpp.hearing.domain.event.CounselCheckInRecorded.Result.ADDED;
import static uk.gov.moj.cpp.hearing.domain.event.CounselCheckInRecorded.Result.ALREADY_RECORDED;
import static uk.gov.moj.cpp.hearing.domain.event.CounselCheckInRecorded.Result.MERGED;

import uk.gov.justice.core.courts.ApplicantCounsel;
import uk.gov.justice.core.courts.RespondentCounsel;
import uk.gov.moj.cpp.hearing.domain.event.ApplicantCounselAdded;
import uk.gov.moj.cpp.hearing.domain.event.ApplicantCounselUpdated;
import uk.gov.moj.cpp.hearing.domain.event.CounselCheckInRecorded;
import uk.gov.moj.cpp.hearing.domain.event.CounselCheckInRecorded.Outcome;
import uk.gov.moj.cpp.hearing.domain.event.CounselCheckInRecorded.RecordedAs;
import uk.gov.moj.cpp.hearing.domain.event.CounselCheckInRecorded.RequestedAs;
import uk.gov.moj.cpp.hearing.domain.event.RespondentCounselAdded;
import uk.gov.moj.cpp.hearing.domain.event.RespondentCounselUpdated;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Records a check-in on an application-party hearing as applicant and/or respondent counsel (CAD-2010).
 * <p>
 * A counsel of the same type, name and attendance day is the same check-in (D9): it is linked to any further
 * parties ({@code …CounselUpdated}) or left as it is, and the check-in is still reported as successful.
 */
class ApplicationPartyCounselRecorder implements Serializable {

    private static final long serialVersionUID = 1L;

    private final HearingAggregateMomento momento;

    ApplicationPartyCounselRecorder(final HearingAggregateMomento momento) {
        this.momento = momento;
    }

    /**
     * The counsel details a check-in carries, whichever command it came from.
     */
    record CheckedInCounsel(UUID id, String title, String firstName, String lastName, String status,
                            List<LocalDate> attendanceDays) {
    }

    Stream<Object> record(final UUID hearingId, final RequestedAs requestedAs, final CheckedInCounsel counsel,
                          final CounselRoleResolver.PartyRoles roles) {
        final List<Object> events = new ArrayList<>();
        final List<Outcome> outcomes = new ArrayList<>();
        if (!roles.applicantIds().isEmpty()) {
            outcomes.add(recordApplicantCounsel(hearingId, counsel, roles.applicantIds(), events));
        }
        if (!roles.respondentIds().isEmpty()) {
            outcomes.add(recordRespondentCounsel(hearingId, counsel, roles.respondentIds(), events));
        }
        events.add(new CounselCheckInRecorded(hearingId, counsel.id(), requestedAs, outcomes));
        return events.stream();
    }

    private Outcome recordApplicantCounsel(final UUID hearingId, final CheckedInCounsel counsel,
                                           final List<UUID> applicantIds, final List<Object> events) {
        final Optional<ApplicantCounsel> existing = momento.getApplicantCounsels().values().stream()
                .filter(applicantCounsel -> isSameCheckIn(counsel, applicantCounsel.getId(), applicantCounsel.getFirstName(),
                        applicantCounsel.getLastName(), applicantCounsel.getAttendanceDays()))
                .findFirst();
        if (existing.isEmpty()) {
            events.add(new ApplicantCounselAdded(ApplicantCounsel.applicantCounsel()
                    .withId(counsel.id())
                    .withTitle(counsel.title())
                    .withFirstName(counsel.firstName())
                    .withLastName(counsel.lastName())
                    .withStatus(counsel.status())
                    .withApplicants(applicantIds)
                    .withAttendanceDays(counsel.attendanceDays())
                    .build(), hearingId));
            return new Outcome(RecordedAs.APPLICANT, counsel.id(), ADDED);
        }
        final ApplicantCounsel applicantCounsel = existing.get();
        final List<UUID> recorded = ofNullable(applicantCounsel.getApplicants()).orElse(emptyList());
        if (recorded.containsAll(applicantIds)) {
            return new Outcome(RecordedAs.APPLICANT, applicantCounsel.getId(), ALREADY_RECORDED);
        }
        events.add(new ApplicantCounselUpdated(ApplicantCounsel.applicantCounsel()
                .withValuesFrom(applicantCounsel)
                .withApplicants(merge(recorded, applicantIds))
                .build(), hearingId));
        return new Outcome(RecordedAs.APPLICANT, applicantCounsel.getId(), MERGED);
    }

    private Outcome recordRespondentCounsel(final UUID hearingId, final CheckedInCounsel counsel,
                                            final List<UUID> respondentIds, final List<Object> events) {
        final Optional<RespondentCounsel> existing = momento.getRespondentCounsels().values().stream()
                .filter(respondentCounsel -> isSameCheckIn(counsel, respondentCounsel.getId(), respondentCounsel.getFirstName(),
                        respondentCounsel.getLastName(), respondentCounsel.getAttendanceDays()))
                .findFirst();
        if (existing.isEmpty()) {
            events.add(new RespondentCounselAdded(RespondentCounsel.respondentCounsel()
                    .withId(counsel.id())
                    .withTitle(counsel.title())
                    .withFirstName(counsel.firstName())
                    .withLastName(counsel.lastName())
                    .withStatus(counsel.status())
                    .withRespondents(respondentIds)
                    .withAttendanceDays(counsel.attendanceDays())
                    .build(), hearingId));
            return new Outcome(RecordedAs.RESPONDENT, counsel.id(), ADDED);
        }
        final RespondentCounsel respondentCounsel = existing.get();
        final List<UUID> recorded = ofNullable(respondentCounsel.getRespondents()).orElse(emptyList());
        if (recorded.containsAll(respondentIds)) {
            return new Outcome(RecordedAs.RESPONDENT, respondentCounsel.getId(), ALREADY_RECORDED);
        }
        events.add(new RespondentCounselUpdated(RespondentCounsel.respondentCounsel()
                .withValuesFrom(respondentCounsel)
                .withRespondents(merge(recorded, respondentIds))
                .build(), hearingId));
        return new Outcome(RecordedAs.RESPONDENT, respondentCounsel.getId(), MERGED);
    }

    /**
     * The same counsel id, or the same name (trimmed, case-insensitive) on the same attendance day.
     */
    private static boolean isSameCheckIn(final CheckedInCounsel counsel, final UUID id, final String firstName,
                                         final String lastName, final List<LocalDate> attendanceDays) {
        if (Objects.equals(counsel.id(), id)) {
            return true;
        }
        return normalise(counsel.firstName()).equals(normalise(firstName))
                && normalise(counsel.lastName()).equals(normalise(lastName))
                && isSameDay(counsel.attendanceDays(), attendanceDays);
    }

    private static boolean isSameDay(final Collection<LocalDate> checkInDays, final Collection<LocalDate> recordedDays) {
        final Set<LocalDate> checkIn = new LinkedHashSet<>(ofNullable(checkInDays).orElse(emptyList()));
        final Set<LocalDate> recorded = new LinkedHashSet<>(ofNullable(recordedDays).orElse(emptyList()));
        if (checkIn.isEmpty() || recorded.isEmpty()) {
            return checkIn.isEmpty() && recorded.isEmpty();
        }
        return checkIn.stream().anyMatch(recorded::contains);
    }

    private static String normalise(final String name) {
        return name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
    }

    private static List<UUID> merge(final List<UUID> recorded, final List<UUID> added) {
        final Set<UUID> merged = new LinkedHashSet<>(recorded);
        merged.addAll(added);
        return new ArrayList<>(merged);
    }
}
