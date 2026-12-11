package uk.gov.moj.cpp.hearing.domain.aggregate.hearing;

import static java.util.Collections.singletonList;
import static org.apache.commons.collections.CollectionUtils.isNotEmpty;

import uk.gov.justice.core.courts.Hearing;
import uk.gov.justice.core.courts.ProsecutionCounsel;
import uk.gov.moj.cpp.hearing.domain.event.CounselCheckInRecorded;
import uk.gov.moj.cpp.hearing.domain.event.CounselCheckInRecorded.Outcome;
import uk.gov.moj.cpp.hearing.domain.event.CounselCheckInRecorded.RecordedAs;
import uk.gov.moj.cpp.hearing.domain.event.CounselCheckInRecorded.RequestedAs;
import uk.gov.moj.cpp.hearing.domain.event.CounselCheckInRecorded.Result;
import uk.gov.moj.cpp.hearing.domain.event.ProsecutionCounselAdded;
import uk.gov.moj.cpp.hearing.domain.event.ProsecutionCounselChangeIgnored;
import uk.gov.moj.cpp.hearing.domain.event.ProsecutionCounselRemoved;
import uk.gov.moj.cpp.hearing.domain.event.ProsecutionCounselUpdated;

import java.io.Serializable;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

public class ProsecutionCounselDelegate implements Serializable {

    private final HearingAggregateMomento momento;

    private final ApplicationPartyCounselRecorder applicationPartyCounselRecorder;

    public ProsecutionCounselDelegate(final HearingAggregateMomento momento) {
        this.momento = momento;
        this.applicationPartyCounselRecorder = new ApplicationPartyCounselRecorder(momento);
    }

    public void handleProsecutionCounselAdded(final ProsecutionCounselAdded prosecutionCounselAdded) {
        final ProsecutionCounsel prosecutionCounsel = prosecutionCounselAdded.getProsecutionCounsel();
        this.momento.getProsecutionCounsels().put(prosecutionCounsel.getId(), prosecutionCounsel);
    }

    public void handleProsecutionCounselRemoved(final ProsecutionCounselRemoved prosecutionCounselRemoved) {
        this.momento.getProsecutionCounsels().remove(prosecutionCounselRemoved.getId());
    }

    public void handleProsecutionCounselUpdated(final ProsecutionCounselUpdated prosecutionCounselUpdated) {
        final ProsecutionCounsel prosecutionCounsel = prosecutionCounselUpdated.getProsecutionCounsel();
        this.momento.getProsecutionCounsels().put(prosecutionCounsel.getId(), prosecutionCounsel);
    }
    public Stream<Object> addProsecutionCounsel(final ProsecutionCounsel prosecutionCounsel, final UUID hearingId, boolean isHearingEnded) {
        final Hearing hearing = this.momento.getHearing();

        if (this.momento.getProsecutionCounsels().containsKey(prosecutionCounsel.getId())) {
            return Stream.of(new ProsecutionCounselChangeIgnored(
                    String.format("Provided ProsecutionCounsel already exists, payload [%s]", prosecutionCounsel.toString()),
                    prosecutionCounsel, hearingId, getCaseReference(hearing)));
        } else if (isHearingEnded) {
            return Stream.of(new ProsecutionCounselChangeIgnored(
                    String.format("Hearing Ended. Failed to check-in , payload [%s]", prosecutionCounsel.toString()),
                    prosecutionCounsel, hearingId, getCaseReference(hearing)));
        }

        if (CounselRoleResolver.isApplicationPartyHearing(hearing)) {
            return addAsApplicationPartyCounsel(prosecutionCounsel, hearingId, hearing);
        }

        return Stream.of(new ProsecutionCounselAdded(prosecutionCounsel, hearingId),
                new CounselCheckInRecorded(hearingId, prosecutionCounsel.getId(), RequestedAs.PROSECUTION,
                        singletonList(new Outcome(RecordedAs.PROSECUTION, prosecutionCounsel.getId(), Result.ADDED))));
    }

    /**
     * CAD-2010: on a hearing with court applications and no prosecution cases the prosecution advocate represents
     * the application side opposite the case's defendant, so is recorded as applicant or respondent counsel.
     */
    private Stream<Object> addAsApplicationPartyCounsel(final ProsecutionCounsel prosecutionCounsel, final UUID hearingId, final Hearing hearing) {
        final CounselRoleResolver.PartyRoles roles = CounselRoleResolver.prosecutionParties(hearing, prosecutionCounsel.getProsecutionCases());
        if (roles.isEmpty()) {
            return Stream.of(new ProsecutionCounselChangeIgnored(
                    String.format("No application party opposes the case(s). Failed to check-in, payload [%s]", prosecutionCounsel.toString()),
                    prosecutionCounsel, hearingId, getCaseReference(hearing)));
        }
        return applicationPartyCounselRecorder.record(hearingId, RequestedAs.PROSECUTION,
                new ApplicationPartyCounselRecorder.CheckedInCounsel(prosecutionCounsel.getId(), prosecutionCounsel.getTitle(),
                        prosecutionCounsel.getFirstName(), prosecutionCounsel.getLastName(), prosecutionCounsel.getStatus(),
                        prosecutionCounsel.getAttendanceDays()),
                roles);
    }

    public Stream<Object> removeProsecutionCounsel(final UUID id, final UUID hearingId, final boolean isHearingEnded) {

        final ProsecutionCounsel prosecutionCounsel = this.momento.getProsecutionCounsels().get(id);
        if (prosecutionCounsel == null ||isHearingEnded) {
            return Stream.empty();
        }


        return Stream.of(new ProsecutionCounselRemoved(id, hearingId));
    }

    public Stream<Object> updateProsecutionCounsel(final ProsecutionCounsel prosecutionCounsel, final UUID hearingId, final boolean isHearingEnded) {
        if (isHearingEnded) {
            return  Stream.empty();
        }

        final Map<UUID, ProsecutionCounsel> prosecutionCounsels = this.momento.getProsecutionCounsels();
        final Hearing hearing = this.momento.getHearing();
        final String caseRef = hearing != null && isNotEmpty(hearing.getProsecutionCases())
                ? hearing.getProsecutionCases().get(0).getProsecutionCaseIdentifier().getCaseURN()
                : CounselHearingDetails.caseReference(hearing);

        if (!(prosecutionCounsels.containsKey(prosecutionCounsel.getId()))) {
            return Stream.of(new ProsecutionCounselChangeIgnored(
                    String.format("Provided ProsecutionCounsel does not exists, payload [%s]", prosecutionCounsel.toString()),
                    prosecutionCounsel, hearingId, caseRef));
        } else if (prosecutionCounsels.get(prosecutionCounsel.getId()).equals(prosecutionCounsel)){
            return Stream.of(new ProsecutionCounselChangeIgnored(
                    String.format("No change in provided ProsecutionCounsel, payload [%s]", prosecutionCounsel.toString()),
                    prosecutionCounsel, hearingId, caseRef));
        }
        return Stream.of(new ProsecutionCounselUpdated(prosecutionCounsel, hearingId));
    }

    private String getCaseReference(Hearing hearing){
        return CounselHearingDetails.caseReference(hearing);
    }
}
