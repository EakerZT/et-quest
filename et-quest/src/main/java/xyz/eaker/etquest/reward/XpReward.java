package xyz.eaker.etquest.reward;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;
import xyz.eaker.etquest.ETQuestMod;
import xyz.eaker.etquest.model.AutoClaimMode;

/**
 * Experience points and/or levels reward.
 */
public record XpReward(
        String id,
        int xp,
        int xpLevels,
        boolean teamReward,
        AutoClaimMode autoClaim,
        boolean excludeFromClaimAll
) implements QuestReward {
    public static final Identifier TYPE_ID = ETQuestMod.id("xp");

    public static final MapCodec<XpReward> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.STRING.optionalFieldOf("id", "").forGetter(XpReward::id),
            Codec.INT.optionalFieldOf("xp", 0).forGetter(XpReward::xp),
            Codec.INT.optionalFieldOf("xp_levels", 0).forGetter(XpReward::xpLevels),
            Codec.BOOL.optionalFieldOf("team_reward", false).forGetter(XpReward::teamReward),
            AutoClaimMode.CODEC.optionalFieldOf("auto_claim", AutoClaimMode.DEFAULT).forGetter(XpReward::autoClaim),
            Codec.BOOL.optionalFieldOf("exclude_from_claim_all", false).forGetter(XpReward::excludeFromClaimAll)
    ).apply(instance, XpReward::new));

    @Override
    public Identifier typeId() {
        return TYPE_ID;
    }
}
