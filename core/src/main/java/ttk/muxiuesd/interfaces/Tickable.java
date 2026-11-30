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
     * {@code delta} 是**标称步长**，取值恒为 {@link ttk.muxiuesd.util.FixedTickClock#getTickSpan()}
     * （默认 0.05 秒），**不是"距离上次 tick 的真实间隔"**：同一帧内连跑多步时，每步拿到的都是同一个值；
     * 真实帧耗时只决定"这一帧跑几步"，不会改变步长。
     * <p>
     * 因此"每秒变化量"在这里写成 {@code 变化量 × delta} 即可与帧率无关。
     * 但它是逻辑时间、不是现实时间——卡顿超过单帧补帧上限时差额会被丢弃，世界时间会比现实时间慢。
     * <p>
     * 位移与碰撞不在这里做，仍按每帧的 update delta 走
     * */
    void tick(World world, float delta);
}
