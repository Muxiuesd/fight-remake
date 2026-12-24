package ttk.muxiuesd.key;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.math.Vector2;
import game.muxiuesd.bedrockcore.util.CameraUtil;
import game.muxiuesd.bedrockcore.util.CoordinateUtil;
import ttk.muxiuesd.render.camera.PlayerCamera;

import java.util.HashMap;
import java.util.HashSet;

/**
 * 按键映射（按键行为绑定）
 * <p>
 * 输入的时间语义都在这里：每帧渲染开始前调用 {@link #sample()} 采样一次全部绑定
 * 与鼠标世界坐标；每个 tick 开始时调用 {@link #beginTick()} 把采样期间挂起的
 * "刚按下"边沿交给这个 tick，tick 结束后 {@link #endTick()}。UI/菜单等帧阶段
 * 的 {@link KeyBinding#wasJustPressed()} 读到的则是当前帧的边沿。
 * TODO 解决按键冲突、一个按键多个绑定
 * */
public class InputBinding {
    private static final HashMap<String, KeyBinding> keyBindingMap = new HashMap<>();
    private static final HashMap<String, KeyBinding> buttonBindingMap = new HashMap<>();

    private static final HashMap<Integer, KeyBinding> keyToBinding = new HashMap<>();
    private static final HashMap<Integer, KeyBinding> buttonToBinding = new HashMap<>();

    private static boolean ticking = false;
    /** 当前屏幕是否独占输入；独占期间游戏绑定持续采样为未按下。 */
    private static boolean captured = false;
    /** 输入独占前或独占期间按下的按键，在物理松开前不能被普通采样重新识别。 */
    private static final HashSet<Integer> suppressedKeys = new HashSet<>();
    /** 与 suppressedKeys 作用相同，记录鼠标按键。 */
    private static final HashSet<Integer> suppressedButtons = new HashSet<>();
    private static final Vector2 mouseWorldPosition = new Vector2();
    private static final Vector2 mouseWindowPosition = new Vector2();

    /**
     * 注册按键定义的行为
     * */
    public static KeyBinding registerBinding (KeyBinding keyBinding) {
        if (keyBinding.getType() == KeyBinding.Type.Keyboard) {
            keyBindingMap.put(keyBinding.id, keyBinding);
            keyToBinding.put(keyBinding.getKeyCode(), keyBinding);
            return keyBinding;
        }else if (keyBinding.getType() == KeyBinding.Type.Mouse) {
            buttonBindingMap.put(keyBinding.id, keyBinding);
            buttonToBinding.put(keyBinding.getKeyCode(), keyBinding);
            return keyBinding;
        }
        throw new IllegalArgumentException("不合法的按键类型：" + keyBinding.getType());
    }

    /**
     * 更换绑定
     * */
    public static void moveBinding (String bindingId, KeyBinding.Type newType, int newKeycode) {
        KeyBinding keyBinding = keyBindingMap.get(bindingId);
        KeyBinding.Type oldType;
        if (keyBinding != null) {
            oldType = keyBinding.getType();
        }else {
            keyBinding = buttonBindingMap.get(bindingId);
            if (keyBinding != null) {
                oldType = keyBinding.getType();
            }else {
                throw new IllegalArgumentException("按键绑定id：" + bindingId + " 不存在！！！");
            }
        }

        if (oldType == KeyBinding.Type.Keyboard) {
            //键盘
            keyToBinding.remove(keyBinding.getKeyCode());
        }else {
            //鼠标
            buttonToBinding.remove(keyBinding.getKeyCode());
        }

        moveBinding(newKeycode, keyBinding);
    }
    /**
     * 移动绑定
     * @param newKeycode 绑定到的新的键位
     * @param keyBinding 被更换的绑定物
     * */
    public static void moveBinding (int newKeycode, KeyBinding keyBinding) {
        if (keyBinding.getType() == KeyBinding.Type.Keyboard) {
            keyToBinding.remove(keyBinding.getKeyCode());
            keyToBinding.put(newKeycode, keyBinding);
        }
        if (keyBinding.getType() == KeyBinding.Type.Mouse) {
            buttonToBinding.remove(keyBinding.getKeyCode());
            buttonToBinding.put(newKeycode, keyBinding);
        }
    }

    /**
     * 每帧渲染循环开头采样一次输入：全部绑定的按住状态/刚按下边沿，以及鼠标世界坐标。
     * 在 tick 开始前调用，保证 tick 读到的是离它最近的输入
     * */
    public static void sample () {
        if (captured) {
            //屏幕独占输入时，所有游戏绑定保持未按下，鼠标坐标也不再交给游戏逻辑。
            for (KeyBinding keyBinding : keyBindingMap.values()) {
                keyBinding.sample(false, false);
            }
            for (KeyBinding keyBinding : buttonBindingMap.values()) {
                keyBinding.sample(false, false);
            }
            rememberHeldBindings();
            mouseWorldPosition.setZero();
            mouseWindowPosition.setZero();
            return;
        }

        //只有物理松开才解除抑制，这样关闭聊天后的第一帧也不会把仍按住的键当成新输入。
        suppressedKeys.removeIf(code -> !Gdx.input.isKeyPressed(code));
        suppressedButtons.removeIf(code -> !Gdx.input.isButtonPressed(code));

        for (KeyBinding keyBinding : keyBindingMap.values()) {
            if (!suppressedKeys.contains(keyBinding.getKeyCode())) {
                sampleKeyboard(keyBinding);
            }else {
                keyBinding.sample(false, false);
            }
        }
        for (KeyBinding keyBinding : buttonBindingMap.values()) {
            if (!suppressedButtons.contains(keyBinding.getKeyCode())) {
                sampleMouse(keyBinding);
            }else {
                keyBinding.sample(false, false);
            }
        }
        mouseWorldPosition.set(CameraUtil.getMousePosForCamera(PlayerCamera.INSTANCE.getCamera()));
        mouseWindowPosition.set(CoordinateUtil.axeTransfer(Gdx.input.getX(), Gdx.input.getY()));
    }

    /**
     * 记录当前物理按下的已绑定按键。采样前和解除输入独占时都需要记录，
     * 保证跨过独占阶段的按压不会被重新算作一次新按下。
     */
    private static void rememberHeldBindings () {
        for (Integer code : keyToBinding.keySet()) {
            if (Gdx.input.isKeyPressed(code)) {
                suppressedKeys.add(code);
            }
        }
        for (Integer code : buttonToBinding.keySet()) {
            if (Gdx.input.isButtonPressed(code)) {
                suppressedButtons.add(code);
            }
        }
    }

    /**
     * 设置是否由当前UI屏幕独占输入。状态变化时清空旧边沿，
     * 并把切换瞬间仍按住的键继续抑制到物理松开。
     *
     * @param capture 是否独占输入
     */
    public static void setCaptured (boolean capture) {
        if (captured == capture) return;
        captured = capture;
        ticking = false;
        reset();
        suppressedKeys.clear();
        suppressedButtons.clear();
        rememberHeldBindings();
    }

    /**
     * 当前是否由UI屏幕独占输入。
     *
     * @return 独占期间所有游戏按键绑定均为未按下
     */
    public static boolean isCaptured () {
        return captured;
    }

    /**
     * 指定键盘按键当前是否应被游戏逻辑忽略（独占输入中或等待物理松开）。
     *
     * @param keycode 物理键盘按键码
     * @return 是否需要忽略
     */
    public static boolean isKeySuppressed (int keycode) {
        return captured || suppressedKeys.contains(keycode);
    }

    /**
     * 指定鼠标按键当前是否应被游戏逻辑忽略（独占输入中或等待物理松开）。
     *
     * @param button 鼠标按键码
     * @return 是否需要忽略
     */
    public static boolean isButtonSuppressed (int button) {
        return captured || suppressedButtons.contains(button);
    }

    private static void sampleKeyboard (KeyBinding keyBinding) {
        int code = keyBinding.getKeyCode();
        keyBinding.sample(Gdx.input.isKeyPressed(code), Gdx.input.isKeyJustPressed(code));
    }

    private static void sampleMouse (KeyBinding keyBinding) {
        int code = keyBinding.getKeyCode();
        keyBinding.sample(Gdx.input.isButtonPressed(code), Gdx.input.isButtonJustPressed(code));
    }

    /**
     * 一个 tick 开始：所有绑定取走此前挂起的按下边沿
     * */
    public static void beginTick () {
        ticking = true;
        for (KeyBinding keyBinding : keyBindingMap.values()) {
            keyBinding.beginTick();
        }
        for (KeyBinding keyBinding : buttonBindingMap.values()) {
            keyBinding.beginTick();
        }
    }

    /**
     * 一个 tick 结束：恢复帧阶段语义（UI/菜单的查询用当前帧边沿）
     * */
    public static void endTick () {
        ticking = false;
    }

    public static boolean isTicking () {
        return ticking;
    }

    /**
     * 清空输入状态与鼠标采样（切场景时调用）
     * */
    public static void reset () {
        ticking = false;
        for (KeyBinding keyBinding : keyBindingMap.values()) {
            keyBinding.reset();
        }
        for (KeyBinding keyBinding : buttonBindingMap.values()) {
            keyBinding.reset();
        }
        mouseWorldPosition.setZero();
        mouseWindowPosition.setZero();
    }

    /**
     * 最近一次采样时的鼠标世界坐标（供 tick 逻辑使用）
     * */
    public static Vector2 getMouseWorldPosition () {
        return new Vector2(mouseWorldPosition);
    }

    /**
     * 最近一次采样时的鼠标窗口坐标（相对窗口中心，供朝向等逻辑使用）
     * */
    public static Vector2 getMouseWindowPosition () {
        return new Vector2(mouseWindowPosition);
    }
}
