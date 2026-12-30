package com.qshop.client;

import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.ShortTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * 参考 In-Game NBTEdit Reborn (qyl27/NBTEdit) 的树形 NBT 数据模型。
 *
 * <p>支持 Minecraft 全部 12 种有效 NBT 数据类型、逐节点展开/收起、类型切换、
 * 增删改、复制/剪切/粘贴以及 List 同类型约束校验，可与 {@link CompoundTag} 无损互转。</p>
 */
public final class NbtTreeModel {

    public enum NbtType {
        BYTE(Tag.TAG_BYTE, "B", "byte", 0xF2777A, false),
        SHORT(Tag.TAG_SHORT, "S", "short", 0xF99157, false),
        INT(Tag.TAG_INT, "I", "int", 0xFFCC66, false),
        LONG(Tag.TAG_LONG, "L", "long", 0xC5E478, false),
        FLOAT(Tag.TAG_FLOAT, "F", "float", 0x5CCFE6, false),
        DOUBLE(Tag.TAG_DOUBLE, "D", "double", 0x6699CC, false),
        BYTE_ARRAY(Tag.TAG_BYTE_ARRAY, "B[]", "byte_array", 0xD291E4, false),
        STRING(Tag.TAG_STRING, "T", "string", 0x99CC99, false),
        LIST(Tag.TAG_LIST, "[]", "list", 0xCC99CC, true),
        COMPOUND(Tag.TAG_COMPOUND, "{}", "compound", 0xFFD54F, true),
        INT_ARRAY(Tag.TAG_INT_ARRAY, "I[]", "int_array", 0x66CCCC, false),
        LONG_ARRAY(Tag.TAG_LONG_ARRAY, "L[]", "long_array", 0xA29BFE, false);

        private final byte tagId;
        private final String badge;
        private final String idKey;
        private final int color;
        private final boolean container;

        NbtType(byte tagId, String badge, String idKey, int color, boolean container) {
            this.tagId = tagId;
            this.badge = badge;
            this.idKey = idKey;
            this.color = color;
            this.container = container;
        }

        public byte tagId() {
            return tagId;
        }

        public String badge() {
            return badge;
        }

        public String langKey() {
            return "qshop.nbt.type." + idKey;
        }

        public String hintKey() {
            return "qshop.nbt.hint." + idKey;
        }

        public int color() {
            return color;
        }

        public boolean isContainer() {
            return container;
        }

        public String defaultEditableText() {
            return switch (this) {
                case BYTE, SHORT, INT, LONG -> "0";
                case FLOAT, DOUBLE -> "0.0";
                case STRING, BYTE_ARRAY, INT_ARRAY, LONG_ARRAY, LIST, COMPOUND -> "";
            };
        }

        public static NbtType fromTag(Tag tag) {
            if (tag == null) {
                return COMPOUND;
            }
            return fromTagId(tag.getId());
        }

        public static NbtType fromTagId(byte id) {
            for (NbtType type : values()) {
                if (type.tagId == id) {
                    return type;
                }
            }
            return STRING;
        }

        /** 按当前数据类型解析用户输入文本为对应的 Minecraft NBT Tag;格式非法时抛出 IllegalArgumentException。 */
        public Tag parseValue(String raw) {
            String text = raw == null ? "" : raw;
            String trimmed = text.trim();
            return switch (this) {
                case BYTE -> {
                    if ("true".equalsIgnoreCase(trimmed)) {
                        yield ByteTag.valueOf((byte) 1);
                    }
                    if ("false".equalsIgnoreCase(trimmed)) {
                        yield ByteTag.valueOf((byte) 0);
                    }
                    yield ByteTag.valueOf(Byte.parseByte(stripSuffix(trimmed, 'b')));
                }
                case SHORT -> ShortTag.valueOf(Short.parseShort(stripSuffix(trimmed, 's')));
                case INT -> IntTag.valueOf(Integer.parseInt(trimmed));
                case LONG -> LongTag.valueOf(Long.parseLong(stripSuffix(trimmed, 'l')));
                case FLOAT -> {
                    float v = Float.parseFloat(stripSuffix(trimmed, 'f'));
                    if (!Float.isFinite(v)) {
                        throw new IllegalArgumentException("Non-finite float");
                    }
                    yield FloatTag.valueOf(v);
                }
                case DOUBLE -> {
                    double v = Double.parseDouble(stripSuffix(trimmed, 'd'));
                    if (!Double.isFinite(v)) {
                        throw new IllegalArgumentException("Non-finite double");
                    }
                    yield DoubleTag.valueOf(v);
                }
                case STRING -> StringTag.valueOf(text);
                case BYTE_ARRAY -> {
                    List<String> parts = splitArrayTokens(trimmed, 'B');
                    byte[] arr = new byte[parts.size()];
                    for (int i = 0; i < parts.size(); i++) {
                        arr[i] = Byte.parseByte(stripSuffix(parts.get(i), 'b'));
                    }
                    yield new ByteArrayTag(arr);
                }
                case INT_ARRAY -> {
                    List<String> parts = splitArrayTokens(trimmed, 'I');
                    int[] arr = new int[parts.size()];
                    for (int i = 0; i < parts.size(); i++) {
                        arr[i] = Integer.parseInt(parts.get(i));
                    }
                    yield new IntArrayTag(arr);
                }
                case LONG_ARRAY -> {
                    List<String> parts = splitArrayTokens(trimmed, 'L');
                    long[] arr = new long[parts.size()];
                    for (int i = 0; i < parts.size(); i++) {
                        arr[i] = Long.parseLong(stripSuffix(parts.get(i), 'l'));
                    }
                    yield new LongArrayTag(arr);
                }
                case LIST -> new ListTag();
                case COMPOUND -> new CompoundTag();
            };
        }

        private static String stripSuffix(String s, char suffix) {
            if (s.length() > 1) {
                char last = s.charAt(s.length() - 1);
                if (last == suffix || last == Character.toUpperCase(suffix)) {
                    return s.substring(0, s.length() - 1).trim();
                }
            }
            return s;
        }

        private static List<String> splitArrayTokens(String raw, char prefixChar) {
            String s = raw == null ? "" : raw.trim();
            if (s.startsWith("[") && s.endsWith("]") && s.length() >= 2) {
                s = s.substring(1, s.length() - 1).trim();
            }
            if (s.length() >= 2 && Character.toUpperCase(s.charAt(0)) == prefixChar && s.charAt(1) == ';') {
                s = s.substring(2).trim();
            }
            List<String> tokens = new ArrayList<>();
            if (s.isEmpty()) {
                return tokens;
            }
            for (String part : s.split("[,\\s]+")) {
                if (!part.isEmpty()) {
                    tokens.add(part);
                }
            }
            return tokens;
        }

        /** 将叶节点 Tag 转成输入框内可直接编辑的纯文本。 */
        public static String formatEditableValue(Tag tag) {
            if (tag == null) {
                return "";
            }
            if (tag instanceof ByteTag b) return String.valueOf(b.getAsByte());
            if (tag instanceof ShortTag s) return String.valueOf(s.getAsShort());
            if (tag instanceof IntTag i) return String.valueOf(i.getAsInt());
            if (tag instanceof LongTag l) return String.valueOf(l.getAsLong());
            if (tag instanceof FloatTag f) return trimFloat(f.getAsFloat());
            if (tag instanceof DoubleTag d) return trimDouble(d.getAsDouble());
            if (tag instanceof StringTag st) return st.getAsString();
            if (tag instanceof ByteArrayTag ba) {
                byte[] arr = ba.getAsByteArray();
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < arr.length; i++) {
                    if (i > 0) sb.append(", ");
                    sb.append(arr[i]);
                }
                return sb.toString();
            }
            if (tag instanceof IntArrayTag ia) {
                int[] arr = ia.getAsIntArray();
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < arr.length; i++) {
                    if (i > 0) sb.append(", ");
                    sb.append(arr[i]);
                }
                return sb.toString();
            }
            if (tag instanceof LongArrayTag la) {
                long[] arr = la.getAsLongArray();
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < arr.length; i++) {
                    if (i > 0) sb.append(", ");
                    sb.append(arr[i]);
                }
                return sb.toString();
            }
            return "";
        }

        /** 将叶节点 Tag 格式化为树行中展示的简洁值预览。 */
        public static String formatDisplayValue(Tag tag) {
            if (tag == null) {
                return "";
            }
            if (tag instanceof ByteTag b) return b.getAsByte() + "b";
            if (tag instanceof ShortTag s) return s.getAsShort() + "s";
            if (tag instanceof IntTag i) return String.valueOf(i.getAsInt());
            if (tag instanceof LongTag l) return l.getAsLong() + "L";
            if (tag instanceof FloatTag f) return trimFloat(f.getAsFloat()) + "f";
            if (tag instanceof DoubleTag d) return trimDouble(d.getAsDouble()) + "d";
            if (tag instanceof StringTag st) return "\"" + st.getAsString() + "\"";
            if (tag instanceof ByteArrayTag ba) {
                byte[] arr = ba.getAsByteArray();
                return formatArrayPreview("B; ", arr.length, i -> String.valueOf(arr[i]));
            }
            if (tag instanceof IntArrayTag ia) {
                int[] arr = ia.getAsIntArray();
                return formatArrayPreview("I; ", arr.length, i -> String.valueOf(arr[i]));
            }
            if (tag instanceof LongArrayTag la) {
                long[] arr = la.getAsLongArray();
                return formatArrayPreview("L; ", arr.length, i -> String.valueOf(arr[i]));
            }
            return tag.getAsString();
        }

        private static String formatArrayPreview(String prefix, int len, java.util.function.IntFunction<String> elem) {
            StringBuilder sb = new StringBuilder("[").append(prefix);
            int limit = Math.min(len, 6);
            for (int i = 0; i < limit; i++) {
                if (i > 0) sb.append(", ");
                sb.append(elem.apply(i));
            }
            if (len > limit) {
                sb.append(", ... (").append(len).append(")");
            }
            sb.append("]");
            return sb.toString();
        }

        private static String trimFloat(float v) {
            String s = Float.toString(v);
            return s.endsWith(".0") ? s : s;
        }

        private static String trimDouble(double v) {
            return Double.toString(v);
        }
    }

    public static final class Node {
        public Node parent;
        /** Compound 子节点的键名;根节点与 List 元素为 null */
        public String key;
        public NbtType type;
        /** 叶节点保存的 Tag 值;容器节点(COMPOUND / LIST)为 null,子项存于 children */
        public Tag value;
        public final List<Node> children = new ArrayList<>();
        public boolean expanded;

        public Node(Node parent, String key, NbtType type, Tag value) {
            this.parent = parent;
            this.key = key;
            this.type = type;
            this.value = type.isContainer() ? null : value;
            this.expanded = false;
        }

        public boolean isRoot() {
            return parent == null;
        }

        public boolean isContainer() {
            return type.isContainer();
        }

        public boolean isListElement() {
            return parent != null && parent.type == NbtType.LIST;
        }

        public int listIndex() {
            if (!isListElement()) {
                return -1;
            }
            return parent.children.indexOf(this);
        }

        public int depth() {
            int d = 0;
            Node cur = this.parent;
            while (cur != null) {
                d++;
                cur = cur.parent;
            }
            return d;
        }

        public String pathString() {
            if (isRoot()) {
                return "root";
            }
            String parentPath = parent.pathString();
            if (isListElement()) {
                return parentPath + "[" + listIndex() + "]";
            }
            return parentPath + "." + (key == null ? "" : key);
        }

        /** 若本节点是已有元素的 List,返回强制统一的元素数据类型;否则返回 null(可接受任意类型)。 */
        public NbtType requiredListElementType() {
            if (type == NbtType.LIST && !children.isEmpty()) {
                return children.get(0).type;
            }
            return null;
        }

        public boolean canAcceptChildType(NbtType childType) {
            if (childType == null) {
                return false;
            }
            if (type == NbtType.COMPOUND) {
                return true;
            }
            if (type == NbtType.LIST) {
                return children.isEmpty() || children.get(0).type == childType;
            }
            return false;
        }

        public boolean hasChildKey(String candidateKey, Node ignoreNode) {
            if (type != NbtType.COMPOUND || candidateKey == null) {
                return false;
            }
            for (Node child : children) {
                if (child != ignoreNode && candidateKey.equals(child.key)) {
                    return true;
                }
            }
            return false;
        }

        public String makeUniqueKey(String preferred) {
            String base = (preferred == null || preferred.isBlank()) ? "tag" : preferred.trim();
            if (!hasChildKey(base, null)) {
                return base;
            }
            int i = 1;
            while (hasChildKey(base + "_" + i, null)) {
                i++;
            }
            return base + "_" + i;
        }

        public void sortCompoundChildren() {
            if (type != NbtType.COMPOUND) {
                return;
            }
            children.sort(Comparator.comparing(
                    n -> n.key == null ? "" : n.key.toLowerCase(Locale.ROOT)));
        }

        public Node deepCopy() {
            Node copy = new Node(null, this.key, this.type, this.value == null ? null : this.value.copy());
            copy.expanded = this.expanded;
            for (Node ch : this.children) {
                Node childCopy = ch.deepCopy();
                childCopy.parent = copy;
                copy.children.add(childCopy);
            }
            return copy;
        }

        public Tag toMinecraftTag() {
            if (type == NbtType.COMPOUND) {
                CompoundTag compound = new CompoundTag();
                for (Node ch : children) {
                    if (ch.key != null) {
                        compound.put(ch.key, ch.toMinecraftTag());
                    }
                }
                return compound;
            }
            if (type == NbtType.LIST) {
                ListTag list = new ListTag();
                for (Node ch : children) {
                    list.add(ch.toMinecraftTag());
                }
                return list;
            }
            return value == null ? type.parseValue(type.defaultEditableText()) : value.copy();
        }

        public static Node fromMinecraftTag(Node parent, String key, Tag tag, int depth) {
            NbtType t = NbtType.fromTag(tag);
            if (tag instanceof CompoundTag compound) {
                Node node = new Node(parent, key, NbtType.COMPOUND, null);
                node.expanded = depth <= 1;
                List<String> keys = new ArrayList<>(compound.getAllKeys());
                keys.sort(Comparator.comparing(k -> k.toLowerCase(Locale.ROOT)));
                for (String k : keys) {
                    Tag childTag = compound.get(k);
                    if (childTag != null) {
                        node.children.add(fromMinecraftTag(node, k, childTag, depth + 1));
                    }
                }
                return node;
            }
            if (tag instanceof ListTag list) {
                Node node = new Node(parent, key, NbtType.LIST, null);
                node.expanded = depth <= 1 && list.size() <= 8;
                for (int i = 0; i < list.size(); i++) {
                    Tag elem = list.get(i);
                    node.children.add(fromMinecraftTag(node, null, elem, depth + 1));
                }
                return node;
            }
            return new Node(parent, key, t, tag == null ? null : tag.copy());
        }
    }

    private Node root;

    private NbtTreeModel(Node root) {
        this.root = root;
    }

    public static NbtTreeModel fromCompound(CompoundTag tag) {
        Node root = tag == null
                ? new Node(null, null, NbtType.COMPOUND, null)
                : Node.fromMinecraftTag(null, null, tag, 0);
        root.expanded = true;
        return new NbtTreeModel(root);
    }

    public Node root() {
        return root;
    }

    public void clear() {
        root.children.clear();
        root.expanded = true;
    }

    /** 将树转换回 CompoundTag;当根节点没有任何子标签时返回 null。 */
    public CompoundTag toCompoundTag() {
        if (root.children.isEmpty()) {
            return null;
        }
        return (CompoundTag) root.toMinecraftTag();
    }

    /** 按展开/收起状态扁平化出当前可见的节点列表(用于渲染与方向键导航)。 */
    public List<Node> visibleNodes() {
        List<Node> out = new ArrayList<>();
        collectVisible(root, out);
        return out;
    }

    private static void collectVisible(Node node, List<Node> out) {
        out.add(node);
        if (node.isContainer() && node.expanded) {
            for (Node ch : node.children) {
                collectVisible(ch, out);
            }
        }
    }

    public void expandAll() {
        setExpandedRecursive(root, true, true);
    }

    public void collapseAll() {
        setExpandedRecursive(root, false, false);
        root.expanded = true;
    }

    private static void setExpandedRecursive(Node node, boolean expanded, boolean includeSelf) {
        if (includeSelf && node.isContainer()) {
            node.expanded = expanded;
        }
        for (Node ch : node.children) {
            setExpandedRecursive(ch, expanded, true);
        }
    }

    /** 确定"新增标签"的目标容器:若选中容器则直接添加到其内部,否则添加到其父容器。 */
    public Node resolveAddTarget(Node selected) {
        if (selected == null) {
            return root;
        }
        if (selected.isContainer()) {
            return selected;
        }
        return selected.parent != null ? selected.parent : root;
    }

    public Node addChild(Node targetContainer, String key, NbtType type, Tag leafValue) {
        if (targetContainer == null || !targetContainer.isContainer()) {
            throw new IllegalArgumentException("Target is not a container");
        }
        if (!targetContainer.canAcceptChildType(type)) {
            throw new IllegalArgumentException("Incompatible list element type");
        }
        String finalKey = targetContainer.type == NbtType.COMPOUND ? key : null;
        if (targetContainer.type == NbtType.COMPOUND) {
            if (finalKey == null || finalKey.isEmpty()) {
                throw new IllegalArgumentException("Key cannot be empty");
            }
            if (targetContainer.hasChildKey(finalKey, null)) {
                throw new IllegalArgumentException("Duplicate key: " + finalKey);
            }
        }
        Node child = new Node(targetContainer, finalKey, type, type.isContainer() ? null : leafValue);
        if (type.isContainer()) {
            child.expanded = true;
        }
        targetContainer.children.add(child);
        if (targetContainer.type == NbtType.COMPOUND) {
            targetContainer.sortCompoundChildren();
        }
        targetContainer.expanded = true;
        return child;
    }

    public void updateNode(Node node, String newKey, NbtType newType, Tag newLeafValue) {
        if (node == null || node.isRoot()) {
            return;
        }
        Node parent = node.parent;
        if (parent.type == NbtType.COMPOUND) {
            if (newKey == null || newKey.isEmpty()) {
                throw new IllegalArgumentException("Key cannot be empty");
            }
            if (parent.hasChildKey(newKey, node)) {
                throw new IllegalArgumentException("Duplicate key: " + newKey);
            }
            node.key = newKey;
        } else if (parent.type == NbtType.LIST && parent.children.size() > 1) {
            NbtType required = parent.children.get(0) == node ? parent.children.get(1).type : parent.children.get(0).type;
            if (required != newType) {
                throw new IllegalArgumentException("Incompatible list element type");
            }
        }
        boolean typeChanged = node.type != newType;
        node.type = newType;
        if (newType.isContainer()) {
            node.value = null;
            if (typeChanged) {
                node.children.clear();
                node.expanded = true;
            }
        } else {
            node.children.clear();
            node.expanded = false;
            node.value = newLeafValue;
        }
        if (parent.type == NbtType.COMPOUND) {
            parent.sortCompoundChildren();
        }
    }

    /** 删除指定节点(不可删除根节点),返回推荐的新选中节点。 */
    public Node deleteNode(Node node) {
        if (node == null || node.isRoot()) {
            return root;
        }
        Node parent = node.parent;
        int idx = parent.children.indexOf(node);
        if (idx < 0) {
            return parent;
        }
        parent.children.remove(idx);
        if (!parent.children.isEmpty()) {
            return parent.children.get(Math.min(idx, parent.children.size() - 1));
        }
        return parent;
    }

    /** 在 List 容器内上下移动指定元素顺序。 */
    public boolean moveListElement(Node node, int delta) {
        if (node == null || !node.isListElement() || delta == 0) {
            return false;
        }
        List<Node> siblings = node.parent.children;
        int idx = siblings.indexOf(node);
        int target = idx + delta;
        if (idx < 0 || target < 0 || target >= siblings.size()) {
            return false;
        }
        siblings.remove(idx);
        siblings.add(target, node);
        return true;
    }

    /** 粘贴剪贴板节点到当前选中目标容器,自动处理重名键或列表元素类型校验。 */
    public Node pasteInto(Node selected, Node clipboard) {
        if (clipboard == null) {
            return null;
        }
        Node target = resolveAddTarget(selected);
        if (!target.canAcceptChildType(clipboard.type)) {
            return null;
        }
        Node copy = clipboard.deepCopy();
        copy.parent = target;
        if (target.type == NbtType.COMPOUND) {
            copy.key = target.makeUniqueKey(copy.key);
            target.children.add(copy);
            target.sortCompoundChildren();
        } else {
            copy.key = null;
            target.children.add(copy);
        }
        target.expanded = true;
        return copy;
    }
}
