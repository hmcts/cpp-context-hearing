# Research: CAD-2010 Mapping the hearing participants (check-in → counsel role)

**Date**: 2026-12-04
**Branches analysed**: `cpp-context-hearing` @ `team/CAD-1609` (53dc70a04), `cpp-ui-hearing` @ `team/CAD-1599` (5b88ffa); every other repo @ `main`.
**Knowledge base**: `cp-meta-arch` (main): `capabilities/conduct-and-record-hearings/how-it-works.md` ("Administering the hearing" and the attendee catalogue). `cp-knowledge-store` (main) had nothing specific to check-in.
**Tickets read** (in `/Users/raj/work/docs/claude-promts/prof-checkin-work`):
- CAD-2010 (main story, ACs 1–7)
- CAD-1599 (initiative, including all comments)
- CAD-1994 (bug, with comments and screenshot)
- `CAD-1599.xlsx` (the scenario matrix attached to CAD-2010)

---

## 1. What the tickets say (including comments)

- **CAD-2010 AC1–AC5**: when the defendant's proceedings are concluded (inactive case, or a concluded defendant on an active case), the check-in must be recorded against the application:
  - The defence advocate becomes **applicant/appellant or respondent counsel**, depending on the defendant's role in the application.
  - The prosecution advocate becomes counsel for **the other side**.
  - Examples:

    | Application | Defence | Prosecution |
    |---|---|---|
    | Stat dec | applicant | respondent |
    | Appeal | appellant | respondent |
    | Breach | respondent | applicant |
    | Re-opening | either side, depending on who initiated | the other side |

- **CAD-2010 AC6–AC7**: on an **active** case where the application has its own hearing (OFFENCE or NA), record **defence counsel / prosecution counsel** as today.
- **CAD-1599 description**: covers appeal, stat dec, re-open, breach and POCA on an inactive case, **including parent and child application hearings**, tested end to end. Standalone applications are out of scope; they have their own ticket.
- **CAD-1599 comment, Danny Fischbach**: prosecution and defence advocates share the same role. CP tells them apart only by how they got access: defence self-serve, CPS admins assign prosecution. *So the role cannot come from the user's group; it comes from which checkbox they tick (case = prosecution, defendant = defence).*
- **CAD-1599 comment, Ahmed Ali**: the case **always stays inactive**. Only the application, and the offences cloned onto it, become active.
- **CAD-1599 comment, John Butcher**: child applications must be included.
- **CAD-1599 comments, John Butcher (18/Aug/25) and CHD-1250**: **LAA expects to see the signed-in advocate for the application in the payload** (attendance details in VCD for appeal hearings). That is the downstream reason for this mapping.
- **CAD-1599 comment, Rajkumar Meena**: the `isNotEmpty(getProsecutionCases())` filter in `HearingService.getHearingsForCheckIn`. This is now fixed on `team/CAD-1609`; see §2.1.

### CAD-1994 (bug): HMCTS user cannot edit checked-in prosecution/defence on linked inactive applications
Status New, assignee Rajkumar Meena, Sprint 42. It blocks CAD-1602 and CAD-1938 and contributes to CAD-1601. Comment from Krithikha Krishnamoorthy (01/Dec/26): "may be fixed via CAD-2010".
1. On the My hearing list (MH) screen, HMCTS users have **no option to edit** the prosecution and defence counsels that advocates recorded by checking in on **linked** application hearings on **inactive** cases.
2. **Inconsistency**: when HMCTS adds participants to an application or appeal, they are recorded as **Applicant/Appellant (defendant)** and **Respondent (prosecutor)**. When advocates check in themselves, they are recorded as **Defence/Prosecution**. *(It may matter to LAA's payload.)*
3. The ticket asks whether checked-in counsels should show as Applicant/Appellant and Respondent instead. It also asks whether the **CAD-1923** fix caused this, because that fix added Defence/Prosecution lists under "Hearing parties" for these hearings.
- **Screenshot** (appeal against conviction, Appellant = defendant, Respondent = DERPF): "Hearing parties" shows *Appellant attendees: –* and *Respondent attendees: –*, then *Prosecution: Fred BLOGGS* and *Defence: Max PATEL* (the CAD-1923 lists). The "Change attendee details" panel only offers the **APPELLANT / RESPONDENT / INTERPRETER-INTERMEDIARY** tabs, so the checked-in pair cannot be edited.
- **Conclusion**: if CAD-2010 records check-ins as applicant/respondent counsel, those people appear in the existing Appellant and Respondent lists and tabs. That fixes CAD-1994 points 1 and 2 with no new fields. The CAD-1923 Prosecution/Defence lists then become a legacy fallback, or should be removed.

### CAD-1599.xlsx: scenario matrix (attached to CAD-2010)
Columns: primary case status, offence 1 and offence 2 `proceedingsConcluded`, active order available, mapping, scenario, AC.

| # | Case | Off1 | Off2 | Active order | Mapping | Scenario | AC |
|---|---|---|---|---|---|---|---|
| 1 | Active | 0 | 0 | NA | **As-is** (defence/prosecution) | Active case application, OFFENCE | AC6 |
| 2 | Active | NA | NA | NA | **As-is** | Active case application, NA | AC7 |
| 3 | Inactive | 1 | 1 | No | **Applicant/respondent counsel** | Inactive case application, OFFENCE | AC1 |
| 4 | Inactive | NA | NA | Yes | **Applicant/respondent** | Inactive, ACTIVE ORDER | AC2 |
| 5 | Active | 1 | 1 | No | **Applicant/respondent** | Inactive (defendant-level) application, OFFENCE | AC4 |
| 6 | Active | NA | NA | Yes | **Applicant/respondent** | ACTIVE ORDER | AC5 (*so AC5's "OFFENCE" in the ticket is a typo for ACTIVE ORDER*) |
| 7 | Inactive | NA | NA | No | **Applicant/respondent** | Inactive, NA | AC3 |

Notes in the sheet:
1. Assume a hearing never holds an active case **and** a related inactive-case application together (e.g. a master defendant with an ongoing active case and an appeal listed together).
2. **Check the defendant id and map defence counsel to applicant or respondent counsel, whichever party has that defendant id in the payload.**
3. Once defence is mapped, the other party is mapped accordingly. *(Prosecution goes on the opposite side.)*
4. Testing covers 5 application types:

   | Application | Defence counsel is mapped to |
   |---|---|
   | Stat dec | Applicant |
   | Breach | Respondent |
   | Appeals | Appellant (applicant) |
   | **POCA** | **Respondent** |
   | Re-open | Could be either |

**Implication**: the rule depends on the **defendant's or case's concluded state plus the party that holds the defendant id**. It does not depend on `offenceActiveOrder`. An active order (court order) with no live offences always maps to applicant/respondent.

## 2. Backend: `cpp-context-hearing` @ `team/CAD-1609`

### 2.1 Check-in query (`hearing.get.hearings-check-in`), already changed on the team branch
`hearing-query/hearing-query-view/.../service/HearingService.java`
- `getHearingsForCheckIn` keeps hearings that have prosecution cases **or** court applications.
- `withInactiveApplicationCases` (CAD-1609/1759/1971) loads the linked cases from `ha_case` (`ProsecutionCaseRepository.findByCaseIds`, which takes the latest snapshot) and adds them to `prosecutionCases`. The linked cases come from:
  - `courtApplicationCases` that are `INACTIVE` or whose listed offences are all concluded (`isCaseOffTheHearing`), or otherwise
  - `courtOrder.courtOrderOffences`.
  - Defendants are narrowed to the application parties' `masterDefendant.defendantCase` or to the linked offences.
- So an application hearing on an inactive case already shows in check-in as ordinary case and defendant rows. **The response carries no information about which application, party or role each row belongs to.**
- `GetHearingsTransformer.summaryForCheckIn` now also returns `type` and `courtApplicationSummaries` (id, reference, applicant, respondents, subject, caseSummaries, type{type,typeWelsh,legislation}). The schema is `hearing-query-api/src/raml/json/schema/hearing.get.hearings-check-in.json`. **It has no `applicantAppellantFlag`, `offenceActiveOrder`, party `masterDefendant` or `prosecutingAuthority`.**

### 2.2 Aggregate and commands
- Commands already exist end to end (API → handler → aggregate → event → listener → viewstore jsonb):
  - `hearing.add|update|remove-defence-counsel`
  - `hearing.add|update|remove-prosecution-counsel`
  - `hearing.add|update|remove-applicant-counsel`
  - `hearing.add|update|remove-respondent-counsel`
- Payload shapes (core-domain `criminal-court-public-model/.../global/*Counsel.json`):
  - `DefenceCounsel{id, userId, title, first/middle/lastName, status, defendants[], attendanceDays[]}`
  - `ProsecutionCounsel{…, userId, prosecutionCases[], …}`
  - `ApplicantCounsel{id, title, names, status, applicants[], attendanceDays[]}`. **No userId.**
  - `RespondentCounsel{…, respondents[], …}`. **No userId.**
  - `applicants[]` / `respondents[]` hold **CourtApplicationParty ids**.
- `DefenceCounselDelegate` / `ProsecutionCounselDelegate` (team branch, new `CounselHearingDetails`):
  - The defendant check now accepts application-linked defendants.
  - The case reference falls back to the application reference.
  - These were changes made so that defence and prosecution counsel can be added to inactive application hearings.
- `ApplicantCounselDelegate` / `RespondentCounselDelegate` do no hearing or party validation. They only check for a duplicate id on add and for existence or change on update.
- The domain model has what is needed to decide the role:
  - `CourtApplicationType`: `offenceActiveOrder` (OFFENCE | NOT_APPLICABLE | COURT_ORDER), `applicantAppellantFlag`, `appealFlag`.
  - `CourtApplicationParty`: `masterDefendant` (with `defendantCase[]`), `prosecutingAuthority`, `organisation`, `personDetails`.
  - `CourtApplication`: `applicant`, `subject`, `respondents[]`, `courtApplicationCases[{prosecutionCaseId, caseStatus, offences[]}]`, `courtOrder`, `parentApplicationId`, `proceedingsConcluded`.

### 2.3 Downstream consumers
- Public events are published only for **defence** and **prosecution** counsel: `public.hearing.defence-counsel-*` and `public.hearing.prosecution-counsel-*`. Consumers:
  - `cpp-context-listing` (`HearingCounselEventProcessor`)
  - `cpp-context-progression` (`DefenceCounselEventProcessor`)
  - `cpp-context-notification`
- Applicant and respondent counsel have **no public events**. They reach consumers (results/LAA) only inside the hearing payload.
- `FilterHearingsBasedOnPermissions.copyHearingWith{Cases,Applications}` (applies to DDJ/Recorder users only) copies prosecution and defence counsels but **not** applicant or respondent counsels. This is a pre-existing gap: those users would not see applicant or respondent counsel.

### 2.4 How "My hearing list" picks hearings
- `hearing.get.hearings` is driven by date, court centre and room, with permission filtering only for DDJ/Recorder. **No query matches the logged-in advocate's userId against any counsel list.** The UI does not either (see §3.2). So `userId` on counsel is not needed for visibility.

### 2.5 Progression: which cases go onto an application hearing (`cpp-context-progression` @ `origin/main` 876456e8b)
`progression-event-processor/.../processor/CourtApplicationProcessor.java`

New application hearings call `getProsecutionCases(event, application)` (l.977-995). Callers:
- application referred to court hearing (l.590)
- summons approved (l.775)
- box work (l.541)

The method:
```java
if (isAllActiveCasesByOffenceStatus(application.courtApplicationCases)) {   // l.980, allMatch
    for each courtApplicationCase: fetch the case and
        createProsecutionCase(case, application)   // keep defendants whose masterDefendant is the applicant or a respondent
                                                   // (all defendants if none match), drop concluded offences,
                                                   // drop defendants left with no live offences
        add the case if it still has defendants
}
return cases or null
```
`isActiveCaseByOffenceStatus` (l.1093-1099):
- If the case has offences listed on the application: active **iff any listed offence is not `proceedingsConcluded`**.
- If none are listed: active **iff `caseStatus` is not INACTIVE or CLOSED**.

**Consequences for the hearing's `prosecutionCases`:**

| Scenario | Cases on hearing? |
|---|---|
| AC6: active case, OFFENCE app with live offences | **Yes** |
| AC7: active case, NA app (no offences listed, status ACTIVE), defendant has live offences | **Yes** |
| AC1/AC3: inactive case | **No** (offences concluded / status INACTIVE) |
| AC4: active case, defendant A's listed offences all concluded | **No** |
| AC2/AC5/POCA: court-order app with no `courtApplicationCases` | **No** (nothing to add) |
| Any application where **one** linked case is inactive | **No** cases at all (`allMatch`) |
| Edge: NA app, case ACTIVE, but the applicant/respondent defendant has no live offences | **No** (the defendant is filtered out, so the case is dropped) |

- Adding an application to an **existing** hearing (`updateHearingWithApplication`, l.1155-1218) keeps that hearing's cases. These are the mixed hearings the xlsx note 1 assumes away; they stay as-is (defence/prosecution).
- **Conclusion**: "no prosecution cases on the hearing" is exactly progression's own "inactive for this application" decision. It is a single, already-computed fact that the hearing aggregate and the UI can both read.

## 3. UI: `cpp-ui-hearing` @ `team/CAD-1599`
Paths are relative to `src/app/`.

### 3.1 Check-in to hearings
- Service: `core/services/Hearing/hearing.service.ts:80-90` (GET hearings-check-in).
- Model: `core/model/check-in-hearing-summary.ts` has **no `courtApplicationSummaries`**.
- Selector: `core/selectors/hearing.ts:1180-1238` (`groupHearingSummariesByCaseId`) produces one row per case. It drops summaries with no `prosecutionCaseSummaries`; that is fine, because the backend now synthesises them (§2.1).
- Form: `check-in/components/defence-check-in-form/defence-check-in-form.component.{ts,html}`.
  - "Check in as prosecution" has a checkbox per case. "Check in as defence" has a checkbox per defendant. The two are mutually exclusive per row.
  - The heading reads "Select cases and applications", but no applications are listed.
- Submit (`…form.component.ts:145-205`), then effect `core/effects/hearing.ts` ~766-870:
  - Defence: `hearing.add-defence-counsel` with `{status:'Defence', defendants:[ids], attendanceDays:[today]}`.
  - Prosecution: `hearing.add-prosecution-counsel` with `{status:'Prosecution', prosecutionCases:[caseId]}`.
  - The command is sync and waits for `public.hearing.*-counsel-added` or `*-change-ignored`.
  - **No `userId` is sent.**
- Existing bug: in the combined effect, the prosecution `catchError` returns `err.data.caseURN` (a string), but the code filters on `result.isError`. Prosecution failures are therefore never reported.

### 3.2 My hearing list (display)
- `hearing-list/hearing-list.container.ts` (`hearing.get.hearings`); hearings are not matched to the user.
- `hearing-details-panel/hearing-attendees/hearing-attendees.component.{ts,html}`:
  - When `usesApplicationAttendeeFlow` (= `isStandAloneApplication || isConcludedLinkedApplication`, `core/selectors/application.ts:81-90`) is true, it shows `applicantCounsels` under "Applicant/Appellant attendees" (label taken from `courtApplications[0].type.applicantAppellantFlag`) and `respondentCounsels` under "Respondent attendees".
  - **CAD-1923** (team branch) also shows the prosecution and defence counsel lists for application hearings on inactive cases (`hasCaseForCounsels`, `selectors/hearing.ts:878-917`).

### 3.3 Add / Edit attendee details
- `hearing-list/attendees-panel/attendees-panel.component.{ts,html}`, container `hearing-list.container.html:163-210`.
- Menu items:
  - Non-application flow: PROSECUTION, DEFENCE, COMPANY REPRESENTATIVE, INTERPRETER / INTERMEDIARY.
  - Application flow: APPLICANT (labelled APPELLANT when `applicantAppellantFlag`), RESPONDENT (only if `courtApplications[0].respondents`), INTERPRETER / INTERMEDIARY.
- `getAttendeeMenuItemLabel`: when `proceedingsConcluded` is true, the **PROSECUTION tab is relabelled APPLICANT and DEFENCE is relabelled RESPONDENT, but they still save as prosecution and defence counsel**. The label and the stored role disagree.
- Applicant and respondent forms (`application-counsels-panel/application-counsels-form.component.ts`):
  - Fields are first name, last name and status. There is no party picker.
  - **Existing** counsels are loaded as copies (`initialCounsels.map(c => ({...c}))`). An edit only changes first name, last name or status and sends `update-*-counsel` with the original `id`, `applicants`/`respondents` and `attendanceDays`. **Party ids recorded at check-in are kept.** *(Corrected 2026-12-04; I first wrote that edit overwrote them.)*
  - `createCounsel()` (l.149-193) is used only for a **new** attendee added on this page. It sets `applicants` = every application's applicant id and `respondents` = every respondent id.
  - Delete sends `remove-*-counsel {id}`.
- Existing applicant and respondent counsels come from `hearing.applicantCounsels` / `respondentCounsels`. They are **not filtered by attendance day**, unlike prosecution and defence.
- In the application flow, the prosecution and defence lists are never loaded into the panel (container l.329-437 requires `prosecutionCases.length > 0 && !usesApplicationAttendeeFlow`). So counsels recorded **today** by check-in on inactive application hearings cannot be edited.

## 4. Root cause (also the root cause of CAD-1994)
Check-in can only record *defence counsel* or *prosecution counsel*. For application hearings on inactive cases, or on concluded defendants, the business and LAA need the advocate recorded as **applicant/appellant or respondent counsel**, matched to the defendant's or prosecutor's party in the application. Today:
1. Nothing works out the party role.
2. The display and edit page decide the "application flow" with a UI predicate that is not tied to how check-in recorded the counsel.
3. Counsels recorded as defence or prosecution on these hearings sit in lists that the application-flow edit panel never loads, so HMCTS cannot edit them (CAD-1994).
