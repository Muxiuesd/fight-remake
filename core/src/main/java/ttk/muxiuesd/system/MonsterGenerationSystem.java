package ttk.muxiuesd.system;

import ttk.muxiuesd.Fight;
import ttk.muxiuesd.interfaces.world.entity.EnemyGenFactory;
import ttk.muxiuesd.system.abs.EntityGenSystem;
import ttk.muxiuesd.util.Util;
import ttk.muxiuesd.world.World;
import ttk.muxiuesd.world.entity.abs.Entity;
import ttk.muxiuesd.world.entity.abs.Enemy;
import ttk.muxiuesd.world.entity.player.Player;
import ttk.muxiuesd.world.entity.genfactory.SlimeGenFactory;
import ttk.muxiuesd.world.entity.genfactory.ZombieGenFactory;

import java.util.concurrent.ConcurrentHashMap;

/**
 * 怪物生成系统：夜晚生成敌人
 */
public class MonsterGenerationSystem extends EntityGenSystem<EnemyGenFactory<?>> {
    private int maxCount = 30;

    public MonsterGenerationSystem (World world) {
        super(world, new ConcurrentHashMap<>(), 12, 18);
    }

    @Override
    protected void registerFactories () {
        this.addGenFactory(Fight.ID("slime"), new SlimeGenFactory());
        this.addGenFactory(Fight.ID("zombie"), new ZombieGenFactory());
    }

    @Override
    protected boolean isSpawnPhase (TimeSystem timeSystem) {
        return timeSystem.isNight();
    }

    @Override
    protected int countNearbyEntities (Player player) {
        EntitySystem es = this.getEntitySystem();
        int count = Util.entityCount(
            es.getEnemyEntity(),
            player.getCenterPos(),
            this.getMaxGenRange()
        );
        //同 tick 内其他工厂已入队、但要到下个 tick 才并入类型数组的实体也要计入上限
        for (Entity<?> entity : es.getPendingAddEntities()) {
            if (entity instanceof Enemy<?>
                && entity.getCenterPos().dst(player.getCenterPos()) <= this.getMaxGenRange()) {
                count++;
            }
        }
        return count;
    }

    @Override
    public int getMaxCount () {
        return this.maxCount;
    }

    public void setMaxCount (int maxCount) {
        if (maxCount >= 0) this.maxCount = maxCount;
    }
}
