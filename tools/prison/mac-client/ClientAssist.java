package org.codex.prisonassist;
import com.google.gson.*;
import java.io.File;
import java.lang.instrument.Instrumentation;
import java.nio.file.*;
import java.util.concurrent.*;

/** Isolated screenshot/input helper recovered from the previously authorized macOS client. */
public final class ClientAssist {
  private static final Gson G=new Gson();private static Path root;private static String last="";
  public static void premain(String path,Instrumentation ignored)throws Exception{
    root=Paths.get(path).toRealPath();
    if(!root.endsWith(Paths.get("build/prison/mac-client-1.8.9/control")))throw new SecurityException("Foreign client control directory");
    Thread worker=new Thread(()->loop(),"prison-isolated-client-assist");worker.setDaemon(true);worker.start();
  }
  private static void loop(){while(true){try{
    Path request=root.resolve("request.json");
    if(Files.exists(request)){
      JsonObject q=G.fromJson(new String(Files.readAllBytes(request),"UTF-8"),JsonObject.class);String id=q.get("id").getAsString();
      if(!id.equals(last)){last=id;JsonObject response=new JsonObject();response.addProperty("id",id);
        try{Class<?> mc=Class.forName("ave");Object game=mc.getMethod("A").invoke(null);
          Future<?> future=(Future<?>)mc.getMethod("a",Callable.class).invoke(game,(Callable<JsonObject>)()->execute(mc,game,q));
          response.add("result",G.toJsonTree(future.get(15,TimeUnit.SECONDS)));
        }catch(Throwable failure){response.addProperty("error",failure.toString());}
        Path temp=root.resolve("response.tmp");Files.write(temp,G.toJson(response).getBytes("UTF-8"));Files.move(temp,root.resolve("response.json"),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
      }
    }
    Thread.sleep(50);
  }catch(Throwable failure){try{Thread.sleep(200);}catch(InterruptedException stop){return;}}}}
  private static JsonObject execute(Class<?> mc,Object game,JsonObject q)throws Exception{
    String action=q.get("action").getAsString();Object player=mc.getField("h").get(game),gui=mc.getField("m").get(game);
    JsonObject out=new JsonObject();out.addProperty("action",action);
    if(action.equals("connect")){
      int port=q.get("port").getAsInt();if(port<1024||port>65535)throw new IllegalArgumentException("Port");
      Class<?> screen=Class.forName("axu"),menu=Class.forName("aya"),connecting=Class.forName("awz");
      Object panel=connecting.getConstructor(screen,mc,String.class,int.class).newInstance(menu.newInstance(),game,"127.0.0.1",port);mc.getMethod("a",screen).invoke(game,panel);
    }
    if(action.equals("chat"))player.getClass().getMethod("e",String.class).invoke(player,q.get("text").getAsString());
    if(action.equals("use")||action.equals("attack")){java.lang.reflect.Method method=mc.getDeclaredMethod(action.equals("use")?"ax":"aw");method.setAccessible(true);method.invoke(game);}
    if(action.equals("slot")){int slot=q.get("slot").getAsInt();if(slot<0||slot>8)throw new IllegalArgumentException("Slot");Object inventory=player.getClass().getField("bi").get(player);inventory.getClass().getField("c").setInt(inventory,slot);}
    if(action.equals("walk")){
      int duration=q.get("duration_ms").getAsInt(),key=q.get("key_code").getAsInt();
      if(duration<1||duration>2000||!(key==17||key==30||key==31||key==32||key==57))throw new IllegalArgumentException("Movement input");
      Class<?> binding=Class.forName("avb");binding.getMethod("a",int.class,boolean.class).invoke(null,key,true);
      Thread release=new Thread(()->{try{Thread.sleep(duration);mc.getMethod("a",Callable.class).invoke(game,(Callable<Object>)()->{binding.getMethod("a",int.class,boolean.class).invoke(null,key,false);return null;});}catch(Exception failure){failure.printStackTrace();}},"prison-release-movement-key");release.setDaemon(true);release.start();
    }
    if(action.equals("gui_click")){if(gui==null)throw new IllegalStateException("No GUI");java.lang.reflect.Method method=Class.forName("axu").getDeclaredMethod("a",int.class,int.class,int.class);method.setAccessible(true);method.invoke(gui,q.get("x").getAsInt(),q.get("y").getAsInt(),q.has("button")?q.get("button").getAsInt():0);}
    if(action.equals("inventory")){Object panel=Class.forName("azc").getConstructor(Class.forName("wn")).newInstance(player);mc.getMethod("a",Class.forName("axu")).invoke(game,panel);}
    if(action.equals("close"))mc.getMethod("a",Class.forName("axu")).invoke(game,new Object[]{null});
    if(action.equals("look")){Class<?> entity=Class.forName("pk");entity.getField("y").setFloat(player,q.get("yaw").getAsFloat());entity.getField("z").setFloat(player,q.get("pitch").getAsFloat());}
    if(action.equals("hover")){if(gui==null)throw new IllegalStateException("No GUI");Class.forName("bfw").getMethod("a",boolean.class).invoke(mc.getMethod("b").invoke(game),true);gui.getClass().getMethod("a",int.class,int.class,float.class).invoke(gui,q.get("x").getAsInt(),q.get("y").getAsInt(),0f);}
    if(action.equals("screenshot")||action.equals("hover")){
      int width=mc.getField("d").getInt(game),height=mc.getField("e").getInt(game);Object framebuffer=mc.getMethod("b").invoke(game);File gameDirectory=(File)mc.getField("v").get(game);
      String name="assist-"+q.get("id").getAsString()+".png";if(!name.matches("assist-[a-zA-Z0-9_-]+\\.png"))throw new IllegalArgumentException("Screenshot name");
      Object message=Class.forName("avj").getMethod("a",File.class,String.class,int.class,int.class,Class.forName("bfw")).invoke(null,gameDirectory,name,width,height,framebuffer);
      out.addProperty("file",new File(new File(gameDirectory,"screenshots"),name).getAbsolutePath());out.addProperty("message",String.valueOf(message));
    }
    gui=mc.getField("m").get(game);out.addProperty("gui",gui==null?null:gui.getClass().getName());
    out.addProperty("width",mc.getField("d").getInt(game));out.addProperty("height",mc.getField("e").getInt(game));
    if(gui!=null){out.addProperty("guiWidth",Class.forName("axu").getField("l").getInt(gui));out.addProperty("guiHeight",Class.forName("axu").getField("m").getInt(gui));}
    if(player!=null)for(String field:new String[]{"s","t","u","y","z"})out.addProperty(field,((Number)Class.forName("pk").getField(field).get(player)).doubleValue());
    return out;
  }
}
