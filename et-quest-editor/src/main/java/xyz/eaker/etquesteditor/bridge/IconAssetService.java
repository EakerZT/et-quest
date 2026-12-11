package xyz.eaker.etquesteditor.bridge;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.neoforged.fml.loading.FMLEnvironment;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Resolves Minecraft item and fluid PNG textures from the active client {@link ResourceManager}
 * (following item/block model JSONs for {@code layer0}, {@code all}, {@code top}, {@code side}, etc.)
 * with in-memory caching for fast Web Editor icon rendering.
 */
public final class IconAssetService {
    private static final byte[] NOT_FOUND = new byte[0];
    private final Map<String, byte[]> cache = new ConcurrentHashMap<>();

    public byte[] resolveItemIcon(String namespace, String path) {
        String key = "item:" + namespace + ":" + path;
        byte[] cached = cache.get(key);
        if (cached != null) {
            return cached.length == 0 ? null : cached;
        }
        byte[] loaded = loadItemIconBytes(namespace, path);
        cache.put(key, loaded != null ? loaded : NOT_FOUND);
        return loaded;
    }

    public byte[] resolveFluidIcon(String namespace, String path) {
        String key = "fluid:" + namespace + ":" + path;
        byte[] cached = cache.get(key);
        if (cached != null) {
            return cached.length == 0 ? null : cached;
        }
        byte[] loaded = loadFluidIconBytes(namespace, path);
        cache.put(key, loaded != null ? loaded : NOT_FOUND);
        return loaded;
    }

    public void clearCache() {
        cache.clear();
    }

    private byte[] loadItemIconBytes(String ns, String path) {
        ResourceManager rm = clientResourceManager();
        if (rm == null) {
            return null;
        }
        // 1. Direct item texture
        byte[] direct = readTexture(rm, ns, "textures/item/" + path + ".png");
        if (direct != null) return direct;

        // 2. Follow item model JSON -> texture reference -> parent block model
        byte[] fromModel = resolveFromModel(rm, ns, "models/item/" + path + ".json", 0);
        if (fromModel != null) return fromModel;

        // 3. Direct block texture fallback
        byte[] blockDirect = readTexture(rm, ns, "textures/block/" + path + ".png");
        if (blockDirect != null) return blockDirect;

        // 4. Block model JSON fallback
        return resolveFromModel(rm, ns, "models/block/" + path + ".json", 0);
    }

    private byte[] loadFluidIconBytes(String ns, String path) {
        ResourceManager rm = clientResourceManager();
        if (rm == null) {
            return null;
        }
        byte[] still = readTexture(rm, ns, "textures/block/" + path + "_still.png");
        if (still != null) return still;
        byte[] fluidStill = readTexture(rm, ns, "textures/fluid/" + path + "_still.png");
        if (fluidStill != null) return fluidStill;
        return readTexture(rm, ns, "textures/block/" + path + ".png");
    }

    private byte[] resolveFromModel(ResourceManager rm, String ns, String modelPath, int depth) {
        if (depth > 4) {
            return null;
        }
        Optional<Resource> res = rm.getResource(Identifier.fromNamespaceAndPath(ns, modelPath));
        if (res.isEmpty()) {
            return null;
        }
        try (InputStream is = res.get().open();
             InputStreamReader reader = new InputStreamReader(is, StandardCharsets.UTF_8)) {
            JsonElement parsed = JsonParser.parseReader(reader);
            if (!parsed.isJsonObject()) {
                return null;
            }
            JsonObject obj = parsed.getAsJsonObject();
            if (obj.has("textures") && obj.get("textures").isJsonObject()) {
                JsonObject textures = obj.getAsJsonObject("textures");
                String[] preferredKeys = {"layer0", "all", "front", "side", "top", "particle", "texture"};
                for (String k : preferredKeys) {
                    if (textures.has(k) && textures.get(k).isJsonPrimitive()) {
                        String ref = textures.get(k).getAsString();
                        if (!ref.startsWith("#")) {
                            byte[] png = readTextureRef(rm, ref);
                            if (png != null) return png;
                        }
                    }
                }
                for (var entry : textures.entrySet()) {
                    if (entry.getValue().isJsonPrimitive()) {
                        String ref = entry.getValue().getAsString();
                        if (!ref.startsWith("#")) {
                            byte[] png = readTextureRef(rm, ref);
                            if (png != null) return png;
                        }
                    }
                }
            }
            if (obj.has("parent") && obj.get("parent").isJsonPrimitive()) {
                String parent = obj.get("parent").getAsString();
                Identifier parentId = parent.contains(":")
                        ? Identifier.parse(parent)
                        : Identifier.fromNamespaceAndPath("minecraft", parent);
                String nextPath = parentId.getPath().startsWith("models/")
                        ? parentId.getPath() + ".json"
                        : "models/" + parentId.getPath() + ".json";
                return resolveFromModel(rm, parentId.getNamespace(), nextPath, depth + 1);
            }
        } catch (IOException | RuntimeException ignored) {
        }
        return null;
    }

    private byte[] readTextureRef(ResourceManager rm, String ref) {
        Identifier id = ref.contains(":")
                ? Identifier.parse(ref)
                : Identifier.fromNamespaceAndPath("minecraft", ref);
        String p = id.getPath();
        if (!p.startsWith("textures/")) {
            p = "textures/" + p;
        }
        if (!p.endsWith(".png")) {
            p = p + ".png";
        }
        return readTexture(rm, id.getNamespace(), p);
    }

    private byte[] readTexture(ResourceManager rm, String ns, String fullPath) {
        Optional<Resource> res = rm.getResource(Identifier.fromNamespaceAndPath(ns, fullPath));
        if (res.isEmpty()) {
            return null;
        }
        try (InputStream is = res.get().open()) {
            return is.readAllBytes();
        } catch (IOException e) {
            return null;
        }
    }

    private static ResourceManager clientResourceManager() {
        try {
            if (!FMLEnvironment.getDist().isClient()) {
                return null;
            }
            Minecraft mc = Minecraft.getInstance();
            return mc != null ? mc.getResourceManager() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }
}
