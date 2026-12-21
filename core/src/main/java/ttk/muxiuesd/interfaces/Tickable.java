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
     * 所有按时间推进的量都按现实秒写：进度、冷却、燃烧时长等写成 {@code 变化量 × delta}，
     * 概率写成按秒折算的等效概率（例如 {@code 1 - (1 - 每秒概率)^delta}）；不要用"每 tick +1"
     * 或"每 tick 掷一次骰子"，否则计时速度会随 TPS 变化。只有语义本来就是"每个逻辑步一次"
     * 的逻辑（如 AI 决策、每步事件派发）才按 tick 写。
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
