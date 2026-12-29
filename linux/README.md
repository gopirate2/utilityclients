# UtilityClient on Linux

Minecraft 26.2, Fabric Loader, and Fabric API are required. Java 25 runs the game
and builds the client. Setup can provision a private Temurin JDK without sudo.

## Menus and theme studio

Right Ctrl opens the client menu. The grave accent/backtick key opens the terminal
only during focused gameplay; it leaves chat, inventory and other open screens alone.

The **Themes** button opens a compact draft editor with **Colors**, **Shape** and
**Details** groups. Narrow windows have separate Edit, Preview and Library tabs.
Click a color swatch for its live picker or type a hex value. Header, sidebar,
input, selection and slider-track colors are independently editable. Shape settings
include opacity, window corners/borders, compact control corners/borders, hover wash,
world dimming, accent animation and optional text shadows. Small-control outlines
stay within one pixel, and default text remains unshadowed.

Enter commits typed edits; Escape cancels a field. Undo or Ctrl+Z restores the previous
draft. Apply saves active appearance; Save adds a local JSON theme. Copy Code shares
all appearance controls as `UCTHEME2:`; older `UCTHEME1:` codes still import. Use
Import to preview a code or JSON file before applying it. Library → Folder opens
the saved-theme directory.

## One-command source installation

Run from this folder:

```bash
bash setup.sh
# To copy the client into a particular existing Fabric instance:
bash setup.sh --mods-dir "$HOME/Games/instance/mods"
```

Bash and Python 3.8+ must be available. Setup finds or downloads and verifies JDK25,
builds and checks the client plus injector, installs them, and creates an application-menu
entry. The first source build needs internet access for the Gradle dependencies.
`bash setup.sh --offline` works when a suitable JDK and Gradle dependencies are cached.

## Install a built bundle

```bash
bash dist/install.sh --from ./build/dist/UtilityClient-1.0.0.zip
bash setup.sh --from /path/to/UtilityClient-1.0.0.zip --mods-dir "$HOME/Games/instance/mods"
```

If you extracted a release ZIP, run `bash install.sh` inside its extracted folder.
All six install stages are visible. Missing Java is handled with a verified private
runtime. `--offline`, `--no-runtime`, and `--no-desktop` control downloads and menu setup.
No Git command or administrator access is needed.

## Launch

Open **UtilityClient** from the application menu, or run:

```bash
"${XDG_CONFIG_HOME:-$HOME/.config}/depends/run.sh"
"${XDG_CONFIG_HOME:-$HOME/.config}/depends/run.sh" --list
```

Start the game with Fabric and Fabric API, wait for the title screen, then select its
JVM in the injector. Right Control opens the client menu by default. The injector's
progress strip distinguishes connecting, loading, initializing, and confirmed completion.
A runtime attach uses the same user/privilege level as the game and requires attach
to be enabled. A graphical session is needed; Swing may require XWayland on Wayland.

Installed JARs and settings: `${XDG_CONFIG_HOME:-$HOME/.config}/depends`.
Private runtimes and desktop entry: `${XDG_DATA_HOME:-$HOME/.local/share}`.
Existing client settings are preserved. Only `--mods-dir` writes into a chosen game
instance; install Fabric API there separately. Windows capture exclusion and the
Windows native DLL do not work on Linux.

For build-only use, `bash build.sh`, `bash build.sh --mod`, or `bash build.sh --injector`
remain available. See [the installation guide](dist/README.md) for additional flags.
