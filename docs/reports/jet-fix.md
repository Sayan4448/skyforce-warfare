Branch: worktree-wf_c2b12bed-79c-7
Commit: 63a3364 ("jet fixes: bank from own yaw sample, visuals after super.tick, fireWeapon bounds check, flare weapon slot, HUD clearance")
Worktree: C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_c2b12bed-79c-7
compileJava: BUILD SUCCESSFUL. The game was not run.

Findings:
1. FauconEntity setZRot, the bank always reads 0: FIXED.
   - Verified with javap. ClientLevel.tickNonPassenger and ServerLevel.tickNonPassenger call setOldPosAndRot() just before tick(), and that sets yRotO = getYRot(). IA AircraftEntity.tick calls setZRot first, so the old `getYRot() - yRotO` was always 0.
   - Fix: a new field `private float bankYaw = Float.NaN`. setZRot samples it on every call, before the ground/air branches: `yawRate = isNaN ? 0 : wrapDegrees(getYRot() - bankYaw); bankYaw = getYRot();`. The rest is unchanged.
   - IA only calls setZRot from AircraftEntity.tick (grepped), so the sample is taken once per tick.
2. tickVisuals() reads xo/yRotO/xRotO after setOldPosAndRot, so all its rates are 0: FIXED.
   - Same root cause, verified the same way. The call now runs after super.tick() in the client branch, where xo/yo/zo, yRotO, xRotO and prevRoll hold the start-of-tick values. The javadoc is updated.
   - adaptPlayerRotation is still set before super.tick().
   - The gear drag in updateVelocity and getBaseTrailWidth now read last tick's gear and visualSpeed. That one-tick lag is harmless.
3. fireWeapon has no bounds check: FIXED. The override is the same as GroundVehicleEntity's: null slot list or index out of range means the call is ignored. getWeapons() is a Map<Integer, List<Weapon>> keyed by inventory slot index (checked in the IA source).

Integration tasks:
1. faucon.json, 4th weapon slot for the flare launcher: DONE.
   - Slot order: weapon 0-3, upgrade 4-5, booster 6, boiler 7, inventory 8-16 (3x3).
   - lastSyncIndex is 7 (the boiler), so slots 0-6 sync, all 4 weapons included. I checked IA's SparseSimpleInventory: it syncs indices `tickCount % lastSyncIndex`.
   - weaponMounts[3] binds to the 4th weapon slot, because VehicleData pops the weapon slots in JSON order:
     - DROP (0, 0.6, -3.0)
     - FRONT (0, 0.45, 1.0), a belly hardpoint facing forward
     - ROTATING (0, 1.6, -1.8)
   - GUI: weapons 2x2 at (50,24) (72,24) (50,46) (72,46); upgrades (50,68) (72,68); booster (17,66); boiler (17,40); inventory (98,18).
   - A script checked the drawn frames from IA's SlotRenderer sizes: slot 22x22 at -3, boiler 24x39 at (-4,-18), inventory 18x18. Nothing overlaps.
   - The container height stays 86, the same as IA's biplane layout.
2. fireWeapon bounds check: DONE (same as finding 3).
3. HUD collisions: DONE, in JetHud only.
   - The "beside hotbar" test now keeps the box clear of centre-100, not centre-91. IA's mini-HUD (from the gyroscope_hud upgrade) draws its speed readout at width/2-100, so the old limit could overlap it by up to 5px.
   - On narrow screens the box was lifted by a fixed 62px. It is now lifted by `max(gui.leftHeight, gui.rightHeight) + 2`. I verified with javap that ForgeGui resets both fields to 39 each frame. Our overlay is registerAboveAll, so it reads the final stack: vanilla bars, IA's vehicle hearts (+10) and the mini-HUD row.
   - Weapon HUD: its panel is pinned bottom-right (width-4-panelW). The jet box always stays in the left half (beside hotbar: its right edge is at most width/2-104; lifted, it spans 6..~120 at the 320 minimum width). They do not collide, so I made no change for it.

New translatable keys: {}

Follow-ups outside my scope (files I was not allowed to edit):
- The slot indices moved, so `tools/test/datapack/data/sft/functions/spawn_jet.mcfunction` and `tools/test/scenarios/v1_premerge.txt` are now wrong: their coal_block in Slot 6 lands in the booster slot, so a spawned jet gets no fuel.
  - Correct slots: coal → Slot 7; gunpowder, missile and bomb → Slots 8, 9, 10.
  - Optionally add `skyforce:flare_launcher` in Slot 3 and `skyforce:flare_cartridge` in the inventory.
- Any saved Faucon from before this change has its upgrades, booster, boiler and inventory items shifted by one slot.
- The slot table in docs/reports/jet.md is out of date.

To check in game:
- Banking: in flight, mouse and keyboard modes, the jet banks into turns. The pilot, the server and a second player watching all see it. Wings level on the ground with no snap right after take-off.
- Gear: it now retracts above about 4.5 blocks and 80 km/h. Level speed should be about 216 km/h, and 360 km/h with afterburner (before, gear drag held it to about 180 / 300 km/h).
- STALL no longer flashes in normal flight. It flashes only when slow.
- A second player sees the elevators and rudder move, and the wingtip trails above about 160 km/h.
- The engine loop pitch rises with speed.
- Inventory screen: 4 weapon slots in a 2x2 block, with no overlap with the boiler, booster or inventory. A flare launcher in the 4th weapon slot fires flares from the tail when G is pressed, and no slot crashes.
- HUD: on a narrow window (GUI scale where width is under ~430) the jet panel sits above the hearts and armour. With the gyroscope HUD upgrade in third person, the jet panel does not cover IA's speed readout. The weapon panel at bottom-right does not touch the jet panel.

Not done: I did not check the stall text (h/2+14) against IA's full first-person HUD warning text. I did not run the game.
