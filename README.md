# Create: Train Lights

Train headlights, tail lights and marker lamps for **Create** on NeoForge 1.21.1, that actually light up the world.

## Features

- **9 lamps**: Train (modern, round lens with hood), Lantern (older style with roof, chimney and framed window) and Flat (slim plate with visor), each as headlight, tail light and marker light.
- **Copycat housings**: right-click a lamp with a block to skin the housing with it, use a wrench to remove it. Empty lamps look like Create copycats.
- **Real spotlights**: a screen-space light pass lights terrain and entities in a cone, with block occlusion so walls cast shadows. Plus a visible light beam and lens glow.
- **Per-lamp settings** (right-click): colour and presets, brightness, range up to 512 blocks, cone angle, edge softness, beam strength and length, lens glow, night-only mode, Distant Horizons lighting. Sneak + right-click switches a lamp on or off.
- **Night mode**: lamps switch on at dusk and off at dawn (storms count as dark).
- **Moving trains**: lamps on Create contraptions follow the train smoothly using Create's own render transform.
- **Sable / Create Aeronautics**: lamps on ships follow the ship.
- **Distant Horizons**: lamps keep glowing beyond render distance and light DH's distant terrain.

## Crafting

The glass sets the light type: glass pane (headlight), red stained glass pane (tail light), orange stained glass pane (marker light).

| Lamp | Recipe |
|---|---|
| Train lamp ×1 | iron sheets around an electron tube, glass on the left (` S ` / `GTS` / ` S `) |
| Lantern lamp ×1 | copper sheets around a lantern, glass on the left (` C ` / `GLC` / ` C `) |
| Flat lamp ×2 | three brass sheets over glass, electron tube, glass (`BBB` / `GTG`) |

## Requirements

- Minecraft 1.21.1, NeoForge 21.1+
- Create 6.0+
- Optional: Distant Horizons, Sable / Create Aeronautics (Sable Companion is bundled)

Iris shaderpacks: when a shaderpack is active the light pass turns itself off (beams and glows still render).

## License

Create: Train Lights is licensed under the **GNU Lesser General Public License v3.0 only** (LGPL-3.0-only).
See `COPYING.LESSER`, which supplements the GNU GPL v3.0 in `COPYING`.

The released jar bundles [Sable Companion](https://github.com/ryanhcode/sable-companion) (MIT), which keeps its own license.
