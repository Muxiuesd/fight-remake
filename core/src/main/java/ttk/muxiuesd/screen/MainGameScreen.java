package ttk.muxiuesd.screen;

import com.badlogic.gdx.Screen;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.utils.ScreenUtils;
import game.muxiuesd.bedrockcore.util.Log;
import ttk.muxiuesd.FightCore;
import ttk.muxiuesd.event.EventTypes;
import ttk.muxiuesd.interfaces.FixedTickable;
import ttk.muxiuesd.mod.api.world.ModWorldProvider;
import ttk.muxiuesd.registry.*;
import ttk.muxiuesd.render.RenderProcessorManager;
import ttk.muxiuesd.render.RenderProcessorsReg;
import ttk.muxiuesd.render.camera.PlayerCamera;
import ttk.muxiuesd.render.instance.EntityGroundRenderProcessor;
import ttk.muxiuesd.render.instance.EntityUndergroundRenderProcessor;
import ttk.muxiuesd.render.instance.ParticleRenderProcessor;
import ttk.muxiuesd.render.instance.WorldChunkRenderProcessor;
import ttk.muxiuesd.render.shader.ShadersReg;
import ttk.muxiuesd.world.MainWorld;
import ttk.muxiuesd.world.World;

/**
 * 主游戏屏幕
 */
public class MainGameScreen implements Screen, FixedTickable {
    public static String TAG = MainGameScreen.class.getName();

    //游戏目前加载的世界，后续可能有多个世界
    private World world;

    public MainGameScreen () {
    }

    @Override
    public void show() {
        //初始化注册游戏世界内的元素
        //注意：Items 的静态字段引用了 Blocks、Walls、Entities、StatusEffects、Sounds，
        //必须确保这些注册表在 Items 之前完成类加载（init 触发类加载 → 静态字段初始化）
        Pools.init();
        //装备类型是纯数据注册（无贴图/音效等 GL 依赖），但必须在 Items 之前完成：
        //Items 的静态字段初始化时就会构造 EquipmentItem（引用 EquipmentTypes.HELMET 等）
        EquipmentTypes.init();
        EventTypes.init();
        Sounds.init();
        BlockEntities.init();
        Blocks.init();
        Walls.init();
        EntityTypes.init();
        Entities.init();
        StatusEffects.init();
        Items.init();
        Commands.init();
        WorldInfoTypes.init();
        ItemGroups.init();
        CraftingRecipes.init();
        BlockDropLootTables.init();
        EntityDeathLootTables.init();
        FishingLootTables.init();
        AttachmentPlacements.init();

        MainWorld mainWorld = new MainWorld(this);
        //游戏世界的渲染处理器注册
        this.registerWorldRenderProcessors(mainWorld);
        mainWorld.addAllSystems();
        this.setWorld(mainWorld);

        //执行mod代码
        //TODO Mod系统重做

        //初始化世界系统
        this.getWorld().getSystemManager().initAllSystems();

        FightCore.getInstance().guiRenderProcessor.setMainGameScreen(this);

        Log.print(TAG, "------游戏正式开始运行------");
    }

    private void registerWorldRenderProcessors (World world) {
        RenderProcessorManager.register(RenderProcessorsReg.ENTITY_UNDERGROUND,
            new EntityUndergroundRenderProcessor(
                PlayerCamera.INSTANCE.getCamera(),
                ShadersReg.DAYNIGHT_SHADER,
                100,
                world
            )
        );
        RenderProcessorManager.register(RenderProcessorsReg.WORLD_CHUNK,
            new WorldChunkRenderProcessor(
                PlayerCamera.INSTANCE.getCamera(),
                ShadersReg.DAYNIGHT_SHADER,
                200,
                world
            )
        );
        RenderProcessorManager.register(RenderProcessorsReg.ENTITY_GROUND,
            new EntityGroundRenderProcessor(
                PlayerCamera.INSTANCE.getCamera(),
                ShadersReg.DAYNIGHT_SHADER,
                300,
                world
            )
        );
        RenderProcessorManager.register(RenderProcessorsReg.PARTICLE,
            new ParticleRenderProcessor(
                PlayerCamera.INSTANCE.getCamera(),
                ShadersReg.PARTICLE_SHADER,
                400,
                world
            )
        );
    }

    /**
     * 把世界里注册的渲染器全部取消掉
     * */
    public void unregisterWorldRenderProcessors () {
        RenderProcessorManager.unregister(RenderProcessorsReg.ENTITY_UNDERGROUND);
        RenderProcessorManager.unregister(RenderProcessorsReg.WORLD_CHUNK);
        RenderProcessorManager.unregister(RenderProcessorsReg.ENTITY_GROUND);
        RenderProcessorManager.unregister(RenderProcessorsReg.PARTICLE);
    }

    @Override
    public void render(float delta) {
        ScreenUtils.clear(Color.BLACK);
        this.world.update(delta);
    }

    /**
     * 逻辑帧（tick）更新
     * <p>
     * 由 FightCore 以固定频率调用，delta 恒为固定步长；与 render 里的每帧更新如何分工见 World#tick
     * */
    @Override
    public void tick (float tickSpan) {
        if (this.world != null) this.world.tick(tickSpan);
    }

    @Override
    public void resize(int width, int height) {

    }

    @Override
    public void pause() {

    }

    @Override
    public void resume() {

    }

    @Override
    public void hide() {

    }

    @Override
    public void dispose() {
        this.unregisterWorldRenderProcessors();
        this.world.dispose();

        //清除 GUI 渲染处理器对本世界的引用（P-C14）：
        //GUI 处理器是全局常驻的渲染处理器，若不清理，回主菜单后每帧仍会对已 dispose 的世界
        //执行 LightSystem.afterProcess()（用退出时世界的夜晚环境色做乘法混合），
        //导致主菜单背景被染成"世界夜晚亮度"
        FightCore.getInstance().guiRenderProcessor.setMainGameScreen(null);
    }

    public World getWorld() {
        return this.world;
    }

    /**
     * 设置当前世界
     */
    public void setWorld(World world) {
        this.world = world;
        //使mod知道当前的游戏世界的实例
        ModWorldProvider.setCurWorld(world);
    }
}
