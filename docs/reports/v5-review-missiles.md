{
  "findings": [
    {
      "file": "src/main/java/com/craftostudio/skyforce/guided/WarheadEntity.java",
      "line": 94,
      "severity": "major",
      "title": "MIRV warheads freeze in loaded but non-ticking chunks and explode much later (not fail closed)",
      "evidence": "Each warhead steers to a ring point up to ringRadius (scaled(8+4p), up to 120 blocks) beyond the aimed block (MirvMissileEntity.release, lines 210-217). The aimed block can be up to RemoteTargeting.serverRange = (simulationDistance-1)*16 blocks from the user, and only the target itself is checked with isPositionEntityTicking. Example: default dedicated server, sim 10, target at 144 blocks, P3 ring of 20 blocks. Ring points then reach about 164 blocks, which is chunk distance 11. Those chunks are loaded (view distance) but not entity-ticking. WarheadEntity.tick only stops for `hit.unloaded()`, and GuidedPhysics.sweep (line 42) sets that only when `!level.hasChunkAt(pos)`, which is true here. So the warhead flies into the chunk, ServerLevel stops ticking it, it is saved with the chunk (default shouldBeSaved), and its age (maxAge 600) stops counting. When a player later brings that area back into ticking range, it resumes and runs a SpaceBlast (crater, damage) minutes or sessions later, as long as the owner is online. The builder's own test 9 (P3, about 150 blocks away) can hit this. It contradicts the report's fail-closed claim ('An unloaded chunk ... removes a warhead without a blast').",
      "fix": "In WarheadEntity.tick, fizzle when the next position is not entity-ticking: `if (!level.isPositionEntityTicking(BlockPos.containing(from.add(v)))) { fizzle(level); return; }`. Also, in MirvMissileEntity.release, pull a ring point that is not ticking toward the target until it is, so every warhead still lands. Optionally override shouldBeSaved to save only while the warhead's position ticks."
    },
    {
      "file": "src/main/java/com/craftostudio/skyforce/guided/client/GuidedCinematics.java",
      "line": 138,
      "severity": "minor",
      "title": "MIRV shot 3 ('rain of fire seen from the ground') starts after most warheads have landed",
      "evidence": "BusShot ends 26 ticks after the client sees released >= count. Releases happen every 3 ticks (RELEASE_EVERY), so the last one is at split + 3(count-1). Each warhead needs about 40 ticks to fall 130 blocks: it starts at about 2 b/t and accelerates by 0.12 per tick up to 3.4. Impacts are therefore at about split + 40 + 3i. With the 4-tick fade out and fade in, RainShot starts at about split + 58 (P3, 10 warheads; impacts at 40..67) or split + 70 (P5, 14 warheads; impacts at 40..79). The ground shot shows only the last 3-4 impacts. The contract asks for a 'pluie de feu vue du sol', and the report's expected result 9 ('shot 3 ... warheads with fire trails hitting a ring ... one after another') will mostly not be seen.",
      "fix": "End BusShot when the first warhead is about to land rather than after the last release, for example when released >= min(count, 3) plus about 15 ticks, or at a fixed time after the split starts. That way RainShot opens before the first impacts and shows the whole chain."
    },
    {
      "file": "src/main/java/com/craftostudio/skyforce/guided/GuidedPhysics.java",
      "line": 66,
      "severity": "minor",
      "title": "Warheads and the cruise missile detonate on flying crater debris (FallingBlockEntity is pickable)",
      "evidence": "`hittable(e) = e.isAlive() && e.isPickable() && !e.isSpectator()`. In 1.20.1, FallingBlockEntity.isPickable() returns !isRemoved() (checked with javap), so it is pickable. Each MIRV warhead's SpaceBlast throws up to 8 rim blocks outward at 0.4-1.0 b/t and up at 0.6-1.2 b/t (SpaceBlast.throwDebris, lines 439-444). The next warhead arrives 3 ticks later about 12.6 blocks along the ring and sweeps with a box inflated by 1.3, so it can hit a debris block in mid-air and go off several blocks above the ground. That gives a smaller or missing crater and breaks the even chain. The cruise missile uses the same filter.",
      "fix": "Exclude non-living debris from the filter, for example `&& !(e instanceof FallingBlockEntity)`, or limit it to LivingEntity, vehicles and other players' entities."
    },
    {
      "file": "src/main/java/com/craftostudio/skyforce/guided/CruiseMissileEntity.java",
      "line": 238,
      "severity": "minor",
      "title": "'Long range' cruise missile has the same effective range as the V3/V4 TV missile, and the tooltip claims 256",
      "evidence": "serverSignalRange = clamp((min(view, sim)-1)*16-8, 24, 256). That is 136 blocks on a default dedicated server (10/10) and 168 in default singleplayer (12/12): exactly the TV missile's formula (TvMissileEntity.serverSignalRange, cap 192). Sayan asked for 'longue portée', but nothing extends it: no chunk tickets, and the range is still bounded by entity tracking. CruiseMissileRemoteItem.range() returns SIGNAL_RANGE = 256, which the base tooltip prints as 'Right click: launch (range 256 blocks)'. The missile actually cuts out ('SIGNAL LOST') at about half that.",
      "fix": "At least make the tooltip honest: on the client, show the synced server limit (or 'up to N blocks, limited by the server view distance'). If real long range is wanted, the missile must keep its chunks entity-ticking itself (a forced ticket that moves with it, released on end) and the HUD must explain the limit. Otherwise say plainly in CONTROLES.md that the range equals the TV missile's."
    }
  ]
}
