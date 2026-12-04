package com.minceraft.villager;

import com.minceraft.util.Msg;
import com.mojang.math.Transformation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Villager rules: a one-time reward for curing, refusing to trade when cramped, and armorers repairing golems.
 * All checks are spread out over time per villager so large villages stay cheap.
 */
public final class VillagerLife {
    public static final String TAG_CURED = "minceraft.cured";
    public static final String TAG_CRAMPED = "minceraft.cramped";
    public static final String TAG_TEMP = "minceraft.temp";

    /** How often each villager re-checks its space: every 5 minutes. */
    public static final int CHECK_INTERVAL = 6000;
    private static final int MAX_NODES = 256;
    private static final int RADIUS = 16;
    private static final int MIN_CELLS = 30;

    private static final Map<ResourceKey<VillagerProfession>, Item> WORKSTATIONS = Map.ofEntries(
            Map.entry(VillagerProfession.ARMORER, Items.BLAST_FURNACE),
            Map.entry(VillagerProfession.BUTCHER, Items.SMOKER),
            Map.entry(VillagerProfession.CARTOGRAPHER, Items.CARTOGRAPHY_TABLE),
            Map.entry(VillagerProfession.CLERIC, Items.BREWING_STAND),
            Map.entry(VillagerProfession.FARMER, Items.COMPOSTER),
            Map.entry(VillagerProfession.FISHERMAN, Items.BARREL),
            Map.entry(VillagerProfession.FLETCHER, Items.FLETCHING_TABLE),
            Map.entry(VillagerProfession.LEATHERWORKER, Items.CAULDRON),
            Map.entry(VillagerProfession.LIBRARIAN, Items.LECTERN),
            Map.entry(VillagerProfession.MASON, Items.STONECUTTER),
            Map.entry(VillagerProfession.SHEPHERD, Items.LOOM),
            Map.entry(VillagerProfession.TOOLSMITH, Items.SMITHING_TABLE),
            Map.entry(VillagerProfession.WEAPONSMITH, Items.GRINDSTONE));

    /** Thought bubbles currently shown, by villager. */
    private static final Map<UUID, Bubble> BUBBLES = new HashMap<>();

    private record Bubble(List<Entity> parts, long until) {}

    public record Space(Set<BlockPos> cells, boolean content, boolean home, boolean job, boolean sky) {}

    private VillagerLife() {}

    // ---------------------------------------------------------------- curing

    /** Curing a zombie villager gives its curer a one-time bundle of gifts instead of permanent discounts. */
    public static void onCured(Villager villager, Entity source) {
        if (!(source instanceof ServerPlayer player) || villager.entityTags().contains(TAG_CURED)) return;
        villager.addTag(TAG_CURED);
        RandomSource r = villager.getRandom();
        List<ItemStackTemplate> gifts = new ArrayList<>();
        gifts.add(new ItemStackTemplate(Items.EMERALD, 3 + r.nextInt(4)));
        switch (r.nextInt(3)) {
            case 0 -> gifts.add(new ItemStackTemplate(Items.GOLDEN_CARROT, 4));
            case 1 -> gifts.add(new ItemStackTemplate(Items.EXPERIENCE_BOTTLE, 8));
            default -> gifts.add(new ItemStackTemplate(Items.GOLDEN_APPLE, 1));
        }
        ItemStack bundle = new ItemStack(Items.BUNDLE);
        bundle.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(gifts));
        bundle.set(DataComponents.CUSTOM_NAME, Msg.tr("grateful_bundle")
                .withStyle(s -> s.withItalic(false).withColor(0x55FF55)));
        Msg.give(player, bundle);
        ServerLevel level = (ServerLevel) villager.level();
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, villager.getX(), villager.getY() + 1.2, villager.getZ(), 15, 0.4, 0.5, 0.4, 0);
        level.playSound(null, villager.blockPosition(), SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 1f, 1f);
        com.minceraft.util.Fx.delivered(player, 1);
    }

    // ---------------------------------------------------------------- tick

    public static void tick(Villager villager, ServerLevel level) {
        int t = villager.tickCount + villager.getId();
        if (villager.tickCount == 100 + Math.floorMod(villager.getId(), 200) || t % CHECK_INTERVAL == 0) {
            updateContentment(villager, level);
        }
        if (t % 40 == 0 && villager.getVillagerData().profession().is(VillagerProfession.ARMORER)) {
            tendGolems(villager, level);
        }
    }

    public static boolean isCramped(Villager villager) {
        return villager.entityTags().contains(TAG_CRAMPED);
    }

    public static void updateContentment(Villager villager, ServerLevel level) {
        if (villager.isBaby() || villager.getVillagerData().profession().is(VillagerProfession.NITWIT)) {
            villager.removeTag(TAG_CRAMPED);
            return;
        }
        Space space = scan(villager, level);
        if (space.content()) villager.removeTag(TAG_CRAMPED);
        else villager.addTag(TAG_CRAMPED);
    }

    /** Walks the area the villager can reach on foot (through wooden doors), up to 256 cells within 16 blocks. */
    public static Space scan(Villager villager, ServerLevel level) {
        BlockPos start = villager.blockPosition();
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        seen.add(start);
        queue.add(start);
        boolean sky = false;
        while (!queue.isEmpty() && seen.size() < MAX_NODES) {
            BlockPos pos = queue.poll();
            if (!sky && level.canSeeSky(pos)) sky = true;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                for (int dy : new int[]{0, 1, -1}) {
                    BlockPos next = pos.relative(d).above(dy);
                    if (seen.contains(next) || Math.abs(next.getX() - start.getX()) > RADIUS
                            || Math.abs(next.getZ() - start.getZ()) > RADIUS || Math.abs(next.getY() - start.getY()) > 8) continue;
                    if (!level.isLoaded(next)) { seen.add(next); continue; }
                    if (dy == 1 && !passable(level, pos.above(2))) continue;
                    if (dy == -1 && !passable(level, next.above(2))) continue;
                    if (standable(level, next)) {
                        seen.add(next);
                        queue.add(next);
                        break;
                    }
                }
            }
        }
        boolean big = seen.size() >= MIN_CELLS;
        boolean home = reachable(villager, level, MemoryModuleType.HOME, seen);
        boolean job = reachable(villager, level, MemoryModuleType.JOB_SITE, seen);
        return new Space(seen, big && home && job && sky, home, job, sky);
    }

    private static boolean reachable(Villager villager, ServerLevel level, MemoryModuleType<GlobalPos> memory, Set<BlockPos> cells) {
        Optional<GlobalPos> target = villager.getBrain().getMemory(memory);
        if (target.isEmpty() || target.get().dimension() != level.dimension()) return true;
        BlockPos p = target.get().pos();
        for (BlockPos c : cells) if (c.distSqr(p) <= 5) return true;
        return false;
    }

    private static boolean standable(ServerLevel level, BlockPos pos) {
        BlockState below = level.getBlockState(pos.below());
        boolean floor = !below.getCollisionShape(level, pos.below()).isEmpty() || !level.getFluidState(pos.below()).isEmpty();
        return floor && passable(level, pos) && passable(level, pos.above());
    }

    private static boolean passable(ServerLevel level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        return s.getCollisionShape(level, pos).isEmpty() || s.is(BlockTags.WOODEN_DOORS);
    }

    // ---------------------------------------------------------------- refusal feedback

    /** A cramped villager shakes its head, outlines its small space in red for this player, and shows a thought bubble. */
    public static void refuse(Villager villager, ServerPlayer player) {
        ServerLevel level = (ServerLevel) villager.level();
        villager.setUnhappyCounter(40);
        level.playSound(null, villager.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 1f, 1f);
        Space space = scan(villager, level);
        if (space.content()) { // conditions changed since the last check
            villager.removeTag(TAG_CRAMPED);
            return;
        }
        DustParticleOptions red = new DustParticleOptions(0xD02020, 1.2f);
        for (BlockPos c : space.cells()) {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos n = c.relative(d);
                if (space.cells().contains(n) || space.cells().contains(n.above()) || space.cells().contains(n.below())) continue;
                Vec3 edge = Vec3.atBottomCenterOf(c).add(d.getStepX() * 0.5, 0.1, d.getStepZ() * 0.5);
                level.sendParticles(player, red, true, false, edge.x, edge.y, edge.z, 2, 0.15, 0.05, 0.15, 0);
            }
        }
        showBubble(villager, level, space);
    }

    private static void showBubble(Villager villager, ServerLevel level, Space space) {
        Bubble old = BUBBLES.remove(villager.getUUID());
        if (old != null) old.parts().forEach(Entity::discard);
        List<Entity> parts = new ArrayList<>();

        Display.TextDisplay cloud = EntityTypes.TEXT_DISPLAY.create(level, EntitySpawnReason.TRIGGERED);
        Item work = WORKSTATIONS.get(villager.getVillagerData().profession().unwrapKey().orElse(null));
        if (cloud == null) return;
        cloud.setText(net.minecraft.network.chat.Component.literal("      "));
        cloud.setBackgroundColor(0xE8F4F4F4);
        cloud.setBillboardConstraints(Display.BillboardConstraints.CENTER);
        cloud.setTransformation(new Transformation(new Vector3f(0, 0.55f, 0), null, new Vector3f(2.2f, 2.6f, 1f), null));
        parts.add(cloud);

        parts.add(icon(level, new ItemStack(Items.BED.pick(net.minecraft.world.item.DyeColor.RED)), work == null ? 0f : -0.17f, !space.home()));
        if (work != null) parts.add(icon(level, new ItemStack(work), 0.17f, !space.job()));

        for (Entity e : parts) {
            if (e == null) continue;
            e.setPos(villager.getX(), villager.getY() + villager.getBbHeight(), villager.getZ());
            level.addFreshEntity(e);
            e.addTag(TAG_TEMP); // added after spawning so the load hook only clears leftovers from a previous session
            e.startRiding(villager, true, false);
        }
        parts.removeIf(e -> e == null);
        BUBBLES.put(villager.getUUID(), new Bubble(parts, level.getGameTime() + 100));
    }

    private static Display.ItemDisplay icon(ServerLevel level, ItemStack stack, float x, boolean missing) {
        Display.ItemDisplay d = EntityTypes.ITEM_DISPLAY.create(level, EntitySpawnReason.TRIGGERED);
        if (d == null) return null;
        d.setItemStack(stack);
        d.setItemTransform(ItemDisplayContext.GUI);
        d.setBillboardConstraints(Display.BillboardConstraints.CENTER);
        float s = missing ? 0.3f : 0.22f;
        d.setTransformation(new Transformation(new Vector3f(x, 0.72f, 0.02f), null, new Vector3f(s, s, 0.02f), null));
        if (missing) d.setGlowColorOverride(0xFF4040);
        return d;
    }

    /** Removes expired thought bubbles. Called every server tick. */
    public static void tickBubbles(long gameTime) {
        if (BUBBLES.isEmpty()) return;
        Iterator<Bubble> it = BUBBLES.values().iterator();
        while (it.hasNext()) {
            Bubble b = it.next();
            boolean riderGone = b.parts().stream().anyMatch(e -> e.isRemoved() || e.getVehicle() == null);
            if (gameTime >= b.until() || riderGone) {
                b.parts().forEach(Entity::discard);
                it.remove();
            }
        }
    }

    public static void clearBubbles() {
        BUBBLES.values().forEach(b -> b.parts().forEach(Entity::discard));
        BUBBLES.clear();
    }

    // ---------------------------------------------------------------- golems

    /** In daylight, armorers walk to badly hurt golems and patch them up with iron while standing next to them. */
    private static void tendGolems(Villager villager, ServerLevel level) {
        if (!level.isBrightOutside() || villager.isSleeping() || villager.isBaby()) return;
        IronGolem best = null;
        double bestDist = Double.MAX_VALUE;
        for (IronGolem g : level.getEntitiesOfClass(IronGolem.class, villager.getBoundingBox().inflate(16), g -> g.isAlive() && g.getHealth() < g.getMaxHealth())) {
            double d = g.distanceToSqr(villager);
            if (d < bestDist) { bestDist = d; best = g; }
        }
        if (best == null) return;
        boolean adjacent = bestDist <= 3.5 * 3.5;
        if (adjacent) {
            best.heal(5f);
            villager.getLookControl().setLookAt(best);
            level.playSound(null, best.blockPosition(), SoundEvents.IRON_GOLEM_REPAIR, SoundSource.NEUTRAL, 1f, 1f);
            level.sendParticles(ParticleTypes.WAX_OFF, best.getX(), best.getY() + 1.4, best.getZ(), 6, 0.5, 0.6, 0.5, 0);
        } else if (best.getHealth() < best.getMaxHealth() * 0.5f) {
            villager.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(new EntityTracker(best, false), 0.6f, 2));
        }
    }
}
