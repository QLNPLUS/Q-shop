package com.qshop.shop;

import com.qshop.api.RequesterVisibility;
import com.qshop.jei.JeiPolicy;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 一个子商店(主界面左侧竖向 tab)。
 * 每个子商店有自己的名字、图标(类似交易条目的展示物品)和交易条目列表。
 * <p>{@link #requiredQuests} / {@link #requiredStages} 未满足时,非编辑玩家默认看不到该子商店;
 * {@link #showWhenRequirementsNotMet} 可将其保留为锁定状态;
 * {@link #hideWhenEmpty} 可隐藏没有任何可显示交易条目的子商店。
 */
public class ShopTab {
    /** Configured JEI mode; visibility still depends on the server and ancestor policy. */
    public JeiPolicy.Mode jeiMode = JeiPolicy.Mode.INHERIT;

    /** Independent Requester visibility; HIDDEN is final for descendants. */
    public RequesterVisibility.Mode requesterVisibility = RequesterVisibility.Mode.INHERIT;

    /** 稳定唯一标识(JSON 缺失时自动生成) */
    public String uuid = "";

    /** 子商店名称(留空则用商店名) */
    public String name = "";

    /** 子商店图标(留空不显示) */
    public ItemStack icon = ItemStack.EMPTY;

    /** 子商店描述(悬停在 tab 上时以 tooltip 显示;多行用 \n 分隔) */
    public String description = "";

    /** 该子商店的交易条目 */
    public final List<ShopEntry> entries = new ArrayList<>();

    /** Mandatory quest IDs; an absent provider is unsatisfied. */
    public final List<String> requiredQuests = new ArrayList<>();

    /** Mandatory stages; an absent provider is unsatisfied. */
    public final List<String> requiredStages = new ArrayList<>();

    /** 阶段要求的显示描述,按 requiredStages 索引对应,缺失时回退到阶段 id。 */
    public final List<String> requiredStageDescriptions = new ArrayList<>();

    /** 条件未满足时是否仍在非编辑模式显示该子商店(使用锁定材质)。 */
    public boolean showWhenRequirementsNotMet = false;

    /** 普通浏览时是否隐藏没有可显示交易条目的子商店。 */
    public boolean hideWhenEmpty = true;

    public void ensureUuid() {
        if (uuid == null || uuid.isEmpty()) {
            uuid = java.util.UUID.randomUUID().toString();
        }
    }

    public String displayName() {
        return name == null || name.isEmpty() ? "Tab" : name;
    }
}
