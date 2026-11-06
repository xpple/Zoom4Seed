package dev.xpple.zoom4seed.commands;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import dev.xpple.zoom4seed.Zoom4Seed;
import dev.xpple.zoom4seed.infer.BiomeZoomSeedCracker;
import dev.xpple.zoom4seed.infer.SurfaceBiomeCollector;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.CommonColors;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.*;

public class InferCommand {
    private InferCommand() {
    }

    private static final int MIN_BIOME_DATA = 100;
    private static final SimpleCommandExceptionType MUST_BE_IN_OVERWORLD_EXCEPTION = new SimpleCommandExceptionType(Component.translatable("commands.z4s:infer.mustBeInOverworld"));
    private static final SimpleCommandExceptionType NOT_ENOUGH_DATA_EXCEPTION = new SimpleCommandExceptionType(Component.translatable("commands.z4s:infer.notEnoughData", MIN_BIOME_DATA));

    public static void register(CommandDispatcher<FabricClientCommandSource> dispatcher) {
        dispatcher.register(literal("z4s:infer")
            .executes(ctx -> infer(ctx.getSource())));
    }

    private static int infer(FabricClientCommandSource source) throws CommandSyntaxException {
        ClientLevel level = source.getLevel();
        if (!inferDimension(level.dimensionType()).equals(Level.OVERWORLD)) {
            throw MUST_BE_IN_OVERWORLD_EXCEPTION.create();
        }
        Minecraft minecraft = source.getClient();

        long biomeZoomSeed = level.getBiomeManager().biomeZoomSeed;
        Zoom4Seed.sendFeedback(Component.translatable("commands.z4s:infer.serverBiomeZoomSeed", ComponentUtils.copyOnClickText(Long.toString(biomeZoomSeed))));

        ChunkPos center = ChunkPos.containing(BlockPos.containing(source.getPosition()));
        int renderDistance = Math.min(5, minecraft.options.getEffectiveRenderDistance());
        SurfaceBiomeCollector.Result result = SurfaceBiomeCollector.collect(level, center, renderDistance);

        try (var _ = source.getClient().collectPerTickGizmos()) {
            int durationMillis = 100 * 1000;
            result.biomes().forEach((blockPos, biomeHolder) -> {
                Gizmos.cuboid(blockPos, GizmoStyle.stroke(CommonColors.RED)).persistForMillis(durationMillis);
                Gizmos.billboardTextOverBlock(biomeHolder.unwrapKey().orElseThrow().identifier().getPath(), blockPos, 0, CommonColors.WHITE, .35f).persistForMillis(durationMillis);
            });
        }

        if (result.biomes().size() < MIN_BIOME_DATA) {
            throw NOT_ENOUGH_DATA_EXCEPTION.create();
        }

        Thread.startVirtualThread(() -> {
            long[] biomeZoomSeeds = BiomeZoomSeedCracker.crack(result);

            int length = biomeZoomSeeds.length;
            if (length == 0) {
                Zoom4Seed.sendFeedback(Component.translatable("commands.z4s:infer.noResults"));
                return;
            }

            Zoom4Seed.sendFeedback(Component.translatable("commands.z4s:infer.foundResults", length));
            for (int i = 0; i < Math.min(20, length); i++) {
                Zoom4Seed.sendFeedback(Component.translatable("commands.z4s:infer.result", ComponentUtils.copyOnClickText(Long.toString(biomeZoomSeeds[i]))));
            }
        });

        return Command.SINGLE_SUCCESS;
    }

    private static ResourceKey<Level> inferDimension(DimensionType dimensionType) {
        return switch (dimensionType.skybox()) {
            case NONE -> Level.NETHER;
            case OVERWORLD -> Level.OVERWORLD;
            case END -> Level.END;
        };
    }
}
