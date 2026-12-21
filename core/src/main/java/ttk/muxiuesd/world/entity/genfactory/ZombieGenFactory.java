package ttk.muxiuesd.world.entity.genfactory;

import com.badlogic.gdx.math.MathUtils;
import ttk.muxiuesd.interfaces.world.entity.EnemyGenFactory;
import ttk.muxiuesd.registry.Entities;
import ttk.muxiuesd.world.World;
import ttk.muxiuesd.world.entity.enemy.Zombie;

/**
 * 僵尸刷怪工厂
 * <p>
 * 每次生成 1~2 只，在基准点 ±1 格内随机取候选点；
 * 环境规则沿用默认的陆地可行走
 */
public class ZombieGenFactory implements EnemyGenFactory<Zombie> {
    /** 每次生成的间隔（现实秒） */
    public static final float GEN_INTERVAL = 20f;

    @Override
    public float getGenInterval () {
        return GEN_INTERVAL;
    }

    @Override
    public Zombie[] create (World world, float genX, float genY) {
        Zombie[] zombies = new Zombie[MathUtils.random(1, 2)];
        for (int i = 0; i < zombies.length; i++) {
            float x = genX + MathUtils.random(-1f, 1f);
            float y = genY + MathUtils.random(-1f, 1f);
            Zombie zombie = Entities.ZOMBIE.create(world);
            zombie.setPosition(x, y);
            zombie.fastAddBodyHitBox();
            zombies[i] = zombie;
        }
        return zombies;
    }
}
