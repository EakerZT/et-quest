package xyz.eaker.etquest.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Immutable runtime snapshot of an entire quest pack, with precomputed lookup indices.
 */
public final class QuestPackSnapshot {
    public static final QuestPackSnapshot EMPTY = new QuestPackSnapshot(
            PackConfig.DEFAULT,
            List.of(),
            List.of(),
            List.of(),
            "empty"
    );

    public record Serialized(
            PackConfig config,
            List<ChapterGroup> chapterGroups,
            List<RewardTable> rewardTables,
            List<Chapter> chapters,
            String packHash,
            Map<String, Map<String, String>> translations
    ) {
        private static final Codec<Map<String, Map<String, String>>> TRANSLATIONS_CODEC =
                Codec.unboundedMap(Codec.STRING, Codec.unboundedMap(Codec.STRING, Codec.STRING));

        public static final Codec<Serialized> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                PackConfig.CODEC.fieldOf("config").forGetter(Serialized::config),
                ChapterGroup.CODEC.listOf().optionalFieldOf("chapter_groups", List.of()).forGetter(Serialized::chapterGroups),
                RewardTable.CODEC.listOf().optionalFieldOf("reward_tables", List.of()).forGetter(Serialized::rewardTables),
                Chapter.CODEC.listOf().optionalFieldOf("chapters", List.of()).forGetter(Serialized::chapters),
                Codec.STRING.optionalFieldOf("pack_hash", "").forGetter(Serialized::packHash),
                TRANSLATIONS_CODEC.optionalFieldOf("translations", Map.of()).forGetter(Serialized::translations)
        ).apply(instance, Serialized::new));

        public QuestPackSnapshot toSnapshot() {
            return new QuestPackSnapshot(config, chapterGroups, rewardTables, chapters, packHash, translations);
        }
    }

    private final PackConfig config;
    private final List<ChapterGroup> chapterGroups;
    private final List<RewardTable> rewardTables;
    private final List<Chapter> chapters;
    private final String packHash;
    private final Map<String, Map<String, String>> translations;

    private final Map<String, ChapterGroup> groupById;
    private final Map<String, RewardTable> rewardTableById;
    private final Map<String, Chapter> chapterById;
    private final Map<String, Quest> questById;
    private final Map<String, Chapter> chapterByQuestId;
    private final Map<String, List<String>> dependentsByQuestId;

    public QuestPackSnapshot(
            PackConfig config,
            List<ChapterGroup> chapterGroups,
            List<RewardTable> rewardTables,
            List<Chapter> chapters,
            String packHash
    ) {
        this(config, chapterGroups, rewardTables, chapters, packHash, Map.of());
    }

    public QuestPackSnapshot(
            PackConfig config,
            List<ChapterGroup> chapterGroups,
            List<RewardTable> rewardTables,
            List<Chapter> chapters,
            String packHash,
            Map<String, Map<String, String>> translations
    ) {
        this.config = config != null ? config : PackConfig.DEFAULT;
        List<ChapterGroup> sortedGroups = new ArrayList<>(chapterGroups);
        sortedGroups.sort(Comparator.comparingInt(ChapterGroup::orderIndex).thenComparing(ChapterGroup::id));
        this.chapterGroups = List.copyOf(sortedGroups);

        this.rewardTables = List.copyOf(rewardTables);

        List<Chapter> sortedChapters = new ArrayList<>(chapters);
        sortedChapters.sort(Comparator.comparingInt(Chapter::orderIndex).thenComparing(Chapter::id));
        this.chapters = List.copyOf(sortedChapters);
        this.packHash = packHash != null ? packHash : "";

        Map<String, Map<String, String>> frozenLang = new LinkedHashMap<>();
        if (translations != null) {
            translations.forEach((loc, map) -> frozenLang.put(loc.toLowerCase(java.util.Locale.ROOT), Map.copyOf(map)));
        }
        this.translations = Collections.unmodifiableMap(frozenLang);

        Map<String, ChapterGroup> gMap = new LinkedHashMap<>();
        for (ChapterGroup g : this.chapterGroups) {
            gMap.put(g.id(), g);
        }
        this.groupById = Collections.unmodifiableMap(gMap);

        Map<String, RewardTable> rtMap = new LinkedHashMap<>();
        for (RewardTable rt : this.rewardTables) {
            rtMap.put(rt.id(), rt);
        }
        this.rewardTableById = Collections.unmodifiableMap(rtMap);

        Map<String, Chapter> cMap = new LinkedHashMap<>();
        Map<String, Quest> qMap = new LinkedHashMap<>();
        Map<String, Chapter> cqMap = new LinkedHashMap<>();
        Map<String, List<String>> depMap = new LinkedHashMap<>();

        for (Chapter c : this.chapters) {
            cMap.put(c.id(), c);
            for (Quest q : c.quests()) {
                qMap.put(q.id(), q);
                cqMap.put(q.id(), c);
                depMap.computeIfAbsent(q.id(), k -> new ArrayList<>());
            }
        }
        for (Quest q : qMap.values()) {
            for (QuestDependency dep : q.dependencies()) {
                depMap.computeIfAbsent(dep.id(), k -> new ArrayList<>()).add(q.id());
            }
        }
        Map<String, List<String>> frozenDeps = new LinkedHashMap<>();
        depMap.forEach((k, v) -> frozenDeps.put(k, List.copyOf(v)));

        this.chapterById = Collections.unmodifiableMap(cMap);
        this.questById = Collections.unmodifiableMap(qMap);
        this.chapterByQuestId = Collections.unmodifiableMap(cqMap);
        this.dependentsByQuestId = Collections.unmodifiableMap(frozenDeps);
    }

    public PackConfig config() {
        return config;
    }

    public List<ChapterGroup> chapterGroups() {
        return chapterGroups;
    }

    public List<RewardTable> rewardTables() {
        return rewardTables;
    }

    public List<Chapter> chapters() {
        return chapters;
    }

    public String packHash() {
        return packHash;
    }

    public Map<String, Map<String, String>> translations() {
        return translations;
    }

    public Optional<String> translate(String key, String locale) {
        if (key == null || key.isEmpty() || translations.isEmpty()) {
            return Optional.empty();
        }
        if (locale != null && !locale.isEmpty()) {
            Map<String, String> exact = translations.get(locale.toLowerCase(java.util.Locale.ROOT));
            if (exact != null && exact.containsKey(key) && !exact.get(key).isEmpty()) {
                return Optional.of(exact.get(key));
            }
        }
        Map<String, String> en = translations.get("en_us");
        if (en != null && en.containsKey(key) && !en.get(key).isEmpty()) {
            return Optional.of(en.get(key));
        }
        Map<String, String> zh = translations.get("zh_cn");
        if (zh != null && zh.containsKey(key) && !zh.get(key).isEmpty()) {
            return Optional.of(zh.get(key));
        }
        return Optional.empty();
    }

    public Optional<ChapterGroup> findGroup(String id) {
        return Optional.ofNullable(groupById.get(id));
    }

    public Optional<RewardTable> findRewardTable(String id) {
        return Optional.ofNullable(rewardTableById.get(id));
    }

    public Optional<Chapter> findChapter(String id) {
        return Optional.ofNullable(chapterById.get(id));
    }

    public Optional<Quest> findQuest(String id) {
        return Optional.ofNullable(questById.get(id));
    }

    public Optional<Chapter> findChapterOfQuest(String questId) {
        return Optional.ofNullable(chapterByQuestId.get(questId));
    }

    public Map<String, Quest> questsById() {
        return questById;
    }

    public List<String> dependentsOf(String questId) {
        return dependentsByQuestId.getOrDefault(questId, List.of());
    }

    public ProgressionMode effectiveProgressionMode(Quest quest) {
        if (quest.progressionMode() != ProgressionMode.DEFAULT) {
            return quest.progressionMode();
        }
        return config.progressionMode() == ProgressionMode.DEFAULT ? ProgressionMode.LINEAR : config.progressionMode();
    }

    public QuestShape effectiveShape(Chapter chapter, Quest quest) {
        return quest.shape()
                .or(chapter::defaultQuestShape)
                .orElse(config.defaultQuestShape());
    }

    public Serialized toSerialized() {
        return new Serialized(config, chapterGroups, rewardTables, chapters, packHash, translations);
    }
}
