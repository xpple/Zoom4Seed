package dev.xpple.zoom4seed.infer;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

public final class BiomeZoomSeedCracker {
    private BiomeZoomSeedCracker() {
    }

    public static long[] crack(SurfaceBiomeCollector.Result data) {
        return InferNativeHelper.crack(prepare(data));
    }

    // the specific biomes do not matter, only which corners could have been chosen
    private static List<Constraint> prepare(SurfaceBiomeCollector.Result data) {
        Map<QuartPos3, Holder<Biome>> noiseBiomes = data.noiseBiomes();
        Stream.Builder<Constraint> constraints = Stream.builder();

        data.biomes().forEach((pos, inferredBiome) -> {
            int qx = (pos.getX() - 2) >> 2;
            int qy = (pos.getY() - 2) >> 2;
            int qz = (pos.getZ() - 2) >> 2;

            int allowedCorners = 0;
            for (int corner = 0; corner < 8; corner++) {
                QuartPos3 quart = new QuartPos3(qx + ((corner >> 2) & 1), qy + ((corner >> 1) & 1), qz + (corner & 1));
                Holder<Biome> biome = noiseBiomes.get(quart);
                assert biome != null;
                if (biome.is(inferredBiome)) {
                    allowedCorners |= 1 << corner;
                }
            }

            if (allowedCorners != 0xff) {
                constraints.add(new Constraint(pos.getX(), pos.getY(), pos.getZ(), allowedCorners));
            }
        });

        return constraints.build()
            .sorted(Comparator.comparingInt(c -> Integer.bitCount(c.allowedCorners)))
            .toList();
    }

    public record Constraint(int x, int y, int z, int allowedCorners) {
    }
}
