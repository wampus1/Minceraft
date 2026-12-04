package com.minceraft.villager;

import com.minceraft.age.Age;
import com.minceraft.age.AgeManager;
import com.minceraft.age.AgeRules;
import com.minceraft.util.Msg;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

/** Builds the trade list a player sees: locked trades show as sold out (grayed, red X) with an "Unlocks in" line. */
public final class TradeDisplay {
    private TradeDisplay() {}

    public static MerchantOffers forClient(MerchantOffers offers) {
        if (offers == null) return null;
        boolean any = false;
        for (MerchantOffer o : offers) if (AgeRules.isTradeLocked(o.getResult())) { any = true; break; }
        if (!any) return offers;
        MerchantOffers out = new MerchantOffers();
        for (MerchantOffer o : offers) {
            Age need = AgeRules.requiredAgeForTrade(o.getResult());
            if (need == null || AgeManager.current().atLeast(need)) { out.add(o); continue; }
            MerchantOffer copy = o.copy();
            copy.setToOutOfStock();
            ItemStack result = copy.getResult();
            ItemLore lore = result.getOrDefault(DataComponents.LORE, ItemLore.EMPTY);
            result.set(DataComponents.LORE, lore.withLineAdded(
                    Msg.tr("trade.locked", AgeManager.name(need)).withStyle(s -> s.withColor(ChatFormatting.RED).withItalic(false))));
            out.add(copy);
        }
        return out;
    }
}
