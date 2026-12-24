package ttk.muxiuesd.world;

import ttk.muxiuesd.screen.MainGameScreen;
import ttk.muxiuesd.system.*;
import ttk.muxiuesd.system.manager.WorldSystemsManager;

/**
 * 主世界
 * */
public class MainWorld extends World {
    public MainWorld(MainGameScreen screen) {
        super(screen);
        //一定要最先初始化世界系统管理器
        setWorldSystemsManager(new WorldSystemsManager(this));
    }

    /**
     * 添加世界的系统
     * */
    public void addAllSystems () {
        addSystem("TimeSystem", new TimeSystem(this));
        addSystem("EventSystem", new EventSystem(this));
        addSystem("PlayerSystem", new PlayerSystem(this));
        addSystem("ChunkSystem", new ChunkSystem(this));
        //区块渲染系统：区块内容的绘制全部在这里（方块层 → 墙体层 → 附着物层）
        addSystem("ChunkRenderSystem", new ChunkRenderSystem(this));
        //寻路系统需要在实体移动前更新流场（EntitySystem 在实体状态机中查询流场方向）
        addSystem("PathfindingSystem", new PathfindingSystem(this));
        addSystem("EntitySystem", new EntitySystem(this));
        addSystem("UndergroundEntityRenderSystem", new UndergroundEntityRenderSystem(this));
        addSystem("GroundEntityRenderSystem", new GroundEntityRenderSystem(this));
        addSystem("ParticleSystem", new ParticleSystem(this));
        addSystem("CameraFollowSystem", new CameraFollowSystem(this));
        addSystem("EntityCollisionSystem", new GroundEntityCollisionSystem(this));
        addSystem("BulletCollisionSystem", new BulletCollisionSystem(this));
        addSystem("WorldInputHandleSystem", new WorldInputHandleSystem(this));
        //addSystem("SoundEffectSystem", new SoundEffectSystem(this));
        addSystem("SoundSystem", new SoundSystem(this));
        addSystem("MonsterGenerationSystem", new MonsterGenerationSystem(this));
        addSystem("UndergroundCreatureGenSystem", new UndergroundCreatureGenSystem(this));
        addSystem("LightSystem", new LightSystem(this));
        addSystem("TestSystem", new TestSystem(this));
        //聊天系统的update最后执行，切屏后本帧不会再让已更新的旧屏幕处理输入。
        addSystem("ChatSystem", new ChatSystem(this));
    }
}
