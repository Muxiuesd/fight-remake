package ttk.muxiuesd.ui.screen;

import com.badlogic.gdx.graphics.Color;
import game.muxiuesd.bedrockcore.app.ui.components.UIButton;
import game.muxiuesd.bedrockcore.app.ui.components.UITextField;
import game.muxiuesd.bedrockcore.data.JsonDataWriter;
import game.muxiuesd.bedrockcore.util.Log;
import game.muxiuesd.bedrockcore.util.UnifiedFileUtil;
import ttk.muxiuesd.Fight;
import ttk.muxiuesd.FightCore;
import ttk.muxiuesd.registry.Fonts;
import ttk.muxiuesd.registry.WorldInfoTypes;
import ttk.muxiuesd.ui.abs.FightUIScreen;
import ttk.muxiuesd.ui.components.CreateNewWorldButtonUI;
import ttk.muxiuesd.ui.components.FightUITextField;
import ttk.muxiuesd.ui.components.GameModeSwitchButtonUI;
import ttk.muxiuesd.ui.text.Text;
import ttk.muxiuesd.util.Util;
import ttk.muxiuesd.world.WorldInfo;

/**
 * 新建世界界面的 UI 控件与创建逻辑。
 * <p>
 * 世界名称和种子输入框、模式切换按钮及创建按钮在窗口中央纵向排列。
 * */
public class CreateNewWorldUIScreen extends FightUIScreen {
    public static final String TAG = CreateNewWorldUIScreen.class.getName();
    private static final float INPUT_WIDTH = 150f;
    private static final float ROW_GAP = 8f;
    private static final int MAX_INPUT_LENGTH = 50;
    private static final Text WORLD_NAME_TIP = Text.ofText(Fight.ID("create_new_world_name_tip"));
    private static final Text WORLD_SEED_TIP = Text.ofText(Fight.ID("create_new_world_seed_tip"));
    private static final Text WORLD_NAME_EMPTY = Text.ofText(Fight.ID("create_new_world_name_empty"));
    private static final Text WORLD_NAME_USED = Text.ofText(Fight.ID("create_new_world_name_used"));

    private final UITextField worldNameTextField;
    private final UITextField worldSeedTextField;
    private final GameModeSwitchButtonUI gameModeSwitchButton;
    private final CreateNewWorldButtonUI createNewWorldButton;

    private final UIButton.ClickEvent createNewWorldClickEvent = (button, interactPos) -> {
        this.createNewWorld();
        return false;
    };

    public CreateNewWorldUIScreen () {
        this.worldNameTextField = new FightUITextField(
            INPUT_WIDTH, UIButton.DEFAULT_HEIGHT, Fonts.MC
        );
        this.worldNameTextField
            .setTipText(WORLD_NAME_TIP)
            .setMaxLength(MAX_INPUT_LENGTH);

        this.worldSeedTextField = new FightUITextField(
            INPUT_WIDTH, UIButton.DEFAULT_HEIGHT, Fonts.MC
        );
        this.worldSeedTextField
            .setTipText(WORLD_SEED_TIP)
            .setMaxLength(MAX_INPUT_LENGTH);

        this.gameModeSwitchButton = new GameModeSwitchButtonUI();
        this.createNewWorldButton = new CreateNewWorldButtonUI(this.createNewWorldClickEvent);

        //四行作为一个整体在窗口正中央纵向排列
        int rowCount = 4;
        float totalHeight = rowCount * UIButton.DEFAULT_HEIGHT + (rowCount - 1) * ROW_GAP;
        float rowY = totalHeight / 2f - UIButton.DEFAULT_HEIGHT;
        this.worldNameTextField.setPosition(-INPUT_WIDTH / 2f, rowY);
        rowY -= UIButton.DEFAULT_HEIGHT + ROW_GAP;
        this.worldSeedTextField.setPosition(-INPUT_WIDTH / 2f, rowY);
        rowY -= UIButton.DEFAULT_HEIGHT + ROW_GAP;
        this.gameModeSwitchButton.setPosition(-this.gameModeSwitchButton.getWidth() / 2f, rowY);
        rowY -= UIButton.DEFAULT_HEIGHT + ROW_GAP;
        this.createNewWorldButton.setPosition(-this.createNewWorldButton.getWidth() / 2f, rowY);

        this.addComponent(this.worldNameTextField);
        this.addComponent(this.worldSeedTextField);
        this.addComponent(this.gameModeSwitchButton);
        this.addComponent(this.createNewWorldButton);
    }

    /**
     * 按当前输入和模式创建世界；校验失败时不写任何存档数据。
     * */
    private void createNewWorld () {
        String worldName = this.worldNameTextField.getText();
        String worldSeed = this.worldSeedTextField.getText();

        //和旧的新建流程一致：名称和种子都不能为空或空白字符
        if (worldName.isBlank() || worldSeed.isBlank()) return;

        String filteredWorldName = filterWorldName(worldName);
        if (filteredWorldName.isEmpty()) {
            Log.error(TAG, "世界名称非法：" + worldName + " 不可创建！");
            this.worldNameTextField
                .setTipText(WORLD_NAME_EMPTY)
                .setTipTextColor(Color.RED);
            return;
        }

        //名称最终会变成目录名，因此也按过滤后的目录名判重，避免覆盖已有存档
        String worldSavePath = Fight.PATH_SAVE + filteredWorldName;
        if (UnifiedFileUtil.dirExists(worldSavePath)) {
            this.worldNameTextField.setText("");
            this.worldNameTextField
                .setTipText(WORLD_NAME_USED)
                .setTipTextColor(Color.RED);
            return;
        }

        long worldSeedValue = Util.stringToLongHash(worldSeed);
        JsonDataWriter worldJsonDataWriter = new JsonDataWriter();
        worldJsonDataWriter
            .objStart()
                .objStart(WorldInfoTypes.STRING.getId())
                    .writeString(Fight.WORLD_NAME.getKey(), filteredWorldName)
                    .writeString(Fight.INITIAL_GAME_MODE.getKey(), this.gameModeSwitchButton.getGameMode().getId())
                .objEnd()
                .objStart(WorldInfoTypes.LONG.getId())
                    .writeLong(Fight.WORLD_SEED.getKey(), worldSeedValue)
                .objEnd()
            .objEnd();

        String worldDirPath = worldSavePath + "/" + Fight.PATH_SAVE_WORLD;
        UnifiedFileUtil.createDir(worldDirPath);
        UnifiedFileUtil.writeFileAtomic(worldDirPath, WorldInfo.FILE_NAME, worldJsonDataWriter.getResult());

        //切换世界前先设置新世界的名称与种子，再进入主游戏屏幕初始化玩家
        Fight.WORLD_NAME.setValue(filteredWorldName);
        Fight.WORLD_SEED.setValue(worldSeedValue);
        this.worldNameTextField
            .setText("")
            .setTipText(WORLD_NAME_TIP)
            .setTipTextColor(Color.YELLOW);
        this.worldSeedTextField.setText("");
        FightCore.getInstance().setScreen(FightCore.getInstance().mainGameScreen);
    }

    /**
     * 过滤世界名称中的非法字符。
     * <p>
     * 世界名称会作为存档文件夹的名称，需要过滤掉文件系统不允许的字符和路径分隔符。
     * */
    private static String filterWorldName (String worldName) {
        String filtered = worldName.replaceAll("[\\\\/:*?\"<>|\\s]", "_");
        filtered = filtered.replaceAll("^\\.+", "_");
        return filtered;
    }

    public UITextField getWorldNameTextField () {
        return this.worldNameTextField;
    }

    public UITextField getWorldSeedTextField () {
        return this.worldSeedTextField;
    }

    public GameModeSwitchButtonUI getGameModeSwitchButton () {
        return this.gameModeSwitchButton;
    }

    public CreateNewWorldButtonUI getCreateNewWorldButton () {
        return this.createNewWorldButton;
    }
}
