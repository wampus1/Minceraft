package com.minceraft.age;

import com.minceraft.config.ModConfig.Requirement;
import com.minceraft.data.MinceraftState;
import com.minceraft.statue.ButtonMenu;
import com.minceraft.statue.Icons;
import com.minceraft.statue.StatueMenu;
import com.minceraft.util.Msg;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/** The statue's age page: progress toward the next age and buttons to contribute. */
public final class AgeMenu extends ButtonMenu {
    private static final int INFO = 4, BACK = 22;
    private static final int[] SLOTS = {10, 11, 12, 13, 14, 15, 16};

    private final BlockPos statuePos;

    private AgeMenu(int id, Inventory inv, ServerPlayer viewer, BlockPos statuePos) {
        super(id, inv, viewer, 3);
        this.statuePos = statuePos;
        draw();
    }

    public static void open(ServerPlayer player, BlockPos pos) {
        player.openMenu(new SimpleMenuProvider((id, inv, p) -> new AgeMenu(id, inv, player, pos), Msg.tr("age.menu_title")));
    }

    @Override
    protected void draw() {
        for (int i = 0; i < buttons.getContainerSize(); i++) set(i, Icons.filler());
        MinecraftServer server = viewer.level().getServer();
        Age age = AgeManager.current();
        String pid = viewer.getUUID().toString();
        List<Requirement> reqs = AgeManager.requirements();

        List<Component> info = new ArrayList<>();
        if (age == Age.NETHERITE) {
            info.add(Msg.tr("age.final"));
        } else {
            info.add(Msg.tr("age.next", AgeManager.name(age.next())));
            info.add(Msg.tr("age.your_share", String.format("%.1f", AgeManager.share(server, pid) * 100),
                    String.format("%.0f", com.minceraft.config.ModConfig.get().ages.minShareForPayout * 100)));
            info.add(Msg.tr("age.cap", String.format("%.0f", AgeManager.maxShare(server) * 100)));
            if (reqs.isEmpty()) info.add(Msg.tr("age.undecided").withStyle(ChatFormatting.YELLOW));
        }
        set(INFO, Icons.of(Items.CLOCK, Msg.tr("age.current", AgeManager.name(age)).withStyle(ChatFormatting.GOLD), info.toArray(Component[]::new)));

        var data = MinceraftState.get(server).ages();
        for (int i = 0; i < reqs.size() && i < SLOTS.length; i++) {
            Requirement r = reqs.get(i);
            int total = data.totals.getOrDefault(r.id, 0);
            boolean done = total >= r.count;
            List<Component> lore = new ArrayList<>();
            lore.add(Msg.tr("age.req.progress", total, r.count).withStyle(done ? ChatFormatting.GREEN : ChatFormatting.WHITE));
            if (r.adventure) {
                lore.add(Msg.tr("age.req.adventure").withStyle(ChatFormatting.LIGHT_PURPLE));
            } else {
                lore.add(Msg.tr("age.req.yours", data.contributed(pid, r.id), Math.min(r.count, AgeManager.personalLimit(server, r))));
            }
            if (r.maxPerItem > 0) lore.add(Msg.tr("age.req.per_item", r.maxPerItem));
            if (r.tag != null && !r.tag.isEmpty()) lore.add(Msg.tr("age.req.tag", r.tag));
            else if (r.items.size() > 1) lore.add(Msg.tr("age.req.any_of", r.items.size()));
            if (!done) lore.add(Msg.tr("age.req.click").withStyle(ChatFormatting.YELLOW));
            ItemStack icon = Icons.of(done ? Items.DYE.pick(net.minecraft.world.item.DyeColor.LIME) : AgeManager.iconOf(r),
                    Component.translatable(AgeManager.iconOf(r).getDescriptionId()).withStyle(done ? ChatFormatting.GREEN : ChatFormatting.AQUA),
                    lore.toArray(Component[]::new));
            set(SLOTS[i], icon);
        }
        set(BACK, Icons.of(Items.ARROW, Msg.tr("statue.back")));
    }

    @Override
    protected void onButton(int slot, boolean right, boolean shift) {
        if (slot == BACK) {
            StatueMenu.open(viewer, statuePos);
            return;
        }
        List<Requirement> reqs = AgeManager.requirements();
        for (int i = 0; i < reqs.size() && i < SLOTS.length; i++) {
            if (SLOTS[i] != slot) continue;
            Requirement r = reqs.get(i);
            Age before = AgeManager.current();
            int taken = AgeManager.contribute(viewer, r);
            if (taken > 0) {
                // The statue takes it in: a chime, and the heart flares.
                viewer.level().playSound(null, statuePos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.0f, 1.2f);
                viewer.level().playSound(null, statuePos, SoundEvents.VAULT_INSERT_ITEM, SoundSource.BLOCKS, 0.8f, 1.0f);
                viewer.level().sendParticles(net.minecraft.core.particles.ParticleTypes.ENCHANT, statuePos.getX() + 0.5, statuePos.getY() + 0.6, statuePos.getZ() + 0.5,
                        20 + Math.min(40, taken), 0.4, 0.4, 0.4, 0.6);
                if (AgeManager.current() != before) viewer.closeContainer();
            } else {
                com.minceraft.util.Fx.deny(viewer, net.minecraft.world.phys.Vec3.atCenterOf(statuePos));
            }
            return;
        }
    }
}
