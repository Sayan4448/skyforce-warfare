{
  "findings": [
    {
      "file": "src/main/java/com/craftostudio/skyforce/bombs/Collapse.java",
      "severity": "major",
      "title": "JOBS is static and never cleared, so in singleplayer, pending collapses carry over into the next world opened in the same session (same owner UUID, same coords)",
      "fix": "Subscribe to ServerStoppingEvent (or LevelEvent.Unload) and call JOBS.clear(). The cracks need no cleanup there because the level is going away."
    },
    {
      "file": "src/main/java/com/craftostudio/skyforce/bombs/Collapse.java",
      "severity": "major",
      "title": "Packet flood: crack() sends destroyBlockProgress for every crack every tick, and up to 1500 cracks per job x 16 jobs x 20 tps can be live. consider() also plays one sound per new crack, up to about 400 per tick",
      "fix": "Send destroyBlockProgress only when the stage (age*10/CRACK_TICKS) changes. Cap live cracks per job (e.g. 64) by having consider() return early when cracks.size() >= 64. Play the crack-start sound only for about 1 in 8 new cracks."
    },
    {
      "file": "src/main/java/com/craftostudio/skyforce/bombs/Collapse.java",
      "severity": "major",
      "title": "hanging() is local only: any intact span with 3+ air below its neighbours counts as hanging (house ceilings over 3-high rooms, bridges, cave roofs, big-tree branch logs). Intact player builds in the ring collapse even when they are attached to walls 2 blocks away",
      "fix": "Replace the 4-neighbour test with a bounded BFS over solid blocks (about 64 nodes, loaded chunks only) that stops when any visited block has non-air directly below. The block hangs only if none is found. Alternatively, only consider blocks next to positions the blast actually removed."
    }
  ]
}
