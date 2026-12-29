package ttk.muxiuesd.command;

import java.util.List;

/**
 * 一条可注册的聊天命令。命令的注册名由 Registries.COMMAND 的 Identifier 决定；
 * 命令只声明参数和执行逻辑，不自行保存名字、也不直接切屏或修改消息栏。
 */
public interface Command {
    String getDescription ();

    /** 参数按输入顺序排列；每个参数统一携带必填/可选、用法名称、说明与候选来源。 */
    List<CommandParameter> getParameters ();

    void execute (CommandContext context, CommandArguments arguments, CommandFeedback feedback);
}
