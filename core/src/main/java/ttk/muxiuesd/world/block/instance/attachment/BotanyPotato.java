package ttk.muxiuesd.world.block.instance.attachment;

import ttk.muxiuesd.registry.Sounds;
import ttk.muxiuesd.system.TimeSystem;
import ttk.muxiuesd.world.World;
import ttk.muxiuesd.world.block.abs.Botany;

/**
 * 土豆
 * <p>
 * 不同生长等级的贴图由植物渲染器持有（见 Blocks.registerBotany）
 * */
public class BotanyPotato extends Botany {
    /**
     * 生长阶段贴图有4张（stage_0 ~ stage_3），所以上限是3
     * */
    public static final int MAX_GROW_LEVEL = 3;
    /**
     * 每秒生长的概率（现实时间，与 TPS 无关）
     * <p>
     * 等价于原来 20 TPS 下每 tick 0.001 的概率，期望每级约 50 秒
     * */
    public static final float GROW_CHANCE_PER_SECOND = 0.02f;

    public BotanyPotato () {
        super(createProperty().setSounds(Sounds.CROP));
    }

    @Override
    public void tick (World world, float delta) {
        TimeSystem timeSystem = world.getSystem(TimeSystem.class);
        //植物需要在白天生长
        if (timeSystem.isDay()) {
            this.tryGrowByTime(delta, GROW_CHANCE_PER_SECOND);
        }
    }

    @Override
    public int maxGrowLevel () {
        return MAX_GROW_LEVEL;
    }

    @Override
    protected BotanyPotato createSelf () {
        return new BotanyPotato();
    }
}
