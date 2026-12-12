package xyz.eaker.etquest.io;

import xyz.eaker.etquest.io.QuestValidationResult.Issue;
import xyz.eaker.etquest.model.Chapter;
import xyz.eaker.etquest.model.ChapterGroup;
import xyz.eaker.etquest.model.Quest;
import xyz.eaker.etquest.model.QuestDependency;
import xyz.eaker.etquest.model.QuestLink;
import xyz.eaker.etquest.model.QuestPackSnapshot;
import xyz.eaker.etquest.model.RewardTable;
import xyz.eaker.etquest.reward.ChoiceReward;
import xyz.eaker.etquest.reward.QuestReward;
import xyz.eaker.etquest.task.BiomeTaskGroup;
import xyz.eaker.etquest.task.ItemTaskGroup;
import xyz.eaker.etquest.task.ResourceEntry;
import xyz.eaker.etquest.task.TaskGroup;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Structural and topological validator for quest packs.
 * Checks ID format, duplicates, dangling references, task group invariants, and dependency DAG cycles.
 */
public final class QuestGraphValidator {
    public static final Pattern VALID_ID_PATTERN = Pattern.compile("^[a-z0-9_./-]+$");

    private QuestGraphValidator() {
    }

    public static QuestValidationResult validate(
            List<ChapterGroup> groups,
            List<RewardTable> rewardTables,
            List<Chapter> chapters
    ) {
        List<Issue> issues = new ArrayList<>();

        Set<String> groupIds = new HashSet<>();
        for (ChapterGroup group : groups) {
            validateId(issues, "GROUP_ID", group.id());
            if (!groupIds.add(group.id())) {
                issues.add(Issue.error("DUPLICATE_GROUP_ID", group.id(), "Duplicate chapter group id: " + group.id()));
            }
        }

        Set<String> tableIds = new HashSet<>();
        for (RewardTable table : rewardTables) {
            validateId(issues, "REWARD_TABLE_ID", table.id());
            if (!tableIds.add(table.id())) {
                issues.add(Issue.error("DUPLICATE_REWARD_TABLE_ID", table.id(), "Duplicate reward table id: " + table.id()));
            }
        }

        Set<String> chapterIds = new HashSet<>();
        Map<String, Quest> questsById = new LinkedHashMap<>();

        for (Chapter chapter : chapters) {
            validateId(issues, "CHAPTER_ID", chapter.id());
            if (!chapterIds.add(chapter.id())) {
                issues.add(Issue.error("DUPLICATE_CHAPTER_ID", chapter.id(), "Duplicate chapter id: " + chapter.id()));
            }
            if (!chapter.group().isEmpty() && !groupIds.contains(chapter.group())) {
                issues.add(Issue.warning("UNKNOWN_CHAPTER_GROUP", chapter.id(),
                        "Chapter references unknown group '" + chapter.group() + "'"));
            }

            for (Quest quest : chapter.quests()) {
                validateId(issues, "QUEST_ID", quest.id());
                if (questsById.put(quest.id(), quest) != null) {
                    issues.add(Issue.error("DUPLICATE_QUEST_ID", quest.id(), "Duplicate quest id: " + quest.id()));
                }

                Set<String> taskGroupIds = new HashSet<>();
                for (TaskGroup tg : quest.taskGroups()) {
                    validateId(issues, "TASK_GROUP_ID", tg.id());
                    if (!taskGroupIds.add(tg.id())) {
                        issues.add(Issue.error("DUPLICATE_TASK_GROUP_ID", quest.id() + "#" + tg.id(),
                                "Duplicate task group id '" + tg.id() + "' in quest " + quest.id()));
                    }
                    if (tg instanceof ItemTaskGroup itemGroup) {
                        for (int i = 0; i < itemGroup.entries().size(); i++) {
                            ResourceEntry entry = itemGroup.entries().get(i);
                            if (!entry.isValid()) {
                                issues.add(Issue.error("INVALID_RESOURCE_ENTRY", quest.id() + "#" + tg.id() + ":" + i,
                                        "ResourceEntry must specify exactly one target (item/tag or fluid/fluid_tag)"));
                            }
                        }
                    } else if (tg instanceof BiomeTaskGroup biomeGroup && !biomeGroup.hasValidTarget()) {
                        issues.add(Issue.error("INVALID_BIOME_GROUP", quest.id() + "#" + tg.id(),
                                "BiomeTaskGroup must specify exactly one of 'biome' or 'biome_tag'"));
                    }
                }

                Set<String> rewardIds = new HashSet<>();
                for (QuestReward reward : quest.rewards()) {
                    if (!reward.id().isEmpty()) {
                        validateId(issues, "REWARD_ID", reward.id());
                        if (!rewardIds.add(reward.id())) {
                            issues.add(Issue.error("DUPLICATE_REWARD_ID", quest.id() + "#" + reward.id(),
                                    "Duplicate reward id '" + reward.id() + "' in quest " + quest.id()));
                        }
                    }
                    if (reward instanceof ChoiceReward choiceReward && !tableIds.contains(choiceReward.tableId())) {
                        issues.add(Issue.error("DANGLING_REWARD_TABLE", quest.id() + "#" + reward.id(),
                                "ChoiceReward references unknown reward table: " + choiceReward.tableId()));
                    }
                }
            }
        }

        for (Chapter chapter : chapters) {
            for (Quest quest : chapter.quests()) {
                for (QuestDependency dep : quest.dependencies()) {
                    String depId = dep.id();
                    if (depId.equals(quest.id())) {
                        issues.add(Issue.error("SELF_DEPENDENCY", quest.id(), "Quest cannot depend on itself: " + quest.id()));
                    } else if (!questsById.containsKey(depId)) {
                        issues.add(Issue.error("DANGLING_DEPENDENCY", quest.id(),
                                "Quest '" + quest.id() + "' depends on missing quest '" + depId + "'"));
                    }
                }
            }
            for (QuestLink link : chapter.questLinks()) {
                validateId(issues, "QUEST_LINK_ID", link.id());
                if (!questsById.containsKey(link.linkedQuest())) {
                    issues.add(Issue.error("DANGLING_QUEST_LINK", link.id(),
                            "QuestLink '" + link.id() + "' references missing quest '" + link.linkedQuest() + "'"));
                }
            }
        }

        detectCycles(questsById, issues);
        return new QuestValidationResult(List.copyOf(issues));
    }

    public static QuestValidationResult validate(QuestPackSnapshot snapshot) {
        return validate(snapshot.chapterGroups(), snapshot.rewardTables(), snapshot.chapters());
    }

    private static void validateId(List<Issue> issues, String kind, String id) {
        if (id == null || id.isBlank() || !VALID_ID_PATTERN.matcher(id).matches()) {
            issues.add(Issue.error("INVALID_" + kind, String.valueOf(id),
                    "Invalid identifier '" + id + "' (must match ^[a-z0-9_./-]+$)"));
        }
    }

    private static void detectCycles(Map<String, Quest> questsById, List<Issue> issues) {
        Map<String, Integer> color = new HashMap<>();
        Deque<String> stack = new ArrayDeque<>();
        Set<String> reportedCycles = new HashSet<>();

        for (String questId : questsById.keySet()) {
            if (color.getOrDefault(questId, 0) == 0) {
                dfs(questId, questsById, color, stack, reportedCycles, issues);
            }
        }
    }

    private static void dfs(
            String current,
            Map<String, Quest> questsById,
            Map<String, Integer> color,
            Deque<String> stack,
            Set<String> reportedCycles,
            List<Issue> issues
    ) {
        color.put(current, 1);
        stack.push(current);

        Quest quest = questsById.get(current);
        if (quest != null) {
            for (QuestDependency depObj : quest.dependencies()) {
                String dep = depObj.id();
                if (!questsById.containsKey(dep) || dep.equals(current)) {
                    continue;
                }
                int depColor = color.getOrDefault(dep, 0);
                if (depColor == 1) {
                    List<String> cyclePath = extractCyclePath(stack, dep);
                    String key = String.join(" -> ", cyclePath);
                    if (reportedCycles.add(key)) {
                        issues.add(Issue.error("DEPENDENCY_CYCLE", current, "Dependency cycle detected: " + key));
                    }
                } else if (depColor == 0) {
                    dfs(dep, questsById, color, stack, reportedCycles, issues);
                }
            }
        }

        stack.pop();
        color.put(current, 2);
    }

    private static List<String> extractCyclePath(Deque<String> stack, String target) {
        List<String> path = new ArrayList<>();
        for (String node : stack) {
            path.add(node);
            if (node.equals(target)) {
                break;
            }
        }
        List<String> reversed = new ArrayList<>(path.size() + 1);
        for (int i = path.size() - 1; i >= 0; i--) {
            reversed.add(path.get(i));
        }
        reversed.add(target);
        return reversed;
    }
}
