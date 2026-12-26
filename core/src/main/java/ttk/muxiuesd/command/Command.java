package ttk.muxiuesd.command;

import java.util.List;

/** 一条可注册的聊天命令。命令只通过反馈接口输出文字，不直接切屏或修改消息栏。 */
public interface Command {
    String getName ();

    String getUsage ();

    String getDescription ();

    void execute (CommandContext context, CommandArguments arguments, CommandFeedback feedback);

    /**
     * 为当前参数的最后一个词提供候选。仅在按 Tab 时调用，禁止产生副作用。
     *
     * @param arguments      已经解析出的完整命令调用参数（不含命令名）
     * @param argumentIndex  正在编辑的参数下标，从0开始
     * @param currentArgument 当前光标所在词的已输入部分
     */
    default List<String> getSuggestions (CommandContext context, List<String> arguments,
                                         int argumentIndex, String currentArgument) {
        return List.of();
    }
}
