package ttk.muxiuesd.system;

import ttk.muxiuesd.Fight;
import ttk.muxiuesd.interfaces.world.entity.CreatureGenFactory;
import ttk.muxiuesd.registry.EntityTypes;
import ttk.muxiuesd.system.abs.EntityGenSystem;
import ttk.muxiuesd.util.Util;
import ttk.muxiuesd.world.World;
import ttk.muxiuesd.world.entity.abs.CreatureEntity;
import ttk.muxiuesd.world.entity.abs.Entity;
import ttk.muxiuesd.world.entity.player.Player;
import ttk.muxiuesd.world.entity.genfactory.ChickenGenFactory;
import ttk.muxiuesd.world.entity.genfactory.PufferFishGenFactory;

import java.util.concurrent.ConcurrentHashMap;

/**
 * 地下生物生成系统：白天生成生物
 */
public class UndergroundCreatureGenSystem extends EntityGenSystem<CreatureGenFactory<?>> {
    private int maxCount = 20;

    public UndergroundCreatureGenSystem (World world) {
        super(world, new ConcurrentHashMap<>(), 8, 20);
    }

    @Override
    protected void registerFactories () {
        this.addGenFactory(Fight.ID("puffer_fish"), new PufferFishGenFactory());
        this.addGenFactory(Fight.ID("chicken"), new ChickenGenFactory());
    }

    @Override
    protected boolean isSpawnPhase (TimeSystem timeSystem) {
        return timeSystem.isDay();
    }

    @Override
    protected int countNearbyEntities (Player player) {
        EntitySystem es = this.getEntitySystem();
        int count = Util.entityCount(
            es.getEntityArray(EntityTypes.CREATURE),
            player.getCenterPos(),
            this.getMaxGenRange()
        );
        //同 tick 内其他工厂已入队、但要到下个 tick 才并入类型数组的实体也要计入上限
        for (Entity<?> entity : es.getPendingAddEntities()) {
            if (entity instanceof CreatureEntity<?>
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
