package ttk.muxiuesd.interfaces.world.entity;

import ttk.muxiuesd.system.ChunkSystem;
import ttk.muxiuesd.world.World;
import ttk.muxiuesd.world.block.abs.Block;
import ttk.muxiuesd.world.entity.abs.LivingEntity;

/**
 * 最基础的活体实体工厂
 * <p>
 * 工厂负责：生成间隔、生成数量、实体属性、候选位置/队形、环境规则。
 * 工厂只创建并配置实体，不把实体加入系统，也不做墙体/实体的通用碰撞过滤
 */
public interface LivingEntityGenFactory<T extends LivingEntity<?>> extends EntityGenFactory<T> {
    /**
     * 该工厂两次生成之间的间隔，单位现实秒，必须大于 0
     * <p>
     * 由对应的生成系统为每个工厂单独计时
     */
    float getGenInterval ();

    /**
     * 创建本次生成的全部实体并设置好属性、尺寸/碰撞箱与候选位置
     * <p>
     * 只负责创建与配置，添加操作由生成系统统一完成
     */
    T[] create (World world, float genX, float genY);

    /**
     * 环境规则：只判断该位置的环境是否适合该工厂生成（陆地/水体等）
     * <p>
     * 默认规则：区块已加载且中心格方块可行走（陆地）。
     * 不检查墙体碰撞箱与实体碰撞，这些通用过滤由生成系统统一处理
     */
    default boolean isValidGenPos (World world, float genX, float genY) {
        ChunkSystem cs = world.getSystem(ChunkSystem.class);
        if (cs.getChunk(genX, genY) == null) return false;
        Block block = cs.getBlock(genX, genY);
        return block != null && block.getProperty().isWalkable();
    }
}
