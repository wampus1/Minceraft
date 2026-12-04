package com.minceraft.statue;

import com.minceraft.registry.ModBlocks;
import com.minceraft.registry.ModItems;
import com.mojang.math.Axis;
import com.mojang.math.Transformation;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3f;
import java.util.List;
import java.util.Set;

/**
 * Builds the Statue of the Ages: a robed stone figure (5 wide, 8 tall) on a plinth, holding the
 * statue's heart out in front of it. The heart is the {@link StatueBlock}, which players use;
 * a floating Heart Token display spins above it.
 */
public final class StatueBuilder {
    public static final String HEART_TAG = "minceraft_statue_heart";
    /** Heart offset from the plinth centre: this many blocks forward and up. */
    public static final int HEART_FORWARD = 2, HEART_UP = 4;
    private static final Set<Block> PALETTE = Set.of(Blocks.STONE_BRICKS, Blocks.MOSSY_STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS,
            Blocks.CHISELED_STONE_BRICKS, Blocks.POLISHED_ANDESITE, Blocks.STONE, Blocks.SMOOTH_STONE, Blocks.STONE_BRICK_SLAB,
            Blocks.SMOOTH_STONE_SLAB, Blocks.POLISHED_ANDESITE_SLAB);

    private StatueBuilder() {}

    public static void init() {
        // Survival players can't chip away at the statue.
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, be) ->
                player.isCreative() || !PALETTE.contains(state.getBlock()) || !isPartOfStatue(level, pos));
    }

    /** Builds a statue facing {@code facing} so its heart ends up at {@code heart}. */
    public static void build(ServerLevel level, BlockPos heart, Direction facing) {
        BlockPos origin = heart.relative(facing, -HEART_FORWARD).below(HEART_UP);
        Direction right = facing.getClockWise();
        // Clear the space first so nothing is left inside the figure.
        for (int y = 0; y <= 8; y++)
            for (int f = -2; f <= 2; f++)
                for (int r = -2; r <= 2; r++)
                    level.setBlock(at(origin, facing, right, r, y, f), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);

        // Plinth: a 5x5 base with chiseled corners and a 3x3 step.
        for (int f = -2; f <= 2; f++)
            for (int r = -2; r <= 2; r++) {
                boolean corner = Math.abs(f) == 2 && Math.abs(r) == 2;
                put(level, origin, facing, right, r, 0, f, corner ? Blocks.CHISELED_STONE_BRICKS.defaultBlockState() : Blocks.POLISHED_ANDESITE.defaultBlockState());
                if (Math.abs(f) <= 1 && Math.abs(r) <= 1) put(level, origin, facing, right, r, 1, f, brick(origin, r, 1, f));
                else if (!corner) put(level, origin, facing, right, r, 1, f, slab(Blocks.SMOOTH_STONE_SLAB, SlabType.BOTTOM));
            }
        // Robe: three wide, with a trailing cloak behind.
        for (int y = 2; y <= 4; y++)
            for (int r = -1; r <= 1; r++) {
                put(level, origin, facing, right, r, y, 0, y == 2 ? brick(origin, r, y, 0) : Blocks.STONE.defaultBlockState());
                if (y <= 3 || r == 0) put(level, origin, facing, right, r, y, -1, brick(origin, r, y, -1));
            }
        put(level, origin, facing, right, -1, 4, -1, slab(Blocks.STONE_BRICK_SLAB, SlabType.BOTTOM));
        put(level, origin, facing, right, 1, 4, -1, slab(Blocks.STONE_BRICK_SLAB, SlabType.BOTTOM));
        // Shoulders, arms reaching forward, and cupped hands either side of the heart.
        for (int r = -2; r <= 2; r++) put(level, origin, facing, right, r, 5, 0, Math.abs(r) == 2 ? Blocks.POLISHED_ANDESITE.defaultBlockState() : Blocks.STONE.defaultBlockState());
        for (int r : new int[]{-2, 2}) {
            put(level, origin, facing, right, r, 4, 0, Blocks.POLISHED_ANDESITE.defaultBlockState());
            put(level, origin, facing, right, r, 4, 1, Blocks.SMOOTH_STONE.defaultBlockState());
            put(level, origin, facing, right, r / 2, 3, 2, slab(Blocks.POLISHED_ANDESITE_SLAB, SlabType.TOP));
            put(level, origin, facing, right, r / 2, 4, 2, slab(Blocks.POLISHED_ANDESITE_SLAB, SlabType.BOTTOM));
        }
        put(level, origin, facing, right, 0, 3, 2, slab(Blocks.POLISHED_ANDESITE_SLAB, SlabType.TOP));
        // Head and hood.
        put(level, origin, facing, right, 0, 6, 0, Blocks.CHISELED_STONE_BRICKS.defaultBlockState());
        put(level, origin, facing, right, 0, 6, -1, brick(origin, 0, 6, -1));
        put(level, origin, facing, right, 0, 7, 0, slab(Blocks.STONE_BRICK_SLAB, SlabType.BOTTOM));
        put(level, origin, facing, right, 0, 7, -1, slab(Blocks.STONE_BRICK_SLAB, SlabType.BOTTOM));

        level.setBlockAndUpdate(heart, ModBlocks.STATUE.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, facing));
        ensureHeart(level, heart);
    }

    /** Spawns the floating heart over a statue block if it's missing. */
    public static void ensureHeart(ServerLevel level, BlockPos pos) {
        if (!hearts(level, pos).isEmpty()) return;
        Display.ItemDisplay d = EntityTypes.ITEM_DISPLAY.create(level, EntitySpawnReason.TRIGGERED);
        if (d == null) return;
        d.setItemStack(new ItemStack(ModItems.HEART_TOKEN));
        d.setItemTransform(ItemDisplayContext.FIXED);
        d.setBrightnessOverride(new Brightness(15, 15));
        d.setViewRange(2.0f);
        d.addTag(HEART_TAG);
        d.setPos(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        d.setTransformation(pose(0));
        level.addFreshEntity(d);
    }

    /** Spins and bobs the heart: one quarter turn per step, rising and sinking on alternate steps. */
    static void animate(ServerLevel level, BlockPos pos, int ticks) {
        long step = level.getGameTime() / ticks;
        for (Display.ItemDisplay d : hearts(level, pos)) {
            d.setTransformationInterpolationDelay(0);
            d.setTransformationInterpolationDuration(ticks);
            d.setTransformation(pose(step));
        }
    }

    static void removeHeart(ServerLevel level, BlockPos pos) {
        hearts(level, pos).forEach(d -> d.discard());
    }

    static List<Display.ItemDisplay> hearts(ServerLevel level, BlockPos pos) {
        return level.getEntitiesOfClass(Display.ItemDisplay.class, new AABB(pos).inflate(0.25), d -> d.entityTags().contains(HEART_TAG));
    }

    private static Transformation pose(long step) {
        float bob = (step & 1) == 0 ? 0.0f : 0.12f;
        return new Transformation(new Vector3f(0, bob, 0), Axis.YP.rotationDegrees(90f * (step % 4)), new Vector3f(0.85f, 0.85f, 0.85f), null);
    }

    /** True if {@code pos} is close enough to a statue heart to be part of its figure. */
    public static boolean isPartOfStatue(Level level, BlockPos pos) {
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-4, -4, -4), pos.offset(4, 7, 4)))
            if (level.getBlockState(p).is(ModBlocks.STATUE)) return true;
        return false;
    }

    private static BlockPos at(BlockPos origin, Direction facing, Direction right, int r, int y, int f) {
        return origin.relative(right, r).relative(facing, f).above(y);
    }

    private static void put(ServerLevel level, BlockPos origin, Direction facing, Direction right, int r, int y, int f, BlockState state) {
        level.setBlock(at(origin, facing, right, r, y, f), state, Block.UPDATE_ALL);
    }

    private static BlockState slab(Block block, SlabType type) {
        return block.defaultBlockState().setValue(SlabBlock.TYPE, type);
    }

    /** Weathered stone bricks: mostly plain, some mossy or cracked, fixed per statue. */
    private static BlockState brick(BlockPos origin, int r, int y, int f) {
        int h = Math.floorMod((int) (origin.asLong() * 31 + r * 7919 + y * 104729 + f * 1299709), 10);
        return (h == 0 ? Blocks.MOSSY_STONE_BRICKS : h == 1 ? Blocks.CRACKED_STONE_BRICKS : Blocks.STONE_BRICKS).defaultBlockState();
    }
}
