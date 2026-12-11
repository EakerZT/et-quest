package xyz.eaker.etquest.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import xyz.eaker.etquest.reward.QuestReward;

import java.util.List;

/**
 * Reusable reward pool referenced by Choice/Random/Loot rewards (reward_tables/<id>.json).
 */
public record RewardTable(
        String id,
        TextRef title,
        IconRef icon,
        double emptyWeight,
        int lootSize,
        boolean useTitle,
        List<Entry> rewards
) {
    public record Entry(double weight, QuestReward reward) {
        public static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.DOUBLE.optionalFieldOf("weight", 1.0).forGetter(Entry::weight),
                QuestReward.CODEC.fieldOf("reward").forGetter(Entry::reward)
        ).apply(instance, Entry::new));
    }

    public static final Codec<RewardTable> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("id").forGetter(RewardTable::id),
            TextRef.CODEC.optionalFieldOf("title", TextRef.EMPTY).forGetter(RewardTable::title),
            IconRef.CODEC.optionalFieldOf("icon", IconRef.EMPTY).forGetter(RewardTable::icon),
            Codec.DOUBLE.optionalFieldOf("empty_weight", 0.0).forGetter(RewardTable::emptyWeight),
            Codec.INT.optionalFieldOf("loot_size", 1).forGetter(RewardTable::lootSize),
            Codec.BOOL.optionalFieldOf("use_title", true).forGetter(RewardTable::useTitle),
            Entry.CODEC.listOf().optionalFieldOf("rewards", List.of()).forGetter(RewardTable::rewards)
    ).apply(instance, RewardTable::new));
}
