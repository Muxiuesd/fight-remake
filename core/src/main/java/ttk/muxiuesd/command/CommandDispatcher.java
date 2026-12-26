package ttk.muxiuesd.command;

import com.badlogic.gdx.Gdx;

import java.util.*;

/** 命令注册、执行与 Tab 补全的统一入口。 */
public class CommandDispatcher {
    private Map<String, Command> commands = new LinkedHashMap<>();

    public void register (Command command) {
        if (command == null) throw new IllegalArgumentException("command must not be null");
        String name = command.getName();
        if (name == null || name.isBlank()) throw new IllegalArgumentException("command name must not be blank");
        String key = name.toLowerCase(Locale.ROOT);
        if (this.commands.containsKey(key)) throw new IllegalArgumentException("Duplicate command: " + key);
        this.commands.put(key, command);
    }

    public Command getCommand (String name) {
        return name == null ? null : this.commands.get(name.toLowerCase(Locale.ROOT));
    }

    public Collection<Command> getCommands () {
        return Collections.unmodifiableCollection(this.commands.values());
    }

    public List<String> getCommandNames () {
        return List.copyOf(this.commands.keySet());
    }

    public void dispatch (String input, CommandContext context, CommandFeedback feedback) {
        CommandParser.Result parsed = CommandParser.parse(input);
        if (parsed instanceof CommandParser.Invalid invalid) {
            feedback.error(invalid.message());
            return;
        }
        CommandParser.Parsed commandLine = (CommandParser.Parsed) parsed;
        Command command = this.commands.get(commandLine.name());
        if (command == null) {
            feedback.error("未知命令：/" + commandLine.name());
            return;
        }
        try {
            command.execute(context, new CommandArguments(commandLine.arguments()), feedback);
        } catch (CommandArgumentException exception) {
            feedback.error(exception.getMessage() + "\n用法：" + command.getUsage());
        } catch (RuntimeException exception) {
            Gdx.app.error("Commands", "Unexpected failure executing /" + commandLine.name(), exception);
            feedback.error("命令执行失败：内部错误");
        }
    }

    /**
     * 按文本和真实光标计算补全。只做解析和候选收集，不提交也不执行命令。
     * 当前词的整个范围 [start,end) 会被候选替换；无候选时返回 {@link CommandCompletion#EMPTY}。
     */
    public CommandCompletion complete (String text, int cursor, CommandContext context) {
        if (text == null) return CommandCompletion.EMPTY;
        int safeCursor = Math.max(0, Math.min(cursor, text.length()));
        int start = safeCursor;
        while (start > 0 && !Character.isWhitespace(text.charAt(start - 1))) start--;
        int end = safeCursor;
        while (end < text.length() && !Character.isWhitespace(text.charAt(end))) end++;
        String token = text.substring(start, end);
        String prefix = token.toLowerCase(Locale.ROOT);

        List<String> before = this.tokenize(text.substring(0, start));
        List<String> candidates = new ArrayList<>();
        if (before.isEmpty()) {
            if (!prefix.startsWith("/")) return CommandCompletion.EMPTY;
            for (String name : this.commands.keySet()) {
                String candidate = "/" + name;
                if (candidate.startsWith(prefix)) candidates.add(candidate);
            }
        } else {
            String commandName = before.get(0);
            if (!commandName.startsWith("/")) return CommandCompletion.EMPTY;
            Command command = this.commands.get(commandName.substring(1).toLowerCase(Locale.ROOT));
            if (command == null) return CommandCompletion.EMPTY;
            List<String> arguments = before.subList(1, before.size());
            try {
                List<String> offered = command.getSuggestions(context, arguments, arguments.size(), token);
                if (offered != null) {
                    for (String candidate : offered) {
                        if (candidate != null && candidate.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                            candidates.add(candidate);
                        }
                    }
                }
            } catch (RuntimeException exception) {
                Gdx.app.error("Commands", "Failed to complete /" + commandName, exception);
                return CommandCompletion.EMPTY;
            }
        }
        if (candidates.isEmpty()) return CommandCompletion.EMPTY;
        return new CommandCompletion(start, end, new ArrayList<>(new LinkedHashSet<>(candidates)));
    }

    private List<String> tokenize (String text) {
        List<String> tokens = new ArrayList<>();
        int index = 0;
        while (index < text.length()) {
            while (index < text.length() && Character.isWhitespace(text.charAt(index))) index++;
            if (index >= text.length()) break;
            int start = index;
            while (index < text.length() && !Character.isWhitespace(text.charAt(index))) index++;
            tokens.add(text.substring(start, index));
        }
        return tokens;
    }
}
