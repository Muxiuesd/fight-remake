package ttk.muxiuesd.system;

import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.utils.Array;
import ttk.muxiuesd.command.CommandContext;
import ttk.muxiuesd.command.CommandDispatcher;
import ttk.muxiuesd.command.GamemodeCommand;
import ttk.muxiuesd.command.GiveCommand;
import ttk.muxiuesd.command.HelpCommand;
import ttk.muxiuesd.command.TeleportCommand;
import ttk.muxiuesd.command.TimeCommand;
import ttk.muxiuesd.interfaces.Tickable;
import ttk.muxiuesd.key.InputBinding;
import ttk.muxiuesd.key.KeyBindings;
import ttk.muxiuesd.render.camera.GUICamera;
import ttk.muxiuesd.system.abs.WorldSystem;
import ttk.muxiuesd.system.game.GUISystem;
import ttk.muxiuesd.ui.components.ChatHudOverlay;
import ttk.muxiuesd.ui.components.chat.ChatMessage;
import ttk.muxiuesd.ui.screen.ChatUIScreen;
import ttk.muxiuesd.ui.screen.PlayerHUDUIScreen;
import ttk.muxiuesd.world.World;

/**
 * 世界聊天系统，每个世界各持有一份。
 * <p>负责保存最近的消息、维护HUD消息栏的显示倒计时，并在帧更新阶段统一完成
 * 打开/关闭聊天界面的屏幕切换。输入阶段只记录打开请求，避免同一帧的输入在切屏后
 * 继续被其他系统读取。
 */
public class ChatSystem extends WorldSystem implements Tickable {
    /** 每个世界保存的聊天消息上限，超过时丢弃最旧的一条。 */
    public static final int MAX_MESSAGES = 128;
    public static final float MESSAGE_DISPLAY_SECONDS = 5f;
    public static final String DEFAULT_SENDER = "Player";

    private final Array<ChatMessage> messages = new Array<>();
    private float remainingDisplaySeconds;
    private boolean openRequested;
    private long revision;
    private ChatUIScreen chatScreen;
    private ChatHudOverlay hudOverlay;
    private CommandDispatcher commandDispatcher;
    private String pendingInitialText = "";

    public ChatSystem (World world) {
        super(world);
    }

    @Override
    public void initialize () {
        this.commandDispatcher = new CommandDispatcher();
        this.commandDispatcher.register(new HelpCommand(this.commandDispatcher));
        this.commandDispatcher.register(new GamemodeCommand());
        this.commandDispatcher.register(new TimeCommand());
        this.commandDispatcher.register(new TeleportCommand());
        this.commandDispatcher.register(new GiveCommand());

        this.chatScreen = new ChatUIScreen(this);

        this.hudOverlay = new ChatHudOverlay(this);
        this.syncHudOverlayAttachment();

        TimeSystem timeSystem = this.getManager().getSystem(TimeSystem.class);
        if (timeSystem != null) timeSystem.add(this);
    }

    @Override
    public void tick (World world, float delta) {
        if (this.openRequested || this.chatScreen == null) return;
        if (GUISystem.getInstance().getCurScreen() != PlayerSystem.PLAYER_HUD_SCREEN) return;
        //只有普通游戏输入状态下的回车才是打开聊天，避免独占界面中的输入触发。
        if (InputBinding.isCaptured()) return;
        if (KeyBindings.ChatOpen.wasJustPressed()) {
            this.pendingInitialText = "";
            this.openRequested = true;
        }
    }

    @Override
    public void update (float delta) {
        GUISystem guiSystem = GUISystem.getInstance();

        if (this.openRequested) {
            this.openRequested = false;
            String initialText = this.pendingInitialText;
            this.pendingInitialText = "";
            if (this.chatScreen != null
                && guiSystem.getCurScreen() == PlayerSystem.PLAYER_HUD_SCREEN
                && !InputBinding.isCaptured()) {
                guiSystem.setCurScreen(this.chatScreen);
                this.chatScreen.setInitialText(initialText);
                return;
            }
        }

        if (this.chatScreen != null && guiSystem.getCurScreen() == this.chatScreen) {
            String submitted = this.chatScreen.consumeSubmitRequest();
            if (submitted != null) {
                //先回到HUD，再写入消息，这样倒计时与HUD消息栏从本帧同时生效。
                guiSystem.setCurScreen(PlayerSystem.PLAYER_HUD_SCREEN);
                String content = submitted.strip();
                if (!content.isEmpty()) {
                    if (content.startsWith("/")) {
                        this.commandDispatcher.dispatch(content, new CommandContext(this.getWorld()),
                            (error, message) -> this.addMessage(error ? ChatMessage.Type.ERROR : ChatMessage.Type.SYSTEM, message));
                    } else {
                        this.addMessage(DEFAULT_SENDER, content);
                    }
                }
                return;
            }
            if (this.chatScreen.consumeCancelRequest()) {
                guiSystem.setCurScreen(PlayerSystem.PLAYER_HUD_SCREEN);
                return;
            }
            return;
        }

        if (guiSystem.getCurScreen() != PlayerSystem.PLAYER_HUD_SCREEN) return;
        this.remainingDisplaySeconds = Math.max(0f, this.remainingDisplaySeconds - delta);
        this.syncHudOverlayAttachment();
    }

    /** 请求在HUD中打开聊天界面，并在输入框获得焦点后预填指定文本。 */
    public void requestOpenWithPrefill (String initialText) {
        if (this.chatScreen == null || this.openRequested) return;
        if (GUISystem.getInstance().getCurScreen() != PlayerSystem.PLAYER_HUD_SCREEN) return;
        if (InputBinding.isCaptured()) return;
        this.pendingInitialText = initialText == null ? "" : initialText;
        this.openRequested = true;
    }

    /**
     * 追加一条消息并重置HUD消息栏的显示时间。最多保留最近 {@link #MAX_MESSAGES} 条。
     *
     * @param sender 发送者名称
     * @param content 消息正文，首尾空白会被去除；空白内容不会产生消息
     */
    public void addMessage (String sender, String content) {
        if (content == null) return;
        String normalized = content.strip();
        if (normalized.isEmpty()) return;
        if (sender == null || sender.isBlank()) sender = DEFAULT_SENDER;

        this.appendMessage(new ChatMessage(sender, normalized));
    }

    /**
     * 追加一条命令系统反馈，直接显示正文并重置HUD消息栏的显示时间。
     *
     * @param type 应为 {@link ChatMessage.Type#SYSTEM} 或 {@link ChatMessage.Type#ERROR}
     * @param content 反馈正文，首尾空白会被去除；空白内容不会产生消息
     */
    public void addMessage (ChatMessage.Type type, String content) {
        if (type == null || type == ChatMessage.Type.PLAYER) {
            throw new IllegalArgumentException("feedback message type must be SYSTEM or ERROR");
        }
        if (content == null) return;
        String normalized = content.strip();
        if (normalized.isEmpty()) return;
        this.appendMessage(ChatMessage.system(type, normalized));
    }

    private void appendMessage (ChatMessage message) {
        this.messages.add(message);
        while (this.messages.size > MAX_MESSAGES) {
            this.messages.removeIndex(0);
        }
        this.remainingDisplaySeconds = MESSAGE_DISPLAY_SECONDS;
        this.revision++;
        this.syncHudOverlayAttachment();
    }

    /**
     * 按HUD消息栏当前是否应该显示，把它挂到HUD屏幕上或真正从HUD屏幕移除。
     * <p>HUD屏幕的组件增删默认到下一次屏幕更新才结算；这里立即结算，
     * 让新消息从当前帧起可见，也让显示时间结束的当帧起组件就不再属于HUD。
     */
    private void syncHudOverlayAttachment () {
        PlayerHUDUIScreen hudScreen = PlayerSystem.PLAYER_HUD_SCREEN;
        if (this.hudOverlay == null || hudScreen == null) return;

        boolean shouldShow = !this.messages.isEmpty() && this.remainingDisplaySeconds > 0f;
        boolean attached = hudScreen.hasComponent(this.hudOverlay);
        if (shouldShow == attached) return;

        if (shouldShow) {
            //HUD未挂载本组件时不会收到resize，重新挂载前按当前视口刷新尺寸。
            OrthographicCamera camera = GUICamera.INSTANCE.getCamera();
            this.hudOverlay.resize(camera.viewportWidth, camera.viewportHeight);
            hudScreen.addComponent(this.hudOverlay);
        } else {
            hudScreen.removeComponent(this.hudOverlay);
        }
        hudScreen.handleDelayEvents();
    }

    /**
     * 获取本系统保存的消息，按从旧到新的顺序排列。
     * <p>返回的集合用于读取，不应由调用方修改。
     */
    public Array<ChatMessage> getMessages () {
        return this.messages;
    }

    /**
     * 聊天消息栏当前是否应该显示。
     * <p>正常HUD中只在这5秒显示倒计时内显示；打开聊天输入界面时始终显示已有记录，
     * 使已经超时隐藏的消息也能在输入时回看。
     */
    public boolean isMessageBarVisible () {
        if (this.messages.size == 0) return false;
        if (this.remainingDisplaySeconds > 0f) return true;
        return this.chatScreen != null && GUISystem.getInstance().getCurScreen() == this.chatScreen;
    }

    public float getRemainingDisplaySeconds () {
        return this.remainingDisplaySeconds;
    }

    /**
     * 消息记录版本，每次新增消息递增，用于让HUD缓存失效。
     */
    public long getRevision () {
        return this.revision;
    }

    /**
     * 获取聊天输入界面，供测试或上层逻辑检查界面状态。
     */
    public ChatUIScreen getChatScreen () {
        return this.chatScreen;
    }

    public CommandDispatcher getCommandDispatcher () {
        return this.commandDispatcher;
    }

    @Override
    public void dispose () {
        TimeSystem timeSystem = this.getManager().getSystem(TimeSystem.class);
        if (timeSystem != null) timeSystem.remove(this);
        this.openRequested = false;
        this.pendingInitialText = "";
        this.remainingDisplaySeconds = 0f;
        this.messages.clear();
        this.syncHudOverlayAttachment();
    }
}
