import io.github.tirededmaxer.zombies.persistence.AtomicJsonStore;
import io.github.tirededmaxer.zombies.internal.gson.JsonObject;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Offline fixture initialization through the actual durable preference writer, before login. */
public final class PrisonPreferenceFixture {
  public static void main(String[] args)throws Exception{
    UUID id=UUID.nameUUIDFromBytes("OfflinePlayer:PrisonProbeB".getBytes(StandardCharsets.UTF_8));
    Path file=Paths.get(args[0]).resolve(id+".json");Files.createDirectories(file.getParent());
    JsonObject value=new JsonObject();value.addProperty("schemaVersion",1);value.addProperty("uuid",id.toString());value.addProperty("language","zh_cn");
    new AtomicJsonStore(file,"player_preferences").write(value);
  }
}
