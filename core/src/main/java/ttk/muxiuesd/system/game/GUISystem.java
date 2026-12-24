package ttk.muxiuesd.system.game;

import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import game.muxiuesd.bedrockcore.app.interfaces.ui.GUIResize;
import game.muxiuesd.bedrockcore.app.ui.abs.UIScreen;
import ttk.muxiuesd.interfaces.render.IGUIRender;
import ttk.muxiuesd.interfaces.render.IMenuGUIRender;
import ttk.muxiuesd.key.InputBinding;
import ttk.muxiuesd.system.abs.GameSystem;

/**
 * 游戏的GUI系统
 * */
public class GUISystem extends GameSystem implements IGUIRender, IMenuGUIRender, GUIResize {
    //也是单例模式
    private GUISystem() {}
    private static GUISystem INSTANCE;

    public static GUISystem getInstance() {
        if (INSTANCE == null) {
            INSTANCE = new GUISystem();
        }
        return INSTANCE;
    }

    private UIScreen curScreen; //当前渲染的ui屏幕


    @Override
    public void update (float delta) {
        if (this.screenNotNull()) {
            this.getCurScreen().update(delta);
        }
    }

    @Override
    public void batchRender (Batch batch) {
        this.draw(batch);
    }

    @Override
    public void shapeRender (ShapeRenderer shapeRenderer) {
        this.renderShape(shapeRenderer);
    }

    @Override
    public void draw (Batch batch) {
        if (this.screenNotNull()) this.getCurScreen().draw(batch);
    }

    @Override
    public void renderShape (ShapeRenderer batch) {
        if (this.screenNotNull()) this.getCurScreen().renderShape(batch);
    }

    /**
     * 相机视口大小变动时调用
     * */
    @Override
    public void resize (float viewportWidth, float viewportHeight) {
        if (this.screenNotNull()) this.getCurScreen().resize(viewportWidth, viewportHeight);
    }

    /**
     * 鼠标指针是否在UI组件上
     * */
    public boolean mouseOverUI () {
        return this.screenNotNull() && this.getCurScreen().isMouseOver();
    }

    public void setCurScreen (UIScreen curScreen) {
        if (this.screenNotNull()) {
            this.getCurScreen().hide();
        }
        this.curScreen = curScreen;
        if (this.curScreen != null) {
            this.curScreen.show();
        }
        //由屏幕统一声明是否独占输入；底层只认识这个通用能力，不依赖具体是哪种界面。
        InputBinding.setCaptured(this.curScreen != null && this.curScreen.isInputCaptured());
    }

    public UIScreen getCurScreen () {
        return this.curScreen;
    }

    public boolean screenNotNull () {
        return this.curScreen != null;
    }

    @Override
    public int getRenderPriority () {
        return Integer.MAX_VALUE / 2;
    }

    @Override
    public void dispose () {
        if (this.getCurScreen() != null) this.setCurScreen(null);
    }
}
