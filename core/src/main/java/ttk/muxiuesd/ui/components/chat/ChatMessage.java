package ttk.muxiuesd.ui.components.chat;

import java.util.concurrent.atomic.AtomicLong;

/**
 * 一条世界聊天消息。
 * <p>消息只保存发送者和原始正文；显示格式由 {@link #getDisplayText()} 统一生成。
 */
public class ChatMessage {
    /** 普通玩家消息、命令系统提示和命令系统错误；后两者直接显示正文。 */
    public enum Type {
        PLAYER,
        SYSTEM,
        ERROR
    }

    /** 单调递增的消息身份，不随旧消息被裁掉或列表下标变化而改变。 */
    private static final AtomicLong NEXT_ID = new AtomicLong();
    private final long id;
    private String sender;
    private String content;
    private final Type type;

    /**
     * 创建一条聊天消息。
     *
     * @param sender 发送者名称
     * @param content 已经规范化的消息正文
     */
    public ChatMessage (String sender, String content) {
        this(Type.PLAYER, sender, content);
    }

    private ChatMessage (Type type, String sender, String content) {
        this.id = NEXT_ID.incrementAndGet();
        this.type = type;
        this.sender = sender;
        this.content = content;
    }

    /**
     * 创建一条直接显示正文的系统消息。
     *
     * @param type 应为 {@link Type#SYSTEM} 或 {@link Type#ERROR}
     * @param content 系统反馈的原始正文
     */
    public static ChatMessage system (Type type, String content) {
        if (type == null || type == Type.PLAYER) {
            throw new IllegalArgumentException("system message type must be SYSTEM or ERROR");
        }
        return new ChatMessage(type, null, content);
    }

    /**
     * 消息的稳定身份，供同一条消息对应的UI组件和其它表现层关联使用。
     */
    public long getId () {
        return this.id;
    }

    public String getSender () {
        return this.sender;
    }

    public String getContent () {
        return this.content;
    }

    public Type getType () {
        return this.type;
    }

    /**
     * 获取消息在消息栏中展示的完整文本。
     *
     * @return 玩家消息格式固定为 {@code <Player>:消息}
     */
    public String getDisplayText () {
        if (this.type != Type.PLAYER) return this.content;
        return "<" + this.sender + ">:" + this.content;
    }
}
