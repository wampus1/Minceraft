package com.minceraft.age;

import com.minceraft.config.ModConfig;
import com.minceraft.config.ModConfig.Requirement;
import com.minceraft.data.MinceraftState;
import com.minceraft.registry.ModMenus;
import com.minceraft.statue.StatueMenu;
import com.minceraft.util.Msg;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * The statue's age page (client: {@code AgeScreen}): the current and next age, your share of the work, and one row
 * per requirement with its progress and a button to give from your inventory. No slots: what each requirement is
 * comes with the opening data, the delivered counts are synced as container data.
 */
public final class AgeMenu extends AbstractContainerMenu {
    public static final int BACK = 0, GIVE = 10, MAX_ROWS = 7;
    /** Container data: your share (per mille), then per row: delivered, yours, your limit. */
    public static final int D_SHARE = 0, D_ROW = 1, D_COUNT = 1 + 3 * MAX_ROWS;

    public record Row(ItemStack icon, int count, boolean adventure, int maxPerItem, Component accepts) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Row> CODEC = StreamCodec.composite(
                ItemStack.STREAM_CODEC, Row::icon, ByteBufCodecs.VAR_INT, Row::count, ByteBufCodecs.BOOL, Row::adventure,
                ByteBufCodecs.VAR_INT, Row::maxPerItem, ComponentSerialization.STREAM_CODEC, Row::accepts, Row::new);
    }

    /** Sent when the screen opens. {@code next} is empty in the final age. */
    public record Opening(BlockPos pos, Component current, Component next, int capPercent, int minSharePercent, List<Row> rows) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Opening> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Opening::pos, ComponentSerialization.STREAM_CODEC, Opening::current,
                ComponentSerialization.STREAM_CODEC, Opening::next, ByteBufCodecs.VAR_INT, Opening::capPercent,
                ByteBufCodecs.VAR_INT, Opening::minSharePercent, Row.CODEC.apply(ByteBufCodecs.list(MAX_ROWS)), Opening::rows,
                Opening::new);

        public boolean last() { return next.getString().isEmpty(); }
    }

    private final Opening opening;
    private final ContainerData data;
    private final ServerPlayer viewer; // null on the client

    /** Client side. */
    public AgeMenu(int id, Inventory inv, Opening opening) {
        this(id, opening, new SimpleContainerData(D_COUNT), null);
    }

    private AgeMenu(int id, Opening opening, ContainerData data, ServerPlayer viewer) {
        super(ModMenus.AGES, id);
        this.opening = opening;
        this.data = data;
        this.viewer = viewer;
        addDataSlots(data);
    }

    public Opening opening() { return opening; }
    public float share() { return data.get(D_SHARE) / 1000f; }
    public int delivered(int row) { return data.get(D_ROW + 3 * row); }
    public int yours(int row) { return data.get(D_ROW + 3 * row + 1); }
    public int limit(int row) { return data.get(D_ROW + 3 * row + 2); }

    public static void open(ServerPlayer player, BlockPos pos) {
        MinecraftServer server = player.level().getServer();
        Age age = AgeManager.current();
        List<Row> rows = new ArrayList<>();
        List<Requirement> reqs = AgeManager.requirements();
        for (int i = 0; i < reqs.size() && i < MAX_ROWS; i++) {
            Requirement r = reqs.get(i);
            Component accepts = r.tag != null && !r.tag.isEmpty() ? Msg.tr("age.req.tag", r.tag)
                    : r.items.size() > 1 ? Msg.tr("age.req.any_of", r.items.size()) : Component.empty();
            rows.add(new Row(new ItemStack(AgeManager.iconOf(r)), r.count, r.adventure, r.maxPerItem, accepts));
        }
        Opening opening = new Opening(pos.immutable(), AgeManager.name(age), age == Age.NETHERITE ? Component.empty() : AgeManager.name(age.next()),
                (int) Math.round(AgeManager.maxShare(server) * 100), (int) Math.round(ModConfig.get().ages.minShareForPayout * 100), rows);
        player.openMenu(new ExtendedMenuProvider<Opening>() {
            @Override public Opening getScreenOpeningData(ServerPlayer p) { return opening; }
            @Override public Component getDisplayName() { return Msg.tr("age.menu_title"); }
            @Override public AbstractContainerMenu createMenu(int id, Inventory inv, Player p) {
                return new AgeMenu(id, opening, live(player), player);
            }
        });
    }

    /** Data slots travel as shorts. */
    private static int clamp(long v) { return (int) Math.max(0, Math.min(Short.MAX_VALUE, v)); }

    private static ContainerData live(ServerPlayer p) {
        return new ContainerData() {
            @Override public int get(int i) {
                MinecraftServer server = p.level().getServer();
                String pid = p.getUUID().toString();
                if (i == D_SHARE) return clamp(Math.round(AgeManager.share(server, pid) * 1000));
                List<Requirement> reqs = AgeManager.requirements();
                int row = (i - D_ROW) / 3;
                if (row >= reqs.size()) return 0;
                Requirement r = reqs.get(row);
                var ages = MinceraftState.get(server).ages();
                return switch ((i - D_ROW) % 3) {
                    case 0 -> clamp(ages.totals.getOrDefault(r.id, 0));
                    case 1 -> clamp(ages.contributed(pid, r.id));
                    default -> clamp(Math.min(r.count, AgeManager.personalLimit(server, r)));
                };
            }
            @Override public void set(int i, int v) {}
            @Override public int getCount() { return D_COUNT; }
        };
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (viewer == null || player != viewer) return false;
        BlockPos pos = opening.pos();
        if (id == BACK) { StatueMenu.open(viewer, pos); return true; }
        int row = id - GIVE;
        List<Requirement> reqs = AgeManager.requirements();
        if (row < 0 || row >= reqs.size() || row >= MAX_ROWS) return false;
        Age before = AgeManager.current();
        int taken = AgeManager.contribute(viewer, reqs.get(row));
        if (taken > 0) {
            // the statue takes it in: a chime, and the heart flares
            viewer.level().playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.0f, 1.2f);
            viewer.level().playSound(null, pos, SoundEvents.VAULT_INSERT_ITEM, SoundSource.BLOCKS, 0.8f, 1.0f);
            viewer.level().sendParticles(ParticleTypes.ENCHANT, pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5,
                    20 + Math.min(40, taken), 0.4, 0.4, 0.4, 0.6);
            if (AgeManager.current() != before) viewer.closeContainer();
        } else {
            com.minceraft.util.Fx.deny(viewer, Vec3.atCenterOf(pos));
        }
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }

    @Override
    public boolean stillValid(Player player) {
        return player.distanceToSqr(Vec3.atCenterOf(opening.pos())) < 24 * 24;
    }
}
