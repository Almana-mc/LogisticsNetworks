package me.almana.logisticsnetworks.item;

import me.almana.logisticsnetworks.component.RecipeCardData;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

public class RecipeCardItem extends Item {

    public RecipeCardItem(Properties properties) {
        super(properties);
    }

    public static boolean is(ItemStack stack) {
        return stack.getItem() instanceof RecipeCardItem;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        RecipeCardData data = RecipeCardData.of(stack);
        if (!data.ingredients().isEmpty()) {
            data.output().ifPresent(output -> lines.add(Component.translatable(
                    "tooltip.logisticsnetworks.recipe_card.output", output.toStack().getHoverName())
                    .withStyle(ChatFormatting.GOLD)));
            for (RecipeCardData.Ingredient ingredient : data.ingredients()) {
                MutableComponent line = Component.literal(ingredient.amountText() + " ").append(ingredient.label());
                ingredient.settingLabels().forEach(label -> line.append(" · ").append(label));
                lines.add(line.withStyle(ChatFormatting.GRAY));
            }
            lines.add(Component.translatable(data.blocking()
                    ? "tooltip.logisticsnetworks.recipe_card.blocking_on"
                    : "tooltip.logisticsnetworks.recipe_card.blocking_off").withStyle(ChatFormatting.DARK_GRAY));
        }
        lines.add(Component.translatable("tooltip.logisticsnetworks.recipe_card.unused")
                .withStyle(ChatFormatting.GRAY));
    }
}
