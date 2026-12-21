package ttk.muxiuesd.world.entity.genfactory;

import com.badlogic.gdx.math.MathUtils;
import ttk.muxiuesd.interfaces.world.entity.CreatureGenFactory;
import ttk.muxiuesd.registry.Blocks;
import ttk.muxiuesd.registry.Entities;
import ttk.muxiuesd.system.ChunkSystem;
import ttk.muxiuesd.world.World;
import ttk.muxiuesd.world.entity.creature.PufferFish;

/**
 * 河豚刷生物工厂
 * <p>
 * 每次生成 1~3 只，候选点同为基准点；环境规则为仅在水方块中生成
 */
public class PufferFishGenFactory implements CreatureGenFactory<PufferFish> {
    public static final int ONCE_MAX_GAN = 3;
    /** 每次生成的间隔（现实秒） */
    public static final float GEN_INTERVAL = 60f;

    @Override
    public float getGenInterval () {
        return GEN_INTERVAL;
    }

    @Override
    public boolean isValidGenPos (World world, float genX, float genY) {
        ChunkSystem cs = world.getSystem(ChunkSystem.class);
        return cs.getChunk(genX, genY) != null && cs.getBlock(genX, genY) == Blocks.WATER;
    }

    @Override
    public PufferFish[] create (World world, float genX, float genY) {
        PufferFish[] pufferFishes = new PufferFish[MathUtils.random(1, ONCE_MAX_GAN)];
        for (int i = 0; i < pufferFishes.length; i++) {
            PufferFish pufferFish = Entities.PUFFER_FISH.create(world);
            pufferFish.setPosition(genX, genY);
            pufferFishes[i] = pufferFish;
        }
        return pufferFishes;
    }
}
