{
  "findings": [
    {
      "file": "C:\\Users\\Sayan\\Desktop\\test claude\\.claude\\worktrees\\wf_f2747da0-270-2\\src\\main\\java\\com\\craftostudio\\skyforce\\ground\\HydreEntity.java",
      "line": 209,
      "severity": "major",
      "title": "Twin autocannon locks up when one barrel runs dry: the other barrel's loaded rounds can't be fired (1 gunpowder = 1 round)",
      "evidence": "pullTrigger always fires guns[nextBarrel] and only toggles nextBarrel when tryFire succeeds. Each FlakGun has its own BulletWeapon.ammo, and spentAmmo loads 1 gunpowder (100 units = 25 rounds) per gun. With 1 gunpowder: shot 1 goes to gun0, which loads it (96 units left), and nextBarrel becomes 1. Shot 2 goes to gun1, which finds no powder, so spentAmmo returns false and shows 'out of ammo'. nextBarrel stays 1 and every later request fails on gun1. gun0 keeps 24 rounds it can never fire. The same happens at the end of any odd gunpowder count. countAmmo -> countPowderRounds still adds gun0.getAmmo()/4, so the HUD says 'Rounds: 24' next to 'out of ammo'. Gun ammo is not saved to NBT, so those rounds are lost on reload. This contradicts the report's claim that 1 gunpowder gives 25 rounds per barrel.",
      "fix": "When guns[nextBarrel].tryFire fails, try the other barrel. For example: if the other gun has getAmmo() >= FlakGun.COST, or the inventory has powder, call guns[nextBarrel ^ 1].tryFire, broadcast that barrel's event and leave nextBarrel as it is. Simpler: keep one shared ammo pool for both barrels (one gun loads, the other only spawns)."
    },
    {
      "file": "C:\\Users\\Sayan\\Desktop\\test claude\\.claude\\worktrees\\wf_f2747da0-270-2\\src\\main\\java\\com\\craftostudio\\skyforce\\ground\\ArtilleryShellEntity.java",
      "line": 122,
      "severity": "major",
      "title": "fastForward explodes next to non-FULL chunks, which forces synchronous chunk loading on the server thread",
      "evidence": "predict(stopAtUnloaded=true) only checks level.hasChunkAt (FULL status) for each step's end point. The impact can therefore be in the outermost FULL border chunk (level 33), right next to proto chunks. SkyExplosions.explode -> Level.explode -> Explosion.explode() ray-marches about 10 blocks at power 6 and calls Level.getBlockState for every step. I confirmed with javap that this happens before isInWorldBounds and with either ExplosionInteraction, so also when block breaking is off. On ServerLevel that is getChunk(x,z,FULL,load=true): a blocking promotion or generation of the neighbouring chunk. The shells that stall (DistanceManager.inEntityTickingRange is false) sit exactly in the FULL ring just outside the simulation distance. On a default server (view = sim = 10) that ring is 2 chunks wide and borders unloaded chunks, which is where 160-200 block shots land (the report's own test 7). The builder's claim that 'chunks that are not loaded are never loaded for this' is false.",
      "fix": "Before exploding, require the whole blast footprint to be loaded, for example level.hasChunksAt(p.x-r, p.z-r, p.x+r, p.z+r) with r ≈ 2*power+2. Otherwise drop the shell. Or make predict stop one chunk before any chunk whose 3x3 neighbourhood is not FULL."
    },
    {
      "file": "C:\\Users\\Sayan\\Desktop\\test claude\\.claude\\worktrees\\wf_f2747da0-270-2\\src\\main\\java\\com\\craftostudio\\skyforce\\ground\\ShellEntity.java",
      "line": 97,
      "severity": "major",
      "title": "The Taureau gunner never sees or hears the impact at artillery range",
      "evidence": "Artillery shells explode through SkyExplosions.explode. ServerLevel.explode sends ClientboundExplodePacket only to players within 64 blocks (distanceToSqr < 4096). The extra sendParticles calls use the public overload, which passes overrideLimiter=false (javap: iconst_0), so they reach only players within 32 blocks. BIG_EXPLOSION is a variable-range event at volume 2+0.5*power = 5, so it is sent within 80 blocks. Typical Taureau shots land 100-200 blocks from the gunner, so the gunner gets no flash, smoke or sound. With explosionsBreakBlocks off nothing at all shows, so fire cannot be adjusted. The long trail and the whistle were extended for range; the impact was not.",
      "fix": "In ArtilleryShellEntity, override the impact path (onHit and fastForward). After the explosion, loop over the ServerLevel players within about 256 blocks and call server.sendParticles(player, EXPLOSION_EMITTER/LARGE_SMOKE, true, ...). Play a fixed-range copy of big_explosion, for example BuiltInGun.farSound-style Holder.direct(SoundEvent.createFixedRangeEvent(id, 256)), with a matching volume."
    },
    {
      "file": "C:\\Users\\Sayan\\Desktop\\test claude\\.claude\\worktrees\\wf_f2747da0-270-2\\src\\main\\java\\com\\craftostudio\\skyforce\\ground\\HydreEntity.java",
      "line": 429,
      "severity": "minor",
      "title": "Flak burst puffs are only sent within 32 blocks of the burst, so the gunner rarely sees them",
      "evidence": "burst() uses server.sendParticles(type, x, y, z, ...), which is limited to players within 32 blocks (overrideLimiter=false, javap of ServerLevel.sendParticles). Rounds arm only after about 14 blocks, and a jet_bullet (inertia 0.95) flies up to about 94 blocks, so most bursts happen 30-90 blocks from the Hydre. The crack sound reaches only 48 blocks. The report's test 3 ('smoke puff plus a crack') fails at normal engagement range.",
      "fix": "Send the puff with server.sendParticles(player, type, true, ...) to each player within about 160 blocks. Optionally widen the crack with a fixed-range sound."
    },
    {
      "file": "C:\\Users\\Sayan\\Desktop\\test claude\\.claude\\worktrees\\wf_f2747da0-270-2\\src\\main\\java\\com\\craftostudio\\skyforce\\ground\\ArtilleryShellEntity.java",
      "line": 144,
      "severity": "minor",
      "title": "A steep shot silently vanishes at the top of its arc while the HUD still shows an impact",
      "evidence": "IA BulletEntity.tick discards the projectile when getDeltaMovement().lengthSqr() < 0.1, and ShellEntity.tick calls it through super.tick(). At the apex only the horizontal speed is left: 2.5*cos(θ). That is below 0.316 when the world elevation is above about 82.7°. Elevation is clamped relative to the hull (0..60°), and GroundVehicleEntity pitches the hull up to 25°. With the turret facing uphill, the world elevation reaches 85°: the shell disappears in mid-air with no explosion. predict() does not model this discard, so the HUD and the red diamond show a landing that never happens.",
      "fix": "Limit the launch direction's world pitch to about 80° in Howitzer/Taureau, for example by clamping aimDirection before tryFire and in predictImpact. Or model the low-speed discard in predict and show 'no impact'."
    },
    {
      "file": "C:\\Users\\Sayan\\Desktop\\test claude\\.claude\\worktrees\\wf_f2747da0-270-2\\src\\main\\java\\com\\craftostudio\\skyforce\\ground\\BuiltInGun.java",
      "line": 64,
      "severity": "minor",
      "title": "Every built-in shot sends a FireResponse to every player in the dimension (10 per second per firing Hydre)",
      "evidence": "tryFire calls BulletWeapon.fire. That method sends a FireResponse (six doubles) to every player in ((ServerLevel) level).players(), with no distance check, and each client spawns particles from it. The Hydre also broadcasts its own muzzle entity events, so for it these packets add nothing, and each firing Hydre sends 10 of them per second to every player in the dimension. The V1 coax did the same at 6.7 per second; V2 multiplies it.",
      "fix": "In BuiltInGun, spawn the bullets directly: copy fire()'s position and speed maths without the FireResponse loop. Or send the FireResponse only to players within about 64 blocks. The vehicles' entity events already draw the muzzle effects."
    }
  ]
}
