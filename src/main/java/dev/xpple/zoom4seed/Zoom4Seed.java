package dev.xpple.zoom4seed;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.logging.LogUtils;
import dev.xpple.zoom4seed.commands.CrackCommand;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.commands.CommandBuildContext;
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
    }
}
