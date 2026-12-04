package com.minceraft.statue;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.List;

/** Builds named, described item stacks used as menu buttons. */
public final class Icons {
    private Icons() {}

    public static ItemStack of(Item item, Component name, Component... lore) {
        ItemStack s = new ItemStack(item);
        s.set(DataComponents.CUSTOM_NAME, name.copy().withStyle(st -> st.withItalic(false)));
        if (lore.length > 0) {
            List<Component> lines = new ArrayList<>();
            for (Component c : lore) lines.add(c.copy().withStyle(st -> st.withItalic(false).withColor(st.getColor() == null ? net.minecraft.network.chat.TextColor.fromLegacyFormat(ChatFormatting.GRAY) : st.getColor())));
            s.set(DataComponents.LORE, new ItemLore(lines));
        }
        return s;
    }

    public static ItemStack filler() {
        return of(Items.STAINED_GLASS_PANE.pick(net.minecraft.world.item.DyeColor.GRAY), Component.literal(" "));
    }
}
