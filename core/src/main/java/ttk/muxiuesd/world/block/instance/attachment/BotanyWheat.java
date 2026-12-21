package ttk.muxiuesd.world.block.instance.attachment;

import ttk.muxiuesd.registry.Sounds;
import ttk.muxiuesd.system.TimeSystem;
import ttk.muxiuesd.world.World;
import ttk.muxiuesd.world.block.abs.Botany;

/**
 * 小麦
 * */
public class BotanyWheat extends Botany {
    /**
     * 生长阶段贴图有8张（stage_0 ~ stage_7），所以上限是7
     * */
    public static final int MAX_GROW_LEVEL = 7;
    /**
     * 每秒生长的概率（现实时间，与 TPS 无关）
     * <p>
     * 等价于原来 20 TPS 下每 tick 0.001 的概率，期望每级约 50 秒
     * */
    public static final float GROW_CHANCE_PER_SECOND = 0.02f;

    public BotanyWheat () {
        super(createProperty().setSounds(Sounds.CROP));
    }

    @Override
    protected BotanyWheat createSelf () {
        return new BotanyWheat();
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
}
