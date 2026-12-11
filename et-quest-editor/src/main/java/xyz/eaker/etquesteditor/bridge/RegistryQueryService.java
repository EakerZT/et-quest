package xyz.eaker.etquesteditor.bridge;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import xyz.eaker.etlib.api.search.ETSearch;
import xyz.eaker.etquest.reward.QuestRewardRegistry;
import xyz.eaker.etquest.task.TaskGroupRegistry;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Live Minecraft registry & schema query service for Web UI and zero-hallucination AI Agent authoring.
 */
public final class RegistryQueryService {
    private RegistryQueryService() {
    }

    public static JsonObject buildSchemaSummary() {
        JsonObject root = new JsonObject();
        root.addProperty("schema_version", 1);

        JsonArray taskTypes = new JsonArray();
        TaskGroupRegistry.registeredTypeIds().stream().map(Identifier::toString).sorted().forEach(taskTypes::add);
        root.add("task_group_types", taskTypes);

        JsonArray rewardTypes = new JsonArray();
        QuestRewardRegistry.registeredTypeIds().stream().map(Identifier::toString).sorted().forEach(rewardTypes::add);
        root.add("reward_types", rewardTypes);
        return root;
    }

    public static JsonObject queryItems(String q, String modFilter, int limit) {
        String query = normalize(q);
        String mod = normalize(modFilter);
        int max = Math.max(1, Math.min(limit, 500));

        JsonArray results = new JsonArray();
        int totalMatched = 0;
        for (Item item : BuiltInRegistries.ITEM) {
            if (item == Items.AIR) {
                continue;
            }
            Identifier id = BuiltInRegistries.ITEM.getKey(item);
            if (!mod.isEmpty() && !id.getNamespace().equalsIgnoreCase(mod)) {
                continue;
            }
            String idStr = id.toString();
            String name = item.getName(item.getDefaultInstance()).getString();
            if (!query.isEmpty()
                    && !ETSearch.containsIgnoreCase(idStr, query)
                    && !ETSearch.containsIgnoreCase(name, query)) {
                continue;
            }
            totalMatched++;
            if (results.size() < max) {
                JsonObject obj = new JsonObject();
                obj.addProperty("id", idStr);
                obj.addProperty("namespace", id.getNamespace());
                obj.addProperty("name", name);
                results.add(obj);
            }
        }
        JsonObject out = new JsonObject();
        out.addProperty("total", totalMatched);
        out.add("items", results);
        return out;
    }

    public static JsonObject queryFluids(String q, int limit) {
        String query = normalize(q);
        int max = Math.max(1, Math.min(limit, 500));

        JsonArray results = new JsonArray();
        int totalMatched = 0;
        for (Fluid fluid : BuiltInRegistries.FLUID) {
            if (fluid == Fluids.EMPTY) {
                continue;
            }
            Identifier id = BuiltInRegistries.FLUID.getKey(fluid);
            String idStr = id.toString();
            String name = fluid.getFluidType().getDescription().getString();
            if (!query.isEmpty()
                    && !ETSearch.containsIgnoreCase(idStr, query)
                    && !ETSearch.containsIgnoreCase(name, query)) {
                continue;
            }
            totalMatched++;
            if (results.size() < max) {
                JsonObject obj = new JsonObject();
                obj.addProperty("id", idStr);
                obj.addProperty("name", name);
                obj.addProperty("namespace", id.getNamespace());
                results.add(obj);
            }
        }
        JsonObject out = new JsonObject();
        out.addProperty("total", totalMatched);
        out.add("fluids", results);
        return out;
    }

    public static JsonObject queryEntities(String q, int limit) {
        String query = normalize(q);
        int max = Math.max(1, Math.min(limit, 500));

        JsonArray results = new JsonArray();
        int totalMatched = 0;
        for (EntityType<?> entityType : BuiltInRegistries.ENTITY_TYPE) {
            Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(entityType);
            String idStr = id.toString();
            String name = entityType.getDescription().getString();
            if (!query.isEmpty()
                    && !ETSearch.containsIgnoreCase(idStr, query)
                    && !ETSearch.containsIgnoreCase(name, query)) {
                continue;
            }
            totalMatched++;
            if (results.size() < max) {
                JsonObject obj = new JsonObject();
                obj.addProperty("id", idStr);
                obj.addProperty("name", name);
                results.add(obj);
            }
        }
        JsonObject out = new JsonObject();
        out.addProperty("total", totalMatched);
        out.add("entities", results);
        return out;
    }

    public static JsonObject queryTags(String type, String q, int limit) {
        String query = normalize(q);
        int max = Math.max(1, Math.min(limit, 500));
        var stream = "fluid".equalsIgnoreCase(type)
                ? BuiltInRegistries.FLUID.listTagIds().map(t -> t.location().toString())
                : "entity".equalsIgnoreCase(type)
                ? BuiltInRegistries.ENTITY_TYPE.listTagIds().map(t -> t.location().toString())
                : BuiltInRegistries.ITEM.listTagIds().map(t -> t.location().toString());

        JsonArray results = new JsonArray();
        stream.sorted()
                .filter(id -> query.isEmpty() || ETSearch.containsIgnoreCase(id, query))
                .limit(max)
                .forEach(results::add);

        JsonObject out = new JsonObject();
        out.addProperty("type", type == null || type.isBlank() ? "item" : type);
        out.add("tags", results);
        return out;
    }

    public static JsonObject queryPlayerInventory(MinecraftServer server) {
        JsonObject out = new JsonObject();
        JsonArray itemsArr = new JsonArray();
        JsonArray fluidsArr = new JsonArray();

        if (server == null) {
            out.addProperty("player", "");
            out.add("items", itemsArr);
            out.add("fluids", fluidsArr);
            return out;
        }

        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        if (players.isEmpty()) {
            out.addProperty("player", "");
            out.add("items", itemsArr);
            out.add("fluids", fluidsArr);
            return out;
        }

        ServerPlayer player = players.getFirst();
        out.addProperty("player", player.getName().getString());
        Inventory inv = player.getInventory();

        // Build bucket -> fluid lookup once for extracting fluids from buckets in inventory
        Map<Item, Identifier> bucketToFluid = new LinkedHashMap<>();
        for (Fluid f : BuiltInRegistries.FLUID) {
            if (f == Fluids.EMPTY) continue;
            Item bucket = f.getBucket();
            if (bucket != Items.AIR && bucket != Items.BUCKET) {
                bucketToFluid.putIfAbsent(bucket, BuiltInRegistries.FLUID.getKey(f));
            }
        }

        Map<String, JsonObject> seenItems = new LinkedHashMap<>();
        Map<String, JsonObject> seenFluids = new LinkedHashMap<>();
        DynamicOps<JsonElement> ops = server.registryAccess().createSerializationContext(JsonOps.INSTANCE);

        for (int slot = 0; slot < inv.getContainerSize(); slot++) {
            ItemStack stack = inv.getItem(slot);
            if (stack.isEmpty()) continue;

            Identifier itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
            String idStr = itemId.toString();

            JsonObject componentsJson = null;
            DataComponentPatch patch = stack.getComponentsPatch();
            if (!patch.isEmpty()) {
                JsonElement encoded = DataComponentPatch.CODEC.encodeStart(ops, patch).result().orElse(null);
                if (encoded != null && encoded.isJsonObject() && !encoded.getAsJsonObject().isEmpty()) {
                    componentsJson = encoded.getAsJsonObject();
                }
            }

            String dedupKey = componentsJson != null ? idStr + "|" + componentsJson : idStr;
            JsonObject existing = seenItems.get(dedupKey);
            if (existing != null) {
                existing.addProperty("count", existing.get("count").getAsInt() + stack.getCount());
            } else {
                JsonObject obj = new JsonObject();
                obj.addProperty("id", idStr);
                obj.addProperty("name", stack.getHoverName().getString());
                obj.addProperty("count", stack.getCount());
                obj.addProperty("slot", slot);
                if (componentsJson != null) {
                    obj.add("components", componentsJson);
                }
                seenItems.put(dedupKey, obj);
            }

            Identifier fluidId = bucketToFluid.get(stack.getItem());
            if (fluidId != null) {
                String fStr = fluidId.toString();
                if (!seenFluids.containsKey(fStr)) {
                    JsonObject fObj = new JsonObject();
                    fObj.addProperty("id", fStr);
                    fObj.addProperty("name", stack.getHoverName().getString());
                    fObj.addProperty("amount", 1000 * stack.getCount());
                    seenFluids.put(fStr, fObj);
                }
            }
        }

        seenItems.values().forEach(itemsArr::add);
        seenFluids.values().forEach(fluidsArr::add);
        out.add("items", itemsArr);
        out.add("fluids", fluidsArr);
        return out;
    }

    private static String normalize(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.ROOT);
    }
}
