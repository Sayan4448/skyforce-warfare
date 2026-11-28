{
  "findings": [
    {
      "file": "src/main/java/com/craftostudio/skyforce/weapon/LockTargetMessage.java",
      "line": 217,
      "severity": "minor",
      "title": "Early lock packet is dropped: client shows LOCK while the server has no lock, so missiles fly unguided (V1 regression)",
      "evidence": "The client starts its lock timer on its own ticks (WeaponInput.updateLock: seek at T0, `(id,true)` once lockTicks >= lockRequired). The server accepts only if `level.getGameTime() - seek.since() >= lockTicks(target) - SEEK_SLACK` (Targeting.seekDone, line 129). When this check fails, receive() just returns and stores nothing. The client already played LOCK_TONE and set lockedId, and it does not retry until the 20-tick refresh. The check fails in two cases: (1) the seek packet arrives more than 6 ticks (300 ms) later than the lock packet relative to its send time (a TCP stall or retransmit right after the seek); (2) the server runs below 20 TPS, because 20 client ticks are fewer server ticks. Thresholds: 14/20 for normal targets means TPS < 14; 34/40 for stealth means TPS < 17. In that window lockedTarget() returns null and MissileLauncher fires a dumb missile. In V1 the first `(id)` packet set the lock immediately.",
      "fix": "Do not drop a premature lock. Store it as a pending lock (target, player, earliest = seek.since + lockTicks - SEEK_SLACK) and treat it as valid in holdsLock/lockedTarget once gameTime >= earliest. Alternatively, have the client resend `(id,true)` every few ticks until the first refresh. Either way, timing stays enforced and the lag case recovers."
    },
    {
      "file": "src/main/java/com/craftostudio/skyforce/weapon/Targeting.java",
      "line": 125,
      "severity": "minor",
      "title": "Seek has no age or continuity limit: a modified client can pre-seek once and lock instantly later, which defeats stealth lock time",
      "evidence": "startSeek stores `since` once per vehicle. Only clearLock (id -1, which a modified client never sends) removes it. seekDone checks only `elapsed >= lockTicks - 6`, with no upper bound, and LockTargetMessage validates the 35° cone only at the seek instant and at the lock instant. A forged client can send `(X,false)` the moment a Corbeau is briefly within 35°, then send `(X,true)` at any later time when X is in the cone with line of sight, and gets an instant lock. A legit client must hold X inside 12° for 40 continuous ticks. The report's claim that without this check 'stealth would mean nothing' still holds for any client that pre-seeks.",
      "fix": "Bound the seek age for a new lock, e.g. accept only if lockTicks - SEEK_SLACK <= elapsed <= lockTicks + LOCK_REFRESH + slack, so the one-refresh lag recovery still works. Optionally re-check the cone server side while the seek is pending (sample it in lockedTarget or in a server tick) and drop the seek when the target leaves the cone."
    },
    {
      "file": "src/main/java/com/craftostudio/skyforce/weapon/OrbitalBeaconRack.java",
      "line": 64,
      "severity": "minor",
      "title": "30 s beacon recharge is a vanilla item cooldown: reset by relog or death, and not tied to the orbitalCooldownTicks config",
      "evidence": "canRelease and onReleased use `gunner.getCooldowns()` (ItemCooldowns). javap shows ItemCooldowns has no save/load, and ServerPlayer.restoreFrom does not copy it, so a disconnect/reconnect or a respawn clears the recharge immediately. Vanilla also saves and restores the riding aircraft with the player, so relogging mid-flight is quick. The duration is hard-coded `COOLDOWN = 600` (line 28), while SkyConfig.ORBITAL_COOLDOWN_TICKS throttles the remote only. An admin who raises the orbital cooldown to limit strikes cannot limit the beacon path to OrbitalStrikeEntity.spawn. The orbital remote has the same relog weakness, but the beacon is a second, separately timed strike source.",
      "fix": "Store the last beacon release time in persistent player data (`getPersistentData()` under PERSISTED_NBT_TAG, or a capability) and check it in canRelease. Keep the item cooldown only as the client/HUD mirror. Derive the duration from config, e.g. max(600, ORBITAL_COOLDOWN_TICKS) or a dedicated beaconCooldownTicks key."
    },
    {
      "file": "src/main/java/com/craftostudio/skyforce/weapon/SkyWeapon.java",
      "line": 39,
      "severity": "minor",
      "title": "New abstract SkyWeapon.group() breaks compilation of any other module's SkyWeapon subclass at integration",
      "evidence": "`public abstract WeaponGroup group();` was added to the shared base class. The ground module's V2 Hydre ('missiles sol-air, réutilise MissileEntity/Targeting', V2-CONTRACT §2) and any jet-module weapon written against the V1 API will fail to compile on merge if they extend SkyWeapon directly. Ground vehicles never go through WeaponInput (it excludes GroundVehicleEntity), so these subclasses do not even need a group.",
      "fix": "Give group() a default implementation in SkyWeapon (e.g. GUN, or a dedicated NONE that WeaponInput ignores) instead of making it abstract, or tell the ground and jet integrators explicitly in the report."
    }
  ]
}
