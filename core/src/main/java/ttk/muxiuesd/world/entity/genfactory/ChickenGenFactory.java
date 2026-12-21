package ttk.muxiuesd.world.entity.genfactory;

import com.badlogic.gdx.math.MathUtils;
import ttk.muxiuesd.interfaces.world.entity.CreatureGenFactory;
import ttk.muxiuesd.registry.Blocks;
import ttk.muxiuesd.registry.Entities;
import ttk.muxiuesd.system.ChunkSystem;
import ttk.muxiuesd.world.World;
import ttk.muxiuesd.world.entity.creature.Chicken;

/**
 * 鸡刷生物工厂
 * <p>
 * 每次随机生成 1~3 只，候选点同为基准点；环境规则为仅草地方块
 */
public class ChickenGenFactory implements CreatureGenFactory<Chicken> {
    public static final int ONCE_MAX_GEN = 3;
    /** 每次生成的间隔（现实秒） */
    public static final float GEN_INTERVAL = 30f;

    @Override
    public float getGenInterval () {
        return GEN_INTERVAL;
    }

    @Override
    public boolean isValidGenPos (World world, float genX, float genY) {
        ChunkSystem cs = world.getSystem(ChunkSystem.class);
        return cs.getChunk(genX, genY) != null && cs.getBlock(genX, genY) == Blocks.GRASS;
    }

    @Override
    public Chicken[] create (World world, float genX, float genY) {
        Chicken[] chickens = new Chicken[MathUtils.random(1, ONCE_MAX_GEN)];
        for (int i = 0; i < chickens.length; i++) {
            Chicken chicken = Entities.CHICKEN.create(world);
            chicken.setPosition(genX, genY);
            chickens[i] = chicken;
        }
        return chickens;
    }
}
