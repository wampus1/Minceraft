package com.minceraft.util;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Small helpers for chat messages and giving items. */
public final class Msg {
    private Msg() {}

    public static MutableComponent tr(String key, Object... args) {
        return Component.translatable("minceraft." + key, args);
    }

    public static void info(ServerPlayer p, String key, Object... args) {
        p.sendSystemMessage(tr(key, args).withStyle(ChatFormatting.GRAY));
    }

    public static void good(ServerPlayer p, String key, Object... args) {
        p.sendSystemMessage(tr(key, args).withStyle(ChatFormatting.GREEN));
    }

    public static void bad(ServerPlayer p, String key, Object... args) {
        p.sendSystemMessage(tr(key, args).withStyle(ChatFormatting.RED));
    }

    public static MutableComponent button(String key, String command, ChatFormatting color) {
        return tr(key).withStyle(Style.EMPTY.withColor(color).withBold(true)
                .withClickEvent(new ClickEvent.RunCommand(command))
                .withHoverEvent(new HoverEvent.ShowText(Component.literal(command))));
    }

    /** Puts a stack in the player's inventory, dropping whatever doesn't fit at their feet. */
    public static void give(ServerPlayer p, ItemStack stack) {
        ItemStack copy = stack.copy();
        if (!p.getInventory().add(copy) && !copy.isEmpty()) {
            p.drop(copy, false, net.minecraft.util.Prediction.SERVER_ONLY);
        }
    }
}
