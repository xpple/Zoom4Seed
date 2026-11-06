package dev.xpple.zoom4seed.commands;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import dev.xpple.zoom4seed.NativeHelper;
import dev.xpple.zoom4seed.Zoom4Seed;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;

import java.nio.file.Paths;

import static com.mojang.brigadier.arguments.StringArgumentType.*;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.*;

public class CrackCommand {
    public static void register(CommandDispatcher<FabricClientCommandSource> dispatcher) {
        dispatcher.register(literal("z4s:crack")
            .then(argument("path", greedyString())
                .executes(ctx -> crack(ctx.getSource(), getString(ctx, "path")))));
    }

    private static int crack(FabricClientCommandSource source, String path) {
        long biomeZoomSeed = source.getLevel().getBiomeManager().biomeZoomSeed;
        Thread.startVirtualThread(() -> {
            Zoom4Seed.sendFeedback(Component.translatable("commands.z4s:crack.detectedBiomeZoomSeed", ComponentUtils.copyOnClickText(Long.toString(biomeZoomSeed))));
            Zoom4Seed.sendFeedback(Component.translatable("commands.z4s:crack.startedCracking"));
            long[] resultPtr = new long[1];
            NativeHelper.ResultCode resultCode = NativeHelper.crack(biomeZoomSeed, Paths.get(path), resultPtr);
            switch (resultCode) {
                case SUCCESS -> Zoom4Seed.sendFeedback(Component.translatable("commands.z4s:crack.success", ComponentUtils.copyOnClickText(Long.toString(resultPtr[0]))));
                case NO_MATCH -> Zoom4Seed.sendFeedback(Component.translatable("commands.z4s:crack.noMatch").withStyle(ChatFormatting.RED));
                case FILE_NOT_FOUND -> Zoom4Seed.sendFeedback(Component.translatable("commands.z4s:crack.tableNotFound").withStyle(ChatFormatting.RED));
                case INCORRECT_TABLE_SIZE -> Zoom4Seed.sendFeedback(Component.translatable("commands.z4s:crack.incorrectTableSize").withStyle(ChatFormatting.RED));
                case MMAP_ERROR -> Zoom4Seed.sendFeedback(Component.translatable("commands.z4s:crack.mmapError").withStyle(ChatFormatting.RED));
                case UNKNOWN_ERROR -> Zoom4Seed.sendFeedback(Component.translatable("commands.z4s:crack.unknownError").withStyle(ChatFormatting.RED));
            }
        });
        return Command.SINGLE_SUCCESS;
    }
}
