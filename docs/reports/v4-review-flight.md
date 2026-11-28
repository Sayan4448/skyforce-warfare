{
  "findings": [
    {
      "file": "src/main/java/com/craftostudio/skyforce/jet/JetEntity.java",
      "line": 539,
      "severity": "major",
      "title": "Remote lerpTo picks the wrong Euler triple at each vertical crossing because BANK is stale, so the remote jet twists 15-35°",
      "evidence": "`lerpTo` scores both triples with `entityData.get(BANK)`. On the server, `ServerEntity.sendChanges` broadcasts the move/rot packet before `sendDirtyEntityData()` (javap, non-passenger branch: Pos/Rot/PosRot/Teleport at offsets 709-973, then `sendDirtyEntityData` at 1016). The pilot's canonical flip (yaw+180, 180-p, bank+180) and its new BANK reach the server in the same tick (`syncBank` in JetEntity.tick, then `ServerboundMoveVehiclePacket` in LocalPlayer.tick). The remote therefore receives the flipped yaw/pitch while BANK still holds the pre-flip value. With a stale bank, the yaw term (180 vs 0) and the bank term (0 vs 180) cancel, so only the pitch decides: direct = |p'-p_r| = |b-a| against other = a+b. The remote pitch always lags on the canonical side, so `direct` wins every time, at both verticals of a loop. The remote then interpolates yaw and roll by ±18°/tick toward the wrong triple until the next packet (updateInterval 3). Simulation of a straight 3.5°/tick loop with IA's 10-step lerp (scratchpad/review4/remote.py): the twist against the correct path peaks at 16° at the first vertical and 35° at the second, and takes about 20 ticks to fade. With the bank term removed, the twist is 0. This contradicts in-game check 10 ('no half spin').",
      "fix": "Do not score the triples with the synced bank in lerpTo; yaw+pitch alone pick the right triple (yaw differs by ~180° between them). Alternatively, store the raw packet yaw/pitch and make the remoteFlipped decision at the start of the next tick(), after the same-tick SetEntityData packet has updated BANK."
    },
    {
      "file": "src/main/java/com/craftostudio/skyforce/jet/CockpitView.java",
      "line": 18,
      "severity": "major",
      "title": "The crosshair no longer matches the aim for jet pilots in keyboard mode: remotes, bows, vanilla pick and IA turret weapons fire along the cockpit-relative look (V3 regression)",
      "evidence": "In V4 the player's rotation aboard is cockpit-relative (yaw = vehicle yaw + offset, pitch = head pitch only), but the screen centre is attitude × look. Several consumers still read the player rotation as the world look. (1) RemoteAim.java:23 and OrbitalRemoteItem.java:96 raycast along `player.getViewVector(1)` on both client and server (ServerPlayer gets the relative rotation from ServerboundMovePlayerPacket.Rot). WeaponInput.java:227 explicitly keeps 'food, remotes, bows' usable aboard. (2) GameRenderer.pick (called first in renderLevel, javap) uses the camera entity's view vector, so block outline, entity targeting and bows are off as well. (3) IA's RotationalManager.getCamera (rotary cannon, heavy crossbow; both fit the 'weapon' slots via TypedSlotDescription(WeaponItem)) builds the aim from pilot.getXRot/getYRot plus vehicle roll/pitch only when adaptPlayerRotation is true. V4 sets it false for the local jet pilot and now for the Frelon rider too (V3 Frelon kept IA's true, so the aim matched its tilted view). (4) StrikeMarkers.java:110 draws the caller's laser from getViewVector. In V3 keyboard mode, positionRider added the jet's yaw and pitch to the player rotation, so crosshair = aim. Example: a pilot diving at 40° with the target under the crosshair calls the strike remote and the ray goes out horizontally ('no target'). The report's claim 'Nothing does today' is false.",
      "fix": "Choose one convention and make it consistent. Option A: keep the player rotation equal to the world look direction (update yaw/pitch from the camera forward each tick, store the cockpit-relative look separately for the camera), so every vanilla, IA and skyforce consumer stays correct. Option B: add a common helper, e.g. CockpitView.worldLook(player) = Attitude.of(vehicle yaw, pitch, roll/BANK) × relative look (valid on the server: canonical yaw/pitch from the move packet, roll = BANK). Route RemoteAim, OrbitalRemoteItem and StrikeMarkers through it as integration requests, and handle vanilla pick and IA's RotationalManager (for example, keep adaptPlayerRotation semantics for weapon aim)."
    },
    {
      "file": "src/main/java/com/craftostudio/skyforce/jet/JetEntity.java",
      "line": 785,
      "severity": "minor",
      "title": "Elevators show a push (wrong way) for the whole upper half of every loop on the pilot's client",
      "evidence": "tickVisuals runs after updateController, which always ends in the canonical triple (`canonicalize()`). In the upper half of a loop the canonical triple is (yaw+180, 180-p_working, roll+180): while the pilot pulls S, the working pitch decreases, so the canonical `getXRot() - xRotO` is positive ('+ = nose down'). `elevatorLeft/Right += (-pitchCmd * elevatorPitchDeg ...)` then deflects the trailing edges down from one vertical to the other. Remote clients interpolate in the continuous triple (remoteFlipped), so they show the correct deflection: the pilot's third-person view and every other player disagree. The V4 contract asks for loops 'sans bug d'angle'.",
      "fix": "Derive pitchCmd in the head-up frame, for example multiply it by Math.signum(Mth.cos(roll * DEG)) (canonical roll near ±180 means the canonical pitch axis is reversed), or compute it from the body-frame pitch rate between the interpolated orientations."
    },
    {
      "file": "src/main/java/com/craftostudio/skyforce/jet/JetEntity.java",
      "line": 638,
      "severity": "minor",
      "title": "Dismounting or bailing out of a pitched or rolled jet snaps the view by the jet's attitude",
      "evidence": "Aboard in keyboard mode, the player's rotation is cockpit-relative and CockpitCamera adds the vehicle attitude every frame. Nothing converts the rotation back to a world look when the player leaves the jet: no removePassenger or onPassengerDismount handling in JetEntity or FrelonEntity. Only the V key converts it, via CockpitCamera.lookToWorld/lookToCockpit. At an in-flight dismount (IA's double-press) or when the jet is destroyed, the view jumps instantly by the jet's pitch and roll, for example 60° up out of a 60° dive. V3 kept the player rotation as the world look, so it had no jump.",
      "fix": "On the client, when the local player is removed from a CockpitView vehicle with cockpitFollows true, apply the same conversion as CockpitCamera.lookToWorld (vehicle attitude × relative look → world yaw/pitch, also setting yRotO/xRotO). For example, override removePassenger in JetEntity and FrelonEntity, or watch for a vehicle change in the client tick."
    }
  ]
}
