package me.almana.logisticsnetworks.component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Optional;

public record WrenchMassPlacement(
        Optional<Area> area,
        List<ResourceLocation> selectedBlocks,
        List<GlobalPos> selections) {

    public static final WrenchMassPlacement EMPTY = new WrenchMassPlacement(
            Optional.empty(), List.of(), List.of());
    public static final Codec<WrenchMassPlacement> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Area.CODEC.optionalFieldOf("area").forGetter(WrenchMassPlacement::area),
            ResourceLocation.CODEC.listOf().optionalFieldOf("selected_blocks", List.of())
                    .forGetter(WrenchMassPlacement::selectedBlocks),
            GlobalPos.CODEC.listOf().optionalFieldOf("selections", List.of()).forGetter(WrenchMassPlacement::selections)
    ).apply(instance, WrenchMassPlacement::new));

    public WrenchMassPlacement {
        area = area == null ? Optional.empty() : area;
        selectedBlocks = List.copyOf(selectedBlocks);
        selections = List.copyOf(selections);
    }

    public boolean isEmpty() {
        return area.isEmpty() && selectedBlocks.isEmpty() && selections.isEmpty();
    }

    public record Area(GlobalPos first, Optional<BlockPos> second) {
        public static final Codec<Area> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                GlobalPos.CODEC.fieldOf("first").forGetter(Area::first),
                BlockPos.CODEC.optionalFieldOf("second").forGetter(Area::second)
        ).apply(instance, Area::new));

        public Area {
            second = second == null ? Optional.empty() : second;
        }
    }
}
