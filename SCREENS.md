# QShop 界面命名表

**用途**：和 AI 对话时用一句话点明要改哪个界面，避免"那个交易界面"产生歧义。
说 **中文名** 或 **稳定 ID** 都可以，两者一一对应。

表中 `client/…` 相对目标目录的 `src/main/java/com/qshop/`。按你正在改的游戏版本打开 [Forge 1.20.1 客户端源](platforms/forge-1.20.1/src/main/java/com/qshop/client/)、[NeoForge 1.21.1 客户端源](platforms/neoforge-1.21.1/src/main/java/com/qshop/client/) 或 [NeoForge 26.1.2 客户端源](platforms/neoforge-26.1.2/src/main/java/com/qshop/client/)。同一个稳定 ID 表示同一个界面，不表示三版行号、渲染 API 或输入实现相同。旧发行分支继续使用自己的命名表。

---

## 界面清单

| 中文名（对话用） | 稳定 ID | Java 类 | 源文件 | 说明 |
|---|---|---|---|---|
| 商店主界面 | `SHOP` | `ShopScreen` | `client/ShopScreen.java` | 左侧子商店 tab 栏 + 7x3 / 8x4 交易格子网格；支持平滑滚动、搜索、编辑模式拖拽排序 |
| 交易悬浮窗 | `TRADE_POPUP` | `ShopScreen` 内部浮层 | `client/ShopScreen.java`（`openTrade`） | 数量输入框、滑块、步长按钮、确认/取消 |
| 带走势图的交易悬浮窗 | `TRADE_POPUP_CHART` | `ShopScreen` 内部浮层 | `client/ShopScreen.java`（`syncTradeDebugScreen`） | 交易窗旁显示价格走势图，位置与普通弹窗分别调试 |
| 交易条目设置 | `TRADE_SETTINGS` | `ShopEditDialog` | `client/ShopEditDialog.java` | `ShopScreen.openAdd` / `openEdit` 使用不同构造器；包含定价选边、周期和限购 |
| 物品浏览器 | `ITEM_PICKER` | `ItemPickerScreen` | `client/ItemPickerScreen.java` | 全部物品 / 背包物品切换 + 搜索 + 分页网格，选一个物品返回 |
| 子商店设置 | `TAB_SETTINGS` | `TabEditDialog` | `client/TabEditDialog.java` | 编辑一个子商店(tab)：名称、图标、描述、任务/阶段要求、未满足时是否显示 |
| 商店信息 | `SHOP_INFO` | `ShopInfoDialog` | `client/ShopInfoDialog.java` | 编辑商店本身：商店名称、图标、默认货币 |
| 物品 NBT 编辑器 | `ITEM_NBT` | `ItemNbtScreen` | `client/ItemNbtScreen.java` | 编辑单个物品的数量与 NBT(SNBT 文本框) |

> 界面反馈请写明是新增还是编辑，以及具体页签和加载器。示例：NeoForge 26.1.2 的 `TRADE_SETTINGS` → Limits → 随机市场周期。

### 可选 JEI 配方页（Forge、NeoForge、Fabric）

`JEI_QSHOP_OFFER` 由 JEI 自己渲染，不是 QShop 的 F8 调试界面。四个原生适配分别在 `platforms/forge-1.20.1`、`platforms/neoforge-1.21.1`、`platforms/neoforge-26.1.2`、`platforms/fabric-1.20.1` 的 `src/main/java/com/qshop/compat/jei/JeiTradeCategory.java`。
真实物品可按 JEI 的 R／U 查找；货币和动态基础价仅供参考。服务器允许时可打开真实的 `TRADE_POPUP`，不会直接成交。

### 全局共享控件（改它们会同时影响所有界面）

说"按钮文字"、"勾选框"、"滑块"这类问题时，命中的是下面这几个类，会一次性影响上表**全部**界面：

| 控件 | 类 | 文件 |
|---|---|---|
| 按钮 | `QButton` | `client/QButton.java` |
| 图标按钮（关闭/布局/加号/编辑/搜索） | `QIconButton` | `client/QIconButton.java` |
| 勾选框 | `QCheckbox` | `client/QCheckbox.java` |
| 滑块 | `QSlider` | `client/QSlider.java` |
| 带 § 的输入框 | `QEditBox` | `client/QEditBox.java` |
| 多行文本框 | `MultilineTextBox` | `client/MultilineTextBox.java` |
| 全部 GUI 材质 | `ShopTextures` | `client/ShopTextures.java` |
| 界面基类（局部缩放、坐标换算、滚轮缩放） | `QShopScreen` / `QShopScreenInput` | `client/QShopScreen.java` / `client/QShopScreenInput.java` |

---

## 代码里的同一套名字

`client/ShopLayoutDebug.java` 的 `DebugScreen` 枚举登记了同样的标识符，供 F8 布局调试器显示：

```java
SHOP, TRADE_POPUP, TRADE_POPUP_CHART, TRADE_SETTINGS, ITEM_PICKER, TAB_SETTINGS, SHOP_INFO, ITEM_NBT
```

`TRADE_POPUP` 和 `TRADE_POPUP_CHART` 都是 `ShopScreen` 内部浮层，不会作为独立 `Screen` 调用 `beginScreen`。宿主通过 `setTradePopupScreen` 切换 F8 调试目标；关闭浮层时恢复主商店。

---

## 维护约定

- **新增界面**：往本表加一行（中文名 + 稳定 ID + 类 + 文件），并在 `DebugScreen` 枚举里加同名常量。
- **重命名 / 删除界面**：同步更新本表和三个目标的 `ShopLayoutDebug.DebugScreen`；涉及的平台在各自目标目录验收，不复制另一平台的渲染实现。
- **稳定 ID 一旦被对话引用过就不要改**，改名等于让之前所有对话记录失去指向。中文名可以调整措辞。
- 界面内的**局部区域**（如交易悬浮窗里的"数量输入框"、"滑块"）不单独登记 ID，直接用中文描述局部位置即可。
