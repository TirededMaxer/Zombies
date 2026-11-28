package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.github.tirededmaxer.zombies.core.*;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.util.*;
import java.util.function.IntSupplier;
import net.minecraft.server.v1_8_R3.*;

/**
 * One viewer epoch's acknowledged living entities and private sidebar. Corpses/beds extend this
 * owner.
 */
public final class LegacyViewerResources {
  public interface Port {
    boolean current(ClientChunkTracker.Ticket ticket);

    /** False retains the identical packet as pending. Never acknowledge merely entering a queue. */
    boolean send(ClientChunkTracker.Ticket ticket, Packet<?> packet);

    void cancelTasks(ClientChunkTracker.Ticket ticket, Key key);

    /** Exact old offer outcome; an adapter without receipt evidence must keep it pending. */
    default LegacyCorpseProjection.Delivery oldDelivery(
        ClientChunkTracker.Ticket source, Packet<?> packet) {
      return LegacyCorpseProjection.Delivery.PENDING;
    }
  }

  public enum Departure {
    DISCONNECT,
    WORLD_CHANGE
  }

  public interface CorpseAccess {
    /** Current membership/down generation/world and exact <=48 spherical viewer range. */
    boolean eligible(ClientChunkTracker.Ticket ticket, LegacyCorpseView view);

    boolean hide(ClientChunkTracker.Ticket ticket, UUID player);

    /** Release this projection's hide lease; other DEAD/spectator owners may retain theirs. */
    boolean reveal(
        ClientChunkTracker.Ticket leaseOwner, ClientChunkTracker.Ticket current, UUID player);

    LegacyCorpseProjection.Delivery oldDelivery(ClientChunkTracker.Ticket source, Packet<?> packet);
  }

  public static final class Key {
    public final UUID owner;
    public final long generation;
    public final String role;

    public Key(UUID owner, long generation, String role) {
      this.owner = Objects.requireNonNull(owner);
      Checks.require(generation >= 0 && role != null && !role.isEmpty(), "Invalid virtual key");
      this.generation = generation;
      this.role = role;
    }

    @Override
    public boolean equals(Object value) {
      if (!(value instanceof Key)) return false;
      Key key = (Key) value;
      return owner.equals(key.owner) && generation == key.generation && role.equals(key.role);
    }

    @Override
    public int hashCode() {
      return Objects.hash(owner, generation, role);
    }
  }

  private interface EntityView {
    Vec3 at();

    String interaction();

    Object type();

    List<Packet<?>> plan(int id, EntityView previous);

    boolean same(EntityView other);
  }

  /** Immutable semantic view; all five equipment slots are explicit, including null clears. */
  public static final class LivingView implements EntityView {
    public final Vec3 at;
    private final LegacyPacketFactory.Role role;
    private final double yaw, pitch, headYaw;
    private final LegacyPacketFactory.Metadata metadata;
    private final List<ItemStack> equipment;
    private final String interaction;
    private final byte[] identity;
    private final byte[] metadataIdentity;
    private final byte[][] equipmentIdentity = new byte[5][];

    public LivingView(
        LegacyPacketFactory.Role role,
        Vec3 at,
        double yaw,
        double pitch,
        double headYaw,
        LegacyPacketFactory.Metadata metadata,
        List<ItemStack> equipment,
        String interaction) {
      this.role = Objects.requireNonNull(role);
      this.at = Objects.requireNonNull(at);
      this.yaw = yaw;
      this.pitch = pitch;
      this.headYaw = headYaw;
      this.metadata = Objects.requireNonNull(metadata);
      this.interaction = interaction;
      Checks.require(
          equipment != null && equipment.size() == 5, "Five native equipment slots required");
      List<ItemStack> copy = new ArrayList<>();
      for (ItemStack item : equipment) copy.add(item == null ? null : item.cloneItemStack());
      this.equipment = Collections.unmodifiableList(copy);
      metadataIdentity =
          encoded(Collections.singletonList(LegacyPacketFactory.metadata(0, metadata)));
      for (int slot = 0; slot < 5; slot++)
        equipmentIdentity[slot] =
            encoded(
                Collections.singletonList(
                    LegacyPacketFactory.equipment(0, slot, this.equipment.get(slot))));
      identity =
          encoded(plan(0, null)); // Validate role, pose and actual native wire before publishing.
    }

    public Vec3 at() {
      return at;
    }

    public String interaction() {
      return interaction;
    }

    public Object type() {
      return role;
    }

    public List<Packet<?>> plan(int id, EntityView before) {
      Checks.require(before == null || before instanceof LivingView, "Changed living view type");
      LivingView previous = (LivingView) before;
      List<Packet<?>> packets = new ArrayList<>();
      if (previous == null)
        packets.add(
            LegacyPacketFactory.living(
                id, role, at, yaw, pitch, headYaw, new Vec3(0, 0, 0), metadata));
      else {
        if (!Arrays.equals(metadataIdentity, previous.metadataIdentity))
          packets.add(LegacyPacketFactory.metadata(id, metadata));
        if (!at.equals(previous.at)
            || LegacyPacketFactory.angle(yaw) != LegacyPacketFactory.angle(previous.yaw)
            || LegacyPacketFactory.angle(pitch) != LegacyPacketFactory.angle(previous.pitch))
          packets.add(LegacyPacketFactory.teleport(id, at, yaw, pitch, false));
        if (LegacyPacketFactory.angle(headYaw) != LegacyPacketFactory.angle(previous.headYaw))
          packets.add(LegacyPacketFactory.headRotation(id, headYaw));
      }
      for (int slot = 0; slot < 5; slot++)
        if (previous == null
            || !Arrays.equals(equipmentIdentity[slot], previous.equipmentIdentity[slot]))
          packets.add(LegacyPacketFactory.equipment(id, slot, equipment.get(slot)));
      return Collections.unmodifiableList(packets);
    }

    private static byte[] encoded(List<Packet<?>> packets) {
      PacketDataSerializer data = new PacketDataSerializer(Unpooled.buffer());
      try {
        for (Packet<?> packet : packets) packet.b(data);
        byte[] result = new byte[data.readableBytes()];
        data.readBytes(result);
        return result;
      } catch (IOException e) {
        throw new IllegalStateException("Invalid native living payload", e);
      } finally {
        data.release();
      }
    }

    public boolean same(EntityView view) {
      if (!(view instanceof LivingView)) return false;
      LivingView other = (LivingView) view;
      return at.equals(other.at)
          && Objects.equals(interaction, other.interaction)
          && Arrays.equals(identity, other.identity);
    }
  }

  /** A finite simulated enemy shot, displayed with the native client object model. */
  public static final class ProjectileView implements EntityView {
    public final Vec3 at;
    private final LegacyPacketFactory.ProjectileType type;
    private final Vec3 velocity;
    private final double yaw, pitch;
    private final ItemStack item;
    private final byte[] identity;

    public ProjectileView(LegacyPacketFactory.ProjectileType type, Vec3 at, Vec3 velocity) {
      this(type,at,velocity,null);
    }
    public ProjectileView(LegacyPacketFactory.ProjectileType type, Vec3 at, Vec3 velocity,ItemStack item) {
      this.type = Objects.requireNonNull(type);
      Checks.require((type==LegacyPacketFactory.ProjectileType.ITEM)==(item!=null),"Projectile item/type mismatch");
      this.item=item==null?null:item.cloneItemStack();
      this.at = Objects.requireNonNull(at);
      this.velocity = Objects.requireNonNull(velocity);
      yaw = Math.toDegrees(Math.atan2(velocity.x, velocity.z));
      pitch =
          Math.toDegrees(
              Math.atan2(velocity.y, Math.sqrt(velocity.x * velocity.x + velocity.z * velocity.z)));
      identity = LivingView.encoded(plan(0, null));
    }

    public Vec3 at() {
      return at;
    }

    public String interaction() {
      return null;
    }

    public Object type() {
      return type;
    }

    public List<Packet<?>> plan(int id, EntityView previous) {
      Checks.require(
          previous == null || previous instanceof ProjectileView, "Changed projectile view type");
      List<Packet<?>> packets=new ArrayList<>();
      if(previous==null)packets.add(LegacyPacketFactory.projectile(id,type,at,yaw,pitch,velocity));
      else packets.add(LegacyPacketFactory.teleport(id,at,yaw,pitch,false));
      if(item!=null && (previous==null || !ItemStack.matches(item,((ProjectileView)previous).item)))packets.add(LegacyPacketFactory.itemMetadata(id,item));
      packets.add(LegacyPacketFactory.motion(id,velocity));return Collections.unmodifiableList(packets);
    }

    public boolean same(EntityView other) {
      return other instanceof ProjectileView
          && Arrays.equals(identity, ((ProjectileView) other).identity);
    }
  }

  private static final class Entry {
    final Key key;
    final int id;
    long desiredRevision, stagedRevision, committedRevision = -1;
    EntityView desired, committed, staged;
    List<Packet<?>> pending;
    int cursor;
    boolean spawned, retiring, tasksCancelled;

    Entry(Key key, int id, long revision, EntityView desired) {
      this.key = key;
      this.id = id;
      this.desiredRevision = revision;
      this.desired = desired;
    }
  }

  private final Thread owner = Thread.currentThread();
  private final ClientChunkTracker.Ticket ticket;
  private final ClientChunkTracker chunks;
  private final Port port;
  private final IntSupplier ids;
  private final LegacySidebar sidebar;
  private final String namespace;
  private final Map<Key, Entry> entities = new LinkedHashMap<>();
  private final Map<Key, Long> generations = new HashMap<>(), revisions = new HashMap<>();
  private final Map<Key, EntityView> views = new HashMap<>();
  private final Set<Integer> reserved = new HashSet<>();
  private boolean closing, closed, busy, detachedSidebar;
  private VirtualBlockOverlay beds;
  private CorpseAccess corpseAccess;
  private final Map<Key, LegacyCorpseProjection> corpses = new LinkedHashMap<>();
  private final Map<UUID, Long> corpseGenerations = new HashMap<>();
  private final Map<UUID, LegacyCorpseView> corpseCaptures = new HashMap<>();
  private long serviceTick;

  public LegacyViewerResources(
      ClientChunkTracker.Ticket ticket, ClientChunkTracker chunks, Port port, String namespace) {
    this(ticket, chunks, port, namespace, new LegacyEntityIdAllocator()::reserve);
  }

  public LegacyViewerResources(
      ClientChunkTracker.Ticket ticket,
      ClientChunkTracker chunks,
      Port port,
      String namespace,
      IntSupplier ids) {
    this.ticket = Objects.requireNonNull(ticket);
    this.chunks = Objects.requireNonNull(chunks);
    this.port = Objects.requireNonNull(port);
    this.ids = Objects.requireNonNull(ids);
    sidebar = new LegacySidebar(namespace, packet -> available() && port.send(ticket, packet));
    this.namespace = namespace;
    chunks.reserveNamespace(ticket, namespace, this);
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner && !busy, "Viewer resource thread/reentrancy");
  }

  private boolean available() {
    return !closed && chunks.current(ticket) && port.current(ticket);
  }

  public void attachBeds(VirtualBlockOverlay overlay) {
    primary();
    Checks.require(
        !closing && !closed && overlay.scope() == ticket && (beds == null || beds == overlay),
        "Invalid bed overlay binding");
    beds = overlay;
  }

  public void attachCorpseAccess(CorpseAccess access) {
    primary();
    Checks.require(
        !closing && !closed && beds != null && (corpseAccess == null || corpseAccess == access),
        "Invalid corpse capability");
    corpseAccess = Objects.requireNonNull(access);
  }

  private void serviceTime(long tick) {
    Checks.require(tick >= serviceTick, "Old presentation service tick");
    serviceTick = tick;
  }

  public boolean corpse(Key key, LegacyCorpseView view, long tick) {
    primary();
    serviceTime(tick);
    Objects.requireNonNull(view);
    Checks.require(
        key.owner.equals(view.player)
            && key.generation == view.downGeneration
            && key.role.equals("corpse"),
        "Corpse key/capture mismatch");
    Checks.require(corpseAccess != null && beds != null, "Corpse capability unavailable");
    if (closing || !available()) return false;
    busy = true;
    try {
      Long previous = corpseGenerations.get(key.owner);
      Checks.require(previous == null || key.generation >= previous, "Old corpse generation");
      if (previous != null && previous == key.generation)
        Checks.require(view.sameCapture(corpseCaptures.get(key.owner)), "Corpse capture changed");
      corpseGenerations.put(key.owner, key.generation);
      corpseCaptures.put(key.owner, view);
      for (Map.Entry<Key, LegacyCorpseProjection> old : new ArrayList<>(corpses.entrySet())) {
        if (old.getKey().owner.equals(key.owner) && !old.getKey().equals(key)) {
          if (!old.getValue().close(serviceTick)) return false;
          corpses.remove(old.getKey());
        }
      }
      LegacyCorpseProjection projection = corpses.get(key);
      if (projection != null && projection.retiring()) {
        if (!projection.close(serviceTick)) return false;
        corpses.remove(key);
        projection = null;
      }
      if (!corpseAccess.eligible(ticket, view) || !chunks.knownAt(ticket, view.body)) {
        if (projection != null && projection.close(serviceTick)) corpses.remove(key);
        return false;
      }
      if (projection == null) {
        VirtualBedLayout layout = selectBed(view);
        if (layout == null) return false;
        int id = ids.getAsInt();
        Checks.require(id >= 0 && reserved.add(id), "Reused corpse entity ID");
        String name = "_c" + Integer.toHexString(id);
        chunks.reserveNamespace(ticket, name, this);
        try {
          projection =
              new LegacyCorpseProjection(
                  ticket,
                  new LegacyCorpseProjection.Host() {
                    public boolean current() {
                      return available();
                    }

                    public boolean send(Packet<?> packet) {
                      return port.send(ticket, packet);
                    }

                    public boolean hide(UUID actor) {
                      return corpseAccess.hide(ticket, actor);
                    }

                    public boolean reveal(UUID actor) {
                      return corpseAccess.reveal(ticket, ticket, actor);
                    }

                    public void cancelTasks() {
                      port.cancelTasks(ticket, key);
                    }

                    public void releaseName(String team) {
                      chunks.releaseNamespace(ticket, team, LegacyViewerResources.this);
                    }
                  },
                  beds,
                  view,
                  layout,
                  id,
                  name);
          corpses.put(key, projection);
        } catch (RuntimeException e) {
          chunks.releaseNamespace(ticket, name, this);
          throw e;
        }
      }
      return projection.show(serviceTick);
    } finally {
      busy = false;
    }
  }

  private VirtualBedLayout selectBed(LegacyCorpseView view) {
    if (beds.canAcquire(view.bed.blocks)) return view.bed;
    for (int radius = 1; radius <= 2; radius++)
      for (int x = -radius; x <= radius; x++)
        for (int z = -radius; z <= radius; z++)
          if (Math.max(Math.abs(x), Math.abs(z)) == radius) {
            VirtualBedLayout candidate =
                new VirtualBedLayout(view.feet.add(new Vec3(x, 0, z)), view.yaw);
            if (beds.canAcquire(candidate.blocks)) return candidate;
          }
    return null;
  }

  public boolean tick(long tick) {
    primary();
    serviceTime(tick);
    return flush();
  }

  public boolean health(Map<String, Integer> values) {
    primary();
    if (closing || !available()) return false;
    busy = true;
    try { return sidebar.health(values); }
    finally { busy = false; }
  }

  public boolean sidebar(long revision, String title, List<String> lines) {
    primary();
    if (closing || !available()) return false;
    busy = true;
    try {
      return sidebar.update(revision, title, lines);
    } finally {
      busy = false;
    }
  }

  public boolean living(Key key, long revision, LivingView view) {
    return visual(key, revision, view);
  }

  public boolean projectile(Key key, long revision, ProjectileView view) {
    return visual(key, revision, view);
  }

  private boolean visual(Key key, long revision, EntityView view) {
    primary();
    Objects.requireNonNull(key);
    Objects.requireNonNull(view);
    Checks.require(revision >= 0, "Invalid visual revision");
    Checks.require(!key.role.equals("corpse"), "Corpse role requires a frozen player capture");
    if (closing || !available()) return false;
    busy = true;
    try {
      Key ownerRole = new Key(key.owner, 0, key.role);
      Long generation = generations.get(ownerRole);
      Checks.require(generation == null || key.generation >= generation, "Old virtual generation");
      Long previous = revisions.get(key);
      Checks.require(previous == null || revision >= previous, "Old visual revision");
      if (previous != null) {
        Checks.require(
            Objects.equals(view.type(), views.get(key).type()),
            "Virtual type changes require a new generation");
        if (revision == previous)
          Checks.require(view.same(views.get(key)), "Visual revision reused");
      }
      generations.put(ownerRole, key.generation);
      revisions.put(key, revision);
      views.put(key, view);
      // Never overlap old and new owner/role generations, even after a partial spawn.
      for (Entry entry : new ArrayList<>(entities.values())) {
        if (entry.key.owner.equals(key.owner)
            && entry.key.role.equals(key.role)
            && !entry.key.equals(key)) {
          Checks.require(key.generation > entry.key.generation, "Old virtual generation");
          entry.retiring = true;
          if (!retire(entry)) return false;
        }
      }
      Entry entry = entities.get(key);
      if (entry != null && entry.retiring) {
        if (!retire(entry)) return false;
        entry = null;
      }
      if (!chunks.knownAt(ticket, view.at())) {
        if (entry != null) {
          entry.retiring = true;
          retire(entry);
        }
        return false;
      }
      if (entry == null) {
        int id = ids.getAsInt();
        Checks.require(id >= 0 && reserved.add(id), "Reused/invalid virtual entity ID");
        entry = new Entry(key, id, revision, view);
        entities.put(key, entry);
      } else {
        entry.desiredRevision = revision;
        entry.desired = view;
      }
      return render(entry);
    } finally {
      busy = false;
    }
  }

  private boolean drain(Entry entry) {
    if (entry.pending == null) return true;
    while (entry.cursor < entry.pending.size()) {
      Packet<?> packet = entry.pending.get(entry.cursor);
      if (!port.send(ticket, packet)) return false;
      if (packet instanceof PacketPlayOutSpawnEntityLiving
          || packet instanceof PacketPlayOutSpawnEntity) entry.spawned = true;
      entry.cursor++;
    }
    entry.committed = entry.staged;
    entry.committedRevision = entry.stagedRevision;
    // Pending plan revision was captured separately from newer desired revisions.
    entry.pending = null;
    entry.cursor = 0;
    return true;
  }

  private boolean render(Entry entry) {
    if (!drain(entry)) return false;
    if (entry.committed != null && entry.desired.same(entry.committed)) {
      entry.committedRevision = entry.desiredRevision;
      return true;
    }
    entry.staged = entry.desired;
    entry.stagedRevision = entry.desiredRevision;
    entry.pending = entry.staged.plan(entry.id, entry.committed);
    entry.cursor = 0;
    if (!drain(entry)) return false;
    entry.committedRevision = entry.desiredRevision;
    return true;
  }

  private boolean retire(Entry entry) {
    entry.retiring = true;
    if (!entry.tasksCancelled) {
      port.cancelTasks(ticket, entry.key);
      entry.tasksCancelled = true;
    }
    if (!available()) return false;
    // Only the offered packet may be in-flight. Finish its receipt, then discard unoffered stages.
    if (entry.pending != null) {
      Packet<?> offered = entry.pending.get(entry.cursor);
      if (!port.send(ticket, offered)) return false;
      if (offered instanceof PacketPlayOutSpawnEntityLiving
          || offered instanceof PacketPlayOutSpawnEntity) entry.spawned = true;
      entry.pending = null;
      entry.cursor = 0;
    }
    if (entry.spawned && !port.send(ticket, LegacyPacketFactory.destroy(entry.id))) return false;
    entry.spawned = false;
    entities.remove(entry.key);
    return true;
  }

  public boolean remove(Key key) {
    primary();
    LegacyCorpseProjection corpse = corpses.get(key);
    if (corpse != null) {
      busy = true;
      try {
        if (!corpse.close(serviceTick)) return false;
        corpses.remove(key);
        return true;
      } finally {
        busy = false;
      }
    }
    Entry entry = entities.get(Objects.requireNonNull(key));
    if (entry == null) return true;
    busy = true;
    try {
      return retire(entry);
    } finally {
      busy = false;
    }
  }

  /** Called for the exact ticket after a tracked chunk batch; removal is completed in P10. */
  public void chunkChanged(
      ClientChunkTracker.Ticket source, List<NativeChunkPackets.Column> columns) {
    primary();
    if (closed || source != ticket) return;
    if (beds != null) beds.chunkChanged(source, columns);
    for (Entry entry : entities.values()) {
      Vec3 anchor = entry.staged != null ? entry.staged.at() : entry.desired.at();
      for (NativeChunkPackets.Column column : columns)
        if (column.kind == NativeChunkPackets.Kind.UNLOAD
            && Math.floor(anchor.x / 16) == column.x
            && Math.floor(anchor.z / 16) == column.z) entry.retiring = true;
    }
  }

  public PacketPlayOutAnimation hurtAnimation(Key key) {
    primary();
    Entry entry = entities.get(key);
    if (closing || !available() || entry == null || !entry.spawned || entry.retiring
        || !(entry.committed instanceof LivingView)
        || !chunks.knownAt(ticket, entry.committed.at())) return null;
    return LegacyPacketFactory.hurtAnimation(entry.id);
  }

  public String interaction(int id) {
    primary();
    if (closing || !available()) return null;
    for (Entry entry : entities.values())
      if (entry.id == id
          && entry.spawned
          && !entry.retiring
          && entry.committed != null
          && sameInteraction(entry.committed, entry.desired)
          && (entry.pending == null || sameInteraction(entry.committed, entry.staged))
          && chunks.knownAt(ticket, entry.committed.at())) return entry.committed.interaction();
    return null;
  }

  private static boolean sameInteraction(EntityView committed, EntityView next) {
    // Pose/equipment updates must not revoke an already acknowledged shop action. A changed
    // semantic target is revoked immediately, even while an older packet plan is draining.
    return next != null
        && Objects.equals(committed.type(), next.type())
        && Objects.equals(committed.interaction(), next.interaction());
  }

  public boolean flush() {
    primary();
    if (closed) return !detachedSidebar;
    busy = true;
    try {
      if (!available()) return false;
      boolean done = true;
      for (Map.Entry<Key, LegacyCorpseProjection> entry : new ArrayList<>(corpses.entrySet())) {
        LegacyCorpseProjection corpse = entry.getValue();
        if (closing
            || corpse.retiring()
            || !corpseAccess.eligible(ticket, corpse.capture())
            || !chunks.knownAt(ticket, corpse.capture().body)) {
          if (corpse.close(serviceTick)) corpses.remove(entry.getKey());
          else done = false;
        } else if (!corpse.show(serviceTick)) done = false;
      }
      for (Entry entry : new ArrayList<>(entities.values())) {
        if (closing || entry.retiring) {
          if (!retire(entry)) done = false;
        } else if (!render(entry)) done = false;
      }
      if (closing) {
        if (!done) return false;
        if (beds != null && !beds.close()) return false;
        if (!sidebar.close()) return false;
        chunks.releaseNamespace(ticket, namespace, this);
        chunks.close(ticket);
        reserved.clear();
        generations.clear();
        revisions.clear();
        views.clear();
        corpseGenerations.clear();
        corpseCaptures.clear();
        closed = true;
        return true;
      }
      if (beds != null && !beds.flush()) done = false;
      if (!sidebar.flush()) done = false;
      return done;
    } finally {
      busy = false;
    }
  }

  public boolean close() {
    primary();
    closing = true;
    return flush();
  }

  /**
   * No network writes after disconnect/world replacement; every pending receipt loses its scope.
   */
  public void abandon() {
    abandon(Departure.DISCONNECT);
  }

  public void abandon(Departure departure) {
    primary();
    Objects.requireNonNull(departure);
    if (closed) {
      if (departure == Departure.DISCONNECT) disconnected();
      return;
    }
    busy = true;
    RuntimeException failure = null;
    try {
      for (LegacyCorpseProjection corpse : corpses.values()) {
        try {
          corpse.abandon(departure == Departure.DISCONNECT);
        } catch (RuntimeException e) {
          if (failure == null) failure = e;
          else failure.addSuppressed(e);
        }
      }
      for (Entry entry : entities.values())
        if (!entry.tasksCancelled) {
          try {
            port.cancelTasks(ticket, entry.key);
          } catch (RuntimeException e) {
            if (failure == null) failure = e;
            else failure.addSuppressed(e);
          }
        }
    } finally {
      entities.clear();
      if (departure == Departure.DISCONNECT) {
        corpses.clear();
        corpseGenerations.clear();
        corpseCaptures.clear();
      }
      if (beds != null) beds.abandon();
      reserved.clear();
      generations.clear();
      revisions.clear();
      views.clear();
      if (departure == Departure.DISCONNECT) {
        sidebar.abandon();
        chunks.releaseNamespace(ticket, namespace, this);
      } else {
        sidebar.prepareHandoff(ticket);
        detachedSidebar = true; // Respawn copies the board: retain acknowledged cleanup and lease.
      }
      chunks.close(ticket);
      closed = closing = true;
      busy = false;
    }
    if (failure != null) throw failure;
  }

  /** No old beds/entities are sent; only old self-owned board names on the same live connection. */
  public boolean finishDetachedSidebar(ClientChunkTracker.Ticket target, Port targetPort) {
    primary();
    Objects.requireNonNull(target);
    Objects.requireNonNull(targetPort);
    if (!detachedSidebar) return true;
    Checks.require(
        target.frame.viewer.equals(ticket.frame.viewer)
            && target.frame.connection == ticket.frame.connection,
        "Foreign board cleanup connection");
    if (!chunks.current(target) || !targetPort.current(target)) return false;
    busy = true;
    try {
      if (!sidebar.settlePrevious((source, packet) -> targetPort.oldDelivery(source, packet)))
        return false;
      for (Map.Entry<Key, LegacyCorpseProjection> entry : new ArrayList<>(corpses.entrySet())) {
        if (!entry
            .getValue()
            .finishDetached(
                target,
                new LegacyCorpseProjection.DeferredHost() {
                  public LegacyCorpseProjection.Delivery oldDelivery(
                      ClientChunkTracker.Ticket source, Packet<?> packet) {
                    return corpseAccess.oldDelivery(source, packet);
                  }

                  public boolean send(ClientChunkTracker.Ticket frame, Packet<?> packet) {
                    return chunks.current(frame)
                        && targetPort.current(frame)
                        && targetPort.send(frame, packet);
                  }

                  public boolean reveal(ClientChunkTracker.Ticket frame, UUID actor) {
                    return chunks.current(frame)
                        && targetPort.current(frame)
                        && corpseAccess.reveal(ticket, frame, actor);
                  }
                })) return false;
        corpses.remove(entry.getKey());
      }
      if (!sidebar.closeWith(
          target,
          packet ->
              chunks.current(target)
                  && targetPort.current(target)
                  && targetPort.send(target, packet),
          (source, packet) -> targetPort.oldDelivery(source, packet))) return false;
      chunks.releaseNamespace(ticket, namespace, this);
      detachedSidebar = false;
      corpseGenerations.clear();
      corpseCaptures.clear();
      return true;
    } finally {
      busy = false;
    }
  }

  /** A real disconnect discards deferred client board state without any network cleanup. */
  public void disconnected() {
    primary();
    if (!closed) {
      abandon(Departure.DISCONNECT);
      return;
    }
    if (detachedSidebar) {
      for (LegacyCorpseProjection corpse : corpses.values()) corpse.abandon(true);
      corpses.clear();
      corpseGenerations.clear();
      corpseCaptures.clear();
      sidebar.abandon();
      chunks.releaseNamespace(ticket, namespace, this);
      detachedSidebar = false;
    }
  }

  public ClientChunkTracker.Ticket scope() {
    primary();
    return ticket;
  }

  public int ownedEntities() {
    primary();
    return entities.size() + corpses.size();
  }

  public boolean closed() {
    primary();
    return closed;
  }

  public boolean fullyReleased() {
    primary();
    return closed && !detachedSidebar;
  }
}
