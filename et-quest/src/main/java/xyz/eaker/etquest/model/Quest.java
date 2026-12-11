package xyz.eaker.etquest.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import xyz.eaker.etquest.reward.QuestReward;
import xyz.eaker.etquest.task.QuestTask;

import java.util.List;
import java.util.Optional;

/**
 * Individual quest node inside a {@link Chapter}.
 * Flat JSON schema aligned with FTB Quests while using modern Codec + Data Components.
 */
public record Quest(
        String id,
        double x,
        double y,
        double size,
        Optional<QuestShape> shape,
        IconRef icon,
        double iconScale,
        TextRef title,
        TextRef subtitle,
        List<TextRef> description,
        List<String> dependencies,
        DependencyRequirement dependencyRequirement,
        int minRequiredDependencies,
        int minRequiredTasks,
        boolean hideUntilDepsComplete,
        boolean hideUntilDepsVisible,
        boolean hideDependencyLines,
        boolean invisible,
        int invisibleUntilTasks,
        boolean optional,
        boolean canRepeat,
        ProgressionMode progressionMode,
        boolean disableToast,
        boolean hideTextUntilComplete,
        List<QuestTask> tasks,
        List<QuestReward> rewards
) {
    private record Presentation(
            String id,
            double x,
            double y,
            double size,
            Optional<QuestShape> shape,
            IconRef icon,
            double iconScale,
            TextRef title,
            TextRef subtitle,
            List<TextRef> description
    ) {
        static final MapCodec<Presentation> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                Codec.STRING.fieldOf("id").forGetter(Presentation::id),
                Codec.DOUBLE.optionalFieldOf("x", 0.0).forGetter(Presentation::x),
                Codec.DOUBLE.optionalFieldOf("y", 0.0).forGetter(Presentation::y),
                Codec.DOUBLE.optionalFieldOf("size", 1.0).forGetter(Presentation::size),
                QuestShape.CODEC.optionalFieldOf("shape").forGetter(Presentation::shape),
                IconRef.CODEC.optionalFieldOf("icon", IconRef.EMPTY).forGetter(Presentation::icon),
                Codec.DOUBLE.optionalFieldOf("icon_scale", 1.0).forGetter(Presentation::iconScale),
                TextRef.CODEC.optionalFieldOf("title", TextRef.EMPTY).forGetter(Presentation::title),
                TextRef.CODEC.optionalFieldOf("subtitle", TextRef.EMPTY).forGetter(Presentation::subtitle),
                TextRef.CODEC.listOf().optionalFieldOf("description", List.of()).forGetter(Presentation::description)
        ).apply(instance, Presentation::new));
    }

    private record Rules(
            List<String> dependencies,
            DependencyRequirement dependencyRequirement,
            int minRequiredDependencies,
            int minRequiredTasks,
            boolean hideUntilDepsComplete,
            boolean hideUntilDepsVisible,
            boolean hideDependencyLines,
            boolean invisible,
            int invisibleUntilTasks,
            boolean optional,
            boolean canRepeat,
            ProgressionMode progressionMode,
            boolean disableToast,
            boolean hideTextUntilComplete
    ) {
        static final MapCodec<Rules> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                Codec.STRING.listOf().optionalFieldOf("dependencies", List.of()).forGetter(Rules::dependencies),
                DependencyRequirement.CODEC.optionalFieldOf("dependency_requirement", DependencyRequirement.ALL_COMPLETED).forGetter(Rules::dependencyRequirement),
                Codec.INT.optionalFieldOf("min_required_dependencies", 0).forGetter(Rules::minRequiredDependencies),
                Codec.INT.optionalFieldOf("min_required_tasks", 0).forGetter(Rules::minRequiredTasks),
                Codec.BOOL.optionalFieldOf("hide_until_deps_complete", false).forGetter(Rules::hideUntilDepsComplete),
                Codec.BOOL.optionalFieldOf("hide_until_deps_visible", false).forGetter(Rules::hideUntilDepsVisible),
                Codec.BOOL.optionalFieldOf("hide_dependency_lines", false).forGetter(Rules::hideDependencyLines),
                Codec.BOOL.optionalFieldOf("invisible", false).forGetter(Rules::invisible),
                Codec.INT.optionalFieldOf("invisible_until_tasks", 0).forGetter(Rules::invisibleUntilTasks),
                Codec.BOOL.optionalFieldOf("optional", false).forGetter(Rules::optional),
                Codec.BOOL.optionalFieldOf("can_repeat", false).forGetter(Rules::canRepeat),
                ProgressionMode.CODEC.optionalFieldOf("progression_mode", ProgressionMode.DEFAULT).forGetter(Rules::progressionMode),
                Codec.BOOL.optionalFieldOf("disable_toast", false).forGetter(Rules::disableToast),
                Codec.BOOL.optionalFieldOf("hide_text_until_complete", false).forGetter(Rules::hideTextUntilComplete)
        ).apply(instance, Rules::new));
    }

    private record Content(
            List<QuestTask> tasks,
            List<QuestReward> rewards
    ) {
        static final MapCodec<Content> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                QuestTask.CODEC.listOf().optionalFieldOf("tasks", List.of()).forGetter(Content::tasks),
                QuestReward.CODEC.listOf().optionalFieldOf("rewards", List.of()).forGetter(Content::rewards)
        ).apply(instance, Content::new));
    }

    public static final Codec<Quest> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Presentation.MAP_CODEC.forGetter(q -> new Presentation(
                    q.id, q.x, q.y, q.size, q.shape, q.icon, q.iconScale, q.title, q.subtitle, q.description)),
            Rules.MAP_CODEC.forGetter(q -> new Rules(
                    q.dependencies, q.dependencyRequirement, q.minRequiredDependencies, q.minRequiredTasks,
                    q.hideUntilDepsComplete, q.hideUntilDepsVisible, q.hideDependencyLines,
                    q.invisible, q.invisibleUntilTasks, q.optional, q.canRepeat, q.progressionMode,
                    q.disableToast, q.hideTextUntilComplete)),
            Content.MAP_CODEC.forGetter(q -> new Content(q.tasks, q.rewards))
    ).apply(instance, (p, r, c) -> new Quest(
            p.id, p.x, p.y, p.size, p.shape, p.icon, p.iconScale, p.title, p.subtitle, p.description,
            r.dependencies, r.dependencyRequirement, r.minRequiredDependencies, r.minRequiredTasks,
            r.hideUntilDepsComplete, r.hideUntilDepsVisible, r.hideDependencyLines,
            r.invisible, r.invisibleUntilTasks, r.optional, r.canRepeat, r.progressionMode,
            r.disableToast, r.hideTextUntilComplete,
            c.tasks, c.rewards
    )));

    public Optional<QuestTask> findTask(String taskId) {
        for (QuestTask task : tasks) {
            if (task.id().equals(taskId)) {
                return Optional.of(task);
            }
        }
        return Optional.empty();
    }

    public Optional<QuestReward> findReward(String rewardId) {
        for (QuestReward reward : rewards) {
            if (reward.id().equals(rewardId)) {
                return Optional.of(reward);
            }
        }
        return Optional.empty();
    }
}
