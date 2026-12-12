package xyz.eaker.etquest.io;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import xyz.eaker.etquest.ETQuestMod;
import xyz.eaker.etquest.model.AutoClaimMode;
import xyz.eaker.etquest.model.Chapter;
import xyz.eaker.etquest.model.ChapterGroup;
import xyz.eaker.etquest.model.DependencyRequirement;
import xyz.eaker.etquest.model.IconRef;
import xyz.eaker.etquest.model.PackConfig;
import xyz.eaker.etquest.model.ProgressionMode;
import xyz.eaker.etquest.model.Quest;
import xyz.eaker.etquest.model.QuestDependency;
import xyz.eaker.etquest.model.QuestPackSnapshot;
import xyz.eaker.etquest.model.QuestShape;
import xyz.eaker.etquest.model.RewardTable;
import xyz.eaker.etquest.model.TextRef;
import xyz.eaker.etquest.reward.ItemReward;
import xyz.eaker.etquest.reward.XpReward;
import xyz.eaker.etquest.task.CheckTaskGroup;
import xyz.eaker.etquest.task.ItemTaskGroup;
import xyz.eaker.etquest.task.ResourceEntry;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Reads and writes quest packs from disk using standard JSON + Minecraft {@link Codec}
 * with full {@link RegistryOps} support for MC 26.1.2 Data Components.
 */
public final class QuestPackLoader {
    public static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public record LoadOutcome(QuestPackSnapshot snapshot, QuestValidationResult validation) {
    }

    private QuestPackLoader() {
    }

    public static DynamicOps<JsonElement> jsonOps(HolderLookup.Provider registries) {
        return registries != null ? RegistryOps.create(JsonOps.INSTANCE, registries) : JsonOps.INSTANCE;
    }

    public static LoadOutcome loadFromDirectory(Path rootDir) throws IOException {
        return loadFromDirectory(rootDir, null);
    }

    public static LoadOutcome loadFromDirectory(Path rootDir, HolderLookup.Provider registries) throws IOException {
        Files.createDirectories(rootDir);
        Path packFile = rootDir.resolve("pack.json");
        Path groupsFile = rootDir.resolve("chapter_groups.json");
        Path tablesDir = rootDir.resolve("reward_tables");
        Path chaptersDir = rootDir.resolve("chapters");
        Path langDir = rootDir.resolve("lang");

        DynamicOps<JsonElement> ops = jsonOps(registries);
        MessageDigest digest = sha256();

        PackConfig config = Files.exists(packFile)
                ? readJson(packFile, PackConfig.CODEC, ops, digest)
                : PackConfig.DEFAULT;

        List<ChapterGroup> groups = Files.exists(groupsFile)
                ? readJson(groupsFile, ChapterGroup.File.CODEC, ops, digest).groups()
                : List.of();

        List<RewardTable> rewardTables = new ArrayList<>();
        if (Files.isDirectory(tablesDir)) {
            for (Path file : listJsonFiles(tablesDir)) {
                rewardTables.add(readJson(file, RewardTable.CODEC, ops, digest));
            }
        }

        List<Chapter> chapters = new ArrayList<>();
        if (Files.isDirectory(chaptersDir)) {
            for (Path file : listJsonFiles(chaptersDir)) {
                chapters.add(readJson(file, Chapter.CODEC, ops, digest));
            }
        }

        Map<String, Map<String, String>> translations = new LinkedHashMap<>();
        if (Files.isDirectory(langDir)) {
            Codec<Map<String, String>> mapCodec = Codec.unboundedMap(Codec.STRING, Codec.STRING);
            for (Path file : listJsonFiles(langDir)) {
                String fileName = file.getFileName().toString();
                String locale = fileName.substring(0, fileName.length() - ".json".length()).toLowerCase(Locale.ROOT);
                Map<String, String> entries = readJson(file, mapCodec, ops, digest);
                translations.put(locale, entries);
            }
        }

        QuestValidationResult validation = QuestGraphValidator.validate(groups, rewardTables, chapters);
        String hash = HexFormat.of().formatHex(digest.digest());
        QuestPackSnapshot snapshot = new QuestPackSnapshot(config, groups, rewardTables, chapters, hash, translations);
        return new LoadOutcome(snapshot, validation);
    }

    public static boolean bootstrapDemoPackIfEmpty(Path rootDir) throws IOException {
        Path packFile = rootDir.resolve("pack.json");
        Path chaptersDir = rootDir.resolve("chapters");
        if (Files.exists(packFile) || (Files.isDirectory(chaptersDir) && !listJsonFiles(chaptersDir).isEmpty())) {
            return false;
        }
        Files.createDirectories(rootDir.resolve("reward_tables"));
        Files.createDirectories(chaptersDir);

        writeJson(packFile, PackConfig.CODEC, PackConfig.DEFAULT);
        writeJson(
                rootDir.resolve("chapter_groups.json"),
                ChapterGroup.File.CODEC,
                new ChapterGroup.File(List.of(
                        new ChapterGroup("main_line", TextRef.ofString("Main Progression"), 0)
                ))
        );

        RewardTable starterTable = new RewardTable(
                "starter_materials",
                TextRef.ofString("Starter Materials"),
                IconRef.ofItem("minecraft:chest"),
                0.0,
                1,
                true,
                List.of(
                        new RewardTable.Entry(10.0, new ItemReward("iron", new ItemReward.ItemRewardSpec(Identifier.parse("minecraft:iron_ingot"), 4), 0, false, AutoClaimMode.DEFAULT, false)),
                        new RewardTable.Entry(10.0, new ItemReward("coal", new ItemReward.ItemRewardSpec(Identifier.parse("minecraft:coal"), 16), 0, false, AutoClaimMode.DEFAULT, false))
                )
        );
        writeJson(rootDir.resolve("reward_tables").resolve("starter_materials.json"), RewardTable.CODEC, starterTable);

        Quest q1 = new Quest(
                "getting_started/welcome",
                0.0, 0.0, 1.0,
                Optional.of(QuestShape.RSQUARE),
                IconRef.ofItem("minecraft:oak_log"), 1.0,
                TextRef.ofString("First Wood"),
                List.of(TextRef.ofString("Chop down a tree and collect 4 logs to begin your journey.")),
                List.of(),
                DependencyRequirement.ALL_COMPLETED,
                0,
                false, false, false, false, 0,
                false, false, ProgressionMode.DEFAULT, false, false,
                List.of(ItemTaskGroup.of(
                        List.of(ResourceEntry.ofItemTag(Identifier.parse("minecraft:logs"), 4L)),
                        false,
                        false
                )),
                List.of(new XpReward("xp", 25, 0, false, AutoClaimMode.DEFAULT, false))
        );

        Quest q2 = new Quest(
                "getting_started/crafting_table",
                2.5, 0.0, 1.0,
                Optional.empty(),
                IconRef.ofItem("minecraft:crafting_table"), 1.0,
                TextRef.ofString("Crafting Table"),
                List.of(TextRef.ofString("Craft a Crafting Table. Hover the slot and press R to inspect recipes in JIV.")),
                List.of(QuestDependency.of("getting_started/welcome")),
                DependencyRequirement.ALL_COMPLETED,
                0,
                false, false, false, false, 0,
                false, false, ProgressionMode.DEFAULT, false, false,
                List.of(
                        ItemTaskGroup.of(
                                List.of(ResourceEntry.ofItem(Identifier.parse("minecraft:crafting_table"), 1L)),
                                false,
                                false
                        ),
                        CheckTaskGroup.of(TextRef.ofString("Ready to explore"), false)
                ),
                List.of(new ItemReward(
                        "torches",
                        new ItemReward.ItemRewardSpec(Identifier.parse("minecraft:torch"), 8),
                        0, false, AutoClaimMode.DEFAULT, false
                ))
        );

        Chapter ch1 = new Chapter(
                "01_getting_started",
                "main_line",
                0,
                TextRef.ofString("Getting Started"),
                IconRef.ofItem("minecraft:oak_sapling"),
                Optional.of(QuestShape.RSQUARE),
                false, false, false,
                List.of(),
                List.of(),
                List.of(q1, q2)
        );
        writeJson(chaptersDir.resolve("01_getting_started.json"), Chapter.CODEC, ch1);
        ETQuestMod.LOGGER.info("Bootstrapped default ET Quest demo pack at {}", rootDir);
        return true;
    }

    public static <T> void writeJson(Path file, Codec<T> codec, T value) throws IOException {
        writeJson(file, codec, value, null);
    }

    public static <T> void writeJson(Path file, Codec<T> codec, T value, HolderLookup.Provider registries) throws IOException {
        Files.createDirectories(file.getParent());
        DataResult<JsonElement> encoded = codec.encodeStart(jsonOps(registries), value);
        JsonElement element = encoded.getOrThrow(msg -> new IllegalStateException("Failed to encode " + file + ": " + msg));
        Files.writeString(file, GSON.toJson(element) + "\n", StandardCharsets.UTF_8);
    }

    public static <T> T readJson(Path file, Codec<T> codec, DynamicOps<JsonElement> ops, MessageDigest digest) throws IOException {
        String content = Files.readString(file, StandardCharsets.UTF_8);
        if (digest != null) {
            digest.update(file.getFileName().toString().getBytes(StandardCharsets.UTF_8));
            digest.update(content.getBytes(StandardCharsets.UTF_8));
        }
        JsonElement element = JsonParser.parseString(content);
        DataResult<T> decoded = codec.parse(ops, element);
        return decoded.getOrThrow(msg -> new IllegalArgumentException("Failed to parse " + file + ": " + msg));
    }

    public static List<Path> listJsonFiles(Path dir) throws IOException {
        try (Stream<Path> stream = Files.list(dir)) {
            return stream
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".json"))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .toList();
        }
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
