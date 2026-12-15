package io.github.connerkward.animalfeeders.block;

import io.github.connerkward.animalfeeders.Registry;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * A feeder is one block, or two that join like a vanilla chest: place a second feeder beside a single one facing the
 * same way and they become one double trough ({@code type=left|right}); break either half and the other turns back
 * into a single. A double is ONE feeder: the LEFT half (as seen from the front) owns inventory, settings and name and
 * the RIGHT half forwards to it. "Right" is {@code facing.getClockWise()}, the same convention as {@link ChestType}.
 *
 * <p>Fence integration follows hoofwear's farrier station: every face is sturdy (support shape = full block), so
 * fences, walls, panes and bars connect to it; collision is 1.5 blocks tall and mobs path around it like a fence.
 */
public class FeederBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<ChestType> TYPE = BlockStateProperties.CHEST_TYPE;
    public static final IntegerProperty FILL_LEVEL = IntegerProperty.create("fill_level", 0, 3);

    private static final VoxelShape COLLISION = Block.box(0, 0, 0, 16, 24, 16);
    private static final VoxelShape[] OUTLINE = new VoxelShape[12]; // [facing2d * 3 + type]

    static {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            for (ChestType t : ChestType.values()) OUTLINE[d.get2DDataValue() * 3 + t.ordinal()] = outline(d, t);
        }
    }

    private final boolean burns;

    public FeederBlock(Properties props, boolean burns) {
        super(props);
        this.burns = burns;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(TYPE, ChestType.SINGLE).setValue(FILL_LEVEL, 0));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return simpleCodec(p -> new FeederBlock(p, true));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, TYPE, FILL_LEVEL);
    }

    // ---- geometry helpers ----
    /** Direction from this half to its partner, or null for a single feeder. */
    public static @Nullable Direction partnerDir(BlockState s) {
        return switch (s.getValue(TYPE)) {
            case LEFT -> s.getValue(FACING).getClockWise();
            case RIGHT -> s.getValue(FACING).getCounterClockWise();
            case SINGLE -> null;
        };
    }

    /** The partner half's position; the block itself for a single feeder. */
    public static BlockPos partnerPos(BlockPos pos, BlockState s) {
        Direction d = partnerDir(s);
        return d == null ? pos : pos.relative(d);
    }

    /** Position of the block that owns inventory and settings. */
    public static BlockPos ownerPos(BlockPos pos, BlockState s) {
        return s.getValue(TYPE) == ChestType.RIGHT ? pos.relative(s.getValue(FACING).getCounterClockWise()) : pos;
    }

    public static boolean isOwner(BlockState s) {
        return s.getValue(TYPE) != ChestType.RIGHT;
    }

    /** True if {@code other} is the matching other half of the double feeder {@code s}. False for singles. */
    public static boolean isPartner(BlockState s, BlockState other) {
        return s.getValue(TYPE) != ChestType.SINGLE && other.is(s.getBlock()) && other.getValue(FACING) == s.getValue(FACING)
                && other.getValue(TYPE) == s.getValue(TYPE).getOpposite();
    }

    private boolean joinable(BlockState other, Direction facing) {
        return other.is(this) && other.getValue(FACING) == facing && other.getValue(TYPE) == ChestType.SINGLE;
    }

    // ---- placement / joining / removal ----
    /**
     * Faces the player. Unless sneaking, joins a single feeder of the same wood and facing on either side. A single on
     * the new block's left is preferred: it stays the owner, so nothing has to move.
     */
    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction facing = ctx.getHorizontalDirection().getOpposite();
        BlockState base = defaultBlockState().setValue(FACING, facing);
        if (ctx.isSecondaryUseActive()) return base;
        Level level = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        if (joinable(level.getBlockState(pos.relative(facing.getCounterClockWise())), facing)) return base.setValue(TYPE, ChestType.RIGHT);
        if (joinable(level.getBlockState(pos.relative(facing.getClockWise())), facing)) return base.setValue(TYPE, ChestType.LEFT);
        return base;
    }

    /*
     * Chest-style neighbour logic. A single that sees a new half pointing at it becomes the opposite half; if that makes
     * it the RIGHT half, its food/settings/name move into the new owner. A half whose partner is gone turns single.
     */
    @Override
    protected BlockState updateShape(BlockState state, Direction dir, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (dir.getAxis().isHorizontal()) {
            ChestType type = state.getValue(TYPE);
            if (type == ChestType.SINGLE && neighbor.is(this) && neighbor.getValue(FACING) == state.getValue(FACING)
                    && neighbor.getValue(TYPE) != ChestType.SINGLE && partnerDir(neighbor) == dir.getOpposite()) {
                ChestType mine = neighbor.getValue(TYPE).getOpposite();
                if (!level.isClientSide() && level.getBlockEntity(pos) instanceof FeederBlockEntity me) {
                    if (mine == ChestType.RIGHT && level.getBlockEntity(neighborPos) instanceof FeederBlockEntity owner) owner.absorb(me);
                    else me.markFillDirty();
                }
                return state.setValue(TYPE, mine);
            }
            // A single neighbour in the partner direction is kept: it is about to join (its own updateShape makes it
            // the other half). That matters for /setblock and structures, which run updateFromNeighbourShapes on the
            // placed state before the neighbour has reacted.
            if (type != ChestType.SINGLE && dir == partnerDir(state) && !isPartner(state, neighbor) && !joinable(neighbor, state.getValue(FACING))) {
                if (!level.isClientSide() && level.getBlockEntity(pos) instanceof FeederBlockEntity me) me.markFillDirty();
                return state.setValue(TYPE, ChestType.SINGLE);
            }
        }
        return super.updateShape(state, dir, neighbor, level, pos, neighborPos);
    }

    /*
     * Breaking: the broken block drops its item through its loot table. If it owned a double, its food, settings and
     * name pass to the surviving half (which turns single in updateShape); a single drops its food.
     */
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock())) {
            if (level.getBlockEntity(pos) instanceof FeederBlockEntity be && be.isOwner()) {
                BlockPos p = partnerPos(pos, state);
                if (!p.equals(pos) && isPartner(state, level.getBlockState(p)) && level.getBlockEntity(p) instanceof FeederBlockEntity heir) {
                    heir.absorb(be);
                } else {
                    be.dropAll();
                }
            }
            level.updateNeighbourForOutputSignal(pos, this);
        }
        super.onRemove(state, level, pos, newState, moved);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rot) {
        return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        BlockState s = state.rotate(mirror.getRotation(state.getValue(FACING)));
        return mirror == Mirror.NONE ? s : s.setValue(TYPE, s.getValue(TYPE).getOpposite());
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(ownerPos(pos, state)) instanceof FeederBlockEntity be)) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (player instanceof ServerPlayer sp) {
            FeederBlockEntity owner = be.owner();
            sp.openMenu(owner, buf -> owner.writeOpenData(buf));
        }
        return InteractionResult.CONSUME;
    }

    // ---- shapes / fence behaviour ----
    @Override
    protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return OUTLINE[s.getValue(FACING).get2DDataValue() * 3 + s.getValue(TYPE).ordinal()];
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return COLLISION;
    }

    /** Full block, so every face is sturdy: fences, walls, panes and iron bars connect on all four sides. */
    @Override
    protected VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
        return Shapes.block();
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }

    /** Mobs treat it as a fence: not walkable, not jumpable. */
    @Override
    public @Nullable PathType getBlockPathType(BlockState state, BlockGetter level, BlockPos pos, @Nullable Mob mob) {
        return PathType.FENCE;
    }

    /**
     * Outline of the visible model, authored for a north-facing feeder: long axis along X, the LEFT half's outer end
     * (and its end post) at x=0, the RIGHT half's at x=16. Keep in step with {@code tools/gen_assets.py}.
     */
    private static VoxelShape outline(Direction facing, ChestType type) {
        VoxelShape s = box(facing, 0, 3, 2, 16, 14, 14);                                  // basin
        if (type != ChestType.RIGHT) s = Shapes.or(s, box(facing, 0, 0, 6, 4, 16, 10));  // end post at x=0
        if (type != ChestType.LEFT) s = Shapes.or(s, box(facing, 12, 0, 6, 16, 16, 10)); // end post at x=16
        return s;
    }

    private static VoxelShape box(Direction facing, double x0, double y0, double z0, double x1, double y1, double z1) {
        return switch (facing) {
            case EAST -> Block.box(16 - z1, y0, x0, 16 - z0, y1, x1);
            case SOUTH -> Block.box(16 - x1, y0, 16 - z1, 16 - x0, y1, 16 - z0);
            case WEST -> Block.box(z0, y0, 16 - x1, z1, y1, 16 - x0);
            default -> Block.box(x0, y0, z0, x1, y1, z1);
        };
    }

    // ---- misc ----
    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return level.getBlockEntity(ownerPos(pos, state)) instanceof FeederBlockEntity be ? be.owner().comparatorSignal() : 0;
    }

    @Override
    public boolean isFlammable(BlockState state, BlockGetter level, BlockPos pos, Direction face) {
        return burns;
    }

    @Override
    public int getFlammability(BlockState state, BlockGetter level, BlockPos pos, Direction face) {
        return burns ? 20 : 0;
    }

    @Override
    public int getFireSpreadSpeed(BlockState state, BlockGetter level, BlockPos pos, Direction face) {
        return burns ? 5 : 0;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new FeederBlockEntity(pos, state);
    }

    /** Every half gets the ticker (a half's type changes when feeders join or split); serverTick skips non-owners. */
    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide) return null;
        return createTickerHelper(type, Registry.FEEDER_BE.get(), FeederBlockEntity::serverTick);
    }
}
