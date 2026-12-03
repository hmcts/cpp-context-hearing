package uk.gov.moj.cpp.hearing.query.view.response.hearingresponse;

import uk.gov.justice.core.courts.Hearing;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import uk.gov.moj.cpp.hearing.domain.HearingState;

import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@SuppressWarnings({"squid:S2384"})
public class HearingDetailsResponse {

    private Hearing hearing;

    private HearingState hearingState;

    private UUID amendedByUserId;

    private List<String> witnesses;

    private ZonedDateTime firstSharedDate;

    private UUID relatedApplicationId;

    // Per-day custodial establishments of a multi-day hearing; absent when the hearing has none.
    private List<HearingDayCustodialEstablishmentDetails> hearingDayCustodialEstablishments;

    //courtApplicationId
    private final Map<UUID, CourtApplicationAdditionalFields> courtApplicationAdditionalFields = new HashMap<>();

    public HearingDetailsResponse() {
    }

    @JsonCreator
    public HearingDetailsResponse(
        @JsonProperty("hearing") final Hearing hearing,
        @JsonProperty("hearingState") final HearingState hearingState,
        @JsonProperty("amendedByUserId") final UUID amendedByUserId
    ) {
        this.hearing = hearing;
        this.hearingState = hearingState;
        this.amendedByUserId = amendedByUserId;
    }

    public Hearing getHearing() {
        return hearing;
    }

    public void setHearing(Hearing hearing) {
        this.hearing = hearing;
    }

    public HearingState getHearingState() {
        return hearingState;
    }

    public void setHearingState(HearingState hearingState) {
        this.hearingState = hearingState;
    }

    public UUID getAmendedByUserId() {
        return amendedByUserId;
    }

    public void setAmendedByUserId(UUID amendedByUserId) {
        this.amendedByUserId = amendedByUserId;
    }

    public List<String> getWitnesses() {
        return witnesses;
    }

    public void setWitnesses(List<String> witnesses) {
        this.witnesses = witnesses;
    }

    public ZonedDateTime getFirstSharedDate() {
        return firstSharedDate;
    }

    public void setFirstSharedDate(ZonedDateTime firstSharedDate) {
        this.firstSharedDate = firstSharedDate;
    }

    public UUID getRelatedApplicationId() {
        return relatedApplicationId;
    }

    public void setRelatedApplicationId(final UUID relatedApplicationId) {
        this.relatedApplicationId = relatedApplicationId;
    }

    public List<HearingDayCustodialEstablishmentDetails> getHearingDayCustodialEstablishments() {
        return hearingDayCustodialEstablishments;
    }

    public void setHearingDayCustodialEstablishments(final List<HearingDayCustodialEstablishmentDetails> hearingDayCustodialEstablishments) {
        this.hearingDayCustodialEstablishments = hearingDayCustodialEstablishments;
    }

    public Map<UUID, CourtApplicationAdditionalFields> getCourtApplicationAdditionalFields() {
        return courtApplicationAdditionalFields;
    }
}
