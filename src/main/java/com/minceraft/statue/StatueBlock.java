package com.minceraft.statue;

import com.minceraft.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The statue at spawn. Players use it to make heart gifts, give hearts to each other,
 * contribute to the next age and collect items waiting for them.
 * The block itself is the heart the stone figure holds out (see {@link StatueBuilder}); it renders
 * as a floating, spinning Heart Token.
 */
public final class StatueBlock extends HorizontalDirectionalBlock {
    private static final VoxelShape SHAPE = Block.box(3, 2, 3, 13, 14, 13);
    /** Ticks per quarter turn of the floating heart. */
    private static final int SPIN_TICKS = 30;

    public StatueBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING); }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) { return SHAPE; }

    @Override
    protected RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity by, ItemStack stack) {
        // Placed from the creative tab: the figure rises behind where it was placed, its base starting there.
        if (level instanceof ServerLevel sl && by != null) {
            Direction facing = state.getValue(FACING);
            BlockPos heart = StatueBuilder.heartFor(pos.relative(facing, -(StatueBuilder.BASE_HALF + 1)), facing);
            sl.setBlockAndUpdate(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            StatueBuilder.build(sl, heart, facing);
        }
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        if (level instanceof ServerLevel sl && !oldState.is(this)) {
            StatueBuilder.ensureHeart(sl, pos);
            sl.scheduleTick(pos, this, 1);
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        StatueBuilder.ensureHeart(level, pos);
        StatueBuilder.animate(level, pos, SPIN_TICKS);
        if (random.nextInt(3) == 0)
            level.sendParticles(ParticleTypes.HEART, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 1, 0.25, 0.1, 0.25, 0.0);
        // Players whose heart gift is ready see the heart throb for them.
        var data = com.minceraft.data.MinceraftState.get(level.getServer());
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5) > 32 * 32 || !data.player(p).giftReady()) continue;
            com.minceraft.util.Fx.see(p, ParticleTypes.HEART, net.minecraft.world.phys.Vec3.atCenterOf(pos).add(0, 0.2, 0), 3, 0.3, 0.02);
            com.minceraft.util.Fx.hear(p, net.minecraft.sounds.SoundEvents.WARDEN_HEARTBEAT, net.minecraft.world.phys.Vec3.atCenterOf(pos), 0.25f, 1.6f);
        }
        level.scheduleTick(pos, this, SPIN_TICKS);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        if (!level.getBlockState(pos).is(this)) StatueBuilder.removeHeart(level, pos);
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return use(level, pos, player);
    }

    /** Opens the statue's menu for {@code pos}, the heart (also used when a player touches the figure's stone). */
    static InteractionResult use(Level level, BlockPos pos, Player player) {
        if (player instanceof ServerPlayer sp) {
            // Statues from older versions have no spinning heart yet.
            if (level instanceof ServerLevel sl && !sl.getBlockTicks().hasScheduledTick(pos, ModBlocks.STATUE)) sl.scheduleTick(pos, ModBlocks.STATUE, 1);
            level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.0f, 0.9f);
            StatueMenu.open(sp, pos);
        }
        return InteractionResult.SUCCESS;
    }

    /** True if a statue block is within {@code radius} blocks of the player. */
    public static boolean isNearStatue(ServerPlayer player, int radius) {
        BlockPos center = player.blockPosition();
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-radius, -6, -radius), center.offset(radius, StatueBuilder.HEART_UP + 2, radius))) {
            if (player.level().getBlockState(p).is(ModBlocks.STATUE)) return true;
        }
        return false;
    }
}
