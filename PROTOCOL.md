# TuxedoSSH Protocol (version 1)

TuxedoSSH is an SSH client that displays **JSON-described interfaces** from the server in addition to the terminal. The server writes *blocks* to the session's normal output; the app removes them from the stream, builds the matching interface, and sends the user's actions back as JSON lines.

Everything that is not a block remains ordinary terminal text (including ANSI colors) and is displayed in the **Raw** tab.

## 1. Block framing

```
ESC ] 7770 ; <json> BEL            ESC = 0x1B, BEL = 0x07
ESC ] 7770 ; <json> ESC \          the "ST" terminator is accepted too
```

- This is an OSC (Operating System Command) sequence: an ordinary terminal that does not recognize it ignores it, so a script emitting blocks remains usable in a regular terminal.
- `<json>` is **a JSON object** (UTF-8). It must contain **no raw BEL or ESC**: in valid JSON these characters are written `\u0007` and `\u001b` anyway (this is what `json.dumps` and `sm_esc` do). Internal line breaks must be written `\n`.
- The **JSON5** format is accepted only when the user enabled it, either in the general settings or for the current connection (`Enable JSON5` > `Use general setting`). The default remains **strict JSON**. JSON5 allows `//` and `/* */` comments, trailing commas, unquoted keys, single quotes, hexadecimal / signed / `.5` numbers, `Infinity` and `NaN`, as well as extended escapes. Comments must never contain raw BEL or ESC bytes: those bytes end the block before parsing.
- Maximum block size: 1 MiB. Larger blocks are ignored and reported in the Raw tab.
- The stream may be split anywhere between two reads: the app reassembles the pieces.
- A block with invalid JSON is not silently lost: the app displays an "Invalid JSON block" card (with the cause and the beginning of the faulty text) and a line in the Raw tab.

## 2. Block content: the screen

```json
{
  "v": 1,
  "id": "menu",
  "title": "Main menu",
  "mode": "replace",
  "reset": false,
  "widgets": [ ... ]
}
```

| Field     | Default      | Role |
|-----------|--------------|------|
| `v`       | 1            | Protocol version (informational). |
| `id`      | `"main"`     | Screen identifier. A block with an already displayed `id` **updates** that screen. |
| `title`   | —            | Card title. **Omitted: the current title is kept**, in `replace` as well as in `append`. `null`: removes the title. |
| `mode`    | `"replace"`  | `replace`: replaces the elements. `append`: appends to the end. `clear`: removes the screen. |
| `icon`    | —            | Icon shown to the left of the card title (section 3, "Icons"). **Omitted: the current icon is kept.** `null`: removes it. |
| `reset`   | `false`      | `true`: forget values already entered in this screen's fields. |
| `widgets` | —            | List of widgets (section 3). |
| `ping`    | `false`      | `true`: the app replies with `hello` (section 4). |
| `exit`    | —            | Exit command, see below: `"session"` (or `true`) closes the session and returns to the connection list; `"app"` also closes the app. Any other value is ignored. |

Notes:
- Screens are displayed in order of first appearance. A **new** screen scrolls the view to it; updating an existing screen does not move the view.
- Entered values are kept across updates of the same screen as long as the widget `id`s do not change. They are cleared by `mode: "clear"` or `reset: true`.
- A block without `widgets` (for example `{"v":1,"ping":true}`) creates no screen.
- **Exit command**: `{"v":1,"exit":"session"}` asks the app to close the current session and return to the connection list (like the *Close* button), without confirmation; `{"v":1,"exit":"app"}` also closes the app. Send it last, just before the end of the script: closing is immediate and any following blocks are lost. It may accompany a screen in the same block, but that screen disappears immediately with the session. If several commands arrive in the same data batch, `"app"` wins. An invalid JSON block never produces an exit command. This command only comes from a server the user voluntarily connected to (the same trust as the rest of the protocol); it can close only TuxedoSSH itself.
- A block without `widgets` is ignored **even if it has a `title`**: to change or remove the title without touching the content, send `{"id":"x","title":null,"mode":"append","widgets":[]}`.
- A block that is itself a widget (has a `type` but no `widgets`) is accepted as a single-widget screen. Beware: the block's `id` field is then read as the **screen identifier**. A widget that has its own `id` (`button`, `input`, `select`, `checkbox`) cannot therefore be sent alone without renaming the screen: place it in `widgets`.
- Unknown widgets: displayed in gray as "(unknown widget: …)", never an error. Unknown fields: ignored. A future protocol version can therefore add widgets without breaking older apps.

## 3. Widgets

Each widget is an object with a `type` field.

### `text`
```json
{"type":"text","text":"Hello","style":"normal"}
```
`style`: `normal`, `title`, `subtitle`, `muted`, `error`, `success`, `warning`, `code` (monospaced font, shaded background).

### `divider`
```json
{"type":"divider"}
```

### `table`
```json
{"type":"table","columns":["Disk","Size"],"rows":[["sda","1T"],["sdb",500]]}
```
Cells are converted to text (`null` → empty). Horizontal scrolling when the table is wide.

### `kv` (label / value pairs)
```json
{"type":"kv","items":{"Kernel":"6.18","Load":"0.4"}}
{"type":"kv","items":[["Kernel","6.18"],{"k":"Load","v":"0.4"}]}
```

### `button`
```json
{"type":"button","label":"Reboot","id":"reboot","style":"danger","confirm":"Really?"}
{"type":"button","label":"Disks","send":"lsblk","newline":true}
```
| Field     | Default      | Role |
|-----------|--------------|------|
| `label`   | `id`         | Button text. |
| `id`      | `label`      | Identifier returned in the `click` event. |
| `style`   | `primary`    | `primary`, `secondary`, `outline`, `danger`. |
| `send`    | —            | **When present**, the button sends this text as-is to the session (followed by `\n` if `newline` is not `false`): the shell executes it like a typed command. No `click` event is emitted. |
| `newline` | `true`       | With `send`: whether to append a final Enter. |
| `confirm` | —            | `true` or a message: asks for confirmation before the action. With `true`, the default message is provided by the app, in the user's language. |
| `icon`    | —            | Icon shown before the label, and in the confirmation dialog (see "Icons" below). |

Consecutive buttons are grouped on the same line (wrapping to the next line if needed).

#### Icons (PNG and SVG)

The `icon` field of a `button` or a screen is a string in one of these three forms:

| Form | Example |
|---|---|
| Base64 PNG | `data:image/png;base64,iVBORw0KGgo…` |
| Base64 SVG | `data:image/svg+xml;base64,PHN2ZyB4bWxucz0i…` |
| Raw SVG | `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24">…</svg>` |

Rules:
- The image is drawn in a square (20 dp on a button, 32 dp on a card title or a confirmation dialog), preserving aspect ratio; an SVG needs a `viewBox` or `width` / `height` to be scaled. Colors come from the image (no tint is applied).
- An icon is limited to 200,000 characters (including base64), and the whole block to 1 MiB: keep icons small, a few kilobytes are enough. A PNG larger than 4 million pixels is rejected.
- An invalid icon (other image type, bad base64, too large, unreadable image) is **ignored without an error**: the button or card displays normally, without an icon.
- SVG scripts and external resources are neither executed nor loaded.
- Server libraries provide `sm_icon_file` / `sm.icon_file` / `sm.iconFile`, which read a `.png` or `.svg` file and produce the expected string.

### `input` (text field)
```json
{"type":"input","id":"name","label":"Name","default":"x","placeholder":"…","secret":false,"numeric":false}
```
`secret` masks the input; `numeric` opens the numeric keypad. The value is sent with `click` events.

### `select` (choice list)
```json
{"type":"select","id":"mode","label":"Mode","options":["a",{"label":"Full","value":"full"}],"default":"a"}
```
An option is a string or `{label, value}`. Without `default`, the first option is selected.

### `checkbox`
```json
{"type":"checkbox","id":"dry","label":"Dry run","default":true}
```

### `progress`
```json
{"type":"progress","label":"Copy","value":0.4,"text":"40%"}
{"type":"progress","label":"Waiting"}
```
`value` from 0 to 1 (or `percent` from 0 to 100). Without a value: indeterminate bar. To animate it, re-emit the screen with the new value.

## 4. Messages from the app to the server

Each message is **one strict JSON line terminated by `\n`**, written to the session's standard input. The server reads it like any line typed at the keyboard. Even when JSON5 is enabled for received blocks, the app never writes JSON5.

### `hello` (reply to `ping`)
```json
{"event":"hello","app":"TuxedoSSH","protocol":1}
```
Used to detect whether the app is present: emit `{"v":1,"ping":true}` then wait a few seconds for `hello`; with no reply, fall back to a conventional text interface.

### `click` (button without `send`)
```json
{"event":"click","screen":"form","button":"submit","values":{"name":"backup","mode":"fast","dry":true}}
```
`values` contains, for the button's screen, the current value of each `input` (string), `select` (the option's `value`, string) and `checkbox` (boolean) that has an `id`.

## 5. Server-side best practices

1. **Disable echo** (`stty -echo`) during the dialog, otherwise the app's JSON lines also appear in the Raw tab and in terminal history. Restore it on exit (`NoEcho` in `tuxssh.py` does this).
2. **Detect the app** with `ping`/`hello` rather than assuming it is present.
3. **Ignore lines that are not JSON** when reading input (the user may also type in the Raw tab).
4. **One card per subject**: use stable `id`s and update the card instead of creating a new one every time.
5. **Do not put secrets in a block**: they appear in the Raw tab.

## 6. Automatic tab switching

- On connection, the **Interpreted** tab is shown.
- If no valid JSON block arrives (and the user does nothing) for the delay set in *Settings → No-JSON delay* (10 s by default, `0` = never), the app switches to the **Raw** tab.
- As soon as a valid JSON block arrives, it switches back to the Interpreted tab (can be disabled in settings).
- A manual tab choice, typing or a click restarts the delay.

## 7. Server examples

The [`server/`](server/) folder contains a small emitting library (`tuxssh.sh`, `tuxssh.py`, `tuxssh.js`) in bash, Python and Node.js, and the same examples in each language:

- `salut.*`: a "first name" field and two buttons;
- `monitor.*`: a system monitor that updates;
- `demo_complete.*`: **every case in this document** (each widget and each of its fields, the three screen modes, `reset`, `ping`/`hello`, both terminators, invalid JSON, oversized block, colored raw text…).

`tools/coverage.py` automatically checks, on the raw output of the three `demo_complete` scripts, that every case listed here is emitted (see `tools/run_demos.sh`).
