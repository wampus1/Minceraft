package com.minceraft.boss;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A block of a boss vault: looks like its trial-chamber counterpart but can't be mined, blown up or pushed.
 * Hitting it flares the wards: glowing runes spread over the struck face (see {@link VaultWards}).
 */
public class WardedBlock extends Block {
    public WardedBlock(Properties props) { super(props); }

    @Override
    protected void attack(BlockState state, Level level, BlockPos pos, Player player) {
        if (level instanceof ServerLevel sl && player instanceof ServerPlayer sp && !sp.isCreative()) VaultWards.repel(sl, pos, sp);
    }
}
