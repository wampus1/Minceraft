package com.minceraft.hearts;

import com.minceraft.config.ModConfig;
import com.minceraft.data.MinceraftState;
import com.minceraft.data.PlayerRecord;
import com.minceraft.registry.ModItems;
import com.minceraft.util.Msg;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.UUID;

/**
 * A heart gift. Made at the statue; anyone except its maker can use it for +2 max hearts.
 * It expires once its maker's next gift becomes available.
 */
public final class HeartTokenItem extends Item {
    public HeartTokenItem(Properties properties) { super(properties); }

    public static ItemStack create(ServerPlayer maker, int serial) {
        ItemStack stack = new ItemStack(ModItems.HEART_TOKEN);
        CompoundTag tag = new CompoundTag();
        tag.putString("maker", maker.getUUID().toString());
        tag.putString("maker_name", maker.getScoreboardName());
        tag.putInt("serial", serial);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        stack.set(DataComponents.LORE, new ItemLore(List.of(
                Msg.tr("token.lore.maker", maker.getScoreboardName()).withStyle(s -> s.withItalic(false).withColor(ChatFormatting.GRAY)),
                Msg.tr("token.lore.effect", ModConfig.get().hearts.giftHearts).withStyle(s -> s.withItalic(false).withColor(ChatFormatting.RED)),
                Msg.tr("token.lore.expiry").withStyle(s -> s.withItalic(false).withColor(ChatFormatting.DARK_GRAY)))));
        return stack;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (!(player instanceof ServerPlayer user)) return InteractionResult.SUCCESS;
        ItemStack stack = player.getItemInHand(hand);
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return InteractionResult.FAIL;
        CompoundTag tag = data.copyTag();
        UUID maker;
        try { maker = UUID.fromString(tag.getStringOr("maker", "")); } catch (IllegalArgumentException e) { return InteractionResult.FAIL; }
        int serial = tag.getIntOr("serial", -1);

        if (maker.equals(user.getUUID())) { com.minceraft.util.Fx.deny(user); return InteractionResult.FAIL; }
        MinceraftState state = MinceraftState.get(user.level().getServer());
        PlayerRecord makerRecord = state.player(maker);
        if (makerRecord == null || makerRecord.giftSerial != serial || makerRecord.giftReady()) {
            stack.shrink(1);
            user.level().sendParticles(ParticleTypes.SMOKE, user.getX(), user.getY() + 1.4, user.getZ(), 10, 0.2, 0.2, 0.2, 0.02);
            user.level().playSound(null, user.blockPosition(), SoundEvents.ITEM_BREAK.value(), SoundSource.PLAYERS, 1.0f, 0.8f);
            return InteractionResult.CONSUME;
        }
        ModConfig.Hearts cfg = ModConfig.get().hearts;
        if (HeartManager.hearts(user) >= cfg.maxHearts) { com.minceraft.util.Fx.deny(user); return InteractionResult.FAIL; }

        int gained = HeartManager.changeHearts(user.level().getServer(), user.getUUID(), cfg.giftHearts);
        stack.shrink(1);
        HeartManager.celebrate(user);
        user.level().sendParticles(new ItemParticleOption(ParticleTypes.ITEM, ModItems.HEART_TOKEN),
                user.getX(), user.getY() + 1.4, user.getZ(), 12, 0.2, 0.2, 0.2, 0.08);
        // The maker feels it land: a faint chime wherever they are.
        ServerPlayer makerOnline = user.level().getServer().getPlayerList().getPlayer(maker);
        if (makerOnline != null) com.minceraft.util.Fx.hear(makerOnline, net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME, 0.6f, 1.6f);
        return InteractionResult.CONSUME;
    }
}
