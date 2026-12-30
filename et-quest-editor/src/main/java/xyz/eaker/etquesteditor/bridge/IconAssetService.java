package xyz.eaker.etquesteditor.bridge;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import net.minecraft.client.Minecraft;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.fluids.FluidStack;
import xyz.eaker.etquesteditor.ETQuestEditorMod;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Resolves Minecraft item and fluid PNG icons on demand with lazy rendering, in-flight request coalescing,
 * and bounded in-memory caching.
 * <p>
 * On the physical client, delegates to {@link ClientRenderer} (live 26.1.2 GPU offscreen item rendering
 * and {@code FluidModel} single-frame tinted fluid rendering) so 3D blocks, special renderers, dynamic/animated
 * textures, tinted items/fluids, and Data Component variants all render accurately.
 * Falls back to static resource-pack texture lookup only if live rendering is unavailable or yields empty output.
 */
public final class IconAssetService {
    public interface ClientRenderer {
        CompletableFuture<byte[]> renderItem(ItemStack stack);

        CompletableFuture<byte[]> renderFluid(FluidStack fluid);
    }

    private static final byte[] NOT_FOUND = new byte[0];
    private static final int MAX_CACHE_ENTRIES = 4096;
    private static final long RENDER_TIMEOUT_SECONDS = 5L;

    private static volatile ClientRenderer clientRenderer;
    private static final Set<IconAssetService> INSTANCES = ConcurrentHashMap.newKeySet();
    private static final AtomicLong CACHE_GENERATION = new AtomicLong(1L);

    private final ConcurrentHashMap<String, byte[]> cache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, CompletableFuture<byte[]>> inFlight = new ConcurrentHashMap<>();

    public IconAssetService() {
        INSTANCES.add(this);
    }

    public static void setClientRenderer(ClientRenderer renderer) {
        clientRenderer = renderer;
    }

    public static void invalidateAllCaches() {
        CACHE_GENERATION.incrementAndGet();
        for (IconAssetService service : INSTANCES) {
            service.clearCache();
        }
    }

    public long cacheGeneration() {
        return CACHE_GENERATION.get();
    }

    public byte[] resolveItemIcon(String namespace, String path) {
        return resolveItemIcon(namespace, path, null, null);
    }

    public byte[] resolveItemIcon(
            String namespace,
            String path,
            String componentsJson,
            HolderLookup.Provider registries
    ) {
        String normalizedComp = normalizeComponents(componentsJson);
        String key = normalizedComp.isEmpty()
                ? "item:" + namespace + ":" + path
                : "item:" + namespace + ":" + path + "|" + normalizedComp;

        return resolveWithCacheAndCoalescing(key, () -> renderItemBytes(namespace, path, normalizedComp, registries));
    }

    public byte[] resolveFluidIcon(String namespace, String path) {
        return resolveFluidIcon(namespace, path, null, null);
    }

    public byte[] resolveFluidIcon(
            String namespace,
            String path,
            String componentsJson,
            HolderLookup.Provider registries
    ) {
        String normalizedComp = normalizeComponents(componentsJson);
        String key = normalizedComp.isEmpty()
                ? "fluid:" + namespace + ":" + path
                : "fluid:" + namespace + ":" + path + "|" + normalizedComp;

        return resolveWithCacheAndCoalescing(key, () -> renderFluidBytes(namespace, path, normalizedComp, registries));
    }

    public void clearCache() {
        cache.clear();
    }

    @FunctionalInterface
    private interface IconLoader {
        LoadResult load();
    }

    private record LoadResult(byte[] bytes, boolean cacheable) {
    }

    private byte[] resolveWithCacheAndCoalescing(String key, IconLoader loader) {
        byte[] cached = cache.get(key);
        if (cached != null) {
            return cached.length == 0 ? null : cached;
        }

        CompletableFuture<byte[]> created = new CompletableFuture<>();
        CompletableFuture<byte[]> existing = inFlight.putIfAbsent(key, created);
        if (existing != null) {
            try {
                byte[] shared = existing.get(RENDER_TIMEOUT_SECONDS + 1L, TimeUnit.SECONDS);
                return (shared == null || shared.length == 0) ? null : shared;
            } catch (Exception ignored) {
                return null;
            }
        }

        try {
            LoadResult result = loader.load();
            byte[] bytes = result.bytes();
            if (result.cacheable()) {
                if (cache.size() >= MAX_CACHE_ENTRIES) {
                    cache.clear();
                }
                cache.put(key, bytes != null && bytes.length > 0 ? bytes : NOT_FOUND);
            }
            created.complete(bytes);
            return (bytes == null || bytes.length == 0) ? null : bytes;
        } catch (Throwable t) {
            created.complete(null);
            ETQuestEditorMod.LOGGER.debug("Icon resolution failed for {}", key, t);
            return null;
        } finally {
            inFlight.remove(key, created);
        }
    }

    private LoadResult renderItemBytes(
            String ns,
            String path,
            String componentsJson,
            HolderLookup.Provider registries
    ) {
        Identifier id = Identifier.tryBuild(ns, path);
        if (id == null) {
            return new LoadResult(null, true);
        }

        ClientRenderer renderer = clientRenderer;
        if (renderer != null) {
            Optional<Item> optItem = BuiltInRegistries.ITEM.getOptional(id);
            if (optItem.isEmpty() || optItem.get() == Items.AIR) {
                return new LoadResult(null, true);
            }
            ItemStack stack = new ItemStack(optItem.get());
            if (!componentsJson.isEmpty()) {
                DataComponentPatch patch = parseComponents(componentsJson, registries);
                if (patch != null && !patch.isEmpty()) {
                    stack.applyComponents(patch);
                }
            }
            try {
                byte[] rendered = renderer.renderItem(stack).get(RENDER_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                if (rendered != null && rendered.length > 0) {
                    return new LoadResult(rendered, true);
                }
            } catch (TimeoutException timeout) {
                ETQuestEditorMod.LOGGER.debug("Timed out waiting for client GPU render of item {}", id);
                // Fallback for this request without permanently poisoning the cache
                byte[] fallback = loadStaticItemIconBytes(ns, path);
                return new LoadResult(fallback, false);
            } catch (Exception e) {
                ETQuestEditorMod.LOGGER.debug("Client GPU render failed for item {}", id, e);
            }
        }

        byte[] fallback = loadStaticItemIconBytes(ns, path);
        return new LoadResult(fallback, true);
    }

    private LoadResult renderFluidBytes(
            String ns,
            String path,
            String componentsJson,
            HolderLookup.Provider registries
    ) {
        Identifier id = Identifier.tryBuild(ns, path);
        if (id == null) {
            return new LoadResult(null, true);
        }

        ClientRenderer renderer = clientRenderer;
        if (renderer != null) {
            Optional<Fluid> optFluid = BuiltInRegistries.FLUID.getOptional(id);
            if (optFluid.isEmpty() || optFluid.get() == Fluids.EMPTY) {
                return new LoadResult(null, true);
            }
            FluidStack stack = new FluidStack(optFluid.get(), 1000);
            if (!componentsJson.isEmpty()) {
                DataComponentPatch patch = parseComponents(componentsJson, registries);
                if (patch != null && !patch.isEmpty()) {
                    stack.applyComponents(patch);
                }
            }
            try {
                byte[] rendered = renderer.renderFluid(stack).get(RENDER_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                if (rendered != null && rendered.length > 0) {
                    return new LoadResult(rendered, true);
                }
            } catch (TimeoutException timeout) {
                ETQuestEditorMod.LOGGER.debug("Timed out waiting for client render of fluid {}", id);
                byte[] fallback = loadStaticFluidIconBytes(ns, path);
                return new LoadResult(fallback, false);
            } catch (Exception e) {
                ETQuestEditorMod.LOGGER.debug("Client render failed for fluid {}", id, e);
            }
        }

        byte[] fallback = loadStaticFluidIconBytes(ns, path);
        return new LoadResult(fallback, true);
    }

    private static DataComponentPatch parseComponents(String json, HolderLookup.Provider registries) {
        try {
            JsonElement parsed = JsonParser.parseString(json);
            if (!parsed.isJsonObject() || parsed.getAsJsonObject().isEmpty()) {
                return DataComponentPatch.EMPTY;
            }
            DynamicOps<JsonElement> ops = registries != null
                    ? RegistryOps.create(JsonOps.INSTANCE, registries)
                    : JsonOps.INSTANCE;
            return DataComponentPatch.CODEC.parse(ops, parsed).result().orElse(DataComponentPatch.EMPTY);
        } catch (RuntimeException e) {
            return DataComponentPatch.EMPTY;
        }
    }

    private static String normalizeComponents(String componentsJson) {
        if (componentsJson == null || componentsJson.isBlank()) {
            return "";
        }
        String trimmed = componentsJson.trim();
        return "{}".equals(trimmed) ? "" : trimmed;
    }

    // ---- Static resource-pack fallback (used only on headless servers or if live render yields empty) ----

    private byte[] loadStaticItemIconBytes(String ns, String path) {
        ResourceManager rm = clientResourceManager();
        if (rm == null) {
            return null;
        }
        byte[] direct = readTexture(rm, ns, "textures/item/" + path + ".png");
        if (direct != null) return direct;

        byte[] fromModel = resolveFromModel(rm, ns, "models/item/" + path + ".json", 0);
        if (fromModel != null) return fromModel;

        byte[] blockDirect = readTexture(rm, ns, "textures/block/" + path + ".png");
        if (blockDirect != null) return blockDirect;

        return resolveFromModel(rm, ns, "models/block/" + path + ".json", 0);
    }

    private byte[] loadStaticFluidIconBytes(String ns, String path) {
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
