package ttk.muxiuesd;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import game.muxiuesd.bedrockcore.app.GameCore;
import ttk.muxiuesd.event.EventTypes;
import ttk.muxiuesd.interfaces.FixedTickable;
import ttk.muxiuesd.lang.FI18N;
import ttk.muxiuesd.registry.Fonts;
import ttk.muxiuesd.render.RenderPipe;
import ttk.muxiuesd.render.RenderProcessorManager;
import ttk.muxiuesd.render.RenderProcessorsReg;
import ttk.muxiuesd.render.camera.GUICamera;
import ttk.muxiuesd.render.instance.GUIRenderProcessor;
import ttk.muxiuesd.render.shader.ShaderScheduler;
import ttk.muxiuesd.render.shader.ShadersReg;
import ttk.muxiuesd.screen.MainGameScreen;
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
    public MainGameScreen mainGameScreen;

    public GUIRenderProcessor guiRenderProcessor;

    /**
     * 固定节拍时钟：TPS、每 tick 的固定间隔、这一帧该跑几步逻辑帧都由它决定
     * */
    private final FixedTickClock tickClock = new FixedTickClock();

    @Override
    public void create() {
        this.coreInit();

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
        this.mainGameScreen = new MainGameScreen();

        GameSystemManager.getInstance()
            .addSystem("InputHandleSystem", InputHandleSystem.getInstance())
            .addSystem("GUISystem", GUISystem.getInstance())
            .addSystem("SpatialAudioSystem", SpatialAudioSystem.getInstance())
        ;
        //延迟初始化游戏底层系统
        GameSystemManager.getInstance().initAllSystems();

        //setScreen(this.mainGameScreen);
        setScreen(this.startMenuScreen);
    }

    public void coreInit () {
        /// 以下是整个游戏核心加载初始化的东西
        Fonts.init();
        FI18N.init();
        EventTypes.init();
        //RegistrantGroup.init();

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

        float deltaTime = Gdx.graphics.getDeltaTime();

        Perf.begin();
        //游戏系统的更新
        Perf.start("game_system_update");
        GameSystemManager.getInstance().update(deltaTime);
        Perf.stop();

        //screen的更新
        Perf.start("game_screen_update");
        updateScreen(deltaTime);
        Perf.stop();

        //逻辑帧更新：核心计算按固定节拍跑，帧率高低与掉帧都不改变它的语义
        //跑几步由累加器按真实帧耗时决定，每步传入的是这一步应当代表的真实时间
        Perf.start("game_tick");
        int steps = this.tickClock.advance(deltaTime);
        float stepDelta = this.tickClock.getStepDelta();
        for (int i = 0; i < steps; i++) {
            this.tickScreen(stepDelta);
        }
        Perf.stop();

        //游戏渲染部分
        //处理渲染管线
        Perf.start("game_render");
        RenderPipe.getInstance().handleGameRender();
        Perf.stop();

        Perf.end();

        if (Gdx.input.isKeyJustPressed(Input.Keys.P)) {
            System.out.println("------");
            Perf.RECORDER.getDataStack().forEach((data) -> {
                System.out.println("操作：" + data.getName() + " 耗时：" + data.getCostTime() + " 毫秒");
            });
            System.out.println("逻辑帧：步数=" + steps + " 本帧步长=" + stepDelta + " 秒 TPS="
                + this.tickClock.getTicksPerSecond() + " 累计丢弃=" + this.tickClock.getDroppedRealTime() + " 秒");
            System.out.println("------");
        }
    }

    /**
     * 逻辑帧（tick）更新
     * <p>
     * 与 updateScreen 平级：updateScreen 用真实帧间隔，本方法用 {@link FixedTickClock} 给出的
     * 真实步长（单步上限 {@link FixedTickClock#MAX_TICK_DELTA} 秒）。
     * 它只驱动"内部演化"（实体 AI 决策、速度积分、方块实体与作物），
     * 位移与碰撞、输入、相机、粒子、UI 这些"接触外部"的事仍然每帧在 update 里做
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
