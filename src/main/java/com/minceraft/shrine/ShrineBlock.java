package com.minceraft.shrine;

import com.minceraft.config.ModConfig;
import com.minceraft.registry.ModBlocks;
import com.minceraft.util.Msg;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/** The Delver's Shrine: burns Deep Shards to grant boons to players exploring the caves below it. */
public class ShrineBlock extends BaseEntityBlock {
    public static final BooleanProperty LIT = BlockStateProperties.LIT;

    public ShrineBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(LIT, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(LIT); }

    /** A shrine needs open sky, the Overworld, and to be at or above the configured height. */
    public static boolean canStandAt(Level level, BlockPos pos) {
        return level.dimension() == Level.OVERWORLD && pos.getY() >= ModConfig.get().shrine.minY && level.canSeeSky(pos.above());
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        if (!canStandAt(ctx.getLevel(), ctx.getClickedPos())) {
            if (ctx.getPlayer() instanceof ServerPlayer sp) {
                // It won't settle here: smoke where you tried to put it.
                com.minceraft.util.Fx.deny(sp, net.minecraft.world.phys.Vec3.atCenterOf(ctx.getClickedPos()));
            }
            return null;
        }
        return defaultBlockState();
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new ShrineBlockEntity(pos, state); }

    @Override
    protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    /** Matches the model: base slab, pillar, cap. Not a full cube, so neighbours keep their faces. */
    private static final net.minecraft.world.phys.shapes.VoxelShape SHAPE = net.minecraft.world.phys.shapes.Shapes.or(
            Block.box(0, 0, 0, 16, 4, 16), Block.box(3, 4, 3, 13, 12, 13), Block.box(1, 12, 1, 15, 16, 15));

    @Override
    protected net.minecraft.world.phys.shapes.VoxelShape getShape(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos,
                                                                  net.minecraft.world.phys.shapes.CollisionContext ctx) { return SHAPE; }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() ? null : createTickerHelper(type, ModBlocks.SHRINE_ENTITY, ShrineBlockEntity::serverTick);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof ShrineBlockEntity shrine) {
            sp.openMenu(new net.minecraft.world.SimpleMenuProvider((id, inv, p) -> new ShrineMenu(id, inv, shrine, shrine.data()),
                    net.minecraft.network.chat.Component.translatable("block.minceraft.delvers_shrine")));
        }
        return InteractionResult.SUCCESS;
    }
}
