package ttk.muxiuesd.command;

/** 命令向聊天栏反馈结果的出口；错误和普通结果最终都写入同一份聊天记录。 */
@FunctionalInterface
public interface CommandFeedback {
    void show (boolean error, String message);

    default void info (String message) {
        this.show(false, message);
    }

    default void error (String message) {
        this.show(true, message);
    }
}
