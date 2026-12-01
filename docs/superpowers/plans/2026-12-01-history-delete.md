# History Delete Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Let the user delete a single sit from History or a single night from Night history, with Undo.

**Architecture:** A pure `PendingDeletion` in `core/common` hides the rows the user deleted. While Undo is still possible it holds back the real delete, then commits it on `@ApplicationScope`. Each history ViewModel combines it with its repository flow. A shared `DeletableRow` in `core/designsystem` provides the swipe, long-press menu and TalkBack action.

**Tech Stack:** Kotlin, Compose Material3 `SwipeToDismissBox`, Hilt, Room, JUnit 4 + Robolectric + Truth.

**Spec:** `docs/superpowers/specs/2026-12-01-history-delete-design.md`

## Global Constraints

- No INTERNET permission, no `!!`, JUnit 4 only.
- Run `./gradlew spotlessApply assembleDebug testDebugUnitTest lintDebug` before committing.
- Update the README Features in the same commit.

## Review Focus

- **Deleting a second row while the first is pending:** the first is committed, and both stay hidden.
- **Leaving the screen while the snackbar shows:** the delete is still committed (`commitPending`, called from `onCleared`).
- **After a commit:** the row must not flash back before Room re-emits, so committed ids stay hidden.
- **Undo:** brings the row back unchanged, with the same id and, for nights, the same memos.
- **Totals:** the totals line excludes hidden rows.

---

### Task 1: `PendingDeletion` (core/common)

**Files:**
- Create: `core/common/src/main/kotlin/dev/zen/core/common/PendingDeletion.kt`
- Test: `core/common/src/test/kotlin/dev/zen/core/common/PendingDeletionTest.kt`

**Interfaces:** Produces the class `PendingDeletion(scope: CoroutineScope, commit: suspend (Long) -> Unit)` with:
- `hiddenIds: StateFlow<Set<Long>>`
- `pendingId: StateFlow<Long?>`
- `request(id: Long)`
- `undo()`
- `commitPending()`

- [ ] **Step 1: Write the failing tests.** Each test names one case:
  - `request_hidesAndHoldsTheCommit`
  - `undo_restoresWithoutCommitting`
  - `commitPending_commitsOnceAndKeepsItHidden`
  - `secondRequest_commitsTheFirst`
  - `commitPending_withNothingPending_doesNothing`
- [ ] **Step 2: Implement and run the tests until they pass.**

### Task 2: Sit History Delete (feature/sequences)

**Files:**
- Modify:
  - `SessionHistoryRepository` (add `delete(id)`)
  - `FakeSessionHistoryRepository`
  - `HistoryViewModel`: inject `@ApplicationScope`, add `pendingName`, `delete`, `undoDelete`, `commitDelete` and `onCleared`
  - `HistoryScreen`: snackbar and `DeletableRow`
  - strings
- Create: `core/designsystem/.../component/DeletableRow.kt`
- Test:
  - `HistoryViewModelTest`: delete hides and totals drop; undo; commit on dismiss; commit on clear
  - `SummaryAndHistoryScreenTest`: swipe calls delete; snackbar Undo; TalkBack action

### Task 3: Night History Delete (feature/liminal)

The same as Task 2, using `NightHistoryRepository.deleteNight`.

### Task 4: Gate, Docs, Commit, Install

- Deviations note and README Features.
- Run the gate.
- One `feat` commit.
- Install on the Pixel.
