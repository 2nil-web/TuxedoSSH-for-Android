# TuxedoSSH for Android — TuxedoUI protocol v1 implementation profile

**English** · [Français](PROTOCOL.fr.md)

> **Normative specification:** [TuxedoUI protocol — version 1](https://github.com/2nil-web/TuxedoUIProtocol/blob/master/PROTOCOL.md) ([Français](https://github.com/2nil-web/TuxedoUIProtocol/blob/master/PROTOCOL.fr.md) · [Español](https://github.com/2nil-web/TuxedoUIProtocol/blob/master/PROTOCOL.es.md)). Local copy: `../00-TuxedoUIProtocol/PROTOCOL.md`.
>
> This document is **not normative**. It describes the subset implemented by TuxedoSSH for Android and names, for each point, the section(s) of the reference it is based on. Where the two disagree, the reference specification prevails.

In reference terms (§0), TuxedoSSH for Android is a **Tuxedo engine**: it parses, validates, lays out minimally, renders and dispatches events. The server-side script that emits documents is the **requester**. The implemented transport is the optional terminal-stream binding (§1.1); strict JSON is the base format and JSON5 input is opt-in (§1.3).

The core corresponds broadly to **Level A (“Static”)** of the reference [conformance levels](https://github.com/2nil-web/TuxedoUIProtocol/blob/master/README.md#conformance-levels), with the gaps listed in §8. Levels B, C and D are not implemented and are not claimed.

---

## 1. Transport and framing (reference §§1, 1.1, 1.3)

The transports and framings described in the reference are indicative and not exhaustive: an implementer MAY specify another transport or framing, provided its operation is documented and the declared document and reply formats are preserved (§1). TuxedoSSH for Android implements one binding: documents are OSC blocks in the SSH output stream; replies are written to standard input as one line per message. The *Raw* view is a client UI detail, not part of the protocol.

```text
ESC ] 7770 ; <payload> BEL          ESC = 0x1B, BEL = 0x07
ESC ] 7770 ; <payload> ESC \        the ST terminator is also accepted
```

- OSC (Operating System Command) is a general terminal control sequence; `7770` is an application-specific identifier for this optional binding, not a product-specific format.
- `<payload>` MUST be a UTF-8 object: strict JSON by default, or JSON5 when explicitly enabled. It MUST NOT contain raw `BEL` or `ESC`; in JSON these are `\u0007` and `\u001b`, and line breaks are `\n` (§1.1).
- Maximum block size: **1 MiB** (currently counted in UTF-16 characters by this implementation). Oversized blocks are ignored and reported as a diagnostic. The stream may be split anywhere between two reads; fragments are reassembled.
- Invalid document data is never silently dropped: the engine displays a diagnostic card with the cause and the beginning of the faulty text (§1.1).
- **Strict JSON is the base data format and the default, for documents and replies** (§1.3). JSON5 input is enabled globally in **Settings** or for one connection (`Use general setting` / `Enable JSON5` / `Strict JSON`). It accepts comments, trailing commas, unquoted keys, single quotes, hexadecimal / signed / leading-dot numbers, `Infinity`, `NaN` and extended escapes; ES6 `\u{...}` escapes are rejected. HJSON is not implemented. The enabled dialect is therefore documented explicitly, as §1.3 requires.
- Replies are strict JSON objects, one per line. The engine does not announce `replyFormat`; by §1.3 and §7 this means the strict JSON default applies.

## 2. Document (reference §§2.1, 2.2, 2.3)

```json
{
  "v": 1,
  "spec": "tuxedo-ui/1",
  "id": "menu",
  "title": "Main menu",
  "mode": "replace",
  "reset": false,
  "widgets": []
}
```

`v` is informational (§2.1). `spec` is the optional specification identifier defined in §2.1; it MAY be present and is otherwise ignored like any unknown field. The server libraries in [`server/`](server/README.md) do not emit it yet.

| Field | Status in this implementation | Reference |
|---|---|---|
| `id` (default `"main"`) | Implemented; reusing an id updates the screen | §2.1, §2.2 |
| `title`, `icon` | Implemented: omitted = keep, `null` = remove | §2.1, §2.3 |
| `mode` | `replace`, `append`, `clear` implemented (values are case-insensitive); `update` is **not** implemented | §2.1, §2.2 |
| `reset` | Implemented: clears previously entered values | §2.1 |
| `widgets` | Implemented; a widget used as document root is accepted as a one-widget screen | §2.2 |
| `ping`, `exit` | Implemented (`exit`: `true`/`"session"`/`"app"`; `"app"` wins in a batch) | §2.1, §7 |
| `layout`, `theme`, `state`, `on`, `scripts`, `meta` | Ignored without error; no rendering effect | §2.1, §3, §5 |
| unknown fields | Ignored (forward compatibility) | §2.2 |

Screens appear in order of first appearance; a new screen scrolls to it, an update does not. Entered values are preserved while widget ids stay stable, and cleared by `clear` or `reset` (§2.2). A block without `widgets` creates no screen.

### Icons (§2.3)

The `icon` field of a screen or button accepts a base64 PNG data URI, a base64 SVG data URI or raw SVG. The image is drawn in a square (20 dp on a button, 32 dp on a title or dialog), preserving aspect ratio; an SVG needs a `viewBox` or `width`/`height`. Maximum icon size: 200,000 characters; PNGs above 4 megapixels are rejected. Icons that cannot be decoded produce no icon rather than an error; SVG scripts and external resources are not loaded. The server libraries provide `sm_icon_file` / `sm.icon_file` / `sm.iconFile` helpers.

## 3. Widgets (reference §4)

Each widget is an object with a `type`; unknown widgets are shown as “(unknown widget: …)” and never cause an error (§2.2, §4). Implemented types:

- `text` with styles `normal`, `title`, `subtitle`, `muted`, `error`, `success`, `warning`, `code` (§4);
- `divider`, `table` (horizontal scrolling, `null` cells → empty), `kv` (object or list form) (§4);
- `button` with `label`, `id`, `style`, `send`, `newline`, `confirm`, `icon` (§4). With `send`, the text is written to the session and **no** `click` is emitted; consecutive buttons are grouped on one line;
- `input` (`secret` masks the entry, `numeric` opens the numeric keypad), `select` (string or `{label, value}` options), `checkbox`, `progress` (`value` 0–1 or `percent` 0–100, indeterminate without a value) (§4). `secret: true` and `numeric: true` are the synonyms defined in §4; the newer `kind` field is not read yet.

Not implemented: the `image` widget, `table.dense`, `input.kind`, `{{state.key}}` / `{{values.key}}` interpolation (§4), and the common layout fields `span`, `order`, `show`, `hide`, `grow`, `class` (§3.3). Containers `row`, `column`, `grid`, `tabs` (§3.4) are not supported: their children are not rendered.

## 4. Messages to the requester (reference §7)

Each reply is one object terminated by `\n` on the return channel; strict JSON applies because no `replyFormat` is declared (§1.3, §7).

```json
{"event":"hello","app":"TuxedoSSH","protocol":1}
```

```json
{"event":"click","screen":"form","button":"submit","values":{"name":"backup","mode":"fast","dry":true}}
```

`hello` is the reply to `{"v":1,"ping":true}` and is used to detect the engine before emitting blocks (§7, §8). `click` carries the target as `button`, the alias permitted by §7 for click events, and `values` holds the current value of every `input`, `select` and `checkbox` with an `id` on that screen (§7). No other event is emitted yet; `change`, `custom`, `viewport` and `t` are not implemented (§§5.1, 7). The `exit` command is handled as a document field (§2.1) and closes the session or the app.

## 5. Requester-side practices (reference §8)

The general recommendations of §8 apply: detect the engine with `ping`/`hello` instead of assuming it is present, use stable ids and update one card per subject, never put secrets in a block, and keep icons small. When the SSH terminal binding of §1.1 is used, two additional practical points apply to the *server-side script* (not to the protocol):

- disabling terminal echo during the dialogue prevents reply lines from being echoed into the terminal stream (`NoEcho` in `tuxssh.py`, `sm_echo_off` in `tuxssh.sh`);
- a requester reading that stream MAY ignore lines that are not JSON, since the user may also type in the terminal.

## 6. Client-specific behaviour (outside the reference specification)

- The *Interpreted* view is shown on connection. If no valid document arrives for the configured delay (*Settings → No-JSON delay*, 10 s by default, `0` = never), the client switches to the *Raw* view; a valid document switches it back (can be disabled). Manual input restarts the delay. This is a UI choice, not a protocol rule.
- A session can be restarted by pulling the session screen down; a banner offers *Reconnect* when the session ends.

## 7. Examples and conformance harness (reference §9)

The [`server/`](server/README.md) folder provides emitting/reading libraries in bash, Python and Node.js, with `salut`, `monitor` and `demo_complete` examples, plus a hand-written JSON5 example. These examples illustrate **this implementation profile**, not every feature of the reference specification; they are provided for illustration only.

Reference §9 requires a conformance harness for each conformance level an implementation claims. This repository provides `tools/CoreSelfTest.kt`, `tools/Conformance.kt` with `tools/scenarios/*.steps`, and `tools/coverage.py`; they check the cases of this profile (transport, JSON/JSON5, widgets, values, icons, `exit`) against the real engine core. They do **not** exercise the TuxedoUI features listed as unimplemented in §8.

## 8. Gaps with respect to TuxedoUI protocol v1

| Missing or partial feature | Reference section | Consequence |
|---|---|---|
| `spec` not emitted; `hello` has no `spec`, `engine`, `replyFormat`, `languages` or `viewport` | §2.1, §5.4, §7 | Interoperability limited; `languages` is a MUST in §5.4 |
| `mode: "update"` falls back to a full replacement | §2.2 | A patch can silently discard widgets |
| `layout`, breakpoints, spans, ordering, visibility, containers | §3 | No responsive layout (Level B) |
| `theme`, `state`, interpolation, `on`, `scripts`, context API, language hosts | §§2.1, 4, 5 | No scripting (Level C) |
| File mode and `mount`/`unmount` | §1.2 | Not supported (Level D) |
| `image`, `input.kind`, `table.dense` | §4 | Rendered as unknown or ignored |
| `change` and other events | §5.1, §7 | Only `click` is emitted |

TuxedoUI protocol v1 is released under the MIT licence; its logo is Copyright © Denis LALANNE (see the reference [`assets/README.md`](https://github.com/2nil-web/TuxedoUIProtocol/blob/master/assets/README.md)). This document and the examples it describes are provided under the same licence.
