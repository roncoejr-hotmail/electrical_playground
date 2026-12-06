# Electrical Playground

An interactive, visual sandbox for learning electronics. Drag batteries, resistors, capacitors, inductors, bulbs, switches, diodes, LEDs and transistors onto a neon workbench and watch a real circuit simulator bring them to life: wires glow with voltage, sparks flow with current, and parts burn out if you push them too hard.

## Features

- **Real simulation** — modified nodal analysis with Newton-Raphson for nonlinear parts (diodes, LEDs, NPN/PNP transistors), capacitor charging, inductor current, AC sources, and heat/burnout.
- **Adjustable everything** — battery voltage, AC amplitude/frequency, resistance, capacitance, LED color, transistor gain, and more, live while the circuit runs.
- **Guided lessons** — nine lessons from "Close the Loop" to a two-transistor blinker, each with goals that check themselves as you experiment.
- **Live instruments** — hover any wire for its voltage, select a part for readings, formulas and an oscilloscope trace.
- **Parts guide** — what every component does, an everyday analogy, the key formula, and tips.
- **Free sandbox** — build anything; your circuit is saved in the browser.

## Getting started

```bash
npm install
npm run dev      # http://localhost:5173
npm test         # simulator unit tests
npm run lint
npm run build    # static site in dist/
```

## Controls

| Action | How |
| --- | --- |
| Place a part | Pick it in the palette, then drag on the board from one pin to the other (or click) |
| Draw wires | Wire tool (`W`), drag between pins; dropping a pin onto a wire connects it |
| Select / move | Click or drag a part; drag the round handles to stretch it |
| Rotate / flip / delete | `R` / `F` / `Delete` |
| Pause / undo / redo | `Space` / `Ctrl+Z` / `Ctrl+Shift+Z` |
| Pan / zoom | Drag empty space / scroll wheel |

## Project layout

- `src/sim` — circuit model, component catalog and the simulator (`engine.ts`, tested in `engine.test.ts`)
- `src/editor` — SVG board, part rendering and current-flow animation
- `src/ui` — palette, inspector, scope, lesson panel and modals
- `src/lessons` — lesson circuits and goal checks
