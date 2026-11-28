gamerule sendCommandFeedback false
function sft:x20_clean
forceload add -16 0 16 900
forceload add 400 -70
gamerule doTileDrops false
gamerule doMobLoot false
difficulty normal
time set 6000
weather clear
kill @e[type=item]
