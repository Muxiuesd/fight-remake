package ttk.muxiuesd.command;

/** 命令参数无效。属于预期内的用户输入错误，由命令入口转换为可读提示。 */
public class CommandArgumentException extends RuntimeException {
    public CommandArgumentException (String message) {
        super(message);
    }
}
