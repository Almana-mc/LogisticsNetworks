package me.almana.logisticsnetworks.logic;

import me.almana.logisticsnetworks.component.GeneralFilterEntry;
import me.almana.logisticsnetworks.component.NbtCriterion;
import me.almana.logisticsnetworks.component.RecipeCardData;
import me.almana.logisticsnetworks.data.FilterMode;
import me.almana.logisticsnetworks.data.FlowResource;
import me.almana.logisticsnetworks.data.NetworkProblem.Mark;
import me.almana.logisticsnetworks.filter.CandidateComponents;
import me.almana.logisticsnetworks.filter.FilterItemData;
import me.almana.logisticsnetworks.filter.FilterTargetType;
import me.almana.logisticsnetworks.filter.ModFilterData;
import me.almana.logisticsnetworks.filter.NameFilterData;
import me.almana.logisticsnetworks.item.RecipeCardItem;
import me.almana.logisticsnetworks.logic.StorageContents.Held;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

final class FilterReason {
    private static final int NAMES = 4;

    private FilterReason() {
    }

    static MutableComponent explain(ItemStack[] filters, FilterMode mode, List<Held> held,
            HolderLookup.Provider provider) {
        MutableComponent rule = rule(filters, mode, held, provider);
        return rule != null ? rule
                : text("no_match", Mark.NAME.on(join(wanted(filters))),
                        Mark.NAME.on(join(held.stream().map(Held::name).toList())));
    }

    // Null means plain mismatch
    @Nullable
    static MutableComponent rule(ItemStack[] filters, FilterMode mode, List<Held> held,
            HolderLookup.Provider provider) {
        for (int slot = 0; slot < filters.length; slot++) {
            for (Held sample : held) {
                String broken = brokenRule(filters[slot], sample, provider);
                if (broken == null) continue;
                Component name = Mark.NAME.on(sample.name());
                return broken.equals("slots") ? text(broken, slot + 1, name)
                        : text("rule", slot + 1, Mark.BAD.on(text(broken)), name);
            }
        }
        Held first = held.getFirst();
        Component name = Mark.NAME.on(first.name());
        if (mode == FilterMode.MATCH_ALL && passes(filters, first, provider)) {
            return text("match_all", Mark.BAD.on(setting("nbt.match_all")), name,
                    Mark.GOOD.on(setting("nbt.match_any")));
        }
        for (int slot = 0; slot < filters.length; slot++) {
            if (blacklists(filters[slot]) && !passes(new ItemStack[] { filters[slot] }, first, provider)) {
                return text("blacklist", slot + 1, Mark.BAD.on(setting("mode.blacklist")), name,
                        Mark.GOOD.on(setting("mode.whitelist")));
            }
        }
        for (int slot = 0; slot < filters.length && first.resource() instanceof FlowResource.Item; slot++) {
            String tag = blacklists(filters[slot]) ? null : emptyTag(filters[slot]);
            if (tag != null) return text("empty_tag", slot + 1, Mark.TAG.on("#" + tag));
        }
        return null;
    }

    static MutableComponent text(String key, Object... args) {
        return Component.translatable("gui.logisticsnetworks.debug.filter." + key, args);
    }

    private static Component setting(String key) {
        return Component.translatable("gui.logisticsnetworks.filter." + key);
    }

    static Component join(List<Component> names) {
        Set<String> seen = new LinkedHashSet<>();
        List<Component> shown = new ArrayList<>();
        for (Component name : names) {
            if (seen.add(name.getString()) && shown.size() < NAMES) shown.add(name);
        }
        if (seen.size() > NAMES) shown.add(Component.literal("+" + (seen.size() - NAMES)));
        return ComponentUtils.formatList(shown, Component.literal(", "));
    }

    private static boolean passes(ItemStack[] filters, Held held, HolderLookup.Provider provider) {
        return held.passes(filters, FilterMode.MATCH_ANY, provider, null, held.slot());
    }

    private static boolean blacklists(ItemStack filter) {
        return FilterItemData.isBlacklist(filter) || ModFilterData.isBlacklist(filter)
                || NameFilterData.isBlacklist(filter);
    }

    // Right item, wrong extra rule
    @Nullable
    private static String brokenRule(ItemStack filter, Held held, HolderLookup.Provider provider) {
        if (!FilterItemData.isFilterItem(filter) || FilterItemData.isBlacklist(filter)
                || passes(new ItemStack[] { filter }, held, provider)) {
            return null;
        }
        return switch (held.resource()) {
            case FlowResource.Item item -> itemRule(filter, item.stack(), held, provider);
            case FlowResource.Fluid fluid -> targetsFluid(filter, fluid.stack()) ? "nbt" : null;
            case null, default -> null;
        };
    }

    @Nullable
    private static String itemRule(ItemStack filter, ItemStack stack, Held held, HolderLookup.Provider provider) {
        if (held.passes(new ItemStack[] { filter }, FilterMode.MATCH_ANY, provider, null, -1)) return "slots";
        CandidateComponents components = new CandidateComponents(stack, provider);
        for (int slot = 0; slot < FilterItemData.getCapacity(filter); slot++) {
            String rule = targets(filter, slot, stack) ? entryRule(filter, slot, stack, components) : null;
            if (rule != null) return rule;
        }
        return null;
    }

    private static boolean targets(ItemStack filter, int slot, ItemStack stack) {
        if (isRecipeEntry(filter, slot)) return false;
        String tag = FilterItemData.getEntryTag(filter, slot);
        if (tag == null) {
            return FilterItemData.isNbtOnlySlot(filter, slot)
                    || FilterItemData.getEntry(filter, slot).is(stack.getItem());
        }
        return FilterItemData.getEntryKind(filter, slot) == FilterTargetType.ITEMS
                && stack.getTags().anyMatch(key -> key.location().toString().equals(tag));
    }

    private static boolean targetsFluid(ItemStack filter, FluidStack stack) {
        for (int slot = 0; slot < FilterItemData.getCapacity(filter); slot++) {
            if (isRecipeEntry(filter, slot)) continue;
            String tag = FilterItemData.getEntryTag(filter, slot);
            if (tag == null ? FilterItemData.isNbtOnlySlot(filter, slot)
                    || FilterItemData.getFluidEntry(filter, slot).is(stack.getFluid())
                    : FilterItemData.getEntryKind(filter, slot) == FilterTargetType.FLUIDS
                            && stack.getTags().anyMatch(key -> key.location().toString().equals(tag))) {
                return true;
            }
        }
        return false;
    }

    // Engine skips these entries
    private static boolean isRecipeEntry(ItemStack filter, int slot) {
        ItemStack entry = FilterItemData.getEntry(filter, slot);
        return RecipeCardData.isRecipe(entry) || entry.getItem() instanceof RecipeCardItem;
    }

    @Nullable
    private static String entryRule(ItemStack filter, int slot, ItemStack stack, CandidateComponents components) {
        // Strict ignores every rule
        if (FilterItemData.getEntryTag(filter, slot) == null && FilterItemData.isEntryNbtStrict(filter, slot)) {
            return ItemStack.isSameItemSameComponents(FilterItemData.getEntry(filter, slot), stack) ? null : "nbt";
        }
        List<NbtCriterion> rules = FilterItemData.getSlotNbtRules(filter, slot).stream()
                .filter(rule -> !rule.path().isEmpty())
                .toList();
        boolean anyOf = FilterItemData.isSlotNbtMatchAny(filter, slot) && rules.size() > 1;
        for (NbtCriterion rule : rules) {
            boolean durability = rule.path().equals(GeneralFilterEntry.DURABILITY_PATH);
            if (durability && !stack.isDamageableItem() || rule.matches(components.resolve(rule.path()))) continue;
            if (anyOf) return "nbt";
            if (durability) return "durability";
            return rule.path().equals(GeneralFilterEntry.ENCHANTED_PATH) ? "enchanted" : "nbt";
        }
        return rules.isEmpty() && FilterItemData.getEntryNbtRaw(filter, slot) != null ? "nbt" : null;
    }

    @Nullable
    private static String emptyTag(ItemStack filter) {
        if (!FilterItemData.isFilterItem(filter)) return null;
        for (int slot = 0; slot < FilterItemData.getCapacity(filter); slot++) {
            String tag = FilterItemData.getEntryTag(filter, slot);
            if (tag == null || FilterItemData.getEntryKind(filter, slot) != FilterTargetType.ITEMS) continue;
            ResourceLocation id = ResourceLocation.tryParse(tag);
            if (id == null || BuiltInRegistries.ITEM.getTag(TagKey.create(Registries.ITEM, id))
                    .filter(items -> items.size() > 0).isEmpty()) {
                return tag;
            }
        }
        return null;
    }

    private static List<Component> wanted(ItemStack[] filters) {
        List<Component> names = new ArrayList<>();
        for (ItemStack filter : filters) {
            ModFilterData.getModFilters(filter).forEach(mod -> names.add(Mark.TAG.on("@" + mod)));
            String expression = NameFilterData.getNameFilter(filter);
            if (!expression.isEmpty()) names.add(Component.literal("\"" + expression + "\""));
            if (!FilterItemData.isFilterItem(filter)) continue;
            for (int slot = 0; slot < FilterItemData.getCapacity(filter); slot++) {
                Component name = entryName(filter, slot);
                if (name != null) names.add(name);
            }
        }
        return names;
    }

    @Nullable
    private static Component entryName(ItemStack filter, int slot) {
        if (isRecipeEntry(filter, slot)) return null;
        String tag = FilterItemData.getEntryTag(filter, slot);
        if (tag != null) return Mark.TAG.on("#" + tag);
        ItemStack item = FilterItemData.getEntry(filter, slot);
        if (!item.isEmpty()) return item.getHoverName();
        var fluid = FilterItemData.getFluidEntry(filter, slot);
        if (!fluid.isEmpty()) return fluid.getHoverName();
        String chemical = FilterItemData.getChemicalEntry(filter, slot);
        if (chemical != null) return Component.literal(chemical);
        return FilterItemData.isNbtOnlySlot(filter, slot) ? text("nbt") : null;
    }
}
