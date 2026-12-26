package ttk.muxiuesd.command;

import ttk.muxiuesd.system.PlayerSystem;
import ttk.muxiuesd.world.entity.player.GameMode;
import ttk.muxiuesd.world.entity.player.Player;

import java.util.List;
import java.util.Locale;

/** 显式切换当前单机玩家的游戏模式。 */
public final class GamemodeCommand implements Command {
    @Override
    public String getName () {
        return "gamemode";
    }

    @Override
    public String getUsage () {
        return "/gamemode <survival|creative>";
    }

    @Override
    public String getDescription () {
        return "切换当前世界的游戏模式";
    }

    @Override
    public void execute (CommandContext context, CommandArguments arguments, CommandFeedback feedback) {
        arguments.requireCount(1, 1);
        String raw = arguments.get(0);
        String id = raw.toLowerCase(Locale.ROOT);
        GameMode mode = null;
        for (GameMode candidate : GameMode.values()) {
            if (candidate.getId().equals(id)) {
                mode = candidate;
                break;
            }
        }
        if (mode == null) {
            throw new CommandArgumentException("未知的游戏模式：" + raw + "（可用：survival、creative）");
        }
        PlayerSystem system = context.getPlayerSystem();
        Player player = context.getPlayer();
        if (system == null || player == null) {
            feedback.error("命令执行失败：当前没有可用玩家");
            return;
        }
        system.setGameMode(mode);
        feedback.info("游戏模式已切换为：" + mode.getDisplayName());
    }

    @Override
    public List<String> getSuggestions (CommandContext context, List<String> arguments, int argumentIndex, String currentArgument) {
        if (argumentIndex == 0 && arguments.isEmpty()) {
            return List.of(GameMode.SURVIVAL.getId(), GameMode.CREATIVE.getId());
        }
        return List.of();
    }
}
