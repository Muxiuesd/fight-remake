package ttk.muxiuesd.command;

import ttk.muxiuesd.system.TimeSystem;

import java.util.List;
import java.util.Locale;

/** 设置当前世界的一天内时间；只支持 day 与 night 两个目标。 */
public final class TimeCommand implements Command {
    @Override
    public String getName () {
        return "time";
    }

    @Override
    public String getUsage () {
        return "/time set <day|night>";
    }

    @Override
    public String getDescription () {
        return "设置当前世界的时间";
    }

    @Override
    public void execute (CommandContext context, CommandArguments arguments, CommandFeedback feedback) {
        arguments.requireCount(2, 2);
        if (!arguments.get(0).equalsIgnoreCase("set")) {
            throw new CommandArgumentException("未知的时间子命令：" + arguments.get(0) + "（可用：set）");
        }
        String target = arguments.get(1).toLowerCase(Locale.ROOT);
        float gameTime;
        String displayName;
        if (target.equals("day")) {
            gameTime = 0f;
            displayName = "白天";
        } else if (target.equals("night")) {
            gameTime = 12f;
            displayName = "夜晚";
        } else {
            throw new CommandArgumentException("未知的时间：" + arguments.get(1) + "（可用：day、night）");
        }
        TimeSystem system = context.getTimeSystem();
        if (system == null) {
            feedback.error("命令执行失败：时间系统不可用");
            return;
        }
        system.setGameTime(gameTime);
        feedback.info("时间已设置为：" + displayName);
    }

    @Override
    public List<String> getSuggestions (CommandContext context, List<String> arguments, int argumentIndex, String currentArgument) {
        if (argumentIndex == 0 && arguments.isEmpty()) return List.of("set");
        if (argumentIndex == 1 && arguments.size() == 1 && arguments.get(0).equalsIgnoreCase("set")) {
            return List.of("day", "night");
        }
        return List.of();
    }
}
