package kz.mod;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public class KzBlock extends Block {
    private static final int ANTHEM_TICKS = 110 * 20;
    // какие блоки сейчас играют и до какого тика
    private static final Map<GlobalPos, Long> PLAYING = new HashMap<>();

    public KzBlock(Properties properties) {
        super(properties);
    }

    public static void reset() {
        PLAYING.clear();
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (!level.isClientSide()) level.scheduleTick(pos, this, 20);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        long now = level.getGameTime();
        PLAYING.values().removeIf(end -> end <= now);
        // если рядом уже играет другой блок, ждём, чтобы не было каши
        boolean busy = PLAYING.keySet().stream().anyMatch(
                g -> g.dimension() == level.dimension() && g.pos().closerThan(pos, 48));
        if (busy) {
            level.scheduleTick(pos, this, 100);
            return;
        }
        level.playSound(null, pos, KzMod.ANTHEM, SoundSource.RECORDS, 2.0f, 1.0f);
        PLAYING.put(GlobalPos.of(level.dimension(), pos.immutable()), now + ANTHEM_TICKS);
        level.scheduleTick(pos, this, ANTHEM_TICKS + 40);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        if (PLAYING.remove(GlobalPos.of(level.dimension(), pos)) == null) return;
        for (ServerPlayer player : level.players()) {
            if (player.blockPosition().closerThan(pos, 64)) {
                player.connection.send(new ClientboundStopSoundPacket(KzMod.ANTHEM_ID, SoundSource.RECORDS));
            }
        }
    }
}
