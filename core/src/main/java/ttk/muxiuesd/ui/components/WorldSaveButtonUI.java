package ttk.muxiuesd.ui.components;

import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.math.GridPoint2;
import game.muxiuesd.bedrockcore.app.ui.components.UIButton;
import game.muxiuesd.bedrockcore.app.ui.components.UIButtonListItem;
import game.muxiuesd.bedrockcore.app.ui.components.UIList;
import game.muxiuesd.bedrockcore.font.FontHolder;
import ttk.muxiuesd.Fight;
import ttk.muxiuesd.FightCore;
import ttk.muxiuesd.registry.Fonts;
import ttk.muxiuesd.ui.text.LimitedTextUI;

/**
 * 世界存档按钮，点击进入存档。
 * <p>
 * 条目占满列表可用宽度（扣掉右侧滚动条），分两行显示世界名和种子。
 * 两行都按码点上限与像素宽度限制显示，超出部分以省略号收尾。</p>
 */
public class WorldSaveButtonUI extends UIButtonListItem implements UIButton.ClickEvent {
    public static final float ROW_HEIGHT = 32f;
    public static final float TEXT_PADDING_X = 5f;
    public static final float TEXT_PADDING_Y = 4f;
    public static final float LINE_GAP = 1f;
    public static final int NAME_MAX_CHARACTERS = 16;
    public static final int SEED_MAX_CHARACTERS = 24;
    public static final String SEED_PREFIX = "种子：";

    private final String worldName;
    private final long worldSeed;
    private final LimitedTextUI nameText;
    private final LimitedTextUI seedText;

    public WorldSaveButtonUI (String worldName, long worldSeed) {
        //按钮自带的单行文本不启用；两行内容由下方 LimitedTextUI 负责。
        super(null, VOID_CLICK_EVENT);
        this.worldName = worldName;
        this.worldSeed = worldSeed;

        this.nameText = new LimitedTextUI(Fonts.MC, worldName, FontHolder.FONT_SIZE, NAME_MAX_CHARACTERS);
        this.seedText = new LimitedTextUI(Fonts.MC, SEED_PREFIX + worldSeed, FontHolder.FONT_SIZE, SEED_MAX_CHARACTERS);
        this.nameText.setFontScale(FontHolder.FONT_SCALE);
        this.seedText.setFontScale(FontHolder.FONT_SCALE);

        this.setSize(this.getWidth(), ROW_HEIGHT);
        this.setClickEvent(this);
    }

    @Override
    public boolean handle (UIButton button, GridPoint2 interactPos) {
        //游戏世界名称设置到全局变量值上
        Fight.WORLD_NAME.setValue(this.worldName);
        Fight.WORLD_SEED.setValue(this.worldSeed);

        //切换到游戏世界屏幕
        FightCore.getInstance().setScreen(FightCore.getInstance().mainGameScreen);

        return false;
    }

    @Override
    public void update (float delta) {
        UIList list = this.getParentList();
        if (list != null) this.fitToList(list);
        super.update(delta);
    }

    @Override
    public void update (UIList uiList, float delta) {
        this.fitToList(uiList);
        super.update(uiList, delta);
    }

    @Override
    public void draw (Batch batch, UIList uiList, float itemX, float itemY) {
        this.fitToList(uiList);
        super.draw(batch, uiList, itemX, itemY);
        this.layoutTexts(itemX, itemY);
        this.nameText.draw(batch, uiList);
        this.seedText.draw(batch, uiList);
    }

    private UIList getParentList () {
        return this.getParentPanel() instanceof UIList list ? list : null;
    }

    /**列表宽度变化后重新占满列表，并保持本组件的交互区域与按钮背景同尺寸。*/
    private void fitToList (UIList list) {
        if (list == null) return;
        float rowWidth = Math.max(0f, list.getWidth() - list.getScrollbar().getWidth());
        if (this.getWidth() != rowWidth || this.getHeight() != ROW_HEIGHT) {
            this.setSize(rowWidth, ROW_HEIGHT);
        }
    }

    private void layoutTexts (float itemX, float itemY) {
        float textWidth = Math.max(0f, this.getWidth() - TEXT_PADDING_X * 2f);
        BitmapFont font = Fonts.MC.getFont(FontHolder.FONT_SIZE);
        float oldScaleX = font.getScaleX();
        float oldScaleY = font.getScaleY();
        float lineHeight;
        font.getData().setScale(this.nameText.getFontScale());
        try {
            //每行以字体的行高为排版框，两行之间再留出明确间隔。
            lineHeight = font.getLineHeight();
        } finally {
            font.getData().setScale(oldScaleX, oldScaleY);
        }

        float lineStep = lineHeight + LINE_GAP;
        float textBlockHeight = lineHeight * 2f + LINE_GAP;
        float topPadding = Math.max(TEXT_PADDING_Y, (this.getHeight() - textBlockHeight) / 2f);
        float nameTop = itemY + topPadding;
        this.nameText.setMaxWidth(textWidth).setPosition(itemX + TEXT_PADDING_X, nameTop);
        this.seedText.setMaxWidth(textWidth).setPosition(itemX + TEXT_PADDING_X, nameTop + lineStep);
    }

    /**尺寸变化时同步交互网格，避免扩大后的条目右侧和下半部分无法命中。*/
    @Override
    public WorldSaveButtonUI setSize (float width, float height) {
        float safeWidth = Math.max(0f, width);
        float safeHeight = Math.max(0f, height);
        super.setSize(safeWidth, safeHeight);
        GridPoint2 interactGridSize = this.getInteractGridSize();
        if (interactGridSize != null) {
            interactGridSize.set((int) safeWidth, (int) safeHeight);
        }
        return this;
    }
}
