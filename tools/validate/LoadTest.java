import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import immersive_aircraft.resources.bbmodel.*;
import net.minecraft.resources.ResourceLocation;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Feeds .bbmodel files through Immersive Aircraft 1.5.0's real BBModel parser and checks them.
 * Usage: java LoadTest contract.txt a.bbmodel b.bbmodel ...
 * Checks: parse, faces > 0, finite positions/normals/UVs, UVs inside the texture, texture location
 * skyforce:textures/entity/<id>.png, every group visible, contract names (root: = top-level group)
 * and pivots (name@x,y,z in blocks); elem:<prefix>* = at least one element (cube/mesh) whose name starts with
 * the prefix (V3: glass_* canopy elements drawn translucent by the renderers).
 */
public class LoadTest {
    record Req(String name, boolean root, float[] pivot) {}

    public static void main(String[] args) throws Exception {
        Map<String, List<Req>> contract = readContract(Path.of(args[0]));
        int failures = 0;
        for (int i = 1; i < args.length; i++) {
            failures += check(Path.of(args[i]), contract);
        }
        System.out.println(failures == 0 ? "ALL MODELS OK" : ("FAILURES: " + failures));
        System.exit(failures == 0 ? 0 : 1);
    }

    static Map<String, List<Req>> readContract(Path p) throws Exception {
        Map<String, List<Req>> out = new HashMap<>();
        for (String line : Files.readAllLines(p)) {
            line = line.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] kv = line.split(":", 2);
            List<Req> reqs = new ArrayList<>();
            for (String tok : kv[1].trim().split("\\s+")) {
                if (tok.isEmpty()) continue;
                if (tok.startsWith("elem:")) {
                    reqs.add(new Req(tok, false, null));
                    continue;
                }
                boolean root = tok.startsWith("root:");
                if (root) tok = tok.substring(5);
                float[] pivot = null;
                int at = tok.indexOf('@');
                if (at >= 0) {
                    String[] c = tok.substring(at + 1).split(",");
                    pivot = new float[]{Float.parseFloat(c[0]), Float.parseFloat(c[1]), Float.parseFloat(c[2])};
                    tok = tok.substring(0, at);
                }
                reqs.add(new Req(tok, root, pivot));
            }
            out.put(kv[0].trim(), reqs);
        }
        return out;
    }

    static int check(Path file, Map<String, List<Req>> contract) throws Exception {
        String id = file.getFileName().toString().replace(".bbmodel", "");
        List<String> errors = new ArrayList<>();
        BBModel m;
        try {
            JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            m = new BBModel(json, new ResourceLocation("skyforce", id));
        } catch (Exception e) {
            System.out.println(id + ": PARSE FAILED " + e);
            return 1;
        }
        String expectedTex = "skyforce:textures/entity/" + id + ".png";
        if (m.textures.size() != 1 || !m.textures.get(0).location.toString().equals(expectedTex)) {
            errors.add("texture location " + (m.textures.isEmpty() ? "none" : m.textures.get(0).location));
        }
        int faces = 0;
        for (BBObject o : m.objects.values()) {
            if (!(o instanceof BBFaceContainer c)) continue;
            for (BBFace f : c.getFaces()) {
                faces++;
                if (f.texture != m.textures.get(0)) errors.add(o.name + ": face without the model texture");
                for (BBFace.BBVertex v : f.vertices) {
                    float[] vals = {v.x, v.y, v.z, v.nx, v.ny, v.nz, v.u, v.v};
                    for (float x : vals) {
                        if (!Float.isFinite(x)) {
                            errors.add(o.name + ": NaN/inf in vertex data");
                            break;
                        }
                    }
                    if (Math.abs(v.nx * v.nx + v.ny * v.ny + v.nz * v.nz - 1) > 1e-3) errors.add(o.name + ": bad normal");
                    if (v.u < -1e-4 || v.u > 1.0001 || v.v < -1e-4 || v.v > 1.0001) errors.add(o.name + ": UV outside texture");
                }
            }
        }
        if (faces == 0) errors.add("no faces");
        // mesh normals come from vertex winding: they must point away from the (convex) element centre
        for (BBObject o : m.objects.values()) {
            if (!(o instanceof BBMesh mesh)) continue;
            float cx = 0, cy = 0, cz = 0;
            int n = 0;
            for (BBFace f : mesh.getFaces()) for (BBFace.BBVertex v : f.vertices) { cx += v.x; cy += v.y; cz += v.z; n++; }
            cx /= n; cy /= n; cz /= n;
            for (BBFace f : mesh.getFaces()) {
                float fx = 0, fy = 0, fz = 0;
                for (BBFace.BBVertex v : f.vertices) { fx += v.x / 4; fy += v.y / 4; fz += v.z / 4; }
                BBFace.BBVertex v0 = f.vertices[0];
                if (v0.nx * (fx - cx) + v0.ny * (fy - cy) + v0.nz * (fz - cz) < -1e-5) errors.add(o.name + ": inward normal");
            }
        }

        // walk the outliner tree as the renderer does
        Map<String, Integer> depth = new HashMap<>();
        Map<String, BBObject> byName = new HashMap<>();
        Deque<Object[]> stack = new ArrayDeque<>();
        for (BBObject o : m.root) stack.push(new Object[]{o, 0});
        int groups = 0;
        while (!stack.isEmpty()) {
            Object[] e = stack.pop();
            BBObject o = (BBObject) e[0];
            int d = (Integer) e[1];
            if (o instanceof BBBone b) {
                groups++;
                if (!b.visibility) errors.add("group " + b.name + " not visible");
                depth.putIfAbsent(b.name, d);
                byName.putIfAbsent(b.name, b);
                for (BBObject c : b.children) stack.push(new Object[]{c, d + 1});
            }
        }
        for (Req r : contract.getOrDefault(id, List.of())) {
            if (r.name().startsWith("elem:")) {
                String prefix = r.name().substring(5).replace("*", "");
                boolean found = m.objects.values().stream()
                        .anyMatch(o -> o instanceof BBFaceContainer && o.name.startsWith(prefix));
                if (!found) errors.add("no element named " + prefix + "*");
                continue;
            }
            Integer d = depth.get(r.name());
            if (d == null) {
                errors.add("missing group " + r.name());
                continue;
            }
            if (r.root() && (d != 0 || !m.objectsByName.containsKey(r.name()))) errors.add(r.name() + " must be a root group");
            if (r.pivot() != null) {
                BBObject b = byName.get(r.name());
                float[] p = r.pivot();
                if (Math.abs(b.origin.x - p[0]) > 0.01 || Math.abs(b.origin.y - p[1]) > 0.01 || Math.abs(b.origin.z - p[2]) > 0.01) {
                    errors.add(r.name() + " pivot " + b.origin + " != " + Arrays.toString(p));
                }
            }
        }
        String dump = System.getProperty("dump");
        if (dump != null) {
            // world-space (blocks) vertex + UV of every parsed face, for tools/validate/check_uv.py
            StringBuilder sb = new StringBuilder("[");
            for (BBObject o : m.objects.values()) {
                if (!(o instanceof BBFaceContainer c)) continue;
                for (BBFace f : c.getFaces()) {
                    if (sb.length() > 1) sb.append(",");
                    sb.append("{\"elem\":\"").append(o.name).append("\",\"v\":[");
                    for (int k = 0; k < 4; k++) {
                        BBFace.BBVertex v = f.vertices[k];
                        if (k > 0) sb.append(",");
                        sb.append(String.format(Locale.ROOT, "[%.5f,%.5f,%.5f,%.6f,%.6f]",
                                v.x + o.origin.x, v.y + o.origin.y, v.z + o.origin.z, v.u, v.v));
                    }
                    sb.append("]}");
                }
            }
            Files.writeString(Path.of(dump, id + ".faces.json"), sb.append("]").toString());
        }
        System.out.printf("%-20s root=%d objects=%d groups=%d faces=%d tex=%s %s%n", id, m.root.size(), m.objects.size(),
                groups, faces, m.textures.isEmpty() ? "-" : m.textures.get(0).location, errors.isEmpty() ? "OK" : "FAIL");
        new LinkedHashSet<>(errors).stream().limit(20).forEach(e -> System.out.println("    " + e));
        return errors.isEmpty() ? 0 : 1;
    }
}
