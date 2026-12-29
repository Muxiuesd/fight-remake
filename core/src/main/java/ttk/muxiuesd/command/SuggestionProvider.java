package ttk.muxiuesd.command;

import java.util.List;
import java.util.Locale;

/**
 * 为某个命令参数提供候选项。实现只能读取游戏状态，不能执行命令或修改世界。
 * 实现负责按当前输入文本筛选候选；返回的 value 必须是 Tab 后写入的完整值。
 */
@FunctionalInterface
public interface SuggestionProvider {
    SuggestionProvider NONE = (context, precedingArguments, currentArgument) -> List.of();

    List<CommandSuggestion> getSuggestions (CommandContext context, List<String> precedingArguments,
                                           String currentArgument);

    /** 枚举值、命令名等候选统一使用大小写不敏感的前缀筛选。 */
    static boolean matchesPrefix (String candidate, String typed) {
        return candidate.toLowerCase(Locale.ROOT).startsWith(typed.toLowerCase(Locale.ROOT));
    }
}
