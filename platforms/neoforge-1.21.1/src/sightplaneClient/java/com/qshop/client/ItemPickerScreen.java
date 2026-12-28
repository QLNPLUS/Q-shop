package com.qshop.client;

import com.qshop.client.presentation.ShopUi;
import com.qshop.config.QShopCommonConfig;
import com.qshop.util.ItemStackData;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.ModList;

import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 物品选择界面:全物品模式(全部已注册物品 + 常见 NBT 变体 + TACZ 枪械/配件)与背包模式。
 * 搜索支持:普通文字按名称、#标签(如 #minecraft:planks)、@命名空间(如 @tacz)。
 * 网格带平滑滚动动画;选择后通过回调返回 ItemStack;返回/关闭均回到上一个界面。
 */
public class ItemPickerScreen extends QShopScreen {

    public interface Picker {
        void onPick(ItemStack stack);
    }

    private static final int GUI_W = 250;
    private int pickerWidth(){return ShopSurface.active()?310:GUI_W;}
    private static final int GUI_H = 214;
    private int pickerHeight(){return ShopSurface.active()?290:GUI_H;}
    private static final int COLS = 8;
    private int pickerCols(){return ShopSurface.active()&&formalGrid!=null?formalGrid[4]:ShopSurface.active()?10:COLS;}
    private static final int ROWS = 5;
    private int pickerRows(){return ShopSurface.active()&&formalGrid!=null?formalGrid[5]:ShopSurface.active()?7:ROWS;}
    private static final int CELL = 28;
    private int pickerCell(){return ShopSurface.active()?28:CELL;}

    private final Screen previous;
    private final Picker picker;
    private final List<ItemStack> allItems = new ArrayList<>();
    private final List<ItemStack> visible = new ArrayList<>();

    private boolean allMode = true;
    private String search = "";
    private int scroll = 0;
    private float scrollAnim = 0;
    private boolean draggingScrollbar = false;
    private int left;
    private int top;
    private EditBox searchBox;
    private QButton pickerModeButton;
    private QIconButton pickerCloseButton;
    private QButton pickerBackButton;
    private ShopAdminForm formal;
    private int[] formalGrid,formalTools;
    private int formalSignature,searchCap;
    private double formalScale=Double.NaN;
    private boolean librarySearch;
    private static final int[] FORM_SPEC={310,290,160,16,1,80,1,100},ROW_MIN={16},ROW_GAPS={0};
    private record PickerPlan(ShopAdminForm frame,int[] grid,int[] tools){}
    private PickerPlan planPicker(double scale){
        var plan=ShopAdminForm.fit(width,height,scale,FORM_SPEC,ROW_MIN,ROW_GAPS,0);if(plan==null)return null;
        var body=plan.body();int y=plan.row(0).y1()+plan.section();
        int[] grid=ShopUi.fixedGrid(new int[]{body.x0(),y,body.x1()-body.x0(),body.y1()-y},CELL,4,10,2,7);
        if(grid==null||grid.length!=7)return null;
        var band=plan.title();int control=plan.controlH();
        int mode=Math.max(ShopUi.textWidth(Component.translatable("qshop.gui.all_items"),"body",scale),
            ShopUi.textWidth(Component.translatable("qshop.gui.inventory_items"),"body",scale))+2*plan.gap();
        mode=Math.max(mode,control);
        var tools=ShopUi.anchoredRow(band.x0(),band.y0(),band.x1()-band.x0(),control,plan.gap(),
            new int[]{32,mode,control},new int[]{32,mode,control},new int[]{band.x1()-band.x0(),mode,control},new int[]{1,0,0},new int[]{0,0,0});
        return tools==null||tools.length!=12?null:new PickerPlan(plan,grid,tools);
    }
    private void commitPicker(PickerPlan p,double scale){
        formal=p.frame();formalGrid=p.grid();formalTools=p.tools();formalScale=scale;formalSignature=ShopAdminForm.signature();
    }

    public ItemPickerScreen(Screen previous, Picker picker) {
        super(Component.translatable("qshop.gui.pick_item"));
        this.previous = previous;
        this.picker = picker;
        this.allMode = QShopCommonConfig.itemPickerAllMode();
    }

    @Override
    protected int qshopContentWidth() {
        return pickerWidth();
    }

    @Override
    protected int qshopContentHeight() {
        return pickerHeight();
    }

    @Override
    protected void init() {
        ShopUi.retryWorkspace(this);formal=null;formalGrid=null;formalScale=Double.NaN;
        if(ShopSurface.active()){
            double scale=QShopScreenInput.renderScale();var plan=planPicker(scale);
            if(plan==null){
                double fitted=ShopUi.nearestFittingScale(scale,QShopScreenInput.scaleBounds().maximum(),candidate->planPicker(candidate)!=null);
                if(Double.isFinite(fitted)){QShopCommonConfig.setGuiScale(fitted);scale=QShopScreenInput.renderScale();plan=planPicker(scale);}
            }
            if(plan==null)ShopUi.rejectWorkspace(this);else commitPicker(plan,scale);
        }
        ShopLayoutDebug.beginScreen(ShopLayoutDebug.DebugScreen.ITEM_PICKER);
        this.left = (this.width - pickerWidth()) / 2;
        this.top = (this.height - pickerHeight()) / 2;
        if (allItems.isEmpty()) {
            for (Item item : BuiltInRegistries.ITEM) {
                if (item == Items.AIR) {
                    continue;
                }
                allItems.add(new ItemStack(item));
                addNbtVariants(allItems, item);
            }
            addTaczItems(allItems);
        }
        rebuild();
    }

    /** 为"同名不同 NBT"的物品补充常用变体(药水/喷溅/滞留/药箭/附魔书) */
    private static void addNbtVariants(List<ItemStack> list, Item item) {
        if (item == Items.POTION || item == Items.SPLASH_POTION || item == Items.LINGERING_POTION || item == Items.TIPPED_ARROW) {
            for (var potion : BuiltInRegistries.POTION.holders().toList()) {
                ItemStack stack = new ItemStack(item);
                stack.set(DataComponents.POTION_CONTENTS,
                        new net.minecraft.world.item.alchemy.PotionContents(potion));
                list.add(stack);
            }
        } else if (item == Items.ENCHANTED_BOOK) {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.level != null) {
                minecraft.level.registryAccess().lookup(Registries.ENCHANTMENT).ifPresent(lookup ->
                        lookup.listElements().forEach(enchantment -> {
                            int max = enchantment.value().getMaxLevel();
                            for (int level = 1; level <= max; level++) {
                                list.add(net.minecraft.world.item.EnchantedBookItem.createForEnchantment(
                                        new net.minecraft.world.item.enchantment.EnchantmentInstance(enchantment, level)));
                            }
                        }));
            }
        }
    }

    /**
     * TACZ(永恒枪械工坊)兼容。优先读取 TACZ 的 TimelessAPI，因为服务器数据包内容
     * 会在登录后同步到 TACZ 的客户端缓存，而不是 Minecraft 客户端资源管理器的 custom 路径。
     */
    private static void addTaczItems(List<ItemStack> list) {
        if (!ModList.get().isLoaded("tacz")) {
            return;
        }
        if (addTaczApiItems(list)) {
            return;
        }
        addTaczResourceItems(list);
    }

    /**
     * 通过反射调用 TACZ 的公开 API，避免把 TACZ 变成 QShop 的强制依赖。
     * Builder 会根据 index 的 item_type 创建正确的枪械物品，并写入完整 NBT。
     */
    private static boolean addTaczApiItems(List<ItemStack> list) {
        int before = list.size();
        try {
            Class<?> api = Class.forName("com.tacz.guns.api.TimelessAPI");
            Class<?> gunBuilder = Class.forName("com.tacz.guns.api.item.builder.GunItemBuilder");
            addTaczGunIndexes(list, invokeStatic(api, "getAllCommonGunIndex"), gunBuilder);

            addTaczSimpleIndexes(list, invokeStatic(api, "getAllCommonAttachmentIndex"),
                    Class.forName("com.tacz.guns.api.item.builder.AttachmentItemBuilder"));
            addTaczSimpleIndexes(list, invokeStatic(api, "getAllCommonAmmoIndex"),
                    Class.forName("com.tacz.guns.api.item.builder.AmmoItemBuilder"));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            return false;
        }
        return list.size() > before;
    }

    private static void addTaczGunIndexes(List<ItemStack> list, Object indexes, Class<?> builderClass)
            throws ReflectiveOperationException {
        if (!(indexes instanceof Iterable<?> iterable)) {
            return;
        }
        for (Object value : iterable) {
            if (!(value instanceof Map.Entry<?, ?> entry) || !(entry.getKey() instanceof ResourceLocation id)) {
                continue;
            }
            try {
                Object index = entry.getValue();
                Object data = invoke(index, "getGunData");
                Object modes = invoke(data, "getFireModeSet");
                if (!(modes instanceof List<?> fireModes) || fireModes.isEmpty()) {
                    continue;
                }
                Object builder = invokeStatic(builderClass, "create");
                builder = invoke(builder, "setId", id);
                builder = invoke(builder, "setFireMode", fireModes.get(0));
                builder = invoke(builder, "setAmmoCount", ((Number) invoke(data, "getAmmoAmount")).intValue());
                builder = invoke(builder, "setHeatData", invoke(data, "hasHeatData"));
                builder = invoke(builder, "setAmmoInBarrel", true);
                Object result = invoke(builder, "build");
                if (result instanceof ItemStack stack && !stack.isEmpty()) {
                    list.add(stack);
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // 单个损坏的 index 不应阻止其他数据包物品显示。
            }
        }
    }

    private static void addTaczSimpleIndexes(List<ItemStack> list, Object indexes, Class<?> builderClass)
            throws ReflectiveOperationException {
        if (!(indexes instanceof Iterable<?> iterable)) {
            return;
        }
        for (Object value : iterable) {
            if (!(value instanceof Map.Entry<?, ?> entry) || !(entry.getKey() instanceof ResourceLocation id)) {
                continue;
            }
            try {
                Object builder = invokeStatic(builderClass, "create");
                builder = invoke(builder, "setId", id);
                Object result = invoke(builder, "build");
                if (result instanceof ItemStack stack && !stack.isEmpty()) {
                    list.add(stack);
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // 单个损坏的 index 不应阻止其他数据包物品显示。
            }
        }
    }

    private static Object invokeStatic(Class<?> type, String name, Object... args) throws ReflectiveOperationException {
        return findMethod(type, name, args).invoke(null, args);
    }

    private static Object invoke(Object target, String name, Object... args) throws ReflectiveOperationException {
        return findMethod(target.getClass(), name, args).invoke(target, args);
    }

    private static Method findMethod(Class<?> type, String name, Object... args) throws NoSuchMethodException {
        for (Method method : type.getMethods()) {
            Class<?>[] parameterTypes = method.getParameterTypes();
            if (!method.getName().equals(name) || parameterTypes.length != args.length) {
                continue;
            }
            boolean compatible = true;
            for (int i = 0; i < args.length; i++) {
                if (args[i] == null ? parameterTypes[i].isPrimitive()
                        : !wrapPrimitive(parameterTypes[i]).isInstance(args[i])) {
                    compatible = false;
                    break;
                }
            }
            if (compatible) {
                return method;
            }
        }
        throw new NoSuchMethodException(type.getName() + "#" + name);
    }

    private static Class<?> wrapPrimitive(Class<?> type) {
        if (!type.isPrimitive()) {
            return type;
        }
        if (type == boolean.class) return Boolean.class;
        if (type == byte.class) return Byte.class;
        if (type == short.class) return Short.class;
        if (type == int.class) return Integer.class;
        if (type == long.class) return Long.class;
        if (type == float.class) return Float.class;
        if (type == double.class) return Double.class;
        if (type == char.class) return Character.class;
        return type;
    }

    /** 旧版 TACZ 的资源路径回退，兼容本地 custom 资源包。 */
    private static void addTaczResourceItems(List<ItemStack> list) {
        try {
            ResourceManager rm = Minecraft.getInstance().getResourceManager();
            Item gunItem = firstItem("tacz:modern_kinetic_gun", "tacz:gun");
            Item attachmentItem = firstItem("tacz:attachment", "tacz:modern_kinetic_attachment");
            Item ammoItem = firstItem("tacz:ammo", "tacz:modern_kinetic_ammo");
            if (gunItem == null || gunItem == Items.AIR) {
                return; // 未安装 TACZ
            }
            Map<ResourceLocation, Resource> found = rm.listResources("custom",
                    rl -> rl.getPath().endsWith(".json") && rl.getPath().contains("/data/tacz/index/"));
            for (Map.Entry<ResourceLocation, Resource> entry : found.entrySet()) {
                String path = entry.getKey().getPath();
                String[] seg = path.split("/");
                // custom/<pack>/data/<ns>/index/<kind>/<file>.json
                if (seg.length < 7 || !seg[2].equals("data") || !seg[4].equals("index")) {
                    continue;
                }
                String ns = seg[3];
                String kind = seg[5];
                String file = seg[seg.length - 1];
                String id = file.substring(0, file.length() - 5);
                Item item = switch (kind) {
                    case "guns" -> gunItem;
                    case "attachments" -> attachmentItem;
                    case "ammo" -> ammoItem;
                    default -> null;
                };
                if (item == null) {
                    continue;
                }
                ItemStack stack = new ItemStack(item);
                CompoundTag tag = new CompoundTag();
                String tagKey = switch (kind) {
                    case "guns" -> "GunId";
                    case "attachments" -> "AttachmentId";
                    default -> "AmmoId";
                };
                tag.putString(tagKey, ns + ":" + id);
                ItemStackData.setCustomTag(stack, tag);
                // 显示名(索引 JSON 的 name 字段,可能是语言键)
                try {
                    Resource res = entry.getValue();
                    try (InputStream in = res.open()) {
                        String content = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                        var obj = com.google.gson.JsonParser.parseString(content).getAsJsonObject();
                        if (obj.has("name") && obj.get("name").isJsonPrimitive()) {
                            String nameKey = obj.get("name").getAsString();
                            String display = I18n.get(nameKey);
                            if (display == null || display.isEmpty() || display.equals(nameKey)) {
                                display = nameKey;
                            }
                            ItemStackData.setHoverName(stack, Component.literal(display));
                        }
                    }
                } catch (Exception ignored) {
                }
                list.add(stack);
            }
        } catch (Exception ignored) {
        }
    }

    private static Item firstItem(String... ids) {
        for (String id : ids) {
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
            if (item != null && item != Items.AIR) {
                return item;
            }
        }
        return null;
    }

    /** 返回上一个界面(取消/关闭/Esc) */
    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(previous);
    }

    private int px(ShopLayoutDebug.PickerWidget widget, int normalX) {
        return ShopLayoutDebug.x(widget, normalX);
    }

    private int py(ShopLayoutDebug.PickerWidget widget, int normalY) {
        return ShopLayoutDebug.y(widget, normalY);
    }

    private int pickerCloseX(){return left+pickerWidth()-(ShopSurface.active()?28:20);}
    private int pickerModeX(){
        return ShopSurface.active()?pickerCloseX()-88-ShopSurface.metric("peerGap",3):left+81;
    }

    private void rebuild() {
        this.clearWidgets();

        // 顶行:模式切换(居中)+ 关闭(右);返回按钮在底部中间
        pickerModeButton=addRenderableWidget(new QButton(px(ShopLayoutDebug.PickerWidget.MODE_BUTTON, pickerModeX()),
                py(ShopLayoutDebug.PickerWidget.MODE_BUTTON, top + 6), 88, 14,
                Component.translatable(allMode ? "qshop.gui.all_items" : "qshop.gui.inventory_items"), b -> {
                    allMode = !allMode;
                    QShopCommonConfig.setItemPickerAllMode(allMode);
                    // 切换后同步按钮文字:显示背包物品时按钮显示"背包物品"
                    b.setMessage(Component.translatable(allMode ? "qshop.gui.all_items" : "qshop.gui.inventory_items"));
                    scroll = 0;
                    scrollAnim = 0;
                    refreshVisible();
                }));
        pickerCloseButton=addRenderableWidget(new QIconButton(px(ShopLayoutDebug.PickerWidget.CLOSE_BUTTON, pickerCloseX()),
                py(ShopLayoutDebug.PickerWidget.CLOSE_BUTTON, top + 6), ShopTextures.Icon.CLOSE, this::onClose));
        pickerBackButton=addRenderableWidget(new QButton(px(ShopLayoutDebug.PickerWidget.BACK_BUTTON, left+(ShopSurface.active()?(pickerWidth()-110)/2:70)),
                py(ShopLayoutDebug.PickerWidget.BACK_BUTTON, top+(ShopSurface.active()?pickerHeight()-24:190)), 110, 16,
                Component.translatable("qshop.gui.back"), b -> onClose()));

        searchBox=createPickerSearch(search);
        addRenderableWidget(searchBox);
        if(formal!=null&&ShopSurface.active())bindPickerWidgets();

        refreshVisible();
    }

    private EditBox createPickerSearch(String value){
        EditBox field=null;librarySearch=false;
        if(ShopSurface.active()&&formal!=null){
            var r=formal.row(0);searchCap=formal.bodyCap();
            field=ShopUi.inputField(font,r.x0(),r.y0(),ShopAdminForm.width(r),ShopAdminForm.height(r),Component.translatable("qshop.gui.search"),searchCap);
            librarySearch=field!=null;
        }
        if(field==null){
            field=new EditBox(font,px(ShopLayoutDebug.PickerWidget.SEARCH_BOX,left+14),py(ShopLayoutDebug.PickerWidget.SEARCH_BOX,top+28),
                ShopSurface.active()?pickerWidth()-28:222,14,Component.literal(""));
            field.setBordered(false);
        }
        field.setMaxLength(40);field.setValue(value);
        field.setResponder(s->{search=s==null?"":s;scroll=0;scrollAnim=0;refreshVisible();});
        return field;
    }
    private void bindPickerWidgets(){
        ShopAdminForm.place(pickerModeButton,ShopViewport.rect(formalTools,4));ShopAdminForm.place(pickerCloseButton,ShopViewport.rect(formalTools,8));
        ShopAdminForm.place(pickerBackButton,formal.action(0));ShopAdminForm.place(searchBox,formal.row(0));
    }
    @Override protected int[] qshopGlassRects(){return ShopSurface.active()&&formal!=null?ShopAdminForm.pack(formal.frame()):super.qshopGlassRects();}
    @Override protected void resolveContentGeometry(double scale){
        if(!ShopSurface.active()||formal==null||draggingScrollbar)return;
        boolean changed=formalSignature!=ShopAdminForm.signature();if(scale==formalScale&&!changed)return;
        PickerPlan plan=planPicker(scale);
        if(plan==null&&changed){
            double fitted=ShopUi.nearestFittingScale(scale,QShopScreenInput.scaleBounds().maximum(),candidate->planPicker(candidate)!=null);
            if(Double.isFinite(fitted)){QShopCommonConfig.setGuiScale(fitted);scale=QShopScreenInput.renderScale();plan=planPicker(scale);}
        }
        if(plan==null){QShopCommonConfig.setGuiScale(formalScale);return;}
        int first=scroll/pickerCell()*pickerCols(),oldCap=searchCap;
        commitPicker(plan,scale);
        scroll=Mth.clamp(first/pickerCols()*pickerCell(),0,maxScroll());scrollAnim=scroll;
        if(formal.bodyCap()!=oldCap&&librarySearch){
            var old=searchBox;boolean focus=old.isFocused();int cursor=old.getCursorPosition();String highlight=old.getHighlighted(),draft=old.getValue();
            searchBox=createPickerSearch(draft);removeWidget(old);addRenderableWidget(searchBox);
            searchBox.setCursorPosition(cursor);
            int anchor=cursor;if(!highlight.isEmpty()&&cursor>=highlight.length()&&draft.regionMatches(cursor-highlight.length(),highlight,0,highlight.length()))anchor=cursor-highlight.length();
            else if(!highlight.isEmpty()&&cursor+highlight.length()<=draft.length()&&draft.regionMatches(cursor,highlight,0,highlight.length()))anchor=cursor+highlight.length();
            searchBox.setHighlightPos(anchor);if(focus){setFocused(searchBox);searchBox.setFocused(true);}
        }
        bindPickerWidgets();
    }
    private int gridX(){return ShopSurface.active()&&formalGrid!=null?formalGrid[0]:px(ShopLayoutDebug.PickerWidget.GRID,left+13);}
    private int gridY(){return ShopSurface.active()&&formalGrid!=null?formalGrid[1]:py(ShopLayoutDebug.PickerWidget.GRID,top+46);}
    private ShopSurfaceLayout.Clip pickerScrollLane(){
        var lane=formal.scrollLane();return ShopSurfaceLayout.Clip.box(lane.x0(),gridY(),lane.x1()-lane.x0(),scrollbarHeight());
    }
    private void refreshVisible() {
        visible.clear();
        List<ItemStack> source;
        if (allMode) {
            source = allItems;
        } else {
            source = new ArrayList<>();
            var player = Minecraft.getInstance().player;
            if (player != null) {
                var inv = player.getInventory();
                for (int i = 0; i < inv.getContainerSize(); i++) {
                    ItemStack s = inv.getItem(i);
                    if (!s.isEmpty()) {
                        source.add(s.copy());
                    }
                }
            }
        }
        String query = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        if (query.startsWith("#")) {
            // 标签搜索:如 #minecraft:planks 或 #planks
            String tagId = query.substring(1);
            if (!tagId.contains(":")) {
                tagId = "minecraft:" + tagId;
            }
            ResourceLocation tagRl = ResourceLocation.tryParse(tagId);
            if (tagRl != null) {
                TagKey<Item> tagKey = TagKey.create(Registries.ITEM, tagRl);
                for (ItemStack s : source) {
                    if (s.is(tagKey)) {
                        visible.add(s);
                    }
                }
            }
        } else if (query.startsWith("@")) {
            // 命名空间搜索:如 @tacz
            String ns = query.substring(1);
            for (ItemStack s : source) {
                ResourceLocation id = BuiltInRegistries.ITEM.getKey(s.getItem());
                if (id.getNamespace().startsWith(ns)) {
                    visible.add(s);
                }
            }
        } else {
            for (ItemStack s : source) {
                if (query.isEmpty() || s.getHoverName().getString().toLowerCase(Locale.ROOT).contains(query)) {
                    visible.add(s);
                }
            }
        }
    }

    private int totalRows() {
        return (int) Math.ceil(visible.size() / (float) pickerCols());
    }

    /** 最大像素滚动量:允许平滑滚动到最后一行完整对齐 */
    private int maxScroll() {
        return Math.max(0, totalRows() * pickerCell() - pickerRows() * pickerCell());
    }

    /** 由鼠标坐标计算悬浮/点击的条目序号,-1 表示不在网格视口内 */
    private int indexAt(double mouseX, double mouseY) {
        int gx = gridX();
        int gy = gridY();
        int viewW = pickerCols() * pickerCell();
        int viewH = pickerRows() * pickerCell();
        if (mouseX < gx || mouseX >= gx + viewW || mouseY < gy || mouseY >= gy + viewH) {
            return -1;
        }
        int c = (int) Math.floor((mouseX - gx) / pickerCell());
        int r = (int) Math.floor((mouseY - gy + scrollAnim) / pickerCell());
        int index = r * pickerCols() + c;
        if (c < 0 || c >= pickerCols() || r < 0 || index < 0 || index >= visible.size()) {
            return -1;
        }
        return index;
    }

    @Override
    protected boolean mouseClickedContent(double mouseX, double mouseY, int button) {
        // 先全部取消聚焦,再聚焦被点击的输入框
        if (searchBox != null) {
            searchBox.setFocused(false);
            if (searchBox.mouseClicked(mouseX, mouseY, button)) {
                searchBox.setFocused(true);
                return true;
            }
        }
        if (button == 0 && maxScroll() > 0 && isOverScrollbar(mouseX, mouseY)) {
            draggingScrollbar = true;
            updateScrollFromMouse(mouseY);
            return true;
        }
        int index = indexAt(mouseX, mouseY);
        if (index >= 0) {
            if (picker != null) {
                picker.onPick(visible.get(index).copy());
            }
            onClose();
            return true;
        }
        return super.mouseClickedContent(mouseX, mouseY, button);
    }

    @Override
    protected boolean mouseDraggedContent(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (draggingScrollbar && maxScroll() > 0) {
            updateScrollFromMouse(mouseY);
            return true;
        }
        return super.mouseDraggedContent(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    protected boolean mouseReleasedContent(double mouseX, double mouseY, int button) {
        if (draggingScrollbar) {
            draggingScrollbar = false;
            return true;
        }
        return super.mouseReleasedContent(mouseX, mouseY, button);
    }

    private int scrollbarX() {
        if(ShopSurface.active()&&formal!=null){var lane=pickerScrollLane();return lane.x0()+ShopAdminForm.width(lane)/2;}
        return gridX()+pickerCols()*pickerCell()+2;
    }

    private int scrollbarY() {
        return gridY();
    }

    private int scrollbarHeight() {
        return pickerRows() * pickerCell();
    }

    private boolean isOverScrollbar(double mouseX, double mouseY) {
        if(ShopSurface.active()&&formal!=null)return ShopSurfaceLayout.contains(pickerScrollLane(),mouseX,mouseY);
        int sbX = scrollbarX();
        int sbY = scrollbarY();
        return mouseX >= sbX - 2 && mouseX <= sbX + 5 && mouseY >= sbY && mouseY <= sbY + scrollbarHeight();
    }

    private void updateScrollFromMouse(double mouseY) {
        int maxPx = maxScroll();
        if (maxPx <= 0) {
            scroll = 0;
            return;
        }
        int zoneY = scrollbarY();
        int zoneH = scrollbarHeight();
        int total = maxPx + zoneH;
        if(ShopSurface.active()&&formal!=null){
            var r=pickerScrollLane();int[] thumb=ShopUi.scrollThumb(r.x0(),r.y0(),ShopAdminForm.width(r),zoneH,zoneH,total,scroll,QShopScreenInput.renderScale());
            if(thumb!=null&&thumb.length==4)scroll=ShopUi.scrollOffset(r.x0(),r.y0(),ShopAdminForm.width(r),zoneH,zoneH,total,scroll,mouseY,thumb[3]/2.0,QShopScreenInput.renderScale());
            return;
        }
        int knobH = Math.max(8, zoneH * zoneH / total);
        int travel = Math.max(1, zoneH - knobH);
        double ratio = Mth.clamp((mouseY - zoneY - knobH / 2.0D) / travel, 0.0D, 1.0D);
        scroll = (int) Math.round(ratio * maxPx);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_F8 && ShopLayoutDebug.isConfiguredEnabled()) {
            ShopLayoutDebug.toggle();
            rebuild();
            return true;
        }
        if (ShopLayoutDebug.isEnabled() && (searchBox == null || !searchBox.isFocused())) {
            if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_TAB) {
                ShopLayoutDebug.selectNext((modifiers & org.lwjgl.glfw.GLFW.GLFW_MOD_SHIFT) != 0);
                return true;
            }
            int step = (modifiers & org.lwjgl.glfw.GLFW.GLFW_MOD_ALT) != 0 ? 1 : 5;
            int dx = 0;
            int dy = 0;
            if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT) dx = -step;
            if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT) dx = step;
            if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_UP) dy = -step;
            if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN) dy = step;
            if (dx != 0 || dy != 0) {
                ShopLayoutDebug.moveSelected(dx, dy);
                rebuild();
                return true;
            }
        }
        if (searchBox != null && searchBox.isFocused() && searchBox.keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (searchBox != null && searchBox.isFocused() && searchBox.charTyped(codePoint, modifiers)) {
            return true;
        }
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    protected boolean mouseScrolledContent(double mouseX, double mouseY, double deltaX, double deltaY) {
        int maxPx = maxScroll();
        if (maxPx > 0 && deltaY != 0.0D) {
            int step = scrollDeltaPixels(deltaY, Math.max(10, pickerCell() / 2));
            int ns = Mth.clamp(scroll - step, 0, maxPx);
            if (ns != scroll) {
                scroll = ns;
                return true;
            }
        }
        return super.mouseScrolledContent(mouseX, mouseY, deltaX, deltaY);
    }

    @Override
    protected void renderContent(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if(ShopSurface.active()&&formal!=null){formal.header(this,g,font,title,ShopSurface.widgetRects(pickerModeButton,pickerCloseButton));}
        else if(ShopSurface.active()){if(!qshopGlassPainted())ShopSurface.surface(g,"panel",left,top,pickerWidth(),pickerHeight(),0);}
        else ShopTextures.panelPicker(g,
                px(ShopLayoutDebug.PickerWidget.PANEL, left),
                py(ShopLayoutDebug.PickerWidget.PANEL, top));


        // 像素平滑滚动动画(基于真实帧间隔指数缓动,帧率无关)
        int maxPx = maxScroll();
        scroll = Mth.clamp(scroll, 0, maxPx);
        scrollAnim = smoothApproach(scrollAnim, scroll, frameDeltaSeconds(), 16.0f, 0.05f);

        if(ShopSurface.active()&&formal!=null){if(!librarySearch)ShopAdminForm.face(g,searchBox);}
        else ShopTextures.input(g,
                px(ShopLayoutDebug.PickerWidget.SEARCH_BOX, left + 12),
                py(ShopLayoutDebug.PickerWidget.SEARCH_BOX, top + 27),
                (ShopSurface.active()?pickerWidth()-24:226),12,searchBox.isFocused());

        // 网格(手动渲染,像素平滑滚动;裁剪到网格视口)
        int gx = gridX();
        int gy = gridY();
        int viewH = pickerRows() * pickerCell();
        int totalRows = totalRows();
        int firstRow = Math.max(0, (int) Math.floor(scrollAnim / pickerCell()));
        int lastRow = Math.min(totalRows - 1, (int) Math.floor((scrollAnim + viewH) / pickerCell()));
        int hovered = indexAt(mouseX, mouseY);
        ShopTextures.enableScissor(g, gx, gy, pickerCols() * pickerCell(), viewH);
        for (int r = firstRow; r <= lastRow; r++) {
            int y = Math.round(gy + r * pickerCell() - scrollAnim);
            if (y + pickerCell() <= gy || y >= gy + viewH) {
                continue;
            }
            for (int c = 0; c < pickerCols(); c++) {
                int index = r * pickerCols() + c;
                if (index < 0 || index >= visible.size()) {
                    continue;
                }
                ItemStack s = visible.get(index);
                boolean hover = index == hovered;
                ShopTextures.slot(g, gx + c * pickerCell(), y, pickerCell() - 2, pickerCell() - 2, hover, false);
                g.renderItem(s, gx + c * pickerCell() + 5, y + 5);
                g.renderItemDecorations(this.font, s, gx + c * pickerCell() + 5, y + 5);
            }
        }
        ShopTextures.disableScissor(g);

        // 物品网格滚动条(可滚动时才显示,滑块随 scrollAnim 同步平滑移动)
        if (maxPx>0&&ShopSurface.active()&&formal!=null){
            var lane=pickerScrollLane();int h=scrollbarHeight(),w=ShopAdminForm.width(lane);
            int[] thumb=ShopUi.scrollThumb(lane.x0(),lane.y0(),w,h,h,h+maxPx,Math.round(scrollAnim),QShopScreenInput.renderScale());
            if(thumb!=null&&thumb.length==4){
                ShopSurface.surface(g,"track",lane.x0(),lane.y0(),w,h,0);
                ShopSurface.surface(g,"thumb",thumb[0],thumb[1],thumb[2],thumb[3],draggingScrollbar?ShopUi.PRESSED:0);
            }
        } else if (maxPx > 0) {
            int zoneY = scrollbarY();
            int zoneH = scrollbarHeight();
            int total = maxPx + zoneH;
            int knobH = Math.max(8, zoneH * zoneH / total);
            int knobY = zoneY + Math.round((zoneH - knobH) * Mth.clamp(scrollAnim / maxPx, 0f, 1f));
            int sbX = scrollbarX();
            ShopTextures.scrollTrack(g, sbX, zoneY, zoneH);
            ShopTextures.scrollKnob(g, sbX - 1, knobY, knobH);
        }

        ShopTextures.renderWidgets(this, g, mouseX, mouseY, partialTick);

        // 悬浮物品 tooltip
        if (hovered >= 0) {
            ItemStack s = visible.get(hovered);
            if (!s.isEmpty()) {
                renderQShopTooltip(g, s);
            }
        }
        renderDebugOverlay(g);
    }

    private void renderDebugOverlay(GuiGraphics g) {
        if (!ShopLayoutDebug.isEnabled()) {
            return;
        }
        ShopLayoutDebug.PickerWidget widget = ShopLayoutDebug.selectedPicker();
        int x;
        int y;
        int w;
        int h;
        switch (widget) {
            case PANEL -> {
                x = px(ShopLayoutDebug.PickerWidget.PANEL, left);
                y = py(ShopLayoutDebug.PickerWidget.PANEL, top);
                w = pickerWidth();
                h = pickerHeight();
            }
            case MODE_BUTTON -> {
                x = px(ShopLayoutDebug.PickerWidget.MODE_BUTTON, pickerModeX());
                y = py(ShopLayoutDebug.PickerWidget.MODE_BUTTON, top + 6);
                w = 88;
                h = 14;
            }
            case CLOSE_BUTTON -> {
                x = px(ShopLayoutDebug.PickerWidget.CLOSE_BUTTON, pickerCloseX());
                y = py(ShopLayoutDebug.PickerWidget.CLOSE_BUTTON, top + 6);
                w = 12;
                h = 12;
            }
            case BACK_BUTTON -> {
                x = px(ShopLayoutDebug.PickerWidget.BACK_BUTTON, left+(ShopSurface.active()?(pickerWidth()-110)/2:70));
                y = py(ShopLayoutDebug.PickerWidget.BACK_BUTTON, top+(ShopSurface.active()?pickerHeight()-24:190));
                w = 110;
                h = 16;
            }
            case SEARCH_BOX -> {
                x = px(ShopLayoutDebug.PickerWidget.SEARCH_BOX, left + 12);
                y = py(ShopLayoutDebug.PickerWidget.SEARCH_BOX, top + 27);
                w = 226;
                h = 14;
            }
            case GRID -> {
                x = gridX();
                y = gridY();
                w = pickerCols() * pickerCell();
                h = pickerRows() * pickerCell();
            }
            default -> {
                return;
            }
        }
        g.flush();
        g.pose().pushPose();
        g.pose().translate(0, 0, 500.0f);
        ShopLayoutDebug.renderOverlay(g, this.font, x, y, w, h);
        g.flush();
        g.pose().popPose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
