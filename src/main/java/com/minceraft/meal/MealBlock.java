package com.minceraft.meal;

import com.minceraft.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/** A meal set down on a platter. Right-click a food to take a bite of it. */
public class MealBlock extends BaseEntityBlock {
    private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 3, 15);

    public MealBlock(Properties props) { super(props); }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new MealBlockEntity(pos, state); }

    @Override
    protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPE; }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity by, ItemStack stack) {
        super.setPlacedBy(level, pos, state, by, stack);
        if (level instanceof ServerLevel sl && level.getBlockEntity(pos) instanceof MealBlockEntity meal) {
            meal.setFoods(Meals.read(stack));
            meal.refreshDisplays(sl);
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(player instanceof ServerPlayer sp) || !(level.getBlockEntity(pos) instanceof MealBlockEntity meal)) return InteractionResult.SUCCESS;
        ServerLevel sl = (ServerLevel) level;
        Vec3 local = hit.getLocation().subtract(pos.getX(), pos.getY(), pos.getZ());
        int index = meal.nearest(local);
        if (index < 0) return InteractionResult.PASS;
        Item food = meal.foods().get(index);
        Meals.Effect effect = Meals.INGREDIENTS.get(food);
        if (effect != null) sp.addEffect(effect.instance());
        sp.heal(2f);
        Vec3 spot = meal.spot(index).add(pos.getX(), pos.getY(), pos.getZ());
        sl.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, food), spot.x, spot.y + 0.1, spot.z, 8, 0.08, 0.05, 0.08, 0.05);
        sl.playSound(null, pos, SoundEvents.GENERIC_EAT.value(), SoundSource.PLAYERS, 0.8f, 0.9f + sl.getRandom().nextFloat() * 0.2f);
        meal.eat(index);
        if (meal.remaining().isEmpty()) {
            meal.foods().clear();
            sl.removeBlock(pos, false);
            sl.playSound(null, pos, SoundEvents.PLAYER_BURP, SoundSource.PLAYERS, 0.5f, 1f);
            Block.popResource(sl, pos, new ItemStack(ModItems.PLATTER));
        } else {
            meal.refreshDisplays(sl);
        }
        return InteractionResult.SUCCESS;
    }
}
