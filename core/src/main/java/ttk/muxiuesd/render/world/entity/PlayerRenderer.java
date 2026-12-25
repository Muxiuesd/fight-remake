package ttk.muxiuesd.render.world.entity;

import ttk.muxiuesd.Fight;
import ttk.muxiuesd.world.entity.player.Player;

/**
 * 玩家的渲染器
 * */
public class PlayerRenderer extends LivingEntityRenderer<Player> {
    public PlayerRenderer () {
        super(Fight.ID("player"), "player/player.png");
    }
}
