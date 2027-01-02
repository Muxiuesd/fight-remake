package ttk.muxiuesd.ui.components;

import ttk.muxiuesd.Fight;
import ttk.muxiuesd.ui.text.Text;
import ttk.muxiuesd.world.entity.player.GameMode;

/**
 * 新建世界时使用的游戏模式切换按钮。
 * <p>
 * 按钮文字始终显示下一次进入世界后玩家采用的游戏模式。
 * */
public class GameModeSwitchButtonUI extends FightUITextButton {
    private GameMode gameMode = GameMode.SURVIVAL;

    public GameModeSwitchButtonUI () {
        super(createModeText(GameMode.SURVIVAL), (button, interactPos) -> {
            if (button instanceof GameModeSwitchButtonUI) {
                ((GameModeSwitchButtonUI) button).toggleGameMode();
            }
            return false;
        });
        this.refreshText();
    }

    private static Text createModeText (GameMode gameMode) {
        return Text.ofText(Fight.ID(gameMode == GameMode.CREATIVE ? "game_mode_creative" : "game_mode_survival"));
    }

    /**
     * 获取按钮当前显示的模式，也是创建新世界时采用的初始模式。
     * */
    public GameMode getGameMode () {
        return this.gameMode;
    }

    /**
     * 设置当前选中的游戏模式并刷新按钮文字。
     * */
    public GameModeSwitchButtonUI setGameMode (GameMode gameMode) {
        this.gameMode = gameMode == null ? GameMode.SURVIVAL : gameMode;
        this.refreshText();
        return this;
    }

    /**
     * 在创造模式与生存模式之间切换一次。
     * */
    public GameModeSwitchButtonUI toggleGameMode () {
        this.gameMode = this.gameMode == GameMode.CREATIVE ? GameMode.SURVIVAL : GameMode.CREATIVE;
        this.refreshText();
        return this;
    }

    private void refreshText () {
        this.setText(createModeText(this.gameMode));
    }
}
