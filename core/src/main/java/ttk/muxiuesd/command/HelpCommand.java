package ttk.muxiuesd.command;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** /help [命令]：列出注册表中的命令，或查询一条注册命令的用法说明。 */
public final class HelpCommand implements Command {
    private static final List<CommandParameter> PARAMETERS = List.of(
        CommandParameter.optional("命令", "要查看用法的命令名；省略时列出全部可用命令",
            (context, precedingArguments, currentArgument) -> suggestCommands(currentArgument))
    );

    @Override
    public String getDescription () {
        return "查看可用命令或某条命令的用法";
    }

    @Override
    public List<CommandParameter> getParameters () {
        return PARAMETERS;
    }

    private static List<CommandSuggestion> suggestCommands (String currentArgument) {
        List<CommandSuggestion> suggestions = new ArrayList<>();
        for (RegisteredCommand command : CommandDispatcher.INSTANCE.getCommands()) {
            if (SuggestionProvider.matchesPrefix(command.getInputName(), currentArgument)) {
                suggestions.add(new CommandSuggestion(command.getInputName(), command.getDescription()));
            }
        }
        return suggestions;
    }

    @Override
    public void execute (CommandContext context, CommandArguments arguments, CommandFeedback feedback) {
        arguments.requireCount(0, 1);
        if (arguments.isEmpty()) {
            StringBuilder text = new StringBuilder("可用命令：");
            for (RegisteredCommand command : CommandDispatcher.INSTANCE.getCommands()) {
                text.append('\n').append(command.getUsage()).append(" - ").append(command.getDescription());
            }
            feedback.info(text.toString());
            return;
        }

        String requested = arguments.get(0);
        String name = requested.startsWith("/") ? requested.substring(1) : requested;
        RegisteredCommand command = CommandDispatcher.INSTANCE.getCommand(name);
        if (command == null) {
            feedback.error("未知命令：/" + name.toLowerCase(Locale.ROOT));
            return;
        }
        feedback.info("命令：/" + command.getInputName()
            + "\n用法：" + command.getUsage()
            + "\n说明：" + command.getDescription());
    }
}
