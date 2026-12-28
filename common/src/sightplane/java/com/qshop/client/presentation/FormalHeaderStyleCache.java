package com.qshop.client.presentation;

import java.lang.invoke.MethodHandle;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/** Optional V2 formal style, resolved once for the actual density and shared
 * physical font profile. Logical zoom does not modify physical style tokens. */
final class FormalHeaderStyleCache {
    private final MethodHandle spacing,forRole;
    private final Object section;
    private final Map<Object,Object> styles=new HashMap<>();
    private Object font;

    FormalHeaderStyleCache(MethodHandle spacing,MethodHandle forRole,Object section){
        this.spacing=Objects.requireNonNull(spacing);
        this.forRole=Objects.requireNonNull(forRole);
        this.section=Objects.requireNonNull(section);
    }
    Object style(Object density,Object fontPreference) throws Throwable {
        Objects.requireNonNull(density);Objects.requireNonNull(fontPreference);
        if(!Objects.equals(font,fontPreference)){styles.clear();font=fontPreference;}
        Object style=styles.get(density);
        if(style==null){
            style=Objects.requireNonNull(forRole.invoke(section,spacing.invoke(density),fontPreference));
            styles.put(density,style);
        }
        return style;
    }
    void clear(){styles.clear();font=null;}
}
