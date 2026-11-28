# V7: Sayan's requests (29/11/2026), to build after the V6 merge

1. **Aliens of several types**, including a giant **tripod walker** (original design: the three-legged war machine of H.G. Wells' 1898 novel is public domain; do not copy any film's design). Walking animation, heat ray, attack modes.
2. **Alien mothership**:
   - Slightly smaller.
   - It arrives through a **wormhole** right in front of our lands, charges and fires suddenly.
   - **Attack modes**: deep and precise, or wide and spread out.
   - **Bug**: its hum sound keeps playing after it has left. Stop every looping sound when its entity is removed.
3. **Craters "wider but shallower"**, for example the nuke. A **visible radioactive zone** when you walk into it: green particles, Geiger counter sound, effects.
4. **Jupiter cannon**: sometimes bigger impacts (random variation).
5. **Black hole** with the lensed disk that goes over and under the black shadow, the real-physics look made famous by Interstellar. Our own rendering; no film assets.
6. **Airstrike redone**: a **huge bomber** flies in, drops its whole load (carpet bombing), then leaves, with the cinematic updated.
7. **Plane dodge**: double-tap Q / D does a sideways roll (barrel roll) that can break a missile lock. A V4 aileron roll already exists: check it and make it stronger.
8. **Sound**:
   - Remove the engine noise at start-up.
   - Inside a plane (1st person), muffle the outside sounds.
9. **Multiplayer**: audit and adapt (visual sync, ownership, sounds for other players).
10. **Remodel and animate** the models: Blockbench format (`.bbmodel`), animated parts.
11. **TACZ**: done. `tacz-forge-1.20.1-1.2.0-hotfix.jar` (Modrinth, sha512 checked) is in the Prism instance; its default guns are in its own creative tab. Optional: integrate it with our vehicles.
12. **Libraries / other mods**: add one only if a feature really needs it (e.g. GeckoLib for complex animations), with Sayan's approval for each download.
13. **Many bugs** to hunt: lingering sounds and others. In-game pass with captures.

## Fixed names + ownership (V7 skeleton, architect)

Registered once in the shared registries; modules never edit `registry/*`, `config/*`, `space/client/SpaceClientSetup` or `space/SpaceEntity`/`SpaceRemoteItem`. Ask the architect for any new id.

- **Item** `skyforce:alien_invasion_remote` = `aliens.AlienInvasionRemoteItem` (extends `space.SpaceRemoteItem`, `launch()` stub returns false). `SkyItems.ALIEN_INVASION_REMOTE`.
- **Entities** (`SkyEntities`): `alien_tripod` = `aliens.AlienTripodEntity` (Monster, 4x14), `alien_drone` = `aliens.AlienDroneEntity` (Monster, 1.2x0.8), attributes in `aliens.AlienSetup`; `wormhole` = `space.WormholeEntity` (SpaceEntity, shared by aliens + mothership). Keep the `(EntityType, Level)` constructors; base classes may change inside the owner's package.
- **Renderers**: NoopRenderer placeholders at HIGHEST priority in `space/client/SpaceClientSetup`; each owner registers its real renderer in its own client setup at normal priority (it replaces the placeholder).
- **Config**: `SkyClientConfig.COCKPIT_MUFFLE` (`sound.cockpitMuffle`, default true, read with `cockpitMuffle()`). `SkyConfig` crater/explosion keys unchanged.

| Module | Owns |
|---|---|
| aliens | `aliens/**` |
| space-fix | `space/mothership/**`, `space/blackhole/**`, `space/cannon/**`, `space/WormholeEntity` + its client |
| bomber | `strike/**` |
| flight-audio | `jet/**`, `heli/**`, `bombs/NukeBehavior` + `bombs/client` nuke visuals, client sound muffling (new package `audio/**`) |
| models | `assets/skyforce/objects/<alien_tripod, alien_drone, heavy_bomber, mothership tweak>` |
| data | lang, item models, recipes, docs |

Rules for all: destructive effects go through `space.SpaceBlast` / `bombs.BombRules` gates; client code stays server-safe; looping sounds stop when their entity is removed; existing SkySounds / vanilla sounds only.
