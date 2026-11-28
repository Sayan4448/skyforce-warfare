Branch: worktree-wf_043b5bd1-7b3-4
Worktree: C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_043b5bd1-7b3-4
Commit: d817dc0. `compileJava processResources` passes. Not tested in game: the game was not launched.

What changed:
- New `fx/client/SkyFx.java` (registered on the client only through `@Mod.EventBusSubscriber`) and `FxPool.java`. The pool holds at most 1400 sprites. Spawn counts drop with distance (x1, x0.6, x0.32, x0.15 past <48 / <120 / <240 blocks) and with the vanilla particle setting.
- Explosions: every `skyforce:big_explosion` sound now gets a layered explosion on the client. Power is read back from the sound volume. Layers: 2-3 tick flash core with a star, a fireball that goes orange to red, a rising smoke column (6-10 s), sparks, debris arcs with smoke trails, ground block bits, a thin fast shockwave ring with a dust or water-spray skirt, and a ground scorch that fades after about 30 s.
- Camera shake for those explosions: delayed by distance, turned off when `SkyClientConfig.screenShake()` is off.
- Missiles, rockets, warheads, MIRV: a bright motor glow that follows the projectile smoothly, plus a puff ribbon that widens and fades.
- Flares: a white core with a star, smoke that droops behind them, and chaff glints.
- Jet bullets and tank shells: 4-point muzzle star (new `textures/effect/fx/muzzle_star.png`) with a smoke wisp. Gatling fire flickers because each round gets its own flash.
- Impacts: sparks on metal, dirt puff with block bits on other blocks, splash on water.
- Any Immersive Aircraft vehicle under 30% health trails smoke, and under 15% it also shows fire.
- Afterburner: 3 shock-diamond glow discs sized by throttle, plus a heat haze puff. They hook in from `JetEffects.afterburnerFlames`.
- `TracerRenderer`: every 3rd round has a brighter glow and a longer, wider streak.
- `SkyExplosions`: vanilla LARGE_SMOKE count halved, because the client now adds its own smoke. Gameplay, damage and power are unchanged.
- `BombDraw`: class and its draw methods made public so the fx package can reuse them. No logic change.

New lang keys: none. {}

Risks and gaps:
- Explosion size is read from `SoundInstance.resolve()` + `getVolume()` inside `PlaySoundEvent`, which assumes `sounds.json` volume stays 1.0. Changing that volume, or other code playing `big_explosion` at another volume, gives the wrong size. Special bombs that play this sound get the generic explosion on top of their own visuals.
- Impacts are guessed: a round that disappears next to a solid block or in water counts as a hit. A round that expires next to a wall shows a false puff.
- Not done from the VFX spec: per-bomb identity changes (`BombVisuals` already has per-type effects, untouched), space-weapon polish (jupiter cannon swirl/beam, meteor trail, MIRV split, orbital column), and textured heat shimmer.
- The new texture is generated, 32x32 and only 225 bytes; it has not been checked by eye.

