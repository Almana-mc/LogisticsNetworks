package me.almana.logisticsnetworks.logic;

import me.almana.logisticsnetworks.component.RecipeCardData;
import me.almana.logisticsnetworks.data.DistributionMode;
import me.almana.logisticsnetworks.data.FlowResource;
import me.almana.logisticsnetworks.data.IoSide;
import me.almana.logisticsnetworks.filter.FilterItemData;
import me.almana.logisticsnetworks.integration.mekanism.ChemicalLane;
import mekanism.api.chemical.IChemicalHandler;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntPredicate;

public final class RecipeSets {

    public interface Listener {
        void moved(int endpoint, FlowResource resource, long amount);
    }

    public record Source(@Nullable IItemHandler items, @Nullable IFluidHandler fluids,
            @Nullable IChemicalHandler chemicals) {
    }

    private RecipeSets() {
    }

    public static List<RecipeCardData> cards(ItemStack[] filters) {
        List<RecipeCardData> cards = new ArrayList<>();
        for (ItemStack filter : filters) {
            cards.addAll(FilterItemData.recipeCards(filter));
        }
        return cards;
    }

    public static Set<RecipeCardData.Kind> kinds(List<RecipeCardData> cards) {
        Set<RecipeCardData.Kind> kinds = EnumSet.noneOf(RecipeCardData.Kind.class);
        for (RecipeCardData card : cards) {
            for (RecipeCardData.Ingredient ingredient : card.ingredients()) {
                kinds.add(ingredient.kind());
            }
        }
        return kinds;
    }

    public static Set<IoSide> sides(List<RecipeCardData> cards, RecipeCardData.Kind kind) {
        Set<IoSide> sides = EnumSet.noneOf(IoSide.class);
        for (RecipeCardData card : cards) {
            for (RecipeCardData.Ingredient ingredient : card.ingredients()) {
                if (ingredient.kind() == kind) ingredient.side().ifPresent(sides::add);
            }
        }
        return sides;
    }

    public static int transfer(Source source, List<RecipeEndpoint> endpoints, List<RecipeCardData> cards,
            long[] budget, DistributionMode mode, @Nullable Listener listener, HolderLookup.Provider provider,
            FilterItemData.ReadCache cache) {
        List<RecipeCardData.Ingredient> blockers = new ArrayList<>();
        for (RecipeCardData card : cards) {
            for (RecipeCardData.Ingredient ingredient : card.ingredients()) {
                if (!blockers.contains(ingredient)) blockers.add(ingredient);
            }
        }
        boolean robin = mode == DistributionMode.PRIORITY_ROBIN;
        boolean[] served = new boolean[endpoints.size()];
        int moved = 0;
        for (RecipeCardData card : cards) {
            if (robin && moved > 0) break;
            List<Integer> usable = usable(card, endpoints, served);
            if (usable.isEmpty()) continue;
            int sets = Math.min(setsWithin(budget, card, moved == 0), robin ? 1 : usable.size());
            if (sets <= 0) continue;
            List<RecipeLane> lanes = lanes(source, card, endpoints, provider, cache);
            if (lanes.isEmpty()) continue;
            for (RecipeLane lane : lanes) {
                sets = Math.min(sets, lane.available(sets));
            }
            if (sets <= 0) continue;
            List<RecipeCardData.Ingredient> blocking = card.blocking() ? blockers : null;
            int placed = deal(usable.size(), sets, target -> {
                int endpoint = usable.get(target);
                if (!place(lanes, endpoint, blocking, endpoints, listener, provider)) return false;
                served[endpoint] = true;
                return true;
            });
            spend(budget, card, placed);
            moved += placed;
        }
        return moved;
    }

    // At least one set first
    static int setsWithin(long[] budget, RecipeCardData card, boolean first) {
        long sets = Integer.MAX_VALUE;
        for (RecipeCardData.Kind kind : RecipeCardData.Kind.values()) {
            long amount = card.amount(kind);
            if (amount > 0) sets = Math.min(sets, budget[kind.ordinal()] / amount);
        }
        return (int) (first ? Math.max(1, sets) : sets);
    }

    static void spend(long[] budget, RecipeCardData card, int sets) {
        for (RecipeCardData.Kind kind : RecipeCardData.Kind.values()) {
            budget[kind.ordinal()] = Math.max(0, budget[kind.ordinal()] - sets * card.amount(kind));
        }
    }

    static int deal(int targets, int sets, IntPredicate move) {
        int placed = 0;
        for (int target = 0; target < targets && placed < sets; target++) {
            if (move.test(target)) placed++;
        }
        return placed;
    }

    private static List<RecipeLane> lanes(Source source, RecipeCardData card, List<RecipeEndpoint> endpoints,
            HolderLookup.Provider provider, FilterItemData.ReadCache cache) {
        List<RecipeLane> lanes = new ArrayList<>(3);
        for (RecipeCardData.Kind kind : RecipeCardData.Kind.values()) {
            List<RecipeCardData.Ingredient> part = card.ingredients().stream()
                    .filter(ingredient -> ingredient.kind() == kind).toList();
            if (part.isEmpty()) continue;
            RecipeLane lane = switch (kind) {
                case ITEM -> source.items() == null ? null
                        : new ItemLane(source.items(), part, endpoints, provider, cache);
                case FLUID -> source.fluids() == null ? null
                        : new FluidLane(source.fluids(), part, endpoints, provider, cache);
                case CHEMICAL -> source.chemicals() == null ? null
                        : new ChemicalLane(source.chemicals(), part, endpoints, cache);
            };
            if (lane == null) return List.of();
            lanes.add(lane);
        }
        return lanes;
    }

    private static List<Integer> usable(RecipeCardData card, List<RecipeEndpoint> endpoints, boolean[] served) {
        Set<RecipeCardData.Kind> needs = kinds(List.of(card));
        List<Integer> usable = new ArrayList<>();
        for (int i = 0; i < endpoints.size(); i++) {
            if (!served[i] && endpoints.get(i).serves(needs)) usable.add(i);
        }
        return usable;
    }

    // One whole set or nothing
    private static boolean place(List<RecipeLane> lanes, int target,
            @Nullable List<RecipeCardData.Ingredient> blockers, List<RecipeEndpoint> endpoints,
            @Nullable Listener listener, HolderLookup.Provider provider) {
        if (blockers != null && holds(endpoints.get(target), blockers, provider)) return false;
        for (RecipeLane lane : lanes) {
            if (lane.fit(target, 1) == 0) return false;
        }
        for (int i = 0; i < lanes.size(); i++) {
            if (lanes.get(i).move(target, 1)) continue;
            for (int done = i; done >= 0; done--) {
                lanes.get(done).rollback(target);
            }
            return false;
        }
        for (RecipeLane lane : lanes) {
            lane.commit(target, listener);
        }
        return true;
    }

    private static boolean holds(RecipeEndpoint endpoint, List<RecipeCardData.Ingredient> blockers,
            HolderLookup.Provider provider) {
        return endpoint.itemTargets().stream().anyMatch(to -> ItemLane.holds(to.handler(), blockers, provider))
                || endpoint.fluidTargets().stream().anyMatch(to -> FluidLane.holds(to.handler(), blockers))
                || endpoint.chemicalTargets().stream().anyMatch(to -> ChemicalLane.holds(to.handler(), blockers));
    }
}
