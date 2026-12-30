package qa;

import com.google.gson.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.*;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.GuiMessage;

public class QShopPilotObserver implements ClientModInitializer {
    private static final Path REQUEST=Path.of("pilot-request.json"), REPLY=Path.of("pilot-reply.json");
    private static final Gson GSON=new Gson();
    private String last="";
    public void onInitializeClient() { ClientTickEvents.END_CLIENT_TICK.register(this::tick); }
    private static Object field(Object o,String s)throws Exception {var f=o.getClass().getDeclaredField(s);f.setAccessible(true);return f.get(o);}
    private static Object method(Object o,String s)throws Exception {var m=o.getClass().getDeclaredMethod(s);m.setAccessible(true);return m.invoke(o);}
    private void tick(Minecraft mc) {
        if(mc.player==null || !Files.isRegularFile(REQUEST))return;
        JsonObject response=new JsonObject();
        try {
            var r=JsonParser.parseString(Files.readString(REQUEST)).getAsJsonObject();
            String id=r.get("id").getAsString();
            if(id.equals(last))return;
            last=id; response.addProperty("id",id);
            switch(r.get("op").getAsString()) {
                case "click" -> {if(mc.screen==null)throw new IllegalStateException("No screen");double x=r.get("x").getAsDouble(),y=r.get("y").getAsDouble();mc.screen.mouseClicked(x,y,0);mc.screen.mouseReleased(x,y,0);}
                case "close" -> mc.setScreen(null);
                case "playercmd" -> mc.player.connection.sendCommand(r.get("command").getAsString());
                case "inspect" -> {}
                default -> throw new IllegalArgumentException("Unknown operation");
            }
            response.add("state",state(mc));
        }catch(Exception e){if(response.has("id"))response.addProperty("error",e.toString());else return;}
        try {Path tmp=Path.of("pilot-reply.new");Files.writeString(tmp,GSON.toJson(response));Files.move(tmp,REPLY,StandardCopyOption.REPLACE_EXISTING);}catch(Exception ignored){}
    }
    private static JsonObject state(Minecraft mc)throws Exception {
        var out=new JsonObject();Screen s=mc.screen;
        out.addProperty("screen",s==null?"":s.getClass().getName());
        out.addProperty("frameWidth",mc.getWindow().getWidth());out.addProperty("frameHeight",mc.getWindow().getHeight());
        if(s!=null && s.getClass().getName().equals("com.qshop.client.ShopScreen")){
            out.addProperty("width",s.width);out.addProperty("height",s.height);
            out.addProperty("gridX",((Number)method(s,"gridX")).intValue());
            out.addProperty("gridY",((Number)method(s,"gridY")).intValue());
            out.addProperty("cellH",((Number)field(s,"cellH")).intValue());
            out.addProperty("scale",((Number)Class.forName("com.qshop.client.QShopScreenInput").getMethod("renderScale").invoke(null)).doubleValue());
            var w=field(s,"tradeConfirmButton");
            if(w instanceof AbstractWidget b){var z=new JsonObject();z.addProperty("x",b.getX());z.addProperty("y",b.getY());z.addProperty("w",b.getWidth());z.addProperty("h",b.getHeight());z.addProperty("active",b.active);out.add("confirm",z);}
        }
        var chat=new JsonArray();
        for(var f:ChatComponent.class.getDeclaredFields()){
            if(!List.class.isAssignableFrom(f.getType()))continue;
            f.setAccessible(true);var data=f.get(mc.gui.getChat());
            if(data instanceof List<?> rows)for(var x:rows)if(x instanceof GuiMessage m)chat.add(m.content().getString());
        }
        out.add("chat",chat);
        var bubbles=new JsonArray();out.add("bubbles",bubbles);
        try{
            var overlay=Class.forName("com.bubbleanyway.client.BubbleOverlay");
            out.addProperty("bubblePresent",true);
            for(String name:List.of("ACTIVE","PENDING")){
                var f=overlay.getDeclaredField(name);f.setAccessible(true);
                for(var x:(Iterable<?>)f.get(null)){
                    var spec=field(x,"spec");var row=new JsonObject();
                    row.addProperty("id",spec.getClass().getMethod("id").invoke(spec).toString());
                    row.addProperty("text",spec.getClass().getMethod("text").invoke(spec).toString());bubbles.add(row);
                }
            }
        }catch(ClassNotFoundException e){out.addProperty("bubblePresent",false);}
        return out;
    }
}
