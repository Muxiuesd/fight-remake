package ttk.muxiuesd.command;

import ttk.muxiuesd.system.ChunkSystem;
import ttk.muxiuesd.util.ChunkPosition;
import ttk.muxiuesd.world.chunk.Chunk;
import ttk.muxiuesd.world.entity.player.Player;

import java.math.BigDecimal;

/** 将当前玩家传送到二维世界坐标；只有目标区块可用时才修改玩家位置。 */
public final class TeleportCommand implements Command {
    @Override
    public String getName () {
        return "tp";
    }

    @Override
    public String getUsage () {
        return "/tp <x> <y>";
    }

    @Override
    public String getDescription () {
        return "传送玩家到指定的世界坐标";
    }

    @Override
    public void execute (CommandContext context, CommandArguments arguments, CommandFeedback feedback) {
        arguments.requireCount(2, 2);
        float x = arguments.requireCoordinate(0);
        float y = arguments.requireCoordinate(1);
        Player player = context.getPlayer();
        ChunkSystem chunkSystem = context.getChunkSystem();
        if (player == null || chunkSystem == null) {
            feedback.error("传送失败：当前世界或玩家不可用");
            return;
        }

        ChunkPosition targetChunk = chunkSystem.getChunkPos(x, y);
        Chunk target = chunkSystem.loadChunkBlocking(targetChunk);
        if (target == null) {
            feedback.error("传送失败：目标区块未能加载");
            return;
        }
        player.setPosition(x, y);
        player.setVelocity(0f, 0f);
        player.syncPrevPosition();
        feedback.info("已传送到坐标：[" + formatCoordinate(x) + ", " + formatCoordinate(y) + "]");
    }

    private static String formatCoordinate (float coordinate) {
        return new BigDecimal(Float.toString(coordinate)).stripTrailingZeros().toPlainString();
    }
}
