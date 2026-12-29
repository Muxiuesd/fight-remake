package ttk.muxiuesd.command;

import ttk.muxiuesd.system.ChunkSystem;
import ttk.muxiuesd.world.entity.player.Player;

import java.math.BigDecimal;
import java.util.List;

/** /tp <x> <y>：仅支持十进制有限数的二维绝对坐标；目标区块加载成功后才移动玩家。 */
public final class TeleportCommand implements Command {
    private static final List<CommandParameter> PARAMETERS = List.of(
        CommandParameter.required("x", "横向绝对坐标（十进制数字，例如 120.5）", SuggestionProvider.NONE),
        CommandParameter.required("y", "纵向绝对坐标（十进制数字，例如 -32）", SuggestionProvider.NONE)
    );

    @Override
    public String getDescription () {
        return "传送玩家到指定的世界坐标";
    }

    @Override
    public List<CommandParameter> getParameters () {
        return PARAMETERS;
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
        chunkSystem.loadChunkBlocking(chunkSystem.getChunkPos(x, y));
        if (chunkSystem.getChunk(chunkSystem.getChunkPos(x, y)) == null) {
            feedback.error("传送失败：目标区块未能加载");
            return;
        }
        player.setPosition(x, y);
        player.setVelocity(0f, 0f);
        player.syncPrevPosition();
        feedback.info("已传送到坐标：[" + format(x) + ", " + format(y) + "]");
    }

    private static String format (float coordinate) {
        return new BigDecimal(Float.toString(coordinate)).stripTrailingZeros().toPlainString();
    }
}
