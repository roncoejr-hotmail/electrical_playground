# Electrical Playground — GPU Edition (desktop)

A richer desktop version of the playground, built on **OpenJDK 25**, **LWJGL** and **OpenGL 3.3 shaders**, with **Dear ImGui** panels. It runs the same circuit simulator and the same nine lessons as the web app (ported to Java), but renders everything on your GPU:

- Neon signed-distance strokes for every wire and part, colored live by voltage
- HDR rendering with a 6-level bloom chain and ACES tonemapping
- Electrons that flow along every conductor at a speed set by the real current
- Lamps and LEDs that cast light onto the workbench
- Heat shimmer above hot resistors, bulbs and short circuits
- Spark showers, smoke and a screen flash when a part burns out

Works on **Windows**, **macOS (Apple Silicon)** and **Linux**. One jar bundles the native libraries for all three.

## Requirements

- JDK 25 (e.g. [Eclipse Temurin 25](https://adoptium.net/temurin/releases/?version=25))
- A GPU/driver with OpenGL 3.3 or newer (any Mac since 2012, and practically every Windows/Linux GPU from the last decade)
- Linux: glibc 2.33+ (Ubuntu 22.04+, Debian 12+, Fedora 34+)

## Run

```bash
cd desktop
./gradlew run          # Windows: gradlew.bat run
```

Or build a single portable jar and double-click / run it anywhere:

```bash
./gradlew fatJar
java -jar build/libs/electrical-playground-desktop-0.1.0-all.jar
```

On macOS the app relaunches itself with `-XstartOnFirstThread` (required by GLFW), so no extra flags are needed.

## Controls

| Action | How |
| --- | --- |
| Place a part | Pick it in the Parts panel, click on the board (`R` rotates before placing, `Esc` cancels) |
| Draw wires | `W` or "Draw wire", then drag between grid points (diagonals become an L) |
| Select / move | Click a part; drag it to move. Click a switch to flip it |
| Edit values | Inspector sliders, or type an exact value like `4.7k`, `10u`, `1e3` and press Enter |
| Rotate / flip / delete | `R` / `F` / `Del` |
| Undo / redo | `Ctrl+Z` / `Ctrl+Y` (`Cmd` on macOS) |
| Pan / zoom | Right- or middle-drag (or drag empty board); mouse wheel |
| Pause | `Space` |

The sandbox and lesson progress are saved in `~/.electrical-playground/`.

## Development

```bash
./gradlew test         # simulator unit tests (JUnit 5)
./gradlew fatJar       # cross-platform jar in build/libs/
```

Layout:

- `playground.sim` — the simulator (modified nodal analysis + Newton-Raphson), parts catalog, geometry and lessons
- `playground.gfx` — OpenGL: instanced SDF capsule batch, HDR/bloom/heat post-processing, ImGui renderer
- `playground.app` — window, editor input, panels and the board painter
- `src/main/resources/shaders` — GLSL 330 core shaders

Fonts: Rajdhani and Share Tech Mono (SIL OFL), plus a small DejaVu Sans subset for symbols (see `src/main/resources/fonts`).
