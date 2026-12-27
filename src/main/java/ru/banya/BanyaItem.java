package ru.banya;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/** Предмет «Баня»: по ПКМ на землю строит компактную деревянную баню. */
public class BanyaItem extends Item {
    public BanyaItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (player == null) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;

        BlockPos origin = context.getClickedPos().relative(context.getClickedFace());
        Direction forward = context.getHorizontalDirection();
        ItemStack stack = context.getItemInHand();

        if (!player.mayUseItemAt(origin, context.getClickedFace(), stack) || !hasRoom(level, origin, forward)) {
            player.displayClientMessage(Component.translatable("message.banya.no_room"), true);
            return InteractionResult.FAIL;
        }

        build(level, origin, forward);
        if (!player.getAbilities().instabuild) stack.shrink(1);
        return InteractionResult.CONSUME;
    }

    // right — поперёк фасада, up — вверх, depth — от входа внутрь.
    private static BlockPos at(BlockPos origin, Direction forward, int right, int up, int depth) {
        return origin.relative(forward.getClockWise(), right).relative(forward, depth).above(up);
    }

    private static boolean hasRoom(Level level, BlockPos origin, Direction forward) {
        // Включены свесы крыши, крыльцо и верх трубы.
        for (int right = -4; right <= 4; right++) {
            for (int up = 0; up <= 10; up++) {
                for (int depth = 0; depth <= 7; depth++) {
                    BlockPos pos = at(origin, forward, right, up, depth);
                    if (level.isOutsideBuildHeight(pos) || !level.getBlockState(pos).canBeReplaced()) return false;
                }
            }
        }
        return true;
    }

    private static void put(Level level, BlockPos pos, BlockState state) {
        level.setBlock(pos, state, 3);
    }

    private static BlockState verticalLog() {
        return Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState()
                .setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y);
    }

    private static BlockState horizontalBeam(Direction forward) {
        return Blocks.SPRUCE_LOG.defaultBlockState()
                .setValue(RotatedPillarBlock.AXIS, forward.getClockWise().getAxis());
    }

    private static BlockState depthBeam(Direction forward) {
        return Blocks.SPRUCE_LOG.defaultBlockState()
                .setValue(RotatedPillarBlock.AXIS, forward.getAxis());
    }

    private static int roofHeight(int right) {
        return 8 - Math.abs(right); // конёк выше, края ниже
    }

    private static void build(Level level, BlockPos origin, Direction forward) {
        BlockState floor = Blocks.DARK_OAK_PLANKS.defaultBlockState();
        BlockState wall = Blocks.SPRUCE_PLANKS.defaultBlockState();
        BlockState corner = verticalLog();
        BlockState stoneBase = Blocks.STONE_BRICKS.defaultBlockState();
        BlockState roof = Blocks.DARK_OAK_PLANKS.defaultBlockState();

        // Фундамент и сплошной пол.
        for (int right = -3; right <= 3; right++) {
            for (int depth = 1; depth <= 6; depth++) {
                boolean edge = Math.abs(right) == 3 || depth == 1 || depth == 6;
                put(level, at(origin, forward, right, 0, depth), edge ? stoneBase : floor);
            }
        }

        // Крыльцо перед входом.
        for (int right = -2; right <= 2; right++) {
            put(level, at(origin, forward, right, 0, 0), Blocks.SPRUCE_SLAB.defaultBlockState());
        }
        put(level, at(origin, forward, 0, 0, 0),
                Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, forward));

        // Стены первого этажа: только дверной проём и одно небольшое окно.
        for (int up = 1; up <= 3; up++) {
            for (int right = -3; right <= 3; right++) {
                for (int depth = 1; depth <= 6; depth++) {
                    boolean perimeter = Math.abs(right) == 3 || depth == 1 || depth == 6;
                    if (!perimeter) continue;

                    boolean isCorner = Math.abs(right) == 3 && (depth == 1 || depth == 6);
                    BlockState state = isCorner ? corner : wall;

                    if (depth == 1 && right == 0 && (up == 1 || up == 2)) {
                        state = Blocks.AIR.defaultBlockState();
                    }
                    if (right == 3 && depth == 3 && up == 2) {
                        state = Blocks.GLASS_PANE.defaultBlockState();
                    }
                    put(level, at(origin, forward, right, up, depth), state);
                }
            }
        }

        // Верхний пояс боковых стен. Он закрывает щель между стенами и скатами.
        for (int depth = 1; depth <= 6; depth++) {
            put(level, at(origin, forward, -3, 4, depth), depthBeam(forward));
            put(level, at(origin, forward, 3, 4, depth), depthBeam(forward));
        }

        // Сплошные фронтоны спереди и сзади: каждый блок под кровлей заполнен.
        for (int depth : new int[]{1, 6}) {
            for (int right = -3; right <= 3; right++) {
                int top = roofHeight(right) - 1;
                for (int up = 4; up <= top; up++) {
                    put(level, at(origin, forward, right, up, depth), wall);
                }
            }
        }

        // Кровля — не отдельные ступени с диагональными пустотами, а сплошной
        // деревянный скатный массив. Нижняя часть каждого ската также заполнена.
        // Это убирает просветы между крышей, фронтонами и боковыми стенами.
        for (int depth = 1; depth <= 6; depth++) {
            for (int right = -3; right <= 3; right++) {
                for (int up = 4; up < roofHeight(right); up++) {
                    put(level, at(origin, forward, right, up, depth), roof);
                }
            }
        }
        // Верхний ряд кровли со свесами по фасаду, задней стене и бокам.
        for (int depth = 0; depth <= 7; depth++) {
            for (int right = -4; right <= 4; right++) {
                put(level, at(origin, forward, right, roofHeight(right), depth), roof);
            }
        }

        // Декоративные торцевые балки и стойки крыльца.
        for (int right = -3; right <= 3; right++) {
            put(level, at(origin, forward, right, 3, 1), horizontalBeam(forward));
            put(level, at(origin, forward, right, 3, 6), horizontalBeam(forward));
        }
        for (int up = 1; up <= 3; up++) {
            put(level, at(origin, forward, -2, up, 0), corner);
            put(level, at(origin, forward, 2, up, 0), corner);
        }
        put(level, at(origin, forward, -1, 3, 0),
                Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        put(level, at(origin, forward, 1, 3, 0),
                Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));

        // Дверь и небольшие ставни у единственного окна.
        BlockState door = Blocks.SPRUCE_DOOR.defaultBlockState().setValue(DoorBlock.FACING, forward);
        put(level, at(origin, forward, 0, 1, 1), door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        put(level, at(origin, forward, 0, 2, 1), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        BlockState shutter = Blocks.SPRUCE_TRAPDOOR.defaultBlockState()
                .setValue(TrapDoorBlock.FACING, forward.getCounterClockWise());
        put(level, at(origin, forward, 3, 2, 2), shutter);
        put(level, at(origin, forward, 3, 2, 4), shutter);
        put(level, at(origin, forward, 3, 1, 3), Blocks.SPRUCE_SLAB.defaultBlockState());

        // Две полки внутри парной.
        for (int depth = 2; depth <= 5; depth++) {
            put(level, at(origin, forward, -2, 1, depth), Blocks.SPRUCE_SLAB.defaultBlockState());
            put(level, at(origin, forward, 1, 1, depth), Blocks.SPRUCE_SLAB.defaultBlockState());
            put(level, at(origin, forward, -3, 2, depth), Blocks.SPRUCE_TRAPDOOR.defaultBlockState());
        }
        put(level, at(origin, forward, 0, 3, 3),
                Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));

        // Печь перенесена к заднему боковому углу, чтобы дымоход шёл прямо от неё
        // вверх через потолок и крышу, не пересекая центр помещения.
        int chimneyRight = 2;
        int chimneyDepth = 5;
        put(level, at(origin, forward, chimneyRight, 1, chimneyDepth),
                Banya.STOVE.get().defaultBlockState().setValue(StoveBlock.FACING, forward.getOpposite()));

        // Непрерывная каменная шахта: первый блок касается верха печи,
        // далее проходит через потолок и выступает над коньком.
        for (int up = 2; up <= 9; up++) {
            put(level, at(origin, forward, chimneyRight, up, chimneyDepth), stoneBase);
        }
        put(level, at(origin, forward, chimneyRight, 10, chimneyDepth),
                Blocks.STONE_BRICK_SLAB.defaultBlockState());
    }

}
