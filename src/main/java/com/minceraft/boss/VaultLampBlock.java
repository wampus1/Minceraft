package com.minceraft.boss;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/** A warded copper bulb. Dark while the vault sleeps, lit in a wave when the gate opens. */
public class VaultLampBlock extends WardedBlock {
    public static final BooleanProperty LIT = BlockStateProperties.LIT;

    public VaultLampBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(LIT, true));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(LIT); }
}
