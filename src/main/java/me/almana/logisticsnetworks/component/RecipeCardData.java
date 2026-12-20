package me.almana.logisticsnetworks.component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import me.almana.logisticsnetworks.data.ChannelType;
import me.almana.logisticsnetworks.data.IoSide;
import me.almana.logisticsnetworks.filter.FilterItemData;
import me.almana.logisticsnetworks.filter.SlotExpressionUtil;
import me.almana.logisticsnetworks.integration.mekanism.MekanismCompat;
import me.almana.logisticsnetworks.item.RecipeCardItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

public record RecipeCardData(List<Ingredient> ingredients, Optional<StackSnapshot> output, boolean blocking) {

    public static final int MAX_INGREDIENTS = 12;
    public static final int MAX_COUNT = 4096;
    public static final int MAX_AMOUNT = 1_000_000;
    public static final RecipeCardData EMPTY = new RecipeCardData(List.of(), Optional.empty(), false);

    public static final Codec<RecipeCardData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Ingredient.CODEC.listOf(0, MAX_INGREDIENTS).optionalFieldOf("ingredients", List.of())
                    .forGetter(RecipeCardData::ingredients),
            StackSnapshot.CODEC.optionalFieldOf("output").forGetter(RecipeCardData::output),
            Codec.BOOL.optionalFieldOf("blocking", false).forGetter(RecipeCardData::blocking)
    ).apply(instance, RecipeCardData::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, RecipeCardData> STREAM_CODEC =
            ByteBufCodecs.fromCodecWithRegistries(CODEC);

    public enum Kind {
        ITEM(ChannelType.ITEM),
        FLUID(ChannelType.FLUID),
        CHEMICAL(ChannelType.CHEMICAL);

        public final ChannelType channel;

        Kind(ChannelType channel) {
            this.channel = channel;
        }
    }

    public RecipeCardData {
        ingredients = List.copyOf(ingredients);
    }

    public static RecipeCardData of(ItemStack stack) {
        return stack.getOrDefault(LogisticsDataComponents.RECIPE_CARD.get(), EMPTY);
    }

    public static boolean isRecipe(ItemStack stack) {
        return stack.has(LogisticsDataComponents.RECIPE_CARD.get()) && !(stack.getItem() instanceof RecipeCardItem);
    }

    // Patch lookup, no stack copy
    public static boolean isRecipe(@Nullable StackSnapshot snapshot) {
        if (snapshot == null || snapshot.item().value() instanceof RecipeCardItem) {
            return false;
        }
        Optional<?> data = snapshot.components().get(LogisticsDataComponents.RECIPE_CARD.get());
        return data != null && data.isPresent();
    }

    public long amount(Kind kind) {
        long total = 0;
        for (Ingredient ingredient : ingredients) {
            if (ingredient.kind() == kind) total += ingredient.count();
        }
        return total;
    }

    public RecipeCardData withIngredient(int index, Ingredient value) {
        List<Ingredient> list = new ArrayList<>(ingredients);
        if (index < list.size()) {
            list.set(index, value);
        } else {
            list.add(value);
        }
        return new RecipeCardData(list, output, blocking).sanitized();
    }

    public RecipeCardData withoutIngredient(int index) {
        List<Ingredient> list = new ArrayList<>(ingredients);
        if (index < list.size()) {
            list.remove(index);
        }
        return new RecipeCardData(list, output, blocking);
    }

    public RecipeCardData withOutput(Optional<StackSnapshot> value) {
        return new RecipeCardData(ingredients, value, blocking).sanitized();
    }

    public RecipeCardData withBlocking(boolean value) {
        return new RecipeCardData(ingredients, output, value);
    }

    public RecipeCardData sanitized() {
        List<Ingredient> merged = new ArrayList<>();
        for (Ingredient ingredient : ingredients) {
            if (!ingredient.valid()) continue;
            Ingredient clean = ingredient.stripped();
            int at = indexOfKey(merged, clean);
            if (at >= 0) {
                merged.set(at, merged.get(at).withCount(merged.get(at).count() + clean.count()));
            } else if (merged.size() < MAX_INGREDIENTS) {
                merged.add(clean);
            }
        }
        Optional<StackSnapshot> cleanOutput = output
                .filter(snapshot -> snapshot.item().value() != Items.AIR)
                .map(snapshot -> new StackSnapshot(snapshot.item(), snapshot.count(), DataComponentPatch.EMPTY));
        return new RecipeCardData(merged, cleanOutput, blocking);
    }

    private static int indexOfKey(List<Ingredient> list, Ingredient key) {
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).sameKey(key)) return i;
        }
        return -1;
    }

    public record Ingredient(Optional<StackSnapshot> item, Optional<TagKey<Item>> tag, Optional<String> fluid,
            Optional<String> chemical, int count, List<Integer> slots, boolean split, Optional<IoSide> side,
            GeneralFilterEntry.NbtConstraints nbt) {

        private static final Codec<IoSide> SIDE_CODEC = Codec.STRING.xmap(IoSide::byKey, IoSide::key);

        public static final Codec<Ingredient> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                StackSnapshot.CODEC.optionalFieldOf("item").forGetter(Ingredient::item),
                TagKey.codec(Registries.ITEM).optionalFieldOf("tag").forGetter(Ingredient::tag),
                Codec.STRING.optionalFieldOf("fluid").forGetter(Ingredient::fluid),
                Codec.STRING.optionalFieldOf("chemical").forGetter(Ingredient::chemical),
                Codec.intRange(1, MAX_AMOUNT).fieldOf("count").forGetter(Ingredient::count),
                Codec.intRange(SlotExpressionUtil.MIN_SLOT, SlotExpressionUtil.MAX_SLOT)
                        .listOf(0, SlotExpressionUtil.MAX_SLOT + 1)
                        .optionalFieldOf("slots", List.of()).forGetter(Ingredient::slots),
                Codec.BOOL.optionalFieldOf("split", false).forGetter(Ingredient::split),
                SIDE_CODEC.optionalFieldOf("side").forGetter(Ingredient::side),
                GeneralFilterEntry.NbtConstraints.CODEC.optionalFieldOf("nbt", GeneralFilterEntry.NbtConstraints.EMPTY)
                        .forGetter(Ingredient::nbt)
        ).apply(instance, Ingredient::new));

        public Ingredient {
            slots = List.copyOf(slots);
        }

        public Ingredient(Optional<StackSnapshot> item, Optional<TagKey<Item>> tag, Optional<String> fluid,
                Optional<String> chemical, int count) {
            this(item, tag, fluid, chemical, count, List.of(), false, Optional.empty(),
                    GeneralFilterEntry.NbtConstraints.EMPTY);
        }

        public static Ingredient ofItem(ItemStack stack, int count) {
            return new Ingredient(Optional.of(StackSnapshot.of(stack.copyWithCount(1))), Optional.empty(),
                    Optional.empty(), Optional.empty(), count);
        }

        public static Ingredient ofTag(ResourceLocation tag, int count) {
            return new Ingredient(Optional.empty(), Optional.of(TagKey.create(Registries.ITEM, tag)),
                    Optional.empty(), Optional.empty(), count);
        }

        public static Ingredient ofFluid(FluidStack stack) {
            return new Ingredient(Optional.empty(), Optional.empty(),
                    Optional.of(BuiltInRegistries.FLUID.getKey(stack.getFluid()).toString()), Optional.empty(),
                    clamp(stack.getAmount()));
        }

        public static Ingredient ofChemical(String id, long amount) {
            return new Ingredient(Optional.empty(), Optional.empty(), Optional.empty(), Optional.of(id),
                    clamp(amount));
        }

        private static int clamp(long amount) {
            return (int) Math.max(1, Math.min(MAX_AMOUNT, amount));
        }

        public Kind kind() {
            if (fluid.isPresent()) return Kind.FLUID;
            return chemical.isPresent() ? Kind.CHEMICAL : Kind.ITEM;
        }

        // Strict unless rules given
        public boolean strict() {
            return tag.isEmpty() && nbt.strict().orElse(nbt.rules().isEmpty() && nbt.raw().isEmpty());
        }

        public boolean matches(ItemStack stack, HolderLookup.Provider provider) {
            if (stack.isEmpty()) return false;
            if (tag.isPresent()) return stack.is(tag.get()) && FilterItemData.matchesNbt(nbt, stack, provider);
            if (item.isEmpty() || !stack.is(item.get().item())) return false;
            return strict() ? stack.getComponentsPatch().equals(item.get().components())
                    : FilterItemData.matchesNbt(nbt, stack, provider);
        }

        public boolean matches(FluidStack stack) {
            return fluid.isPresent() && !stack.isEmpty()
                    && fluid.get().equals(BuiltInRegistries.FLUID.getKey(stack.getFluid()).toString());
        }

        public FluidStack fluidStack(int amount) {
            return fluid.map(ResourceLocation::tryParse)
                    .flatMap(id -> BuiltInRegistries.FLUID.getOptional(id))
                    .map(value -> new FluidStack(value, amount))
                    .orElse(FluidStack.EMPTY);
        }

        public ItemStack icon() {
            if (item.isPresent()) return item.get().toStack();
            return tag.flatMap(BuiltInRegistries.ITEM::getTag)
                    .flatMap(set -> set.stream().findFirst())
                    .map(ItemStack::new)
                    .orElse(new ItemStack(Items.BARRIER));
        }

        public Component label() {
            if (kind() == Kind.FLUID) return fluidStack(1).getHoverName();
            if (kind() == Kind.CHEMICAL) {
                Component name = MekanismCompat.getChemicalTextComponent(chemical.get());
                return name != null ? name : Component.literal(chemical.get()).withStyle(ChatFormatting.RED);
            }
            if (tag.isEmpty()) return icon().getHoverName();
            MutableComponent text = Component.literal("#" + tag.get().location());
            return BuiltInRegistries.ITEM.getTag(tag.get()).isPresent() ? text : text.withStyle(ChatFormatting.RED);
        }

        public String amountText() {
            return kind() == Kind.ITEM ? count + "×" : count + " mB";
        }

        // Anchored item, then its tags
        public Ingredient nextTag() {
            if (kind() != Kind.ITEM) return this;
            ItemStack base = icon();
            List<TagKey<Item>> tags = base.getTags()
                    .sorted(Comparator.comparing(key -> key.location().toString())).toList();
            if (tags.isEmpty()) return this;
            int at = tag.map(tags::indexOf).orElse(-1);
            Optional<StackSnapshot> anchor = Optional.of(StackSnapshot.of(base.copyWithCount(1)));
            return new Ingredient(anchor, at + 1 < tags.size() ? Optional.of(tags.get(at + 1)) : Optional.empty(),
                    Optional.empty(), Optional.empty(), count, slots, split, side, nbt);
        }

        public Ingredient withCount(int value) {
            int max = kind() == Kind.ITEM ? MAX_COUNT : MAX_AMOUNT;
            return new Ingredient(item, tag, fluid, chemical, Math.max(1, Math.min(max, value)), slots, split, side,
                    nbt);
        }

        public Ingredient withSlots(List<Integer> value) {
            return new Ingredient(item, tag, fluid, chemical, count, value, split, side, nbt);
        }

        public Ingredient withSplit(boolean value) {
            return new Ingredient(item, tag, fluid, chemical, count, slots, value, side, nbt);
        }

        public Ingredient withSide(Optional<IoSide> value) {
            return new Ingredient(item, tag, fluid, chemical, count, slots, split, value, nbt);
        }

        public Ingredient withNbt(GeneralFilterEntry.NbtConstraints value) {
            return new Ingredient(item, tag, fluid, chemical, count, slots, split, side, value);
        }

        public boolean customized() {
            return !slots.isEmpty() || side.isPresent() || !defaultNbt();
        }

        private boolean defaultNbt() {
            return tag.isPresent() ? nbt.rules().isEmpty() && nbt.raw().isEmpty() : strict();
        }

        public MutableComponent slotsLabel() {
            if (slots.isEmpty()) return Component.translatable("tooltip.logisticsnetworks.recipe_card.slots_any");
            return Component.translatable(split ? "tooltip.logisticsnetworks.recipe_card.slots_split"
                    : "tooltip.logisticsnetworks.recipe_card.slots", SlotExpressionUtil.formatSlots(slots));
        }

        public MutableComponent sideLabel() {
            return Component.translatable("tooltip.logisticsnetworks.recipe_card.side", side
                    .map(value -> Component.translatable("gui.logisticsnetworks.direction." + value.key()))
                    .orElse(Component.translatable("tooltip.logisticsnetworks.recipe_card.side_node")));
        }

        public MutableComponent nbtLabel() {
            if (strict()) return Component.translatable("tooltip.logisticsnetworks.recipe_card.nbt_strict");
            if (!nbt.rules().isEmpty()) {
                return Component.translatable("tooltip.logisticsnetworks.recipe_card.nbt_rules", nbt.rules().size());
            }
            return Component.translatable(nbt.raw().isEmpty() ? "tooltip.logisticsnetworks.recipe_card.nbt_ignored"
                    : "tooltip.logisticsnetworks.recipe_card.nbt_raw");
        }

        // Non-default settings only
        public List<MutableComponent> settingLabels() {
            List<MutableComponent> labels = new ArrayList<>(3);
            if (side.isPresent()) labels.add(sideLabel());
            if (!slots.isEmpty()) labels.add(slotsLabel());
            if (!defaultNbt()) labels.add(nbtLabel());
            return labels;
        }

        boolean valid() {
            int kinds = (item.isPresent() || tag.isPresent() ? 1 : 0) + (fluid.isPresent() ? 1 : 0)
                    + (chemical.isPresent() ? 1 : 0);
            if (kinds != 1) return false;
            if (fluid.isPresent()) return !fluidStack(1).isEmpty();
            if (chemical.isPresent()) return ResourceLocation.tryParse(chemical.get()) != null;
            if (tag.isPresent()) return true;
            return item.get().item().value() != Items.AIR;
        }

        // Components kept so toggling is lossless
        Ingredient stripped() {
            Optional<StackSnapshot> clean = item.map(snapshot ->
                    new StackSnapshot(snapshot.item(), 1, snapshot.components()));
            Optional<String> cleanFluid = fluid.map(id -> ResourceLocation.parse(id).toString());
            Optional<String> cleanChemical = chemical.map(id -> ResourceLocation.parse(id).toString());
            boolean items = kind() == Kind.ITEM;
            List<Integer> cleanSlots = items ? slots.stream().distinct().sorted().toList() : List.of();
            return new Ingredient(clean, tag, cleanFluid, cleanChemical, count, cleanSlots,
                    split && !cleanSlots.isEmpty(), side, items ? bounded(nbt) : GeneralFilterEntry.NbtConstraints.EMPTY)
                    .withCount(count);
        }

        // Filter NBT limits, strict as default
        private static GeneralFilterEntry.NbtConstraints bounded(GeneralFilterEntry.NbtConstraints nbt) {
            List<NbtCriterion> rules = nbt.rules().stream()
                    .filter(rule -> !rule.path().isEmpty()
                            && rule.path().toString().length() <= FilterItemData.MAX_NBT_PATH_LENGTH
                            && rule.value().sizeInBytes() <= FilterItemData.MAX_NBT_VALUE_BYTES)
                    .limit(FilterItemData.MAX_NBT_RULES_PER_SLOT)
                    .toList();
            String raw = nbt.raw().length() <= FilterItemData.MAX_NBT_RAW_LENGTH ? nbt.raw() : "";
            return new GeneralFilterEntry.NbtConstraints(rules, nbt.matchAny() && !rules.isEmpty(),
                    nbt.strict().filter(strict -> !strict || !rules.isEmpty() || !raw.isEmpty()), raw);
        }

        boolean sameKey(Ingredient other) {
            if (kind() != other.kind() || !slots.equals(other.slots) || split != other.split
                    || !side.equals(other.side) || !nbt.equals(other.nbt)) return false;
            if (tag.isPresent() || other.tag.isPresent()) return tag.equals(other.tag);
            if (kind() != Kind.ITEM) return fluid.equals(other.fluid) && chemical.equals(other.chemical);
            if (!item.map(StackSnapshot::item).equals(other.item.map(StackSnapshot::item))) return false;
            return !strict() || item.map(StackSnapshot::components).equals(other.item.map(StackSnapshot::components));
        }
    }
}
