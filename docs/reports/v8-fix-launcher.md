I fixed both findings. The build passes (compileJava processResources: BUILD SUCCESSFUL in 15s) and the fixes are committed as 7eec34d on branch worktree-wf_f1e76e7f-403-2 (worktree C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_f1e76e7f-403-2).

1. Wrong terrain in the map corners: real, fixed. In C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_f1e76e7f-403-2\src\main\java\com\craftostudio\skyforce\launcher\client\LauncherScreen.java, `terrain()` now draws only the square that fits inside the painted circle, minus one chunk because the player can stand up to 8 blocks from the launcher:
   `double reach = MinimapTerrainAccess.REACH / Math.sqrt(2) - 16` (about 85 blocks, down from 144). The class comment now says ~85 blocks.
2. Raw lang key shown as the block name: real, fixed. All 17 keys from the report are now in C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_f1e76e7f-403-2\src\main\resources\assets\skyforce\lang\en_us.json and fr_fr.json. They were added at the end of each file; existing lines are unchanged and both files still parse as valid JSON.

Not done: no in-game test, and `graphify update .` was not run. Live terrain on the map now stops at about 85 blocks around the launcher; beyond that only the grid shows.
