package ttk.muxiuesd.interfaces;

import ttk.muxiuesd.world.World;

/**
 * 世界tick，能够tick更新的类实现此接口
 * <p>
 * 非每帧更新：由 {@code FightCore} 的固定节拍驱动，默认 20 TPS，一帧可能跑 0 步或多步
 * */
public interface Tickable {
    /**
     * 逻辑帧更新
     * <p>
     * {@code delta} 是这一步应当代表的**真实时间**（秒），由
     * {@link ttk.muxiuesd.util.FixedTickClock#getStepDelta()} 给出：它是"上一次 tick
     * 到这一次 tick 之间真实过去了多久"，单步最多
     * {@link ttk.muxiuesd.util.FixedTickClock#MAX_TICK_DELTA} 秒。同一帧内连跑多步时每步相同，
     * 但不同批次之间会随帧耗时浮动，**不是恒定的 1 / TPS**。
     * <p>
     * 因此"每秒变化量"在这里写成 {@code 变化量 × delta} 就能同时与帧率和 tick 频率无关；
     * 反过来，按 tick 计数的写法（每次 +1、每次按概率掷一次）会随实际 tick 数变化，
     * 只适合"每 tick 一次"本身就是语义的逻辑（如 AI 决策、方块实体进度）。
     * <p>
     * 它是逻辑时间：正常情况下一秒内各步的 delta 之和约等于 1 秒；卡顿超过补帧上限时
     * 差额会被丢弃并计入 {@link ttk.muxiuesd.util.FixedTickClock#getDroppedRealTime()}，
     * 此时世界时间会比现实时间慢。
     * <p>
     * 位移与碰撞不在这里做，仍按每帧的 update delta 走
     * */
    void tick(World world, float delta);
}
