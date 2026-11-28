package net.minecraft.resources;

// Test-only stand-in: the real class drags in all of Minecraft's codecs at static init.
// IA's jar calls the SRG getters, so both names are provided.
public class ResourceLocation {
    private final String ns, path;
    public ResourceLocation(String ns, String path) { this.ns = ns; this.path = path; }
    public ResourceLocation(String id) { int i = id.indexOf(':'); this.ns = i < 0 ? "minecraft" : id.substring(0, i); this.path = i < 0 ? id : id.substring(i + 1); }
    public String getNamespace() { return ns; }
    public String m_135827_() { return ns; } // SRG name of getNamespace
    public String m_135815_() { return path; } // SRG name of getPath
    public String getPath() { return path; }
    @Override public String toString() { return ns + ":" + path; }
}
