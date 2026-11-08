package dev.xpple.zoom4seed.infer;

import com.google.common.collect.ImmutableMap;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;

import java.util.Map;

public final class OverworldSurfaceTypes {
    private OverworldSurfaceTypes() {
    }

    private static final Map<ResourceKey<Biome>, SurfaceType> MAP = ImmutableMap.<ResourceKey<Biome>, SurfaceType>builder()
        .put(Biomes.BAMBOO_JUNGLE, SurfaceType.DEFAULT)
        .put(Biomes.BIRCH_FOREST, SurfaceType.DEFAULT)
        .put(Biomes.CHERRY_GROVE, SurfaceType.DEFAULT)
        .put(Biomes.COLD_OCEAN, SurfaceType.DEFAULT)
        .put(Biomes.DARK_FOREST, SurfaceType.DEFAULT)
        .put(Biomes.DEEP_COLD_OCEAN, SurfaceType.DEFAULT)
        .put(Biomes.DEEP_DARK, SurfaceType.DEFAULT)
        .put(Biomes.DEEP_OCEAN, SurfaceType.DEFAULT)
        .put(Biomes.FLOWER_FOREST, SurfaceType.DEFAULT)
        .put(Biomes.FOREST, SurfaceType.DEFAULT)
        .put(Biomes.FROZEN_RIVER, SurfaceType.DEFAULT)
        .put(Biomes.JUNGLE, SurfaceType.DEFAULT)
        .put(Biomes.LUSH_CAVES, SurfaceType.DEFAULT)
        .put(Biomes.MEADOW, SurfaceType.DEFAULT)
        .put(Biomes.OCEAN, SurfaceType.DEFAULT)
        .put(Biomes.OLD_GROWTH_BIRCH_FOREST, SurfaceType.DEFAULT)
        .put(Biomes.PALE_GARDEN, SurfaceType.DEFAULT)
        .put(Biomes.PLAINS, SurfaceType.DEFAULT)
        .put(Biomes.RIVER, SurfaceType.DEFAULT)
        .put(Biomes.SAVANNA, SurfaceType.DEFAULT)
        .put(Biomes.SAVANNA_PLATEAU, SurfaceType.DEFAULT)
        .put(Biomes.SNOWY_PLAINS, SurfaceType.DEFAULT)
        .put(Biomes.SNOWY_TAIGA, SurfaceType.DEFAULT)
        .put(Biomes.SPARSE_JUNGLE, SurfaceType.DEFAULT)
        .put(Biomes.SUNFLOWER_PLAINS, SurfaceType.DEFAULT)
        .put(Biomes.SWAMP, SurfaceType.DEFAULT)
        .put(Biomes.TAIGA, SurfaceType.DEFAULT)
        .put(Biomes.WINDSWEPT_FOREST, SurfaceType.DEFAULT)

        .put(Biomes.BEACH, SurfaceType.BEACH)
        .put(Biomes.SNOWY_BEACH, SurfaceType.BEACH)

        .put(Biomes.WARM_OCEAN, SurfaceType.WARM_OCEAN)

        .put(Biomes.DESERT, SurfaceType.DESERT)

        .put(Biomes.BADLANDS, SurfaceType.BADLANDS)
        .put(Biomes.ERODED_BADLANDS, SurfaceType.BADLANDS)

        .put(Biomes.WOODED_BADLANDS, SurfaceType.WOODED_BADLANDS)

        .put(Biomes.LUKEWARM_OCEAN, SurfaceType.LUKEWARM_OCEAN)
        .put(Biomes.DEEP_LUKEWARM_OCEAN, SurfaceType.LUKEWARM_OCEAN)

        .put(Biomes.DRIPSTONE_CAVES, SurfaceType.STONE)

        .put(Biomes.STONY_SHORE, SurfaceType.STONY_SHORE)

        .put(Biomes.STONY_PEAKS, SurfaceType.STONY_PEAKS)

        .put(Biomes.MUSHROOM_FIELDS, SurfaceType.MYCELIUM)

        .put(Biomes.ICE_SPIKES, SurfaceType.ICE_SPIKES)

        .put(Biomes.FROZEN_PEAKS, SurfaceType.FROZEN_PEAKS)

        .put(Biomes.JAGGED_PEAKS, SurfaceType.JAGGED_PEAKS)

        .put(Biomes.SNOWY_SLOPES, SurfaceType.SNOWY_SLOPES)

        .put(Biomes.GROVE, SurfaceType.GROVE)

        .put(Biomes.MANGROVE_SWAMP, SurfaceType.MANGROVE_SWAMP)

        .put(Biomes.SULFUR_CAVES, SurfaceType.SULFUR_CAVES)

        .put(Biomes.OLD_GROWTH_PINE_TAIGA, SurfaceType.OLD_GROWTH_TAIGA)
        .put(Biomes.OLD_GROWTH_SPRUCE_TAIGA, SurfaceType.OLD_GROWTH_TAIGA)

        .put(Biomes.WINDSWEPT_HILLS, SurfaceType.WINDSWEPT_HILLS)

        .put(Biomes.WINDSWEPT_SAVANNA, SurfaceType.WINDSWEPT_SAVANNA)

        .put(Biomes.WINDSWEPT_GRAVELLY_HILLS, SurfaceType.WINDSWEPT_GRAVELLY_HILLS)

        .put(Biomes.DAPPLED_FOREST, SurfaceType.DAPPLED_FOREST)
        .build();

    public static final int GRASS = 1;
    public static final int DIRT = 1 << 1;
    public static final int COARSE_DIRT = 1 << 2;
    public static final int PODZOL = 1 << 3;
    public static final int SAND = 1 << 4;
    public static final int SANDSTONE = 1 << 5;
    public static final int GRAVEL = 1 << 6;
    public static final int CALCITE = 1 << 7;
    public static final int MYCELIUM = 1 << 8;
    public static final int SNOW_BLOCK = 1 << 9;
    public static final int RED_SAND = 1 << 10;
    public static final int RED_SANDSTONE = 1 << 11;
    public static final int TERRACOTTA = 1 << 12;
    public static final int MUD = 1 << 13;
    public static final int POWDER_SNOW = 1 << 14;
    public static final int ICE = 1 << 15;
    public static final int PACKED_ICE = 1 << 16;
    public static final int SULFUR = 1 << 17;
    public static final int CINNABAR = 1 << 18;

    public static SurfaceType of(ResourceKey<Biome> biome) {
        return MAP.getOrDefault(biome, SurfaceType.UNSUPPORTED);
    }

    public static SurfaceType of(Holder<Biome> biome) {
        return biome.unwrapKey()
            .map(OverworldSurfaceTypes::of)
            .orElse(SurfaceType.UNSUPPORTED);
    }

    public enum SurfaceType {
        DEFAULT(GRASS | DIRT | GRAVEL),
        BEACH(SAND | SANDSTONE | GRAVEL),
        DESERT(SAND | SANDSTONE | GRAVEL),
        BADLANDS(RED_SAND | RED_SANDSTONE | TERRACOTTA | GRAVEL),
        WOODED_BADLANDS(RED_SAND | RED_SANDSTONE | TERRACOTTA | COARSE_DIRT | GRASS | DIRT | GRAVEL),
        WARM_OCEAN(SAND | SANDSTONE),
        LUKEWARM_OCEAN(GRASS | DIRT | SAND | SANDSTONE),
        STONE(GRAVEL),
        STONY_SHORE(GRAVEL),
        STONY_PEAKS(CALCITE | GRAVEL),
        MYCELIUM(OverworldSurfaceTypes.MYCELIUM | DIRT | GRAVEL),
        ICE_SPIKES(SNOW_BLOCK | DIRT | GRAVEL),
        FROZEN_PEAKS(PACKED_ICE | ICE | SNOW_BLOCK | DIRT),
        JAGGED_PEAKS(SNOW_BLOCK),
        SNOWY_SLOPES(POWDER_SNOW | SNOW_BLOCK | DIRT | GRAVEL),
        GROVE(POWDER_SNOW | SNOW_BLOCK | DIRT | GRAVEL),
        MANGROVE_SWAMP(MUD | GRAVEL),
        SULFUR_CAVES(SULFUR | CINNABAR | GRAVEL),
        OLD_GROWTH_TAIGA(COARSE_DIRT | PODZOL | GRASS | DIRT | GRAVEL),
        WINDSWEPT_HILLS(GRASS | DIRT | GRAVEL),
        WINDSWEPT_SAVANNA(COARSE_DIRT | GRASS | DIRT | GRAVEL),
        WINDSWEPT_GRAVELLY_HILLS(GRASS | DIRT | GRAVEL),
        DAPPLED_FOREST(COARSE_DIRT | GRASS | DIRT | GRAVEL),
        UNSUPPORTED(0);

        public final int materials;

        SurfaceType(int materials) {
            this.materials = materials;
        }

        public boolean isSupported() {
            return this != UNSUPPORTED;
        }
    }
}
