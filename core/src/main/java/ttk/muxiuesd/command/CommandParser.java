package ttk.muxiuesd.command;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 将聊天中提交的命令行解析成命令名与原始参数。
 * <p>只接受以斜杠开头、以普通空白分隔的形式；首词命令名转为小写，参数保留原始大小写。
 * 不支持引号、转义、选择器或表达式。</p>
 */
public class CommandParser {
    private CommandParser () {
    }

    public interface Result{
    }

    public record Parsed (String name, List<String> arguments) implements Result {
        public Parsed {
            arguments = List.copyOf(arguments);
        }
    }

    public record Invalid (String message) implements Result {
    }

    public static Result parse (String input) {
        if (input == null || input.isBlank()) {
            return new Invalid("命令不能为空");
        }
        String commandLine = input.strip();
        if (commandLine.charAt(0) != '/') {
            return new Invalid("命令必须以 / 开头");
        }

        List<String> tokens = new ArrayList<>();
        int index = 1;
        while (index < commandLine.length()) {
            while (index < commandLine.length() && Character.isWhitespace(commandLine.charAt(index))) index++;
            if (index >= commandLine.length()) break;
            int start = index;
            while (index < commandLine.length() && !Character.isWhitespace(commandLine.charAt(index))) index++;
            tokens.add(commandLine.substring(start, index));
        }
        if (tokens.isEmpty()) {
            return new Invalid("缺少命令名，请输入 /help 查看可用命令");
        }
        String name = tokens.get(0).toLowerCase(Locale.ROOT);
        return new Parsed(name, tokens.subList(1, tokens.size()));
    }
}
