package ttk.muxiuesd.ui.screen;

import com.badlogic.gdx.math.GridPoint2;
import game.muxiuesd.bedrockcore.app.ui.components.UIButton;
import ttk.muxiuesd.Fight;
import ttk.muxiuesd.config.GameSettings;
import ttk.muxiuesd.lang.FI18N;
import ttk.muxiuesd.lang.LangPack;
import ttk.muxiuesd.registry.Fonts;
import ttk.muxiuesd.ui.abs.FightUIScreen;
import ttk.muxiuesd.ui.components.FightUITextButton;
import ttk.muxiuesd.ui.text.Text;
import ttk.muxiuesd.ui.text.TextUI;
import ttk.muxiuesd.util.TextUtil;

/**
 * 设置界面的 UI 控件。
 * <p>
 * 目前提供语言切换：按钮显示当前语言，点击后立即在中文与英文之间切换，
 * 标题、提示和按钮本身也按新语言重新测量并居中。
 */
public class SettingsUIScreen extends FightUIScreen {
    private static final float TITLE_BUTTON_GAP = 10f;
    private static final float BUTTON_HINT_GAP = 6f;
    private static final float BUTTON_TEXT_PADDING_X = 18f;

    private final TextUI titleText;
    private final TextUI languageHintText;
    private final Text languageButtonLabel;
    private final FightUITextButton languageButton;
    private int layoutLanguageVersion = Integer.MIN_VALUE;

    public SettingsUIScreen () {
        this.titleText = new TextUI(Text.ofText(Fight.ID("settings_title")));
        this.languageHintText = new TextUI(Text.ofText(Fight.ID("settings_language_hint")));
        this.languageButtonLabel = Text.ofText(Fight.ID("settings_language"));
        this.languageButton = new FightUITextButton(this.languageButtonLabel, (button, interactPos) -> {
            GameSettings.getInstance().toggleLanguage();
            this.refreshLayout();
            return false;
        });

        this.addComponent(this.titleText);
        this.addComponent(this.languageHintText);
        this.addComponent(this.languageButton);
        this.refreshLayout();
    }

    @Override
    public void update (float delta) {
        //语言还可能由设置加载或其他入口改变；发现版本变化后先重排，再参与本帧更新
        if (this.layoutLanguageVersion != FI18N.getLanguageVersion()) {
            this.refreshLayout();
        }
        super.update(delta);
    }

    @Override
    public void resize (float width, float height) {
        super.resize(width, height);
        this.refreshLayout();
    }

    /**
     * 同步当前语言的按钮参数、文字宽度和整体居中位置。
     */
    private void refreshLayout () {
        this.layoutLanguageVersion = FI18N.getLanguageVersion();
        this.languageButtonLabel.set(0, FI18N.curLang().getName());

        float buttonWidth = calculateLanguageButtonWidth();
        this.languageButton.setSize(buttonWidth, UIButton.DEFAULT_HEIGHT);
        this.languageButton.setInteractGridSize(new GridPoint2(
            Math.max(1, Math.round(buttonWidth)), Math.round(UIButton.DEFAULT_HEIGHT)
        ));

        float titleHeight = getLineHeight(this.titleText);
        float hintHeight = getLineHeight(this.languageHintText);
        float totalHeight = titleHeight + TITLE_BUTTON_GAP + UIButton.DEFAULT_HEIGHT
            + BUTTON_HINT_GAP + hintHeight;
        float top = totalHeight / 2f;
        float buttonY = top - titleHeight - TITLE_BUTTON_GAP - UIButton.DEFAULT_HEIGHT;
        float hintY = buttonY - BUTTON_HINT_GAP - hintHeight;

        this.titleText.setPosition(-this.titleText.getRenderWidth() / 2f, top);
        this.languageButton.setPosition(-buttonWidth / 2f, buttonY);
        this.languageHintText.setPosition(-this.languageHintText.getRenderWidth() / 2f, hintY);
    }

    /** 以两种语言的完整标签量宽，避免把较长的英文标签裁掉。 */
    private static float calculateLanguageButtonWidth () {
        float widestLabel = 0f;
        for (LangPack pack : new LangPack[] {FI18N.ZH_CN, FI18N.EN_US}) {
            String label = Text.ofText(Fight.ID("settings_language"))
                .set(0, pack.getName())
                .getString(pack);
            widestLabel = Math.max(widestLabel,
                TextUtil.getTextRenderWidth(Fonts.MC, Fonts.MC_RENDER_SIZE, label));
        }
        return Math.max(UIButton.DEFAULT_WIDTH, widestLabel + BUTTON_TEXT_PADDING_X * 2f);
    }

    private static float getLineHeight (TextUI textUI) {
        try (TextUtil.FontScope font = TextUtil.useFont(textUI.getFontHolder(), textUI.getRenderSize())) {
            return font.getLineHeight();
        }
    }

    public TextUI getTitleText () {
        return this.titleText;
    }

    public TextUI getLanguageHintText () {
        return this.languageHintText;
    }

    public FightUITextButton getLanguageButton () {
        return this.languageButton;
    }

    public Text getLanguageButtonLabel () {
        return this.languageButtonLabel;
    }
}
