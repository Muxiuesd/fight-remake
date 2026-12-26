package ttk.muxiuesd.command;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 显示全部命令，或查看某一条命令的用法与说明。 */
public final class HelpCommand implements Command {
    private final CommandDispatcher dispatcher;

    public HelpCommand (CommandDispatcher dispatcher) {
        this.dispatcher = dispatcher;
    }

    @Override
    public String getName () {
        return "help";
    }

    @Override
    public String getUsage () {
        return "/help [命令]";
    }

    @Override
    public String getDescription () {
        return "查看可用命令或某条命令的用法";
    }

    @Override
    public void execute (CommandContext context, CommandArguments arguments, CommandFeedback feedback) {
        arguments.requireCount(0, 1);
        if (arguments.isEmpty()) {
            List<String> lines = new ArrayList<>();
            lines.add("可用命令：");
            for (Command command : this.dispatcher.getCommands()) {
                lines.add(command.getUsage() + " - " + command.getDescription());
            }
            feedback.info(String.join("\n", lines));
            return;
        }
        String requested = arguments.get(0);
        String name = requested.startsWith("/") ? requested.substring(1) : requested;
        Command command = this.dispatcher.getCommand(name);
        if (command == null) {
            feedback.error("未知命令：/" + name.toLowerCase(Locale.ROOT));
            return;
        }
        feedback.info("命令：/" + name.toLowerCase(Locale.ROOT)
            + "\n用法：" + command.getUsage()
            + "\n说明：" + command.getDescription());
    }

    @Override
    public List<String> getSuggestions (CommandContext context, List<String> arguments, int argumentIndex, String currentArgument) {
        if (argumentIndex == 0 && arguments.isEmpty() && !currentArgument.contains(" ")) {
            List<String> names = this.dispatcher.getCommandNames();
            if (!currentArgument.startsWith("/")) return names;
            List<String> slashNames = new ArrayList<>();
            for (String name : names) slashNames.add("/" + name);
            return slashNames;
        }
        return List.of();
    }
}
