I fixed all 3 findings in `bombs/Collapse.java`. The build passes and the work is committed as `869d243` on `worktree-wf_20e854ec-367-2`, in C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_20e854ec-367-2. Nothing was tested in game.
- **JOBS carried over to the next world:** a new `ServerStoppingEvent` handler now calls `JOBS.clear()`.
- **Packet flood:** a crack now sends `destroyBlockProgress` only when its stage changes. Each job holds at most 64 live cracks (`MAX_CRACKS`). The crack-start sound plays for about 1 crack in 8.
- **Builds wrongly counted as hanging:** `hanging()` now floods through up to 64 connected solid blocks, sideways and up. If any of them has a non-air block below it, the block is held up. Unloaded chunks still count as held.
- **Limit:** a structure bigger than 64 blocks also counts as held, so big floating pieces never fall. This is marked with a `shortcut:` comment.

Build log: C:\Users\Sayan\Desktop\test claude\.claude\worktrees\wf_20e854ec-367-2\build-log.txt (gitignored, so it is not in the commit).
I did not add a unit test for `hanging()`.
