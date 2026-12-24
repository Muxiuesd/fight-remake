package ttk.muxiuesd.ui.components.chat;

/**
 * 一条世界聊天消息。
 * <p>消息只保存发送者和原始正文；显示格式由 {@link #getDisplayText()} 统一生成。
 */
public class ChatMessage {
    private String sender;
    private String content;

    /**
     * 创建一条聊天消息。
     *
     * @param sender 发送者名称
     * @param content 已经规范化的消息正文
     */
    public ChatMessage (String sender, String content) {
        this.sender = sender;
        this.content = content;
    }

    public String getSender () {
        return this.sender;
    }

    public String getContent () {
        return this.content;
    }

    /**
     * 获取消息在消息栏中展示的完整文本。
     *
     * @return 玩家消息格式固定为 {@code <Player>:消息}
     */
    public String getDisplayText () {
        return "<" + this.sender + ">:" + this.content;
    }
}
