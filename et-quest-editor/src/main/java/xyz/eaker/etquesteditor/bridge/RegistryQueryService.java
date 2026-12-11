package xyz.eaker.etquesteditor.bridge;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import xyz.eaker.etquest.reward.QuestRewardRegistry;
import xyz.eaker.etquest.task.QuestTaskRegistry;

import java.util.Locale;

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
        QuestTaskRegistry.registeredTypeIds().stream().map(Identifier::toString).sorted().forEach(taskTypes::add);
        root.add("task_types", taskTypes);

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
                    && !idStr.toLowerCase(Locale.ROOT).contains(query)
                    && !name.toLowerCase(Locale.ROOT).contains(query)) {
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
            if (!query.isEmpty() && !idStr.toLowerCase(Locale.ROOT).contains(query)) {
                continue;
            }
            totalMatched++;
            if (results.size() < max) {
                JsonObject obj = new JsonObject();
                obj.addProperty("id", idStr);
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
                    && !idStr.toLowerCase(Locale.ROOT).contains(query)
                    && !name.toLowerCase(Locale.ROOT).contains(query)) {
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
                .filter(id -> query.isEmpty() || id.toLowerCase(Locale.ROOT).contains(query))
                .limit(max)
                .forEach(results::add);

        JsonObject out = new JsonObject();
        out.addProperty("type", type == null || type.isBlank() ? "item" : type);
        out.add("tags", results);
        return out;
    }

    private static String normalize(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.ROOT);
    }
}
