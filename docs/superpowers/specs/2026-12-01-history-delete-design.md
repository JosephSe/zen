# Delete Records from History

**Status:** approved 2026-12-01 (short design).

## Intent

Let the user remove individual records from history, for example test sits or abandoned nights, so they stop counting toward the totals and Insights.

## Goals

- Delete one sit from **History** (Sequences) and one night from **Night history** (Liminal).
- Make deletion easy to undo. A mistaken swipe must not lose data.
- Keep it accessible: TalkBack gets a *Delete* custom action on each row.

## Non-goals

- Bulk or multi-select delete, and "clear all".
- Editing a record.

## Approaches

1. **Swipe or long-press, then a snackbar with Undo, deleting only when the snackbar goes away (picked).** This matches how the Sequences list deletes, and Undo brings a row back with its id and memos unchanged.
2. Delete straight away and re-insert on Undo. Rejected: night memos are files, so they would have to be kept aside, and the row's id would change.
3. A confirmation dialog. Rejected: it adds a step to every delete, and the Sequences list already uses the snackbar pattern.

## Design

- The ViewModel holds a `pendingDelete` id. Rows with that id are hidden from the list and the totals.
- When the snackbar is dismissed or times out, the ViewModel calls the repository's delete. When the screen is left, `onCleared` commits the pending delete too.
- A second delete while one is pending commits the first.
- **Sits:** add `SessionHistoryRepository.delete(id)`, which calls `SessionLogDao.deleteById`.
- **Nights:** reuse `NightHistoryRepository.deleteNight(id)`, which also removes the night's memos.
- **UI:** a `SwipeToDismissBox` (end-to-start) on each row, a long-press menu with *Delete*, a *Delete* custom accessibility action, and a snackbar reading "Deleted · {name}" with *Undo*.

## Left to the builder

The exact strings, swipe background styling and test tags.
