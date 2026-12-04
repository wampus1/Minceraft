package com.minceraft.boss;

import com.minceraft.registry.ModItems;
import com.minceraft.util.Msg;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** The sealed door of a trial chamber's boss vault. Use a Boss Key on it to start the fight. */
public class VaultGateBlock extends Block {
    public VaultGateBlock(Properties props) { super(props); }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!stack.is(ModItems.BOSS_KEY)) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (player instanceof ServerPlayer sp && level instanceof ServerLevel sl) VaultFights.open(sl, pos, sp, stack);
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        // Bare-handed: the gate is locked. Its keyhole glows soul-blue as a hint of what fits.
        if (player instanceof ServerPlayer sp) {
            com.minceraft.util.Fx.locked(sp, net.minecraft.world.phys.Vec3.atCenterOf(pos));
            com.minceraft.util.Fx.see(sp, net.minecraft.core.particles.ParticleTypes.SOUL_FIRE_FLAME, net.minecraft.world.phys.Vec3.atCenterOf(pos), 5, 0.3, 0.01);
        }
        return InteractionResult.SUCCESS;
    }
}
