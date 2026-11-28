package com.craftostudio.skyforce.bombs;

/** English fallbacks of the bomb texts (the language files carry the real French / English ones). */
final class BombTexts {
    static String description(BombType type) {
        return switch (type) {
            case NUKE -> "Blinding flash, fireball and mushroom cloud: destroys everything in a huge sphere, then leaves a radioactive zone.";
            case NAPALM -> "Spreads a sheet of fire about 12 blocks wide that burns for 10 seconds under thick black smoke.";
            case THERMOBARIC -> "Releases a fuel cloud, then ignites it: a pressure blast that hurts even behind thin walls.";
            case BUNKER_BUSTER -> "Drills 8 to 12 blocks into the ground before exploding deep down.";
            case TITAN -> "Huge blast (radius ~16) that flattens everything: wide but shallow crater.";
            case EMP -> "Blue electromagnetic wave: cuts vehicle engines and weapons for 10 seconds and scrambles their HUD.";
            case SINGULARITY -> "Opens a black hole that pulls in creatures and loose blocks for 5 seconds, then implodes.";
            case CRYO -> "Freezes the area: ice, snow, frozen water; creatures are slowed down and frosted.";
            case TESLA -> "Electric storm: lightning keeps striking the area for 5 seconds.";
            case SEISMIC -> "Earthquake: the ground cracks, shakes and throws blocks around.";
            case SMOKE -> "Huge smoke screen for 20 seconds: missiles cannot lock on anything inside.";
            case SHRAPNEL -> "Bursts above the ground into fragments: heavy damage to creatures in a wide radius, no damage to blocks.";
        };
    }

    private BombTexts() {}
}
