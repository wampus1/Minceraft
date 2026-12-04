package com.minceraft.mobs;

import com.minceraft.Minceraft;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * Saved on an enhanced mob: its abilities, whether killing it pays rewards, and how many mobs it has recruited.
 * Mobs that must never be enhanced (buddies, split copies, spawner mobs) carry {@link #NO_ENHANCE}.
 */
public final class EnhancedData {
    public static final Codec<EnhancedData> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.listOf().fieldOf("abilities").forGetter(d -> d.abilities.stream().map(Enum::name).toList()),
            Codec.BOOL.optionalFieldOf("reward", true).forGetter(d -> d.reward),
            Codec.INT.optionalFieldOf("recruits", 0).forGetter(d -> d.recruits)
    ).apply(i, (names, reward, recruits) -> {
        List<Ability> list = new ArrayList<>();
        for (String n : names) { try { list.add(Ability.valueOf(n)); } catch (IllegalArgumentException ignored) {} }
        return new EnhancedData(list, reward, recruits);
    }));

    public static final AttachmentType<EnhancedData> TYPE = AttachmentRegistry.<EnhancedData>builder()
            .persistent(CODEC).buildAndRegister(Identifier.fromNamespaceAndPath(Minceraft.MOD_ID, "enhanced"));

    public static final String NO_ENHANCE = "minceraft.no_enhance";

    public final List<Ability> abilities;
    public final boolean reward;
    public int recruits;

    public EnhancedData(List<Ability> abilities, boolean reward, int recruits) {
        this.abilities = List.copyOf(abilities);
        this.reward = reward;
        this.recruits = recruits;
    }

    public boolean has(Ability a) { return abilities.contains(a); }
}
