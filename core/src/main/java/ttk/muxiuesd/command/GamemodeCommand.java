package ttk.muxiuesd.command;

import ttk.muxiuesd.world.entity.player.GameMode;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** /gamemode <模式>：通过 PlayerSystem 的显式 setter 设置当前玩家游戏模式。 */
public final class GamemodeCommand implements Command {
    private static final List<CommandParameter> PARAMETERS = List.of(
        CommandParameter.required("模式", "要切换到的游戏模式（survival 生存模式、creative 创造模式）",
            (context, precedingArguments, currentArgument) -> suggestModes(currentArgument))
    );

    @Override
    public String getDescription () {
        return "切换当前世界的游戏模式";
    }

    @Override
    public List<CommandParameter> getParameters () {
        return PARAMETERS;
    }

    private static List<CommandSuggestion> suggestModes (String currentArgument) {
        List<CommandSuggestion> suggestions = new ArrayList<>();
        for (GameMode mode : GameMode.values()) {
            if (SuggestionProvider.matchesPrefix(mode.getId(), currentArgument)) {
                suggestions.add(new CommandSuggestion(mode.getId(), mode.getDisplayName()));
            }
        }
        return suggestions;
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
        if (context.getPlayerSystem() == null || context.getPlayer() == null) {
            feedback.error("命令执行失败：当前没有可用玩家");
            return;
        }
        context.getPlayerSystem().setGameMode(mode);
        feedback.info("游戏模式已切换为：" + mode.getDisplayName());
    }
}
