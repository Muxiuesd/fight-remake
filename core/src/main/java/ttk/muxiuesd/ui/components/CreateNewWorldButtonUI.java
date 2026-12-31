package ttk.muxiuesd.ui.components;

import ttk.muxiuesd.Fight;
import ttk.muxiuesd.ui.text.Text;

/**
 * 新建世界的按钮UI组件
 * */
public class CreateNewWorldButtonUI extends FightUITextButton {

    public CreateNewWorldButtonUI (ClickEvent clickEvent) {
        super(Text.ofText(Fight.ID("button_create_new_world")), clickEvent);
    }
}
