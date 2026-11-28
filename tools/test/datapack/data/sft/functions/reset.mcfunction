function sft:flatten
kill @e[type=!player]
gamemode creative @a
time set 6000
weather clear
effect give @a minecraft:resistance 99999 4 true
clear @a
