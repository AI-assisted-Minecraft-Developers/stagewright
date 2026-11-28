package net.magicterra.stagewright.jupiter;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Function;
import net.magicterra.stagewright.StageWrightCommon;
import net.magicterra.stagewright.test.Game;
import net.magicterra.stagewright.test.Plot;
import net.magicterra.worlddriver.api.methods.world.WorldContracts;
import net.magicterra.worlddriver.game.edit.BlockEdits;
import net.magicterra.worlddriver.game.edit.RegionSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.extension.ExtensionContext;

/**
 * One leased plot, on its dimension's row ({@link PlotLayout}), far from spawn. Its state, block entities and entities
 * included, is kept in a WorldDriver {@link RegionSnapshot} the plot holds itself rather than in
 * {@code mc.world.snapshot}'s store, whose few dozen slots every test running at once would be competing for.
 */
final class PlotImpl implements Plot, ExtensionContext.Store.CloseableResource {

    static final int DEFAULT_SIZE = 16;

    private static final int ROW_Z = -200_000;

    private static final int BASE_Y = 200;

    private static final PlotLayout LAYOUT = new PlotLayout();

    /**
     * Loads a plot's chunks until the lease forces them. Unregistered and not persisted, as the game's registry is
     * frozen by then; one ticket per chunk is enough, since neighbouring plots never share a chunk.
     */
    private static final TicketType TICKET =
            new TicketType(TicketType.NO_TIMEOUT, TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION);

    /** Distance 2 from full is the level {@code setChunkForced} gives: entity-ticking. */
    private static final int TICKET_DISTANCE = 2;

    /** A minute of ticks in which no waiting plot gets a chunk ready is a server that stopped generating. */
    private static final int CHUNK_STALL_TICKS = 1200;

    /** The longest a plot waits for its chunks while they keep coming, behind every other plot leased at once. */
    private static final int CHUNK_LOAD_LIMIT_TICKS = 6000;

    private static final String LIST_SEPARATOR = ", ";

    /** The data version the game assumes of a structure file that states none. */
    private static final int STRUCTURE_DATA_VERSION_DEFAULT = 500;

    private final Game game;

    private final ResourceKey<Level> dimension;

    private final int start;

    private final Vec3i size;

    private final Vec3i anchor;

    /** The world box the plot covers. */
    private final BoundingBox box;

    /** What the box held before the lease; set once the lease has kept it. */
    private RegionSnapshot before;

    private PlotImpl(Game game, ResourceKey<Level> dimension, int start, int floorY, Vec3i size, boolean centered) {
        this.game = game;
        this.dimension = dimension;
        this.start = start;
        this.size = size;
        this.anchor = centered ? new Vec3i(size.getX() / 2, size.getY() / 2, size.getZ() / 2) : Vec3i.ZERO;
        this.box = new BoundingBox(
                start, floorY, ROW_Z, start + size.getX() - 1, floorY + size.getY() - 1, ROW_Z + size.getZ() - 1);
    }

    /** Lease a plot of {@code size} in {@code dimension}: load its chunks, keep its state, and empty it. */
    static PlotImpl lease(Game game, Vec3i size, boolean centered, ResourceKey<Level> dimension) {
        for (int side : new int[] {size.getX(), size.getZ()}) {
            if (side < 1 || side > PlotLayout.MAX_SIDE) {
                throw new IllegalArgumentException("a plot's x and z sides run from 1 to " + PlotLayout.MAX_SIDE
                        + ", but this one is " + size.getX() + " × " + size.getY() + " × " + size.getZ());
            }
        }
        if (size.getY() < 1) {
            throw new IllegalArgumentException("a plot is at least 1 tall, but this one is " + size.getY());
        }
        int floorY = game.onServer(server -> {
            ServerLevel level = GameImpl.level(server, dimension);
            return PlotLayout.floorY(BASE_Y, level.getMinY(), level.getMaxY() + 1, size.getY());
        });
        int start = LAYOUT.lease(dimension, size.getX());
        PlotImpl plot = new PlotImpl(game, dimension, start, floorY, size, centered);
        try {
            // The chunks load, and mostly generate, on worker threads while the server keeps ticking; reading the box
            // before they have would generate them inside one server task and stall every other test's call.
            MinecraftServer held = game.onServer(server -> {
                plot.loadChunks(server, true);
                return server;
            });
            plot.awaitChunks(held);
            // One server task: nothing changes the box between keeping it and emptying it.
            game.runOnServer(server -> {
                // Forcing a loaded chunk costs nothing, and a forced chunk keeps the dimension ticking with no player
                // in it.
                plot.forceChunks(server, true);
                plot.loadChunks(server, false);
                plot.before = RegionSnapshot.capture(
                        plot.level(server),
                        new BlockPos(plot.box.minX(), plot.box.minY(), plot.box.minZ()),
                        size.getX(),
                        size.getY(),
                        size.getZ(),
                        true,
                        true);
                plot.empty(server);
                LeasedPlots.add(dimension, plot.box);
            });
            return plot;
        } catch (RuntimeException | Error e) {
            // Nothing was handed out yet: put the chunks back and free the stretch.
            try {
                game.runOnServer(server -> {
                    LeasedPlots.remove(dimension, plot.box);
                    plot.loadChunks(server, false);
                    plot.forceChunks(server, false);
                });
            } catch (RuntimeException suppressed) {
                e.addSuppressed(suppressed);
            }
            LAYOUT.release(dimension, start);
            throw e;
        }
    }

    /** Put the plot back as the lease found it and release its chunks and stretch. */
    @Override
    public void close() {
        // After a crash the plot stays as the server stopped; the save keeps whatever of it was written last.
        if (Quit.crashed()) {
            return;
        }
        game.runOnServer(server -> {
            // First: what the box held before the lease comes back as it was, not kept.
            LeasedPlots.remove(dimension, box);
            ServerLevel level = level(server);
            List<Entity> leaving = nonPlayers(level);
            before.restore(level);
            before.restoreEntities(level);
            warnAboutSurvivors(leaving, "put back");
            forceChunks(server, false);
        });
        // Only a plot that was put back may be handed out again; a failed restore leaves its stretch taken.
        LAYOUT.release(dimension, start);
    }

    @Override
    public Vec3i size() {
        return size;
    }

    @Override
    public ResourceKey<Level> dimension() {
        return dimension;
    }

    /** Whether {@code pos} in {@code dimension} lies in the plot's box. */
    boolean contains(ResourceKey<Level> dimension, BlockPos pos) {
        return this.dimension.equals(dimension) && box.isInside(pos);
    }

    @Override
    public Vec3i min() {
        return Vec3i.ZERO.subtract(anchor);
    }

    @Override
    public Vec3i max() {
        return size.offset(-1, -1, -1).subtract(anchor);
    }

    @Override
    public BlockPos origin() {
        return new BlockPos(box.minX(), box.minY(), box.minZ()).offset(anchor);
    }

    @Override
    public BlockPos at(int x, int y, int z) {
        check(x, y, z);
        return origin().offset(x, y, z);
    }

    @Override
    public Plot fill(int x1, int y1, int z1, int x2, int y2, int z2, Block block) {
        BlockPos a = at(x1, y1, z1);
        BlockPos b = at(x2, y2, z2);
        BlockState state = block.defaultBlockState();
        // One server task per tile, so a large fill lets the server tick between them.
        for (BoundingBox tile : PlotLayout.tiles(BoundingBox.fromCorners(a, b), WorldContracts.MAX_VOLUME)) {
            game.runOnServer(server -> BlockEdits.fill(
                    level(server),
                    new BlockPos(tile.minX(), tile.minY(), tile.minZ()),
                    new BlockPos(tile.maxX(), tile.maxY(), tile.maxZ()),
                    state));
        }
        return this;
    }

    @Override
    public Plot structure(Identifier id, int x, int y, int z) {
        return place(
                server -> server.getStructureManager()
                        .get(id)
                        .orElseThrow(() -> new IllegalArgumentException("this game has no structure template " + id)),
                id.toString(),
                x,
                y,
                z);
    }

    @Override
    public Plot structure(Path file, int x, int y, int z) {
        CompoundTag tag;
        try {
            tag = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
        } catch (IOException e) {
            throw new IllegalArgumentException(
                    "cannot read the structure file " + file.toAbsolutePath() + ": "
                            + (Files.exists(file) ? e.getMessage() : "there is no such file"),
                    e);
        }
        return place(server -> readStructure(server, tag), file.toString(), x, y, z);
    }

    /** What the structure manager does to a file it loads, which it no longer offers for a tag read elsewhere. */
    private static StructureTemplate readStructure(MinecraftServer server, CompoundTag tag) {
        StructureTemplate template = new StructureTemplate();
        int version = NbtUtils.getDataVersion(tag, STRUCTURE_DATA_VERSION_DEFAULT);
        template.load(
                server.registryAccess()
                        .lookupOrThrow(Registries.BLOCK)
                        .filterFeatures(server.getWorldData().enabledFeatures()),
                DataFixTypes.STRUCTURE.updateToCurrentVersion(server.getFixerUpper(), tag, version));
        return template;
    }

    private Plot place(Function<MinecraftServer, StructureTemplate> template, String what, int x, int y, int z) {
        BlockPos corner = at(x, y, z);
        game.runOnServer(server -> {
            StructureTemplate t = template.apply(server);
            Vec3i far = t.getSize().offset(-1, -1, -1);
            if (!box.isInside(corner) || !box.isInside(corner.offset(far))) {
                throw new IllegalArgumentException("the structure " + what + " is "
                        + t.getSize().toShortString()
                        + " and does not fit in the plot at (" + x + LIST_SEPARATOR + y + LIST_SEPARATOR + z
                        + "); the plot's cells run"
                        + " from " + min().toShortString() + " to " + max().toShortString());
            }
            t.placeInWorld(
                    level(server),
                    corner,
                    corner,
                    new StructurePlaceSettings(),
                    level(server).getRandom(),
                    Block.UPDATE_CLIENTS);
        });
        return this;
    }

    @Override
    public String toString() {
        return "Plot[" + size.getX() + "×" + size.getY() + "×" + size.getZ() + " in " + dimension.identifier() + " at "
                + box.minX() + LIST_SEPARATOR + box.minY() + LIST_SEPARATOR + box.minZ() + "]";
    }

    private void check(int x, int y, int z) {
        Vec3i min = min();
        Vec3i max = max();
        if (x < min.getX() || y < min.getY() || z < min.getZ() || x > max.getX() || y > max.getY() || z > max.getZ()) {
            throw new IllegalArgumentException(
                    "(" + x + LIST_SEPARATOR + y + LIST_SEPARATOR + z + ") is outside the plot, whose cells run"
                            + " from " + min.toShortString() + " to " + max.toShortString());
        }
    }

    private ServerLevel level(MinecraftServer server) {
        return GameImpl.level(server, dimension);
    }

    /**
     * Server thread: add or drop this lease's ticket on each of its chunks, which has them loaded over the next ticks.
     * {@code setChunkForced} on a chunk not yet loaded would load it on the spot.
     */
    private void loadChunks(MinecraftServer server, boolean load) {
        ServerChunkCache chunks = level(server).getChunkSource();
        for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) {
            for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
                ChunkPos pos = new ChunkPos(cx, cz);
                if (load) {
                    chunks.addTicketWithRadius(TICKET, pos, TICKET_DISTANCE);
                } else {
                    chunks.removeTicketWithRadius(TICKET, pos, TICKET_DISTANCE);
                }
            }
        }
    }

    private void forceChunks(MinecraftServer server, boolean forced) {
        ServerLevel level = level(server);
        for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) {
            for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
                level.setChunkForced(cx, cz, forced);
            }
        }
    }

    /** Wait until every chunk of the plot is ready, failing on a stall or past the limit with how far it got. */
    private void awaitChunks(MinecraftServer server) {
        int total = chunkCount();
        long[] reading = new long[2];
        ChunkProgress[] progress = new ChunkProgress[1];
        // Evaluated on the server thread, once a tick; true also on a stall or at the limit, told apart below.
        game.await()
                .within(CHUNK_LOAD_LIMIT_TICKS + 1)
                .as("the chunks of " + this + " to load")
                .until(() -> {
                    long tick = server.getTickCount();
                    if (progress[0] == null) {
                        progress[0] = new ChunkProgress(ChunkProgress.ANY_PROGRESS, CHUNK_STALL_TICKS, tick);
                    }
                    int ready = readyChunks(server);
                    reading[0] = ready;
                    reading[1] = tick;
                    return ready == total
                            || progress[0].stalled(ready, tick)
                            || progress[0].waited(tick) >= CHUNK_LOAD_LIMIT_TICKS;
                });
        if (reading[0] == total) {
            return;
        }
        ChunkProgress p = progress[0];
        long tick = reading[1];
        String got = reading[0] + " of " + total + " ready after " + p.waited(tick) + " ticks";
        if (p.ticksWithoutProgress(tick) >= CHUNK_STALL_TICKS) {
            throw new AssertionError("the chunks of " + this + " stopped loading: " + got + ", and no plot's chunks"
                    + " became ready in the last " + CHUNK_STALL_TICKS + " ticks");
        }
        throw new AssertionError("the chunks of " + this + " did not all load within " + CHUNK_LOAD_LIMIT_TICKS
                + " ticks, though they kept coming: " + got);
    }

    private int chunkCount() {
        return ((box.maxX() >> 4) - (box.minX() >> 4) + 1) * ((box.maxZ() >> 4) - (box.minZ() >> 4) + 1);
    }

    /** Server thread: how many of the plot's chunks are loaded, their entities included. */
    private int readyChunks(MinecraftServer server) {
        ServerLevel level = level(server);
        int ready = 0;
        for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) {
            for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
                // Entity-ticking too, the level the ticket asks for: a chunk is loaded well before it gets there, by
                // hundreds of ticks while several games share the processor, and a mob placed meanwhile stands still.
                if (level.getChunkSource().getChunkNow(cx, cz) != null
                        && level.areEntitiesLoaded(ChunkPos.pack(cx, cz))
                        && level.isPositionEntityTicking(new ChunkPos(cx, cz).getWorldPosition())) {
                    ready++;
                }
            }
        }
        return ready;
    }

    /** Server thread: every cell to air and every non-player entity gone; the snapshot holds what was there. */
    private void empty(MinecraftServer server) {
        ServerLevel level = level(server);
        BlockState air = Blocks.AIR.defaultBlockState();
        for (BlockPos pos :
                BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            // No neighbour updates and no drops: the plot is emptied, not mined.
            if (!level.getBlockState(pos).isAir()) {
                level.setBlock(pos, air, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        }
        List<Entity> leaving = nonPlayers(level);
        leaving.forEach(Entity::discard);
        warnAboutSurvivors(leaving, "leased");
    }

    private List<Entity> nonPlayers(ServerLevel level) {
        return level.getEntities((Entity) null, AABB.of(box), e -> !(e instanceof Player));
    }

    /**
     * Name each of {@code discarded} still in the world: a mod may refuse a removal, and the entity then turns up in a
     * later test's plot at the same place, where nothing else says where it came from.
     */
    private void warnAboutSurvivors(List<Entity> discarded, String when) {
        for (Entity e : discarded) {
            if (!e.isRemoved()) {
                StageWrightCommon.LOG.warn(
                        "[stagewright] {} was {}, but {} {} at {} was not removed from it (a mod refused?): it stays in"
                                + " the world, and a later plot here will find it",
                        this,
                        when,
                        EntityType.getKey(e.getType()),
                        e.getUUID(),
                        e.blockPosition().toShortString());
            }
        }
    }
}
