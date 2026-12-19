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
     * {@code delta} 是固定步长 {@link ttk.muxiuesd.util.FixedTickClock#getTickSpan()}
     * （默认 1 / 20 秒），与现实帧耗时无关：tick 是唯一的模拟逻辑时间轴，同一帧内连跑多步时
     * 每步也相同，帧率变化不影响物理、AI、使用计时等结果。
     * <p>
     * "每秒变化量"在这里写成 {@code 变化量 × delta}；按 tick 计数的写法（每次 +1、每次按概率掷一次）
     * 本身就是"每 tick 一次"的语义（如 AI 决策、方块实体进度、作物生长概率）。
     * <p>
     * {@code FixedTickClock} 用真实帧耗时累计决定何时跑 tick，余数作为渲染插值比例
     * {@link ttk.muxiuesd.util.FixedTickClock#getAlpha()}；卡顿超过补帧上限时多出的真实时间
     * 会被丢弃并计入 {@link ttk.muxiuesd.util.FixedTickClock#getDroppedRealTime()}，
     * 此时世界时间会比现实时间慢。
     * <p>
     * 位移、碰撞、输入采样、使用计时等模拟逻辑都在这里做；{@code update} 只做表现与 IO
     * */
    void tick(World world, float delta);
}
