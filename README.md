<div align="center">

# LibPaste

### The open-source toolbox for Gorilla Tag on Meta Quest

<p>
  <img src="https://img.shields.io/github/v/release/fazzyyth-oss/LibPasteClient?style=for-the-badge&label=LATEST&labelColor=4a4a4a&color=ff6b1a" alt="Latest release" />
  <img src="https://img.shields.io/github/downloads/fazzyyth-oss/LibPasteClient/total?style=for-the-badge&label=DOWNLOADS&labelColor=4a4a4a&color=3bb300" alt="Downloads" />
</p>
<p>
  <img src="https://img.shields.io/github/contributors/fazzyyth-oss/LibPasteClient?style=for-the-badge&label=CONTRIBUTORS&labelColor=4a4a4a&color=3bb300" alt="Contributors" />
  <a href="https://dsc.gg/libpaste"><img src="https://img.shields.io/badge/DISCORD-JOIN-5865f2?style=for-the-badge&labelColor=4a4a4a" alt="Discord" /></a>
</p>
<p>
  <a href="https://libpaste.win"><img src="https://img.shields.io/badge/WEBSITE-LIBPASTE.WIN-a855f7?style=for-the-badge&labelColor=4a4a4a" alt="Website" /></a>
</p>

</div>

---

## What is it

LibPaste is a free and open-source mod client for **Gorilla Tag** on Android / Meta Quest. It uses [**Frida**](https://frida.re) to do runtime hooking into the game's **IL2CPP** backend, so the menu loads straight into a running copy of the game without repacking the APK.

It ships two ways to run:

- **Standalone (no PC)** — a loader app you install on the headset itself. One tap launches Gorilla Tag and injects the menu. **Requires root (`su`).**
- **PC method** — the classic `start.bat` flow over USB/ADB. Works without root on the headset side, unchanged.

> [!WARNING]
> Modding is against the Gorilla Tag / Meta ToS and can get your account or device flagged. Use a throwaway account, play in modded-only lobbies, and understand the risk. This is for education and research use.

---

## Features

- **IL2CPP runtime hooking** via Frida, no APK repack needed
- **On-headset loader** — launch + inject in one tap, no laptop required
- **Anti-root bypass** (`fazzybypass`) that neutralizes Oculus `appsafety` root signals (`SuperUserSafetySignal`)
- **Built-in auto-updater** that pulls new releases straight from GitHub
- **Live logs & status** right inside the loader UI
- **100% open source** — read every line before you run it

---

## Install (standalone loader)

1. **Root your Quest** — you need working `su` (Magisk). Without root the standalone loader can't inject; use the PC method instead.
2. Grab the latest **`LibPasteLoader.apk`** from [**Releases**](https://github.com/fazzyyth-oss/LibPasteClient/releases).
3. Sideload it (`adb install LibPasteLoader.apk` or any sideload tool).
4. Open **LibPaste Launcher** from your app library (Unknown Sources).
5. Grant root when Magisk prompts.

### Using it

| Button | What it does |
| --- | --- |
| **Launch Gorilla Tag + run LibPaste** | Opens the game and auto-injects the menu ~14s after it starts |
| **Inject now** | Injects into an already-running game |
| **Run anti-root (fazzybypass)** | Hides root from Oculus `appsafety` |
| **Check / Show log** | Shows injector state and the latest inject/bypass logs |
| **Check for updates** | Pulls the newest release from GitHub |

---

## PC method

No root on the headset needed. With the game running over ADB, inject the agent with Frida the usual way:

```sh
frida -H 127.0.0.1:27042 -n com.AnotherAxiom.GorillaTag -l agent.js
```

The anti-root bypass is a separate script targeting the safety service:

```sh
frida -H 127.0.0.1:27042 -n com.oculus.appsafety -l fazzybypass.js
```

---

## Build from source

The loader is built with plain Android build-tools (no Gradle). You'll need the Android SDK (build-tools + a platform `android.jar`) and a JDK.

```bat
:: 1. compile the Frida agent to ..\_agent.js first
:: 2. then build + sign the loader APK
build_loader.bat
```

`build_loader.bat` compiles the Java, dexes with `d8`, packages with `aapt`, aligns with `zipalign`, and signs with `apksigner` (it auto-generates a debug keystore on first run). Output: `..\LibPasteLoader.apk`.

To cut a GitHub release (bumps the manifest version, builds, uploads the APK):

```powershell
$env:GITHUB_TOKEN = "ghp_xxx"
.\publish_release.ps1 -Repo fazzyyth-oss/LibPasteClient -Version 1.2 -NotesFile notes.txt
```

> Edit `update_config.properties` (`repo=owner/repo`) so the in-app updater knows where to look — `publish_release.ps1` sets this for you.

---

## Project layout

| Path | What it is |
| --- | --- |
| `src/com/fazzy/libpaste/` | The on-headset loader app (Java) |
| `fazzybypass.js` | Anti-root bypass Frida script |
| `java_bridge.js` | Bundled Frida Java bridge |
| `wrap_bridge.ps1` | Wraps the bridge + a script into one injectable agent |
| `vendor/frida-inject` | Frida injector binary (android-arm64) |
| `build_loader.bat` | One-shot APK build + sign |
| `publish_release.ps1` | Build + GitHub release publisher |

---

## Contributing

PRs welcome. Keep it clean, test on a real device where you can, and don't ship anything malicious. Open an issue or hop in the [Discord](https://dsc.gg/libpaste) if you want to help out.

## Disclaimer

LibPaste is provided **as is** for educational and research purposes. It is not affiliated with Another Axiom, Gorilla Tag, or Meta. You are responsible for how you use it. Don't ruin other people's lobbies.
