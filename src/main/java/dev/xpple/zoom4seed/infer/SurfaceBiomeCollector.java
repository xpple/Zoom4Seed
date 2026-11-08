package dev.xpple.zoom4seed.infer;

import it.unimi.dsi.fastutil.Hash;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntMaps;
import it.unimi.dsi.fastutil.objects.Object2IntOpenCustomHashMap;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Util;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

public final class SurfaceBiomeCollector {
    private SurfaceBiomeCollector() {
    }

    public record Result(Map<BlockPos, Holder<Biome>> biomes, Map<QuartPos3, Holder<Biome>> noiseBiomes) {
        public Result {
            biomes = Collections.unmodifiableMap(biomes);
            noiseBiomes = Collections.unmodifiableMap(noiseBiomes);
        }
    }

    public static Result collect(ClientLevel level, ChunkPos center, int renderDistance) {
        assert renderDistance >= 0;
        assert level.dimension().equals(Level.OVERWORLD);

        Map<BlockPos, Holder<Biome>> observations = new HashMap<>();
        Map<QuartPos3, Holder<Biome>> noiseBiomes = new HashMap<>();
        ClientChunkCache chunks = level.getChunkSource();

        ChunkPos.rangeClosed(center, renderDistance).forEach(chunkPos -> {
            LevelChunk chunk = chunks.getChunk(chunkPos.x(), chunkPos.z(), ChunkStatus.FULL, false);
            if (chunk == null) {
                return;
            }

            int sectionIndex = chunk.getHighestFilledSectionIndex();
            if (sectionIndex < 0) {
                return;
            }
            LevelChunkSection section = chunk.getSection(sectionIndex);
            if (!hasBiomeBorder(section)) {
                return;
            }

            int sectionY = chunk.getSectionYFromSectionIndex(sectionIndex);
            SectionData sectionData = loadSectionData(chunks, chunk.getPos().x(), sectionY, chunk.getPos().z());
            if (!sectionData.hasRelevantProfiles()) {
                return;
            }

            int minX = chunk.getPos().x() << 4;
            int minY = sectionY << 4;
            int minZ = chunk.getPos().z() << 4;

            // only check the uppermost surface block
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    for (int y = 15; y >= 0; y--) {
                        BlockState state = section.getBlockState(x, y, z);
                        if (!state.getFluidState().isEmpty()) {
                            break;
                        }
                        if (isCover(state)) {
                            continue;
                        }

                        int material = materialBit(state.getBlock());
                        if (material != 0) {
                            BlockPos pos = new BlockPos(minX + x, minY + y, minZ + z);
                            Holder<Biome> inferred = inferBiome(sectionData, pos, material);
                            if (inferred != null) {
                                observations.put(pos, inferred);
                                getCornerData(sectionData, pos, noiseBiomes);
                            }
                        }
                        break;
                    }
                }
            }
        });

        return new Result(observations, noiseBiomes);
    }

    private static boolean hasBiomeBorder(LevelChunkSection section) {
        if (section.hasOnlyAir()) {
            return false;
        }
        Set<Biome> palette = Collections.newSetFromMap(new IdentityHashMap<>());
        section.getBiomes().forEachInPalette(holder -> palette.add(holder.value()));
        return palette.size() >= 2;
    }

    private static boolean isCover(BlockState state) {
        return state.isAir() || state.is(BlockTags.LEAVES) || state.is(Blocks.SNOW) || state.canBeReplaced();
    }

    private static SectionData loadSectionData(ClientChunkCache chunks, int sx, int sy, int sz) {
        SectionData sectionData = new SectionData((sx << 2) - 1, (sy << 2) - 1, (sz << 2) - 1);
        for (int x = 0; x < 6; x++) {
            int qx = sectionData.minX + x;
            for (int z = 0; z < 6; z++) {
                int qz = sectionData.minZ + z;
                LevelChunk chunk = chunks.getChunk(qx >> 2, qz >> 2, ChunkStatus.FULL, false);
                if (chunk == null) {
                    continue;
                }
                for (int y = 0; y < 6; y++) {
                    Holder<Biome> holder = chunk.getNoiseBiome(qx, sectionData.minY + y, qz);
                    int index = index(x, y, z);
                    sectionData.biomes[index] = holder;
                    sectionData.types[index] = OverworldSurfaceTypes.of(holder);
                }
            }
        }
        return sectionData;
    }

    private static @Nullable Holder<Biome> inferBiome(SectionData sectionData, BlockPos pos, int material) {
        int qx = (pos.getX() - 2) >> 2;
        int qy = (pos.getY() - 2) >> 2;
        int qz = (pos.getZ() - 2) >> 2;
        Holder<Biome> first = null;
        Holder<Biome> match = null;
        boolean hasBorder = false;
        boolean ambiguous = false;

        for (int corner = 0; corner < 8; corner++) {
            int index = sectionData.indexOf(qx + ((corner >> 2) & 1), qy + ((corner >> 1) & 1), qz + (corner & 1));
            Holder<Biome> biome = sectionData.biomes[index];
            OverworldSurfaceTypes.SurfaceType type = sectionData.types[index];
            if (biome == null || type == null || !type.isSupported()) {
                return null;
            }
            if (first == null) {
                first = biome;
            } else if (first != biome) {
                hasBorder = true;
            }
            if ((type.materials & material) != 0) {
                if (match != null && match != biome) {
                    ambiguous = true;
                }
                match = biome;
            }
        }
        return hasBorder && !ambiguous ? match : null;
    }

    private static void getCornerData(SectionData sectionData, BlockPos pos, Map<QuartPos3, Holder<Biome>> target) {
        int qx = (pos.getX() - 2) >> 2;
        int qy = (pos.getY() - 2) >> 2;
        int qz = (pos.getZ() - 2) >> 2;
        for (int corner = 0; corner < 8; corner++) {
            QuartPos3 quart = new QuartPos3(qx + ((corner >> 2) & 1), qy + ((corner >> 1) & 1), qz + (corner & 1));
            Holder<Biome> biome = sectionData.biomes[sectionData.indexOf(quart.x(), quart.y(), quart.z())];
            assert biome != null;
            target.put(quart, biome);
        }
    }

    private static final Object2IntMap<Block> MATERIAL_BITS = Util.make(() -> {
        Object2IntMap<Block> map = new Object2IntOpenCustomHashMap<>(new Hash.Strategy<>() {
            @Override
            public int hashCode(Block o) {
                return System.identityHashCode(o);
            }
            @Override
            public boolean equals(Block a, Block b) {
                return a == b;
            }
        });
        map.put(Blocks.GRASS_BLOCK, OverworldSurfaceTypes.GRASS);
        map.put(Blocks.DIRT, OverworldSurfaceTypes.DIRT);
        map.put(Blocks.COARSE_DIRT, OverworldSurfaceTypes.COARSE_DIRT);
        map.put(Blocks.PODZOL, OverworldSurfaceTypes.PODZOL);
        map.put(Blocks.SAND, OverworldSurfaceTypes.SAND);
        map.put(Blocks.SANDSTONE, OverworldSurfaceTypes.SANDSTONE);
        map.put(Blocks.GRAVEL, OverworldSurfaceTypes.GRAVEL);
        map.put(Blocks.CALCITE, OverworldSurfaceTypes.CALCITE);
        map.put(Blocks.MYCELIUM, OverworldSurfaceTypes.MYCELIUM);
        map.put(Blocks.SNOW_BLOCK, OverworldSurfaceTypes.SNOW_BLOCK);
        map.put(Blocks.RED_SAND, OverworldSurfaceTypes.RED_SAND);
        map.put(Blocks.RED_SANDSTONE, OverworldSurfaceTypes.RED_SANDSTONE);
        map.put(Blocks.TERRACOTTA, OverworldSurfaceTypes.TERRACOTTA);
        map.put(Blocks.DYED_TERRACOTTA.orange(), OverworldSurfaceTypes.TERRACOTTA);
        map.put(Blocks.DYED_TERRACOTTA.yellow(), OverworldSurfaceTypes.TERRACOTTA);
        map.put(Blocks.DYED_TERRACOTTA.brown(), OverworldSurfaceTypes.TERRACOTTA);
        map.put(Blocks.DYED_TERRACOTTA.red(), OverworldSurfaceTypes.TERRACOTTA);
        map.put(Blocks.DYED_TERRACOTTA.white(), OverworldSurfaceTypes.TERRACOTTA);
        map.put(Blocks.DYED_TERRACOTTA.lightGray(), OverworldSurfaceTypes.TERRACOTTA);
        map.put(Blocks.MUD, OverworldSurfaceTypes.MUD);
        map.put(Blocks.POWDER_SNOW, OverworldSurfaceTypes.POWDER_SNOW);
        map.put(Blocks.ICE, OverworldSurfaceTypes.ICE);
        map.put(Blocks.PACKED_ICE, OverworldSurfaceTypes.PACKED_ICE);
        map.put(Blocks.SULFUR, OverworldSurfaceTypes.SULFUR);
        map.put(Blocks.CINNABAR, OverworldSurfaceTypes.CINNABAR);
        return Object2IntMaps.unmodifiable(map);
    });

    // returns 0 for unsupported blocks
    private static int materialBit(Block block) {
        return MATERIAL_BITS.getOrDefault(block, 0);
    }

    private static int index(int x, int y, int z) {
        return (x * 6 + y) * 6 + z;
    }

    private static final class SectionData {
        private final int minX;
        private final int minY;
        private final int minZ;
        private final @Nullable Holder<Biome>[] biomes = new Holder[index(5, 5, 5) + 1];
        private final OverworldSurfaceTypes.@Nullable SurfaceType[] types = new OverworldSurfaceTypes.SurfaceType[index(5, 5, 5) + 1];

        private SectionData(int minX, int minY, int minZ) {
            this.minX = minX;
            this.minY = minY;
            this.minZ = minZ;
        }

        private int indexOf(int qx, int qy, int qz) {
            return index(qx - minX, qy - minY, qz - minZ);
        }

        private boolean hasRelevantProfiles() {
            int present = 0;
            for (OverworldSurfaceTypes.SurfaceType type : types) {
                if (type != null && type.isSupported()) {
                    present |= 1 << type.ordinal();
                }
            }
            return Integer.bitCount(present) >= 2;
        }
    }
}
