{
  "findings": [
    {
      "file": "C:\\Users\\Sayan\\Desktop\\test claude\\.claude\\worktrees\\wf_5c017846-abe-2\\src\\main\\java\\com\\craftostudio\\skyforce\\bombs\\BombChoice.java",
      "line": 92,
      "severity": "major",
      "title": "An empty bomb choice falls through to the next type in stock, so holding C drops a nuke after the normal bombs",
      "evidence": "BombRack.serverFire (weapon/BombRack.java:129) calls BombChoice.resolve(stored, counts, creative). When the stored choice has no stock, resolve walks forward through the 13 choices, `(wanted + k) % COUNT`, and returns the first one with stock. Choice 0 is NORMAL and choice 1 is NUKE, so NUKE is the very next choice after the normal bomb. WeaponInput.fireSecondary (weapon/client/WeaponInput.java:163, 251-258) fires again every cooldown while C is held (`down(SkyKeys.FIRE_SECONDARY)`). Result: a player carpet-bombing with normal bombs who also carries a nuke gets the nuke 0.5 s after the last normal bomb, at low altitude, with no new key press and no selection. The builder's own test 1 shows it: with 2 normal bombs and 1 nuke, the third C press drops the nuke. The same happens from any type (SMOKE, SHRAPNEL, then NORMAL, then NUKE). The contract says the rack drops 'le TYPE DE BOMBE CHOISI'.",
      "fix": "Do not drop an unselected type automatically. When the stored choice is empty, send the out-of-ammo message and return. If falling through is kept, allow it only on a fresh press (not auto-repeat) and never into NUKE (or any special type) unless the player selected it. Keep BombClientState.effectiveChoice() in step with the server rule."
    },
    {
      "file": "C:\\Users\\Sayan\\Desktop\\test claude\\.claude\\worktrees\\wf_5c017846-abe-2\\src\\main\\java\\com\\craftostudio\\skyforce\\bombs\\SelectBombMessage.java",
      "line": 49,
      "severity": "major",
      "title": "Quick selections are dropped without notice, so the HUD can show a different bomb type than the one that drops",
      "evidence": "BombInput.cycle (bombs/client/BombInput.java:66) sets the client choice right away (BombClientState.select(next)) and sends one SelectBombMessage per wheel notch or N press. Several scroll events often arrive in one tick. The server discards every message within 2 ticks of an accepted one (`now - last < MIN_INTERVAL ... return`) and sends no correction. The correction for the accepted message is BombStock.send(..., force=true), and BombStock.java:36 returns early when `last.tick == now`. Packets are handled between ticks, with the same gameTime as the previous tick's periodic BombStock.tick, so roughly 1 send in 10 is swallowed. The client then keeps its own choice until the next 10-tick check. Example: a fast scroll from NORMAL leaves the server on NUKE (the first step) while the HUD shows NAPALM. A C press in that window (one round trip, or up to 0.5 s when the send was swallowed) drops a nuke. Otherwise the HUD visibly snaps back.",
      "fix": "On the client, merge quick changes: keep a pending choice and send only the latest, at most every 2 ticks. Alternatively, have the server accept the latest choice (rate-limit only the stock send). Let force=true sends ignore the same-tick check, and have the server answer a rejected selection with the current choice."
    },
    {
      "file": "C:\\Users\\Sayan\\Desktop\\test claude\\.claude\\worktrees\\wf_5c017846-abe-2\\src\\main\\java\\com\\craftostudio\\skyforce\\bombs\\EmpBehavior.java",
      "line": 49,
      "severity": "minor",
      "title": "The EMP destroys every guided missile in range, ignoring PvP, owner and protection checks",
      "evidence": "`level.getEntitiesOfClass(MissileEntity.class, ...)` is followed by `missile.discard()` for every non-TV missile inside the front. There is no BombRules.mayAffect / WeaponRules.mayHarm check against the missile's gunner, and the missiles never go through BombRules.targets (Detonate hook). With server PvP off, an EMP still deletes other players' missiles in flight, and the owner's own missiles too. Vehicles in the same wave are gated by mayAffect, so missiles are the only ungated case.",
      "fix": "Resolve the missile's gunner (WeaponRules.gunner(missile)) and fry the missile only when the owner may harm that gunner (BombRules.mayAffect, or gunner == owner if self-fry is wanted). Also include the missiles in the Detonate-filtered target list."
    },
    {
      "file": "C:\\Users\\Sayan\\Desktop\\test claude\\.claude\\worktrees\\wf_5c017846-abe-2\\src\\main\\java\\com\\craftostudio\\skyforce\\bombs\\TeslaBehavior.java",
      "line": 68,
      "severity": "minor",
      "title": "Tesla's visual-only lightning still changes blocks: it powers lightning rods and strips copper oxidation, bypassing claims and the config",
      "evidence": "Bytecode of 1.20.1 LightningBolt.tick (javap, offsets 132-156): at life==2 it calls spawnFire(4) (which checks visualOnly itself), then powerLightningRod() and clearCopperOnLightningStrike(level, strikePos) with no visualOnly check. Bolts land on random ground points or on creatures, with no BombRules.mayEdit / BreakEvent and no EXPLOSIONS_BREAK_BLOCKS check. Effects: weathered copper in claimed builds is reset, lightning rods emit redstone, and a LIGHTNING_STRIKE game event fires every 4-8 ticks for 5 s.",
      "fix": "Do not spawn real LightningBolt entities. Draw the bolts on the client from BombVisualMessage (or use a dedicated packet) and keep the damage in this behaviour. Or skip strike points where the block (or the block below a lightning rod) is copper or a rod and mayEdit fails."
    },
    {
      "file": "C:\\Users\\Sayan\\Desktop\\test claude\\.claude\\worktrees\\wf_5c017846-abe-2\\src\\main\\java\\com\\craftostudio\\skyforce\\bombs\\BombRules.java",
      "line": 148,
      "severity": "minor",
      "title": "Craters ignore blast resistance, so the bunker buster's 'stops on obsidian' has no effect",
      "evidence": "breakable() only checks `getDestroySpeed >= 0`. BunkerBusterBehavior.drill stops on blocks with explosion resistance >= 1200 (line 73), then detonate() centres a radius-7 Crater at that point (line 108). The crater removes the obsidian layer and everything within 7 blocks of it. The same rule lets every crater (nuke, titan, thermobaric core, singularity) remove reinforced deepslate (destroy speed 55, explosion resistance 1200, immune to vanilla explosions), crying obsidian, netherite blocks and ancient debris. This contradicts the builder's test 5 ('Over obsidian it stops on the obsidian') and its stated behaviour.",
      "fix": "Give Crater an explosion-resistance cap, at least for non-nuke bombs: skip blocks with getExplosionResistance() >= 1200 (or scale the cap with the bomb). Keep the bunker buster's deep crater from removing the blast-proof layer that stopped it."
    },
    {
      "file": "C:\\Users\\Sayan\\Desktop\\test claude\\.claude\\worktrees\\wf_5c017846-abe-2\\src\\main\\java\\com\\craftostudio\\skyforce\\bombs\\Crater.java",
      "line": 61,
      "severity": "minor",
      "title": "Flattened (Titan) craters skip block updates at their floor and ceiling edge",
      "evidence": "Rim flags (UPDATE_ALL) are chosen by `shell >= shells - 2`, which assumes 2 shells cover the edge. With squash 3 one block of dy spans about 3 shells, so the deepest (and highest) removed block of many columns is in an inner shell and is removed with INNER_FLAGS (UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE: no neighbour updates, no shape updates). Brute force for R=16 and squash 3: 72 of 793 columns. Blocks outside the crater there get no update: water and lava stay as walls, sand and gravel float, torches and plants keep floating supports.",
      "fix": "Use RIM_FLAGS when any of the 6 neighbours lies outside the ellipsoid (h2 + k2*(dy±1)^2 >= R^2, or the dx/dz neighbours), instead of testing the shell index."
    },
    {
      "file": "C:\\Users\\Sayan\\Desktop\\test claude\\.claude\\worktrees\\wf_5c017846-abe-2\\src\\main\\java\\com\\craftostudio\\skyforce\\bombs\\SmokeZones.java",
      "line": 27,
      "severity": "minor",
      "title": "Server smoke zones are never cleaned up, and old ones carry over to another singleplayer world",
      "evidence": "Expired zones are removed only inside blocksLock and blocksSight; add() removes only a zone at the same centre. No module calls these yet (integration request b), so every smoke bomb adds a Zone to the static SERVER list for the whole server lifetime. The list is not cleared on server stop either. On an integrated server, a zone keeps its dimension key and an `until` from the old world's gameTime. In a new world with a lower gameTime it stays active, possibly for hours, at the same overworld coordinates, and will block locks there once request b is wired.",
      "fix": "Prune expired zones in add(). Clear SERVER on ServerStoppingEvent (or key zones by server instance). Store the zone per ServerLevel, for example in a WeakHashMap<Level, List<Zone>>."
    },
    {
      "file": "C:\\Users\\Sayan\\Desktop\\test claude\\.claude\\worktrees\\wf_5c017846-abe-2\\src\\main\\java\\com\\craftostudio\\skyforce\\bombs\\BombType.java",
      "line": 15,
      "severity": "minor",
      "title": "Far bomb visuals are cut off by the camera's far plane at common render distances",
      "evidence": "The visual message reaches players up to 640 blocks away for the nuke (480 for titan, 400 for most others), and the report claims the nuke is seen from about 600 blocks. BombVisuals draws world-space quads in RenderLevelStageEvent.AFTER_PARTICLES with the vanilla projection, and GameRenderer.getDepthFar() = renderDistance(blocks) * 4 (verified with javap). At 8 chunks that is 512 blocks, at 9 chunks 576. Beyond that the mushroom cloud, rings and fireball are clipped even though the packet arrives; only the sound and the flash remain.",
      "fix": "For geometry beyond about 0.9*depthFar, move sprites toward the camera to that distance and scale their size by the same factor, so they keep their apparent size. Or draw far effects in a pass with an extended projection."
    }
  ]
}
