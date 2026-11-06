package dev.xpple.zoom4seed;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.logging.LogUtils;
import dev.xpple.zoom4seed.commands.CheckBiomeCommand;
import dev.xpple.zoom4seed.commands.CrackCommand;
import dev.xpple.zoom4seed.commands.InferCommand;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.MutableComponent;
import org.slf4j.Logger;

public class Zoom4Seed implements ClientModInitializer {

    public static final String MOD_ID = "zoom4seed";
    public static final Logger LOGGER = LogUtils.getLogger();

    public static final ModContainer MOD_CONTAINER = FabricLoader.getInstance().getModContainer(Zoom4Seed.MOD_ID).orElseThrow();

    @Override
    public void onInitializeClient() {
        ClientCommandRegistrationCallback.EVENT.register(Zoom4Seed::registerCommands);
    }

    private static void registerCommands(CommandDispatcher<FabricClientCommandSource> dispatcher, CommandBuildContext commandBuildContext) {
        CrackCommand.register(dispatcher);
        InferCommand.register(dispatcher);
        CheckBiomeCommand.register(dispatcher);
    }

    public static void sendFeedback(Component component) {
        MutableComponent prefix = ComponentUtils.wrapInSquareBrackets(Component.literal(MOD_ID).withStyle(ChatFormatting.DARK_AQUA));
        Component prefixed = prefix.append(" ").append(component);
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            LOGGER.info(prefixed.getString());
            return;
        }
        Minecraft.getInstance().schedule(() -> player.sendSystemMessage(prefixed));
    }
}
