package com.minceraft.survival;

import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

import java.util.function.Consumer;

/** Fully repairs one item of its tier in an anvil. */
public class RepairKitItem extends Item {
    public final Durability.Tier tier;

    public RepairKitItem(Durability.Tier tier, Properties props) {
        super(props);
        this.tier = tier;
    }
}
