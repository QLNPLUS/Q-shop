package com.qshop.shop;

import com.qshop.api.RequesterVisibility;
import com.qshop.jei.JeiPolicy;
import com.qshop.util.QLang;
import net.minecraft.world.item.ItemStack;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 一个商店。id 用于玩家/指令/KubeJS 引用,uuid 在文件缺失时自动生成并写回。
 */
public class Shop {
    /** Configured JEI mode; visibility still depends on the server and ancestor policy. */
    public JeiPolicy.Mode jeiMode = JeiPolicy.Mode.INHERIT;

    /** Independent Requester visibility; HIDDEN is final for descendants. */
    public RequesterVisibility.Mode requesterVisibility = RequesterVisibility.Mode.INHERIT;

    /** Authoritative source selected during reload (may differ from a legacy shop ID). Not serialized. */
    Path sourceFile;

    /** 唯一 id(对应文件名) */
    public String id = "";

    /** 唯一 uuid(文件缺失时自动生成) */
    public UUID uuid = UUID.randomUUID();

    /** 显示名,留空则使用 id */
    public String displayName = "";

    /** Explicit player-facing shop intro for JEI; generic legacy description/notes are never used. */
    public String jeiDescription = "";

    /** 默认展示货币(界面只显示该货币余额),留空则使用第一种货币 */
    public String currency = "";

    /** 商店图标,留空则不显示 */
    public ItemStack icon = ItemStack.EMPTY;

    /**
     * 交易条目列表(兼容旧代码/指令/KubeJS:始终指向第一个子商店的条目)。
     */
    public List<ShopEntry> entries = new ArrayList<>();

    /** 子商店列表(至少一个;第一个子商店的条目 == entries) */
    public final List<ShopTab> tabs = new ArrayList<>();

    /**
     * 数据版本(仅内存):每次 save() 自增,用于标记服务端主动推送的商店内容版本。
     */
    public int dataVersion = 0;

    /** 确保至少有一个子商店;entries 始终别名第一个子商店的条目 */
    public void ensureTabs() {
        if (tabs.isEmpty()) {
            ShopTab t = new ShopTab();
            // A flat legacy shop has no persisted tab object. Keep its only
            // tab identity stable across reloads without rewriting its layout.
            if (id != null && !id.isBlank()) {
                t.uuid = UUID.nameUUIDFromBytes(("qshop:default-tab:" + id).getBytes(StandardCharsets.UTF_8)).toString();
            }
            t.name = displayNameOrKey();
            t.icon = ItemStack.EMPTY;
            t.entries.addAll(entries);
            tabs.add(t);
        }
        for (ShopTab t : tabs) {
            t.ensureUuid();
        }
        entries = tabs.get(0).entries;
    }

    /** 指定子商店的条目列表(越界时回退到第一个) */
    public List<ShopEntry> entriesOf(int tab) {
        if (tab >= 0 && tab < tabs.size()) {
            return tabs.get(tab).entries;
        }
        return entries;
    }

    public ShopTab tab(int i) {
        if (i >= 0 && i < tabs.size()) {
            return tabs.get(i);
        }
        return tabs.isEmpty() ? null : tabs.get(0);
    }

    /** 显示名；留空时返回按 id 生成的语言键（客户端按当前语言解析，缺失时回退到 id） */
    public String displayNameOrKey() {
        return displayName == null || displayName.isEmpty()
                ? QLang.PREFIX + "qshop.shop." + id
                : displayName;
    }

    /**
     * 兼容旧版 API：返回可直接显示的纯文本，不会泄漏 {@code lang:} 键。
     * 内部界面请用 {@link #displayNameOrKey()}，以便客户端按自己的语言解析。
     *
     * @deprecated 为保持与 qshop-requester 等附属模组的二进制兼容而保留。
     */
    @Deprecated
    public String displayNameOrId() {
        if (displayName == null || displayName.isEmpty()) {
            return id;
        }
        return QLang.text(displayName, "qshop.shop." + id, id);
    }
}
