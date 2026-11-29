# The graph format

A diagram in a knowledge base is one JSON file,
`.graphs/<name>.json` at the root of the repository, `<name>` in
kebab-case like a note's file name. vademo lists every file there on a
knowledge base's Diagrams tab, draws it, edits it, and shows it inside a
note wherever the note writes `![[name]]`.

The file says what the boxes and arrows are, never where they go: the
layout is automatic. An agent writes the file by hand, with no
coordinates to compute.

## The file

```json
{
  "version": 1,
  "title": "Payments architecture",
  "direction": "LR",
  "nodes": [
    { "id": "backend", "label": "Backend", "kind": "group" },
    { "id": "api", "label": "Payments API", "tag": "service", "parent": "backend",
      "notes": "Axum, stateless.", "ref": { "path": "src/api.rs", "line": 40 } },
    { "id": "ledger", "label": "Ledger", "tag": "database", "status": "changed" }
  ],
  "edges": [
    { "id": "e1", "source": "api", "target": "ledger", "label": "SQL", "style": "dashed" }
  ]
}
```

### The diagram

| Key | Holds |
|-----|-------|
| `version` | `1`, the only version. |
| `title` | What the diagram shows. The Diagrams tab lists it by this, else by its file name. |
| `direction` | `LR` (left to right, the default) or `TB` (top to bottom). |
| `legend` | Optional: what the box colours mean (below). |
| `nodes` | The boxes and groups. |
| `edges` | The arrows. |

### A box (`nodes`)

Only `id` is required.

| Key | Holds |
|-----|-------|
| `id` | Unique in the file. Arrows and `parent` name it. |
| `label` | What the box says; its `id` when there is none. |
| `kind` | `node` (the default) or `group`. A group holds the boxes that name it as `parent`. |
| `parent` | The group this box sits in. Groups nest to any depth; a group inside itself, directly or through others, is refused. |
| `tag` | A short word drawn as a chip: `service`, `database`, `paper`. |
| `notes` | A sentence or two, shown when the box is opened. |
| `ref` | What the box stands for: `{ "path": "...", "line": 40 }`, the path read from the repository root, `line` optional and counted from 1. In a knowledge base, a box whose `ref` names a note opens that note. |
| `folder` | Where the box's work is done, such as a worktree. |
| `status` | `added`, `changed`, `removed` or `unreachable`, for a diagram of a change. It colours the border and is written as a word too, so colour is never the only sign. |
| `category` | A legend entry's `id`. |
| `position`, `size` | Optional fixed place and size, relative to the parent group. Leave them out: see "Where the boxes sit". |

### An arrow (`edges`)

Only `source` and `target` are required; an arrow without an `id` is given
one when the file is next saved.

| Key | Holds |
|-----|-------|
| `id` | Unique among the arrows. |
| `source`, `target` | The `id`s of the two boxes or groups it joins. |
| `label` | A word or two along the arrow. |
| `style` | `solid` (the default) or `dashed`. |

Cycles are allowed.

### The legend

A legend explains one thing the boxes do not show otherwise (an owner, a
layer, a risk). It is a list of `{ "id", "label" }` entries, at most
eight, and a box takes one as its `category`. The file never names a
colour: an entry's colour is its place in the legend, one of eight hues
45 degrees apart, in this order: 225, 315, 180, 270, 75, 30, 135 and 0.
Removing an entry moves the ones after it to the earlier colours. A
second dimension is a second diagram.

### Key order

Editors write keys in this order, with two-space indents and a final
newline, so that a file edited in two places differs only where something
changed:

- the diagram: `version`, `title`, `direction`, `legend`, `nodes`, `edges`;
- a box: `id`, `label`, `kind`, `parent`, `tag`, `notes`, `ref`, `folder`,
  `status`, `category`, `position`, `size`;
- an arrow: `id`, `source`, `target`, `label`, `style`;
- a legend entry: `id`, `label`.

## What makes a file invalid

vademo refuses to save an edit that leaves any of these, and says which
box or arrow is at fault:

- a `version` other than 1;
- a box with an empty `id`, or an `id` used twice;
- a `ref` with an empty `path`, or `line` 0;
- an empty `folder`;
- more than eight legend entries, a legend `id` used twice, or an entry
  with no `label` (say what its colour means);
- a `category` the legend does not name;
- a `parent` that is not a box, or not a group;
- a group inside itself, through its parents;
- an arrow `id` used twice, or an arrow naming a box that does not exist.

Writers should also refuse keys they do not know, so that a misspelt key
(`from` for `source`) is caught instead of giving a different diagram.
vademo reads leniently: it skips unknown keys and unknown words
(a new `status`, say) so that a file from a newer writer still shows.

## Where the boxes sit

The file is committed, so editors never write a place into it. Each
group's contents are laid out first, innermost groups first, in a
layered layout along `direction`; then each group is placed as one box in
the group around it. An arrow that would cross a box bends round it.

Where a box is dragged is kept by the editor on that device only (vademo
keeps it in the app's own storage), so dragging is never a git change. A
`position` already in the file is kept when an edit is saved, and dropped
only when its box changes group, since it is relative to the group.

## In a knowledge base

- Give boxes no `position`.
- A box that stands for a note links to it with
  `"ref": { "path": "<topic>/<note>.md" }`.
- Show the diagram in a note with `![[name]]`. `![[...]]` is only for
  diagrams; `[[...]]` stays a link to a note.
- A diagram is committed like a note.
