# Issue labels and titles

Every issue in `rmakowiecki/Morpheus` follows these rules when it is created and whenever it is changed. Pull requests carry none of these labels: a PR links its issue with `Closes #n`. The one label a PR may carry is `breaking`, which `.github/release.yml` reads to group the release notes.

## Required labels

Every issue carries:

- exactly one **type** label;
- at least one **area** label, from the files the work touches;
- a **platform** label only when the work is specific to that platform;
- exactly one **state** label, except an epic, which carries none.

| Group | Labels | Colour | Meaning |
|---|---|---|---|
| Type | `type:feature` | `1d76db` | New behaviour or a change to existing behaviour |
| | `type:bug` | | Something does not work as described |
| | `type:perf` | | Faster or lighter, with no change in behaviour |
| | `type:chore` | | Refactor, build, tooling or other work with no change in behaviour |
| | `type:docs` | | Docs, ADRs or the glossary only |
| Area | `area:library` | `5319e7` | `morpheus/` |
| | `area:tuner` | | `morpheus-tuner/` |
| | `area:samples` | | `samples/` and `morpheus-playground/` |
| | `area:tooling` | | `scripts/`, `build-logic/`, `config/` and CI |
| Platform | `platform:wasm` | `0e8a16` | The browser (wasmJs) |
| | `platform:android` | | Android |
| | `platform:desktop` | | Desktop JVM |
| | `platform:ios` | | iOS, not built yet |
| State | `needs-triage` | `fbca04` | The user has not evaluated it yet |
| | `needs-info` | | Waiting for more information |
| | `ready-for-agent` | | Fully specified, ready for an agent to build |
| | `ready-for-human` | | Needs a human to build it |
| Hierarchy | `epic` | `d93f0b` | A spec built only through its sub-issues |
| Release notes | `breaking` | `b60205` | PRs only: breaks the public API or a consumer's build |
| Close reason | `wontfix` | `ffffff` | Added only when closing as not planned; it is not a state |

Any new label joins one of these groups, uses the group's colour and carries a description.

### State

- An issue an agent files on its own, such as a bug found during other work or a follow-up, starts as `needs-triage`.
- An issue filed through the issue forms starts as `needs-triage`.
- A ticket cut from a grilled spec starts as `ready-for-agent` or `ready-for-human`.
- Only the user moves an issue out of `needs-triage`.
- Labels stay as they are when an issue closes.

### Mapping for the triage skills

The mattpocock skills speak in roles. Their state roles are the state labels above, under the same names. Their category roles map as follows: `bug` is `type:bug`, and `enhancement` is `type:feature`.

## Epics and tickets

An **epic** is a spec built only through its tickets, which are native GitHub sub-issues.

- It carries `epic`, one type label and the union of its tickets' area and platform labels. It carries no state label, so no agent picks it up.
- Its title starts with a **tag** in brackets: 1–2 words, unique among open epics, and the glossary's spelling of a `CONTEXT.md` term where one fits. Example: `[Masks] Custom shapes from images and vectors`.
- It closes when its last ticket closes.

A **ticket** is a native sub-issue of exactly one epic. It has no sub-issues of its own.

- It carries its own type label, its own area and platform labels and one state label, never `epic`.
- Its title starts with the epic's tag and its position in build order, out of the epic's ticket count: `[Masks 2/5] Mask shape from a raster image`. Ticket 1 is built first.
- Adding a ticket to an epic renumbers the titles of every sibling (`1/3` becomes `1/4`).

A **standalone issue** follows the ticket rules but has no parent and no bracket in its title.

Order between tickets is GitHub's native `blocked_by` dependency, never a label or a body line.

## Commands

```sh
# Create
gh issue create --title "[Tag 1/3] ..." --label type:feature,area:library,ready-for-agent --body-file body.md

# Change labels or title
gh issue edit <n> --add-label <label> --remove-label <label> --title "..."

# Link a ticket to its epic (sub_issue_id is the ticket's database id, not its number)
gh api --method POST repos/rmakowiecki/Morpheus/issues/<epic>/sub_issues -F sub_issue_id=$(gh api repos/rmakowiecki/Morpheus/issues/<ticket> --jq .id)

# Record that a ticket waits for another
gh api --method POST repos/rmakowiecki/Morpheus/issues/<ticket>/dependencies/blocked_by -F issue_id=$(gh api repos/rmakowiecki/Morpheus/issues/<blocker> --jq .id)

# List an epic's tickets
gh api repos/rmakowiecki/Morpheus/issues/<epic>/sub_issues --jq '.[] | "#\(.number) \(.title)"'

# Close as not planned
gh issue close <n> --reason "not planned" && gh issue edit <n> --add-label wontfix
```
