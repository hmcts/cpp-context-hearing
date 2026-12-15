package uk.gov.moj.cpp.hearing.domain.aggregate;

import static java.time.ZonedDateTime.now;
import static java.util.Arrays.asList;
import static java.util.Collections.emptyList;
import static java.util.Collections.emptyMap;
import static java.util.Collections.emptySet;
import static java.util.Collections.unmodifiableMap;
import static java.util.Collections.unmodifiableSet;
import static java.util.Objects.isNull;
import static java.util.Objects.nonNull;
import static java.util.UUID.fromString;
import static java.util.stream.Collectors.toList;
import static org.apache.commons.collections.CollectionUtils.isNotEmpty;
import static uk.gov.justice.domain.aggregate.matcher.EventSwitcher.match;
import static uk.gov.justice.domain.aggregate.matcher.EventSwitcher.otherwiseDoNothing;
import static uk.gov.justice.domain.aggregate.matcher.EventSwitcher.when;
import static uk.gov.moj.cpp.hearing.domain.HearingState.APPROVAL_REQUESTED;
import static uk.gov.moj.cpp.hearing.domain.HearingState.INITIALISED;
import static uk.gov.moj.cpp.hearing.domain.HearingState.SHARED;
import static uk.gov.moj.cpp.hearing.domain.HearingState.SHARED_AMEND_LOCKED_ADMIN_ERROR;
import static uk.gov.moj.cpp.hearing.domain.HearingState.SHARED_AMEND_LOCKED_USER_ERROR;
import static uk.gov.moj.cpp.hearing.domain.event.ReleaseProvisionalHearingSlots.Reason.DROPPED_FROM_DRAFT;
import static uk.gov.moj.cpp.hearing.domain.HearingState.VALIDATED;
import static uk.gov.moj.cpp.hearing.domain.ResultsErrorType.CANCEL_AMENDMENTS_NOT_PERMITTED;
import static uk.gov.moj.cpp.hearing.domain.ResultsErrorType.HEARING_LOCKED;
import static uk.gov.moj.cpp.hearing.domain.ResultsErrorType.SAVE_RESULTS_NOT_PERMITTED;
import static uk.gov.moj.cpp.hearing.domain.ResultsErrorType.SHARE_NOT_PERMITTED;
import static uk.gov.moj.cpp.hearing.domain.ResultsErrorType.SHARE_NOT_PERMITTED_ALL_TARGETS_SHARED;
import static uk.gov.moj.cpp.hearing.domain.ResultsErrorType.UNLOCK_HEARING_NOT_PERMITTED;
import static uk.gov.moj.cpp.hearing.domain.ResultsErrorType.VALIDATE_HEARING_NOT_PERMITTED;
import static uk.gov.moj.cpp.hearing.domain.ResultsErrorType.VERSION_MISMATCH;
import static uk.gov.moj.cpp.hearing.domain.event.ReusableInfoSaved.reusableInfoSaved;
import static uk.gov.moj.cpp.hearing.domain.ResultsErrorType.VERSION_OFF_SEQUENCE;

import uk.gov.justice.core.courts.ApplicantCounsel;
import uk.gov.justice.core.courts.AssociatedDefenceOrganisation;
import uk.gov.justice.core.courts.AttendanceDay;
import uk.gov.justice.core.courts.CompanyRepresentative;
import uk.gov.justice.core.courts.CourtApplication;
import uk.gov.justice.core.courts.CourtCentre;
import uk.gov.justice.core.courts.DefenceCounsel;
import uk.gov.justice.core.courts.DefendantsWithWelshTranslation;
import uk.gov.justice.core.courts.DelegatedPowers;
import uk.gov.justice.core.courts.Hearing;
import uk.gov.justice.core.courts.HearingDay;
import uk.gov.justice.core.courts.HearingLanguage;
import uk.gov.justice.core.courts.HearingType;
import uk.gov.justice.core.courts.IndicatedPlea;
import uk.gov.justice.core.courts.InterpreterIntermediary;
import uk.gov.justice.core.courts.JudicialRole;
import uk.gov.justice.core.courts.JurisdictionType;
import uk.gov.justice.core.courts.LaaReference;
import uk.gov.justice.core.courts.ListHearingRequest;
import uk.gov.justice.core.courts.Marker;
import uk.gov.justice.core.courts.Offence;
import uk.gov.justice.core.courts.PersonDefendant;
import uk.gov.justice.core.courts.Plea;
import uk.gov.justice.core.courts.PleaModel;
import uk.gov.justice.core.courts.ProsecutionCase;
import uk.gov.justice.core.courts.ProsecutionCaseIdentifier;
import uk.gov.justice.core.courts.ProsecutionCounsel;
import uk.gov.justice.core.courts.RespondentCounsel;
import uk.gov.justice.core.courts.ResultLine2;
import uk.gov.justice.core.courts.Target;
import uk.gov.justice.core.courts.Target2;
import uk.gov.justice.core.courts.Verdict;
import uk.gov.justice.core.courts.YouthCourt;
import uk.gov.justice.domain.aggregate.Aggregate;
import uk.gov.moj.cpp.hearing.command.ReusableInfo;
import uk.gov.moj.cpp.hearing.command.ReusableInfoResults;
import uk.gov.moj.cpp.hearing.command.HearingDayEstablishment;
import uk.gov.moj.cpp.hearing.command.RecordedHearingDayEstablishment;
import uk.gov.moj.cpp.hearing.command.bookprovisional.ProvisionalHearingSlotInfo;
import uk.gov.moj.cpp.hearing.command.defendant.Defendant;
import uk.gov.moj.cpp.hearing.command.defendant.DefendantWelshInfo;
import uk.gov.moj.cpp.hearing.command.defendant.DefendantsWithWelshTranslationsCommand;
import uk.gov.moj.cpp.hearing.command.result.SharedResultLineId;
import uk.gov.moj.cpp.hearing.command.result.SharedResultsCommandResultLine;
import uk.gov.moj.cpp.hearing.command.result.SharedResultsCommandResultLineV2;
import uk.gov.moj.cpp.hearing.domain.HearingState;
import uk.gov.moj.cpp.hearing.domain.aggregate.hearing.ApplicantCounselDelegate;
import uk.gov.moj.cpp.hearing.domain.aggregate.hearing.CompanyRepresentativeDelegate;
import uk.gov.moj.cpp.hearing.domain.aggregate.hearing.ConvictionDateDelegate;
import uk.gov.moj.cpp.hearing.domain.aggregate.hearing.DefenceCounselDelegate;
import uk.gov.moj.cpp.hearing.domain.aggregate.hearing.DefendantDelegate;
import uk.gov.moj.cpp.hearing.domain.aggregate.hearing.HearingAggregateMomento;
import uk.gov.moj.cpp.hearing.domain.aggregate.hearing.HearingDelegate;
import uk.gov.moj.cpp.hearing.domain.aggregate.hearing.HearingEventDelegate;
import uk.gov.moj.cpp.hearing.domain.aggregate.hearing.HearingPtphDetailDelegate;
import uk.gov.moj.cpp.hearing.domain.aggregate.hearing.HearingDayCustodialEstablishmentDates;
import uk.gov.moj.cpp.hearing.domain.aggregate.hearing.HearingTrialTypeDelegate;
import uk.gov.moj.cpp.hearing.domain.aggregate.hearing.InterpreterIntermediaryDelegate;
import uk.gov.moj.cpp.hearing.domain.aggregate.hearing.NowDelegate;
import uk.gov.moj.cpp.hearing.domain.aggregate.hearing.OffenceDelegate;
import uk.gov.moj.cpp.hearing.domain.aggregate.hearing.PleaDelegate;
import uk.gov.moj.cpp.hearing.domain.aggregate.hearing.ProsecutionCaseDelegate;
import uk.gov.moj.cpp.hearing.domain.aggregate.hearing.ProsecutionCounselDelegate;
import uk.gov.moj.cpp.hearing.domain.aggregate.hearing.RespondentCounselDelegate;
import uk.gov.moj.cpp.hearing.domain.aggregate.hearing.ResultsSharedDelegate;
import uk.gov.moj.cpp.hearing.domain.aggregate.hearing.VariantDirectoryDelegate;
import uk.gov.moj.cpp.hearing.domain.aggregate.hearing.VerdictDelegate;
import uk.gov.moj.cpp.hearing.domain.aggregate.util.CustodyTimeLimitUtil;
import uk.gov.moj.cpp.hearing.domain.aggregate.util.HearingTargetsShared;
import uk.gov.moj.cpp.hearing.domain.event.AddCaseDefendantsForHearing;
import uk.gov.moj.cpp.hearing.domain.event.ApplicantCounselAdded;
import uk.gov.moj.cpp.hearing.domain.event.ApplicantCounselRemoved;
import uk.gov.moj.cpp.hearing.domain.event.ApplicantCounselUpdated;
import uk.gov.moj.cpp.hearing.domain.event.ApplicationDefendantsUpdatedForHearing;
import uk.gov.moj.cpp.hearing.domain.event.ApplicationDetailChanged;
import uk.gov.moj.cpp.hearing.domain.event.ApplicationLaareferenceUpdated;
import uk.gov.moj.cpp.hearing.domain.event.ApplicationOrganisationDetailsUpdatedForHearing;
import uk.gov.moj.cpp.hearing.domain.event.BookProvisionalHearingSlots;
import uk.gov.moj.cpp.hearing.domain.event.CaseDefendantsUpdatedForHearing;
import uk.gov.moj.cpp.hearing.domain.event.CaseMarkersUpdated;
import uk.gov.moj.cpp.hearing.domain.event.CasesUpdatedAfterCaseRemovedFromGroupCases;
import uk.gov.moj.cpp.hearing.domain.event.CompanyRepresentativeAdded;
import uk.gov.moj.cpp.hearing.domain.event.CompanyRepresentativeRemoved;
import uk.gov.moj.cpp.hearing.domain.event.CompanyRepresentativeUpdated;
import uk.gov.moj.cpp.hearing.domain.event.ConvictionDateAdded;
import uk.gov.moj.cpp.hearing.domain.event.ConvictionDateRemoved;
import uk.gov.moj.cpp.hearing.domain.event.CourtApplicationHearingDeleted;
import uk.gov.moj.cpp.hearing.domain.event.CourtListRestricted;
import uk.gov.moj.cpp.hearing.domain.event.CpsProsecutorUpdated;
import uk.gov.moj.cpp.hearing.domain.event.CustodyTimeLimitClockStopped;
import uk.gov.moj.cpp.hearing.domain.event.CustodyTimeLimitExtended;
import uk.gov.moj.cpp.hearing.domain.event.DefenceCounselAdded;
import uk.gov.moj.cpp.hearing.domain.event.DefenceCounselRemoved;
import uk.gov.moj.cpp.hearing.domain.event.DefenceCounselUpdated;
import uk.gov.moj.cpp.hearing.domain.event.DefendantAdded;
import uk.gov.moj.cpp.hearing.domain.event.DefendantAttendanceUpdated;
import uk.gov.moj.cpp.hearing.domain.event.DefendantDetailsUpdated;
import uk.gov.moj.cpp.hearing.domain.event.DefendantLegalAidStatusUpdatedForHearing;
import uk.gov.moj.cpp.hearing.domain.event.DefendantsInYouthCourtUpdated;
import uk.gov.moj.cpp.hearing.domain.event.DefendantsWelshInformationRecorded;
import uk.gov.moj.cpp.hearing.domain.event.EarliestNextHearingDateCleared;
import uk.gov.moj.cpp.hearing.domain.event.ExistingHearingUpdated;
import uk.gov.moj.cpp.hearing.domain.event.HearingAmended;
import uk.gov.moj.cpp.hearing.domain.event.HearingBreachApplicationsAdded;
import uk.gov.moj.cpp.hearing.domain.event.HearingBreachApplicationsToBeAddedReceived;
import uk.gov.moj.cpp.hearing.domain.event.HearingDayCustodialEstablishmentRecorded;
import uk.gov.moj.cpp.hearing.domain.event.HearingDaysWithoutCourtCentreCorrected;
import uk.gov.moj.cpp.hearing.domain.event.HearingDeleted;
import uk.gov.moj.cpp.hearing.domain.event.HearingDetailChanged;
import uk.gov.moj.cpp.hearing.domain.event.HearingEffectiveTrial;
import uk.gov.moj.cpp.hearing.domain.event.HearingEventDeleted;
import uk.gov.moj.cpp.hearing.domain.event.HearingEventLogged;
import uk.gov.moj.cpp.hearing.domain.event.HearingEventVacatedTrialCleared;
import uk.gov.moj.cpp.hearing.domain.event.HearingExtended;
import uk.gov.moj.cpp.hearing.domain.event.HearingInitiated;
import uk.gov.moj.cpp.hearing.domain.event.HearingLocked;
import uk.gov.moj.cpp.hearing.domain.event.HearingLockedByOtherUser;
import uk.gov.moj.cpp.hearing.domain.event.HearingMarkedAsDuplicate;
import uk.gov.moj.cpp.hearing.domain.event.HearingTrialType;
import uk.gov.moj.cpp.hearing.domain.event.HearingTrialVacated;
import uk.gov.moj.cpp.hearing.domain.event.HearingUnallocated;
import uk.gov.moj.cpp.hearing.domain.event.HearingUnlocked;
import uk.gov.moj.cpp.hearing.domain.event.InheritedPlea;
import uk.gov.moj.cpp.hearing.domain.event.InheritedVerdictAdded;
import uk.gov.moj.cpp.hearing.domain.event.InterpreterIntermediaryAdded;
import uk.gov.moj.cpp.hearing.domain.event.InterpreterIntermediaryRemoved;
import uk.gov.moj.cpp.hearing.domain.event.InterpreterIntermediaryUpdated;
import uk.gov.moj.cpp.hearing.domain.event.MasterDefendantIdAdded;
import uk.gov.moj.cpp.hearing.domain.event.NextHearingStartDateRecorded;
import uk.gov.moj.cpp.hearing.domain.event.NowsVariantsSavedEvent;
import uk.gov.moj.cpp.hearing.domain.event.OffenceAdded;
import uk.gov.moj.cpp.hearing.domain.event.OffenceAddedV2;
import uk.gov.moj.cpp.hearing.domain.event.OffenceDeleted;
import uk.gov.moj.cpp.hearing.domain.event.OffenceDeletedV2;
import uk.gov.moj.cpp.hearing.domain.event.OffenceUpdated;
import uk.gov.moj.cpp.hearing.domain.event.OffenceUpdatedV2;
import uk.gov.moj.cpp.hearing.domain.event.OffencesRemovedFromExistingHearing;
import uk.gov.moj.cpp.hearing.domain.event.PleaUpsert;
import uk.gov.moj.cpp.hearing.domain.event.ProsecutionCounselAdded;
import uk.gov.moj.cpp.hearing.domain.event.ProsecutionCounselRemoved;
import uk.gov.moj.cpp.hearing.domain.event.ProsecutionCounselUpdated;
import uk.gov.moj.cpp.hearing.domain.event.ReleaseProvisionalHearingSlots;
import uk.gov.moj.cpp.hearing.domain.event.RespondentCounselAdded;
import uk.gov.moj.cpp.hearing.domain.event.RespondentCounselRemoved;
import uk.gov.moj.cpp.hearing.domain.event.RespondentCounselUpdated;
import uk.gov.moj.cpp.hearing.domain.event.ApplicationFinalisedOnTargetUpdated;
import uk.gov.moj.cpp.hearing.domain.event.TargetRemoved;
import uk.gov.moj.cpp.hearing.domain.event.PtphDetailDeleted;
import uk.gov.moj.cpp.hearing.domain.event.PtphDetailFinalised;
import uk.gov.moj.cpp.hearing.domain.event.PtphDetailSaved;
import uk.gov.moj.cpp.hearing.domain.event.VerdictUpsert;
import uk.gov.moj.cpp.hearing.domain.event.WitnessAddedToHearing;
import uk.gov.moj.cpp.hearing.domain.event.result.ApprovalRequested;
import uk.gov.moj.cpp.hearing.domain.event.result.ApprovalRequestedV2;
import uk.gov.moj.cpp.hearing.domain.event.result.DaysResultLinesStatusUpdated;
import uk.gov.moj.cpp.hearing.domain.event.result.DraftResultDeletedV2;
import uk.gov.moj.cpp.hearing.domain.event.result.DraftResultSaved;
import uk.gov.moj.cpp.hearing.domain.event.result.DraftResultSavedV2;
import uk.gov.moj.cpp.hearing.domain.event.result.MultipleDraftResultsSaved;
import uk.gov.moj.cpp.hearing.domain.event.result.ReplicateResultsSharedV3;
import uk.gov.moj.cpp.hearing.domain.event.result.ReplicationOfShareResultsFailed;
import uk.gov.moj.cpp.hearing.domain.event.result.ResultAmendmentsCancelled;
import uk.gov.moj.cpp.hearing.domain.event.result.ResultAmendmentsCancelledV2;
import uk.gov.moj.cpp.hearing.domain.event.result.ResultAmendmentsRejected;
import uk.gov.moj.cpp.hearing.domain.event.result.ResultAmendmentsRejectedV2;
import uk.gov.moj.cpp.hearing.domain.event.result.ResultAmendmentsValidated;
import uk.gov.moj.cpp.hearing.domain.event.result.ResultLinesStatusUpdated;
import uk.gov.moj.cpp.hearing.domain.event.result.ResultsShared;
import uk.gov.moj.cpp.hearing.domain.event.result.ResultsSharedV2;
import uk.gov.moj.cpp.hearing.domain.event.result.ResultsSharedV3;
import uk.gov.moj.cpp.hearing.domain.event.result.SaveDraftResultFailed;
import uk.gov.moj.cpp.hearing.domain.event.result.ShareResultsFailed;
import uk.gov.moj.cpp.hearing.eventlog.HearingEvent;
import uk.gov.moj.cpp.hearing.nows.events.PendingNowsRequested;
import uk.gov.moj.cpp.hearing.query.view.response.hearingresponse.HearingDayCustodialEstablishmentDetails;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.json.JsonArray;
import javax.json.JsonObject;
import javax.json.JsonString;
import javax.json.JsonValue;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@SuppressWarnings({"squid:S00107", "squid:S1602", "squid:S1188", "squid:S1612", "PMD.BeanMembersShouldSerialize", "squid:CommentedOutCodeLine","squid:CallToDeprecatedMethod"})
public class HearingAggregate implements Aggregate {

    // Bumped for the PTPH detail state: this class gained the hearingPtphDetailDelegate field and
    // the momento gained tier / listType / keyReason / finalised. Deserialisation does not run
    // field initialisers, so a snapshot written before those fields existed would restore with a
    // null delegate and NPE on the first PTPH command. A changed id makes the framework discard
    // such a snapshot and rebuild from the event stream instead.
    // Bumped again for draftBookingReferences (LPT-2617), for the same reason.
    private static final long serialVersionUID = -6059812881894748595L;

    private static final Logger LOGGER = LoggerFactory.getLogger(HearingAggregate.class);

    private static final String RECORDED_LABEL_HEARING_END = "Hearing ended";
    private static final List<HearingState> HEARING_STATES_SHARE_NOT_ALLOWED = asList(SHARED_AMEND_LOCKED_ADMIN_ERROR, SHARED_AMEND_LOCKED_USER_ERROR, APPROVAL_REQUESTED);
    public static final String SHARE_RESULTS_NOT_PERMITTED_ALL_THE_TARGETS_ALREADY_SHARED_FOR_THE_HEARING_DAY_S = "Share results not permitted! all the targets already shared for the hearingDay %s";
    private static final String OFFENCE_ID = "offenceId";
    private static final String RESULT_LINES = "resultLines";
    private static final String RESULT_PROMPTS = "resultPrompts";
    private static final String PROMPT_REF = "promptRef";
    private static final String PROMPT_VALUE = "value";
    private static final String BOOKING_REFERENCE_PROMPT_REF = "bookingReference";
    private static final String DELETED = "deleted";

    // PTPH detail command names and the rejection reasons shared across them. Only the reasons
    // that apply to more than one command are named here; the ones specific to a single guard read
    // better inline, next to the condition that produces them.
    private static final String SAVE_PTPH_DETAIL = "hearing.save-ptph-detail";
    private static final String FINALISE_PTPH_DETAIL = "hearing.finalise-ptph-detail";
    private static final String DELETE_PTPH_DETAIL = "hearing.delete-ptph-detail";
    private static final String HEARING_NOT_FOUND = "hearing not found";
    private static final String HEARING_DELETED_OR_DUPLICATE = "hearing is deleted or a duplicate";

    private final HearingAggregateMomento momento = new HearingAggregateMomento();

    private final HearingDelegate hearingDelegate = new HearingDelegate(momento);

    private final PleaDelegate pleaDelegate = new PleaDelegate(momento);

    private final ProsecutionCounselDelegate prosecutionCounselDelegate = new ProsecutionCounselDelegate(momento);

    private final DefenceCounselDelegate defenceCounselDelegate = new DefenceCounselDelegate(momento);

    private final HearingEventDelegate hearingEventDelegate = new HearingEventDelegate(momento);

    private final VerdictDelegate verdictDelegate = new VerdictDelegate(momento);

    private final ResultsSharedDelegate resultsSharedDelegate = new ResultsSharedDelegate(momento);

    private final ConvictionDateDelegate convictionDateDelegate = new ConvictionDateDelegate(momento);

    private final DefendantDelegate defendantDelegate = new DefendantDelegate(momento);

    private final OffenceDelegate offenceDelegate = new OffenceDelegate(momento);

    private final VariantDirectoryDelegate variantDirectoryDelegate = new VariantDirectoryDelegate(momento);

    private final RespondentCounselDelegate respondentCounselDelegate = new RespondentCounselDelegate(momento);

    private final ApplicantCounselDelegate applicantCounselDelegate = new ApplicantCounselDelegate(momento);

    private final InterpreterIntermediaryDelegate interpreterIntermediaryDelegate = new InterpreterIntermediaryDelegate(momento);

    private final HearingTrialTypeDelegate hearingTrialTypeDelegate = new HearingTrialTypeDelegate(momento);
    private final HearingPtphDetailDelegate hearingPtphDetailDelegate = new HearingPtphDetailDelegate(momento);

    private final CompanyRepresentativeDelegate companyRepresentativeDelegate = new CompanyRepresentativeDelegate(momento);

    private final ProsecutionCaseDelegate prosecutionCaseDelegate = new ProsecutionCaseDelegate(momento);

    private final NowDelegate nowDelegate = new NowDelegate(momento);

    private HearingState hearingState;

    private UUID amendingSharedHearingUserId;

    private List<DefendantWelshInfo> defendantsWelshInformationList;
    private final Map<LocalDate, Integer> amendedResultHearingDayVersionMap = new HashMap<>();

    private Boolean isMultiDayHearing;
    private Map<LocalDate, Set<UUID>> hearingDaySharedOffencesMap = new HashMap<>();
    private Map<LocalDate, Set<UUID>> hearingDaySharedApplicationsMap = new HashMap<>();
    private Set<UUID> offencesSavedAsDraft = new HashSet<>();
    // The slot-hold bookingIds each hearing day's last accepted draft carries, so that a save
    // dropping one can release its hold. See bookingReferencesDroppedBy.
    private final Map<LocalDate, Set<String>> draftBookingReferences = new HashMap<>();
    private static final String HEARING_STATE_STR = "Hearing is in %s state";
    @Override
    public Object apply(final Object event) {
        return match(event).with(
                when(HearingInitiated.class).apply(e -> {
                    this.hearingState = INITIALISED;
                    hearingDelegate.handleHearingInitiated(e);
                    this.isMultiDayHearing = nonNull(e.getHearing()) && nonNull(e.getHearing().getHearingDays())
                            && e.getHearing().getHearingDays().size() > 1;
                }),
                when(HearingExtended.class).apply(hearingDelegate::handleHearingExtended),
                when(HearingDetailChanged.class).apply(hearingDelegate::handleHearingDetailChanged),
                when(InheritedPlea.class).apply(pleaDelegate::handleInheritedPlea),
                when(PleaUpsert.class).apply(pleaDelegate::handlePleaUpsert),
                when(ProsecutionCounselAdded.class).apply(prosecutionCounselDelegate::handleProsecutionCounselAdded),
                when(ProsecutionCounselRemoved.class).apply(prosecutionCounselDelegate::handleProsecutionCounselRemoved),
                when(ProsecutionCounselUpdated.class).apply(prosecutionCounselDelegate::handleProsecutionCounselUpdated),
                when(DefenceCounselAdded.class).apply(defenceCounselDelegate::handleDefenceCounselAdded),
                when(DefenceCounselRemoved.class).apply(defenceCounselDelegate::handleDefenceCounselRemoved),
                when(DefenceCounselUpdated.class).apply(defenceCounselDelegate::handleDefenceCounselUpdated),
                when(HearingEventLogged.class).apply(hearingEventDelegate::handleHearingEventLogged),
                when(HearingEventDeleted.class).apply(hearingEventDelegate::handleHearingEventDeleted),
                when(ResultsShared.class).apply(e -> {
                            this.hearingState = SHARED;
                            resultsSharedDelegate.handleResultsShared(e);
                            defendantDelegate.clearDefendantDetailsChanged();
                        }
                ),
                when(ResultsSharedV2.class).apply(e -> {
                            this.hearingState = SHARED;
                            resultsSharedDelegate.handleResultsSharedV2(e);
                            defendantDelegate.clearDefendantDetailsChanged();
                        }
                ),
                when(ResultsSharedV3.class).apply(e -> {
                            this.hearingState = SHARED;
                            resultsSharedDelegate.handleResultsSharedV3(e);
                            defendantDelegate.clearDefendantDetailsChanged();
                            amendedResultHearingDayVersionMap.put(e.getHearingDay(), e.getVersion());
                            updateSharedOffencesByHearingDay(e.getHearingDay(), e.getTargets());
                            updateSharedApplicationsByHearingDay(e.getHearingDay(), e.getTargets());
                        }
                ),
                when(ResultLinesStatusUpdated.class).apply(resultsSharedDelegate::handleResultLinesStatusUpdated),
                when(DaysResultLinesStatusUpdated.class).apply(resultsSharedDelegate::handleDaysResultLinesStatusUpdated),
                when(InheritedVerdictAdded.class).apply(verdictDelegate::handleInheritedVerdict),
                when(VerdictUpsert.class).apply(verdictDelegate::handleVerdictUpsert),
                when(ConvictionDateAdded.class).apply(convictionDateDelegate::handleConvictionDateAdded),
                when(ConvictionDateRemoved.class).apply(convictionDateDelegate::handleConvictionDateRemoved),
                when(DefendantDetailsUpdated.class).apply(defendantDelegate::handleDefendantDetailsUpdated),
                when(OffenceAdded.class).apply(offenceDelegate::handleOffenceAdded),
                when(OffenceAddedV2.class).apply(offenceDelegate::handleOffenceAddedV2),
                when(OffenceUpdated.class).apply(offenceDelegate::handleOffenceUpdated),
                when(OffenceUpdatedV2.class).apply(offenceDelegate::handleOffenceUpdatedV2),
                when(OffenceDeleted.class).apply(offenceDelegate::handleOffenceDeleted),
                when(OffenceDeletedV2.class).apply(offenceDelegate::handleOffenceDeletedV2),
                when(NowsVariantsSavedEvent.class).apply(variantDirectoryDelegate::handleNowsVariantsSavedEvent),
                when(DraftResultSaved.class).apply(draftResultSaved -> {
                            this.amendingSharedHearingUserId = draftResultSaved.getAmendedByUserId();
                            this.hearingState = draftResultSaved.getHearingState();
                            resultsSharedDelegate.handleDraftResultSaved(draftResultSaved);
                        }
                ),
                when(DraftResultSavedV2.class).apply(draftResultSaved -> {
                            this.amendingSharedHearingUserId = draftResultSaved.getAmendedByUserId();
                            this.amendedResultHearingDayVersionMap.put(draftResultSaved.getHearingDay(), draftResultSaved.getAmendedResultVersion());
                            this.offencesSavedAsDraft.addAll(getOffenceIdList(draftResultSaved.getDraftResult()));
                            this.draftBookingReferences.put(draftResultSaved.getHearingDay(), bookingReferencesIn(draftResultSaved.getDraftResult()));
                    }
                ),
                when(DraftResultDeletedV2.class).apply(deleted -> this.draftBookingReferences.remove(deleted.getHearingDay())),
                when(DefendantAttendanceUpdated.class).apply(defendantDelegate::handleDefendantAttendanceUpdated),
                when(RespondentCounselAdded.class).apply(respondentCounselDelegate::handleRespondentCounselAdded),
                when(RespondentCounselRemoved.class).apply(respondentCounselDelegate::handleRespondentCounselRemoved),
                when(RespondentCounselUpdated.class).apply(respondentCounselDelegate::handleRespondentCounselUpdated),
                when(ApplicantCounselAdded.class).apply(applicantCounselDelegate::handleApplicantCounselAdded),
                when(ApplicantCounselRemoved.class).apply(applicantCounselDelegate::handleApplicantCounselRemoved),
                when(ApplicantCounselUpdated.class).apply(applicantCounselDelegate::handleApplicantCounselUpdated),
                when(DefendantAdded.class).apply(hearingDelegate::handleDefendantAdded),
                when(ApplicationDetailChanged.class).apply(hearingDelegate::handleApplicationDetailChanged),
                when(ApplicationLaareferenceUpdated.class).apply(hearingDelegate::handleApplicationLaaReferenceUpdated),
                when(ApplicationOrganisationDetailsUpdatedForHearing.class).apply(hearingDelegate::handleApplicationDefenceOrganisationDetailsUpdated),
                when(InterpreterIntermediaryAdded.class).apply(interpreterIntermediaryDelegate::handleInterpreterIntermediaryAdded),
                when(InterpreterIntermediaryRemoved.class).apply(interpreterIntermediaryDelegate::handleInterpreterIntermediaryRemoved),
                when(InterpreterIntermediaryUpdated.class).apply(interpreterIntermediaryDelegate::handleInterpreterIntermediaryUpdated),
                when(HearingTrialType.class).apply(hearingTrialTypeDelegate::handleTrialTypeSetForHearing),
                when(HearingEffectiveTrial.class).apply(hearingTrialTypeDelegate::handleEffectiveTrailHearing),
                when(HearingTrialVacated.class).apply(hearingTrialTypeDelegate::handleVacateTrialTypeSetForHearing),
                when(PtphDetailSaved.class).apply(hearingPtphDetailDelegate::handlePtphDetailSaved),
                when(PtphDetailFinalised.class).apply(finalised -> hearingPtphDetailDelegate.handlePtphDetailFinalised()),
                when(PtphDetailDeleted.class).apply(deleted -> hearingPtphDetailDelegate.handlePtphDetailDeleted()),
                when(CompanyRepresentativeAdded.class).apply(companyRepresentativeDelegate::handleCompanyRepresentativeAdded),
                when(CompanyRepresentativeUpdated.class).apply(companyRepresentativeDelegate::handleCompanyRepresentativeUpdated),
                when(CompanyRepresentativeRemoved.class).apply(companyRepresentativeDelegate::handleCompanyRepresentativeRemoved),
                when(CaseMarkersUpdated.class).apply(prosecutionCaseDelegate::handleCaseMarkersUpdated),
                when(CpsProsecutorUpdated.class).apply(prosecutionCaseDelegate::handleProsecutorUpdated),
                when(DefendantLegalAidStatusUpdatedForHearing.class).apply(prosecutionCaseDelegate::onDefendantLegalaidStatusTobeUpdatedForHearing),
                when(CaseDefendantsUpdatedForHearing.class).apply(prosecutionCaseDelegate::onCaseDefendantUpdatedForHearing),
                when(CasesUpdatedAfterCaseRemovedFromGroupCases.class).apply(prosecutionCaseDelegate::onCasesUpdatedAfterCaseRemovedFromGroupCases),
                when(AddCaseDefendantsForHearing.class).apply(prosecutionCaseDelegate::onCaseDefendantsAddedForHearing),
                when(HearingEventVacatedTrialCleared.class).apply(hearingEventVacatedTrialCleared -> hearingDelegate.handleVacatedTrialCleared()),
                when(TargetRemoved.class).apply(targetRemoved -> hearingDelegate.handleTargetRemoved(targetRemoved.getTargetId())),
                when(PendingNowsRequested.class).apply(nowDelegate::handlePendingNowsRequested),
                when(MasterDefendantIdAdded.class).apply(masterDefendantIdAdded ->
                        hearingDelegate.handleMasterDefendantIdAdded(
                                masterDefendantIdAdded.getProsecutionCaseId(),
                                masterDefendantIdAdded.getDefendantId(),
                                masterDefendantIdAdded.getMasterDefendantId())),
                when(HearingDaysWithoutCourtCentreCorrected.class).apply(hearingDelegate::handleHearingDaysWithoutCourtCentreCorrected),
                when(HearingMarkedAsDuplicate.class).apply(duplicate -> hearingDelegate.handleHearingMarkedAsDuplicate()),
                when(DefendantsInYouthCourtUpdated.class).apply(e -> this.momento.getHearing().setYouthCourtDefendantIds(e.getYouthCourtDefendantIds())),
                when(HearingAmended.class).apply(x -> {
                    this.amendingSharedHearingUserId = x.getUserId();
                    this.hearingState = x.getNewHearingState();
                }),
                when(ResultAmendmentsCancelled.class).apply(x -> {
                    this.hearingState = SHARED;
                    this.momento.getTransientTargets().clear();
                }),
                when(ResultAmendmentsCancelledV2.class).apply(x -> {
                    this.hearingState = SHARED;
                    this.momento.getTransientTargets().clear();
                    resetResultVersion(x.getHearingDay());
                }),
                when(ResultAmendmentsValidated.class).apply(x -> {
                    this.hearingState = VALIDATED;
                }),
                when(ResultAmendmentsRejected.class).apply(x -> {
                    this.hearingState = SHARED;
                    this.momento.getTransientTargets().clear();
                }),
                when(ResultAmendmentsRejectedV2.class).apply(x -> {
                    this.hearingState = SHARED;
                    this.momento.getTransientTargets().clear();
                    resetResultVersion(x.getHearingDay());
                }),
                when(ApprovalRequestedV2.class).apply(e -> {
                    this.hearingState = APPROVAL_REQUESTED;
                }),
                when(HearingDeleted.class).apply(deleted -> hearingDelegate.handleHearingDeleted()),
                when(CourtApplicationHearingDeleted.class).apply(deleted -> hearingDelegate.handleHearingDeleted()),
                when(HearingUnallocated.class).apply(hearingDelegate::handleHearingUnallocated),
                when(NextHearingStartDateRecorded.class).apply(hearingDelegate::handleNextHearingStartDateRecorded),
                when(EarliestNextHearingDateCleared.class).apply(cleared -> hearingDelegate.handleEarliestNextHearingDateCleared()),
                when(OffencesRemovedFromExistingHearing.class).apply(offenceDelegate::handleOffencesRemovedFromExistingHearing),
                when(ExistingHearingUpdated.class).apply(offenceDelegate::handleExistingHearingUpdated),
                when(CustodyTimeLimitClockStopped.class).apply(offenceDelegate::handleCustodyTimeLimitClockStopped),
                when(CustodyTimeLimitExtended.class).apply(offenceDelegate::handleCustodyTimeLimitExtended),
                when(DefendantsWelshInformationRecorded.class).apply(this::handleDefendantsWelshTranslation),
                when(HearingBreachApplicationsAdded.class).apply(this::handleBreachApplicationsAdded),
                when(HearingBreachApplicationsToBeAddedReceived.class).apply(this::handleBreachApplicationsToBeAddedReceived),
                when(ApplicationFinalisedOnTargetUpdated.class).apply(resultsSharedDelegate::handleApplicationFinalisedOnTargetUpdated),
                when(HearingDayCustodialEstablishmentRecorded.class).apply(this::handleHearingDayCustodialEstablishmentRecorded),
                otherwiseDoNothing()
        );

    }

    private Set<UUID> getOffenceIdList(final JsonObject draftResultJson) {
        if (nonNull(draftResultJson) && draftResultJson.containsKey(RESULT_LINES)
                && draftResultJson.get(RESULT_LINES) instanceof JsonArray) {
            return draftResultJson.getJsonArray(RESULT_LINES).stream()
                    .map(jsonValue -> (JsonObject) jsonValue)
                    .filter(resultLineJson -> resultLineJson.containsKey(OFFENCE_ID))
                    .map(resultLineJson -> fromString(resultLineJson.getString(OFFENCE_ID)))
                    .collect(Collectors.toSet());
        }

        return Set.of();
    }

    @SuppressWarnings("squid:S1172")
    private void handleBreachApplicationsAdded(final HearingBreachApplicationsAdded hearingBreachApplicationsAdded) {
        this.momento.setBreachApplicationsToBeAdded(null);
    }

    private void updateSharedOffencesByHearingDay(final LocalDate hearingDay, final List<Target2> targets) {
        if (nonNull(targets) && !targets.isEmpty()) {
            final Set<UUID> sharedOffences = targets.stream()
                    .filter(target -> nonNull(target.getOffenceId()))
                    .filter(target -> isNotEmpty(target.getResultLines()))
                    .flatMap(target -> target.getResultLines().stream())
                    .map(ResultLine2::getOffenceId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            if (!sharedOffences.isEmpty()) {
                if (hearingDaySharedOffencesMap.containsKey(hearingDay)) {
                    hearingDaySharedOffencesMap.get(hearingDay).addAll(sharedOffences);
                } else {
                    hearingDaySharedOffencesMap.put(hearingDay, sharedOffences);
                }
            }
        }
    }

    private void updateSharedApplicationsByHearingDay(final LocalDate hearingDay, final List<Target2> targets) {
        if (nonNull(targets) && !targets.isEmpty()) {
            final Set<UUID> sharedApplications = targets.stream()
                    .filter(target -> nonNull(target.getApplicationId()))
                    .filter(target -> isNotEmpty(target.getResultLines()))
                    .flatMap(target -> target.getResultLines().stream())
                    .filter(rl -> isNull(rl.getOffenceId()) && nonNull(rl.getApplicationId()))
                    .map(ResultLine2::getApplicationId)
                    .collect(Collectors.toSet());
            if(!sharedApplications.isEmpty()) {
                if (hearingDaySharedApplicationsMap.containsKey(hearingDay)) {
                    hearingDaySharedApplicationsMap.get(hearingDay).addAll(sharedApplications);
                } else {
                    hearingDaySharedApplicationsMap.put(hearingDay, sharedApplications);
                }
            }
        }
    }

    private void handleBreachApplicationsToBeAddedReceived(final HearingBreachApplicationsToBeAddedReceived hearingBreachApplicationsToBeAddedReceived) {
        this.momento.setBreachApplicationsToBeAdded(hearingBreachApplicationsToBeAddedReceived.getCourtApplications());
    }

    public Stream<Object> addProsecutionCounsel(final ProsecutionCounsel prosecutionCounsel, final UUID hearingId) {
        return apply(prosecutionCounselDelegate.addProsecutionCounsel(prosecutionCounsel, hearingId, hasHearingEnded()));
    }

    public Stream<Object> removeProsecutionCounsel(final UUID id, final UUID hearingId) {
        return apply(prosecutionCounselDelegate.removeProsecutionCounsel(id, hearingId, hasHearingEnded()));
    }

    public Stream<Object> updateProsecutionCounsel(final ProsecutionCounsel prosecutionCounsel, final UUID hearingId) {
        return apply(prosecutionCounselDelegate.updateProsecutionCounsel(prosecutionCounsel, hearingId, hasHearingEnded()));
    }

    public Stream<Object> updateProsecutionCounsel(final UUID hearingId, final ProsecutionCounsel prosecutionCounsel,
                                                   final ProsecutionCase removedCase, final ProsecutionCase newGroupMaster) {
        final ProsecutionCounsel updated = ProsecutionCounsel.prosecutionCounsel()
                .withValuesFrom(prosecutionCounsel)
                .withProsecutionCases(getUpdatedProsecutionCases(prosecutionCounsel.getProsecutionCases(), removedCase, newGroupMaster))
                .build();
        return apply(prosecutionCounselDelegate.updateProsecutionCounsel(updated, hearingId, hasHearingEnded()));
    }

    private List<UUID> getUpdatedProsecutionCases(final List<UUID> prosecutionCases, final ProsecutionCase removedCase, final ProsecutionCase newGroupMaster) {
        final List<UUID> updatedProsecutionCases = new ArrayList<>(prosecutionCases);

        if (nonNull(removedCase) && !updatedProsecutionCases.contains(removedCase.getId())) {
            updatedProsecutionCases.add(removedCase.getId());
        }

        if (nonNull(newGroupMaster) && !updatedProsecutionCases.contains(newGroupMaster.getId())) {
            updatedProsecutionCases.add(newGroupMaster.getId());
        }

        return updatedProsecutionCases;
    }

    public Stream<Object> addDefenceCounsel(final DefenceCounsel defenceCounsel, final UUID hearingId) {
        return apply(defenceCounselDelegate.addDefenceCounsel(defenceCounsel, hearingId, hasHearingEnded()));
    }

    public Stream<Object> removeDefenceCounsel(final UUID id, final UUID hearingId) {
        return apply(defenceCounselDelegate.removeDefenceCounsel(id, hearingId, hasHearingEnded()));
    }


    public Stream<Object> updateDefenceCounsel(final DefenceCounsel defenceCounsel, final UUID hearingId) {
        return apply(defenceCounselDelegate.updateDefenceCounsel(defenceCounsel, hearingId, hasHearingEnded()));
    }


    public Stream<Object> initiate(final Hearing hearing) {
        if (hearing.getHasSharedResults() == null) {
            hearing.setHasSharedResults(false);
        }

        final List<UUID> underAgeDefendantIds = findUnderAgeDefendantIds(hearing);

        if (underAgeDefendantIds.isEmpty()) {
            return apply(this.hearingDelegate.initiate(hearing));
        }

        return apply(Stream.concat(
                this.hearingDelegate.initiate(hearing),
                Stream.of(CourtListRestricted.courtListRestricted()
                        .withHearingId(hearing.getId())
                        .withDefendantIds(underAgeDefendantIds)
                        .withRestrictCourtList(true)
                        .build())));
    }

    public Stream<Object> extend(final UUID hearingId, final List<HearingDay> hearingDays, final CourtCentre courtCentre, final JurisdictionType jurisdictionType,
                                 final CourtApplication courtApplication, final List<ProsecutionCase> prosecutionCases, final List<UUID> shadowListedOffences) {
        if (momento.isDeletedOrDuplicated()){
            return warnEventIgnored(hearingId, "extend");
        }

        return apply(this.hearingDelegate.extend(hearingId, hearingDays, courtCentre, jurisdictionType, courtApplication, prosecutionCases, shadowListedOffences));
    }


    public Stream<Object> updateExistingHearing(final UUID hearingId, final List<ProsecutionCase> prosecutionCases, final List<UUID> shadowListedOffences) {
        if(this.momento.isDeletedOrDuplicated()){
            return warnEventIgnored(hearingId, "updateExistingHearing");
        }
        if (isNull(momento.getHearing()) ) {
            return Stream.of(hearingDelegate.generateHearingIgnoredMessage("Ignoring 'unAllocateHearing / deleted / marked as duplicate' event as hearing not found", hearingId));
        }
        return apply(Stream.of(new ExistingHearingUpdated(hearingId, prosecutionCases, shadowListedOffences)));
    }

    /**
     * Marks a hearing as duplicate. Will not mark a hearing that has results as duplicate unless
     * the overwrite flag has been provided.
     *
     * @param hearingId            - the id of the hearing to be marked as duplicate.
     * @param overwriteWithResults - if TRUE then mark as duplicate, even if the hearing has
     *                             results.
     * @param reason               - the reason for marking as duplicate or removing.
     * @return mark as duplicate event, or no events.
     */
    public Stream<Object> markAsDuplicate(final UUID hearingId, final boolean overwriteWithResults, final String reason) {
        if (resultsSharedDelegate.hasResultsShared() && !overwriteWithResults) {
            return Stream.empty();
        } else {
            return apply(this.hearingDelegate.markAsDuplicate(hearingId, reason));
        }
    }

    public Stream<Object> updatePlea(final UUID hearingId, final PleaModel plea, final Set<String> guiltyPleaTypes) {
        return apply(pleaDelegate.updatePlea(hearingId, plea, guiltyPleaTypes));
    }

    public Stream<Object> inheritPlea(final UUID hearingId, final Plea plea, final Set<String> guiltyPleaTypes) {
        if (this.momento.isDeletedOrDuplicated() || SHARED == this.hearingState || checkIfHearingDateHasPassedPleaDate(plea.getPleaDate())) {
            return warnEventIgnored(hearingId, "inheritPlea");
        }

        return apply(this.pleaDelegate.inheritPlea(hearingId, plea, guiltyPleaTypes));
    }

    public Stream<Object> updateHearingWithIndicatedPlea(final UUID hearingId, final IndicatedPlea indicatedPlea) {
        if (this.momento.isDeletedOrDuplicated() || SHARED == this.hearingState || checkIfHearingDateHasPassedPleaDate(indicatedPlea.getIndicatedPleaDate())) {
            return warnEventIgnored(hearingId, "inheritPlea");
        }
        return apply(this.pleaDelegate.indicatedPlea(hearingId, indicatedPlea));
    }

    public Stream<Object> logHearingEvent(final UUID hearingId, final UUID hearingEventDefinitionId, final Boolean alterable, final UUID defenceCounselId, final HearingEvent hearingEvent, final List<UUID> hearingTypeIds, final UUID userId) {
        return logHearingEvent(hearingId, hearingEventDefinitionId, alterable, defenceCounselId, hearingEvent, hearingTypeIds, userId, null);
    }

    public Stream<Object> logHearingEvent(final UUID hearingId, final UUID hearingEventDefinitionId, final Boolean alterable, final UUID defenceCounselId, final HearingEvent hearingEvent, final List<UUID> hearingTypeIds, final UUID userId, final uk.gov.moj.cpp.hearing.domain.CourtCentre suppliedCourtCentre) {
        if (this.momento.isDeletedOrDuplicated()) {
            return warnEventIgnored(hearingId, "logHearingEvent");
        }

        return apply(Stream.concat(this.hearingEventDelegate.logHearingEvent(hearingId, hearingEventDefinitionId, alterable, defenceCounselId, hearingEvent, userId, suppliedCourtCentre),
                CustodyTimeLimitUtil.stopCTLExpiryForTrialHearingUser(this.momento, hearingEvent, hearingTypeIds)));
    }

    public Stream<Object> updateHearingEvents(final UUID hearingId, final List<uk.gov.moj.cpp.hearing.command.updateEvent.HearingEvent> hearingEvents) {
        return this.apply(this.hearingEventDelegate.updateHearingEvents(hearingId, hearingEvents));
    }

    public Stream<Object> correctHearingEvent(final UUID latestHearingEventId, final UUID hearingId, final UUID hearingEventDefinitionId, final Boolean alterable, final UUID defenceCounselId, final HearingEvent hearingEvent, final UUID userId) {
        return correctHearingEvent(latestHearingEventId, hearingId, hearingEventDefinitionId, alterable, defenceCounselId, hearingEvent, userId, null);
    }

    public Stream<Object> correctHearingEvent(final UUID latestHearingEventId, final UUID hearingId, final UUID hearingEventDefinitionId, final Boolean alterable, final UUID defenceCounselId, final HearingEvent hearingEvent, final UUID userId, final uk.gov.moj.cpp.hearing.domain.CourtCentre suppliedCourtCentre) {
        return apply(this.hearingEventDelegate.correctHearingEvent(latestHearingEventId, hearingId, hearingEventDefinitionId, alterable, defenceCounselId, hearingEvent, userId, suppliedCourtCentre));
    }

    public Optional<HearingDay> findHearingDayFor(final ZonedDateTime eventTime) {
        return this.hearingEventDelegate.findHearingDayFor(eventTime);
    }

    public Stream<Object> deleteCourtApplicationHearing(final UUID hearingId) {
        if(momento.isDeletedOrDuplicated() || this.momento.getHearing() == null){
            return warnEventIgnored(hearingId, "deleteCourtApplicationHearing");
        }
        return apply(Stream.of(CourtApplicationHearingDeleted.courtApplicationHearingDeleted()
                .withHearingId(hearingId)
                .build()
        ));
    }


    public Stream<Object> updateHearingDetails(final UUID id,
                                               final HearingType type,
                                               final CourtCentre courtCentre,
                                               final JurisdictionType jurisdictionType,
                                               final String reportingRestrictionReason,
                                               final HearingLanguage hearingLanguage,
                                               final List<HearingDay> hearingDays,
                                               final List<JudicialRole> judiciary) {
        return apply(this.hearingDelegate.updateHearingDetails(id, type, courtCentre, jurisdictionType, reportingRestrictionReason, hearingLanguage, hearingDays, judiciary));
    }

    public Stream<Object> updateHearingVacateTrialDetails(final UUID hearingId,
                                                          final Boolean isVacated,
                                                          final UUID vacatedTrialReasonId) {

        if (this.momento.getHearing() == null) {
            return Stream.of(hearingDelegate.generateHearingIgnoredMessage("Ignoring 'updateHearingVacateTrialDetails' event as hearing not found", hearingId));
        }
        return apply(this.hearingDelegate.updateHearingVacateTrialDetails(hearingId, isVacated, vacatedTrialReasonId));
    }

    public Stream<Object> clearVacatedTrial(final UUID id) {
        return apply(this.hearingDelegate.clearVacatedTrial(id));
    }

    public Stream<Object> updateVerdict(final UUID hearingId, final Verdict verdict, final Set<String> guiltyPleaTypes) {
        return apply(this.verdictDelegate.updateVerdict(hearingId, verdict, guiltyPleaTypes));
    }

    public Stream<Object> shareResults(final UUID hearingId, final DelegatedPowers courtClerk, final ZonedDateTime sharedTime, final List<SharedResultsCommandResultLine> resultLines, final HearingState newHearingState, final YouthCourt youthCourt) {
        if (
                (asList(HearingState.SHARED_AMEND_LOCKED_ADMIN_ERROR, HearingState.SHARED_AMEND_LOCKED_USER_ERROR, APPROVAL_REQUESTED).contains(this.hearingState))
                        || (INITIALISED == newHearingState && SHARED == this.hearingState)
        ) {

            return Stream.of(new ShareResultsFailed.Builder()
                    .withHearingId(hearingId)
                    .withAmendedByUserId(this.amendingSharedHearingUserId)
                    .withHearingState(this.hearingState).build());
        }
        return apply(resultsSharedDelegate.shareResults(hearingId, courtClerk, sharedTime, resultLines, this.defendantDelegate.getDefendantDetailsChanged(), youthCourt));
    }

    /**
     * This method has been introduced to be used as part of the BDF run and solely for that purpose.
     * @param hearingId
     * @return
     */
    public Stream<Object> replicateSharedResultsForHearing(final UUID hearingId) {
        if (!asList(SHARED_AMEND_LOCKED_ADMIN_ERROR, SHARED,  SHARED_AMEND_LOCKED_USER_ERROR, APPROVAL_REQUESTED, VALIDATED).contains(this.hearingState)) {

            return apply(Stream.of(new ReplicationOfShareResultsFailed.Builder()
                    .withHearingId(hearingId)
                    .withHearingState(this.hearingState).build()));
        }
       return  apply(this.momento.getMultiDaySavedTargets().entrySet().stream().map(e -> createReplicatedResults(e.getKey(), e.getValue())).flatMap(event -> Stream.of(event)));
    }


    private ReplicateResultsSharedV3 createReplicatedResults(final LocalDate hearingDay, final Map<UUID, Target2> targetList) {
        return ReplicateResultsSharedV3.builder().withHearingDay(hearingDay)
                .withTargets(new ArrayList<>(targetList.values()))
                .withHearingId(this.getHearing().getId())
                .build();

    }

    public Stream<Object> shareResultsV2(final UUID hearingId, final DelegatedPowers courtClerk, final ZonedDateTime sharedTime, final List<SharedResultsCommandResultLineV2> resultLines, final LocalDate hearingDay) {
        return apply(resultsSharedDelegate.shareResultsV2(hearingId, courtClerk, sharedTime, resultLines, this.defendantDelegate.getDefendantDetailsChanged(), hearingDay));
    }

    public Stream<Object> shareResultForDay(final UUID hearingId, final DelegatedPowers courtClerk, final ZonedDateTime sharedTime, final List<SharedResultsCommandResultLineV2> resultLines,
                                            final List<CourtApplication> additionalApplications, final HearingState newHearingState, final YouthCourt youthCourt, final LocalDate hearingDay, final UUID userId, final Integer version) {

        if (HEARING_STATES_SHARE_NOT_ALLOWED.contains(this.hearingState)
                || (INITIALISED == newHearingState && SHARED == this.hearingState)) {

            if (Boolean.TRUE.equals(isMultiDayHearing)) {
                return Stream.of(new ShareResultsFailed.Builder()
                        .withHearingId(hearingId)
                        .withAmendedByUserId(this.amendingSharedHearingUserId)
                        .withHearingState(this.hearingState).build());
            }

            return apply(resultsSharedDelegate.manageResultsFailed(hearingId, this.hearingState, SHARE_NOT_PERMITTED.toError(String.format("Share results not permitted! Hearing is in %s state", this.hearingState)),
                    hearingDay, userId, version, this.amendingSharedHearingUserId, this.amendedResultHearingDayVersionMap.get(hearingDay)));
        }

        //Share results permitted for a hearingDay until all the target for that day are not 'SHARED'.
        //Share results not permitted when all targets (offenceId/applicationId) are shared.
        if (SHARED == this.hearingState && hasAllTargetsShared(hearingDay, resultLines)) {
            return apply(resultsSharedDelegate.manageResultsFailed(hearingId, this.hearingState,
                    SHARE_NOT_PERMITTED_ALL_TARGETS_SHARED.toError(String.format(SHARE_RESULTS_NOT_PERMITTED_ALL_THE_TARGETS_ALREADY_SHARED_FOR_THE_HEARING_DAY_S, hearingDay)),
                    hearingDay, userId, version, this.amendingSharedHearingUserId, this.amendedResultHearingDayVersionMap.get(hearingDay)));
        }

        if (isResultVersionMismatch(hearingDay, version)) {
            return apply(resultsSharedDelegate.manageResultsFailed(hearingId, this.hearingState, VERSION_MISMATCH.toError(String.format("Share results failed for version: %s, lastUpdatedVersion: %s", version, this.amendedResultHearingDayVersionMap.get(hearingDay))),
                    hearingDay, userId, version, this.amendingSharedHearingUserId, this.amendedResultHearingDayVersionMap.get(hearingDay)));
        }

        return apply(resultsSharedDelegate.shareResultForDay(hearingId, courtClerk, sharedTime, resultLines, additionalApplications, this.defendantDelegate.getDefendantDetailsChanged(), youthCourt, hearingDay, version));
    }

    private boolean isResultVersionMismatch(final LocalDate hearingDay, final Integer version) {
        return nonNull(version) && nonNull(this.amendedResultHearingDayVersionMap.get(hearingDay))
                && !this.amendedResultHearingDayVersionMap.get(hearingDay).equals(version);
    }

    private boolean hasAllTargetsShared(final LocalDate hearingDay, final List<SharedResultsCommandResultLineV2> resultLines) {
        return HearingTargetsShared.hasAllTargetsShared(hearingDay, resultLines, unmodifiableMap(hearingDaySharedOffencesMap),
                unmodifiableMap(hearingDaySharedApplicationsMap));
    }

    private boolean hasAllTargetsShared(final LocalDate hearingDay, final Map<UUID, JsonObject> resultLines) {
        return HearingTargetsShared.hasAllTargetsShared(hearingDay, resultLines, unmodifiableSet(offencesSavedAsDraft),
                unmodifiableMap(hearingDaySharedOffencesMap), unmodifiableMap(hearingDaySharedApplicationsMap));
    }

    public Stream<Object> saveAllDraftResults(final List<Target> targets, final UUID userId) {

        final List<Object> appliedTargetEvent = targets.stream().map(x -> saveDraftResults(userId, x))
                .map(s -> s.collect(Collectors.toList())).flatMap(x -> x.stream()).collect(Collectors.toList());
        final Optional failure = appliedTargetEvent.stream().filter(x -> isFailure(x)).findFirst();
        if (failure.isPresent() && isFailure(failure.get())) {
            return Stream.of(failure.get());
        } else {
            appliedTargetEvent.add(new MultipleDraftResultsSaved(targets.size()));
            return appliedTargetEvent.stream();
        }
    }

    private boolean isFailure(final Object o) {
        return o instanceof SaveDraftResultFailed || o instanceof HearingLocked || o instanceof HearingLockedByOtherUser;
    }

    public Stream<Object> cancelAmendmentsSincePreviousShare(final UUID hearingId, final UUID userId, final boolean resetHearing, final LocalDate hearingDay) {
        if (resetHearing) {
            return apply(Stream.of(new ResultAmendmentsCancelledV2(hearingId, hearingDay, userId, new ArrayList<>(this.momento.getSharedTargets().values()), this.momento.getLastSharedTime())));
        }
        if (isSameUserWhoIsAmendingSharedHearing(userId) && isSharedHearingBeingAmended()) {
            //TO add the last Shared aggregates.
            return apply(Stream.of(new ResultAmendmentsCancelledV2(hearingId, hearingDay, userId, new ArrayList<>(this.momento.getSharedTargets().values()), this.momento.getLastSharedTime())));
        }
        final String reason = isSameUserWhoIsAmendingSharedHearing(userId) ? String.format("Same user %s trying to cancel", userId) : String.format(HEARING_STATE_STR, this.hearingState);
        return apply(resultsSharedDelegate.manageResultsFailed(hearingId, this.hearingState, CANCEL_AMENDMENTS_NOT_PERMITTED.toError(String.format("Cancel amendments not permitted! %s", reason)),
                hearingDay, userId, this.amendingSharedHearingUserId, this.amendedResultHearingDayVersionMap.get(hearingDay)));
    }

    public Stream<Object> unlockHearing(final UUID hearingId, final LocalDate hearingDay, final UUID userId) {
        if (!isSameUserWhoIsAmendingSharedHearing(userId) && isSharedHearingBeingAmended()) {

            final Stream.Builder<Object> streamBuilder = Stream.builder();
            streamBuilder.add(HearingUnlocked.hearingUnlockedBuilder()
                    .withHearingId(hearingId)
                    .withUserId(userId)
                    .build());

            streamBuilder.add(new ResultAmendmentsCancelledV2(hearingId, hearingDay, userId, new ArrayList<>(this.momento.getSharedTargets().values()), this.momento.getLastSharedTime()));
            return apply(streamBuilder.build());

        } else {
            final String reason = isSameUserWhoIsAmendingSharedHearing(userId) ? String.format("Same user %s trying to unlock", userId) : String.format(HEARING_STATE_STR, this.hearingState);
            return apply(resultsSharedDelegate.manageResultsFailed(hearingId, this.hearingState, UNLOCK_HEARING_NOT_PERMITTED.toError(String.format("Unlock hearing not permitted! %s", reason)),
                    hearingDay, userId, this.amendingSharedHearingUserId, this.amendedResultHearingDayVersionMap.get(hearingDay)));
        }
    }

    public Stream<Object> receiveBreachApplicationToBeAdded(final List<UUID> breachApplicationsList) {
             final Stream.Builder<Object> streamBuilder = Stream.builder();
            if(this.momento.getHearing().getCourtApplications() != null) {
                final List<UUID> applicationsAlreadyPartOfHearing = this.momento.getHearing().getCourtApplications().stream().map(ap -> ap.getId()).collect(toList());
                final boolean allApplicationsReceived =  breachApplicationsList.stream().allMatch(ba -> applicationsAlreadyPartOfHearing.contains(ba));
                if(allApplicationsReceived) {
                    final List<CourtApplication> breachApplicationsAdded = this.momento.getHearing().getCourtApplications().stream().filter(x -> breachApplicationsList.contains(x.getId())).collect(toList());
                    streamBuilder.add(new HearingBreachApplicationsAdded(breachApplicationsAdded));
                }
            }
            streamBuilder.add(new HearingBreachApplicationsToBeAddedReceived(breachApplicationsList));
            return apply(streamBuilder.build());
    }

    private boolean isSharedHearingBeingAmended() {
        return (SHARED_AMEND_LOCKED_ADMIN_ERROR == hearingState) || (SHARED_AMEND_LOCKED_USER_ERROR == hearingState);
    }

    private boolean isSameUserWhoIsAmendingSharedHearing(final UUID userId) {
        return amendingSharedHearingUserId != null && amendingSharedHearingUserId.equals(userId);
    }


    public Stream<Object> saveDraftResults(final UUID userId, final Target target) {


        if ((VALIDATED.equals(this.hearingState) && isSameUserWhoIsAmendingSharedHearing(userId)) || APPROVAL_REQUESTED.equals(this.hearingState)) {
            return apply(resultsSharedDelegate.hearingLocked(target.getHearingId()));
        }

        if (isSharedHearingBeingAmended() && !isSameUserWhoIsAmendingSharedHearing(userId)) {
            return apply(resultsSharedDelegate.hearingLockedByOtherUser(target.getHearingId()));
        }


        this.amendingSharedHearingUserId = userId;
        final HearingState newHearingState = getHearingState(target.getReasonsList());

        final LocalDate hearingDay = this.momento.getHearing().getHearingDays().stream()
                .findFirst()
                .orElseThrow(() -> new RuntimeException("Hearing Day is not present"))
                .getSittingDay()
                .toLocalDate();

        final Target targetForEvent = Target
                .target()
                .withShadowListed(target.getShadowListed())
                .withApplicationId(target.getApplicationId())
                .withReasonsList(target.getReasonsList())
                .withDefendantId(target.getDefendantId())
                .withDraftResult(target.getDraftResult())
                .withHearingId(target.getHearingId())
                .withOffenceId(target.getOffenceId())
                .withResultLines(target.getResultLines())
                .withTargetId(target.getTargetId())
                .withHearingDay(hearingDay)
                .build();

        // Fix to ensure that no extra target IDs are created for the same combination of offence and defendant.
        // The aggregate ensures that any extra target ID for the same combination of offence / defendant is rejected and not processed
        if (isTargetValid(momento, target, hearingDay)) {
            return apply(resultsSharedDelegate.saveDraftResult(targetForEvent, newHearingState, userId));
        }
        return apply(resultsSharedDelegate.rejectSaveDraftResult(targetForEvent));
    }

    public Stream<Object> updateApplicationFinalisedOnTarget(final UUID targetId, final UUID hearingId, final LocalDate hearingDay, final boolean applicationFinalised) {
        return apply(resultsSharedDelegate.updateApplicationFinalisedOnTarget(targetId, hearingId, hearingDay, applicationFinalised));
    }

    public Stream<Object> saveDraftResultV2(final UUID userId, final JsonObject draftResult, final UUID hearingId, final LocalDate hearingDay,
                                            final Integer version, final Map<UUID, JsonObject> resultLines, final Boolean isResetResults) {
        if (isNotAValidVersion(hearingDay, version)) {
            return apply(resultsSharedDelegate.manageResultsFailed(hearingId, this.hearingState, VERSION_OFF_SEQUENCE.toError(String.format("Save draft results failed for version: %s, lastUpdatedVersion: %s", version, this.amendedResultHearingDayVersionMap.get(hearingDay))),
                    hearingDay, userId, version, this.amendingSharedHearingUserId, this.amendedResultHearingDayVersionMap.get(hearingDay)));
        }

        if ((VALIDATED.equals(this.hearingState) && isSameUserWhoIsAmendingSharedHearing(userId))
                || APPROVAL_REQUESTED.equals(this.hearingState)) {
            return apply(resultsSharedDelegate.manageResultsFailed(hearingId, this.hearingState, SAVE_RESULTS_NOT_PERMITTED.toError(String.format("Save results not permitted! Hearing is in %s state", this.hearingState)),
                    hearingDay, userId, version, this.amendingSharedHearingUserId, this.amendedResultHearingDayVersionMap.get(hearingDay)));
        }

        final boolean isNotResetDraftResultsRequest = isNull(isResetResults) || Boolean.FALSE.equals(isResetResults);
        if (isNotResetDraftResultsRequest && SHARED.equals(this.hearingState) && hasAllTargetsShared(hearingDay, resultLines)) {
            return apply(resultsSharedDelegate.manageResultsFailed(hearingId, this.hearingState,
                    SAVE_RESULTS_NOT_PERMITTED.toError(String.format("Save draft results not permitted! all the targets shared for the hearingDay %s and Hearing is in %s state", hearingDay, this.hearingState)),
                    hearingDay, userId, version, this.amendingSharedHearingUserId, this.amendedResultHearingDayVersionMap.get(hearingDay)));
        }

        if (isSharedHearingBeingAmended() && !isSameUserWhoIsAmendingSharedHearing(userId)) {
            return apply(resultsSharedDelegate.manageResultsFailed(hearingId, this.hearingState, HEARING_LOCKED.toError(String.format("Save results not permitted! Hearing locked by different user %s", this.amendingSharedHearingUserId)),
                    hearingDay, userId, version, this.amendingSharedHearingUserId, this.amendedResultHearingDayVersionMap.get(hearingDay)));
        }

        final List<String> droppedBookingIds = bookingReferencesDroppedBy(hearingDay, bookingReferencesIn(draftResult));
        return apply(Stream.concat(
                resultsSharedDelegate.saveDraftResultV2(hearingId, hearingDay, draftResult, userId, version),
                releaseDroppedBookings(hearingId, droppedBookingIds)));
    }

    private boolean isNotAValidVersion(final LocalDate hearingDay, final Integer version) {
        return nonNull(version) && nonNull(this.amendedResultHearingDayVersionMap.get(hearingDay)) && this.amendedResultHearingDayVersionMap.get(hearingDay) + 1 != version;
    }

    public Stream<Object> deleteDraftResultV2(final UUID userId, final UUID hearingId, LocalDate hearingDay) {

        if (!INITIALISED.equals(this.hearingState)) {
            final List<String> droppedBookingIds = bookingReferencesDroppedBy(hearingDay, emptySet());
            return apply(Stream.concat(
                    resultsSharedDelegate.deleteDraftResultV2(hearingId, hearingDay, userId),
                    releaseDroppedBookings(hearingId, droppedBookingIds)));
        } else {
            return apply(resultsSharedDelegate.hearingLockedByOtherUser(hearingId));
        }
    }

    public Stream<Object> amendHearing(final UUID hearingId, final UUID userId, final HearingState newHearingState) {

        if (isHearingBeingAmended() && nonNull(amendingSharedHearingUserId) && !amendingSharedHearingUserId.equals(userId)) {
            //when hearingState already amend_locked, then user trying to acquire the lock must be same user who already has the lock
            //raise error event will ensure lock is intact
            return apply(resultsSharedDelegate.manageResultsFailed(hearingId, this.hearingState,
                    HEARING_LOCKED.toError(String.format("Amend results not permitted! Hearing locked by different user %s", this.amendingSharedHearingUserId)),
                    userId, this.amendingSharedHearingUserId));
        }

        if (VALIDATED.equals(this.hearingState) || APPROVAL_REQUESTED.equals(this.hearingState)) {
            return apply(resultsSharedDelegate.manageResultsFailed(hearingId, this.hearingState,
                    HEARING_LOCKED.toError(String.format("Amend results not permitted! Hearing is in %s state", this.hearingState)),
                    userId, this.amendingSharedHearingUserId));
        }

        if (SHARED_AMEND_LOCKED_ADMIN_ERROR.equals(newHearingState) || SHARED_AMEND_LOCKED_USER_ERROR.equals(newHearingState)) {
            return apply(resultsSharedDelegate.amendHearing(hearingId, userId, newHearingState));
        }

        return Stream.empty();
    }

    public Stream<Object> amendHearingSupport(final UUID hearingId, final UUID userId, final HearingState newHearingState) {

        if (SHARED_AMEND_LOCKED_ADMIN_ERROR.equals(newHearingState) || SHARED_AMEND_LOCKED_USER_ERROR.equals(newHearingState)) {
            return apply(resultsSharedDelegate.amendHearing(hearingId, userId, newHearingState));
        }

        return Stream.empty();
    }

    private boolean isHearingBeingAmended() {
        return SHARED_AMEND_LOCKED_ADMIN_ERROR == hearingState
                || SHARED_AMEND_LOCKED_USER_ERROR == hearingState;
    }

    @SuppressWarnings("squid:S3358")
    private HearingState getHearingState(final List<String> hearingStates) {
        if (this.hearingState != INITIALISED && this.hearingState != VALIDATED) {
            return hearingStates != null && (!hearingStates.isEmpty()) ? hearingStates.contains("ca8b8285-5fc7-3b36-aa78-ecdf5ac6dad0") ? SHARED_AMEND_LOCKED_ADMIN_ERROR : SHARED_AMEND_LOCKED_USER_ERROR : this.hearingState;
        }
        return this.hearingState;
    }

    private boolean isValidTarget(final Target target) {
        final boolean isDefendantPresent = nonNull(target.getDefendantId());
        final boolean isOffencePresent = nonNull(target.getOffenceId());
        final boolean isApplicationPresent = nonNull(target.getApplicationId());

        if (isDefendantPresent && isOffencePresent && isApplicationPresent) {
            return false;
        }

        return (isDefendantPresent && isOffencePresent) || (isApplicationPresent && !isDefendantPresent);
    }

    public Stream<Object> saveDraftResultForHearingDay(final UUID userId, final Target target) {
        return saveDraftResultForHearingDay(userId, target, target.getHearingDay());
    }

    public Stream<Object> saveMultipleDraftResultsForHearingDay(final List<Target> targets, final LocalDate hearingDay, final UUID userId) {

        final List<Object> appliedTargetEvent = targets.stream()
                .map(x -> saveDraftResultForHearingDay(userId, x, hearingDay))
                .map(s -> s.collect(toList()))
                .flatMap(Collection::stream)
                .collect(toList());

        final Optional<SaveDraftResultFailed> saveDraftResultFailed = appliedTargetEvent.stream()
                .filter(x -> x instanceof SaveDraftResultFailed)
                .map(s -> (SaveDraftResultFailed) s)
                .findFirst();

        if (saveDraftResultFailed.isPresent()) {
            return Stream.of(saveDraftResultFailed.get());
        } else {
            appliedTargetEvent.add(new MultipleDraftResultsSaved(targets.size()));
            return appliedTargetEvent.stream();
        }
    }

    public Stream<Object> updateResultLinesStatus(final UUID hearingId, final DelegatedPowers courtClerk, final ZonedDateTime lastSharedDateTime, final List<SharedResultLineId> sharedResultLines) {
        return apply(resultsSharedDelegate.updateResultLinesStatus(hearingId, courtClerk, lastSharedDateTime, sharedResultLines));
    }

    public Stream<Object> updateDaysResultLinesStatus(final UUID hearingId, final DelegatedPowers courtClerk, final ZonedDateTime lastSharedDateTime, final List<SharedResultLineId> sharedResultLines, final LocalDate hearingDay) {
        return apply(resultsSharedDelegate.updateDaysResultLinesStatus(hearingId, courtClerk, lastSharedDateTime, sharedResultLines, hearingDay));
    }

    public Stream<Object> updateDefendantDetails(final UUID hearingId, final Defendant defendant) {
        if (momento.isDeletedOrDuplicated()) {
            return warnEventIgnored(hearingId, "updateDefendantDetails");
        }

        final List<Object> updateEvents = this.defendantDelegate.updateDefendantDetails(hearingId, defendant)
                .collect(toList());

        if (updateEvents.isEmpty()) {
            return Stream.empty();
        }

        if (isUnderEighteenAtHearingDate(defendant)) {
            return apply(Stream.concat(
                    updateEvents.stream(),
                    Stream.of(CourtListRestricted.courtListRestricted()
                            .withHearingId(hearingId)
                            .withDefendantIds(List.of(defendant.getId()))
                            .withRestrictCourtList(true)
                            .build())));
        }

        return apply(updateEvents.stream());
    }

    public Stream<Object> addOffence(final UUID hearingId, final UUID defendantId, final UUID prosecutionCaseId, final Offence offence) {
        if (momento.isDeletedOrDuplicated()) {
            return warnEventIgnored(hearingId, "addOffence");
        }
        if (this.momento.getHearing() == null) {
            return Stream.of(hearingDelegate.generateHearingIgnoredMessage("Ignoring 'addOffence' event as hearing not found", hearingId));
        }

        return apply(this.offenceDelegate.addOffence(hearingId, defendantId, prosecutionCaseId, offence));
    }

    public Stream<Object> addOffenceV2(final UUID hearingId, final UUID defendantId, final UUID prosecutionCaseId, final List<Offence> offences) {
        if (momento.isDeletedOrDuplicated()) {
            return warnEventIgnored(hearingId, "addOffenceV2");
        }
        if (this.momento.getHearing() == null) {
            return Stream.of(hearingDelegate.generateHearingIgnoredMessage("Ignoring 'addOffence' event as hearing not found", hearingId));
        }

        return apply(this.offenceDelegate.addOffenceV2(hearingId, defendantId, prosecutionCaseId, offences));
    }

    public Stream<Object> updateOffence(final UUID hearingId, final UUID defendantId, final Offence offence) {
        if (momento.isDeletedOrDuplicated()) {
            return warnEventIgnored(hearingId, "updateOffence");
        }

        return apply(this.offenceDelegate.updateOffence(hearingId, defendantId, offence));
    }

    public Stream<Object> updateOffenceV2(final UUID hearingId, final UUID defendantId, final List<Offence> offences) {
        if (momento.isDeletedOrDuplicated()) {
            return warnEventIgnored(hearingId, "updateOffenceV2");
        }

        return apply(this.offenceDelegate.updateOffenceV2(hearingId, defendantId, offences));
    }

    public Stream<Object> deleteOffence(final UUID offenceId, final UUID hearingId) {
        return apply(this.offenceDelegate.deleteOffence(offenceId, hearingId));
    }

    public Stream<Object> deleteOffenceV2(final List<UUID> offenceIds, final UUID hearingId) {
        return apply(this.offenceDelegate.deleteOffenceV2(offenceIds, hearingId));
    }

    public Stream<Object> removeOffencesFromExistingHearing(final UUID hearingId, final List<UUID> offenceIds, final String source) {
        if (this.momento.getHearing() == null) {
            return Stream.of(hearingDelegate.generateHearingIgnoredMessage("Ignoring 'removeOffencesFromExistingHearing' event as hearing not found", hearingId));
        }

        return apply(this.offenceDelegate.removeOffencesFromAllocatedHearing(hearingId, offenceIds, source));
    }

    public Stream<Object> updateDefendantAttendance(final UUID hearingId, final UUID defendantId, final AttendanceDay attendanceDay) {
        return apply(this.defendantDelegate.updateDefendantAttendance(hearingId, defendantId, attendanceDay));
    }

    public Stream<Object> inheritVerdict(final UUID hearingId, final Verdict verdict, final Set<String> guiltyPleaTypes) {

        if (!HearingState.SHARED.equals(this.hearingState)) {
            return apply(this.verdictDelegate.inheritVerdict(hearingId, verdict, guiltyPleaTypes));
        }
        return Stream.empty();
    }


    public Stream<Object> addRespondentCounsel(final RespondentCounsel respondentCounsel, final UUID hearingId) {
        return apply(respondentCounselDelegate.addRespondentCounsel(respondentCounsel, hearingId));
    }

    public Stream<Object> removeRespondentCounsel(final UUID id, final UUID hearingId) {
        return apply(respondentCounselDelegate.removeRespondentCounsel(id, hearingId));
    }

    public Stream<Object> updateRespondentCounsel(final RespondentCounsel respondentCounsel, final UUID hearingId) {
        return apply(respondentCounselDelegate.updateRespondentCounsel(respondentCounsel, hearingId));
    }

    public Stream<Object> addApplicantCounsel(final ApplicantCounsel applicantCounsel, final UUID hearingId) {
        return apply(applicantCounselDelegate.addApplicantCounsel(applicantCounsel, hearingId));
    }

    public Stream<Object> removeApplicantCounsel(final UUID id, final UUID hearingId) {
        return apply(applicantCounselDelegate.removeApplicantCounsel(id, hearingId));
    }

    public Stream<Object> updateApplicantCounsel(final ApplicantCounsel applicantCounsel, final UUID hearingId) {
        return apply(applicantCounselDelegate.updateApplicantCounsel(applicantCounsel, hearingId));
    }

    public Stream<Object> addDefendant(final UUID hearingId, final uk.gov.justice.core.courts.Defendant defendant, final List<ListHearingRequest> listHearingRequests) {
        return apply(hearingDelegate.addDefendant(hearingId, defendant, listHearingRequests));
    }

    public Stream<Object> updateCourtApplication(final UUID hearingId, final uk.gov.justice.core.courts.CourtApplication courtApplication) {
        return hearingDelegate.updateCourtApplication(hearingId, courtApplication);
    }

    public Stream<Object> updateLaareferenceForApplication(final UUID hearingId, final UUID applicationId, final UUID subjectId, final UUID offenceId, final LaaReference laaReference) {
        if(momento.isDeletedOrDuplicated()){
            return warnEventIgnored(hearingId, "updateLaareferenceForApplication");
        }
        if (this.momento.getHearing() == null) {
            return Stream.of(hearingDelegate.generateHearingIgnoredMessage("Ignoring 'updateLaareferenceForApplication' event as hearing not found", hearingId));
        }
        return hearingDelegate.updateLaaReferenceForApplication(hearingId, applicationId, subjectId, offenceId, laaReference);
    }

    public Stream<Object> updateDefenceOrganisationForApplication(final UUID hearingId, final UUID applicationId, final UUID subjectId, final AssociatedDefenceOrganisation defenceOrganisation) {
        if(momento.isDeletedOrDuplicated()){
            return warnEventIgnored(hearingId, "updateDefenceOrganisationForApplication");
        }
        if (isNull(this.momento.getHearing())) {
            return Stream.of(hearingDelegate.generateHearingIgnoredMessage("Ignoring 'updateDefenceOrganisationForApplication' event as hearing not found", hearingId));
        }
        return hearingDelegate.updateDefenceOrganisationForApplication(hearingId, applicationId, subjectId, defenceOrganisation);
    }

    public Stream<Object> addInterpreterIntermediary(final UUID hearingId, final InterpreterIntermediary interpreterIntermediary) {
        return interpreterIntermediaryDelegate.addInterpreterIntermediary(hearingId, interpreterIntermediary);
    }

    public Stream<Object> removeInterpreterIntermediary(final UUID id, final UUID hearingId) {
        return interpreterIntermediaryDelegate.removeInterpreterIntermediary(id, hearingId);
    }

    public Stream<Object> updateInterpreterIntermediary(final UUID hearingId, final InterpreterIntermediary interpreterIntermediary) {
        return interpreterIntermediaryDelegate.updateInterpreterIntermediary(interpreterIntermediary, hearingId);
    }

    public Stream<Object> setTrialType(final HearingTrialType trialType) {
        return apply(this.hearingTrialTypeDelegate.setTrialType(trialType));
    }

    public Stream<Object> setTrialType(final HearingEffectiveTrial hearingEffectiveTrial) {
        return apply(this.hearingTrialTypeDelegate.setTrialType(hearingEffectiveTrial));
    }

    public Stream<Object> setTrialType(final HearingTrialVacated trialType) {
        return apply(this.hearingTrialTypeDelegate.setTrialType(trialType));
    }

    public Stream<Object> savePtphDetail(final PtphDetailSaved event) {
        if (this.momento.getHearing() == null) {
            return ptphDetailIgnored(SAVE_PTPH_DETAIL, HEARING_NOT_FOUND, event.getHearingId());
        }
        if (this.momento.isDeletedOrDuplicated()) {
            return ptphDetailIgnored(SAVE_PTPH_DETAIL, HEARING_DELETED_OR_DUPLICATE, event.getHearingId());
        }
        if (!this.hearingPtphDetailDelegate.isEligibleForPtphDetail(this.momento.getHearing())) {
            return ptphDetailIgnored(SAVE_PTPH_DETAIL, "hearing is not in the Crown Court", event.getHearingId());
        }
        if (this.momento.isPtphDetailFinalised()) {
            return ptphDetailIgnored(SAVE_PTPH_DETAIL,
                    "tier and list type are finalised and cannot be changed", event.getHearingId());
        }
        return apply(this.hearingPtphDetailDelegate.savePtphDetail(event));
    }

    public Stream<Object> finalisePtphDetail(final PtphDetailFinalised event) {
        if (this.momento.getHearing() == null) {
            return ptphDetailIgnored(FINALISE_PTPH_DETAIL, HEARING_NOT_FOUND, event.getHearingId());
        }
        if (this.momento.isDeletedOrDuplicated()) {
            return ptphDetailIgnored(FINALISE_PTPH_DETAIL, HEARING_DELETED_OR_DUPLICATE, event.getHearingId());
        }
        if (this.momento.isPtphDetailFinalised()) {
            return ptphDetailIgnored(FINALISE_PTPH_DETAIL,
                    "tier and list type are already finalised", event.getHearingId());
        }
        if (isNull(this.momento.getTier()) || isNull(this.momento.getListType())) {
            return ptphDetailIgnored(FINALISE_PTPH_DETAIL,
                    "both tier and list type are required to finalise", event.getHearingId());
        }
        return apply(this.hearingPtphDetailDelegate.finalisePtphDetail(event));
    }

    public Stream<Object> deletePtphDetail(final PtphDetailDeleted event) {
        if (this.momento.getHearing() == null) {
            return ptphDetailIgnored(DELETE_PTPH_DETAIL, HEARING_NOT_FOUND, event.getHearingId());
        }
        if (this.momento.isDeletedOrDuplicated()) {
            return ptphDetailIgnored(DELETE_PTPH_DETAIL, HEARING_DELETED_OR_DUPLICATE, event.getHearingId());
        }
        return apply(this.hearingPtphDetailDelegate.deletePtphDetail(event));
    }

    /**
     * A rejected PTPH command must never throw. The command handler appends to the hearing's own
     * event stream inside the JMS transaction, so an exception rolls that transaction back, the
     * message is redelivered and finally dead-lettered — and because every hearing command shares
     * the one queue, a single bad PTPH payload would stall unrelated traffic. Emitting
     * {@code hearing.hearing-change-ignored} instead records why the command was dropped and
     * leaves the stream healthy, which is what the other guards on this aggregate already do.
     *
     * <p>Only rules needing aggregate state live here. The stateless ones on a key reason —
     * required for a fixed list type, non-blank, within its length bound — are enforced in
     * {@code HearingCommandApi}, which rejects them with a 400 before the command is dispatched.
     * Repeating them here would be a second copy of a check the only sender already performs.
     *
     * <p>Existence and deletion are separate checks on purpose: {@code handleHearingDeleted} and
     * {@code handleHearingMarkedAsDuplicate} only raise a flag, they do not clear
     * {@code momento.hearing}. A null-only guard therefore still accepts commands for a deleted or
     * duplicated hearing, which would recreate an orphaned {@code ha_ptph_detail} row after
     * {@code HearingDeletedEventListener} had removed it.
     *
     * <p>The {@code "... event as ..."} wording is load-bearing — it is the shape the existing
     * ignored-message assertions match on.
     */
    private Stream<Object> ptphDetailIgnored(final String command, final String reason, final UUID hearingId) {
        return Stream.of(hearingDelegate.generateHearingIgnoredMessage(
                String.format("Rejecting '%s' event as %s", command, reason), hearingId));
    }

    public Stream<Object> addCompanyRepresentative(final CompanyRepresentative companyRepresentative, final UUID hearingId) {
        return apply(companyRepresentativeDelegate.addCompanyRepresentative(companyRepresentative, hearingId));
    }

    public Stream<Object> updateCompanyRepresentative(final CompanyRepresentative companyRepresentative, final UUID hearingId) {
        return apply(companyRepresentativeDelegate.updateCompanyRepresentative(companyRepresentative, hearingId));
    }

    public Stream<Object> removeCompanyRepresentative(final UUID id, final UUID hearingId) {
        return apply(companyRepresentativeDelegate.removeCompanyRepresentative(id, hearingId));
    }

    public Stream<Object> updateCaseMarkers(final UUID hearingId, final UUID prosecutionCaseId, final List<Marker> markers) {
        return apply(prosecutionCaseDelegate.updateCaseMarkers(hearingId, prosecutionCaseId, markers));
    }

    public Stream<Object> updateProsecutor(final UUID hearingId, final UUID prosecutionCaseId, final ProsecutionCaseIdentifier prosecutionCaseIdentifier) {
        return apply(prosecutionCaseDelegate.updateProsecutor(hearingId, prosecutionCaseId, prosecutionCaseIdentifier));
    }

    private boolean hasHearingEnded() {
        final Map<UUID, HearingEventDelegate.HearingEvent> events = this.momento.getHearingEvents().entrySet().stream()
                .filter(hearingEvent -> RECORDED_LABEL_HEARING_END.equalsIgnoreCase(hearingEvent.getValue().getHearingEventLogged().getRecordedLabel()))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        return !events.isEmpty();
    }

    public Stream<Object> updateDefendantLegalAidStatusForHearing(final UUID hearingId, final UUID defendantId, final String legalAidStatus) {
        if (this.momento.isDeletedOrDuplicated()) {
            return warnEventIgnored(hearingId, "updateDefendantLegalAidStatusForHearing");
        }

        return apply(Stream.of(DefendantLegalAidStatusUpdatedForHearing.defendantLegalaidStatusUpdatedForHearing()
                .withHearingId(hearingId)
                .withDefendantId(defendantId)
                .withLegalAidStatus(legalAidStatus)
                .build()));

    }

    public Stream<Object> addOrUpdateCaseDefendantsForHearing(final UUID hearingId, final ProsecutionCase prosecutionCase) {
        if (SHARED.equals(this.hearingState) || this.momento.isDeletedOrDuplicated()) {
            return warnEventIgnored(hearingId, "addOrUpdateCaseDefendantsForHearing");
        }
        final Stream.Builder<Object> streamBuilder = Stream.builder();
        streamBuilder.add(CaseDefendantsUpdatedForHearing.caseDefendantsUpdatedForHearing()
                .withHearingId(hearingId)
                .withProsecutionCase(prosecutionCase)
                .build());

        return apply(streamBuilder.build());
    }

    public Stream<Object> updateApplicationDefendantsForHearing(final UUID hearingId, final CourtApplication courtApplication) {
        if (SHARED.equals(this.hearingState) || this.momento.isDeletedOrDuplicated()) {
            return warnEventIgnored(hearingId, "updateApplicationDefendantsForHearing");
        }
        return apply(Stream.of(ApplicationDefendantsUpdatedForHearing.applicationDefendantsUpdatedForHearing()
                .withHearingId(hearingId)
                .withCourtApplication(courtApplication)
                .build()));
    }

    public Stream<Object> bookProvisionalHearingSlots(final UUID hearingId, final List<ProvisionalHearingSlotInfo> slots, final String bookingType, final String priority, final List<String> specialRequirements, final String bookingId) {

        return apply(Stream.of(BookProvisionalHearingSlots.bookProvisionalHearingSlots()
                .withHearingId(hearingId)
                .withSlots((new ArrayList<>(slots)))
                .withBookingType(bookingType)
                .withPriority(priority)
                .withSpecialRequirements(specialRequirements)
                .withBookingId(bookingId)
                .build()));
    }


    /**
     * The bookingIds the last accepted draft of {@code hearingDay} carried that no line of the
     * draft replacing it carries any more (LPT-2617).
     *
     * <p>A hold is taken the moment a session is picked, and from then on the result line's
     * bookingReference prompt is the only thing pointing at it. Every save carries the whole
     * draft, shared lines included, so a reference that disappears has been given up - by
     * attaching the line to an existing hearing, changing its result, deleting it or resetting
     * the results - and nothing else will ever release that hold before the overnight purge.
     *
     * <p>Compared across the whole draft, not line by line: a copied result shares its booking
     * with the line it was copied from, and that booking stays while either line carries it. A
     * reference another day's draft still carries is kept too. Whatever is released, courtscheduler
     * gives back only holds no share has confirmed, so a booking already listed is never touched.
     */
    private List<String> bookingReferencesDroppedBy(final LocalDate hearingDay, final Set<String> stillCarried) {
        final Set<String> dropped = new TreeSet<>(this.draftBookingReferences.getOrDefault(hearingDay, emptySet()));
        dropped.removeAll(stillCarried);
        this.draftBookingReferences.forEach((day, bookingIds) -> {
            if (!day.equals(hearingDay)) {
                dropped.removeAll(bookingIds);
            }
        });
        return new ArrayList<>(dropped);
    }

    private static Stream<Object> releaseDroppedBookings(final UUID hearingId, final List<String> droppedBookingIds) {
        return droppedBookingIds.isEmpty()
                ? Stream.empty()
                : Stream.of(new ReleaseProvisionalHearingSlots(hearingId, droppedBookingIds, DROPPED_FROM_DRAFT));
    }

    /**
     * The bookingReference prompt values of a saved draft's live lines; resultLines is a map
     * today, an array in older drafts. A line flagged deleted does not count: a shared line
     * deleted during an amendment stays in the draft, prompts and all, so the re-share can
     * withdraw it, but the booking it carries is no longer wanted.
     */
    private static Set<String> bookingReferencesIn(final JsonObject draftResult) {
        if (isNull(draftResult)) {
            return new HashSet<>();
        }
        final JsonValue resultLines = draftResult.get(RESULT_LINES);
        final Collection<JsonValue> lines;
        if (resultLines instanceof JsonObject) {
            lines = ((JsonObject) resultLines).values();
        } else if (resultLines instanceof JsonArray) {
            lines = (JsonArray) resultLines;
        } else {
            lines = emptyList();
        }
        return lines.stream()
                .filter(JsonObject.class::isInstance)
                .map(JsonObject.class::cast)
                .filter(line -> !line.getBoolean(DELETED, false))
                .map(line -> line.get(RESULT_PROMPTS))
                .filter(JsonArray.class::isInstance)
                .flatMap(prompts -> ((JsonArray) prompts).stream())
                .filter(JsonObject.class::isInstance)
                .map(JsonObject.class::cast)
                .filter(prompt -> BOOKING_REFERENCE_PROMPT_REF.equals(prompt.getString(PROMPT_REF, null)))
                .map(prompt -> prompt.get(PROMPT_VALUE))
                .filter(JsonString.class::isInstance)
                .map(value -> ((JsonString) value).getString())
                .filter(bookingId -> !bookingId.isBlank())
                .collect(Collectors.toCollection(HashSet::new));
    }


    public Stream<Object> approvalRequest(final UUID hearingId, final UUID userId, final LocalDate hearingDay, final Integer version) {

        if (isResultVersionMismatch(hearingDay, version)){
            return apply(resultsSharedDelegate.manageResultsFailed(hearingId, this.hearingState, VERSION_MISMATCH.toError(String.format("Approval Request failed for version: %s, lastUpdatedVersion: %s", version, this.amendedResultHearingDayVersionMap.get(hearingDay))),
                    hearingDay, userId, version, this.amendingSharedHearingUserId, this.amendedResultHearingDayVersionMap.get(hearingDay)));
        }

        if (userId.equals(this.amendingSharedHearingUserId) && isSharedHearingBeingAmended()) {
            final Stream.Builder<Object> streamBuilder = Stream.builder();
            streamBuilder.add(ApprovalRequestedV2.approvalRequestedBuilder()
                    .withHearingId(hearingId)
                    .withUserId(userId)
                    .build());
            streamBuilder.add(ApprovalRequested.approvalRequestedBuilder()
                    .withHearingId(hearingId)
                    .withUserId(userId)
                    .build());
            return apply(streamBuilder.build());
        } else {
            return apply(resultsSharedDelegate.manageResultsFailed(hearingId, this.hearingState, UNLOCK_HEARING_NOT_PERMITTED.toError(String.format("Unlock hearing not permitted! Hearing is in %s state", this.hearingState)),
                    hearingDay, userId, this.amendingSharedHearingUserId, this.amendedResultHearingDayVersionMap.get(hearingDay)));

        }
    }

    public Stream<Object> cancelHearingDays(final UUID hearingId, final List<HearingDay> hearingDays) {
        return this.apply(this.hearingDelegate.cancelHearingDays(hearingId, hearingDays));
    }

    /**
     * Records the custodial establishments resulted on {@code hearingDay} of a multi-day hearing.
     * For each person, the days are that day plus every later future day on which the person has
     * not been resulted yet. The event also carries the hearing's full state after this share (the
     * earlier values with these days overwritten), so it is raised even when the share recorded no
     * establishment. A rejected command never throws: it is turned into
     * {@code hearing.hearing-change-ignored}, like the other hearing commands.
     */
    public Stream<Object> recordHearingDayCustodialEstablishment(final UUID hearingId,
                                                                 final LocalDate hearingDay,
                                                                 final List<HearingDayEstablishment> establishments) {
        if (isNull(this.momento.getHearing()) || this.momento.isDeletedOrDuplicated()) {
            return this.apply(Stream.of(this.hearingDelegate.generateHearingIgnoredMessage(
                    "Rejecting 'hearing.command.record-hearing-day-custodial-establishment' as hearing not found, deleted or duplicate", hearingId)));
        }

        final List<RecordedHearingDayEstablishment> recorded = establishments.stream()
                .map(establishment -> new RecordedHearingDayEstablishment(
                        establishment.getPersonId(),
                        establishment.getEstablishment(),
                        establishment.getApplicationId(),
                        HearingDayCustodialEstablishmentDates.datesToRecord(
                                this.momento.getHearing().getHearingDays(), hearingDay, day -> isSharedForThePerson(day, establishment))))
                .toList();

        final Map<UUID, Map<LocalDate, String>> state = copyOf(this.momento.getHearingDayCustodialEstablishments());
        mergeInto(state, recorded);

        return this.apply(Stream.of(new HearingDayCustodialEstablishmentRecorded(hearingId, hearingDay, recorded, toDetails(state))));
    }

    private void handleHearingDayCustodialEstablishmentRecorded(final HearingDayCustodialEstablishmentRecorded recorded) {
        final Map<UUID, Map<LocalDate, String>> state = this.momento.getHearingDayCustodialEstablishments();
        state.clear();
        recorded.getHearingDayCustodialEstablishments().forEach(details -> state
                .computeIfAbsent(details.getPersonId(), personId -> new HashMap<>())
                .put(details.getHearingDate(), details.getEstablishment()));
    }

    private static Map<UUID, Map<LocalDate, String>> copyOf(final Map<UUID, Map<LocalDate, String>> state) {
        final Map<UUID, Map<LocalDate, String>> copy = new HashMap<>();
        state.forEach((personId, days) -> copy.put(personId, new HashMap<>(days)));
        return copy;
    }

    private static void mergeInto(final Map<UUID, Map<LocalDate, String>> state, final List<RecordedHearingDayEstablishment> recorded) {
        recorded.forEach(establishment -> establishment.getHearingDates().forEach(date -> state
                .computeIfAbsent(establishment.getPersonId(), personId -> new HashMap<>())
                .put(date, establishment.getEstablishment())));
    }

    /**
     * One item per person per date, ordered by person then date so the event is stable.
     */
    private static List<HearingDayCustodialEstablishmentDetails> toDetails(final Map<UUID, Map<LocalDate, String>> state) {
        return state.entrySet().stream()
                .flatMap(person -> person.getValue().entrySet().stream()
                        .map(day -> new HearingDayCustodialEstablishmentDetails(person.getKey(), day.getKey(), day.getValue())))
                .sorted(Comparator.comparing(HearingDayCustodialEstablishmentDetails::getPersonId)
                        .thenComparing(HearingDayCustodialEstablishmentDetails::getHearingDate))
                .toList();
    }

    /**
     * Whether the person was already resulted on the given day: a shared target of that day is the
     * person's application, for an application subject, or is a case target (no application id)
     * carrying the person's defendant id, for a case defendant.
     */
    private boolean isSharedForThePerson(final LocalDate day, final HearingDayEstablishment establishment) {
        final Map<UUID, Target2> sharedTargets = this.momento.getMultiDaySavedTargets().get(day);
        if (isNull(sharedTargets)) {
            return false;
        }
        return sharedTargets.values().stream().anyMatch(target -> nonNull(establishment.getApplicationId())
                ? establishment.getApplicationId().equals(target.getApplicationId())
                : isNull(target.getApplicationId()) && establishment.getPersonId().equals(target.getDefendantId()));
    }

    public Stream<Object> removeTarget(final UUID hearingId, final UUID targetId) {
        return hearingDelegate.removeTarget(hearingId, targetId);
    }

    public Stream<Object> addMasterDefendantIdToDefendant(final UUID hearingId, final UUID prosecutionCaseId, final UUID defendantId, final UUID masterDefendantId) {
        return hearingDelegate.addMasterDefendantIdToDefendant(hearingId, prosecutionCaseId, defendantId, masterDefendantId);
    }

    @SuppressWarnings("squid:S1067")
    private boolean matchApplicationTarget(final Target existingTarget, final Target newTarget) {
        return isNull(existingTarget.getOffenceId()) && isNull(newTarget.getOffenceId()) && isNull(existingTarget.getDefendantId()) && isNull(newTarget.getDefendantId()) && nonNull(existingTarget.getApplicationId()) && existingTarget.getApplicationId().equals(newTarget.getApplicationId());
    }

    @SuppressWarnings("squid:S1067")
    private boolean matchApplicationOffenceTarget(final Target existingTarget, final Target newTarget) {
        return isNull(existingTarget.getDefendantId()) && isNull(newTarget.getDefendantId()) && nonNull(existingTarget.getApplicationId()) && nonNull(existingTarget.getOffenceId()) && existingTarget.getApplicationId().equals(newTarget.getApplicationId()) && existingTarget.getOffenceId().equals(newTarget.getOffenceId());
    }

    @SuppressWarnings("squid:S1067")
    private boolean matchDefendantOffenceTarget(final Target existingTarget, final Target newTarget) {
        return isNull(existingTarget.getApplicationId()) && isNull(newTarget.getApplicationId()) && nonNull(existingTarget.getDefendantId()) && nonNull(existingTarget.getOffenceId()) && existingTarget.getDefendantId().equals(newTarget.getDefendantId()) && existingTarget.getOffenceId().equals(newTarget.getOffenceId());
    }

    public Stream<Object> validateResultsAmendments(final UUID hearingId, final UUID userId, final String validateAction, final LocalDate hearingDay) {
        if (!isSameUserWhoIsAmendingSharedHearing(userId) && canValidateOrReject()) {
            if ("APPROVE".equalsIgnoreCase(validateAction.trim())) {
                return apply(Stream.of(ResultAmendmentsValidated.resultAmendmentsRequested()
                        .withHearingId(hearingId)
                        .withUserId(userId)
                        .withValidateResultAmendmentsTime(now())
                        .build()));
            }

            return apply(Stream.of(ResultAmendmentsRejectedV2.resultAmendmentsRejected()
                    .withHearingId(hearingId)
                    .withHearingDay(hearingDay)
                    .withUserId(userId)
                    .withValidateResultAmendmentsTime(now())
                    .withLastSharedDateTime(this.momento.getLastSharedTime())
                    .withLatestSharedTargets(new ArrayList<>(this.momento.getSharedTargets().values()))
                    .build()));
        }
        final String reason = isSameUserWhoIsAmendingSharedHearing(userId) ? String.format("Same user %s trying to %s amendments", userId, validateAction) : String.format(HEARING_STATE_STR, this.hearingState);
        return apply(resultsSharedDelegate.manageResultsFailed(hearingId, this.hearingState, VALIDATE_HEARING_NOT_PERMITTED.toError(String.format("%s not permitted! %s", validateAction, reason)),
                hearingDay, userId, this.amendingSharedHearingUserId, this.amendedResultHearingDayVersionMap.get(hearingDay)));
    }

    private void resetResultVersion(final LocalDate hearingDay) {
        if (nonNull(hearingDay)) {
            LOGGER.info("map recorded version {} for the hearingDay {}", amendedResultHearingDayVersionMap.get(hearingDay), hearingDay);
            amendedResultHearingDayVersionMap.remove(hearingDay);
        }
    }

    private boolean canValidateOrReject() {
        return (hearingState == APPROVAL_REQUESTED);
    }

    public Stream<Object> deleteHearing(final UUID hearingId) {
        if (momento.isDeletedOrDuplicated()){
            return warnEventIgnored(hearingId, "deleteHearing");
        }
        if (this.momento.getHearing() == null) {
            return Stream.of(hearingDelegate.generateHearingIgnoredMessage("Ignoring 'deleteHearing' event as hearing not found", hearingId));
        } else if(this.hearingState == SHARED) {
            return Stream.of(hearingDelegate.generateHearingIgnoredMessage("Ignoring 'deleteHearing' event as hearing already shared", hearingId));
        }
        return apply(this.hearingDelegate.deleteHearing(hearingId));
    }

    public Stream<Object> deleteHearingBdf(final UUID hearingId) {
        return apply(this.hearingDelegate.deleteHearingBdf(hearingId));
    }

    public Stream<Object> updateHearingDayBdf(final UUID hearingId, final HearingDay hearingDay) {
        return apply(this.hearingDelegate.updateHearingDayBdf(hearingId, hearingDay));
    }

    public Stream<Object> unAllocateHearing(final UUID hearingId, final List<UUID> removedOffenceIds) {
        if (isNull(momento.getHearing()) || this.momento.isDeletedOrDuplicated()) {
            return warnEventIgnored(hearingId, "unAllocateHearing");
        } else if(this.hearingState == SHARED) {
            return Stream.of(hearingDelegate.generateHearingIgnoredMessage("Ignoring 'unAllocateHearing' event as hearing already shared", hearingId));
        }

        return apply(this.hearingDelegate.unAllocateHearing(hearingId, removedOffenceIds));
    }

    public Stream<Object> changeNextHearingStartDate(final UUID hearingId, final UUID seedingHearingId, final ZonedDateTime nextHearingDay) {
        if (momento.isDeletedOrDuplicated()){
            return warnEventIgnored(hearingId, "changeNextHearingStartDate");
        }
        if (this.momento.getHearing() == null) {
            return Stream.of(hearingDelegate.generateHearingIgnoredMessage("Ignoring 'changeNextHearingStartDate' event as hearing not found", hearingId));
        }

        return apply(this.hearingDelegate.changeNextHearingStartDate(hearingId, seedingHearingId, nextHearingDay));
    }

    public Stream<Object> userAddedToJudiciary(final UUID judiciaryId, final String emailId, final UUID cpUserId, final UUID hearingId, final UUID id) {
        return apply(this.hearingDelegate.userAddedToJudiciary(
                judiciaryId,
                emailId,
                cpUserId,
                hearingId,
                id));
    }
    public Stream<Object> saveReusableInfo(final UUID hearingId, final List<ReusableInfo> reusableInfoCaches, final List<ReusableInfoResults> reusableResultInfoCaches) {
        return apply(Stream.of(reusableInfoSaved()
                .withHearingId(hearingId)
                .withPromptList(reusableInfoCaches)
                .withResultsList(reusableResultInfoCaches)
                .build()));
    }

    public Stream<Object> receiveDefendantsPartOfYouthCourtHearing(final List<UUID> defendantsInYouthCourtList) {
        return apply(Stream.of(new DefendantsInYouthCourtUpdated(defendantsInYouthCourtList, this.momento.getHearing().getId())));
    }

    public Stream<Object> extendCustodyTimeLimit(final UUID hearingId, final UUID offenceId, final LocalDate extendedTimeLimit) {
        return apply(Stream.of(CustodyTimeLimitExtended.custodyTimeLimitExtended()
                .withHearingId(hearingId)
                .withOffenceId(offenceId)
                .withExtendedTimeLimit(extendedTimeLimit)
                .build()));
    }

    public Stream<Object> stopCustodyTimeLimitClock(final List<UUID> resultIdList, final Hearing hearing) {

        if (!SHARED.equals(this.hearingState) || this.momento.isDeletedOrDuplicated()) {
            if (hearing == null) {
                return Stream.empty();
            }
            return warnEventIgnored(hearing.getId(), "stopCustodyTimeLimitClock");
        }
        return  CustodyTimeLimitUtil.stopCTLExpiryForV2(this.momento, this.momento.getSharedResultsCommandResultLineV2s(), resultIdList, hearing);

    }

    public Hearing getHearing() {
        return this.momento.getHearing();
    }

    public Map<UUID, ProsecutionCounsel> getProsecutionCounsels() {
        return this.momento.getProsecutionCounsels();
    }

    public Map<UUID, UUID> getGroupAndMaster() {
        return this.momento.getGroupAndMaster();
    }

    private boolean isTargetValid(final HearingAggregateMomento momento, final Target newTarget, final LocalDate hearingDay) {

        if (!isValidTarget(newTarget)) {
            return false;
        }

        final Map<UUID, Target> existingTargets = momento.getMultiDayTargets().containsKey(hearingDay) ? Optional.of(momento.getMultiDayTargets().get(hearingDay)).map(e -> {
            final Map<UUID, Target> map = new HashMap<>();
            e.entrySet().stream().forEach(b -> map.put(b.getKey(), resultsSharedDelegate.convertToTarget(b.getValue())));
            return map;
        }).orElse(null) : emptyMap();


        if (isNull(existingTargets) || existingTargets.isEmpty()) {
            return true;
        }

        final BiPredicate<Target, Target> defendantOffenceMatch = this::matchDefendantOffenceTarget;

        final BiPredicate<Target, Target> applicationOffenceMatch = this::matchApplicationOffenceTarget;

        final BiPredicate<Target, Target> applicationMatch = this::matchApplicationTarget;

        /**
         * targets are sets of results stored against offences.
         * to prevent multiple targets being stored against the same offence,
         * check for existing target ID for the hearing day, against the offence and the defendant
         * ensuring that for an existing targetId, offence, defendant or application also match
         */
        if (existingTargets.containsKey(newTarget.getTargetId())) {

            final Target existingTarget = existingTargets.get(newTarget.getTargetId());

            return defendantOffenceMatch.or(applicationOffenceMatch).or(applicationMatch).test(existingTarget, newTarget);

        } else {

            final boolean defendantOffencePresentForAnotherTargetId = existingTargets.values().stream().anyMatch(existingTarget -> matchDefendantOffenceTarget(existingTarget, newTarget));

            final boolean applicationOffencePresentForAnotherTargetId = existingTargets.values().stream().anyMatch(existingTarget -> matchApplicationOffenceTarget(existingTarget, newTarget));

            final boolean applicationPresentForAnotherTargetId = existingTargets.values().stream().anyMatch(existingTarget -> matchApplicationTarget(existingTarget, newTarget));

            return !(defendantOffencePresentForAnotherTargetId || applicationOffencePresentForAnotherTargetId || applicationPresentForAnotherTargetId);
        }

    }

    private Stream<Object> saveDraftResultForHearingDay(final UUID userId, final Target target, final LocalDate hearingDay) {

        if ((VALIDATED.equals(this.hearingState) && isSameUserWhoIsAmendingSharedHearing(userId))
                || APPROVAL_REQUESTED.equals(this.hearingState)) {
            return apply(resultsSharedDelegate.hearingLocked(target.getHearingId()));
        }

        if (isSharedHearingBeingAmended() && !isSameUserWhoIsAmendingSharedHearing(userId)) {
            return apply(resultsSharedDelegate.hearingLockedByOtherUser(target.getHearingId()));
        }

        this.amendingSharedHearingUserId = userId;
        final HearingState newHearingState = getHearingState(target.getReasonsList());

        final Target targetForEvent = Target
                .target()
                .withShadowListed(target.getShadowListed())
                .withApplicationId(target.getApplicationId())
                .withDefendantId(target.getDefendantId())
                .withDraftResult(target.getDraftResult())
                .withHearingId(target.getHearingId())
                .withOffenceId(target.getOffenceId())
                .withResultLines(target.getResultLines())
                .withTargetId(target.getTargetId())
                .withHearingDay(hearingDay)
                .build();

        if (isTargetValid(momento, target, hearingDay)) {
            return apply(resultsSharedDelegate.saveDraftResult(targetForEvent, newHearingState, userId));
        }
        return apply(resultsSharedDelegate.rejectSaveDraftResult(targetForEvent));

    }

    public Stream<Object> courtListRestrictions(final uk.gov.justice.hearing.courts.CourtListRestricted courtListRestrictedCmd) {

        if (this.momento.getHearing() == null) {
            return Stream.of(hearingDelegate.generateHearingIgnoredMessage("Ignoring 'hearing.event.court-list-restricted' event as hearing not found", courtListRestrictedCmd.getHearingId()));
        }

        return apply(Stream.of(CourtListRestricted.courtListRestricted()
                .withCaseIds(courtListRestrictedCmd.getCaseIds())
                .withCourtApplicationApplicantIds(courtListRestrictedCmd.getCourtApplicationApplicantIds())
                .withCourtApplicationIds(courtListRestrictedCmd.getCourtApplicationIds())
                .withCourtApplicationRespondentIds(courtListRestrictedCmd.getCourtApplicationRespondentIds())
                .withCourtApplicationSubjectIds(courtListRestrictedCmd.getCourtApplicationSubjectIds())
                .withCourtApplicationType(courtListRestrictedCmd.getCourtApplicationType())
                .withDefendantIds(courtListRestrictedCmd.getDefendantIds())
                .withRestrictCourtList(courtListRestrictedCmd.getRestrictCourtList())
                .withHearingId(courtListRestrictedCmd.getHearingId())
                .withOffenceIds(courtListRestrictedCmd.getOffenceIds())
                .build()));
    }

    /**
     * Method to record the DefendantsWelshInformationRecorded event
     * @param defendantsWithWelshTranslationsCommand
     * @return Hearing Stream instance
     */
    public Stream<Object> recordDefendantsWelshTranslation(final DefendantsWithWelshTranslationsCommand defendantsWithWelshTranslationsCommand) {
        return apply(Stream.of(new DefendantsWelshInformationRecorded(defendantsWithWelshTranslationsCommand.getDefendantsWelshList())));
    }

    /**
     * Method to set the defendantsWelshInformationList when the rule is met in
     * apply
     *
     * @param defendantsWelshInformationRecorded
     */
    private void handleDefendantsWelshTranslation(final DefendantsWelshInformationRecorded defendantsWelshInformationRecorded) {
        this.defendantsWelshInformationList = defendantsWelshInformationRecorded.getDefendantsWelshInfoList();

        final List<DefendantsWithWelshTranslation> defendantsWelshRequiringList =
                defendantsWelshInformationList
                        .stream()
                        .filter(d -> d.isWelshTranslation())
                        .map(d -> {return new DefendantsWithWelshTranslation(d.getDefendantId(), d.isWelshTranslation());})
                        .collect(Collectors.toList());

        this.momento.getHearing().setDefendantsWithWelshTranslationList(defendantsWelshRequiringList);
    }

    public Stream<Object> updateCasesAfterCaseRemovedFromGroupCases(final UUID hearingId, final UUID groupId, final ProsecutionCase removedCase,
                                                                    final ProsecutionCase newGroupMaster, final Integer numberOfGroupCases) {
        return apply(Stream.of(new CasesUpdatedAfterCaseRemovedFromGroupCases(hearingId, groupId, removedCase, newGroupMaster,
                numberOfGroupCases)));
    }

    public Stream<Object> addWitnessToHearing(final UUID hearingId, final String witness) {
        return apply(Stream.of(new WitnessAddedToHearing(witness, hearingId)));
    }

    public Map<LocalDate, Set<UUID>> getHearingDaySharedApplicationsMap() {
        return hearingDaySharedApplicationsMap;
    }

    public Map<LocalDate, Set<UUID>> getHearingDaySharedOffencesMap() {
        return hearingDaySharedOffencesMap;
    }

    private List<UUID> findUnderAgeDefendantIds(final Hearing hearing) {
        if (isNull(hearing) || isNull(hearing.getHearingDays()) || hearing.getHearingDays().isEmpty()
                || isNull(hearing.getProsecutionCases())) {
            return emptyList();
        }

        final LocalDate startDate = hearing.getHearingDays().stream()
                .filter(Objects::nonNull)
                .filter(hearingDay -> nonNull(hearingDay.getSittingDay()))
                .map(hearingDay -> hearingDay.getSittingDay().toLocalDate())
                .min(LocalDate::compareTo)
                .orElse(null);

        if (isNull(startDate)) {
            return emptyList();
        }

        return hearing.getProsecutionCases().stream()
                .filter(Objects::nonNull)
                .flatMap(prosecutionCase -> prosecutionCase.getDefendants().stream())
                .filter(Objects::nonNull)
                .filter(defendant -> isUnderEighteenAtDate(defendant, startDate))
                .map(uk.gov.justice.core.courts.Defendant::getId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(toList());
    }

    private boolean isUnderEighteenAtHearingDate(final Defendant defendant) {
        final Hearing hearing = momento.getHearing();
        if (isNull(hearing) || isNull(hearing.getHearingDays()) || hearing.getHearingDays().isEmpty()) {
            return false;
        }

        final LocalDate startDate = hearing.getHearingDays().stream()
                .filter(Objects::nonNull)
                .filter(hearingDay -> nonNull(hearingDay.getSittingDay()))
                .map(hearingDay -> hearingDay.getSittingDay().toLocalDate())
                .min(LocalDate::compareTo)
                .orElse(null);

        return isUnderEighteenAtDate(defendant.getPersonDefendant(), startDate);
    }

    private boolean isUnderEighteenAtDate(final uk.gov.justice.core.courts.Defendant defendant, final LocalDate startDate) {
        try {
            return isUnderEighteenAtDate(defendant.getPersonDefendant(), startDate);
        } catch (final Exception e) {
            LOGGER.warn("Failed to determine age for defendant {}: {}", defendant.getId(), e.getMessage());
            return false;
        }
    }

    private boolean isUnderEighteenAtDate(final uk.gov.justice.core.courts.PersonDefendant personDefendant, final LocalDate startDate) {
        if (isNull(startDate) || isNull(personDefendant)
                || isNull(personDefendant.getPersonDetails())
                || isNull(personDefendant.getPersonDetails().getDateOfBirth())) {
            return false;
        }
        final LocalDate dateOfBirth = personDefendant.getPersonDetails().getDateOfBirth();
        final LocalDate eighteenthBirthday = dateOfBirth.plusYears(18);
        return startDate.isBefore(eighteenthBirthday);
    }

    private Stream<Object> warnEventIgnored(final UUID hearingId, final String methodName) {
        LOGGER.warn("Ignoring '{}' event as hearing with ID '{}' is already deleted or marked as duplicate or shared or not found or Passed the Plea Date", methodName, hearingId);
        return Stream.empty();
    }

    private boolean checkIfHearingDateHasPassedPleaDate(final LocalDate pleaDate) {
        return momento.getHearing().getHearingDays().stream()
                .map(hearingDay -> hearingDay.getSittingDay().toLocalDate())
                .noneMatch(localDate -> (localDate.isAfter(pleaDate) || localDate.isEqual(pleaDate)));
    }
}
