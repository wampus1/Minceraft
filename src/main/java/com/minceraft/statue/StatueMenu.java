package com.minceraft.statue;

import com.minceraft.config.ModConfig;
import com.minceraft.data.MinceraftState;
import com.minceraft.data.PlayerRecord;
import com.minceraft.hearts.HeartManager;
import com.minceraft.hearts.HeartTokenItem;
import com.minceraft.hearts.HeartTransfers;
import com.minceraft.registry.ModItems;
import com.minceraft.util.Msg;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;

import java.util.ArrayList;
import java.util.List;

/** The statue's menu: a main page and a page for choosing who to give hearts to. */
public final class StatueMenu extends ButtonMenu {
    private enum Page { MAIN, TRANSFER }

    private static final int INFO = 4, GIFT = 10, TRANSFER = 12, AGE = 14, CLAIM = 16, BACK = 22;

    private final BlockPos statuePos;
    private Page page = Page.MAIN;
    private final List<ServerPlayer> nearby = new ArrayList<>();

    private StatueMenu(int id, Inventory inv, ServerPlayer viewer, BlockPos statuePos) {
        super(id, inv, viewer, 3);
        this.statuePos = statuePos;
        draw();
    }

    public static void open(ServerPlayer player, BlockPos pos) {
        player.openMenu(new SimpleMenuProvider((id, inv, p) -> new StatueMenu(id, inv, player, pos), Msg.tr("statue.title")));
    }

    private MinceraftState state() { return MinceraftState.get(viewer.level().getServer()); }

    @Override
    protected void draw() {
        for (int i = 0; i < buttons.getContainerSize(); i++) set(i, Icons.filler());
        if (page == Page.MAIN) drawMain(); else drawTransfer();
    }

    private void drawMain() {
        ModConfig.Hearts cfg = ModConfig.get().hearts;
        PlayerRecord r = state().player(viewer);
        set(INFO, Icons.of(Items.BOOK, Msg.tr("statue.info").withStyle(ChatFormatting.GOLD),
                Msg.tr("statue.info.hearts", r.maxHearts, cfg.maxHearts),
                Msg.tr("statue.info.floor", cfg.minHearts)));

        if (r.giftReady()) {
            set(GIFT, Icons.of(ModItems.HEART_TOKEN, Msg.tr("statue.gift").withStyle(ChatFormatting.RED),
                    Msg.tr("statue.gift.desc", cfg.giftHearts), Msg.tr("statue.gift.ready").withStyle(ChatFormatting.GREEN)));
        } else {
            set(GIFT, Icons.of(Items.DYE.pick(net.minecraft.world.item.DyeColor.GRAY), Msg.tr("statue.gift").withStyle(ChatFormatting.DARK_GRAY),
                    Msg.tr("statue.gift.desc", cfg.giftHearts), Msg.tr("statue.gift.wait", r.giftDaysRemaining()).withStyle(ChatFormatting.YELLOW),
                    Msg.tr("statue.gift.active_day", cfg.activeDayMinutes)));
        }
        set(TRANSFER, Icons.of(Items.DYE.pick(net.minecraft.world.item.DyeColor.RED), Msg.tr("statue.transfer").withStyle(ChatFormatting.LIGHT_PURPLE),
                Msg.tr("statue.transfer.desc")));
        set(AGE, Icons.of(Items.CLOCK, Msg.tr("statue.age").withStyle(ChatFormatting.AQUA),
                Msg.tr("age.current", com.minceraft.age.AgeManager.name(com.minceraft.age.AgeManager.current())), Msg.tr("statue.age.desc")));
        int claims = state().claims(viewer.getUUID()).size();
        set(CLAIM, Icons.of(claims > 0 ? Items.CHEST : Items.BARREL, Msg.tr("statue.claim").withStyle(ChatFormatting.YELLOW),
                Msg.tr("statue.claim.count", claims)));
    }

    private void drawTransfer() {
        nearby.clear();
        int radius = ModConfig.get().hearts.transferRadius;
        for (ServerPlayer p : viewer.level().getServer().getPlayerList().getPlayers()) {
            if (p != viewer && p.level() == viewer.level() && p.blockPosition().closerThan(statuePos, radius) && nearby.size() < 18) nearby.add(p);
        }
        if (nearby.isEmpty()) {
            set(13, Icons.of(Items.BARRIER, Msg.tr("statue.transfer.nobody").withStyle(ChatFormatting.RED), Msg.tr("statue.transfer.nobody.desc", radius)));
        }
        for (int i = 0; i < nearby.size(); i++) {
            ServerPlayer p = nearby.get(i);
            ItemStack head = Icons.of(Items.PLAYER_HEAD, p.getDisplayName().copy().withStyle(ChatFormatting.YELLOW),
                    Msg.tr("statue.transfer.hearts", HeartManager.hearts(p)),
                    Msg.tr("statue.transfer.left"), Msg.tr("statue.transfer.right"));
            head.set(DataComponents.PROFILE, ResolvableProfile.createResolved(p.getGameProfile()));
            set(i, head);
        }
        set(BACK + 4, Icons.of(Items.ARROW, Msg.tr("statue.back")));
    }

    @Override
    protected void onButton(int slot, boolean right, boolean shift) {
        if (page == Page.MAIN) {
            switch (slot) {
                case GIFT -> makeGift();
                case TRANSFER -> { page = Page.TRANSFER; click(); }
                case CLAIM -> claim();
                case AGE -> com.minceraft.age.AgeMenu.open(viewer, statuePos);
                default -> {}
            }
        } else {
            if (slot == BACK + 4) { page = Page.MAIN; click(); return; }
            if (slot < nearby.size()) {
                ServerPlayer target = nearby.get(slot);
                if (target.isRemoved()) return;
                HeartTransfers.offer(viewer, target, right ? 2 : 1);
                viewer.closeContainer();
            }
        }
    }

    private void click() {
        viewer.level().playSound(null, viewer.blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.4f, 1.0f);
    }

    private void makeGift() {
        PlayerRecord r = state().player(viewer);
        if (!r.giftReady()) {
            // Not yet: the heart stays dim and the statue refuses.
            com.minceraft.util.Fx.deny(viewer, net.minecraft.world.phys.Vec3.atCenterOf(statuePos));
            return;
        }
        r.giftSerial++;
        r.activeDaysSinceGift = 0;
        state().setDirty();
        Msg.give(viewer, HeartTokenItem.create(viewer, r.giftSerial));
        viewer.level().playSound(null, statuePos, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 1.0f, 1.0f);
        viewer.level().playSound(null, statuePos, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 0.6f, 1.6f);
        viewer.level().sendParticles(net.minecraft.core.particles.ParticleTypes.HEART, statuePos.getX() + 0.5, statuePos.getY() + 0.8, statuePos.getZ() + 0.5, 8, 0.3, 0.3, 0.3, 0.05);
    }

    private void claim() {
        List<ItemStack> items = state().takeClaims(viewer.getUUID());
        if (items.isEmpty()) { com.minceraft.util.Fx.deny(viewer, net.minecraft.world.phys.Vec3.atCenterOf(statuePos)); return; }
        for (ItemStack s : items) Msg.give(viewer, s);
        com.minceraft.util.Fx.delivered(viewer, items.size());
        viewer.level().playSound(null, statuePos, SoundEvents.VAULT_EJECT_ITEM, SoundSource.BLOCKS, 0.8f, 1.0f);
    }

    /** Used by Component-only callers that want the menu title. */
    public static Component title() { return Msg.tr("statue.title"); }
}
