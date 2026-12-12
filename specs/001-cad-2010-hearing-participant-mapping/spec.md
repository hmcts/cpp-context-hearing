# Feature Specification: Map checked-in advocates to the right hearing participant role

**Jira**: CAD-2010 (story). Parent CAD-1600, initiative CAD-1599. **Also fixes CAD-1994** (bug: HMCTS user cannot edit checked-in prosecution/defence on linked inactive applications). Related: CAD-1609, CAD-1759, CAD-1836, CAD-1923, CAD-1971, CHD-1250 (LAA). Scenario matrix: `CAD-1599.xlsx` (see research.md).
**Created**: 2026-12-04
**Status**: Draft, all decisions taken (2026-12-04). Ready for plan and tasks. No code changed.
**Branches**: `cpp-context-hearing` → `team/CAD-1609`; `cpp-ui-hearing` → `team/CAD-1599`; everything else on `main`.
**Research**: [research.md](research.md). Read it first; it records the current state with file references.

---

## 1. Problem

Advocates check in from **"Check-in to hearings"**. Check-in can only record **defence counsel** (against defendant ids) or **prosecution counsel** (against case ids). For application hearings where the defendant's proceedings are concluded (inactive case, or a concluded defendant on an active case), the business and LAA need the advocate recorded as **applicant/appellant counsel** or **respondent counsel**, against the right party of the application. The defendant's role in the application decides which. LAA reads these from the hearing payload (CHD-1250).

The same people must then appear under the right heading on **"My hearing list"**. They must be editable on **"Add / Edit attendee details"** with **no new visible fields** on that page.

## 2. Scope

**In scope**
- Application hearings (parent and child applications) whose linked case or defendant is concluded. These are the hearings check-in already surfaces through `withInactiveApplicationCases` on `team/CAD-1609`.
- Active-case application hearings (AC6, AC7): confirm they keep today's defence and prosecution behaviour.
- My hearing list: display of the attendees and the Add / Edit attendee details panel for these hearings.

**Out of scope**
- Standalone applications. They have their own ticket per CAD-1599, and the edit page already uses applicant/respondent for them.
- Case hearings with no application.
- New visible fields on the attendee pages.
- Changes to the check-in eligibility logic from CAD-1609/1759/1971, except the D13 change (§5.6: a linked case is eligible when it is not on the hearing).
- Sending applicant/respondent counsel to listing (Xhibit court lists, CCT-2376). This is D10; raise it with the Listing team.
- Adding `userId` to applicant/respondent counsel (D2).

## 3. User scenarios and acceptance criteria

Notation:
- **D** = defence advocate. They tick a *defendant* row in "Check in as defence".
- **P** = prosecution advocate. They tick a *case* row in "Check in as prosecution".
- "Inactive mapping" = the advocate is recorded as an `ApplicantCounsel` or `RespondentCounsel` (§5.0).

| # | Given | D recorded as | P recorded as |
|---|---|---|---|
| AC1 | Case `proceedingsConcluded`; application type `offenceActiveOrder = OFFENCE` (stat dec, appeal, re-opening) | Applicant/appellant counsel if the defendant is the applicant; otherwise respondent counsel | The other side from D |
| AC1 e.g. | Stat dec | Applicant | Respondent |
| AC1 e.g. | Appeal | Appellant (= applicant counsel; labelled via `applicantAppellantFlag`) | Respondent |
| AC1 e.g. | Re-opening | Applicant or respondent, depending on the initiator | Other side |
| AC2 | Case concluded; `COURT_ORDER` / active order (breach, POCA) | Respondent | Applicant |
| AC3 | Case concluded; `NOT_APPLICABLE` (special measures) | Depends on the defendant's role | Other side |
| AC4 | Case active, but defendant A has all offences final; `OFFENCE` application for A | As AC1 | As AC1 |
| AC5 | Case active, defendant A concluded with an active order; breach for A. *(The ticket's "OFFENCE" is a typo; the xlsx row 6 says ACTIVE ORDER.)* | As AC2 | As AC2 |
| AC6 | Case active; `OFFENCE` application in its own hearing | **Defence counsel** (defendants) | **Prosecution counsel** (cases) |
| AC7 | Case active; `NOT_APPLICABLE` application in its own hearing | **Defence counsel** | **Prosecution counsel** |

Additional criteria:
- **AC8 (display)**: on My hearing list, a counsel recorded by inactive mapping appears under "Applicant/Appellant attendees" or "Respondent attendees". The status text says Defence or Prosecution, so the side is still visible.
- **AC9 (edit)**: opening Add / Edit attendee details shows that counsel pre-filled in the APPLICANT/APPELLANT or RESPONDENT tab. Saving a name or status change keeps the party ids recorded at check-in. Removing it removes it.
- **AC10 (no duplicates, D9)**: on an application-party hearing, no duplicate applicant/respondent counsel is created when:
  - (a) one submission ticks **several rows that map to the same party** (e.g. the prosecutor ticks two case rows linked to one application, or the defence ticks the same defendant on two linked cases); or
  - (b) the advocate **re-submits the same row later the same day**.

  Each such row is still reported as **successful** on the outcome page. A check-in on a different day creates that day's record.
- **AC11 (mixed hearing)**: if one hearing has several applications where the same defendant has different roles, one check-in records the correct role for each application.
- **AC12 (CAD-1994)**: an HMCTS user on My hearing list, on a *linked* application hearing on an *inactive* case, sees advocate check-ins under **Applicant/Appellant attendees** and **Respondent attendees**, the same place as participants they added themselves. The user can edit and delete them from the existing APPLICANT/APPELLANT and RESPONDENT tabs of "Change attendee details". The participant shows the same way whether HMCTS added it or the advocate checked in.

Test matrix (from `CAD-1599.xlsx`): 5 application types, with the defence advocate mapped to:

| Application | Defence advocate mapped to |
|---|---|
| Stat dec | Applicant |
| Breach | Respondent |
| Appeal | Appellant (applicant) |
| POCA | Respondent |
| Re-open | Whichever party holds the defendant id |

In every case the prosecution advocate goes on the opposite side.

Assumption (xlsx note 1): a hearing never lists an active case and a related inactive-case application together.

## 4. Role resolution rule (the core logic)

For each hearing, and for each court application on it:

1. **Does inactive mapping apply? (D12: one rule for backend and UI)**

   > **Application-party hearing** = the hearing has `courtApplications` **and** its `prosecutionCases` is empty.

   - If yes, use applicant/respondent counsel (steps 2–3).
   - If no, use defence/prosecution counsel as today (AC6, AC7, and mixed hearings).
   - **Why this rule**: progression already makes the "inactive for this application" decision when it builds the hearing. It puts the linked cases on the hearing only if every linked case is still active, judged by its listed offences or its case status, and the defendant still has live offences. Otherwise the hearing has no cases. See research.md §2.5.
   - This matches every row of the xlsx: rows 1–2 keep the case on the hearing (As-is); rows 3–7 have no case on the hearing (Ap-Resp).
   - **Evaluated in**:
     - the hearing aggregate, from `momento.getHearing()` (`isEmpty(prosecutionCases) && isNotEmpty(courtApplications)`);
     - the UI, as `usesApplicationAttendeeFlow`, simplified to `hasCourtApplications && hasNoActiveProsecutionCases` (the offence-flag check is dropped).
   - The check-in **eligibility** query (`withInactiveApplicationCases`) still decides which synthetic case and defendant rows to *show*. It does not decide the role.
   - **No exceptions.** The D13 edge case (an NA application on an ACTIVE case where the defendant has no live offences) also has no prosecution cases on the hearing, so it maps to applicant/respondent (§5.6).
2. **Defence side party**:
   - Find the application party (applicant, subject or respondent) whose `masterDefendant.defendantCase[].defendantId` (or `masterDefendantId`) matches the selected defendant.
   - If that party is the **applicant**, D gets an `ApplicantCounsel{applicants:[party.id]}`.
   - Otherwise D gets a `RespondentCounsel{respondents:[party.id]}`. *(D4 covers a defendant who is subject only and not in `respondents`.)*
3. **Prosecution side party (D5).** P ticks a *case* row. For each application on the hearing linked to that case (through `courtApplicationCases[].prosecutionCaseId` or `courtOrder.courtOrderOffences[].prosecutionCaseId`):
   - **Side:** opposite the defendant.
     - If a defendant of that case (`masterDefendant.defendantCase`) is the **applicant**, P gets a `RespondentCounsel`.
     - If the defendant is a **respondent or the subject**, P gets an `ApplicantCounsel`.
   - **Party ids:**
     - Applicant side: the applicant's party id. This applies **whoever the applicant is**, including probation on a breach, per xlsx "Breach → prosecution = applicant".
     - Respondent side, in order of preference:
       1. respondents with `prosecutingAuthority`;
       2. if several, the one whose `prosecutingAuthority.prosecutionAuthorityId` matches the ticked case's prosecution authority;
       3. if none match, all prosecuting-authority respondents;
       4. if no respondent has `prosecutingAuthority`, **all** respondents (the same as the edit page's HMCTS add).
     - Third-party respondents are never linked when a prosecuting-authority respondent exists.
   - D9 dedupe then applies (one counsel per type, name and day, with party ids merged).
4. `offenceActiveOrder` (OFFENCE / COURT_ORDER / NA) is **not used** in the role rule. Step 1 uses only "no prosecution cases on the hearing", and steps 2–3 use only the party structure. This also covers re-opening, where either side can be the initiator.

## 5. Proposed solution

### 5.0 CHOSEN (2026-12-04): Option B′, reuse the existing add commands; the aggregate redirects; new public events
- **Commands: unchanged.** Check-in keeps sending `hearing.add-defence-counsel` / `hearing.add-prosecution-counsel`, one per selected row, exactly as today. No new RAML, handler or RBAC.
- **Aggregate** (`DefenceCounselDelegate.addDefenceCounsel` / `ProsecutionCounselDelegate.addProsecutionCounsel` call a new pure `CounselRoleResolver`):
  - If the hearing is **not** an application-party hearing (§4 step 1), behaviour is as today: `DefenceCounselAdded` / `ProsecutionCounselAdded`.
  - If it **is**, apply §4 steps 2–3 and emit the **existing** `ApplicantCounselAdded` and/or `RespondentCounselAdded`. Keep the same counsel `id`, names, `status` and `attendanceDays`. Party ids replace `defendants` / `prosecutionCases`. `userId` is dropped (D2), and `middleName` is dropped because the applicant/respondent UI models do not carry it.
  - Duplicates are handled as in §5.4.3 (D9).
  - If no party can be resolved, emit the existing `DefenceCounselChangeIgnored` / `ProsecutionCounselChangeIgnored` **instead of** the completion event. These are already public, so the UI error path works (§5.5).
  - Always end the command with **one** new private event, `hearing.counsel-check-in-recorded {hearingId, counselId, requestedAs: DEFENCE|PROSECUTION, outcomes: [{recordedAs: DEFENCE|PROSECUTION|APPLICANT|RESPONDENT, counselId, result: ADDED|MERGED|ALREADY_RECORDED}]}`. One command can yield several counsel events (AC11), so this guarantees exactly one completion signal per request.
  - `update-*` and `remove-*` commands are **not** redirected. The edit page edits what it loads (§5.4.1).
- **New public events** (event processor, `withMetadataFrom(event)` so each one pairs with its originating command):

  | Public event | Published from | Who uses it |
  |---|---|---|
  | `public.hearing.counsel-check-in-recorded` | `hearing.counsel-check-in-recorded` | **UI check-in**: the single `successEvent` for both defence and prosecution rows |
  | `public.hearing.applicant-counsel-added` / `-updated` / `-removed` | existing private applicant counsel events | Today applicant and respondent changes reach no other context. These make them observable (LAA, listing in future, IT assertions). No current subscriber |
  | `public.hearing.respondent-counsel-added` / `-updated` / `-removed` | existing private respondent counsel events | as above |

  - `public.hearing.defence-counsel-added` / `prosecution-counsel-added` are still published only when a defence or prosecution counsel is really recorded. Listing, progression and notification consumers are unaffected.
  - If `@cpp/core` `commandSync` accepts several success events, the UI could wait for "defence-added OR applicant-added OR respondent-added" and skip the completion event. That would still break for AC11, so keep the completion event.
- **UI check-in**: change `successEvent` in `checkInAsDefence` / `checkInAsProsecution` to `public.hearing.counsel-check-in-recorded`; keep `errorEvent` as is. Fix the prosecution failure-count bug. `forkJoin` over N rows is unchanged.
- §5.1 (a new command) is now an alternative, not the recommendation.

### 5.1 Alternative: Option B, the backend resolves the role and check-in calls a single new command
Keep the mapping in one place, the hearing aggregate, which already holds `courtApplications`:

- **New command** `hearing.check-in-counsel`, posted to `POST /hearings/{hearingId}`, payload:
  `{ hearingId, side: PROSECUTION|DEFENCE, counsel:{id?, title, firstName, middleName, lastName, status}, defendantIds[] | prosecutionCaseIds[], attendanceDay }`.
- **Aggregate** (`CounselCheckInResolver`, a new pure class next to `CounselHearingDetails`):
  - Applies §4.
  - Emits the **existing** events: `DefenceCounselAdded`, `ProsecutionCounselAdded`, `ApplicantCounselAdded` and/or `RespondentCounselAdded`. One check-in can emit several events (AC11).
  - No new event types are needed. The listeners, viewstore and LAA payload work unchanged.
- **Event processor**: publish `public.hearing.counsel-checked-in` with `{hearingId, outcomes[]}`. This gives the UI's `commandSync` one success or failure signal; today applicant and respondent counsel have no public event.
- **Command API / RBAC**: same groups as `add-defence-counsel`. These are advocates, defence users, cps and non cps prosecutors (the check-in guard).
- **UI check-in**: build one `check-in-counsel` request per selected row and wait for the new public event. No visible change. Remove the defence/prosecution branching in the effect, and fix the prosecution error-counting bug at the same time.

**Why it was first proposed** (superseded by §5.0):
- It needs no new query fields.
- The UI holds no domain logic.
- It is testable in `HearingAggregateTest` and `HearingCheckInIT`.
- The existing add/update/remove-*-counsel commands stay untouched for the edit page.

### 5.2 Alternative: Option A, the query returns the role and the UI calls the existing commands
- Extend `hearing.get.hearings-check-in`. Each defendant and case row gets `checkInAs: [{counselType: DEFENCE|PROSECUTION|APPLICANT|RESPONDENT, partyIds[]}]`, computed in `HearingService` using §4.
- The UI sends `add-applicant-counsel` / `add-respondent-counsel` / the existing defence and prosecution commands.
- Pros: no new command or public event.
- Cons:
  - The role is decided on the read side and trusted from the client.
  - Applicant and respondent commands have no public event, so `commandSync` cannot confirm success. The UI would have to fire and forget, or we add public events anyway.
  - It needs more UI logic and more query schema.

### 5.3 Rejected: Option C, the UI computes the role
The check-in query lacks `applicantAppellantFlag`, party `masterDefendant` and `prosecutingAuthority`. This option duplicates domain rules in Angular and is untestable server-side.

### 5.4 UI: My hearing list and the Add / Edit attendee details page (needed for any option)

#### 5.4.1 Edit journey once check-in records applicant/respondent counsel
On an application-party hearing (§4 step 1), `usesApplicationAttendeeFlow` is true. Today it is `isStandAloneApplication || isConcludedLinkedApplication`; it is simplified per §5.4.2 item 1.

| Step | What happens | Works today? |
|---|---|---|
| View (My hearing list → Hearing parties) | Checked-in advocate shows under **Applicant/Appellant attendees** or **Respondent attendees** as "Max PATEL / Defence" (status = side) | ✅ (the `hearing.applicantCounsels` / `respondentCounsels` lists) |
| Open "Change attendee details" | Tabs are APPLICANT/APPELLANT, RESPONDENT, INTERPRETER / INTERMEDIARY. Each tab pre-fills `hearing.applicantCounsels` / `respondentCounsels` | ✅ |
| Edit name or status | The form edits a copy; `update-applicant-counsel` / `update-respondent-counsel` keeps the same `id`, party ids and `attendanceDays` | ✅. Party ids from check-in are kept |
| Delete | `remove-applicant-counsel` / `remove-respondent-counsel {id}` | ✅ |
| Add a new attendee on this page (HMCTS) | `createCounsel()` sets all applicant ids or all respondent ids; no picker | ✅ unchanged (no new visible fields) |
| Edit page sends add/update **defence** or **prosecution** counsel on these hearings | Never. In the application flow there are no Prosecution/Defence tabs, so the check-in redirect (§5.0) cannot affect HMCTS edits | ✅ |

So once check-in records the right counsel type, CAD-1994 points 1 and 2 go away with no new fields. The remaining UI work is to close the gaps below.

#### 5.4.2 Changes needed
1. **One rule on both sides (critical, D12).** Backend check-in and the UI attendee flow both use §4 step 1: application-party hearing = court applications present **and no prosecution cases on the hearing**.
   - Simplify `usesApplicationAttendeeFlow` (`core/selectors/application.ts:81-90`) to `hasCourtApplications(h) && hasNoActiveProsecutionCases(h)`, dropping `allApplicationCaseOffencesConcluded`.
   - The earlier rules could disagree. For example: an INACTIVE case with an unflagged offence; or an NA application with an empty offence list that counted as "all concluded".
   - If they disagree, a counsel is stored where the page does not look, which is the CAD-1994 bug again.
   - Add a shared test table (one row per xlsx scenario) to both the aggregate tests and the UI selector specs.
2. **Respondent tab visibility.** Show the RESPONDENT tab when **any** application has respondents **or** `hearing.respondentCounsels` is non-empty. Today it checks only `courtApplications[0].respondents`. A breach where the defendant is only the subject (D4) could otherwise record a respondent counsel that has no tab to edit it in.
3. **Attendance-day filter (D8).** Applicant and respondent counsels are **not** filtered by the selected hearing day, unlike prosecution and defence (container l.395-405, selectors `filterCounselsByAttendanceDay`).
   - Check-in creates a new counsel id each day, so on a multi-day hearing the lists grow day by day.
   - Editing on day 2 would also change the day-1 record.
   - Filter applicant and respondent counsels by `attendanceDays` in the edit panel and in the Hearing parties display.
4. **Remove the relabel hack (D7).** `attendees-panel.component.ts#getAttendeeMenuItemLabel` shows PROSECUTION as APPLICANT and DEFENCE as RESPONDENT when `resolveProceedingsConcluded` (any offence concluded) is true, but still saves prosecution or defence counsel. After change 1, that combination only happens on active-case hearings (AC6, AC7), where the correct labels are Prosecution and Defence.
5. **CAD-1923 lists (D6, decided: keep the CAD-1923 code as-is).** The Prosecution and Defence lists under "Hearing parties" for application hearings with linked cases stay. They are still needed for:
   - **Legacy records** created on SIT/STE before CAD-2010, before check-in recorded applicant/respondent counsel on these hearings.

   The templates render only when their list is non-empty, so new applicant/respondent check-ins do not produce empty Prosecution/Defence sections. No data migration.
6. **No change to the save effects or services.** `SaveApplicantCounselsAction` / `SaveRespondentCounselsAction` and their add/update/remove commands already exist.

### 5.4.3 Duplicate handling on the redirected path (D9)
Inside `CounselRoleResolver` / the redirect, before emitting `ApplicantCounselAdded` / `RespondentCounselAdded`:
- **Match key:** same hearing, same counsel type (applicant or respondent), `firstName` + `lastName` (trimmed, case-insensitive), and the attendance day being checked in. There is no `userId` (D2).
- **If a match exists:**
  - and it already contains the target party ids: emit no counsel event;
  - otherwise: emit `ApplicantCounselUpdated` / `RespondentCounselUpdated` with the party ids merged (same `id`, names, `status` and `attendanceDays`).
- **If there is no match:** emit `…CounselAdded` as normal.
- **Always** end with `hearing.counsel-check-in-recorded`. Per counsel type, the outcome is one of `ADDED`, `MERGED` or `ALREADY_RECORDED`.
  - The UI treats all three as success.
  - **Never** emit `change-ignored` for a duplicate: the UI counts those as failed cases.
- Rows in one submission arrive as separate commands on the same aggregate and are processed in sequence, so the second row sees the first one's counsel.
- **Scope:** only the redirected applicant/respondent path. Non-redirected defence/prosecution check-ins keep today's behaviour (id-only check). Edits from the attendee page (`update-*` / `remove-*`) are unaffected.

### 5.5 Backend side fixes (small, recommended)
- **Bug: `DefenceCounselDelegate.addDefenceCounsel` returns `Stream.empty()`** when none of the counsel's defendants is on the hearing (`isNoDfendantsOnTheHearing`).
  - No event is raised, so neither a public success nor an error event is published, and the UI's `commandSync` waits until it times out.
  - **Fix:** emit `DefenceCounselChangeIgnored` ("Defendant(s) not on hearing", with the hearing id and case reference). It is already published as `public.hearing.defence-counsel-change-ignored`, the check-in `errorEvent`.
  - On the redirected path, emit the same when no application party matches the defendant (§4 step 2).
  - Add a unit test for both, and an IT that check-in with a foreign defendant id reports a failure.
- `FilterHearingsBasedOnPermissions.copyHearingWith{Cases,Applications}`: also copy `applicantCounsels` / `respondentCounsels`. Without this, DDJ and Recorder users lose them.
- `DefenceCounselDelegate` / `ProsecutionCounselDelegate` (team-branch `CounselHearingDetails` changes): keep them. Active-case application hearings (AC6, AC7) and legacy data still need them.

### 5.6 D13: NA application, ACTIVE case, defendant has no live offences → applicant/respondent
**Decided 2026-12-04 (user): applicant/respondent counsel**, per the general rule. This is consistent with AC3 (NA application, defendant concluded) and AC4 (active case, defendant concluded). No rule exception and no edit-page work are needed.

The only change is to the **check-in eligibility query**, so the advocate gets a row to tick:
- Today `HearingService.isCaseOffTheHearing` adds a linked case only if its `caseStatus` is INACTIVE or all its listed offences are concluded. This case is ACTIVE with no listed offences, so it is skipped.
- **Change**: base eligibility on what progression actually did. A `courtApplicationCase` is eligible when its case is **not among the hearing's `prosecutionCases`**. `collectApplicationLinks` already removes existing case ids, so in practice `isCaseOffTheHearing` is replaced by that check. The `courtOrder` path stays.
- Defendant narrowing is unchanged: `retainLinkedDefendants` keeps defendant A through `masterDefendant.defendantCase`, even with no linked offence ids.
- Side effect, which is intended: any application hearing where progression left a linked case off now surfaces that case for check-in. One example is an application linking one inactive case and one active case, where progression's `allMatch` drops both. Role mapping is still the general rule (no cases on the hearing → applicant/respondent).
- Tests: add a D13 row to `HearingServiceTest` (eligibility) and `HearingCheckInIT` (check-in records applicant/respondent).

## 6. Impacted components (Option B′)

| Repo | Area | Change |
|---|---|---|
| cpp-context-hearing | domain-aggregate | `CounselRoleResolver` (§4 steps 1–3, incl. D4 subject fallback and D5 prosecution party choice); D9 dedupe/merge (§5.4.3); `Stream.empty()` → `DefenceCounselChangeIgnored` fix (§5.5); redirect in `DefenceCounselDelegate.addDefenceCounsel` / `ProsecutionCounselDelegate.addProsecutionCounsel`; new private event `hearing.counsel-check-in-recorded` (domain-event class, schema, event-sources) |
| cpp-context-hearing | event-processor + public schemas | `public.hearing.counsel-check-in-recorded`; `public.hearing.applicant-counsel-{added,updated,removed}`; `public.hearing.respondent-counsel-{added,updated,removed}` |
| cpp-context-hearing | event-listener | none (the existing applicant/respondent listeners handle the redirected events); ignore or skip the new private event |
| cpp-context-hearing | query-view | `FilterHearingsBasedOnPermissions` copies applicant/respondent counsels; check-in eligibility = linked case not on this hearing (replaces `isCaseOffTheHearing`, §5.6) |
| cpp-context-hearing | tests | `HearingAggregateTest` (xlsx matrix + AC11 + D13); `HearingCheckInIT` (5 application types, active AC6/AC7, child application, D13) |
| cpp-ui-hearing | check-in | `successEvent` → `public.hearing.counsel-check-in-recorded`; prosecution failure-count fix |
| cpp-ui-hearing | attendees | §5.4.2 items 1–4: simplify `usesApplicationAttendeeFlow`, RESPONDENT tab visibility, attendance-day filter for applicant/respondent counsels, remove the relabel. Item 5 (CAD-1923) needs no change |
| cpp-platform-core-domain, listing, progression, notification | none | D2, D10 |

## 7. Decisions (all closed 2026-12-04)

| # | Decision | Recommendation | Status |
|---|---|---|---|
| D1 | How check-in records the role | **B′**: existing add-defence/add-prosecution commands, aggregate redirects, new public events (§5.0) | **decided by user 2026-12-04** |
| D2 | Add `userId` to Applicant/RespondentCounsel (core-domain) | **Not added.** No AC needs it. Defence/prosecution `userId` is stored but never read, and the UI never sends it. The event store already records the acting user from command metadata. It would add a core-domain release. Revisit only if D9 needs user-based duplicate matching or LAA asks; then fill it in on the backend from the metadata | **decided by user 2026-12-04** |
| D3 | Breach / POCA / `COURT_ORDER` applications with no `courtApplicationCases`: always use inactive mapping? | Yes. The xlsx rows 4 and 6 map active-order applications to applicant/respondent on both active and inactive cases | **resolved by xlsx** |
| D4 | Defendant is the application **subject** but not in `respondents[]` (e.g. some breach shapes): which id goes in `RespondentCounsel.respondents`? | **The defence advocate becomes `RespondentCounsel{respondents:[subject.id]}`; the prosecution advocate becomes applicant counsel (opposite side).** Using all respondent ids could link the wrong parties or none; rejecting would fail a valid check-in. Needs the RESPONDENT tab visibility fix (§5.4.2 item 2) so it stays editable. A safety net; the normal applicant/respondent match takes precedence | **decided by user 2026-12-04** |
| D5 | Prosecution side when there are several respondents or no `prosecutingAuthority` party | **Side** = opposite the defendant. **Applicant side**: the applicant party, whoever it is (incl. probation on breach). **Respondent side**: prosecuting-authority respondent(s); tie-break on the case's prosecution authority; fallback to all respondents (§4 step 3) | **decided by user 2026-12-04** |
| D6 | CAD-1923 Prosecution/Defence lists under "Hearing parties" on linked inactive application hearings, and the defence/prosecution counsels already recorded there (team branches, SIT/STE) | **Keep the CAD-1923 code.** Needed for legacy records created before CAD-2010; no migration (§5.4.2 item 5) | **decided by user 2026-12-04** |
| D7 | Remove the PROSECUTION→APPLICANT / DEFENCE→RESPONDENT relabel in the attendee panel | Yes | **accepted (recommendation) 2026-12-04** |
| D8 | Filter applicant and respondent counsels by attendance day on the edit panel | Yes, for consistency | **accepted (recommendation) 2026-12-04** |
| D9 | Duplicate check-in on an application-party hearing: different rows in one submission mapping to the same party, or the same row re-submitted the same day | Match on counsel type + name + day. Already covered: no new counsel; party missing: merge via `…CounselUpdated`. Always report success (`counsel-check-in-recorded`), never `change-ignored`. Redirected path only (§5.4.3) | **decided by user 2026-12-04** |
| D10 | Should listing (Xhibit court lists, CCT-2376) also receive applicant/respondent counsels? | Out of scope; raise with the Listing team | **accepted (recommendation) 2026-12-04** |
| D12 | Rule for "applicant/respondent vs defence/prosecution" | Hearing has court applications **and no prosecution cases**, with no exceptions (D13 follows the rule). Progression `CourtApplicationProcessor.getProsecutionCases` / `isActiveCaseByOffenceStatus` (main) confirms AC6/AC7 keep the case on the hearing and AC1–AC5 do not | **accepted (recommendation) 2026-12-04** |
| D13 | Edge case: NA application on an ACTIVE case where the application's defendant has no live offences (progression leaves the case off the hearing) | **Applicant/respondent counsel** (general rule, consistent with AC3 and AC4). Only change: check-in eligibility = linked case not on this hearing (§5.6) | **decided by user 2026-12-04** |
| D11 | The CAD-1994 ticket and the `CAD-1599.xlsx` scenario sheet were missing | Both were supplied and are folded in: AC12, test matrix, D3, D6 | **resolved** |
