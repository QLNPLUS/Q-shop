package com.qshop.client.presentation;

import java.lang.reflect.Field;
import java.util.IdentityHashMap;
import java.util.List;
import net.minecraft.world.inventory.Slot;

/**
 * Local client slot-coordinate binding only. It never reads item stacks, IDs,
 * player/server data, or menu packet APIs; it cannot create/reorder slots.
 * The opaque capture token is thread-owned and tied to the original identities.
 */
public final class ShopNativeSlots {
    private ShopNativeSlots() {}
    private record Access(Field x, Field y) {}
    private static final Access ACCESS = resolve();
    private static final class Binding {
        final Thread owner = Thread.currentThread();
        final Slot[] slots;
        final int[] original;
        int[] expected;
        Binding(Slot[] slots, int[] original) {this.slots=slots;this.original=original;this.expected=original.clone();}
    }
    private static Access resolve() {
        try {
            return new Access(field("x","f_40220_"),field("y","f_40221_"));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return null;
        }
    }
    private static Field field(String official,String forgeSrg) throws ReflectiveOperationException {
        Field f;
        try {f=Slot.class.getDeclaredField(official);}
        catch (NoSuchFieldException e) {f=Slot.class.getDeclaredField(forgeSrg);}
        if(f.getType()!=int.class || java.lang.reflect.Modifier.isStatic(f.getModifiers()) || !f.trySetAccessible())
            throw new IllegalAccessException("Unsupported Slot coordinate");
        return f;
    }
    private static Binding owned(Object token) {
        return token instanceof Binding b && b.owner==Thread.currentThread()? b:null;
    }
    private static boolean same(Binding b, List<?> list) {
        if(list==null || list.size()!=b.slots.length)return false;
        for(int i=0;i<b.slots.length;i++)if(list.get(i)!=b.slots[i])return false;
        return true;
    }
    private static boolean read(Binding b,int[] xy) {
        for(int i=0;i<b.slots.length;i++){
            Slot slot=b.slots[i];
            // Verify what native rendering and hit testing actually read; relying
            // on a reflection-only value would not prove those reads agree.
            if(slot.x!=xy[2*i] || slot.y!=xy[2*i+1])return false;
        }
        return true;
    }
    private static boolean write(Binding b,int[] xy) {
        try {
            for(int i=0;i<b.slots.length;i++) {
                Slot slot=b.slots[i];
                ACCESS.x.setInt(slot,xy[2*i]);ACCESS.y.setInt(slot,xy[2*i+1]);
                if(ACCESS.x.getInt(slot)!=xy[2*i] || ACCESS.y.getInt(slot)!=xy[2*i+1])return false;
            }
            return read(b,xy);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return false;
        }
    }

    public static Object capture(List<?> slots) {
        if(ACCESS==null || slots==null || slots.isEmpty() || slots.size()>256)return null;
        var unique=new IdentityHashMap<Slot,Boolean>();
        var refs=new Slot[slots.size()];var xy=new int[refs.length*2];
        for(int i=0;i<refs.length;i++) {
            if(!(slots.get(i) instanceof Slot slot) || unique.put(slot,Boolean.TRUE)!=null)return null;
            refs[i]=slot;xy[i*2]=slot.x;xy[i*2+1]=slot.y;
        }
        var b=new Binding(refs,xy);
        // Prove the runtime's reflection contract before changing any geometry:
        // writing the same value does not mutate the menu or its position.
        return write(b,xy) && same(b,slots)?b:null;
    }

    public static boolean matches(Object token,List<?> slots) {
        var b=owned(token);
        return b!=null && same(b,slots) && read(b,b.expected);
    }

    public static boolean apply(Object token,List<?> slots,int[] coordinates) {
        var b=owned(token);
        if(b==null || !same(b,slots) || !read(b,b.expected) || !valid(coordinates,b.slots.length))return false;
        int[] target=coordinates.clone();
        if(java.util.Arrays.equals(target,b.expected))return true;
        if(write(b,target) && same(b,slots)){b.expected=target;return true;}
        // A failed write is never treated as a successful layout. The caller
        // invokes restore and closes the screen if restoration isn't provable.
        write(b,b.expected);
        return false;
    }
    private static boolean valid(int[] xy,int count) {
        if(xy==null || xy.length!=count*2)return false;
        for(int i=0;i<count;i++) {
            int x=xy[i*2],y=xy[i*2+1];
            if(x<0||y<0||x>8192||y>8192)return false;
            for(int j=0;j<i;j++) {
                // Vanilla isHovering has the 1-unit slot margin on each side.
                // A native slot pitch of 18 guarantees exactly disjoint hits.
                if(Math.abs(x-xy[2*j])<18 && Math.abs(y-xy[2*j+1])<18)return false;
            }
        }
        return true;
    }

    public static boolean restore(Object token,List<?> slots) {
        var b=owned(token);
        if(b==null)return false;
        // Restore our captured objects even if the menu list has changed; the
        // result is false unless the original list identities are still valid.
        if(!write(b,b.original))return false;
        b.expected=b.original.clone();
        return same(b,slots) && read(b,b.original);
    }
}
