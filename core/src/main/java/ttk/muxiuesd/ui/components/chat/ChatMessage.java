package ttk.muxiuesd.ui.components.chat;

import java.util.concurrent.atomic.AtomicLong;

/**
 * 一条世界聊天消息。
 * <p>消息只保存发送者和原始正文；显示格式由 {@link #getDisplayText()} 统一生成。
 */
public class ChatMessage {
    /** 单调递增的消息身份，不随旧消息被裁掉或列表下标变化而改变。 */
    private static final AtomicLong NEXT_ID = new AtomicLong();
    private final long id;
    private String sender;
    private String content;

    /**
     * 创建一条聊天消息。
     *
     * @param sender 发送者名称
     * @param content 已经规范化的消息正文
     */
    public ChatMessage (String sender, String content) {
        this.id = NEXT_ID.incrementAndGet();
        this.sender = sender;
        this.content = content;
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

    /**
     * 获取消息在消息栏中展示的完整文本。
     *
     * @return 玩家消息格式固定为 {@code <Player>:消息}
     */
    public String getDisplayText () {
        return "<" + this.sender + ">:" + this.content;
    }
}
