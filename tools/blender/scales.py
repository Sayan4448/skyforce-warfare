"""Per-model global scale (docs/V3-CONTRACT.md section 0), applied by sfspec.Model.apply_scale before painting.

Specs keep their V1/V2 coordinates; every position, pivot and contract point of a model listed here is
multiplied by its factor in the exported .bbmodel (tools/validate/contract.txt holds the scaled pivots).
A model not listed keeps scale 1 (the Frelon is designed at its final size).
"""

VEHICLE = 1.5     # "on est trop grand": jets and tracked vehicles
JEEP = 1.25
WEAPON = 1.5      # mounted weapon models, like the jets that carry them
PROJECTILE = 1.25

SCALES = {
    # jets
    "faucon": VEHICLE, "gerfaut": VEHICLE, "marteau": VEHICLE, "corbeau": VEHICLE,
    # ground
    "rhino": VEHICLE, "hydre": VEHICLE, "taureau": VEHICLE, "mule": JEEP,
    # weapon models (rendered at the mount point by SimpleWeaponRenderer)
    "jet_gun": WEAPON, "missile_pod": WEAPON, "bomb_rack": WEAPON, "flare_launcher": WEAPON,
    "rocket_pod": WEAPON, "heavy_gun": WEAPON, "cluster_bomb_rack": WEAPON, "orbital_beacon_rack": WEAPON,
    # projectiles
    "missile_projectile": PROJECTILE, "bomb_projectile": PROJECTILE, "shell_projectile": PROJECTILE,
    "rocket_projectile": PROJECTILE, "bomblet_projectile": PROJECTILE, "beacon_projectile": PROJECTILE,
    "artillery_shell_projectile": PROJECTILE, "cluster_bomb_projectile": PROJECTILE,
    # V4 special bombs (specs/bombs_v4.py), same factor as every projectile
    **{f"{b}_projectile": PROJECTILE for b in (
        "nuke_bomb", "napalm_bomb", "thermobaric_bomb", "bunker_buster", "titan_bomb", "emp_bomb",
        "singularity_bomb", "cryo_bomb", "tesla_bomb", "seismic_bomb", "smoke_bomb", "shrapnel_bomb")},
}


def scale_of(model_id):
    return SCALES.get(model_id, 1.0)
