package ttk.muxiuesd.command;

import ttk.muxiuesd.system.TimeSystem;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** /time set <时间>：把当前世界时间设置为 day（0）或 night（12）。 */
public final class TimeCommand implements Command {
    private static final List<CommandParameter> PARAMETERS = List.of(
        CommandParameter.literal("set", "设置当前世界的时间"),
        CommandParameter.required("时间", "要设置到的时间（day 白天、night 夜晚）",
            (context, precedingArguments, currentArgument) ->
                precedingArguments.size() == 1 && precedingArguments.get(0).equalsIgnoreCase("set")
                    ? suggestTimes(currentArgument) : List.of())
    );

    @Override
    public String getDescription () {
        return "设置当前世界的时间";
    }

    @Override
    public List<CommandParameter> getParameters () {
        return PARAMETERS;
    }

    private static List<CommandSuggestion> suggestTimes (String currentArgument) {
        List<CommandSuggestion> suggestions = new ArrayList<>();
        if (SuggestionProvider.matchesPrefix("day", currentArgument)) {
            suggestions.add(new CommandSuggestion("day", "白天"));
        }
        if (SuggestionProvider.matchesPrefix("night", currentArgument)) {
            suggestions.add(new CommandSuggestion("night", "夜晚"));
        }
        return suggestions;
    }

    @Override
    public void execute (CommandContext context, CommandArguments arguments, CommandFeedback feedback) {
        arguments.requireCount(2, 2);
        String rawSubcommand = arguments.get(0);
        if (!rawSubcommand.equalsIgnoreCase("set")) {
            throw new CommandArgumentException("未知的时间子命令：" + rawSubcommand + "（可用：set）");
        }
        String rawTime = arguments.get(1);
        String timeId = rawTime.toLowerCase(Locale.ROOT);
        float time;
        String displayName;
        if (timeId.equals("day")) {
            time = 0f;
            displayName = "白天";
        } else if (timeId.equals("night")) {
            time = 12f;
            displayName = "夜晚";
        } else {
            throw new CommandArgumentException("未知的时间：" + rawTime + "（可用：day、night）");
        }
        TimeSystem system = context.getTimeSystem();
        if (system == null) {
            feedback.error("命令执行失败：时间系统不可用");
            return;
        }
        system.setGameTime(time);
        feedback.info("时间已设置为：" + displayName);
    }
}
