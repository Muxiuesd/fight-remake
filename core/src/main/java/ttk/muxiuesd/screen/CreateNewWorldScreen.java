package ttk.muxiuesd.screen;

import com.badlogic.gdx.Screen;
import com.badlogic.gdx.utils.ScreenUtils;
import ttk.muxiuesd.FightCore;
import ttk.muxiuesd.key.KeyBindings;
import ttk.muxiuesd.system.game.GUISystem;
import ttk.muxiuesd.ui.screen.CreateNewWorldUIScreen;

/**
 * 新建世界界面。
 * <p>
 * 输入世界名称和种子、选择玩家模式并创建世界；按下退出键返回世界存档菜单。
 * */
public class CreateNewWorldScreen implements Screen {
    private CreateNewWorldUIScreen uiScreen;

    public CreateNewWorldScreen () {
        this.uiScreen = new CreateNewWorldUIScreen();
    }

    @Override
    public void show () {
        GUISystem.getInstance().setCurScreen(this.getUIScreen());
    }

    @Override
    public void render (float delta) {
        ScreenUtils.clear(WorldsMenuScreen.BACKGROUND_COLOR);

        //取消新建，回到世界存档菜单
        if (KeyBindings.Exit.wasJustPressed()) {
            FightCore.getInstance().setScreen(FightCore.getInstance().worldsMenuScreen);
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

    public CreateNewWorldUIScreen getUIScreen () {
        return this.uiScreen;
    }

    public CreateNewWorldScreen setUIScreen (CreateNewWorldUIScreen uiScreen) {
        this.uiScreen = uiScreen;
        return this;
    }
}