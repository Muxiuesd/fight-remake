package ttk.muxiuesd.key;

/**
 * 按键绑定，键盘或鼠标的按键
 * <p>
 * 输入由 {@link InputBinding} 每帧采样一次，tick 开始时把边沿移交给下一个 tick。
 * {@link #wasPressed()} 返回最近一次采样的按住状态；
 * {@link #wasJustPressed()} 在 tick 内回答"是否有一次按下属于这个 tick"，
 * 在帧阶段（UI、菜单、表现层）回答"这一帧是否刚按下"，与 libGDX 的帧语义一致。
 * */
public class KeyBinding {
    public enum Type{
        Keyboard, Mouse
    }

    public String id;
    public String name;

    private Type type;
    private int keyCode;

    /// 最近一次采样到的按住状态
    private boolean pressed = false;
    /// 当前帧的刚按下边沿（帧阶段查询用）
    private boolean justPressedFrame = false;
    /// 已采样到、尚未交给任何 tick 的按下边沿
    private boolean justPressedPending = false;
    /// 当前 tick 的按下边沿
    private boolean justPressedTick = false;

    public KeyBinding (String id, String name, Type type, int keyCode) {
        this.id = id;
        this.name = name;
        this.type = type;
        this.keyCode = keyCode;
    }

    public int getKeyCode () {
        return this.keyCode;
    }

    /**
     * 更换绑定的按键
     * */
    public void changeKeyCode (Type newType, int newKeyCode) {
        if (this.keyCode == newKeyCode) return;

        InputBinding.moveBinding(this.id, newType, newKeyCode);
        this.keyCode = newKeyCode;
    }

    /**
     * 按键是否处于按住状态（最近一次采样的结果）
     * */
    public boolean wasPressed() {
        return this.pressed;
    }

    /**
     * 按键是否刚被按下：tick 内为本 tick 的边沿，帧阶段为这一帧的边沿。
     * 读取不消费，同一 tick / 同一帧内的多个查询者看到同一个结果
     * */
    public boolean wasJustPressed() {
        return InputBinding.isTicking() ? this.justPressedTick : this.justPressedFrame;
    }

    /// 每帧采样一次：更新按住状态与帧边沿，并把新边沿挂起到下一个 tick
    void sample (boolean pressed, boolean justPressed) {
        this.pressed = pressed;
        this.justPressedFrame = justPressed;
        if (justPressed) this.justPressedPending = true;
    }

    /// 一个 tick 开始：取走此前挂起的边沿，供本 tick 的所有查询者使用
    void beginTick () {
        this.justPressedTick = this.justPressedPending;
        this.justPressedPending = false;
    }

    /// 切场景时清空全部状态
    void reset () {
        this.pressed = false;
        this.justPressedFrame = false;
        this.justPressedPending = false;
        this.justPressedTick = false;
    }

    public Type getType () {
        return this.type;
    }

    public void setType (Type type) {
        if (this.type == type) return;
        this.type = type;
    }
}
