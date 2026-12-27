package kz.mod;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.Heightmap;

public class KzMod implements ModInitializer {
    public static final Identifier ANTHEM_ID = id("anthem");
    public static final SoundEvent ANTHEM = SoundEvent.createVariableRangeEvent(ANTHEM_ID);
    private static final Path CONFIG = FabricLoader.getInstance().getConfigDir().resolve("kzmod.txt");
    private static final int MAX_PER_PLAYER = 30;

    private static Block block;
    private static int minutes = 10;
    private static final Map<UUID, int[]> PLAYERS = new HashMap<>(); // {тиков в мире, блоков появилось}

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("kzmod", path);
    }

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.SOUND_EVENT, ANTHEM_ID, ANTHEM);

        ResourceKey<Block> blockKey = ResourceKey.create(Registries.BLOCK, id("kz_block"));
        block = Registry.register(BuiltInRegistries.BLOCK, blockKey,
                new KzBlock(BlockBehaviour.Properties.of().setId(blockKey).strength(1.0f).lightLevel(s -> 12)));
        ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, id("kz_block"));
        Registry.register(BuiltInRegistries.ITEM, itemKey,
                new BlockItem(block, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix()));

        load();
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            PLAYERS.clear();
            KzBlock.reset();
        });
        ServerTickEvents.END_SERVER_TICK.register(this::tick);

        CommandRegistrationCallback.EVENT.register((dispatcher, access, env) -> dispatcher.register(
                Commands.literal("kzblock")
                        .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(Commands.literal("off").executes(c -> {
                            set(0);
                            c.getSource().sendSuccess(() -> Component.literal("Появление блоков выключено."), true);
                            return 1;
                        }))
                        .then(Commands.argument("minutes", IntegerArgumentType.integer(1, 60)).executes(c -> {
                            int m = IntegerArgumentType.getInteger(c, "minutes");
                            set(m);
                            c.getSource().sendSuccess(() -> Component.literal("Блоки появятся через " + m + " мин."), true);
                            return 1;
                        }))));
    }

    private void tick(MinecraftServer server) {
        // вышедшие игроки начинают отсчёт заново
        PLAYERS.keySet().removeIf(uuid -> server.getPlayerList().getPlayer(uuid) == null);
        if (minutes == 0) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            int[] s = PLAYERS.computeIfAbsent(player.getUUID(), u -> new int[2]);
            int after = ++s[0] - minutes * 60 * 20;
            ServerLevel level = (ServerLevel) player.level();
            if (after < 0 || level.dimension() != Level.OVERWORLD) continue;
            if (s[1] == 0) {
                if (after % 20 == 0) for (int i = 0; i < 40 && s[1] < 10; i++) spawn(level, player, s);
            } else if (after % 1200 == 0 && s[1] < MAX_PER_PLAYER) {
                spawn(level, player, s);
            }
        }
    }

    // случайное место в прогруженном чанке рядом с игроком
    private void spawn(ServerLevel level, ServerPlayer player, int[] s) {
        RandomSource r = level.getRandom();
        int x = player.getBlockX() + r.nextInt(97) - 48;
        int z = player.getBlockZ() + r.nextInt(97) - 48;
        if (!level.getChunkSource().hasChunk(x >> 4, z >> 4)) return;
        BlockPos pos = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
        if (!level.getBlockState(pos.below()).isSolid() || !level.isEmptyBlock(pos)) return;
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        s[1]++;
    }

    private static void set(int value) {
        minutes = value;
        PLAYERS.clear();
        try {
            Files.writeString(CONFIG, Integer.toString(value));
        } catch (IOException e) {
            System.err.println("kzmod: не удалось сохранить настройку: " + e);
        }
    }

    private static void load() {
        try {
            if (Files.exists(CONFIG)) minutes = Integer.parseInt(Files.readString(CONFIG).trim());
        } catch (IOException | NumberFormatException e) {
            System.err.println("kzmod: не удалось прочитать настройку: " + e);
        }
    }
}
