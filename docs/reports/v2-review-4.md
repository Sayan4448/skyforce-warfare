{
  "findings": [
    {
      "file": "C:\\Users\\Sayan\\Desktop\\test claude\\.claude\\worktrees\\wf_f2747da0-270-1\\src\\main\\java\\com\\craftostudio\\skyforce\\jet\\client\\JetEffects.java",
      "line": 34,
      "severity": "minor",
      "title": "Twin-nozzle flame budget doubles on DECREASED particles instead of being shared",
      "evidence": "`int count = Math.max(1, (status == ParticleStatus.DECREASED ? 1 : 2) / Math.max(1, nozzleCount));` is called once per nozzle from JetEntity.emitNozzleParticles (loop over t.nozzles, passing t.nozzles.size()). With 2 nozzles (Gerfaut): ALL gives 2/2=1 per nozzle, 2 in total, the same as the Faucon. DECREASED gives 1/2=0, which max() raises to 1 per nozzle, so 2 in total against the Faucon's 1. The javadoc and the report both say twin-engine jets 'share the single-nozzle particle budget', and that is false on DECREASED. The effect is visual and costs a little performance. Nothing crashes.",
      "fix": "Spread the per-tick total over the nozzles instead of flooring per nozzle. For example, compute `total = DECREASED ? 1 : 2` in emitNozzleParticles and give nozzle i `total / n + (i < total % n ? 1 : 0)` licks, alternating the starting nozzle with tickCount. Or pass `total` and the nozzle index, and skip the call when the share is 0."
    },
    {
      "file": "C:\\Users\\Sayan\\Desktop\\test claude\\.claude\\worktrees\\wf_f2747da0-270-1\\src\\main\\java\\com\\craftostudio\\skyforce\\jet\\client\\JetRenderer.java",
      "line": 48,
      "severity": "minor",
      "title": "Only one 'rudder' hinge is hooked, but the Gerfaut and Marteau have twin fins",
      "evidence": "The renderer hooks `.add(\"rudder\", (e, yaw, time, pose) -> pose.mulPose(Axis.YP.rotationDegrees(lerp(prevRudder, rudder))))`. IA's BBModelRenderer.renderObject calls modelPartRenderer.animate(bone.name, ...) on each group, rotating it about that group's own pivot. V2-CONTRACT §4 gives the Gerfaut '2 dérives à x ±0.9' and the Marteau a 'double dérive en H'. The builder's integration request to the assets module only says 'use the shared group names'. A natural asset layout is one `rudder` group that holds both rudders and pivots on the centreline. Its ±18-20° Y rotation would then swing both surfaces in an arc around x=0, detaching them from their fins, instead of hinging each on its own fin. The renderer gives the assets module no other hook, and the request does not state the constraint.",
      "fix": "Hook `rudder_left` and `rudder_right` with the same rotation as `rudder` (a missing group is never hooked, so the single-fin Faucon is unaffected). Tell the assets module that each twin-fin rudder needs its own group, pivoted on its own fin hinge. Or require two separate groups, each named exactly `rudder` with its own hinge pivot: hooks match by name at each group, so both would hinge correctly."
    }
  ]
}
