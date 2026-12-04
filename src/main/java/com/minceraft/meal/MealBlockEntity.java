package com.minceraft.meal;

import com.minceraft.registry.ModBlocks;
import com.mojang.math.Axis;
import com.mojang.math.Transformation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * A placed meal. Keeps one entry per food (null once eaten) so each food keeps its spot on the platter.
 * The foods are shown with item display entities, so players see them without any client mod code.
 */
public class MealBlockEntity extends BlockEntity {
    public static final String DISPLAY_TAG = "minceraft.meal_food";
    private final List<Item> foods = new ArrayList<>();

    public MealBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.MEAL_ENTITY, pos, state);
    }

    public List<Item> foods() { return foods; }

    public void setFoods(List<Item> list) {
        foods.clear();
        foods.addAll(list);
        setChanged();
    }

    public List<Item> remaining() {
        List<Item> out = new ArrayList<>();
        for (Item i : foods) if (i != null) out.add(i);
        return out;
    }

    /** The spot of food {@code index} on the platter, relative to the block's corner. */
    public Vec3 spot(int index) {
        int n = foods.size();
        double a = Math.PI * 2 * index / Math.max(1, n) + Math.PI / 4;
        double r = n <= 1 ? 0 : 0.24;
        return new Vec3(0.5 + Math.cos(a) * r, 0.13, 0.5 + Math.sin(a) * r);
    }

    /** Index of the uneaten food nearest to {@code local} (relative to the block's corner), or -1. */
    public int nearest(Vec3 local) {
        int best = -1;
        double bestD = Double.MAX_VALUE;
        for (int i = 0; i < foods.size(); i++) {
            if (foods.get(i) == null) continue;
            Vec3 s = spot(i);
            double d = (s.x - local.x) * (s.x - local.x) + (s.z - local.z) * (s.z - local.z);
            if (d < bestD) { bestD = d; best = i; }
        }
        return best;
    }

    public void eat(int index) {
        foods.set(index, null);
        setChanged();
    }

    /** Removes and re-creates the food displays above this block. */
    public void refreshDisplays(ServerLevel level) {
        clearDisplays(level);
        for (int i = 0; i < foods.size(); i++) {
            Item food = foods.get(i);
            if (food == null) continue;
            Display.ItemDisplay d = EntityTypes.ITEM_DISPLAY.create(level, EntitySpawnReason.TRIGGERED);
            if (d == null) continue;
            Vec3 s = spot(i);
            d.setPos(worldPosition.getX() + s.x, worldPosition.getY() + s.y, worldPosition.getZ() + s.z);
            d.setItemStack(new ItemStack(food));
            d.setItemTransform(ItemDisplayContext.FIXED);
            float yaw = (float) (Math.PI * 2 * i / foods.size());
            d.setTransformation(new Transformation(null,
                    Axis.YP.rotation(yaw).mul(Axis.XP.rotationDegrees(-90)), new Vector3f(0.32f, 0.32f, 0.32f), null));
            d.addTag(DISPLAY_TAG);
            level.addFreshEntity(d);
        }
    }

    public void clearDisplays(ServerLevel level) {
        for (Entity e : level.getEntitiesOfClass(Display.ItemDisplay.class, new AABB(worldPosition).inflate(0.1),
                e -> e.entityTags().contains(DISPLAY_TAG))) {
            e.discard();
        }
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level instanceof ServerLevel sl) {
            clearDisplays(sl);
            List<Item> left = remaining();
            if (!left.isEmpty()) {
                ItemStack meal = Meals.create(left);
                net.minecraft.world.level.block.Block.popResource(sl, pos, meal);
            }
        }
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        List<String> ids = new ArrayList<>();
        for (Item i : foods) ids.add(i == null ? "-" : net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(i).toString());
        out.putString("foods", String.join(",", ids));
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        foods.clear();
        String s = in.getStringOr("foods", "");
        if (s.isEmpty()) return;
        for (String id : s.split(",")) {
            if (id.equals("-")) { foods.add(null); continue; }
            List<Item> one = Meals.parse(id);
            foods.add(one.isEmpty() ? null : one.get(0));
        }
    }
}
