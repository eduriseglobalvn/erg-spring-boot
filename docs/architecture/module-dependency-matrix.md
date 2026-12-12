# Application module dependency matrix

The migration currently recognizes eighteen explicit Spring Modulith application
modules. Legacy horizontal packages remain compatibility seams and are guarded
by a shrinking ratchet until their callers move behind module public APIs.

| Module | Public API | Allowed dependencies | Event policy |
|---|---|---|---|
| calendar | `CalendarOperations`, `CalendarBatchPublished`, typed calendar DTOs | platform/shared kernel and explicitly approved legacy adapters during strangler migration | `CalendarBatchPublished` is durable; notification listener is idempotent. Entity projection helpers are isolated behind deprecated `CalendarReadCompatibilityPort`. |
| crm | `CrmOperations` | `organization` and the reviewed legacy CRM adapters | tenant-scoped workspace commands preserve idempotency/optimistic locking; no event in current slice |
| elearning | `ElearningOperations`, module-owned command/query records | `lms`, `users` and reviewed persistent adapters; catalog prototype is not a production dependency | dashboard/discussion/announcement reads and writes are tenant/self-scoped; side effects are transactional |
| notifications | notification delivery registry and typed consumers | `calendar` public event plus platform/shared kernel | provider-neutral, at-least-once delivery with retry/DLQ and tenant scope |
| organization | `OrganizationOperations` | `authorization`, `users` and platform/shared kernel | no module event in current slice; education-unit reads remain DTO-only |
| school | `SchoolOperations`, `SchoolQueryOperations` | `organization` and platform/shared kernel | no module event in current slice; commands preserve tenant/RLS/idempotency |
| auth | `AuthOperations` | platform security and reviewed legacy adapter | authentication/session events remain versioned |
| authorization | `AuthorizationOperations`, `AuthorizationCommandOperations` | platform security and reviewed legacy adapter | policy changes use durable events where asynchronous |
| curriculum | `CurriculumOperations` | platform security and reviewed legacy adapter | no module event in current slice |
| lcms | `LcmsOperations` | platform/shared kernel and the two reviewed `Lcms*Compatibility` construction adapters only | publish side effects occur after commit; legacy service imports are fail-closed by architecture tests |
| learningcontent | `LearningContentOperations`, module-owned request/response records | `curriculum` for topic placement and the reviewed legacy learning-content adapter only | command responses are assembled into DTOs; persistence entities do not cross the public boundary; old `/api` aliases are deprecation-compatible |
| lms | `LmsOperations` | platform/shared kernel and reviewed legacy adapter | attempt/assignment events remain versioned |
| reporting | `ReportingOperations` | platform/shared kernel and reviewed legacy adapter | consumes projection events idempotently |
| users | `UserOperations` | platform security and reviewed legacy adapter | account/security events remain versioned |
| learningoutcomes | `LearningOutcomesOperations` and module-owned request/response records | `authorization`, `audit`, platform security | versioned outcome events carry IDs/versions only; no cross-module persistence import |
| learningstandards | `LearningStandardsOperations` and module-owned request/response records | `authorization`, `audit`, platform security | SCORM/xAPI/LTI metadata is tenant-scoped; protocol payloads and provider SDK types stay behind adapters; accepted events are post-commit and replay-safe |
| enterpriseconnectors | `EnterpriseConnectorOperations` and provider-neutral ports | `authorization`, `audit`, platform security | SIS/HRIS/SCIM registration, bounded dry-run/sync/retry/deprovision; secrets and provider payloads stay behind adapters; command events are tenant-scoped and idempotent |

No module may import another module's `internal` package, persistence entity or
repository. New modules must add a row here and an `@ApplicationModule` package
annotation before code is merged.

## Declared `allowedDependencies` (2026-12-12)

Every module except `lcms` now declares `allowedDependencies` in its `package-info.java`;
`ApplicationModules.verify()` rejects any dependency not listed here. The lists record the
dependencies that existed on that date, including `:: persistence` named interfaces that the
rule above still wants removed. They are ceilings: shrink them, do not grow them.

| Module | allowedDependencies |
|---|---|
| audit | (none) |
| users | (none) |
| auth | `audit`, `lms :: persistence`, `users`, `users :: persistence` |
| authorization | `audit`, `users`, `users :: persistence` |
| calendar | `audit`, `curriculum :: persistence`, `lms`, `lms :: persistence`, `users`, `users :: persistence` |
| curriculum | `authorization` |
| lms | `curriculum`, `curriculum :: persistence`, `lcms :: persistence`, `lcms :: quiz-authoring`, `lcms :: quiz-publish`, `learningcontent :: library`, `reporting`, `users`, `users :: persistence` |
| reporting | `lcms :: persistence` |
| elearning | adds `curriculum :: authorization` (policy annotation on its GraphQL adapter) |
| organization | adds `lms :: authorization` (policy annotation on its REST adapter) |

Controllers live in `<module>/web`. Still in the horizontal `controller` package:
`controller/lcms` (not migrated yet) and `controller/users` (`UserController`,
`AdminEmployeeController`), which cannot move into `users` until `users` stops needing
`auth` and the `Users*`/`UserSelf*` policy annotations owned by `authorization`
(both would close a cycle).

## Persistence sharing removed (2026-12-12, slice 1)

These modules no longer import another module's entities or repositories; they use a public
read port that returns immutable views:

| Module | Before | Now | Port |
|---|---|---|---|
| ams | `users :: persistence` | `users` | `EducationUnitDirectory`, `UserDirectoryPort` |
| crm | `users :: persistence` | `users` | `EducationUnitDirectory` |
| organization | `users :: persistence` | `users` | `EducationUnitDirectory` |
| learningoutcomes | `lms :: persistence` | `lms` | `LmsStudentScopeLookup` |

| timekeeping | `users :: persistence` | `users` | `UserDirectoryPort`, `EducationUnitDirectory`, `EmployeeDirectory`, `UserPlacementDirectory` |
| calendar | `users :: persistence`, `lms :: persistence`, `curriculum :: persistence` | `users`, `lms`, `curriculum` | `UserDirectoryPort`, `EducationUnitDirectory`, `LmsClassDirectory`, `LmsStudentScopeLookup`, `CurriculumCatalogDirectory` |

Still importing `users :: persistence`: auth, authorization, elearning, lms, school (and lcms,
platform). Read-only callers should move to the ports above; modules that write education units
(school, the lms seed) need a command port first.
