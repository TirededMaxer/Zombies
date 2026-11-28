import com.google.gson.*;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.NativeMobTypeAliases;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import net.minecraft.server.v1_8_R3.*;

/** Body fixtures use the same native subclasses and age settings as production. */
final class PrisonMotionBodies implements AutoCloseable {
  final List<JsonObject> cases = new ArrayList<>();
  private final Map<String, Class<? extends Entity>> types = new LinkedHashMap<>();
  private final NativeMobTypeAliases aliases;

  @SuppressWarnings("unchecked")
  PrisonMotionBodies() throws Exception {
    Path input = Paths.get("motion-bodies.json");
    JsonArray requested;
    if (Files.exists(input)) {
      requested = new JsonParser().parse(new String(Files.readAllBytes(input), StandardCharsets.UTF_8)).getAsJsonArray();
    } else {
      requested = new JsonArray();
      JsonObject adult = new JsonObject();
      adult.addProperty("entity_type_1_8", "ZOMBIE");
      adult.addProperty("baby", false);
      requested.add(adult);
    }
    Map<Class<? extends Entity>, Class<? extends Entity>> mappings = new LinkedHashMap<>();
    for (JsonElement element : requested) {
      JsonObject body = element.getAsJsonObject();
      String kind = body.get("entity_type_1_8").getAsString();
      String suffix;
      Class<? extends Entity> vanilla;
      switch (kind) {
        case "ZOMBIE": suffix = "Zombie"; vanilla = EntityZombie.class; break;
        case "PIG_ZOMBIE": suffix = "Pig"; vanilla = EntityPigZombie.class; break;
        case "WOLF": suffix = "Wolf"; vanilla = EntityWolf.class; break;
        case "SKELETON": suffix = "Skeleton"; vanilla = EntitySkeleton.class; break;
        case "BLAZE": suffix = "Blaze"; vanilla = EntityBlaze.class; break;
        default: throw new IllegalArgumentException("Unsupported motion fixture " + kind);
      }
      Class<? extends Entity> type = (Class<? extends Entity>) Class.forName(
          "io.github.tirededmaxer.zombies.platform.v1_8_R3.NativeMobPlatform$" + suffix);
      types.put(kind, type);
      mappings.put(type, vanilla);
      cases.add(body);
    }
    aliases = new NativeMobTypeAliases(mappings);
  }

  EntityInsentient create(World world, JsonObject test) throws Exception {
    Class<? extends Entity> type = types.get(test.get("entity_type_1_8").getAsString());
    boolean skeleton = type.getSimpleName().equals("Skeleton");
    java.lang.reflect.Constructor<?> constructor = skeleton
        ? type.getDeclaredConstructor(World.class, boolean.class)
        : type.getDeclaredConstructor(World.class);
    constructor.setAccessible(true);
    EntityInsentient entity = (EntityInsentient) (skeleton
        ? constructor.newInstance(world, false) : constructor.newInstance(world));
    boolean baby = test.get("baby").getAsBoolean();
    if (entity instanceof EntityZombie) ((EntityZombie) entity).setBaby(baby);
    if (entity instanceof EntityAgeable) ((EntityAgeable) entity).setAgeRaw(baby ? -24000 : 0);
    if (entity instanceof EntitySkeleton) ((EntitySkeleton) entity).setSkeletonType(0);
    return entity;
  }

  public void close() { aliases.close(); }
}
