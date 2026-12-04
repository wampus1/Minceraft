package com.minceraft.shrine;

import com.minceraft.boon.Boons;
import com.minceraft.config.ModConfig;
import com.minceraft.registry.ModBlocks;
import com.minceraft.registry.ModItems;
import com.minceraft.statue.Icons;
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
    public static final int SIZE = 27;
    public static final int INFO_SLOT = 8;
    public static final int MODIFIER_SLOT = 22;
    private static final Set<ShrineBlockEntity> LOADED = new HashSet<>();

    private final NonNullList<ItemStack> items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
    private int timer;
    /** True once it has granted a pick; it then keeps ticking (and its chunk loaded) until it runs dry. */
    private boolean primed;
    private boolean forced;

    public ShrineBlockEntity(BlockPos pos, BlockState state) { super(ModBlocks.SHRINE_ENTITY, pos, state); }

    public static boolean isShardSlot(int i) { return (i >= 0 && i < 8) || (i >= 9 && i < 17); }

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
        if (!working) return;
        List<ServerPlayer> eligible = new ArrayList<>();
        for (ServerPlayer p : sl.players()) if (serving(p, Boons.state(p).shrine) == this) eligible.add(p);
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
            for (int i = 0; i < SIZE; i++) {
                if (isShardSlot(i) || i == MODIFIER_SLOT) Block.popResource(sl, pos, items.get(i).copy());
            }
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
        out.putInt("timer", timer);
        out.putBoolean("primed", primed);
        out.putBoolean("forced", forced);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        items.clear();
        ContainerHelper.loadAllItems(in, items);
        timer = in.getIntOr("timer", 0);
        primed = in.getBooleanOr("primed", false);
        forced = in.getBooleanOr("forced", false);
    }

    // ---- Container: shard slots 0-7 and 9-16, modifier slot 22; the rest are display panes ----

    @Override
    public int getContainerSize() { return SIZE; }

    @Override
    public boolean isEmpty() {
        for (ItemStack s : items) if (!s.isEmpty()) return false;
        return true;
    }

    @Override
    public ItemStack getItem(int slot) {
        if (isShardSlot(slot) || slot == MODIFIER_SLOT) return items.get(slot);
        if (slot == INFO_SLOT) return info();
        if (slot == MODIFIER_SLOT - 1 || slot == MODIFIER_SLOT + 1) {
            return Icons.of(Items.STAINED_GLASS_PANE.pick(net.minecraft.world.item.DyeColor.YELLOW), Msg.tr("shrine.modifier").withStyle(ChatFormatting.GOLD),
                    Msg.tr("shrine.modifier.glowstone", ModConfig.get().shrine.glowstoneIntervalMinutes).withStyle(ChatFormatting.GRAY),
                    Msg.tr("shrine.modifier.redstone", ModConfig.get().shrine.redstoneIntervalMinutes).withStyle(ChatFormatting.GRAY),
                    Msg.tr("shrine.modifier.none", ModConfig.get().shrine.intervalMinutes).withStyle(ChatFormatting.GRAY));
        }
        return Icons.filler();
    }

    private ItemStack info() {
        ModConfig.Shrine c = ModConfig.get().shrine;
        int interval = intervalTicks();
        int left = Math.max(0, interval - timer) / 20;
        return Icons.of(shards() > 0 ? Items.ECHO_SHARD : Items.DYE.pick(net.minecraft.world.item.DyeColor.GRAY), Msg.tr("shrine.info", shards()).withStyle(ChatFormatting.AQUA),
                Msg.tr("shrine.info.interval", interval / 1200).withStyle(ChatFormatting.GRAY),
                Msg.tr("shrine.info.next", left / 60, String.format("%02d", left % 60)).withStyle(ChatFormatting.GRAY),
                Msg.tr("shrine.info.area", c.radius, c.depthBelow).withStyle(ChatFormatting.DARK_GRAY),
                Msg.tr("shrine.info.dry").withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override
    public ItemStack removeItem(int slot, int count) {
        if (!isShardSlot(slot) && slot != MODIFIER_SLOT) return ItemStack.EMPTY;
        ItemStack r = ContainerHelper.removeItem(items, slot, count);
        if (!r.isEmpty()) setChanged();
        return r;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        if (!isShardSlot(slot) && slot != MODIFIER_SLOT) return ItemStack.EMPTY;
        return ContainerHelper.takeItem(items, slot);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        if (!isShardSlot(slot) && slot != MODIFIER_SLOT) return;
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
