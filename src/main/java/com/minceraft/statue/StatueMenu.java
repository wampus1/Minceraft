package com.minceraft.statue;

import com.minceraft.config.ModConfig;
import com.minceraft.data.MinceraftState;
import com.minceraft.data.PlayerRecord;
import com.minceraft.hearts.HeartManager;
import com.minceraft.hearts.HeartTokenItem;
import com.minceraft.hearts.HeartTransfers;
import com.minceraft.registry.ModMenus;
import com.minceraft.util.Msg;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * The statue's own screen (client: {@code StatueScreen}): your hearts, the heart gift, the players you can give
 * hearts to, and the way to the ages and your waiting items. No slots; buttons are menu-button clicks.
 * The static parts come with the opening data, the live numbers are synced as container data.
 */
public final class StatueMenu extends AbstractContainerMenu {
    public static final int GIFT = 0, CLAIM = 1, AGES = 2, GIVE_ONE = 100, GIVE_TWO = 200, MAX_NEARBY = 3;
    /** Container data: max hearts, gift ready (0/1), active days until the gift, waiting claims. */
    public static final int D_HEARTS = 0, D_READY = 1, D_DAYS = 2, D_CLAIMS = 3, D_COUNT = 4;

    public record Nearby(String name, int hearts, ResolvableProfile profile) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Nearby> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Nearby::name, ByteBufCodecs.VAR_INT, Nearby::hearts,
                ResolvableProfile.STREAM_CODEC, Nearby::profile, Nearby::new);
    }

    /** Sent when the screen opens. */
    public record Opening(BlockPos pos, int cap, int floor, int giftHearts, int giftDays, int activeDayMinutes, int radius,
                          Component age, List<Nearby> nearby) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Opening> CODEC = new StreamCodec<>() {
            @Override
            public Opening decode(RegistryFriendlyByteBuf buf) {
                return new Opening(buf.readBlockPos(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                        buf.readVarInt(), buf.readVarInt(), ComponentSerialization.STREAM_CODEC.decode(buf),
                        Nearby.CODEC.apply(ByteBufCodecs.list(MAX_NEARBY)).decode(buf));
            }

            @Override
            public void encode(RegistryFriendlyByteBuf buf, Opening o) {
                buf.writeBlockPos(o.pos); buf.writeVarInt(o.cap); buf.writeVarInt(o.floor); buf.writeVarInt(o.giftHearts);
                buf.writeVarInt(o.giftDays); buf.writeVarInt(o.activeDayMinutes); buf.writeVarInt(o.radius);
                ComponentSerialization.STREAM_CODEC.encode(buf, o.age);
                Nearby.CODEC.apply(ByteBufCodecs.list(MAX_NEARBY)).encode(buf, o.nearby);
            }
        };
    }

    private final Opening opening;
    private final ContainerData data;
    private final ServerPlayer viewer;               // null on the client
    private final List<ServerPlayer> targets;         // server: the players behind opening.nearby

    /** Client side. */
    public StatueMenu(int id, Inventory inv, Opening opening) {
        this(id, opening, new SimpleContainerData(D_COUNT), null, List.of());
    }

    private StatueMenu(int id, Opening opening, ContainerData data, ServerPlayer viewer, List<ServerPlayer> targets) {
        super(ModMenus.STATUE, id);
        this.opening = opening;
        this.data = data;
        this.viewer = viewer;
        this.targets = targets;
        addDataSlots(data);
    }

    public Opening opening() { return opening; }
    public int hearts() { return data.get(D_HEARTS); }
    public boolean giftReady() { return data.get(D_READY) != 0; }
    public int giftDaysLeft() { return data.get(D_DAYS); }
    public int claims() { return data.get(D_CLAIMS); }

    public static void open(ServerPlayer player, BlockPos pos) {
        ModConfig.Hearts cfg = ModConfig.get().hearts;
        List<ServerPlayer> targets = new ArrayList<>();
        List<Nearby> nearby = new ArrayList<>();
        for (ServerPlayer p : player.level().getServer().getPlayerList().getPlayers()) {
            if (p == player || p.level() != player.level() || !p.blockPosition().closerThan(pos, cfg.transferRadius) || nearby.size() >= MAX_NEARBY) continue;
            targets.add(p);
            nearby.add(new Nearby(p.getGameProfile().name(), HeartManager.hearts(p), ResolvableProfile.createResolved(p.getGameProfile())));
        }
        Opening opening = new Opening(pos.immutable(), Math.max(cfg.maxHearts, state(player).player(player).maxHearts), cfg.minHearts,
                cfg.giftHearts, cfg.giftCooldownActiveDays, cfg.activeDayMinutes, cfg.transferRadius,
                com.minceraft.age.AgeManager.name(com.minceraft.age.AgeManager.current()), nearby);
        player.openMenu(new ExtendedMenuProvider<Opening>() {
            @Override public Opening getScreenOpeningData(ServerPlayer p) { return opening; }
            @Override public Component getDisplayName() { return Msg.tr("statue.title"); }
            @Override public AbstractContainerMenu createMenu(int id, Inventory inv, Player p) {
                return new StatueMenu(id, opening, live(player), player, targets);
            }
        });
    }

    private static MinceraftState state(ServerPlayer p) { return MinceraftState.get(p.level().getServer()); }

    /** The numbers that change while the screen is open, read fresh each time the menu syncs. */
    private static ContainerData live(ServerPlayer p) {
        return new ContainerData() {
            @Override public int get(int i) {
                PlayerRecord r = state(p).player(p);
                return switch (i) {
                    case D_HEARTS -> r.maxHearts;
                    case D_READY -> r.giftReady() ? 1 : 0;
                    case D_DAYS -> r.giftDaysRemaining();
                    case D_CLAIMS -> state(p).claims(p.getUUID()).size();
                    default -> 0;
                };
            }
            @Override public void set(int i, int v) {}
            @Override public int getCount() { return D_COUNT; }
        };
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (viewer == null || player != viewer) return false;
        switch (id) {
            case GIFT -> makeGift();
            case CLAIM -> claim();
            case AGES -> com.minceraft.age.AgeMenu.open(viewer, opening.pos);
            default -> {
                int i = id % 100, n = id / 100;
                if ((n != 1 && n != 2) || i >= targets.size()) return false;
                ServerPlayer target = targets.get(i);
                if (target.isRemoved()) { com.minceraft.util.Fx.deny(viewer); return true; }
                HeartTransfers.offer(viewer, target, n);
                viewer.closeContainer();
            }
        }
        return true;
    }

    private void makeGift() {
        PlayerRecord r = state(viewer).player(viewer);
        if (!r.giftReady()) { com.minceraft.util.Fx.deny(viewer, Vec3.atCenterOf(opening.pos)); return; }
        r.giftSerial++;
        r.activeDaysSinceGift = 0;
        state(viewer).setDirty();
        Msg.give(viewer, HeartTokenItem.create(viewer, r.giftSerial));
        viewer.level().playSound(null, opening.pos, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 1.0f, 1.0f);
        viewer.level().playSound(null, opening.pos, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 0.6f, 1.6f);
        viewer.level().sendParticles(net.minecraft.core.particles.ParticleTypes.HEART, opening.pos.getX() + 0.5, opening.pos.getY() + 0.8,
                opening.pos.getZ() + 0.5, 8, 0.3, 0.3, 0.3, 0.05);
    }

    private void claim() {
        List<ItemStack> items = state(viewer).takeClaims(viewer.getUUID());
        if (items.isEmpty()) { com.minceraft.util.Fx.deny(viewer, Vec3.atCenterOf(opening.pos)); return; }
        for (ItemStack s : items) Msg.give(viewer, s);
        com.minceraft.util.Fx.delivered(viewer, items.size());
        viewer.level().playSound(null, opening.pos, SoundEvents.VAULT_EJECT_ITEM, SoundSource.BLOCKS, 0.8f, 1.0f);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }

    @Override
    public boolean stillValid(Player player) {
        return player.distanceToSqr(Vec3.atCenterOf(opening.pos)) < 24 * 24;
    }
}
