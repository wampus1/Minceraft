package com.minceraft.shrine;

import com.minceraft.boon.Boons;
import com.minceraft.config.ModConfig;
import com.minceraft.registry.ModBlocks;
import com.minceraft.registry.ModItems;
import com.minceraft.util.Msg;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Holds up to 16 Deep Shards and a modifier. While an eligible player is in its area (far below, out of the sky),
 * it burns one shard per interval and gives each of them a boon pick. When it's empty at the end of an interval
 * it runs dry and every boon bound to it fades. Its chunk stays loaded while it's working.
 */
public class ShrineBlockEntity extends BlockEntity implements Container {
    public static final int SHARD_SLOTS = 16, MODIFIER_SLOT = 16, SIZE = 17;
    /** Synced to the screen: seconds until the next boon, interval seconds, state, delvers below, area radius. */
    public static final int DATA_LEFT = 0, DATA_INTERVAL = 1, DATA_STATE = 2, DATA_DELVERS = 3, DATA_COUNT = 4;
    public static final int STATE_EMPTY = 0, STATE_WAITING = 1, STATE_BURNING = 2;
    private static final Set<ShrineBlockEntity> LOADED = new HashSet<>();

    private final NonNullList<ItemStack> items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
    private int timer;
    /** True once it has granted a pick; it then keeps ticking (and its chunk loaded) until it runs dry. */
    private boolean primed;
    private boolean forced;
    private int delvers;

    private final net.minecraft.world.inventory.ContainerData data = new net.minecraft.world.inventory.ContainerData() {
        @Override public int get(int i) {
            return switch (i) {
                case DATA_LEFT -> Math.max(0, intervalTicks() - timer) / 20;
                case DATA_INTERVAL -> intervalTicks() / 20;
                case DATA_STATE -> shards() == 0 ? STATE_EMPTY : delvers > 0 ? STATE_BURNING : STATE_WAITING;
                case DATA_DELVERS -> delvers;
                default -> 0;
            };
        }
        @Override public void set(int i, int v) {}
        @Override public int getCount() { return DATA_COUNT; }
    };

    public net.minecraft.world.inventory.ContainerData data() { return data; }

    public ShrineBlockEntity(BlockPos pos, BlockState state) { super(ModBlocks.SHRINE_ENTITY, pos, state); }

    public static boolean isShardSlot(int i) { return i >= 0 && i < SHARD_SLOTS; }

    public static Set<ShrineBlockEntity> loaded() { return LOADED; }

    public String key() { return worldPosition.getX() + "," + worldPosition.getY() + "," + worldPosition.getZ(); }

    public int shards() {
        int n = 0;
        for (int i = 0; i < SIZE; i++) if (isShardSlot(i)) n += items.get(i).getCount();
        return n;
    }

    public int intervalTicks() {
        ModConfig.Shrine c = ModConfig.get().shrine;
        ItemStack m = items.get(MODIFIER_SLOT);
        int min = m.is(Items.GLOWSTONE_DUST) || m.is(Items.GLOWSTONE) ? c.glowstoneIntervalMinutes
                : m.is(Items.REDSTONE) || m.is(Items.REDSTONE_BLOCK) ? c.redstoneIntervalMinutes : c.intervalMinutes;
        return Math.max(1, min) * 60 * 20;
    }

    public int timer() { return timer; }

    /** Whether {@code p} is in this shrine's area: same level, within the radius, deep enough and out of the sky. */
    public boolean inArea(Player p) {
        if (level == null || p.level() != level || p.isSpectator() || !p.isAlive()) return false;
        ModConfig.Shrine c = ModConfig.get().shrine;
        double dx = p.getX() - (worldPosition.getX() + 0.5), dz = p.getZ() - (worldPosition.getZ() + 0.5);
        if (dx * dx + dz * dz > (double) c.radius * c.radius) return false;
        if (p.getY() > worldPosition.getY() - c.depthBelow) return false;
        return !level.canSeeSky(p.blockPosition().above());
    }

    public double distSqr(Player p) {
        double dx = p.getX() - (worldPosition.getX() + 0.5), dz = p.getZ() - (worldPosition.getZ() + 0.5);
        return dx * dx + dz * dz;
    }

    public static ShrineBlockEntity byKey(String key) {
        if (key == null || key.isEmpty()) return null;
        for (ShrineBlockEntity s : LOADED) if (s.key().equals(key) && !s.isRemoved()) return s;
        return null;
    }

    /** The shrine that serves {@code p} now: their bound one, or (if unbound) the nearest fuelled one around them. */
    public static ShrineBlockEntity serving(ServerPlayer p, String bound) {
        if (!bound.isEmpty()) {
            ShrineBlockEntity s = byKey(bound);
            return s != null && s.inArea(p) ? s : null;
        }
        ShrineBlockEntity best = null;
        for (ShrineBlockEntity s : LOADED) {
            if (s.isRemoved() || s.shards() == 0 || !s.inArea(p)) continue;
            if (best == null || s.distSqr(p) < best.distSqr(p)) best = s;
        }
        return best;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, ShrineBlockEntity be) {
        if (!(level instanceof ServerLevel sl) || level.getGameTime() % 20 != Math.floorMod(pos.hashCode(), 20)) return;
        be.tick(sl, state);
    }

    private void tick(ServerLevel sl, BlockState state) {
        int shards = shards();
        boolean working = shards > 0 || primed;
        if (working != forced) setForced(sl, working);
        boolean lit = shards > 0;
        if (state.getValue(ShrineBlock.LIT) != lit) sl.setBlock(worldPosition, state.setValue(ShrineBlock.LIT, lit), Block.UPDATE_ALL);
        if (!working) { delvers = 0; return; }
        List<ServerPlayer> eligible = new ArrayList<>();
        for (ServerPlayer p : sl.players()) if (serving(p, Boons.state(p).shrine) == this) eligible.add(p);
        delvers = eligible.size();
        if (lit && sl.getRandom().nextInt(3) == 0) {
            sl.sendParticles(ParticleTypes.SCULK_SOUL, worldPosition.getX() + 0.5, worldPosition.getY() + 1.1, worldPosition.getZ() + 0.5, 1, 0.2, 0.1, 0.2, 0.01);
        }
        if (eligible.isEmpty()) return;
        timer += 20;
        setChanged();
        if (timer < intervalTicks()) return;
        timer = 0;
        if (shards == 0) {
            runDry(sl);
            return;
        }
        consumeShard();
        primed = true;
        sl.playSound(null, worldPosition, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 1f, 0.7f);
        sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, worldPosition.getX() + 0.5, worldPosition.getY() + 1.2, worldPosition.getZ() + 0.5, 20, 0.3, 0.4, 0.3, 0.02);
        for (ServerPlayer p : eligible) Boons.grantPick(p, this);
    }

    private void consumeShard() {
        for (int i = SIZE - 1; i >= 0; i--) {
            if (isShardSlot(i) && !items.get(i).isEmpty()) {
                items.get(i).shrink(1);
                setChanged();
                return;
            }
        }
    }

    private void runDry(ServerLevel sl) {
        primed = false;
        setChanged();
        sl.playSound(null, worldPosition, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 1f, 0.8f);
        Boons.shrineGone(sl.getServer(), key(), "boon.shrine_dry");
    }

    private void setForced(ServerLevel sl, boolean on) {
        sl.setChunkForced(worldPosition.getX() >> 4, worldPosition.getZ() >> 4, on);
        forced = on;
    }

    @Override
    public void setLevel(Level level) {
        super.setLevel(level);
        if (!level.isClientSide()) LOADED.add(this);
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        LOADED.remove(this);
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level instanceof ServerLevel sl) {
            for (ItemStack s : items) Block.popResource(sl, pos, s.copy());
            items.clear();
            if (forced) setForced(sl, false);
            Boons.shrineGone(sl.getServer(), key(), "boon.shrine_broken");
        }
        super.preRemoveSideEffects(pos, state);
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        ContainerHelper.saveAllItems(out, items);
        out.putInt("layout", 2);
        out.putInt("timer", timer);
        out.putBoolean("primed", primed);
        out.putBoolean("forced", forced);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        items.clear();
        if (in.getIntOr("layout", 1) >= 2) {
            ContainerHelper.loadAllItems(in, items);
        } else { // first version: a 27-slot chest with shards in 0-7 and 9-16, modifier in 22
            NonNullList<ItemStack> old = NonNullList.withSize(27, ItemStack.EMPTY);
            ContainerHelper.loadAllItems(in, old);
            for (int i = 0; i < 8; i++) items.set(i, old.get(i));
            for (int i = 0; i < 8; i++) items.set(8 + i, old.get(9 + i));
            items.set(MODIFIER_SLOT, old.get(22));
        }
        timer = in.getIntOr("timer", 0);
        primed = in.getBooleanOr("primed", false);
        forced = in.getBooleanOr("forced", false);
    }

    // ---- Container: shard slots 0-15, modifier slot 16 ----

    @Override
    public int getContainerSize() { return SIZE; }

    @Override
    public boolean isEmpty() {
        for (ItemStack s : items) if (!s.isEmpty()) return false;
        return true;
    }

    @Override
    public ItemStack getItem(int slot) { return slot >= 0 && slot < SIZE ? items.get(slot) : ItemStack.EMPTY; }

    @Override
    public ItemStack removeItem(int slot, int count) {
        ItemStack r = ContainerHelper.removeItem(items, slot, count);
        if (!r.isEmpty()) setChanged();
        return r;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        return ContainerHelper.takeItem(items, slot);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        if (slot < 0 || slot >= SIZE) return;
        items.set(slot, stack);
        setChanged();
    }

    @Override
    public int getMaxStackSize() { return 1; }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        if (isShardSlot(slot)) return stack.is(ModItems.DEEP_SHARD);
        if (slot == MODIFIER_SLOT) return stack.is(Items.GLOWSTONE_DUST) || stack.is(Items.REDSTONE);
        return false;
    }

    @Override
    public boolean stillValid(Player player) { return Container.stillValidBlockEntity(this, player); }

    @Override
    public void clearContent() { items.clear(); setChanged(); }
}
