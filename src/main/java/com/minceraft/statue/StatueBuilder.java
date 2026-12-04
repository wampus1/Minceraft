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
 * Builds the Statue of the Ages, modelled on the Archaic Cypriot limestone votaries (bearded men in a tall
 * conical cap and an ankle-length robe, standing stiffly and holding an offering out before them; the
 * Metropolitan Museum's Cesnola collection has many). Here the offering is the statue's heart: the
 * {@link StatueBlock}, cupped in both hands at chest height, with a Heart Token display spinning over it.
 * Cream sandstone stands in for the limestone; the figure is about 22 blocks tall on a stepped stone base.
 */
public final class StatueBuilder {
    public static final String HEART_TAG = "minceraft_statue_heart";
    /** Heart offset from the base centre (on the ground): this many blocks forward and up. */
    public static final int HEART_FORWARD = 3, HEART_UP = 10;
    /** Half the width of the base: the statue occupies a square this far either side of its centre. */
    public static final int BASE_HALF = 4, HEIGHT = 22;
    private static final Set<Block> PALETTE = Set.of(Blocks.STONE_BRICKS, Blocks.MOSSY_STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS,
            Blocks.CHISELED_STONE_BRICKS, Blocks.SMOOTH_STONE, Blocks.SMOOTH_STONE_SLAB, Blocks.STONE_BRICK_SLAB,
            Blocks.SANDSTONE, Blocks.SMOOTH_SANDSTONE, Blocks.CUT_SANDSTONE, Blocks.CHISELED_SANDSTONE,
            Blocks.SMOOTH_SANDSTONE_SLAB, Blocks.CUT_SANDSTONE_SLAB, Blocks.SANDSTONE_SLAB, Blocks.SMOOTH_SANDSTONE_STAIRS);

    private StatueBuilder() {}

    public static void init() {
        // Survival players can't chip away at the statue.
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, be) ->
                player.isCreative() || !PALETTE.contains(state.getBlock()) || !isPartOfStatue(level, pos));
        // The heart is held high: touching the figure's stone (empty-handed) works as touching the heart.
        net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (hand != net.minecraft.world.InteractionHand.MAIN_HAND || player.isShiftKeyDown() || !player.getMainHandItem().isEmpty())
                return net.minecraft.world.InteractionResult.PASS;
            BlockPos pos = hit.getBlockPos();
            if (!PALETTE.contains(level.getBlockState(pos).getBlock())) return net.minecraft.world.InteractionResult.PASS;
            BlockPos heart = findHeart(level, pos);
            return heart == null ? net.minecraft.world.InteractionResult.PASS : StatueBlock.use(level, heart, player);
        });
    }

    /** Where the heart goes for a statue whose base is centred on {@code origin} (ground level) facing {@code facing}. */
    public static BlockPos heartFor(BlockPos origin, Direction facing) {
        return origin.relative(facing, HEART_FORWARD).above(HEART_UP);
    }

    /** Builds a statue facing {@code facing} so its heart ends up at {@code heart}. */
    public static void build(ServerLevel level, BlockPos heart, Direction facing) {
        BlockPos origin = heart.relative(facing, -HEART_FORWARD).below(HEART_UP);
        Direction right = facing.getClockWise();
        for (int y = 0; y <= HEIGHT; y++)
            for (int f = -BASE_HALF - 1; f <= BASE_HALF + 1; f++)
                for (int r = -BASE_HALF - 1; r <= BASE_HALF + 1; r++) {
                    BlockState st = shape(origin, r, y, f, facing, right);
                    BlockPos at = at(origin, facing, right, r, y, f);
                    if (at.equals(heart)) continue;
                    level.setBlock(at, st == null ? Blocks.AIR.defaultBlockState() : st, Block.UPDATE_CLIENTS);
                }
        level.setBlockAndUpdate(heart, ModBlocks.STATUE.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, facing));
        ensureHeart(level, heart);
    }

    // ---------------------------------------------------------------- the figure
    // r: to the statue's right, f: forward (toward the viewer), y: up from the ground under the base.

    private static final int FEET = 3;

    /** The block at a spot of the statue, or null for air. */
    static BlockState shape(BlockPos origin, int r, int y, int f, Direction facing, Direction right) {
        int ar = Math.abs(r), af = Math.abs(f);
        // --- stepped base: weathered bricks, a smooth step, then the figure's own limestone block
        if (y == 0) {
            if (ar > BASE_HALF || af > BASE_HALF) return null;
            if (ar == BASE_HALF && af == BASE_HALF) return Blocks.CHISELED_STONE_BRICKS.defaultBlockState();
            return brick(origin, r, y, f);
        }
        if (y == 1) {
            if (ar > BASE_HALF || af > BASE_HALF) return null;
            if (ar == BASE_HALF || af == BASE_HALF) return slab(Blocks.STONE_BRICK_SLAB, SlabType.BOTTOM);
            if (f == BASE_HALF - 1 && r == 0) return Blocks.CHISELED_STONE_BRICKS.defaultBlockState(); // the dedication
            return Blocks.SMOOTH_STONE.defaultBlockState();
        }
        if (y == 2) {
            if (ar <= 2 && f >= -2 && f <= 3) return Blocks.CUT_SANDSTONE.defaultBlockState();
            if (ar <= 3 && af <= 3) return slab(Blocks.SMOOTH_STONE_SLAB, SlabType.BOTTOM);
            return null;
        }
        int h = y - FEET; // 0 at the feet
        // --- feet peeping out under the hem, toes forward
        if (h == 0 && f == 2 && ar == 1) return slab(Blocks.SMOOTH_SANDSTONE_SLAB, SlabType.BOTTOM);
        // --- the conical cap: a band wider than the head, then a tall cone leaning slightly back
        if (h == 14) return inEllipse(r, f, 2.2, 2.2) ? Blocks.CUT_SANDSTONE.defaultBlockState() : null;
        if (h >= 15) {
            double w = 1.75 - (h - 15) * 0.36;
            double cf = -0.2 - (h - 15) * 0.2;
            if (w <= 0.25) return null;
            return inEllipse(r, f - cf, w, w) ? Blocks.SMOOTH_SANDSTONE.defaultBlockState() : null;
        }
        // --- head: face, nose, long squared beard, hair falling down the back
        if (h >= 11) {
            if (h <= 12 && f == 2 && ar <= 1 && (h == 11 || r != 0)) return h == 11 ? Blocks.CUT_SANDSTONE.defaultBlockState() : null;
            if (h == 12 && f == 2 && r == 0) return slab(Blocks.SMOOTH_SANDSTONE_SLAB, SlabType.BOTTOM); // nose
            if (h <= 12 && f == -2 && ar <= 1) return Blocks.CUT_SANDSTONE.defaultBlockState();          // hair
            if (h == 12 && ar == 2 && f == 0) return slab(Blocks.SMOOTH_SANDSTONE_SLAB, SlabType.TOP);  // ears
            return inEllipse(r, f, 1.6, 1.7) ? Blocks.SMOOTH_SANDSTONE.defaultBlockState() : null;
        }
        // --- shoulders, with the beard falling over the chest
        if (h == 10) {
            if (f == 2 && ar <= 1) return Blocks.CUT_SANDSTONE.defaultBlockState();
            if (f == -2 && ar <= 1) return Blocks.CUT_SANDSTONE.defaultBlockState();                     // hair
            if (inEllipse(r, f, 3.4, 1.75)) return Blocks.SMOOTH_SANDSTONE.defaultBlockState();
            return null;
        }
        if (h == 9 && f == 2 && ar <= 1) return r == 0 ? Blocks.CUT_SANDSTONE.defaultBlockState() : null; // beard tip
        // --- arms: upper arms hang at the sides, forearms bent forward to cup the heart
        if (h >= 6 && h <= 9 && ar == 3 && f >= -1 && f <= 0) return Blocks.SANDSTONE.defaultBlockState();
        if (h == 6 && ar == 3 && f == 1) return Blocks.SANDSTONE.defaultBlockState();                     // elbows
        if (h == 6 && ar == 2 && f >= 2 && f <= 3) return Blocks.SMOOTH_SANDSTONE.defaultBlockState();    // forearms
        if (h == 6 && ar <= 1 && f == 3) return slab(Blocks.CUT_SANDSTONE_SLAB, SlabType.TOP);            // palms under the heart
        if (h == 7 && ar == 1 && f == 3) return slab(Blocks.SMOOTH_SANDSTONE_SLAB, SlabType.BOTTOM);      // fingers curling up
        // --- robe: columnar chiton, flaring a little at the hem, with a himation band across it
        double w = h == 0 ? 2.6 : h <= 5 ? 2.35 : 2.6;
        double d = h == 0 ? 2.0 : h <= 5 ? 1.8 : 1.9;
        if (!inEllipse(r, f, w, d)) return null;
        boolean surface = !inEllipse(r, f, w - 1, d - 1);
        if (!surface) return Blocks.SANDSTONE.defaultBlockState();
        // the himation runs from the left shoulder down across the body to the right hip
        if (h >= 4 && Math.abs((h - 6) + r * 0.9) < 0.7) return Blocks.CUT_SANDSTONE.defaultBlockState();
        if (h >= 4 && h <= 5 + (r > 0 ? 0 : 1) && f < 1) return Blocks.CUT_SANDSTONE.defaultBlockState(); // its hanging fold behind
        // vertical folds of the chiton below the waist
        if (h <= 4 && f >= 1) return (r & 1) == 0 ? Blocks.SMOOTH_SANDSTONE.defaultBlockState() : Blocks.SANDSTONE.defaultBlockState();
        return Blocks.SMOOTH_SANDSTONE.defaultBlockState();
    }

    private static boolean inEllipse(double r, double f, double w, double d) {
        return (r * r) / (w * w) + (f * f) / (d * d) <= 1.0;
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
    public static boolean isPartOfStatue(Level level, BlockPos pos) { return findHeart(level, pos) != null; }

    /** The heart of the statue {@code pos} belongs to, or null. */
    public static BlockPos findHeart(Level level, BlockPos pos) {
        // the heart sits HEART_UP above the ground and up to HEIGHT - HEART_UP below the cap
        int reach = BASE_HALF + HEART_FORWARD + 1;
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-reach, -(HEIGHT - HEART_UP) - 1, -reach), pos.offset(reach, HEART_UP + 1, reach)))
            if (level.getBlockState(p).is(ModBlocks.STATUE)) return p.immutable();
        return null;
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
