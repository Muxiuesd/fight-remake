package ttk.muxiuesd.ui.screen;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.utils.JsonValue;
import game.muxiuesd.bedrockcore.app.ui.components.UIButton;
import game.muxiuesd.bedrockcore.data.JsonDataReader;
import game.muxiuesd.bedrockcore.util.Log;
import game.muxiuesd.bedrockcore.util.UnifiedFileUtil;
import ttk.muxiuesd.Fight;
import ttk.muxiuesd.FightCore;
import ttk.muxiuesd.registry.WorldInfoTypes;
import ttk.muxiuesd.ui.abs.FightUIScreen;
import ttk.muxiuesd.ui.components.CreateNewWorldButtonUI;
import ttk.muxiuesd.ui.components.SavesListUI;
import ttk.muxiuesd.ui.components.WorldSaveButtonUI;
import ttk.muxiuesd.world.WorldInfo;


/**
 * 世界存档选择菜单UIScreen
 * <p>
 * 列出读取到的所有世界的存档数据，以列表的形式展现
 * */
public class WorldsMenuUIScreen extends FightUIScreen {
    public static final String TAG = WorldsMenuUIScreen.class.getName();
    public static final float SAVES_LIST_WIDTH = 200f;
    public static final float SAVES_LIST_HEIGHT = WorldSaveButtonUI.ROW_HEIGHT * 6f + 5f;
    public static final float CREATE_BUTTON_GAP = 16f;
    //存档的UI列表面板
    private SavesListUI savesList;
    private CreateNewWorldButtonUI createNewWorldButton;

    private final UIButton.ClickEvent CreateNewWorldButtonClickEvent = (button, interactPos) -> {
        FightCore.getInstance().setScreen(FightCore.getInstance().createNewWorldScreen);
        return false;
    };

    public WorldsMenuUIScreen() {
        this.savesList = new SavesListUI();
        this.savesList.setSize(SAVES_LIST_WIDTH, SAVES_LIST_HEIGHT);
        this.savesList.setPosition(
            - this.savesList.getWidth() / 2f,
            - this.savesList.getHeight() / 2f
        );

        this.createNewWorldButton = new CreateNewWorldButtonUI(CreateNewWorldButtonClickEvent);
        this.createNewWorldButton.setPosition(
            - this.createNewWorldButton.getWidth() / 2f,
            this.savesList.getY() - CREATE_BUTTON_GAP - this.createNewWorldButton.getHeight()
        );

        addComponent(this.savesList);
        addComponent(this.createNewWorldButton);
    }

    /**
     * 刷新存档列表
     * */
    public void flashSaveList () {
        //清理旧的
        this.getSavesList().clearItems();
        this.readSavesDir();
    }

    /**
     * 读取存档目录
     * */
    public void readSavesDir () {
        boolean saveDirIsExist = UnifiedFileUtil.dirExists(Fight.PATH_SAVE);
        if (!saveDirIsExist) {
            Log.error(this.getClass().getName(), "没有存档文件夹， 已自动创建！！！");
        }

        //读取存档文件夹下所有的存档文件目录
        FileHandle savesDirFileHandle = UnifiedFileUtil.getFileHandle(Fight.PATH_SAVE);
        FileHandle[] saveDirs = savesDirFileHandle.list();
        Log.print(TAG, "探查到存档目录：");

        for (int i = 0; i < saveDirs.length; i++) {
            FileHandle dir = saveDirs[i];
            System.out.print(dir.name());
            if (i == saveDirs.length - 1) {
                System.out.println();
            }else {
                System.out.print(" | ");
            }
        }

        //读取目录中的世界信息
        for (FileHandle saveDir : saveDirs) {
            //如果不存在世界信息文件就跳过这个目录
            if (! UnifiedFileUtil.fileExists(saveDir, Fight.PATH_SAVE_WORLD + WorldInfo.FILE_NAME)) continue;

            JsonValue worldInfoJsonFile;
            try {
                //有世界信息文件就读取（损坏的 JSON 会在这里抛异常，捕获后跳过）
                worldInfoJsonFile = UnifiedFileUtil.readJsonFile(saveDir, Fight.PATH_SAVE_WORLD + WorldInfo.FILE_NAME);
            }catch (Exception e) {
                Log.error(TAG, "世界存档信息文件损坏，跳过读取：" + saveDir.name() + " 错误：" + e.getMessage());
                continue;
            }

            try {
                JsonDataReader jsonDataReader = new JsonDataReader(worldInfoJsonFile);

                JsonValue stringValues = jsonDataReader.readObj(WorldInfoTypes.STRING.getId());
                JsonValue longValues = jsonDataReader.readObj(WorldInfoTypes.LONG.getId());
                if (!stringValues.has(Fight.WORLD_NAME.getKey())) {
                    Log.error(TAG, "世界存档信息缺失世界名称，跳过读取！！！");
                    continue;
                }
                if (!longValues.has(Fight.WORLD_SEED.getKey())) {
                    Log.error(TAG, "世界存档信息缺失世界种子，跳过读取！！！");
                    continue;
                }

                //读取世界名称
                String worldName = stringValues.getString(Fight.WORLD_NAME.getKey());
                //读取世界种子
                long worldSeed = longValues.getLong(Fight.WORLD_SEED.getKey());

                //添加存档按钮UI
                WorldSaveButtonUI worldButton = new WorldSaveButtonUI(worldName, worldSeed);
                worldButton.setSize(
                    this.getSavesList().getWidth() - this.getSavesList().getScrollbar().getWidth(),
                    WorldSaveButtonUI.ROW_HEIGHT
                );
                this.getSavesList().addItem(worldButton);
            }catch (Exception e) {
                //结构不完整（缺少 STRING/LONG 组等）时跳过，保证其他存档可正常显示
                Log.error(TAG, "世界存档信息结构不完整，跳过读取：" + saveDir.name() + " 错误：" + e.getMessage());
            }
        }
    }

    public SavesListUI getSavesList () {
        return this.savesList;
    }

    public WorldsMenuUIScreen setSavesList (SavesListUI savesList) {
        this.savesList = savesList;
        return this;
    }
}
