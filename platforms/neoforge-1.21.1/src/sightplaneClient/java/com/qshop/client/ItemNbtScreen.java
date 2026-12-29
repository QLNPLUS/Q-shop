package com.qshop.client;

import com.qshop.config.QShopCommonConfig;
import com.qshop.client.presentation.ShopUi;

import com.qshop.client.NbtTreeModel.NbtType;
import com.qshop.client.NbtTreeModel.Node;
import com.qshop.util.ItemStackData;
import com.qshop.util.QText;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.SnbtPrinterTagVisitor;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * 物品详情与 NBTEdit 风格树形 NBT 编辑器(参考 qyl27/NBTEdit)。
 *
 * <p>功能特性:
 * <ul>
 *   <li>支持全部 12 种 NBT 数据类型(Byte/Short/Int/Long/Float/Double/Byte[]/String/List/Compound/Int[]/Long[])；</li>
 *   <li>每个 Compound / List 节点均可单独展开/收起(点击 [-]/[+]、双击或左右方向键)；</li>
 *   <li>顶部 12 色类型快捷栏与新增/编辑弹窗支持自由选择或转换数据类型，并对 List 同类型约束及数值范围做实时校验；</li>
 *   <li>支持 Ctrl+C/X/V/D、Delete、Enter、方向键导航、List 元素上下排序，以及一键切换原始 SNBT 文本编辑。</li>
 * </ul></p>
 */
public class ItemNbtScreen extends QShopScreen {

    private static final int GUI_W = 332;
    private int nbtWidth(){return ShopSurface.active()?366:GUI_W;}
    private static final int GUI_H = 248;
    private int nbtHeight(){return ShopSurface.active()?286:GUI_H;}

    private static final int TREE_REL_X = 8;
    private static final int TREE_REL_Y = 56;
    private static final int TREE_W = 316;
    private int treeWidth(){return ShopSurface.active()&&formalTree!=null?ShopAdminForm.width(formalTree):ShopSurface.active()?350:TREE_W;}
    private static final int TREE_H = 152;
    private int treeHeight(){return ShopSurface.active()&&formalTree!=null?ShopAdminForm.height(formalTree):ShopSurface.active()?190:TREE_H;}
    private static final int ROW_H = 14;
    private static final int INDENT_PX = 12;

    private static final int TYPE_BAR_REL_X = 10;
    private static final int TYPE_BAR_REL_Y = 40;
    private static final int TYPE_CHIP_W = 25;
    private int typeChipWidth(){return ShopSurface.active()?27:TYPE_CHIP_W;}
    private static final int TYPE_CHIP_H = 13;
    private static final int TYPE_CHIP_GAP = 1;
    private int typeChipGap(){return ShopSurface.active()?2:TYPE_CHIP_GAP;}

    private static final int MODAL_W = 256;
    private static final int MODAL_H = 152;
    private static final float MODAL_Z = 220.0f;

    /** 跨页面打开保留的客户端 NBT 节点剪贴板(方便在不同物品间复制粘贴子标签)。 */
    private static Node sharedClipboard = null;

    private final Screen parent;
    private final ItemStack stack;
    private final Consumer<ItemStack> onSave;

    private int left;
    private int top;

    private NbtTreeModel model;
    private Node selectedNode;
    private boolean snbtMode = false;
    private int treeScroll = 0;
    private float treeScrollAnim = 0f;
    private boolean draggingScrollbar = false;

    private long lastClickMs = 0L;
    private Node lastClickNode = null;

    private Component statusFeedback = null;
    private int statusFeedbackColor = 0x99CC99;
    private long statusFeedbackExpireMs = 0L;

    // ---- 主界面控件 ----
    private EditBox countBox;
    private String countValue;
    private QButton modeToggleBtn,clearButton,saveButton,cancelButton;
    private ShopAdminForm formal;
    private ShopSurfaceLayout.Clip formalTree,formalStatus;
    private int[] formalTools,formalToolbar,formalTypes;
    private double formalScale=Double.NaN;
    private int formalSignature;
    private boolean libraryCount;
    private int countCap;
    private static final int[] FORM_SPEC={366,286,200,16,3,44,1,100};
    private record NbtPlan(ShopAdminForm frame,ShopSurfaceLayout.Clip tree,ShopSurfaceLayout.Clip status,int[] tools,int[] toolbar,int[] types){}
    private NbtPlan planNbt(double scale){
        int[] rows=snbtMode?new int[0]:new int[]{16,16,16,16},gaps=snbtMode?new int[0]:new int[]{0,1,2,1};
        var f=ShopAdminForm.fit(width,height,scale,FORM_SPEC,rows,gaps,0,true);if(f==null)return null;
        var band=f.title();int control=f.controlH(),peer=f.gap();
        int count=Math.max(1,ShopUi.textWidth(Component.translatable("qshop.gui.count_field"),"body",scale));
        int countField=Math.max(44,ShopUi.textWidth(Component.literal("9999999"),"body",scale)+2*peer+8);
        int mode=Math.max(ShopUi.textWidth(Component.translatable("qshop.nbt.mode_tree"),"body",scale),ShopUi.textWidth(Component.translatable("qshop.nbt.mode_snbt"),"body",scale))+2*peer;
        int[] tools=f.trailing(28,new int[]{16,count,countField,mode},new int[]{16,control,control,control});
        Component heading=Component.literal("NBT");if(!stack.isEmpty())heading=heading.copy().append(" · ").append(stack.getHoverName());
        if(tools==null||tools.length!=20||!f.titleFits(width,height,scale,heading,java.util.Arrays.copyOfRange(tools,4,20)))return null;
        int[] tb=new int[0],types=new int[0];
        if(!snbtMode){
            String[] keys={"edit","add","copy","cut","paste","delete","expand","collapse"};
            tb=new int[32];
            for(int line=0;line<2;line++){
                int min=1;for(int i=0;i<4;i++)min=Math.max(min,ShopUi.textWidth(Component.translatable("qshop.nbt.btn_"+keys[line*4+i]),"body",scale)+2*peer);
                var r=f.row(line);int[] group=ShopUi.fillPeers(r.x0(),r.y0(),ShopAdminForm.width(r),ShopAdminForm.height(r),4,peer,min);
                if(group==null||group.length!=16)return null;System.arraycopy(group,0,tb,line*16,16);
            }
            var values=NbtType.values();types=new int[values.length*4];int min=1;
            for(var type:values)min=Math.max(min,ShopUi.textWidth(Component.literal(type.badge()),"body",scale)+2*peer);
            int first=(values.length+1)/2;
            for(int line=0;line<2;line++){
                int n=line==0?first:values.length-first;if(n==0)continue;
                var r=f.row(line+2);int[] group=ShopUi.fillPeers(r.x0(),r.y0(),ShopAdminForm.width(r),ShopAdminForm.height(r),n,peer,min);
                if(group==null||group.length!=n*4)return null;System.arraycopy(group,0,types,line*first*4,n*4);
            }
        }
        var body=f.body();int top=snbtMode?body.y0():f.row(3).y1()+f.section();
        int statusH=Math.max(f.bodyCap(),ShopUi.descriptionLineHeight(scale));
        var status=ShopSurfaceLayout.Clip.box(body.x0(),body.y1()-statusH,ShopAdminForm.width(body),statusH);
        int h=status.y0()-peer-top;if(h<Math.max(56,3*(f.bodyCap()+peer)))return null;
        var tree=ShopSurfaceLayout.Clip.box(body.x0(),top,ShopAdminForm.width(body),h);
        return new NbtPlan(f,tree,status,tools,tb,types);
    }
    private void commitNbt(NbtPlan p,double scale){
        formal=p.frame();formalTree=p.tree();formalStatus=p.status();formalTools=p.tools();formalToolbar=p.toolbar();formalTypes=p.types();
        formalScale=scale;formalSignature=ShopAdminForm.signature();
    }
    private void prepareNbt(){
        if(!ShopSurface.active())return;
        double scale=QShopScreenInput.renderScale();var plan=planNbt(scale);
        if(plan==null){
            double fitted=ShopUi.nearestFittingScale(scale,QShopScreenInput.scaleBounds().maximum(),candidate->planNbt(candidate)!=null);
            if(Double.isFinite(fitted)){QShopCommonConfig.setGuiScale(fitted);scale=QShopScreenInput.renderScale();plan=planNbt(scale);}
        }
        if(plan==null){formal=null;formalTree=null;ShopUi.rejectWorkspace(this);}
        else commitNbt(plan,scale);
    }
    private int treeX(){return ShopSurface.active()&&formalTree!=null?formalTree.x0():left+TREE_REL_X;}
    private int treeY(){return ShopSurface.active()&&formalTree!=null?formalTree.y0():top+TREE_REL_Y;}
    private int rowH(){return ShopSurface.active()&&formal!=null?Math.max(ROW_H,formal.bodyCap()+formal.gap()):ROW_H;}
    private int indent(){return ShopSurface.active()&&formal!=null?Math.max(INDENT_PX,formal.bodyCap()+2*formal.gap()):INDENT_PX;}
    private int disclose(){return ShopSurface.active()&&formal!=null?Math.max(9,formal.bodyCap()+formal.gap()):9;}
    private ShopSurfaceLayout.Clip typeRect(int i){
        if(ShopSurface.active()&&formalTypes!=null&&formalTypes.length>=4*(i+1))return ShopViewport.rect(formalTypes,4*i);
        int x=left+TYPE_BAR_REL_X+i*(typeChipWidth()+typeChipGap());
        return ShopSurfaceLayout.Clip.box(x,top+TYPE_BAR_REL_Y,typeChipWidth(),TYPE_CHIP_H);
    }
    private ShopSurfaceLayout.Clip nbtRail(){
        var lane=formal.scrollLane();return ShopSurfaceLayout.Clip.box(lane.x0(),treeY(),ShopAdminForm.width(lane),treeHeight());
    }
    private void bindNbt(){
        ShopAdminForm.place(countBox,ShopViewport.rect(formalTools,12));ShopAdminForm.place(modeToggleBtn,ShopViewport.rect(formalTools,16));
        if(snbtMode&&snbtBox!=null)ShopAdminForm.place(snbtBox,formalTree);
        else if(editBtn!=null){QButton[] controls={editBtn,addBtn,copyBtn,cutBtn,pasteBtn,deleteBtn,expandAllBtn,collapseAllBtn};
            for(int i=0;i<controls.length;i++)ShopAdminForm.place(controls[i],ShopViewport.rect(formalToolbar,4*i));}
        ShopAdminForm.place(clearButton,formal.action(0));ShopAdminForm.place(saveButton,formal.action(1));ShopAdminForm.place(cancelButton,formal.action(2));clampScroll();
    }
    @Override protected int[] qshopGlassRects(){return ShopSurface.active()&&formal!=null?ShopAdminForm.pack(formal.frame()):super.qshopGlassRects();}
    @Override protected void resolveContentGeometry(double scale){
        if(!ShopSurface.active()||formal==null||modalOpen||draggingScrollbar)return;
        boolean changed=formalSignature!=ShopAdminForm.signature();if(scale==formalScale&&!changed)return;
        var plan=planNbt(scale);
        if(plan==null&&changed){double fitted=ShopUi.nearestFittingScale(scale,QShopScreenInput.scaleBounds().maximum(),candidate->planNbt(candidate)!=null);
            if(Double.isFinite(fitted)){QShopCommonConfig.setGuiScale(fitted);scale=QShopScreenInput.renderScale();plan=planNbt(scale);}}
        if(plan==null){QShopCommonConfig.setGuiScale(formalScale);return;}
        int oldCap=countCap;commitNbt(plan,scale);
        if(libraryCount&&oldCap!=formal.bodyCap()){
            var old=countBox;boolean focused=old.isFocused();String draft=old.getValue(),highlight=old.getHighlighted();int cursor=Math.min(old.getCursorPosition(),draft.length());
            countBox=createCountBox(draft);removeWidget(old);addRenderableWidget(countBox);countBox.setCursorPosition(cursor);
            int anchor=cursor;
            if(!highlight.isEmpty()&&cursor>=highlight.length()&&draft.regionMatches(cursor-highlight.length(),highlight,0,highlight.length()))anchor=cursor-highlight.length();
            else if(!highlight.isEmpty()&&cursor+highlight.length()<=draft.length()&&draft.regionMatches(cursor,highlight,0,highlight.length()))anchor=cursor+highlight.length();
            countBox.setHighlightPos(anchor);
            if(focused){setFocused(countBox);countBox.setFocused(true);}
        }
        bindNbt();
    }
    private EditBox createCountBox(String value){
        EditBox field=null;libraryCount=false;
        if(ShopSurface.active()&&formal!=null){
            var r=ShopViewport.rect(formalTools,12);countCap=formal.bodyCap();
            field=ShopUi.inputField(font,r.x0(),r.y0(),ShopAdminForm.width(r),ShopAdminForm.height(r),Component.translatable("qshop.gui.count_field"),countCap);
            libraryCount=field!=null;
        }
        if(field==null){field=new EditBox(font,left+190,top+7,44,12,Component.literal(""));field.setBordered(false);}
        field.setMaxLength(7);field.setFilter(v->v.matches("[0-9]{0,7}"));field.setValue(value==null?"1":value);field.setResponder(v->countValue=v);
        return field;
    }
    private QButton editBtn;
    private QButton addBtn;
    private QButton copyBtn;
    private QButton cutBtn;
    private QButton pasteBtn;
    private QButton deleteBtn;
    private QButton expandAllBtn;
    private QButton collapseAllBtn;
    private MultilineTextBox snbtBox;
    private String snbtBuffer = "";

    // ---- 新增 / 编辑标签弹窗状态 ----
    private boolean modalOpen = false;
    private boolean modalEditing = false;
    private Node modalTargetContainer = null;
    private Node modalEditingNode = null;
    private NbtType modalType = NbtType.STRING;
    private Component modalError = null;
    private EditBox modalKeyBox;
    private EditBox modalValueBox;
    private QButton modalConfirmBtn;
    private QButton modalCancelBtn;
    private final List<AbstractWidget> modalWidgets = new ArrayList<>();
    private record ModalForm(ShopAdminForm frame,int[] typeRects,ShopSurfaceLayout.Clip keyLabel,ShopSurfaceLayout.Clip keyField,
                             ShopSurfaceLayout.Clip valueLabel,ShopSurfaceLayout.Clip valueField,ShopSurfaceLayout.Clip hint,ShopSurfaceLayout.Clip error){}
    private ModalForm modalForm;
    private boolean modalKeyLibrary,modalValueLibrary;


    public ItemNbtScreen(Screen parent, ItemStack stack, Consumer<ItemStack> onSave) {
        super(Component.literal(""));
        this.parent = parent;
        this.stack = stack;
        this.onSave = onSave;
        this.countValue = String.valueOf(Math.max(1, stack.getCount()));
        CompoundTag initialTag = ItemStackData.getCustomTag(stack);
        this.model = NbtTreeModel.fromCompound(initialTag);
        this.selectedNode = model.root();
        this.snbtBuffer = initialTag == null ? "" : new SnbtPrinterTagVisitor().visit(initialTag);
    }

    @Override
    protected int qshopContentWidth() {
        return nbtWidth();
    }

    @Override
    protected int qshopContentHeight() {
        return nbtHeight();
    }

    @Override
    protected void init() {
        ShopUi.retryWorkspace(this);formal=null;formalTree=null;formalScale=Double.NaN;
        ShopLayoutDebug.beginScreen(ShopLayoutDebug.DebugScreen.ITEM_NBT);
        this.left = (this.width - nbtWidth()) / 2;
        this.top = (this.height - nbtHeight()) / 2;
        rebuildLayout();
    }

    private void rebuildLayout() {
        prepareNbt();
        left=(width-nbtWidth())/2;top=(height-nbtHeight())/2;
        if (countBox != null) {
            countValue = countBox.getValue();
        }
        if (snbtBox != null) {
            snbtBuffer = snbtBox.getValue();
        }
        this.clearWidgets();
        modalWidgets.clear();
        modalKeyBox = null;
        modalValueBox = null;
        modalConfirmBtn = null;
        modalCancelBtn = null;

        // 顶部数量输入框 & 树形/SNBT 模式切换
        countBox=createCountBox(countValue);
        addRenderableWidget(countBox);

        modeToggleBtn = new QButton(left+(ShopSurface.active()?nbtWidth()-8-82:242), top + 5, 82, 14,
                Component.translatable(snbtMode ? "qshop.nbt.mode_tree" : "qshop.nbt.mode_snbt"),
                b -> toggleSnbtMode());
        addRenderableWidget(modeToggleBtn);

        if (snbtMode) {
            snbtBox = new MultilineTextBox(left+10,top+25,ShopSurface.active()?nbtWidth()-20:312,ShopSurface.active()?220:182,this.font);
            snbtBox.setValue(snbtBuffer);
            addRenderableWidget(snbtBox);
            editBtn = addBtn = copyBtn = cutBtn = pasteBtn = deleteBtn = null;
            expandAllBtn = collapseAllBtn = null;
        } else {
            snbtBox = null;
            int ty = top + 24;
            int bx = left + 8;
            int bw = 37;
            int step = bw + 3;
            editBtn = addRenderableWidget(new QButton(bx, ty, bw, 14,
                    Component.translatable("qshop.nbt.btn_edit"), b -> openEditSelected()));
            addBtn = addRenderableWidget(new QButton(bx + step, ty, bw, 14,
                    Component.translatable("qshop.nbt.btn_add"), b -> openAddModal(null)));
            copyBtn = addRenderableWidget(new QButton(bx + step * 2, ty, bw, 14,
                    Component.translatable("qshop.nbt.btn_copy"), b -> copySelected()));
            cutBtn = addRenderableWidget(new QButton(bx + step * 3, ty, bw, 14,
                    Component.translatable("qshop.nbt.btn_cut"), b -> cutSelected()));
            pasteBtn = addRenderableWidget(new QButton(bx + step * 4, ty, bw, 14,
                    Component.translatable("qshop.nbt.btn_paste"), b -> pasteClipboard()));
            deleteBtn = addRenderableWidget(new QButton(bx + step * 5, ty, bw, 14,
                    Component.translatable("qshop.nbt.btn_delete"), b -> deleteSelected()));
            expandAllBtn = addRenderableWidget(new QButton(bx + step * 6, ty, bw, 14,
                    Component.translatable("qshop.nbt.btn_expand"), b -> {
                model.expandAll();
                clampScroll();
            }));
            collapseAllBtn = addRenderableWidget(new QButton(bx + step * 7, ty, bw, 14,
                    Component.translatable("qshop.nbt.btn_collapse"), b -> {
                model.collapseAll();
                ensureValidSelection();
                clampScroll();
            }));
            refreshToolbarState();
        }

        // 底部保存 / 取消 / 清空
        clearButton=addRenderableWidget(new QButton(left+8,top+(ShopSurface.active()?nbtHeight()-23:225),ShopSurface.active()?(nbtWidth()-28)/3:68,16,
                Component.translatable("qshop.nbt.btn_clear"), b -> clearAllNbt()));
        saveButton=addRenderableWidget(new QButton(left+(ShopSurface.active()?14+(nbtWidth()-28)/3:104),top+(ShopSurface.active()?nbtHeight()-23:225),ShopSurface.active()?(nbtWidth()-28)/3:108,16,
                Component.translatable("qshop.gui.save"), b -> save()));
        cancelButton=addRenderableWidget(new QButton(left+(ShopSurface.active()?20+2*((nbtWidth()-28)/3):216),top+(ShopSurface.active()?nbtHeight()-23:225),ShopSurface.active()?(nbtWidth()-28)/3:108,16,
                Component.translatable("qshop.gui.cancel"), b -> back()));

        if(formal!=null&&ShopSurface.active())bindNbt();
        if (modalOpen) {
            buildModalWidgets();
        }
    }

    private Component modalHeading(){
        return modalEditing?Component.translatable("qshop.nbt.modal_edit_title"):
                Component.translatable("qshop.nbt.modal_add_title",modalTargetContainer==null?"root":modalTargetContainer.pathString());
    }
    private Component modalTypeLabel(NbtType type){
        return Component.translatable("qshop.nbt.short."+type.name().toLowerCase(java.util.Locale.ROOT));
    }
    private ModalForm planModal(){
        if(!ShopSurface.active()||formal==null)return null;
        double local=QShopScreenInput.renderScale();
        int control=Math.max(16,ShopUi.controlHeight(local)),line=Math.max(1,ShopUi.descriptionLineHeight(local));
        int cap=Math.max(1,ShopUi.metric("body",8,local));
        int minType=1;for(NbtType type:NbtType.values())minType=Math.max(minType,ShopUi.textWidth(modalTypeLabel(type),"body",local));
        int caption=Math.max(ShopUi.textWidth(Component.translatable("qshop.nbt.field_key"),"body",local),
                             ShopUi.textWidth(Component.translatable("qshop.nbt.field_value"),"body",local));
        int minField=Math.max(60,ShopUi.textWidth(Component.literal("minecraft:"),"body",local));
        int minAction=Math.max(ShopUi.textWidth(Component.translatable("qshop.nbt.modal_confirm"),"button",local),
                ShopUi.textWidth(Component.translatable("qshop.gui.cancel"),"button",local));
        int maxW=ShopAdminForm.width(formal.frame()),maxH=ShopAdminForm.height(formal.frame());
        var types=NbtType.values();int[][] candidates=ShopUi.formalDensityCandidates(local,false);
        if(candidates==null)return null;
        for(int[] profile:candidates){
            int pad=profile[0],peer=profile[3],section=profile[2];
            int[] band=ShopUi.formalMetrics(local,new int[0],profile[8]);if(band==null||band.length!=3)continue;
            final int typeMin=Math.max(control,minType+2*peer),actionMin=Math.max(control,minAction+2*peer);
            for(int cols:new int[]{6,4,3}){
                int typeRows=(types.length+cols-1)/cols;
                int[] rows=new int[typeRows+4],gaps=new int[rows.length];
                java.util.Arrays.fill(rows,control);java.util.Arrays.fill(gaps,1);gaps[0]=0;gaps[typeRows]=2;
                rows[typeRows+2]=Math.max(line,cap+1);rows[typeRows+3]=Math.max(line,cap+1);
                int bodyH=0;for(int i=0;i<rows.length;i++)bodyH+=rows[i]+(gaps[i]==2?section:gaps[i]==1?peer:0);
                int wanted=Math.max(cols*typeMin+(cols-1)*peer,Math.max(caption+peer+minField,2*actionMin+peer));
                int frameW=Math.min(maxW,Math.max(256,2*pad+wanted));
                int frameH=2*pad+band[0]+band[2]+bodyH+section+control;
                if(frameW<2*pad+wanted||frameH>maxH)continue;
                int[] spec={frameW,frameH,wanted,control,2,actionMin,0,bodyH};
                var f=ShopAdminForm.fitExact(width,height,local,spec,rows,gaps,0);if(f==null||!f.titleFits(width,height,local,modalHeading(),new int[0]))continue;
                int[] chips=new int[types.length*4];boolean good=true;
                for(int j=0;j<typeRows;j++){
                    var row=f.row(j);int count=Math.min(cols,types.length-j*cols);
                    int[] rects=ShopUi.fillPeers(row.x0(),row.y0(),ShopAdminForm.width(row),ShopAdminForm.height(row),count,f.gap(),typeMin);
                    if(rects==null||rects.length!=count*4){good=false;break;}System.arraycopy(rects,0,chips,j*cols*4,rects.length);
                }
                ClipPair key=modalCaption(f,typeRows,caption,minField),value=modalCaption(f,typeRows+1,caption,minField);
                if(!good||key==null||value==null)continue;
                return new ModalForm(f,chips,key.label(),key.field(),value.label(),value.field(),f.row(typeRows+2),f.row(typeRows+3));
            }
        }
        return null;
    }
    private record ClipPair(ShopSurfaceLayout.Clip label,ShopSurfaceLayout.Clip field){}
    private ClipPair modalCaption(ShopAdminForm f,int row,int caption,int minField){
        var pair=f.caption(row,Math.max(1,caption),minField);return pair==null?null:new ClipPair(pair[0],pair[1]);
    }
    private EditBox modalField(ShopSurfaceLayout.Clip field,Component label){
        EditBox box=ShopUi.inputField(font,field.x0(),field.y0(),ShopAdminForm.width(field),ShopAdminForm.height(field),label,modalForm.frame().bodyCap());
        return box;
    }
    private void buildModalWidgets() {
        for (AbstractWidget w : modalWidgets) {
            removeWidget(w);
        }
        modalWidgets.clear();
        modalForm=planModal();modalKeyLibrary=false;modalValueLibrary=false;
        int mx = modalX();
        int my = modalY();
        boolean needsKey = modalParentIsCompound();

        modalKeyBox=modalForm==null?null:modalField(modalForm.keyField(),Component.translatable("qshop.nbt.field_key"));
        modalKeyLibrary=modalKeyBox!=null;
        if(modalKeyBox==null){modalKeyBox=new EditBox(this.font,mx+62,my+60,180,12,Component.literal(""));modalKeyBox.setBordered(false);
            if(modalForm!=null)ShopAdminForm.place(modalKeyBox,modalForm.keyField());}
        modalKeyBox.setMaxLength(128);
        modalKeyBox.setVisible(needsKey);
        modalKeyBox.setEditable(needsKey);
        modalKeyBox.setValue(modalEditing && modalEditingNode != null && modalEditingNode.key != null
                ? modalEditingNode.key : "");
        addModalWidget(modalKeyBox);

        modalValueBox=modalForm==null?null:modalField(modalForm.valueField(),Component.translatable("qshop.nbt.field_value"));
        modalValueLibrary=modalValueBox!=null;
        if(modalValueBox==null){modalValueBox=new EditBox(this.font,mx+62,my+83,180,12,Component.literal(""));modalValueBox.setBordered(false);
            if(modalForm!=null)ShopAdminForm.place(modalValueBox,modalForm.valueField());}
        modalValueBox.setMaxLength(8192);
        boolean hasValue = !modalType.isContainer();
        modalValueBox.setVisible(hasValue);
        modalValueBox.setEditable(hasValue);
        if (modalEditing && modalEditingNode != null && !modalEditingNode.isContainer()) {
            modalValueBox.setValue(NbtType.formatEditableValue(modalEditingNode.value));
        } else {
            modalValueBox.setValue(modalType.defaultEditableText());
        }
        addModalWidget(modalValueBox);

        modalConfirmBtn = new QButton(mx + 12, my + 128, 112, 16,
                Component.translatable("qshop.nbt.modal_confirm"), b -> confirmModal());
        if(modalForm!=null)ShopAdminForm.place(modalConfirmBtn,modalForm.frame().action(0));
        addModalWidget(modalConfirmBtn);
        modalCancelBtn = new QButton(mx + MODAL_W - 124, my + 128, 112, 16,
                Component.translatable("qshop.gui.cancel"), b -> closeModal());
        if(modalForm!=null)ShopAdminForm.place(modalCancelBtn,modalForm.frame().action(1));
        addModalWidget(modalCancelBtn);

        if (needsKey) {
            modalKeyBox.setFocused(true);
            modalValueBox.setFocused(false);
            if(modalForm!=null)setFocused(modalKeyBox);
        } else if (hasValue) {
            modalKeyBox.setFocused(false);
            modalValueBox.setFocused(true);
            if(modalForm!=null)setFocused(modalValueBox);
        }
    }

    private void addModalWidget(AbstractWidget w) {
        modalWidgets.add(w);
        addRenderableWidget(w);
    }

    private int modalX() {
        return left + (nbtWidth() - MODAL_W) / 2;
    }

    private int modalY() {
        return top + (nbtHeight() - MODAL_H) / 2;
    }

    private boolean modalParentIsCompound() {
        if (modalEditing) {
            return modalEditingNode != null && modalEditingNode.parent != null
                    && modalEditingNode.parent.type == NbtType.COMPOUND;
        }
        return modalTargetContainer != null && modalTargetContainer.type == NbtType.COMPOUND;
    }

    private NbtType modalLockedListType() {
        if (modalEditing) {
            if (modalEditingNode != null && modalEditingNode.parent != null
                    && modalEditingNode.parent.type == NbtType.LIST
                    && modalEditingNode.parent.children.size() > 1) {
                Node first = modalEditingNode.parent.children.get(0);
                Node other = first == modalEditingNode ? modalEditingNode.parent.children.get(1) : first;
                return other.type;
            }
            return null;
        }
        return modalTargetContainer == null ? null : modalTargetContainer.requiredListElementType();
    }

    private void openAddModal(NbtType preferredType) {
        if (snbtMode) {
            return;
        }
        Node target = model.resolveAddTarget(selectedNode);
        NbtType locked = target.requiredListElementType();
        NbtType initial = preferredType != null ? preferredType : (locked != null ? locked : NbtType.STRING);
        if (locked != null && initial != locked) {
            setStatus(Component.translatable("qshop.nbt.err_list_type", Component.translatable(locked.langKey())),
                    0xFF6B6B);
            return;
        }
        modalOpen = true;
        modalEditing = false;
        modalTargetContainer = target;
        modalEditingNode = null;
        modalType = initial;
        modalError = null;
        buildModalWidgets();
    }

    private void openEditSelected() {
        if (snbtMode || selectedNode == null || selectedNode.isRoot()) {
            return;
        }
        modalOpen = true;
        modalEditing = true;
        modalTargetContainer = selectedNode.parent;
        modalEditingNode = selectedNode;
        modalType = selectedNode.type;
        modalError = null;
        buildModalWidgets();
    }

    private void closeModal() {
        modalForm=null;modalKeyLibrary=false;modalValueLibrary=false;
        modalOpen = false;
        modalEditing = false;
        modalTargetContainer = null;
        modalEditingNode = null;
        modalError = null;
        for (AbstractWidget w : modalWidgets) {
            removeWidget(w);
        }
        modalWidgets.clear();
        modalKeyBox = null;
        modalValueBox = null;
        modalConfirmBtn = null;
        modalCancelBtn = null;
        refreshToolbarState();
    }

    private void switchModalType(NbtType nextType) {
        if (nextType == null || nextType == modalType) {
            return;
        }
        NbtType locked = modalLockedListType();
        if (locked != null && nextType != locked) {
            return;
        }
        boolean wasContainer = modalType.isContainer();
        modalType = nextType;
        modalError = null;
        if (modalValueBox != null) {
            boolean hasValue = !modalType.isContainer();
            modalValueBox.setVisible(hasValue);
            modalValueBox.setEditable(hasValue);
            if (hasValue && (wasContainer || modalValueBox.getValue().isEmpty())) {
                modalValueBox.setValue(modalType.defaultEditableText());
            }
            if (!hasValue) {
                modalValueBox.setFocused(false);
            }
        }
    }

    private void confirmModal() {
        modalError = null;
        boolean needsKey = modalParentIsCompound();
        String key = needsKey && modalKeyBox != null ? modalKeyBox.getValue().trim() : null;
        if (needsKey) {
            if (key == null || key.isEmpty()) {
                modalError = Component.translatable("qshop.nbt.err_key_empty");
                return;
            }
            Node parentContainer = modalEditing ? modalEditingNode.parent : modalTargetContainer;
            if (parentContainer != null && parentContainer.hasChildKey(key, modalEditing ? modalEditingNode : null)) {
                modalError = Component.translatable("qshop.nbt.err_key_dup", key);
                return;
            }
        }

        Tag parsedLeaf = null;
        if (!modalType.isContainer()) {
            String rawVal = modalValueBox == null ? "" : modalValueBox.getValue();
            try {
                parsedLeaf = modalType.parseValue(rawVal);
            } catch (Exception ex) {
                modalError = Component.translatable("qshop.nbt.err_value_invalid",
                        Component.translatable(modalType.langKey()));
                return;
            }
        }

        try {
            if (modalEditing && modalEditingNode != null) {
                model.updateNode(modalEditingNode, key, modalType, parsedLeaf);
                selectedNode = modalEditingNode;
                setStatus(Component.translatable("qshop.nbt.msg_updated"), 0x99CC99);
            } else if (modalTargetContainer != null) {
                selectedNode = model.addChild(modalTargetContainer, key, modalType, parsedLeaf);
                setStatus(Component.translatable("qshop.nbt.msg_added"), 0x99CC99);
            }
            closeModal();
            scrollSelectedIntoView();
            refreshToolbarState();
        } catch (Exception ex) {
            modalError = Component.literal(ex.getMessage() == null ? "Invalid NBT" : ex.getMessage());
        }
    }

    private void toggleSnbtMode() {
        if (modalOpen) {
            closeModal();
        }
        if (!snbtMode) {
            CompoundTag cur = model.toCompoundTag();
            snbtBuffer = cur == null ? "" : new SnbtPrinterTagVisitor().visit(cur);
            snbtMode = true;
            rebuildLayout();
            return;
        }
        String raw = snbtBox == null ? snbtBuffer : snbtBox.getValue();
        String trimmed = raw == null ? "" : raw.trim();
        if (trimmed.isEmpty()) {
            model = NbtTreeModel.fromCompound(null);
            selectedNode = model.root();
            snbtBuffer = "";
            snbtMode = false;
            treeScroll = 0;
            treeScrollAnim = 0f;
            setStatus(Component.translatable("qshop.nbt.msg_parsed"), 0x99CC99);
            rebuildLayout();
            return;
        }
        try {
            CompoundTag parsed = TagParser.parseTag(trimmed);
            model = NbtTreeModel.fromCompound(parsed);
            selectedNode = model.root();
            snbtBuffer = trimmed;
            snbtMode = false;
            treeScroll = 0;
            treeScrollAnim = 0f;
            setStatus(Component.translatable("qshop.nbt.msg_parsed"), 0x99CC99);
            rebuildLayout();
        } catch (Exception ex) {
            setStatus(Component.translatable("qshop.nbt.err_snbt",
                    ex.getMessage() == null ? "syntax error" : ex.getMessage()), 0xFF6B6B);
        }
    }

    private void copySelected() {
        if (selectedNode == null) {
            return;
        }
        sharedClipboard = selectedNode.deepCopy();
        setStatus(Component.translatable("qshop.nbt.msg_copied"), 0x99CC99);
        refreshToolbarState();
    }

    private void cutSelected() {
        if (selectedNode == null || selectedNode.isRoot()) {
            return;
        }
        sharedClipboard = selectedNode.deepCopy();
        selectedNode = model.deleteNode(selectedNode);
        setStatus(Component.translatable("qshop.nbt.msg_cut"), 0x99CC99);
        clampScroll();
        refreshToolbarState();
    }

    private void pasteClipboard() {
        if (sharedClipboard == null) {
            return;
        }
        Node target = model.resolveAddTarget(selectedNode);
        if (!target.canAcceptChildType(sharedClipboard.type)) {
            NbtType locked = target.requiredListElementType();
            if (locked != null) {
                setStatus(Component.translatable("qshop.nbt.err_list_type",
                        Component.translatable(locked.langKey())), 0xFF6B6B);
            }
            return;
        }
        Node pasted = model.pasteInto(selectedNode, sharedClipboard);
        if (pasted != null) {
            selectedNode = pasted;
            scrollSelectedIntoView();
            setStatus(Component.translatable("qshop.nbt.msg_pasted"), 0x99CC99);
            refreshToolbarState();
        }
    }

    private void deleteSelected() {
        if (selectedNode == null || selectedNode.isRoot()) {
            return;
        }
        selectedNode = model.deleteNode(selectedNode);
        setStatus(Component.translatable("qshop.nbt.msg_deleted"), 0x99CC99);
        clampScroll();
        refreshToolbarState();
    }

    private void clearAllNbt() {
        if (modalOpen) {
            closeModal();
        }
        model.clear();
        selectedNode = model.root();
        snbtBuffer = "";
        if (snbtBox != null) {
            snbtBox.setValue("");
        }
        treeScroll = 0;
        treeScrollAnim = 0f;
        setStatus(Component.translatable("qshop.nbt.msg_cleared"), 0xFFCC66);
        refreshToolbarState();
    }

    private void refreshToolbarState() {
        if (snbtMode || editBtn == null) {
            return;
        }
        ensureValidSelection();
        boolean nonRoot = selectedNode != null && !selectedNode.isRoot();
        editBtn.active = nonRoot;
        addBtn.active = true;
        copyBtn.active = selectedNode != null;
        cutBtn.active = nonRoot;
        deleteBtn.active = nonRoot;
        Node pasteTarget = model.resolveAddTarget(selectedNode);
        pasteBtn.active = sharedClipboard != null && pasteTarget.canAcceptChildType(sharedClipboard.type);
    }

    private void ensureValidSelection() {
        List<Node> vis = model.visibleNodes();
        if (selectedNode == null || !vis.contains(selectedNode)) {
            selectedNode = model.root();
        }
    }

    private void setStatus(Component msg, int color) {
        statusFeedback = msg;
        statusFeedbackColor = color;
        statusFeedbackExpireMs = System.currentTimeMillis() + 3500L;
    }

    private int maxTreeScroll() {
        int contentH=model.visibleNodes().size()*rowH()+(ShopSurface.active()?0:4);
        return Math.max(0,contentH-(treeHeight()-(ShopSurface.active()?0:2)));
    }

    private void clampScroll() {
        int max = maxTreeScroll();
        treeScroll = Mth.clamp(treeScroll, 0, max);
        treeScrollAnim = Mth.clamp(treeScrollAnim, 0f, (float) max);
    }

    private void scrollSelectedIntoView() {
        List<Node> vis = model.visibleNodes();
        int idx = vis.indexOf(selectedNode);
        if (idx < 0) {
            return;
        }
        int itemTop = idx * rowH();
        int itemBottom = itemTop + rowH();
        int viewH=treeHeight()-(ShopSurface.active()?0:4);
        if (itemTop < treeScroll) {
            treeScroll = itemTop;
        } else if (itemBottom > treeScroll + viewH) {
            treeScroll = itemBottom - viewH;
        }
        clampScroll();
    }

    private void back() {
        Minecraft.getInstance().setScreen(parent);
    }

    @Override
    public void onClose() {
        if (modalOpen) {
            closeModal();
            return;
        }
        back();
    }

    private void save() {
        ItemStack out = stack.copy();
        int c = 1;
        try {
            String rawCount = countBox == null ? countValue : countBox.getValue();
            c = Integer.parseInt(rawCount.trim());
        } catch (Exception ignored) {
        }
        out.setCount(Mth.clamp(c, 1, 1000));

        if (snbtMode) {
            String raw = snbtBox == null ? snbtBuffer : snbtBox.getValue();
            String nbt = raw == null ? "" : raw.trim();
            if (nbt.isEmpty()) {
                ItemStackData.setCustomTag(out, null);
            } else {
                try {
                    ItemStackData.setCustomTag(out, TagParser.parseTag(nbt));
                } catch (Exception ex) {
                    setStatus(Component.translatable("qshop.nbt.err_snbt",
                            ex.getMessage() == null ? "syntax error" : ex.getMessage()), 0xFF6B6B);
                    return;
                }
            }
        } else {
            ItemStackData.setCustomTag(out, model.toCompoundTag());
        }
        onSave.accept(out);
        back();
    }

    private boolean isTreeScrollbarVisible() {
        return maxTreeScroll() > 0;
    }

    private int scrollbarX() {
        return ShopSurface.active()&&formal!=null?nbtRail().x0():treeX()+treeWidth()-6;
    }

    private int scrollbarY() {
        return ShopSurface.active()&&formal!=null?treeY():treeY()+2;
    }

    private int scrollbarH() {
        return ShopSurface.active()&&formal!=null?treeHeight():treeHeight()-4;
    }

    @Override
    protected boolean mouseClickedContent(double mouseX, double mouseY, int button) {
        if (modalOpen) {
            return handleModalClick(mouseX, mouseY, button);
        }

        countBox.setFocused(false);
        if (snbtBox != null) {
            snbtBox.setFocused(false);
        }
        if (countBox.mouseClicked(mouseX, mouseY, button)) {
            countBox.setFocused(true);
            return true;
        }
        if (snbtBox != null && snbtBox.mouseClicked(mouseX, mouseY, button)) {
            snbtBox.setFocused(true);
            return true;
        }

        if (!snbtMode && button == 0) {
            // 12 种 NBT 数据类型快捷栏点击
            NbtType[] types = NbtType.values();
            for(int i=0;i<types.length;i++){
                if(ShopSurfaceLayout.contains(typeRect(i),mouseX,mouseY)){
                    Node target=model.resolveAddTarget(selectedNode);
                    if(target.canAcceptChildType(types[i])){QShopSoundEffects.playButtonClick();openAddModal(types[i]);}
                    return true;
                }
            }

            // 滚动条拖动/点击
            int treeX=treeX();
            int treeY=treeY();
            if (isTreeScrollbarVisible()&&(ShopSurface.active()&&formal!=null?ShopSurfaceLayout.contains(nbtRail(),mouseX,mouseY):
                    mouseX>=scrollbarX()-2&&mouseX<=treeX+treeWidth()&&mouseY>=scrollbarY()&&mouseY<=scrollbarY()+scrollbarH())) {
                draggingScrollbar = true;
                updateScrollFromMouse(mouseY);
                return true;
            }

            // 树形节点区点击(展开/收起按钮 + 选中 + 双击编辑/折叠)
            int contentRight=ShopSurface.active()&&formal!=null?treeX+treeWidth():isTreeScrollbarVisible()?scrollbarX()-2:treeX+treeWidth()-2;
            if (mouseX >= treeX+(ShopSurface.active()?0:1)&&mouseX<contentRight&&mouseY>=treeY+(ShopSurface.active()?0:1)&&mouseY<treeY+treeHeight()-(ShopSurface.active()?0:1)) {
                List<Node> vis = model.visibleNodes();
                int relY = (int) Math.floor(mouseY-(treeY+(ShopSurface.active()?0:2))+treeScrollAnim);
                int rowIdx = relY / rowH();
                if (rowIdx >= 0 && rowIdx < vis.size()) {
                    Node clicked = vis.get(rowIdx);
                    int indentX = treeX + 4 + clicked.depth() * indent();
                    // 点击展开/收起方块 [-] / [+]
                    if (clicked.isContainer() && mouseX>=indentX-1&&mouseX<indentX+disclose()+1) {
                        clicked.expanded = !clicked.expanded;
                        selectedNode = clicked;
                        QShopSoundEffects.playButtonClick();
                        clampScroll();
                        refreshToolbarState();
                        return true;
                    }
                    long now = System.currentTimeMillis();
                    boolean doubleClick = clicked == lastClickNode && (now - lastClickMs) <= 320L;
                    lastClickNode = clicked;
                    lastClickMs = now;
                    selectedNode = clicked;
                    refreshToolbarState();
                    if (doubleClick) {
                        QShopSoundEffects.playButtonClick();
                        if (clicked.isContainer()) {
                            clicked.expanded = !clicked.expanded;
                            clampScroll();
                        } else {
                            openEditSelected();
                        }
                    }
                    return true;
                }
            }
        }

        return super.mouseClickedContent(mouseX, mouseY, button);
    }

    private boolean handleModalClick(double mouseX, double mouseY, int button) {
        if(modalForm!=null){
            if(button==0){
                NbtType[] types=NbtType.values();NbtType locked=modalLockedListType();
                for(int i=0;i<types.length;i++){
                    var r=ShopViewport.rect(modalForm.typeRects(),4*i);
                    if(ShopSurfaceLayout.contains(r,mouseX,mouseY)){
                        if(locked==null||locked==types[i]){QShopSoundEffects.playButtonClick();switchModalType(types[i]);}
                        return true;
                    }
                }
                if(modalKeyBox!=null)modalKeyBox.setFocused(false);
                if(modalValueBox!=null)modalValueBox.setFocused(false);
                if(modalKeyBox!=null&&modalKeyBox.visible&&ShopSurfaceLayout.contains(modalForm.keyField(),mouseX,mouseY)){
                    modalKeyBox.setFocused(true);setFocused(modalKeyBox);modalKeyBox.mouseClicked(mouseX,mouseY,button);return true;
                }
                if(modalValueBox!=null&&modalValueBox.visible&&ShopSurfaceLayout.contains(modalForm.valueField(),mouseX,mouseY)){
                    modalValueBox.setFocused(true);setFocused(modalValueBox);modalValueBox.mouseClicked(mouseX,mouseY,button);return true;
                }
            }
            for(AbstractWidget widget:List.copyOf(modalWidgets))if(widget!=modalKeyBox&&widget!=modalValueBox&&widget.mouseClicked(mouseX,mouseY,button))return true;
            if(!ShopSurfaceLayout.contains(modalForm.frame().frame(),mouseX,mouseY))closeModal();
            return true;
        }

        int mx = modalX();
        int my = modalY();
        if (button == 0) {
            // 数据类型 2×6 网格选择
            NbtType[] types = NbtType.values();
            NbtType locked = modalLockedListType();
            int gridX = mx + 10;
            int gridY = my + 22;
            int cellW = 38;
            int cellH = 14;
            int gap = 2;
            for (int i = 0; i < types.length; i++) {
                int col = i % 6;
                int row = i / 6;
                int cx = gridX + col * (cellW + gap);
                int cy = gridY + row * (cellH + gap);
                if (mouseX >= cx && mouseX < cx + cellW && mouseY >= cy && mouseY < cy + cellH) {
                    if (locked == null || types[i] == locked) {
                        QShopSoundEffects.playButtonClick();
                        switchModalType(types[i]);
                    }
                    return true;
                }
            }

            if (modalKeyBox != null) modalKeyBox.setFocused(false);
            if (modalValueBox != null) modalValueBox.setFocused(false);
            if (modalKeyBox != null && modalKeyBox.visible
                    && mouseX >= mx + 58 && mouseX <= mx + 244 && mouseY >= my + 57 && mouseY <= my + 73) {
                modalKeyBox.setFocused(true);
                modalKeyBox.mouseClicked(mouseX, mouseY, button);
                return true;
            }
            if (modalValueBox != null && modalValueBox.visible
                    && mouseX >= mx + 58 && mouseX <= mx + 244 && mouseY >= my + 80 && mouseY <= my + 96) {
                modalValueBox.setFocused(true);
                modalValueBox.mouseClicked(mouseX, mouseY, button);
                return true;
            }
        }
        for (AbstractWidget w : modalWidgets) {
            if (w != modalKeyBox && w != modalValueBox && w.mouseClicked(mouseX, mouseY, button)) {
                return true;
            }
        }
        boolean inside = mouseX >= mx && mouseX <= mx + MODAL_W && mouseY >= my && mouseY <= my + MODAL_H;
        if (!inside) {
            closeModal();
        }
        return true;
    }

    @Override
    protected boolean mouseDraggedContent(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (modalOpen) {
            return true;
        }
        if (draggingScrollbar && button == 0) {
            updateScrollFromMouse(mouseY);
            return true;
        }
        return super.mouseDraggedContent(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    protected boolean mouseReleasedContent(double mouseX, double mouseY, int button) {
        if (draggingScrollbar && button == 0) {
            draggingScrollbar = false;
            return true;
        }
        return super.mouseReleasedContent(mouseX, mouseY, button);
    }

    private void updateScrollFromMouse(double mouseY) {
        int max = maxTreeScroll();
        if (max <= 0) {
            treeScroll = 0;
            return;
        }
        if(ShopSurface.active()&&formal!=null){
            var r=nbtRail();int h=scrollbarH(),w=ShopAdminForm.width(r);var knob=ShopUi.scrollThumb(r.x0(),r.y0(),w,h,h,h+max,treeScroll,QShopScreenInput.renderScale());
            if(knob!=null&&knob.length==4)treeScroll=ShopUi.scrollOffset(r.x0(),r.y0(),w,h,h,h+max,treeScroll,mouseY,knob[3]/2.0,QShopScreenInput.renderScale());
            treeScrollAnim=treeScroll;return;
        }
        float ratio = (float) ((mouseY - scrollbarY()) / Math.max(1, scrollbarH()));
        treeScroll = Mth.clamp(Math.round(ratio * max), 0, max);
        treeScrollAnim = treeScroll;
    }

    @Override
    protected boolean mouseScrolledContent(double mouseX, double mouseY, double deltaX, double deltaY) {
        if (modalOpen) {
            return true;
        }
        if (!snbtMode && deltaY != 0.0D) {
            int treeX=treeX();
            int treeY=treeY();
            if (mouseX >= treeX && mouseX <= treeX + treeWidth()
                    && mouseY >= treeY && mouseY <= treeY + treeHeight()) {
                int step = scrollDeltaPixels(deltaY, rowH() * 2);
                treeScroll = Mth.clamp(treeScroll - step, 0, maxTreeScroll());
                return true;
            }
        }
        return super.mouseScrolledContent(mouseX, mouseY, deltaX, deltaY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (modalOpen) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                closeModal();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                confirmModal();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_TAB && modalKeyBox != null && modalKeyBox.visible
                    && modalValueBox != null && modalValueBox.visible) {
                boolean keyFocused = modalKeyBox.isFocused();
                modalKeyBox.setFocused(!keyFocused);
                modalValueBox.setFocused(keyFocused);
                if(modalForm!=null)setFocused(keyFocused?modalValueBox:modalKeyBox);
                return true;
            }
            if (modalKeyBox != null && modalKeyBox.isFocused()
                    && modalKeyBox.keyPressed(keyCode, scanCode, modifiers)) {
                return true;
            }
            if (modalValueBox != null && modalValueBox.isFocused()
                    && modalValueBox.keyPressed(keyCode, scanCode, modifiers)) {
                return true;
            }
            return true;
        }

        if (countBox.isFocused() && countBox.keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }
        if (snbtBox != null && snbtBox.isFocused() && snbtBox.keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }

        if (!snbtMode && !countBox.isFocused()) {
            boolean ctrl = Screen.hasControlDown();
            if (ctrl && keyCode == GLFW.GLFW_KEY_C) {
                copySelected();
                return true;
            }
            if (ctrl && keyCode == GLFW.GLFW_KEY_X) {
                cutSelected();
                return true;
            }
            if (ctrl && keyCode == GLFW.GLFW_KEY_V) {
                pasteClipboard();
                return true;
            }
            if ((ctrl && keyCode == GLFW.GLFW_KEY_D) || keyCode == GLFW.GLFW_KEY_DELETE) {
                deleteSelected();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_UP || keyCode == GLFW.GLFW_KEY_DOWN) {
                List<Node> vis = model.visibleNodes();
                int idx = vis.indexOf(selectedNode);
                if (idx < 0) idx = 0;
                int next = Mth.clamp(idx + (keyCode == GLFW.GLFW_KEY_DOWN ? 1 : -1), 0, vis.size() - 1);
                selectedNode = vis.get(next);
                scrollSelectedIntoView();
                refreshToolbarState();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_RIGHT && selectedNode != null) {
                if (selectedNode.isContainer()) {
                    if (!selectedNode.expanded) {
                        selectedNode.expanded = true;
                        clampScroll();
                    } else if (!selectedNode.children.isEmpty()) {
                        selectedNode = selectedNode.children.get(0);
                        scrollSelectedIntoView();
                    }
                    refreshToolbarState();
                }
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_LEFT && selectedNode != null) {
                if (selectedNode.isContainer() && selectedNode.expanded) {
                    selectedNode.expanded = false;
                    clampScroll();
                } else if (selectedNode.parent != null) {
                    selectedNode = selectedNode.parent;
                    scrollSelectedIntoView();
                }
                refreshToolbarState();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_SPACE && selectedNode != null && selectedNode.isContainer()) {
                selectedNode.expanded = !selectedNode.expanded;
                clampScroll();
                refreshToolbarState();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                if (selectedNode != null) {
                    if (selectedNode.isRoot()) {
                        selectedNode.expanded = !selectedNode.expanded;
                        clampScroll();
                    } else {
                        openEditSelected();
                    }
                }
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (modalOpen) {
            if (modalKeyBox != null && modalKeyBox.isFocused()
                    && modalKeyBox.charTyped(codePoint, modifiers)) {
                return true;
            }
            if (modalValueBox != null && modalValueBox.isFocused()
                    && modalValueBox.charTyped(codePoint, modifiers)) {
                return true;
            }
            return true;
        }
        if (countBox.isFocused() && countBox.charTyped(codePoint, modifiers)) {
            return true;
        }
        if (snbtBox != null && snbtBox.isFocused() && snbtBox.charTyped(codePoint, modifiers)) {
            return true;
        }
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    protected void renderContent(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if(!ShopSurface.active())ShopTextures.panelNbt(g,left,top);
        else if(formal==null){if(!qshopGlassPainted())ShopSurface.surface(g,"panel",left,top,nbtWidth(),nbtHeight(),0);}

        // 顶部物品图标、名称、数量
        if(ShopSurface.active()&&formal!=null){
            int[] controls=java.util.Arrays.copyOfRange(formalTools,4,20);
            Component heading=Component.literal("NBT");if(!stack.isEmpty())heading=heading.copy().append(" · ").append(stack.getHoverName());
            formal.header(this,g,font,heading,controls);
            var icon=ShopViewport.rect(formalTools,4);if(!stack.isEmpty())g.renderItem(stack,icon.x0(),icon.y0());
            ShopAdminForm.label(g,Component.translatable("qshop.gui.count_field"),ShopViewport.rect(formalTools,8),"body",ShopSurface.ink("muted",0xffcccccc));
            if(!libraryCount)ShopAdminForm.face(g,countBox);
        }else{
        if (!stack.isEmpty()) {
            g.renderItem(stack, left + 8, top + 4);
            g.drawString(this.font, QText.clip(stack.getHoverName().getString(), this.font, 126),
                    left + 28, top + 8, 0xFFFFFF);
        }
        g.drawString(this.font, Component.translatable("qshop.gui.count_field"), left + 158, top + 8, 0xDDDDDD);
        ShopTextures.input(g, left + 188, top + 6, 48, 12, countBox.isFocused());

        }

        List<Component> hoverTip = null;
        if (snbtMode) {
            if(ShopSurface.active()&&formalTree!=null)ShopSurface.surface(g,"input",formalTree.x0(),formalTree.y0(),treeWidth(),treeHeight(),snbtBox!=null&&snbtBox.isFocused()?ShopUi.FOCUSED:0);
            else ShopTextures.input(g,left+8,top+24,ShopSurface.active()?nbtWidth()-16:316,ShopSurface.active()?222:184,snbtBox!=null&&snbtBox.isFocused());
        } else {
            hoverTip = renderTypeQuickBar(g, mouseX, mouseY);
            List<Component> treeTip = renderNbtTree(g, mouseX, mouseY);
            if (hoverTip == null) {
                hoverTip = treeTip;
            }
        }

        // 状态栏 / 选中节点路径
        renderStatusBar(g);

        // 绘制主界面非弹窗控件
        for (var child : this.children()) {
            if (child instanceof AbstractWidget widget && !modalWidgets.contains(widget)) {
                widget.render(g, modalOpen ? -1000 : mouseX, modalOpen ? -1000 : mouseY, partialTick);
            }
        }

        // 弹窗层
        if (modalOpen) {
            g.flush();
            g.pose().pushPose();
            g.pose().translate(0, 0, MODAL_Z);
            List<Component> modalTip = renderModal(g, mouseX, mouseY, partialTick);
            g.flush();
            if (modalTip != null && !modalTip.isEmpty()) {
                renderQShopTooltip(g, modalTip);
                g.flush();
            }
            g.pose().popPose();
        } else if (hoverTip != null && !hoverTip.isEmpty()) {
            renderQShopTooltip(g, hoverTip);
        }
    }

    private List<Component> renderTypeQuickBar(GuiGraphics g, int mouseX, int mouseY) {
        NbtType[] types = NbtType.values();
        Node target = model.resolveAddTarget(selectedNode);
        NbtType locked = target.requiredListElementType();
        int barX = left + TYPE_BAR_REL_X;
        int barY = top + TYPE_BAR_REL_Y;
        List<Component> tip = null;

        for (int i = 0; i < types.length; i++) {
            NbtType t = types[i];
            var chip=typeRect(i);int cx=chip.x0(),cy=chip.y0(),cw=ShopAdminForm.width(chip),ch=ShopAdminForm.height(chip);
            boolean allowed = locked == null || t == locked;
            boolean hovered=!modalOpen&&ShopSurfaceLayout.contains(chip,mouseX,mouseY);

            int bg = allowed ? (hovered ? 0xFF343B4A : 0xFF222630) : 0xFF1A1C22;
            int border = allowed ? (hovered ? (0xFF000000 | t.color()) : 0xFF3E4554) : 0xFF2A2D36;
            if (!ShopSurface.surface(g,"button",cx,cy,cw,ch,ShopSurface.state(hovered,false,!allowed))) {
                g.fill(cx, barY, cx + typeChipWidth(), barY + TYPE_CHIP_H, border);
                g.fill(cx + 1, barY + 1, cx + typeChipWidth() - 1, barY + TYPE_CHIP_H - 1, bg);
                // 顶部 1px 类型特征色条
                g.fill(cx + 1, barY + 1, cx + typeChipWidth() - 1, barY + 2,
                        allowed ? (0xFF000000 | t.color()) : 0xFF3B3F4A);
            }

            float scale = 0.72f;
            int tw = Math.round(this.font.width(t.badge()) * scale);
            if(!ShopSurface.active()||!ShopSurface.text(g,Component.literal(t.badge()),cx,cy,cw,ch,"body",true,allowed?0xff000000|t.color():ShopSurface.ink("muted",0xffcccccc)))
                drawScaledText(g,t.badge(),cx+(typeChipWidth()-tw)/2,barY+4,scale,allowed?t.color():0x666B75);

            if (hovered) {
                tip = new ArrayList<>();
                tip.add(Component.translatable("qshop.nbt.quick_add",
                        Component.translatable(t.langKey())).withStyle(s -> s.withColor(t.color())));
                if (allowed) {
                    tip.add(Component.translatable(t.hintKey()).withStyle(s -> s.withColor(0xCCCCCC)));
                } else {
                    tip.add(Component.translatable("qshop.nbt.err_list_type",
                            Component.translatable(locked.langKey())).withStyle(s -> s.withColor(0xFF6B6B)));
                }
            }
        }
        return tip;
    }

    private List<Component> renderNbtTree(GuiGraphics g, int mouseX, int mouseY) {
        int treeX=treeX();
        int treeY=treeY();
        // 深色凹槽外框
        if (!ShopSurface.active()) {
            g.fill(treeX, treeY, treeX + treeWidth(), treeY + treeHeight(), 0xFF000000);
            g.fill(treeX + 1, treeY + 1, treeX + treeWidth() - 1, treeY + treeHeight() - 1, 0xFF161920);
            g.fill(treeX + 1, treeY + treeHeight() - 1, treeX + treeWidth(), treeY + treeHeight(), 0xFF3E4452);
            g.fill(treeX + treeWidth() - 1, treeY + 1, treeX + treeWidth(), treeY + treeHeight(), 0xFF3E4452);
        }

        clampScroll();
        treeScrollAnim = smoothApproach(treeScrollAnim, treeScroll, frameDeltaSeconds(), 18.0f, 0.1f);

        List<Node> vis = model.visibleNodes();
        boolean hasBar = isTreeScrollbarVisible();
        int innerW=ShopSurface.active()&&formal!=null?treeWidth():hasBar?treeWidth()-8:treeWidth()-2;
        int rowX=treeX+(ShopSurface.active()&&formal!=null?0:1),originY=treeY+(ShopSurface.active()&&formal!=null?0:2);
        int clipY=treeY+(ShopSurface.active()&&formal!=null?0:1),clipH=treeHeight()-(ShopSurface.active()&&formal!=null?0:2);
        List<Component> hoverTip = null;

        ShopTextures.enableScissor(g,rowX,clipY,innerW,clipH);
        for (int i = 0; i < vis.size(); i++) {
            Node node = vis.get(i);
            int rowY = Math.round(originY+i*rowH()-treeScrollAnim);
            if (rowY+rowH()<=clipY||rowY>=clipY+clipH) {
                continue;
            }
            boolean isSel = node == selectedNode;
            boolean isHover = !modalOpen
                    && mouseX>=rowX&&mouseX<rowX+innerW
                    && mouseY >= Math.max(clipY,rowY) && mouseY < Math.min(clipY+clipH,rowY+rowH());

            if(ShopSurface.active()){
                ShopSurface.surface(g,"listRow",rowX,rowY,innerW,rowH(),ShopSurface.state(isHover,isSel,false)|(i%2==1?ShopUi.ROW_ALTERNATE:0));
            } else if (isSel) {
                g.fill(treeX + 1, rowY, treeX + 1 + innerW, rowY + rowH(), 0x663A6EA5);
                g.fill(treeX + 1, rowY, treeX + 3, rowY + rowH(), 0xFFFFD54F);
            } else if (isHover) {
                g.fill(treeX + 1, rowY, treeX + 1 + innerW, rowY + rowH(), 0x24FFFFFF);
            }

            // 层级缩进参考线
            int depth = node.depth();
            for (int d = 1; d <= depth; d++) {
                int gx = treeX + 4 + (d - 1) * indent() + 4;
                if (!ShopSurface.surface(g,"divider_v",gx,rowY,1,rowH(),0))
                    g.fill(gx, rowY, gx + 1, rowY + rowH(), 0xFF2B3140);
            }
            int cursorX = treeX + 4 + depth * indent();
            if (depth > 0) {
                int px = treeX + 4 + (depth - 1) * indent() + 4;
                if (!ShopSurface.surface(g,"divider_h",px,rowY+rowH()/2,Math.max(1,cursorX-px),1,0))
                    g.fill(px, rowY + rowH() / 2, cursorX, rowY + rowH() / 2 + 1, 0xFF2B3140);
            }

            // 容器展开/收起按钮 [-] / [+]
            if (node.isContainer()) {
                int bx = cursorX;
                int by=rowY+Math.max(0,(rowH()-disclose())/2),d=disclose();
                boolean toggleHover=isHover&&mouseX>=bx-1&&mouseX<bx+d+1;
                if (!ShopSurface.surface(g,"button",bx,by,d,d,ShopSurface.state(toggleHover,false,false))) {
                    g.fill(bx, by, bx + 9, by + 9, toggleHover ? 0xFFFFD54F : 0xFF566074);
                    g.fill(bx + 1, by + 1, bx + 8, by + 8, 0xFF1F2430);
                    // 横杠 '-'
                    g.fill(bx + 2, by + 4, bx + 7, by + 5, 0xFFE6ECF5);
                    if (!node.expanded) {
                        // 竖杠 '+'
                        g.fill(bx + 4, by + 2, bx + 5, by + 7, 0xFFE6ECF5);
                    }
                }
                if(ShopSurface.active())ShopSurface.text(g,Component.literal(node.expanded?"-":"+"),bx,by,d,d,
                        "body",true,ShopSurface.ink("text",0xffffffff));
            }
            cursorX+=ShopSurface.active()?disclose()+formal.gap():11;

            // 类型彩色徽章 pill
            int pillW=ShopSurface.active()?Math.max(18,ShopUi.textWidth(Component.literal(node.type.badge()),"body",QShopScreenInput.renderScale())+formal.gap()):18;
            int pillY = rowY + 2;
            int tColor = node.type.color();
            if (!ShopSurface.active()) {
                g.fill(cursorX, pillY, cursorX + pillW, pillY + 10, 0xAA000000 | tColor);
                g.fill(cursorX + 1, pillY + 1, cursorX + pillW - 1, pillY + 9, 0xFF1C202B);
            }
            float bScale = 0.68f;
            int bw = Math.round(this.font.width(node.type.badge()) * bScale);
            if(!ShopSurface.active()||!ShopSurface.text(g,Component.literal(node.type.badge()),cursorX,rowY,pillW,rowH(),"body",true,0xff000000|tColor))
                drawScaledText(g,node.type.badge(),cursorX+(pillW-bw)/2,pillY+2,bScale,tColor);
            cursorX += pillW + 4;

            // 节点名称与值文本
            int availW = Math.max(20, (treeX + innerW - 3) - cursorX);
            if(ShopSurface.active()){
                Component line;
                if(node.isRoot())line=Component.translatable("qshop.nbt.root_label").withStyle(v->v.withColor(0xFFD54F)).append(Component.literal(" {"+node.children.size()+"}"));
                else if(node.isContainer())line=Component.literal(node.isListElement()?"["+node.listIndex()+"]":node.key).append(node.type==NbtType.COMPOUND?" {"+node.children.size()+"}":" ["+node.children.size()+"]");
                else line=Component.literal(node.isListElement()?"["+node.listIndex()+"]: ":node.key+": ").append(Component.literal(NbtType.formatDisplayValue(node.value)).withStyle(v->v.withColor(tColor)));
                ShopSurface.text(g,line,cursorX,rowY,Math.max(1,treeX+treeWidth()-cursorX),rowH(),"body",false,ShopSurface.ink("text",0xffffffff));
            }else
            if (node.isRoot()) {
                String label = Component.translatable("qshop.nbt.root_label").getString();
                String countTxt = " {" + node.children.size() + "}";
                int lw = this.font.width(label);
                g.drawString(this.font, label, cursorX, rowY + 3, 0xFFD54F);
                g.drawString(this.font, countTxt, cursorX + lw, rowY + 3, 0xCCCCCC);
            } else if (node.isContainer()) {
                String name = node.isListElement() ? "[" + node.listIndex() + "]" : node.key;
                String suffix = node.type == NbtType.COMPOUND
                        ? " {" + node.children.size() + "}"
                        : " [" + node.children.size() + "]";
                int nameColor = node.isListElement() ? 0xD9B675 : 0xFFFFFF;
                int sw = this.font.width(suffix);
                Component clippedName = QText.clip(name, this.font, Math.max(12, availW - sw));
                g.drawString(this.font, clippedName, cursorX, rowY + 3, nameColor);
                g.drawString(this.font, suffix, cursorX + this.font.width(clippedName), rowY + 3, 0xCCCCCC);
            } else {
                String prefix = node.isListElement()
                        ? "[" + node.listIndex() + "]: "
                        : node.key + ": ";
                int prefixColor = node.isListElement() ? 0xD9B675 : 0xEEEEEE;
                String valStr = NbtType.formatDisplayValue(node.value);
                int pw = this.font.width(prefix);
                if (pw >= availW - 14) {
                    g.drawString(this.font, QText.clip(prefix + valStr, this.font, availW),
                            cursorX, rowY + 3, prefixColor);
                } else {
                    g.drawString(this.font, prefix, cursorX, rowY + 3, prefixColor);
                    Component clippedVal = QText.clip(valStr, this.font, availW - pw);
                    g.drawString(this.font, clippedVal, cursorX + pw, rowY + 3, tColor);
                }
            }

            if (isHover) {
                hoverTip = buildNodeTooltip(node);
            }
        }
        ShopTextures.disableScissor(g);

        // 右侧滚动条
        if(hasBar&&ShopSurface.active()&&formal!=null){
            var r=nbtRail();int h=scrollbarH(),w=ShopAdminForm.width(r);var knob=ShopUi.scrollThumb(r.x0(),r.y0(),w,h,h,h+maxTreeScroll(),Math.round(treeScrollAnim),QShopScreenInput.renderScale());
            if(knob!=null&&knob.length==4){ShopSurface.surface(g,"track",r.x0(),r.y0(),w,h,0);ShopSurface.surface(g,"thumb",knob[0],knob[1],knob[2],knob[3],draggingScrollbar?ShopUi.PRESSED:0);}
        }else if (hasBar) {
            int sbX = scrollbarX();
            int sbY = scrollbarY();
            int sbH = scrollbarH();
            if(!ShopSurface.surface(g,"track",sbX,sbY,4,sbH,0)) g.fill(sbX, sbY, sbX + 4, sbY + sbH, 0xFF232733);
            int max = maxTreeScroll();
            int totalH = vis.size() * rowH() + 4;
            int knobH = Math.max(16, Math.round(sbH * ((float) (treeHeight() - 2) / Math.max(1, totalH))));
            int knobY = sbY + Math.round((sbH - knobH) * (treeScrollAnim / Math.max(1, max)));
            if(!ShopSurface.surface(g,"thumb",sbX,knobY,4,knobH,draggingScrollbar?com.qshop.client.presentation.ShopUi.PRESSED:0)) g.fill(sbX, knobY, sbX + 4, knobY + knobH, draggingScrollbar ? 0xFFFFD54F : 0xFF6B768C);
        }

        // 空树引导提示
        if (model.root().children.isEmpty()) {
            drawScaledText(g, Component.translatable("qshop.nbt.empty_hint").getString(),
                    treeX + 16, treeY + 24, 0.80f, 0xCCCCCC);
        }

        return hoverTip;
    }

    private List<Component> buildNodeTooltip(Node node) {
        List<Component> tip = new ArrayList<>();
        tip.add(Component.literal(node.pathString()).withStyle(s -> s.withColor(0xFFD54F)));
        tip.add(Component.translatable("qshop.nbt.tip_type",
                Component.translatable(node.type.langKey())).withStyle(s -> s.withColor(node.type.color())));
        if (node.isContainer()) {
            tip.add(Component.translatable("qshop.nbt.tip_children", node.children.size())
                    .withStyle(s -> s.withColor(0xCCCCCC)));
        } else {
            String fullVal = NbtType.formatDisplayValue(node.value);
            if (fullVal.length() > 80) {
                fullVal = fullVal.substring(0, 77) + "...";
            }
            tip.add(Component.literal(fullVal).withStyle(s -> s.withColor(0xFFFFFF)));
        }
        return tip;
    }

    private void renderStatusBar(GuiGraphics g) {
        if(ShopSurface.active()&&formalStatus!=null){
            Component line;
            if(statusFeedback!=null&&System.currentTimeMillis()<statusFeedbackExpireMs){line=statusFeedback;ShopAdminForm.label(g,line,formalStatus,"description",0xff000000|statusFeedbackColor);return;}
            if(snbtMode)line=Component.translatable("qshop.nbt.snbt_hint");
            else line=Component.literal(selectedNode==null?"root":selectedNode.pathString()).append(" ("+(selectedNode==null?"":Component.translatable(selectedNode.type.langKey()).getString())+") · ").append(Component.translatable("qshop.nbt.shortcut_hint"));
            ShopAdminForm.label(g,line,formalStatus,"description",ShopSurface.ink("description",0xffcccccc));return;
        }
        int y=top+(ShopSurface.active()?nbtHeight()-36:212);
        if(ShopSurface.active() && snbtMode && !(statusFeedback != null && System.currentTimeMillis()<statusFeedbackExpireMs)) {
            if(ShopSurface.text(g,Component.translatable("qshop.nbt.snbt_hint"),left+10,y,nbtWidth()-20,11,
                    "description",false,ShopSurface.ink("description",0xffcccccc)))return;
        }
        if (statusFeedback != null && System.currentTimeMillis() < statusFeedbackExpireMs) {
            drawScaledText(g, QText.clip(statusFeedback, this.font, (int) (314 / 0.78f)).getString(),
                    left + 10, y, 0.78f, statusFeedbackColor);
            return;
        }
        if (snbtMode) {
            drawScaledText(g, Component.translatable("qshop.nbt.snbt_hint").getString(),
                    left + 10, y, 0.76f, 0xCCCCCC);
            return;
        }
        String path = selectedNode == null ? "root" : selectedNode.pathString();
        String typeName = selectedNode == null ? "" : Component.translatable(selectedNode.type.langKey()).getString();
        String leftText = path + " (" + typeName + ")";
        String rightHint = Component.translatable("qshop.nbt.shortcut_hint").getString();
        int rw = Math.round(this.font.width(rightHint) * 0.72f);
        drawScaledText(g, rightHint, left + nbtWidth() - 10 - rw, y, 0.72f, 0xCCCCCC);
        int maxLeft = Math.max(40, (int) ((nbtWidth() - 26 - rw) / 0.76f));
        drawScaledText(g, QText.clip(leftText, this.font, maxLeft).getString(), left + 10, y, 0.76f, 0xCCCCCC);
    }

    private List<Component> renderFormalModal(GuiGraphics g,int mx,int my,float tick){
        ModalForm m=modalForm;ShopAdminForm form=m.frame();var frame=form.frame();var header=form.title();
        ShopSurface.surface(g,"modal",frame.x0(),frame.y0(),ShopAdminForm.width(frame),ShopAdminForm.height(frame),0);
        ShopSurface.paintAdminMasthead(g,font,modalHeading(),header,new int[0],form.densityPx(),form.headerRowH());
        List<Component> tip=ShopSurfaceLayout.contains(header,mx,my)?List.of(modalHeading()):null;
        NbtType locked=modalLockedListType();NbtType[] types=NbtType.values();
        for(int i=0;i<types.length;i++){
            NbtType type=types[i];var r=ShopViewport.rect(m.typeRects(),4*i);
            boolean enabled=locked==null||type==locked,selected=type==modalType,hot=ShopSurfaceLayout.contains(r,mx,my);
            ShopSurface.surface(g,"tab",r.x0(),r.y0(),ShopAdminForm.width(r),ShopAdminForm.height(r),ShopSurface.state(hot,selected,!enabled));
            ShopSurface.text(g,modalTypeLabel(type),r.x0(),r.y0(),ShopAdminForm.width(r),ShopAdminForm.height(r),"button",true,selected?ShopSurface.ink("text",0xffffffff):enabled?(0xff000000|type.color()):ShopSurface.ink("muted",0xffcccccc));
            if(hot)tip=List.of(Component.translatable(type.langKey()).withStyle(style->style.withColor(type.color())),
                    Component.translatable(enabled?type.hintKey():"qshop.nbt.err_list_type",locked==null?"":Component.translatable(locked.langKey())));
        }
        if(modalParentIsCompound()){
            ShopAdminForm.label(g,Component.translatable("qshop.nbt.field_key"),m.keyLabel(),"body",ShopSurface.ink("text",0xffffffff));
            if(!modalKeyLibrary&&modalKeyBox!=null)ShopAdminForm.face(g,modalKeyBox);
        }else{
            Component listPos=modalEditing&&modalEditingNode!=null?Component.translatable("qshop.nbt.list_index",modalEditingNode.listIndex()):
                Component.translatable("qshop.nbt.list_append",modalTargetContainer==null?0:modalTargetContainer.children.size());
            var row=ShopSurfaceLayout.Clip.box(m.keyLabel().x0(),m.keyLabel().y0(),m.keyField().x1()-m.keyLabel().x0(),ShopAdminForm.height(m.keyLabel()));
            ShopAdminForm.label(g,listPos,row,"body",ShopSurface.ink("muted",0xffffffff));
        }
        if(!modalType.isContainer()){
            ShopAdminForm.label(g,Component.translatable("qshop.nbt.field_value"),m.valueLabel(),"body",ShopSurface.ink("text",0xffffffff));
            if(!modalValueLibrary&&modalValueBox!=null)ShopAdminForm.face(g,modalValueBox);
        }
        Component hint=Component.translatable(modalType.isContainer()?"qshop.nbt.container_note":modalType.hintKey());
        ShopAdminForm.label(g,hint,m.hint(),"description",ShopSurface.ink("description",0xffcccccc));
        if(ShopSurfaceLayout.contains(m.hint(),mx,my))tip=List.of(hint);
        if(modalError!=null){
            ShopAdminForm.label(g,modalError,m.error(),"description",0xffff6b6b);
            if(ShopSurfaceLayout.contains(m.error(),mx,my))tip=List.of(modalError);
        }
        for(AbstractWidget widget:modalWidgets)widget.render(g,mx,my,tick);
        return tip;
    }

    private List<Component> renderModal(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // 半透明遮罩
        if(!ShopSurface.active())g.fill(-this.width, -this.height, this.width * 2, this.height * 2, 0x99000000);
        if(modalForm!=null)return renderFormalModal(g,mouseX,mouseY,partialTick);
        int mx = modalX();
        int my = modalY();
        ShopTextures.panelNbtModal(g, mx, my);

        // 标题(位于独立浅灰标题栏内,白色阴影保证清晰度)
        Component title = modalEditing
                ? Component.translatable("qshop.nbt.modal_edit_title")
                : Component.translatable("qshop.nbt.modal_add_title",
                        modalTargetContainer == null ? "root" : modalTargetContainer.pathString());
        if(!ShopSurface.text(g,title,mx+9,my+3,MODAL_W-18,14,"heading",false,ShopSurface.ink("text",0xffffffff)))
            g.drawString(this.font, QText.clip(title, this.font, MODAL_W - 18), mx + 9, my + 6, 0xFFFFFF);

        // 数据类型选择网格 (2 行 × 6 列)
        NbtType[] types = NbtType.values();
        NbtType locked = modalLockedListType();
        int gridX = mx + 10;
        int gridY = my + 22;
        int cellW = 38;
        int cellH = 14;
        int gap = 2;
        List<Component> tip = null;
        for (int i = 0; i < types.length; i++) {
            NbtType t = types[i];
            int col = i % 6;
            int row = i / 6;
            int cx = gridX + col * (cellW + gap);
            int cy = gridY + row * (cellH + gap);
            boolean allowed = locked == null || t == locked;
            boolean selected = t == modalType;
            boolean hover = mouseX >= cx && mouseX < cx + cellW && mouseY >= cy && mouseY < cy + cellH;

            int border = selected ? 0xFFFFD54F : (allowed ? (hover ? (0xFF000000 | t.color()) : 0xFF424A5C) : 0xFF282C35);
            int bg = selected ? (0xFF2D3648) : (allowed ? (hover ? 0xFF2B3140 : 0xFF1D212B) : 0xFF16181F);
            if (!ShopSurface.surface(g,"tab",cx,cy,cellW,cellH,ShopSurface.state(hover,selected,!allowed))) {
                g.fill(cx, cy, cx + cellW, cy + cellH, border);
                g.fill(cx + 1, cy + 1, cx + cellW - 1, cy + cellH - 1, bg);
                g.fill(cx + 1, cy + 1, cx + 3, cy + cellH - 1, allowed ? (0xFF000000 | t.color()) : 0xFF3A3E48);
            }

            String label = Component.translatable("qshop.nbt.short." + t.name().toLowerCase(java.util.Locale.ROOT)).getString();
            float scale = 0.72f;
            int lw = Math.round(this.font.width(label) * scale);
            drawScaledText(g, label, cx + 3 + (cellW - 4 - lw) / 2, cy + 4, scale,
                    selected ? 0xFFFFFF : (allowed ? t.color() : 0x5C626E));

            if (hover) {
                tip = new ArrayList<>();
                tip.add(Component.translatable(t.langKey()).withStyle(s -> s.withColor(t.color())));
                tip.add(Component.translatable(allowed ? t.hintKey() : "qshop.nbt.err_list_type",
                        locked == null ? "" : Component.translatable(locked.langKey()))
                        .withStyle(s -> s.withColor(allowed ? 0xCCCCCC : 0xFF6B6B)));
            }
        }

        // 键名行
        if (modalParentIsCompound()) {
            g.drawString(this.font, Component.translatable("qshop.nbt.field_key"), mx + 12, my + 61, 0xFFFFFF);
            ShopTextures.input(g, mx + 58, my + 58, 186, 13, modalKeyBox != null && modalKeyBox.isFocused());
        } else {
            Component listPos = modalEditing && modalEditingNode != null
                    ? Component.translatable("qshop.nbt.list_index", modalEditingNode.listIndex())
                    : Component.translatable("qshop.nbt.list_append",
                            modalTargetContainer == null ? 0 : modalTargetContainer.children.size());
            g.drawString(this.font, listPos, mx + 12, my + 61, 0xD9B675);
        }

        // 数值行 / 容器提示(提示文本统一浅灰色 0xCCCCCC)
        if (!modalType.isContainer()) {
            g.drawString(this.font, Component.translatable("qshop.nbt.field_value"), mx + 12, my + 84, 0xFFFFFF);
            ShopTextures.input(g, mx + 58, my + 81, 186, 13, modalValueBox != null && modalValueBox.isFocused());
            drawScaledText(g, Component.translatable(modalType.hintKey()).getString(),
                    mx + 12, my + 99, 0.74f, 0xCCCCCC);
        } else {
            drawScaledText(g, Component.translatable("qshop.nbt.container_note").getString(),
                    mx + 12, my + 86, 0.78f, 0xCCCCCC);
        }

        // 校验错误提示
        if (modalError != null) {
            drawScaledText(g, QText.clip(modalError, this.font, (int) ((MODAL_W - 24) / 0.78f)).getString(),
                    mx + 12, my + 111, 0.78f, 0xFF6B6B);
        }

        for (AbstractWidget w : modalWidgets) {
            w.render(g, mouseX, mouseY, partialTick);
        }
        return tip;
    }

    private void drawScaledText(GuiGraphics g, String text, int x, int y, float scale, int rgb) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1.0f);
        g.drawString(this.font, text, 0, 0, rgb);
        g.pose().popPose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
