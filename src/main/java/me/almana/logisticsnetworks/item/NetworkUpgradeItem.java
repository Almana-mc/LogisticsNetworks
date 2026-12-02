package me.almana.logisticsnetworks.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

public class NetworkUpgradeItem extends Item {

    public NetworkUpgradeItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.logisticsnetworks.upgrade.network")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.logisticsnetworks.upgrade.network.warning")
                .withStyle(ChatFormatting.RED));
    }
}
