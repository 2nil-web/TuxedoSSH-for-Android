# TuxedoSSH for Android

**Give your SSH session a smart and fancy look !**

**English** · [Français](README.fr.md) · [Español](README.es.md)


*If you want the PC version, Linux or Windows, [go there](https://github.com/2nil-web/TuxedoSSH).*

![](SmartTuxSSH.png "TuxedoSSH")

## The starting point

The initial idea was to have an Android app allowing to run some commands through a SSH session and have the possibility to interact with the results of these commands through a configurable and customizable GUI.

I first tried various apps that seemed to meet my view such as "SSH Button" or "SSH Command Widget" ... But none of them satisfied my wishes or else were partly or totally in paid access, which results the same to me, as I am not willing to pay for that.

I hence decided to sollicitate an AI to build this kind of application for me. And after few iterations, achieved to obtain something that, at least for me, satisfies the needs.

The result is an app that interpret the outputs of an SSH server side bunch of commands that may be embeded in scripts or programs of any kind. The only constraint is that this output must be in the form of JSON data.

And yes, this may be seen as a (very limited) web browser, but through an SSH session and with JSON data as the language for defining and structuring its client-side interface, the choice of the server-side language remaining completely open *(see the examples provided ...)*

After this little sidetracking/digression, lets start with ...

## The formal presentation

An SSH client for Android that interprets JSON blocks emitted by the server to build an interactive interface (buttons, input fields, tables, lists, checkboxes, progress bars), with a raw terminal view for classic shells.

- Normative specification: [TuxedoUI protocol version 1](https://github.com/2nil-web/TuxedoUIProtocol/blob/master/PROTOCOL.md) (`"spec": "tuxedo-ui/1"`; local copy: `../00-TuxedoUIProtocol/PROTOCOL.md`). The [PROTOCOL.md](PROTOCOL.md) in this repository is a **non-normative implementation profile**: it lists the supported subset and, for each point, the section of the reference it is based on ([French profile](PROTOCOL.fr.md)). [TuxedoSSH for PC](https://github.com/2nil-web/TuxedoSSH) implements the same TuxedoUI protocol version 1 subset.
- **Strict JSON is the base data format and the default** for documents and replies (reference §1.3). JSON5 input is opt-in: enable it in **Settings** or for one connection only (`Use general setting` / `Enable JSON5` / `Strict JSON`). The accepted grammar is JSON5 (ECMAScript 5.1): comments, trailing commas, unquoted identifiers, single quotes, hexadecimal numbers, `\uXXXX` escapes and JSON5 whitespace/line terminators; ES6-only `\u{...}` escapes are not accepted. HJSON is not implemented. Replies are strict JSON lines; no `replyFormat` is announced, which the reference defines as the default (§§1.3, 7). See [PROTOCOL.md](PROTOCOL.md) §§1–4.
- Server examples in **bash, Python and Node.js**: [server/](server/README.md) (emitting library, `salut`, `monitor`, and `demo_complete`, which illustrates every case of this implementation profile)
- App languages: English, French, Spanish, German, Italian, Portuguese, Arabic and Simplified Chinese, with an in-app selector (immediate and persistent) as well as Android's per-app setting on 13+
- License: MIT

## Build and install (Windows 11)

Requirements: Android Studio (it provides JDK 17, the SDK and `adb`).

1. In the SDK Manager, install **Android SDK Platform 36** and **Build-Tools 36.0.0** (the project uses `compileSdk = 36`). If a license is missing, Gradle says so: accept it.
2. Open the `TuxedoSSH` folder in Android Studio (*Open*) and wait for the Gradle sync.
3. Plug in the phone (USB debugging enabled) and press *Run*. Or from the command line:

   ```
   gradlew.bat assembleDebug
   adb install -r app\build\outputs\apk\debug\app-debug.apk
   ```

   The Gradle wrapper (8.14.3) is included; it downloads Gradle on first run.

Compatibility: `minSdk = 24` (Android 7.0) up to `targetSdk = 36` (Android 16).

### If the Gradle sync fails

Dependency versions are in `gradle/libs.versions.toml` (AGP 8.13.0, Kotlin 2.2.20, Compose BOM 2025.09.00, sshlib 2.2.52, AndroidSVG 1.4). They could not be resolved on Maven from the environment where the project was written, so a version or API error is possible on the first build. Copy the full error message to get a fix. Foreseeable cases:

- *"minSdkVersion 24 cannot be smaller than version XX declared in library"*: raise `minSdk` in `app/build.gradle.kts` to the indicated value.
- *Compilation error in `ssh/SshTransport.kt`*: it is the only file that touches the SSH library; the API may have changed between sshlib versions.

## Usage

1. **+**: add a connection (host, port, user, password **or** private key file). PEM/OpenSSH keys are accepted; `.ppk` (PuTTY) is not: convert with `puttygen key.ppk -O private-openssh -o id_rsa`.
2. Tap the connection. With a password, it is asked; with a key, the passphrase is asked **only if the key has one** (automatic detection of encrypted OpenSSH, PEM and PKCS#8 keys, without decrypting them): a key without passphrase connects directly. None of this is stored. "Command to run" option (in the connection): text sent to the shell right after connecting, as if typed on the keyboard, for example `bash ~/salut.sh`. With `exec bash ~/salut.sh`, the session closes when the script ends.
3. On the first connection, the server key fingerprint is shown: compare it with `ssh-keygen -lf /etc/ssh/ssh_host_ed25519_key.pub`, then accept. If it changes later, the app warns you and asks for a new confirmation.
4. On the server, copy the `server/` folder, then run `bash bash/demo_complete.sh`, `python3 python/demo_complete.py` or `node node/demo_complete.js` (details in [server/README.md](server/README.md)). `bash bash/json5.sh` shows hand-written JSON5 blocks; enable JSON5 in Settings or for the connection first. For an automatic launch, put the command in the connection's "Command to run".
5. The server can also **order the client to exit**: a `{"v":1,"exit":"session"}` block (closes the session and returns to the connection list) or `"app"` (also closes the app), see `PROTOCOL.md`. When the session closes (script finished, network cut, server restarted…), a banner offers **Reconnect**: the connection restarts with one tap, with the same start command. The password (or passphrase) already typed is reused **without being stored**: it stays in memory only while this session page is open, and is erased by *Close* / *Back*. It is asked again only if the connection never succeeded (password probably wrong).
6. **Restart from the beginning**: pull the session screen down, whether it is open, closed or connecting. A confirmation is asked only if the session is **open and shows a JSON interface** (restarting interrupts the programs running in it); on a closed session, or one that received no JSON block, the restart is immediate.
7. **Connection list**: a tap connects; a long press (or the ⋮ button in the List, Details and Tiles modes) opens the menu **Connect / Edit / Duplicate / Create shortcut / Delete**. The raw view is always available; use the *Debug mode* / *Normal mode* button during a session to switch between the interpreted interface and the raw stream. *Create a shortcut* pins the connection on the Android home screen (like Chrome's "Add to Home screen"): tapping the icon launches the connection directly, after asking for the password or passphrase if needed. On Xiaomi (HyperOS/MIUI): Settings > Apps > TuxedoSSH > Other permissions > Home screen shortcuts > Always allow. A message with a *Settings* button now appears after each request; the connections are also offered when you long-press the app icon (drag one onto the home screen). *Duplicate* creates "X (copy)" right after the original, with a copy of the imported private key. *Delete* asks for confirmation and also erases the imported key.
8. **Connection icon**: when editing, choose an emoji or a character (or type your own) and a color; the icon appears in every display mode and on shortcuts.
9. **Backup**: Settings > *Export…* writes the connections (and the known host fingerprints, optionally with the private keys, **in clear text** in the file); *Import…* adds them without touching the connections already present. Uninstalling the app erases its data: export before, import after. Updating an existing TuxedoSSH install (`adb install -r` or Android Studio's *Run*) loses nothing. To bring your connections from the previous app, export them there first and import the file here. Android's automatic backup (Google account) is also enabled for connections and settings, **never for private keys**; after an automatic restore, re-import the key in each affected connection.
10. Settings: **connection display mode** (List, Details, Tiles, Large icons, Small icons, like Windows Explorer's view modes), delay before switching to the raw view, automatic return to the interpreted view, font size. The on-screen keyboard no longer covers the input fields: screens move up and scroll.
11. **Language**: Settings has a language selector (System / English / Français / Español / Deutsch / Italiano / Português / العربية / 中文), applied immediately and remembered. *System* follows the device language, with English as fallback. On Android 13 and later the per-app setting in Android Settings > Apps > TuxedoSSH > Language also works.

## Versions

TuxedoSSH follows [Semantic Versioning 2.0.0](https://semver.org/): the public API is the supported subset of **TuxedoUI protocol version 1** (`"spec": "tuxedo-ui/1"`, `"v": 1`; see [PROTOCOL.md](PROTOCOL.md) §8 for the current gaps), the functions of the server libraries (`server/`) and the behavior documented above. A backward-compatible protocol change (a new optional field or element, ignored by older apps) bumps the minor version; a change that would break existing server scripts bumps the major version.

- **2.0.0**: rebranding as **TuxedoSSH** with the new `org.tuxssh` application ID and `SmartTuxSSH` icon; eight interface languages with an in-app selector; the Normal/Debug view switch and copy feedback.
- **1.1.0**: the **server can order the client to exit** (`{"v":1,"exit":"session"}` closes the session, `"exit":"app"` also closes the app; functions `sm_exit`, `exit_client`, `exitClient`); new app icon (adaptive icon background `#FFCCFF`).
- **1.0.0**: first stable release, with the interface in **English, French and Spanish**. It brings together: SSH connection by password or key (passphrase asked only if the key is encrypted); Interpreted / Raw tabs with automatic switching; the `ESC ] 7770` JSON block protocol (elements, forms, confirmations, **PNG and SVG icons**); restarting the connection by pulling down, and the Reconnect button; a connection list in five display modes, with duplication, confirmed deletion, custom icon and home-screen shortcut; backup and restore of connections; server examples in bash, Python and Node.js.
- **0.1.0 to 0.4.0**: development versions preceding 1.0.0.

## Limitations of this version

- No background service: if Android suspends the app for a long time, the session may be cut.
- The raw view is not a full emulator: colors, `\r`, line erasing and horizontal moves work; full-screen applications (vim, htop, nano) do not display correctly.
- No pseudo-terminal resizing after connecting (width adjustable in Settings).
- No port forwarding, SFTP or SSH agent.

## Icon

`SmartTuxSSH.svg` (at the root) is the source. The Android icons (adaptive for Android 8+, classic square and round for Android 7) and `SmartTuxSSH.png` (512 px) are derived from it by `bash tools/make_icons.sh` (rsvg-convert and ImageMagick); they are already in the project, the script is only needed if you edit the SVG. The adaptive icon background is the light pink `#FFCCFF` (`ic_launcher_background` in `colors.xml`, to be kept equal to `BG` in the script).

`SmartTuxSSH.svg` is the TuxedoSSH variant of the mascot supplied with TuxedoUI protocol. The protocol is released under the MIT licence and its logo (`SmartTux.png` and `SmartTux.svg`) is Copyright © Denis LALANNE; see the reference [assets note](https://github.com/2nil-web/TuxedoUIProtocol/blob/master/assets/README.md).

## Languages

The app texts are in `app/src/main/res/values/strings.xml` (English, the default language) and seven `values-*` folders: `fr`, `es`, `de`, `it`, `pt`, `ar` and `zh-rCN`. The slogan is `translatable="false"` and must stay byte-for-byte identical in every locale: `Give your SSH session a smart and fancy look !`. To add a language: copy `values/strings.xml` to `values-xx/`, translate it, add `<locale android:name="xx" />` to `res/xml/locales_config.xml`, add its code to `org.tuxssh.i18n.AppLanguage`, then run `python3 tools/check_i18n.py`. The detailed messages of the JSON parser ("unexpected end"…) stay in English: they are diagnostics for the author of the server script. The sample texts of the `server/` scripts and `server/README.md` are in French; the **normative trilingual specification** (English, French, Spanish) is maintained in the [TuxedoUIProtocol repository](https://github.com/2nil-web/TuxedoUIProtocol), while [PROTOCOL.md](PROTOCOL.md) and [PROTOCOL.fr.md](PROTOCOL.fr.md) here are implementation profiles.

## Tests outside Android

The protocol core (`app/src/main/kotlin/org/tuxssh/core/`, with no Android dependency) is tested outside Android:

- `tools/CoreSelfTest.kt`: JSON parsing, stream splitting, ANSI terminal, elements, collection of typed values, titles, oversized block, tab switching, detection of encrypted keys;
- `tools/Conformance.kt` + `tools/scenarios/*.steps`: plays click scenarios against a server script **through the app's real core**, as the phone would, and checks what is displayed;
- `tools/check_i18n.py`: checks that the eight translation files have the same keys and parameters, that the slogan is identical everywhere, that every `R.string.xxx` in the code exists, and that no text was left hard-coded in the interface;
- `tools/check_imports.py`: spots missing Compose imports in the Android code (which cannot be compiled outside Android Studio);
- `tools/reflow_md.py`: removes needless line breaks from Markdown files;
- `tools/coverage.py`: measures, on the raw output of the three `demo_complete` scripts, that **every case of this implementation profile** ([`PROTOCOL.md`](PROTOCOL.md) §7) is emitted;
- `tools/run_demos.sh`: runs the `demo_complete`, `monitor`, `send` and `salut` scenarios in bash, Python and Node.js, then the coverage measurement;
- `tools/KeyCheck.kt` + `tools/gen_keys.py`: generates real keys (OpenSSH, PEM, PKCS#8, with and without passphrase; Python modules `cryptography` and `bcrypt`) and checks encryption detection;
- `tools/Replay.kt`, `tools/E2E.kt`: simpler tools (replaying an output, testing a click).

```
bash tools/run_demos.sh        # with kotlinc in the PATH; otherwise see the script header
kotlinc app/src/main/kotlin/org/tuxssh/core/*.kt tools/CoreSelfTest.kt -d out && kotlin -cp out CoreSelfTestKt
```

Each tool has its own `main`: compile them separately, with the core sources. These tests do not cover the Compose interface or the SSH layer, which can only be checked on a phone.
