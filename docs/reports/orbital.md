The orbital module is done: `compileJava` passes and it is committed as aa659df. Nothing was run in game, so every visual and gameplay value below is unchecked until the post-merge test.

## (1) Branch and worktree
- Branch: `worktree-wf_918910f3-3e5-4`
- Worktree: `C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_918910f3-3e5-4`

## (2) Files
In `src/main/java/com/craftostudio/skyforce/orbital/`:
- `OrbitalRemoteItem.java` (replaces the stub; same constructor)
- `OrbitalStrikeEntity.java` (replaces the stub; same constructor)
- `OrbitalTimeline.java`: the shared phase timings and curves, used by both server and client.
- `SphereShellCursor.java`: a resumable walk over the blocks of the sphere, from the centre outward.
- `client/OrbitalClientSetup.java`: MOD bus, Dist.CLIENT. Registers the entity renderer and the `orbital_flash` overlay.
- `client/OrbitalClientEvents.java`: FORGE bus, Dist.CLIENT. Client tick (particles), camera shake, flash overlay, cooldown readout.
- `client/OrbitalStrikeRenderer.java`, `client/OrbitalRenderTypes.java`, `client/OrbitalParticles.java`

Textures in `src/main/resources/assets/skyforce/textures/effect/`: `ring, beam, swirl, glow, dome, shockwave, marker, flash_vignette` (.png).

Docs:
- `docs/orbital-timeline.md`: tick-by-tick timeline for capturing footage in game.
- `docs/orbital-textures.py`: regenerates the textures. The assets module may want to move it into `tools/`.

The common classes do not reference any client class.

## (3) Design and controls
**Orbital remote:**
- **Right-click:** the server casts a ray up to 256 blocks from the eyes (blocks only, stops at water/lava surfaces) and spawns the strike at the hit point, with the player as owner.
  - Cost: 1 durability and the `orbitalCooldownTicks` cooldown.
  - Creative: no durability and only a 20-tick cooldown, so a double-click cannot fire twice.
  - Action-bar message "locked, impact in 3 s". It becomes a red DANGER message if you are within radius + 4 of the impact.
  - Missed ray: "no target", with no cost.
- **Shift + right-click:** shows "Satellite ready" and does not fire. During a cooldown, vanilla blocks `use()`, so the client shows the remaining seconds instead, for any right-click (shift or not).
- The remote has the enchantment glint and a 3-line tooltip.

**Strike entity:**
- The server syncs the age every tick plus the radius (both `SynchedEntityData`). Clients keep their own smooth counter and correct it if it drifts by more than 2 ticks, so players who arrive mid-strike still see the right moment.
- Saved in NBT: age, radius, owner, block-breaking position, done flag.

| Phase | Ticks | What happens |
|---|---|---|
| CHARGE | 0–60 | 4 rings appear one after another (26–44 blocks up), tilted then flattening, spinning in alternate directions faster and faster. They shrink and converge into a core at 35 blocks. Particles spiral inward; red ground marker; red guide laser. |
| BEAM | 60–100 | The beam drops from 150 blocks up and lands at tick 63. Layers: white core, cyan glow, blue haze, swirl and filament cylinders, energy flowing down. Every 5 ticks, 20 damage plus fire within 3.5 blocks of the beam, up to 150 blocks high (jets passing through break). A radius-4 crater is drilled progressively. |
| DOME | 100–140 | Ball-shaped dome with a bright rim and hex pattern grows out to `orbitalRadius` (fast at first). Glowing edge on the ground and a shockwave out to 1.7× the radius. Each tick, 100 000 explosion damage to every entity touching the dome, with the owner as attacker (kill credit). IA vehicles break through their own `hurt()`. |
| FADE | 140–170 | The dome fades; smoke column, embers, ash. The entity then removes itself once block work is finished (hard cap 2 minutes). |

**Block destruction** (only if `orbitalBreakBlocks`):
- Removed from the centre outward, never ahead of the visible front, within `orbitalMaxBlocksPerTick` per tick.
- Skipped: unbreakable blocks (hardness < 0), unloaded chunks (never force-loaded), outside the world border, spawn protection.
- Container contents are cleared first, so nothing drops and nothing can be duplicated.
- The outer two shells update their neighbours, so water flows in and sand falls at the crater rim.
- A standalone check confirmed the sphere walk visits every block exactly once (radius 1–40, random budgets).

**Client effects:**
- All drawing uses one glow render type (additive, full bright, double-sided, no depth write, no fog), and the strike is never culled at distance.
- Camera shake reaches out to max(96, 6×radius) blocks and follows the Distortion Effects slider.
- The white flash plus edge vignette reaches max(160, 8×radius) blocks and drops to 20% with "Hide Lightning Flashes".
- Particles are forced visible at distance but scaled by the player's particle setting.

Sounds are played by the server at ticks 0 (charge), 60 (beam) and 100 (dome plus a low vanilla boom). Volumes 8 / 10 / 16 give hearing ranges of about 128 / 160 / 256 blocks.

## (4) New lang keys
```json
{
 "message.skyforce.orbital.locked": ["Frappe orbitale verrouillée ! Impact dans %s s", "Orbital strike locked! Impact in %s s"],
 "message.skyforce.orbital.danger": ["DANGER : vous êtes dans la zone d'impact, éloignez-vous !", "DANGER: you are inside the blast zone, get clear!"],
 "message.skyforce.orbital.no_target": ["Aucune cible à portée (%s blocs)", "No target in range (%s blocks)"],
 "message.skyforce.orbital.ready": ["Satellite prêt à tirer", "Satellite ready to fire"],
 "message.skyforce.orbital.cooldown": ["Satellite en recharge : %s s", "Satellite recharging: %s s"],
 "tooltip.skyforce.orbital_remote.use": ["Clic droit : frappe orbitale sur le bloc visé (%s blocs max)", "Right-click: orbital strike on the aimed block (up to %s blocks)"],
 "tooltip.skyforce.orbital_remote.status": ["Maj + clic droit : état du satellite", "Shift + right-click: satellite status"],
 "tooltip.skyforce.orbital_remote.warning": ["Le dôme détruit tout dans un rayon de %s blocs", "The dome destroys everything within %s blocks"],
 "entity.skyforce.orbital_strike": ["Frappe orbitale", "Orbital strike"]
}
```

## (5) Registry and integration requests
- No new registry objects are needed.
- The renderer and overlay register themselves in `OrbitalClientSetup`; nobody else should register a renderer for `orbital_strike`.
- No new damage type: the strike uses vanilla explosion damage, so the death message is "was blown up by <owner>".

## (6) Risks and what to check in game
1. **Charge:** fire at flat ground about 60 blocks away. Expect a red marker as wide as the dome and 4 rings appearing 0.45 s apart, tilted then flattening and spinning in alternate directions. They shrink into a white-cyan core with sparks spiralling in, then flare at about 3 s. Check that both ring colour and halo are visible against day and night sky.
2. **Beam (3.15 s):** expect a beam falling from 150 blocks up with the texture flowing downward, a flash, a camera kick and a scorch ring. Walk into it: about 20 damage plus fire every 5 ticks. Fly a jet through it: the jet should break within about 2 s. If the texture flows upward, invert the `scroll` sign in the renderer.
3. **Dome (5 s):** expect a full white flash and a strong shake, then a hex dome bright at the rim and see-through in the middle, a glowing ground edge and a shockwave running ahead.
   - Mobs, players, armour stands, boats and IA vehicles inside die or break.
   - Dropped items and XP survive on purpose (a killed player's loot stays recoverable).
   - Expect a clean spherical crater of radius 22 with water flowing in at the rim.
   - Bedrock and barriers must remain; chests must leave no drops.
   - Watch the TPS: about 45 000 positions at 4 000 per tick.
4. **Radius 64:** set `orbitalRadius=64` and check that the server stays smooth. Blocks keep disappearing for about 15 s after the visuals end; that is expected.
5. **Multiplayer:** a second player 100 blocks away should see the same sequence with distance-scaled shake and flash. A player who joins mid-strike should see the correct phase. Note that the server view distance caps how far the strike is visible.
6. **Peaceful difficulty:** explosion damage scales with difficulty, so on Peaceful players survive the dome (mobs do not). Change this only if Sayan wants Peaceful kills.
7. **Cooldown:** shift + right-click while recharging shows "recharging N s", computed from the client's copy of the server config.
8. **Shaders:** the effect was not checked with Fabulous graphics or shader packs. Additive glow drawn without depth can look odd behind water or glass.
9. **Sounds:** they are server-broadcast, so a player who starts tracking mid-strike will not hear the sounds already played.