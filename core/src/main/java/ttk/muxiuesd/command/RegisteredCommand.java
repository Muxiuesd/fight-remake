package ttk.muxiuesd.command;

import ttk.muxiuesd.Fight;
import ttk.muxiuesd.id.Identifier;

import java.util.List;
import java.util.Objects;

/**
 * 注册表中的命令条目。注册名字的命名空间由 Identifier 保存；
 * 属于游戏默认命名空间 fight 的命令输入时可省略前缀，用法也按省略前缀的写法显示。
 */
public record RegisteredCommand (Identifier id, Command command) {
    public RegisteredCommand {
        Objects.requireNonNull(id, "id must not be null");
        Objects.requireNonNull(command, "command must not be null");
    }

    public String getInputName () {
        String fullId = this.id.getID();
        String defaultNamespace = Fight.NAMESPACE + ":";
        return fullId.startsWith(defaultNamespace) ? fullId.substring(defaultNamespace.length()) : fullId;
    }

    public String getDescription () {
        return this.command.getDescription();
    }

    public List<CommandParameter> getParameters () {
        return this.command.getParameters();
    }

    /** 全部参数的完整语法都来自同一份参数列表，不再由各命令手写一份 usage。 */
    public String getUsage () {
        StringBuilder usage = new StringBuilder("/").append(this.getInputName());
        for (CommandParameter parameter : this.getParameters()) {
            usage.append(' ').append(parameter.getDisplayText());
        }
        return usage.toString();
    }
}
