package dev.xpple.zoom4seed.commands;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import dev.xpple.zoom4seed.NativeHelper;
import dev.xpple.zoom4seed.Zoom4Seed;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.MutableComponent;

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
            sendFeedback(Component.translatable("commands.z4s:crack.detectedBiomeZoomSeed", ComponentUtils.copyOnClickText(Long.toString(biomeZoomSeed))));
            sendFeedback(Component.translatable("commands.z4s:crack.startedCracking"));
            long[] resultPtr = new long[1];
            NativeHelper.ResultCode resultCode = NativeHelper.crack(biomeZoomSeed, Paths.get(path), resultPtr);
            switch (resultCode) {
                case SUCCESS -> sendFeedback(Component.translatable("commands.z4s:crack.success", ComponentUtils.copyOnClickText(Long.toString(resultPtr[0]))));
                case NO_MATCH -> sendFeedback(Component.translatable("commands.z4s:crack.noMatch").withStyle(ChatFormatting.RED));
                case FILE_NOT_FOUND -> sendFeedback(Component.translatable("commands.z4s:crack.tableNotFound").withStyle(ChatFormatting.RED));
                case INCORRECT_TABLE_SIZE -> sendFeedback(Component.translatable("commands.z4s:crack.incorrectTableSize").withStyle(ChatFormatting.RED));
                case MMAP_ERROR -> sendFeedback(Component.translatable("commands.z4s:crack.mmapError").withStyle(ChatFormatting.RED));
                case UNKNOWN_ERROR -> sendFeedback(Component.translatable("commands.z4s:crack.unknownError").withStyle(ChatFormatting.RED));
            }
        });
        return Command.SINGLE_SUCCESS;
    }

    private static void sendFeedback(Component component) {
        MutableComponent prefix = ComponentUtils.wrapInSquareBrackets(Component.literal(Zoom4Seed.MOD_ID).withStyle(ChatFormatting.DARK_AQUA));
        Component prefixed = prefix.append(" ").append(component);
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            Zoom4Seed.LOGGER.info(prefixed.getString());
            return;
        }
        Minecraft.getInstance().schedule(() -> player.sendSystemMessage(prefixed));
    }
}
