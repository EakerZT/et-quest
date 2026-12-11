package xyz.eaker.etquest.reward;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;
import xyz.eaker.etquest.ETQuestMod;
import xyz.eaker.etquest.model.AutoClaimMode;

/**
 * Fixed item stack reward with optional random bonus count.
 */
public record ItemReward(
        String id,
        ItemRewardSpec item,
        int randomBonus,
        boolean teamReward,
        AutoClaimMode autoClaim,
        boolean excludeFromClaimAll
) implements QuestReward {
    public static final Identifier TYPE_ID = ETQuestMod.id("item");

    public record ItemRewardSpec(Identifier id, int count) {
        public static final Codec<ItemRewardSpec> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Identifier.CODEC.fieldOf("id").forGetter(ItemRewardSpec::id),
                Codec.INT.optionalFieldOf("count", 1).forGetter(ItemRewardSpec::count)
        ).apply(instance, ItemRewardSpec::new));
    }

    public static final MapCodec<ItemReward> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.STRING.optionalFieldOf("id", "").forGetter(ItemReward::id),
            ItemRewardSpec.CODEC.fieldOf("item").forGetter(ItemReward::item),
            Codec.INT.optionalFieldOf("random_bonus", 0).forGetter(ItemReward::randomBonus),
            Codec.BOOL.optionalFieldOf("team_reward", false).forGetter(ItemReward::teamReward),
            AutoClaimMode.CODEC.optionalFieldOf("auto_claim", AutoClaimMode.DEFAULT).forGetter(ItemReward::autoClaim),
            Codec.BOOL.optionalFieldOf("exclude_from_claim_all", false).forGetter(ItemReward::excludeFromClaimAll)
    ).apply(instance, ItemReward::new));

    @Override
    public Identifier typeId() {
        return TYPE_ID;
    }
}
