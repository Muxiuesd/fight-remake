package ttk.muxiuesd.system;

import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.GridPoint2;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.Array;
import game.muxiuesd.bedrockcore.util.Log;
import ttk.muxiuesd.FightCore;
import ttk.muxiuesd.event.EventBus;
import ttk.muxiuesd.event.EventTypes;
import ttk.muxiuesd.event.poster.EventPosterWorldButtonInput;
import ttk.muxiuesd.event.poster.EventPosterWorldKeyInput;
import ttk.muxiuesd.interfaces.render.IWorldChunkRender;
import ttk.muxiuesd.key.InputBinding;
import ttk.muxiuesd.key.KeyBindings;
import ttk.muxiuesd.interfaces.Tickable;
import ttk.muxiuesd.registry.Blocks;
import ttk.muxiuesd.registry.PropertyTypes;
import ttk.muxiuesd.system.abs.WorldSystem;
import ttk.muxiuesd.system.game.GUISystem;
import ttk.muxiuesd.system.game.InputHandleSystem;
import ttk.muxiuesd.util.BlockPosition;
import ttk.muxiuesd.util.ChunkPosition;
import ttk.muxiuesd.util.Util;
import ttk.muxiuesd.world.World;
import ttk.muxiuesd.world.block.BlockPos;
import ttk.muxiuesd.world.block.InteractResult;
import ttk.muxiuesd.world.block.abs.Block;
import ttk.muxiuesd.world.block.abs.BlockEntity;
import ttk.muxiuesd.world.block.abs.BlockWithEntity;
import ttk.muxiuesd.world.block.abs.Attachment;
import ttk.muxiuesd.world.entity.player.Player;
import ttk.muxiuesd.world.item.ItemStack;

import java.util.HashSet;

/**
 * 世界输入处理系统
 * <p>
 * 鼠标对于世界各种元素的触摸、交互操作，键盘输入操作等等
 * */
public class WorldInputHandleSystem extends WorldSystem implements InputProcessor, IWorldChunkRender, Tickable {
    public final String TAG = this.getClass().getName();

    private PlayerSystem playerSystem;
    private BlockPosition mouseBlockPosition;   //鼠标指向的方块的坐标
    /// 两次 tick 之间收到的输入回调事件，在 tick 里统一派发，保证事件归属到具体的逻辑步
    private final Array<EventPosterWorldKeyInput> pendingKeyInputs = new Array<>();
    private final Array<EventPosterWorldButtonInput> pendingButtonInputs = new Array<>();
    /// 两次 tick 之间滚轮累计的滚动量，在 tick 里消费
    private float pendingScroll = 0f;
    /// 在普通输入状态下按下、尚未抬起的键盘按键；抬起必须与这里的按下配对
    private final HashSet<Integer> pressedKeys = new HashSet<>();
    /// 与 pressedKeys 同理，按“鼠标指针 + 按键”记录普通输入状态下的鼠标按下
    private final HashSet<Long> pressedButtons = new HashSet<>();

    public WorldInputHandleSystem (World world) {
        super(world);
    }

    @Override
    public void initialize () {
        this.playerSystem = getWorld().getSystem(PlayerSystem.class);
        //世界交互属于模拟逻辑，随固定节拍执行
        getWorld().getSystem(TimeSystem.class).add(this);
        //加入系统底层的输入处理器
        InputHandleSystem.getInstance().addProcessor(this);
    }

    /**
     * 每个逻辑步处理一次：派发积压的输入事件、消费按键边沿、与方块交互
     * */
    @Override
    public void tick (World world, float delta) {
        //独占输入期间不派发世界输入、不响应快捷键、不与世界交互。
        //遗留的按下/抬起事件也要丢弃，否则会在退出聊天后才被派发到世界。
        if (InputBinding.isCaptured()) {
            this.pendingKeyInputs.clear();
            this.pendingButtonInputs.clear();
            this.pendingScroll = 0f;
            //独占输入期间的按下不属于世界，退出后也不能用它们配对抬起来派发事件。
            //输入恢复后，只有重新在普通状态下按下的键鼠才重新建立归属。
            this.pressedKeys.clear();
            this.pressedButtons.clear();
            return;
        }

        //先派发两次 tick 之间收到的回调事件
        if (!this.pendingKeyInputs.isEmpty()) {
            for (EventPosterWorldKeyInput poster : this.pendingKeyInputs) {
                EventBus.post(EventTypes.WORLD_KEY_INPUT, poster);
            }
            this.pendingKeyInputs.clear();
        }
        if (!this.pendingButtonInputs.isEmpty()) {
            for (EventPosterWorldButtonInput poster : this.pendingButtonInputs) {
                EventBus.post(EventTypes.WORLD_BUTTON_INPUT, poster);
            }
            this.pendingButtonInputs.clear();
        }
        //滚轮切换快捷栏
        float scrollAmount = this.pendingScroll;
        this.pendingScroll = 0f;
        if (scrollAmount != 0f && GUISystem.getInstance().getCurScreen() == PlayerSystem.PLAYER_HUD_SCREEN) {
            Player scrollPlayer = playerSystem.getPlayer();
            int newIndex = scrollPlayer.getHandIndex() + (int) scrollAmount;
            if (newIndex > 8) {
                newIndex = 0;
            }else if (newIndex < 0) {
                newIndex = 8;
            }
            scrollPlayer.setHandIndex(newIndex);
        }

        ChunkSystem cs = getManager().getSystem(ChunkSystem.class);
        Player player = playerSystem.getPlayer();
        Vector2 playerCenter = player.getCenterPos();
        Block block = cs.getBlock(playerCenter.x, playerCenter.y);
        //更新鼠标指向的世界坐标
        this.mouseBlockPosition = getMouseBlockPosition();

        if (KeyBindings.Exit.wasJustPressed()) {
            //如果是玩家HUD屏幕就是退出游戏世界，回到主菜单
            if (GUISystem.getInstance().getCurScreen() == PlayerSystem.PLAYER_HUD_SCREEN) {
                Log.print(TAG(), "游戏退出！");
                FightCore.getInstance().setScreen(FightCore.getInstance().startMenuScreen);
                FightCore.getInstance().mainGameScreen.dispose();
            }else {
                //否则就把当前的屏幕调整回玩家HUD屏幕
                GUISystem.getInstance().setCurScreen(PlayerSystem.PLAYER_HUD_SCREEN);
            }
        }
        // C键控制区块边界是否绘制
        if (KeyBindings.ChunkBoundaryDisplay.wasJustPressed()) {
            ChunkRenderSystem crs = getManager().getSystem(ChunkRenderSystem.class);
            crs.chunkEdgeRender = !crs.chunkEdgeRender;
        }
        if (KeyBindings.HitboxDisplay.wasJustPressed()) {
            ChunkRenderSystem crs = getManager().getSystem(ChunkRenderSystem.class);
            crs.wallHitboxRender = !crs.wallHitboxRender;
        }
        // F键控制流场调试是否绘制（仅 HUD 屏幕响应，避免背包界面里的 F 键被它抢走）
        if (KeyBindings.FlowFieldDisplay.wasJustPressed()
            && GUISystem.getInstance().getCurScreen() == PlayerSystem.PLAYER_HUD_SCREEN) {
            PathfindingSystem ps = getManager().getSystem(PathfindingSystem.class);
            if (ps != null) ps.flowFieldRender = !ps.flowFieldRender;
        }

        if (KeyBindings.PlayerPositionPrint.wasJustPressed()) {
            BlockPosition pbp = this.getPlayerBlockPosition();
            ChunkPosition pcp = cs.getPlayerChunkPosition();

            Log.print(TAG, "玩家所在区块坐标：" + pcp.getX() + "," + pcp.getY());
            Log.print(TAG, "玩家所在方块坐标：" + pbp.getX() + "," + pbp.getY());
            Log.print(TAG, "玩家脚下的方块为：" + block.getClass().getName());
        }
        //切换背包界面
        if (KeyBindings.PlayerBackpackScreen.wasJustPressed()) {
            if (GUISystem.getInstance().getCurScreen() == PlayerSystem.PLAYER_HUD_SCREEN) {
                GUISystem.getInstance().setCurScreen(PlayerSystem.PLAYER_INVENTORY_SCREEN);
            }else {
                GUISystem.getInstance().setCurScreen(PlayerSystem.PLAYER_HUD_SCREEN);
            }
        }

        //需要玩家当前的GUIScreen是HUD界面，并且鼠标不在UI组件上，防止同时操作两者
        //（背包/创造界面打开时禁止与世界交互，无论鼠标是否在组件上）
        if (GUISystem.getInstance().getCurScreen() == PlayerSystem.PLAYER_HUD_SCREEN
            && !GUISystem.getInstance().mouseOverUI()) {
            this.playerInteractWithWorld(player, cs);
        }
    }

    /**
     * 玩家与世界的交互
     * */
    private void playerInteractWithWorld (Player player, ChunkSystem cs) {
        Vector2 mouseWorldPosition = Util.getMouseWorldPosition();
        Block mouseBlock = cs.getBlock(mouseWorldPosition.x, mouseWorldPosition.y);
        ItemStack handItemStack = player.getHandItemStack();

        if (KeyBindings.PlayerShoot.wasJustPressed()) {
            //功能型物品（武器、鱼竿）：手持时无论这次左键的使用成功还是失败，都不破坏世界
            boolean handFunctional = !handItemStack.isVoid()
                && handItemStack.getItem().getProperty().contain(PropertyTypes.ITEM_FUNCTIONAL);

            //isUsingItem 由 PlayerSystem.update() 每帧先复位，再写入"这次左键的物品使用是否成功"，
            //所以它为 true 表示这一下左键已经被物品用掉了（例如放置方块），不再是空挥。
            //这里依赖 WorldInputHandleSystem 在 PlayerSystem 之后执行（见 MainWorld.addAllSystems 的顺序）
            if (!handFunctional && !player.isUsingItem()) {
                //一次左键只破坏一个层级：附着物 → 墙体 → 方块（与区块渲染层级自上而下一致）
                //掉落、破坏音、残渣粒子都在 ChunkSystem 里，这里只负责按层级挑一个
                Attachment attachment = cs.getAttachment(mouseWorldPosition);
                if (attachment != null) {
                    //有附着物就优先破坏附着物，不会破坏到它下面的墙体与方块
                    cs.destroyAttachment(mouseWorldPosition);
                    Log.print(TAG, "鼠标破坏的附着物为：" + attachment.getClass().getName());
                }else if (cs.getWall(mouseWorldPosition) != null) {
                    //没有附着物才破坏墙体，同格的方块不动
                    cs.destroyWall(mouseWorldPosition);
                }else if (mouseBlock != Blocks.ARI) {
                    //都没有才破坏方块（也就是把对应坐标的方块替换成空气方块）
                    cs.destroyBlock(mouseWorldPosition);
                    Log.print(TAG, "鼠标破坏的方块为：" + mouseBlock.getClass().getName());
                }
            }
            //手持物品的左键不在这里处理：那是"使用物品本身"，由 PlayerSystem 走 LivingEntity.useItem() -> Item.use()
            //右键才是交互，手持物品时由下面的分支调用 LivingEntity.useOn() -> Item.useOn()
        }
        if (KeyBindings.PlayerInteract.wasJustPressed()) {

            /// 与方块实体交互
            if (mouseBlock instanceof BlockWithEntity blockWithEntity) {
                BlockEntity blockEntity = cs.getBlockEntities().get(blockWithEntity);
                //计算交互区域网格坐标
                BlockPos blockPos = blockEntity.getBlockPos();
                GridPoint2 gridSize = blockEntity.getInteractGridSize();
                float xn = ((mouseWorldPosition.x - blockPos.x - Block.HITBOX_START_X_OFFSET) * gridSize.x);
                float yn = ((mouseWorldPosition.y - blockPos.y - Block.HITBOX_START_Y_OFFSET) * gridSize.y);
                GridPoint2 interactGrid = new GridPoint2((int) Util.fastRound(xn), (int) Util.fastRound(yn));

                //System.out.println(interactGrid);

                //玩家空手与方块实体交互
                if (handItemStack.isVoid()) {
                    blockEntity.interact(getWorld(), player, interactGrid);
                    //TODO 空手交互事件
                    return;
                }
                //玩家手持物品与方块实体交互，方块实体的交互优先
                if (blockEntity.interactWithItem(getWorld(), player, handItemStack, interactGrid) == InteractResult.SUCCESS) {
                    if (handItemStack.getAmount() == 0) {
                        //使用成功就检测手持物品是否用完，用完就清除
                        player.getBackpack().clear(player.getHandIndex());
                    }
                    //TODO 手持物品交互事件
                    return;
                }
                //方块实体用不上这件物品，才轮到物品自己去和世界交互
                player.useOn(getWorld(), mouseWorldPosition);
            } else {
                /// 玩家与非方块实体的东西交互
                //破坏统一由左键处理（附着物 → 墙体 → 方块），空手右键不再破坏任何东西
                if (!handItemStack.isVoid()) {
                    //玩家手持物品交互
                    player.useOn(getWorld(), mouseWorldPosition);
                }
            }
        }
    }

    @Override
    public void batchRender (Batch batch) {
    }

    @Override
    public void shapeRender (ShapeRenderer shapeRenderer) {
        this.renderShape(shapeRenderer);
    }

    @Override
    public void renderShape(ShapeRenderer batch) {
        this.renderBlockCheckBox(batch);
    }

    @Override
    public boolean keyDown (int keycode) {
        if (InputBinding.isCaptured()) return false;
        this.pressedKeys.add(keycode);
        return false;
    }

    @Override
    public boolean keyUp (int keycode) {
        //独占期间或跨越独占阶段仍按住的键，其抬起不属于普通世界输入。
        //即使输入已经恢复，没有普通按下配对的抬起也不会派发给世界。
        if (InputBinding.isKeySuppressed(keycode) || !this.pressedKeys.remove(keycode)) return false;
        this.pendingKeyInputs.add(new EventPosterWorldKeyInput(getWorld(), keycode));
        return false;
    }

    @Override
    public boolean keyTyped (char character) {
        return false;
    }

    @Override
    public boolean touchDown (int screenX, int screenY, int pointer, int button) {
        if (InputBinding.isCaptured()) return false;
        this.pressedButtons.add(pressedButtonId(pointer, button));
        return false;
    }

    @Override
    public boolean touchUp (int screenX, int screenY, int pointer, int button) {
        //与键盘抬起同理：独占输入期间产生的鼠标抬起不能派发给世界。
        long pressedButton = pressedButtonId(pointer, button);
        if (InputBinding.isButtonSuppressed(button) || !this.pressedButtons.remove(pressedButton)) return false;
        //EventBus.getInstance().callEvent(EventBus.EventType.ButtonInput, screenX, screenY, pointer, button);
        this.pendingButtonInputs.add(
            new EventPosterWorldButtonInput(getWorld(), screenX, screenY, pointer, button));
        return false;
    }

    /**
     * 将指针与按键合成为一次按下归属的唯一标识。
     *
     * @param pointer 触控指针编号
     * @param button 鼠标按键编号
     * @return 可用于配对按下和抬起的标识
     */
    private static long pressedButtonId (int pointer, int button) {
        return ((long) pointer << 32) | (button & 0xffffffffL);
    }

    @Override
    public boolean touchCancelled (int screenX, int screenY, int pointer, int button) {
        if (InputBinding.isCaptured()) return false;
        return false;
    }

    @Override
    public boolean touchDragged (int screenX, int screenY, int pointer) {
        if (InputBinding.isCaptured()) return false;
        return false;
    }

    @Override
    public boolean mouseMoved (int screenX, int screenY) {
        if (InputBinding.isCaptured()) return false;
        return false;
    }

    @Override
    public boolean scrolled (float amountX, float amountY) {
        //聊天等独占输入界面不接收快捷栏滚动，也不累积到回到HUD后误切换。
        if (InputBinding.isCaptured()) return false;
        //背包/创造界面打开时滚轮不切换快捷栏，防止误操作
        if (GUISystem.getInstance().getCurScreen() != PlayerSystem.PLAYER_HUD_SCREEN) return false;
        //只累积，真正切换在 tick 里完成
        this.pendingScroll += amountY;
        return false;
    }

    @Override
    public void dispose () {
        InputHandleSystem.getInstance().removeProcessor(this);
        this.pendingKeyInputs.clear();
        this.pendingButtonInputs.clear();
        this.pressedKeys.clear();
        this.pressedButtons.clear();
        super.dispose();
    }

    /**
     * 获取玩家所在的方块坐标
     */
    public BlockPosition getPlayerBlockPosition() {
        BlockPosition bp = new BlockPosition();
        Vector2 playerCenter = playerSystem.getPlayer().getCenterPos();
        bp.setX((int) Util.fastRound(playerCenter.x));
        bp.setY((int) Util.fastRound(playerCenter.y));
        return bp;
    }

    /**
     * 获取鼠标指向的方块坐标
     * */
    public static BlockPosition getMouseBlockPosition() {
        Vector2 wp = Util.getMouseWorldPosition();
        //return new BlockPosition((int) Math.floor(wp.x), (int) Math.floor(wp.y));
        return new BlockPosition((int) Util.fastRound(wp.x), (int) Util.fastRound(wp.y));
    }

    /**
     * 绘制方块选中框
     */
    private void renderBlockCheckBox (ShapeRenderer batch) {
        if (this.mouseBlockPosition != null) {
            batch.setColor(Color.BLACK);
            batch.rect(
                this.mouseBlockPosition.getX() + Block.HITBOX_START_X_OFFSET + 0.1f,
                this.mouseBlockPosition.getY() + Block.HITBOX_START_Y_OFFSET + 0.1f,
                0.8f,
                0.8f);
            batch.setColor(Color.WHITE);
        }
    }

    @Override
    public int getRenderPriority () {
        return 5000;
    }
}
