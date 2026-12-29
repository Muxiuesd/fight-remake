package ttk.muxiuesd.command;

import com.badlogic.gdx.Gdx;
import ttk.muxiuesd.Fight;
import ttk.muxiuesd.id.Identifier;
import ttk.muxiuesd.registrant.Registries;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 解析并执行聊天命令。命令只从游戏注册表 Registries.COMMAND 实时查找，
 * 因此帮助、根候选以及之后注册的命令无需再同步任何独立命令表。
 */
public final class CommandDispatcher {
    public static final CommandDispatcher INSTANCE = new CommandDispatcher();

    private CommandDispatcher () {
    }

    /**
     * 玩家输入的命令名：默认命名空间 fight 可以省略，其他命名空间必须写全名。
     * 命名空间部分不区分大小写，找到注册项后仍以注册表的 Identifier 为权威。
     */
    public RegisteredCommand getCommand (String name) {
        if (name == null || name.isBlank()) return null;
        String normalized = name.toLowerCase(Locale.ROOT);
        String registeredId = normalized.indexOf(':') >= 0 ? normalized : Fight.NAMESPACE + ":" + normalized;
        Command command = Registries.COMMAND.getOrNull(registeredId);
        if (command == null) return null;
        return new RegisteredCommand(Identifier.of(registeredId), command);
    }

    public List<RegisteredCommand> getCommands () {
        List<RegisteredCommand> commands = new ArrayList<>();
        for (Map.Entry<Identifier, Command> entry : Registries.COMMAND.getMap().entrySet()) {
            commands.add(new RegisteredCommand(entry.getKey(), entry.getValue()));
        }
        return List.copyOf(commands);
    }

    public List<String> getCommandNames () {
        List<String> names = new ArrayList<>();
        for (RegisteredCommand command : this.getCommands()) {
            names.add(command.getInputName());
        }
        return List.copyOf(names);
    }

    /** 根命令名的补全候选，始终与注册表的当前内容一致。 */
    public List<CommandSuggestion> getRootSuggestions (String currentArgument) {
        List<CommandSuggestion> suggestions = new ArrayList<>();
        for (RegisteredCommand command : this.getCommands()) {
            if (SuggestionProvider.matchesPrefix(command.getInputName(), currentArgument)) {
                suggestions.add(new CommandSuggestion(command.getInputName(), command.getDescription()));
            }
        }
        return suggestions;
    }

    public void dispatch (String input, CommandContext context, CommandFeedback feedback) {
        CommandParser.Result parsed = CommandParser.parse(input);
        if (parsed instanceof CommandParser.Invalid invalid) {
            feedback.show(true, invalid.message());
            return;
        }
        CommandParser.Parsed commandLine = (CommandParser.Parsed) parsed;
        RegisteredCommand registered = this.getCommand(commandLine.name());
        if (registered == null) {
            feedback.show(true, "未知命令：/" + commandLine.name());
            return;
        }
        Command command = registered.command();
        CommandArguments arguments = new CommandArguments(commandLine.arguments());
        try {
            command.execute(context, arguments, feedback);
        } catch (CommandArgumentException exception) {
            feedback.show(true, exception.getMessage() + "\n用法：" + registered.getUsage());
        } catch (RuntimeException exception) {
            Gdx.app.error("Commands", "Unexpected failure executing /" + commandLine.name(), exception);
            feedback.show(true, "命令执行失败：内部错误");
        }
    }
}
