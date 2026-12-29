package ttk.muxiuesd.ui.screen;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import ttk.muxiuesd.Fight;
import ttk.muxiuesd.command.CommandAssistant;
import ttk.muxiuesd.command.CommandContext;
import ttk.muxiuesd.registry.Fonts;
import ttk.muxiuesd.system.ChatSystem;
import ttk.muxiuesd.ui.abs.FightUIScreen;
import ttk.muxiuesd.ui.components.ChatHudOverlay;
import ttk.muxiuesd.ui.components.ChatScrollBar;
import ttk.muxiuesd.ui.components.FightUITextField;
import ttk.muxiuesd.ui.components.chat.ChatCommandHintsOverlay;
import ttk.muxiuesd.ui.text.Text;
import ttk.muxiuesd.util.Util;

/**
 * 世界聊天输入界面。
 * <p>这是一个独立的UIScreen：打开后独占所有键盘和鼠标输入，输入框始终获得焦点。
 * 按 Enter 提交、按 Esc取消，本界面只记录请求，真正切换屏幕由 {@link ttk.muxiuesd.system.ChatSystem} 在帧更新阶段统一完成。
 */
public class ChatUIScreen extends FightUIScreen {
    private static final float SIDE_MARGIN = 8f;
    private static final float BOTTOM_MARGIN = 8f;
    private static final float TEXT_FIELD_UI_HEIGHT = 14f;
    private static final float DIM_ALPHA = 0.45f;
    /// 聊天输入框独立的字符数上限，不影响其他文本输入框
    private static final int CHAT_INPUT_MAX_LENGTH = 256;

    private ChatHudOverlay chatHudOverlay;
    private final ChatSystem chatSystem;
    private ChatScrollBar chatScrollBar;
    private FightUITextField inputTextField;
    private float viewportWidth;
    private float viewportHeight;
    private boolean submitRequested;
    private boolean cancelRequested;
    private String submittedText;
    /** 本屏幕当前是否已由GUISystem显示；隐藏时所有子组件都不属于本屏幕。 */
    private boolean shown;
    /** 命令参数候选项和当前选中项；↑↓只改高亮，Tab才把选中项写回输入框。 */
    private final CommandAssistant commandAssistant;
    /** 独立的只读提示层，不是聊天消息，不获得焦点。 */
    private final ChatCommandHintsOverlay commandHintsOverlay;


    public ChatUIScreen (ChatSystem chatSystem) {
        this.chatSystem = chatSystem;
        //聊天界面独占输入，底层会暂停所有游戏按键绑定并拦截世界输入事件。
        this.setInputCaptured(true);
        this.chatHudOverlay = new ChatHudOverlay(chatSystem, true);
        this.chatScrollBar = new ChatScrollBar(this.chatHudOverlay);

        //聊天界面也要立即显示消息记录，包括此前已超时隐藏在HUD消息栏中的记录。
        //消息栏只负责展示，记录仍由ChatSystem统一持有。
        this.inputTextField = new FightUITextField(100f, TEXT_FIELD_UI_HEIGHT, Fonts.MC);
        this.inputTextField.setMaxLength(CHAT_INPUT_MAX_LENGTH);
        this.inputTextField.setPadding(2f, 2f);
        this.commandAssistant = new CommandAssistant(this.chatSystem.getCommandDispatcher(),
            new CommandContext(this.chatSystem.getWorld()));
        this.commandHintsOverlay = new ChatCommandHintsOverlay(this.commandAssistant);

        //组件都先不挂载；打开后由 syncChatInterface 按当前界面状态需要加入。
    }

    @Override
    public void show () {
        this.clearRequestState();
        this.inputTextField.setTipText(Text.ofText(Fight.ID("chat_input_tip")).getString());
        //调用方在切屏前已放入本次的初始文本；此时 shown 仍为 false，首次布局不会先挂出聊天历史。
        super.show();
        this.shown = true;
        //super.show已按最新GUI视口布局；重置滚动后才根据命令上下文或普通聊天挂载子组件。
        this.chatHudOverlay.resetScroll();
        this.syncChatInterface();
        this.setFocusComponent(this.inputTextField);
    }

    @Override
    public void hide () {
        this.shown = false;
        //先声明所有子组件都不再需要并立即结算，再交给父类清理焦点和输入处理器。
        this.syncChatInterface();
        super.hide();
    }

    @Override
    public void resize (float width, float height) {
        super.resize(width, height);
        this.viewportWidth = width;
        this.viewportHeight = height;
        float fieldWidth = Math.max(0f, width - SIDE_MARGIN * 2f);
        this.inputTextField.setSize(fieldWidth, TEXT_FIELD_UI_HEIGHT);
        this.inputTextField.setPosition(-fieldWidth / 2f, -height / 2f + BOTTOM_MARGIN);
        this.syncChatInterface();
    }

    /**
     * 设置本次打开聊天界面的初始文本。由 ChatSystem 在切换屏幕前调用，
     * 因而第一次同步布局就能用正确的命令/普通聊天上下文决定挂载哪些组件。
     */
    public void setInitialText (String text) {
        String initialText = text == null ? "" : text;
        if (initialText.length() > CHAT_INPUT_MAX_LENGTH) {
            initialText = initialText.substring(0, CHAT_INPUT_MAX_LENGTH);
        }
        this.inputTextField.setText(initialText);
        this.inputTextField.setCursorIndex(this.inputTextField.getText().length());
        this.syncChatInterface();
    }

    @Override
    public void update (float delta) {
        this.syncChatInterface();
        super.update(delta);
        //空白点击等操作会清除屏幕焦点；聊天界面要求文本框始终聚焦。
        if (this.getFocusComponent() != this.inputTextField) {
            this.setFocusComponent(this.inputTextField);
        }
        this.syncChatInterface();
    }

    @Override
    public void draw (Batch batch) {
        //全屏压暗底下的世界，不要把底色带到文本框绘制中。
        batch.setColor(0f, 0f, 0f, DIM_ALPHA);
        batch.draw(Util.getWhitePixel(), -this.viewportWidth / 2f, -this.viewportHeight / 2f,
            this.viewportWidth, this.viewportHeight);
        batch.setColor(Color.WHITE);
        super.draw(batch);
    }

    /**
     * 截获回车和 Esc，其余按键交给文本框。
     * <p>不把这两个键传给 {@code UITextField}，因为它会把焦点清掉；本界面改为记录请求，
     * 等本帧的系统更新阶段再切屏并把输入交还给世界。
     */
    @Override
    public boolean keyDown (int keycode) {
        if (keycode == Input.Keys.UP) {
            this.syncChatInterface();
            this.commandAssistant.selectPrevious();
            this.syncChatInterface();
            return true;
        }
        if (keycode == Input.Keys.DOWN) {
            this.syncChatInterface();
            this.commandAssistant.selectNext();
            this.syncChatInterface();
            return true;
        }
        if (keycode == Input.Keys.TAB) {
            this.confirmCompletion();
            return true;
        }
        if (keycode == Input.Keys.ENTER) {
            this.requestSubmit();
            return true;
        }
        if (keycode == Input.Keys.ESCAPE) {
            if (!this.cancelRequested) {
                this.cancelRequested = true;
                this.submitRequested = false;
                this.submittedText = null;
            }
            return true;
        }
        super.keyDown(keycode);
        this.syncChatInterface();
        return true;
    }

    @Override
    public boolean keyUp (int keycode) {
        super.keyUp(keycode);
        return true;
    }

    @Override
    public boolean keyTyped (char character) {
        super.keyTyped(character);
        this.syncChatInterface();
        return true;
    }

    @Override
    public boolean touchDown (int screenX, int screenY, int pointer, int button) {
        super.touchDown(screenX, screenY, pointer, button);
        return true;
    }

    @Override
    public boolean touchUp (int screenX, int screenY, int pointer, int button) {
        super.touchUp(screenX, screenY, pointer, button);
        return true;
    }

    @Override
    public boolean touchCancelled (int screenX, int screenY, int pointer, int button) {
        super.touchCancelled(screenX, screenY, pointer, button);
        return true;
    }

    @Override
    public boolean touchDragged (int screenX, int screenY, int pointer) {
        super.touchDragged(screenX, screenY, pointer);
        return true;
    }

    @Override
    public boolean mouseMoved (int screenX, int screenY) {
        super.mouseMoved(screenX, screenY);
        return true;
    }

    @Override
    public boolean scrolled (float amountX, float amountY) {
        //焦点在输入框时，UIScreen只会把滚轮转发给它；历史滚动必须直接交给消息栏。
        this.syncChatInterface();
        if (this.shown && !this.commandAssistant.isCommandContext() && this.hasComponent(this.chatHudOverlay)) {
            this.chatHudOverlay.scrollByWheel(amountY);
        }
        return true;
    }

    /**
     * 按输入框当前的文本、光标和界面状态统一安排聊天屏的全部子组件。
     * <p>命令上下文只可能挂载只读提示层，普通上下文只可能挂载历史消息和滚动条；两者的窗口
     * 共用 ChatDisplayLayout 的行高和行数预算。每次先布局再声明，随后立即结算同一套延迟增删，
     * 所以组件是否真的在 components 中始终只反映此刻的需求，不靠 visible/enabled 假隐藏。</p>
     */
    private void syncChatInterface () {
        this.commandAssistant.refresh(this.inputTextField.getText(), this.inputTextField.getCursorIndex());
        boolean commandContext = this.commandAssistant.isCommandContext();
        //即使消息栏暂时不在集合里，也要同步到最新视口，重新加入时才能立即以正确尺寸参与布局。
        this.chatHudOverlay.resize(this.viewportWidth, this.viewportHeight);
        boolean hintFits = this.commandHintsOverlay.updateLayout(this.inputTextField.getX(),
            this.inputTextField.getWidth(), this.viewportHeight);

        boolean historyRequired = this.shown && !commandContext
            && this.chatSystem.isMessageBarVisible()
            && this.chatHudOverlay.getVisibleRowCapacity() > 0;
        boolean hintRequired = this.shown && commandContext && hintFits;
        boolean scrollBarRequired = historyRequired && this.chatHudOverlay.isScrollBarVisible();
        if (scrollBarRequired) {
            this.chatScrollBar.updateBounds();
        } else {
            //滚动条被移出时不能保留拖动/悬停状态；再次需要时由原对象重新加入。
            this.chatScrollBar.setMouseOver(false);
            this.chatScrollBar.setClicked(false);
        }

        this.syncComponentAttachment(this.inputTextField, this.shown);
        this.syncComponentAttachment(this.chatHudOverlay, historyRequired);
        this.syncComponentAttachment(this.chatScrollBar, scrollBarRequired);
        this.syncComponentAttachment(this.commandHintsOverlay, hintRequired);
        this.handleDelayEvents();
    }

    /**
     * Tab确认候选：只替换光标所在的整个词并把光标移到下一个参数，不提交、不切换屏幕。
     * 上/下键只改变候选高亮，不会提前修改正在输入的文本。
     */
    private void confirmCompletion () {
        this.syncChatInterface();
        CommandAssistant.CompletionResult result = this.commandAssistant.confirm();
        if (result == null) return;
        //补全会把词替换成完整值，必要时还会追加分隔空格；不能借这条路径突破聊天输入上限。
        if (result.text().length() > this.inputTextField.getMaxLength()) return;
        this.inputTextField.setText(result.text());
        this.inputTextField.setCursorIndex(result.cursor());
        this.syncChatInterface();
    }

    /**记录一次提交请求，并保存此刻输入框里的完整文本。*/
    private void requestSubmit () {
        if (this.cancelRequested || this.submitRequested) return;
        this.submitRequested = true;
        this.submittedText = this.inputTextField.getText();
    }

    /**
     * 取出并清除一次提交请求。
     *
     * @return 提交的文本；没有提交请求时返回null（空字符串也是一次有效提交）
     */
    public String consumeSubmitRequest () {
        if (!this.submitRequested) return null;
        String text = this.submittedText;
        this.clearRequestState();
        return text;
    }

    /**
     * 取出并清除一次取消请求。
     *
     * @return 本次是否请求取消
     */
    public boolean consumeCancelRequest () {
        if (!this.cancelRequested) return false;
        this.clearRequestState();
        return true;
    }

    /**清除尚未处理的提交/取消请求。*/
    public void clearRequestState () {
        this.submitRequested = false;
        this.cancelRequested = false;
        this.submittedText = null;
    }

    public ChatHudOverlay getChatHudOverlay() {
        return this.chatHudOverlay;
    }

    public void setChatHudOverlay(ChatHudOverlay chatHudOverlay) {
        this.chatHudOverlay = chatHudOverlay;
    }

    public FightUITextField getInputTextField() {
        return this.inputTextField;
    }

    public void setInputTextField(FightUITextField inputTextField) {
        this.inputTextField = inputTextField;
    }
}
