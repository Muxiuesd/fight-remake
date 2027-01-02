package ttk.muxiuesd.screen;

import com.badlogic.gdx.Screen;
import com.badlogic.gdx.utils.ScreenUtils;
import ttk.muxiuesd.FightCore;
import ttk.muxiuesd.key.KeyBindings;
import ttk.muxiuesd.system.game.GUISystem;
import ttk.muxiuesd.ui.screen.SettingsUIScreen;

/**
 * 游戏设置界面。
 * <p>
 * 按下退出键返回开始菜单；当前界面包含一个中英文语言切换按钮。
 */
public class SettingsScreen implements Screen {
    private SettingsUIScreen uiScreen;

    public SettingsScreen () {
        this.uiScreen = new SettingsUIScreen();
    }

    @Override
    public void show () {
        GUISystem.getInstance().setCurScreen(this.getUIScreen());
    }

    @Override
    public void render (float delta) {
        ScreenUtils.clear(WorldsMenuScreen.BACKGROUND_COLOR);

        if (KeyBindings.Exit.wasJustPressed()) {
            FightCore.getInstance().setScreen(FightCore.getInstance().startMenuScreen);
        }
    }

    @Override
    public void resize (int width, int height) {
    }

    @Override
    public void pause () {
    }

    @Override
    public void resume () {
    }

    @Override
    public void hide () {
        GUISystem.getInstance().setCurScreen(null);
    }

    @Override
    public void dispose () {
    }

    public SettingsUIScreen getUIScreen () {
        return this.uiScreen;
    }

    public SettingsScreen setUIScreen (SettingsUIScreen uiScreen) {
        this.uiScreen = uiScreen;
        return this;
    }
}
