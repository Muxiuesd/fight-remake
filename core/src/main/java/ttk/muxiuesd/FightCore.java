package ttk.muxiuesd;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Screen;
import game.muxiuesd.bedrockcore.app.GameCore;
import ttk.muxiuesd.config.GameSettings;
import ttk.muxiuesd.event.EventTypes;
import ttk.muxiuesd.interfaces.FixedTickable;
import ttk.muxiuesd.key.InputBinding;
import ttk.muxiuesd.key.KeyBindings;
import ttk.muxiuesd.lang.FI18N;
import ttk.muxiuesd.registry.Fonts;
import ttk.muxiuesd.render.RenderPipe;
import ttk.muxiuesd.render.RenderProcessorManager;
import ttk.muxiuesd.render.RenderProcessorsReg;
import ttk.muxiuesd.render.camera.GUICamera;
import ttk.muxiuesd.render.instance.GUIRenderProcessor;
import ttk.muxiuesd.render.shader.ShaderScheduler;
import ttk.muxiuesd.render.shader.ShadersReg;
import ttk.muxiuesd.screen.CreateNewWorldScreen;
import ttk.muxiuesd.screen.MainGameScreen;
import ttk.muxiuesd.screen.SettingsScreen;
import ttk.muxiuesd.screen.StartMenuScreen;
import ttk.muxiuesd.screen.WorldsMenuScreen;
import ttk.muxiuesd.system.game.GUISystem;
import ttk.muxiuesd.system.game.InputHandleSystem;
import ttk.muxiuesd.system.game.SpatialAudioSystem;
import ttk.muxiuesd.system.manager.GameSystemManager;
import ttk.muxiuesd.util.FixedTickClock;
import ttk.muxiuesd.util.Perf;
import ttk.muxiuesd.world.World;

/**
 * 游戏的核心类
 * */
public class FightCore extends GameCore {
    /**
     * 游戏核心，单例模式，全局只有一个实例
     * */
    private static FightCore gameInstance;
    public static FightCore getInstance() {
        if (gameInstance == null) {
            gameInstance = new FightCore();
        }
        return gameInstance;
    }
    private FightCore () {}

    public StartMenuScreen startMenuScreen;
    public WorldsMenuScreen worldsMenuScreen;
    public CreateNewWorldScreen createNewWorldScreen;
    public SettingsScreen settingsScreen;
    public MainGameScreen mainGameScreen;

    public GUIRenderProcessor guiRenderProcessor;

    /**
     * 固定节拍时钟：TPS、每 tick 的固定间隔、这一帧该跑几步逻辑帧都由它决定
     * */
    private FixedTickClock tickClock;
    private Screen lastScreen;

    @Override
    public void create() {
        this.coreInit();
        this.tickClock = new FixedTickClock(Fight.TARGET_TPS.getValue());

        this.guiRenderProcessor = new GUIRenderProcessor(
            GUICamera.INSTANCE.getCamera(),
            ShadersReg.DEFAULT_SHADER,
            10000
        );
        //GUI渲染处理器是最先注册的渲染处理器
        RenderProcessorManager.register(RenderProcessorsReg.GUI, this.guiRenderProcessor);

        //游戏界面初始化，在各自的screen里面注册各自需要的渲染处理器
        this.startMenuScreen = new StartMenuScreen();
        this.worldsMenuScreen = new WorldsMenuScreen();
        this.createNewWorldScreen = new CreateNewWorldScreen();
        this.settingsScreen = new SettingsScreen();
        this.mainGameScreen = new MainGameScreen();

        GameSystemManager.getInstance()
            .addSystem("InputHandleSystem", InputHandleSystem.getInstance())
            .addSystem("GUISystem", GUISystem.getInstance())
            .addSystem("SpatialAudioSystem", SpatialAudioSystem.getInstance())
        ;
        //延迟初始化游戏底层系统
        GameSystemManager.getInstance().initAllSystems();

        //最开始展现的是开始菜单屏幕界面
        setScreen(this.startMenuScreen);
    }

    public void coreInit () {
        /// 以下是整个游戏核心加载初始化的东西
        Fonts.init();
        FI18N.init();
        GameSettings.getInstance().load();
        EventTypes.init();

        //初始化着色器调度器
        ShaderScheduler.init();
        RenderPipe.init();
        //初始化底层游戏系统
        GameSystemManager.init();
    }

    @Override
    public void render () {
        //延迟交换游戏屏幕
        exchangeScreen();

        Screen activeScreen = getActiveScreen();
        if (activeScreen != this.lastScreen) {
            this.lastScreen = activeScreen;
            //切场景不把暂停期间的时间/输入边沿带进新场景
            this.tickClock.reset();
            InputBinding.reset();
        }

        float deltaTime = Gdx.graphics.getDeltaTime();

        Perf.begin();
        //帧首采样输入：tick 只读取采样结果，不直接读 libGDX 的帧输入状态
        Perf.start("input_sample");
        InputBinding.sample();
        Perf.stop();

        //逻辑帧更新：核心计算按固定节拍跑，每步 delta 恒为 tickSpan
        //跑几步由累加器按真实帧耗时决定；每个 tick 取走此前的输入边沿
        Perf.start("game_tick");
        int steps = this.tickClock.advance(deltaTime);
        float tickSpan = this.tickClock.getTickSpan();
        for (int i = 0; i < steps; i++) {
            InputBinding.beginTick();
            try {
                this.tickScreen(tickSpan);
            } finally {
                InputBinding.endTick();
            }
        }
        Perf.stop();

        //表现层更新：游戏系统（GUI、音频等）、屏幕（相机、粒子、UI、渲染）
        Perf.start("game_system_update");
        GameSystemManager.getInstance().update(deltaTime);
        Perf.stop();

        Perf.start("game_screen_update");
        updateScreen(deltaTime);
        Perf.stop();

        //游戏渲染部分
        //处理渲染管线
        Perf.start("game_render");
        RenderPipe.getInstance().handleGameRender();
        Perf.stop();

        Perf.end();

        //调试按键同样走统一采样，输入被UI独占时不会触发表演输出。
        if (KeyBindings.PlayerPositionPrint.wasJustPressed()) {
            System.out.println("------");
            Perf.RECORDER.getDataStack().forEach((data) -> {
                System.out.println("操作：" + data.getName() + " 耗时：" + data.getCostTime() + " 毫秒");
            });
            System.out.println("逻辑帧：步数=" + steps + " 固定步长=" + tickSpan + " 秒 TPS="
                + this.tickClock.getTicksPerSecond() + " 累计丢弃=" + this.tickClock.getDroppedRealTime() + " 秒");
            System.out.println("------");
        }
    }

    /**
     * 逻辑帧（tick）更新
     * <p>
     * 与 updateScreen 平级：updateScreen 用真实帧间隔做表现层更新，
     * 本方法用 {@link FixedTickClock} 给出的固定步长（1 / TPS）驱动全部模拟逻辑：
     * 输入消费、实体 AI、速度积分、位移与碰撞、方块实体、作物、世界交互。
     * 相机、粒子、UI、渲染等表现层仍然每帧在 update / render 里做
     * */
    public void tickScreen (float tickSpan) {
        if (this.getActiveScreen() instanceof FixedTickable fixedTickable) {
            fixedTickable.tick(tickSpan);
        }
    }

    /**
     * 获取固定节拍时钟：TPS 与每 tick 的时间间隔都由它持有
     * */
    public FixedTickClock getTickClock () {
        return this.tickClock;
    }

    /**
     * 修改逻辑帧频率，只影响后续的逻辑帧
     * */
    public void setTicksPerSecond (int ticksPerSecond) {
        this.tickClock.setTicksPerSecond(ticksPerSecond);
    }

    @Override
    public void resize (int width, int height) {        //通知渲染管线resize
        RenderPipe.getInstance().resize(width, height);
        super.resize(width, height);
    }

    @Override
    public void dispose() {
        super.dispose();
        GameSystemManager.getInstance().dispose();
        getActiveScreen().dispose();
    }

    /**
     * 获取当前的游戏世界
     * */
    public World getWorld () {
        if (this.mainGameScreen != null && this.worldIsRunning()) return this.mainGameScreen.getWorld();
        return null;
    }

    /**
     * 检测游戏世界是否运行
     * */
    public boolean worldIsRunning () {
        return getActiveScreen() == this.mainGameScreen;
    }
}
