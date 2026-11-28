package com.craftostudio.skyforce.bombs;

/** STUB V4 (owned by the bombs module): the 12 special bombs. Ids are item ids ("<id>"), never reorder (synced by ordinal). */
public enum BombType {
    NUKE("nuke_bomb"),
    NAPALM("napalm_bomb"),
    THERMOBARIC("thermobaric_bomb"),
    BUNKER_BUSTER("bunker_buster"),
    TITAN("titan_bomb"),
    EMP("emp_bomb"),
    SINGULARITY("singularity_bomb"),
    CRYO("cryo_bomb"),
    TESLA("tesla_bomb"),
    SEISMIC("seismic_bomb"),
    SMOKE("smoke_bomb"),
    SHRAPNEL("shrapnel_bomb");

    private final String id;

    BombType(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }
}
