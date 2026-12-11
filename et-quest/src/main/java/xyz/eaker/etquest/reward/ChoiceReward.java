package xyz.eaker.etquest.reward;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;
import xyz.eaker.etquest.ETQuestMod;
import xyz.eaker.etquest.model.AutoClaimMode;

/**
 * Player chooses one reward entry from a referenced {@link xyz.eaker.etquest.model.RewardTable}.
 */
public record ChoiceReward(
        String id,
        String tableId,
        boolean teamReward,
        AutoClaimMode autoClaim,
        boolean excludeFromClaimAll
) implements QuestReward {
    public static final Identifier TYPE_ID = ETQuestMod.id("choice");

    public static final MapCodec<ChoiceReward> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.STRING.optionalFieldOf("id", "").forGetter(ChoiceReward::id),
            Codec.STRING.fieldOf("table_id").forGetter(ChoiceReward::tableId),
            Codec.BOOL.optionalFieldOf("team_reward", false).forGetter(ChoiceReward::teamReward),
            AutoClaimMode.CODEC.optionalFieldOf("auto_claim", AutoClaimMode.DEFAULT).forGetter(ChoiceReward::autoClaim),
            Codec.BOOL.optionalFieldOf("exclude_from_claim_all", true).forGetter(ChoiceReward::excludeFromClaimAll)
    ).apply(instance, ChoiceReward::new));

    @Override
    public Identifier typeId() {
        return TYPE_ID;
    }
}
