package ttk.muxiuesd.world.entity.genfactory;

import com.badlogic.gdx.math.MathUtils;
import ttk.muxiuesd.interfaces.world.entity.EnemyGenFactory;
import ttk.muxiuesd.registry.Entities;
import ttk.muxiuesd.world.World;
import ttk.muxiuesd.world.entity.enemy.Slime;

/**
 * 史莱姆刷怪工厂
 * <p>
 * 每次生成 2~3 只，在基准点 ±1 格内随机取候选点，尺寸 1.5×1.5；
 * 环境规则沿用默认的陆地可行走
 */
public class SlimeGenFactory implements EnemyGenFactory<Slime> {
    /** 每次生成的间隔（现实秒） */
    public static final float GEN_INTERVAL = 40f;

    @Override
    public float getGenInterval () {
        return GEN_INTERVAL;
    }

    @Override
    public Slime[] create (World world, float genX, float genY) {
        Slime[] slimes = new Slime[MathUtils.random(2, 3)];
        for (int i = 0; i < slimes.length; i++) {
            float x = genX + MathUtils.random(-1f, 1f);
            float y = genY + MathUtils.random(-1f, 1f);
            Slime slime = Entities.SLIME.create(world);
            slime.setBounds(x, y, 1.5f, 1.5f);
            slime.fastAddBodyHitBox();
            slimes[i] = slime;
        }
        return slimes;
    }
}
