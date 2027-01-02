import Tile, {calculateJumpSalmonLoss, calculateMoveLoss, Direction, isFull} from "../interfaces/Tile";
import Salmon from "../interfaces/Salmon";
import { TileType } from "../interfaces/TileType";
import { GridCell, GRID_WIDTH, coordToIndex, GRID_HEIGHT } from "./matchUtil";

// --- NEW TYPES FOR CLIENT-SIDE PREDICTION ---
export type ValidMove = { x: number, y: number, energyUsed: number, salmonLoss: number, isJump: boolean, jumpedCoords?: {x: number, y: number} };

const fromSea = (
    grid: GridCell[],
    energy: number
): ValidMove[] => {
    const validMoves: ValidMove[] = [];

    for (let targetX = 0; targetX < GRID_WIDTH; targetX++) {
        const targetCell = grid[coordToIndex(targetX, 0)];
        const toTravel = targetCell?.tile;
        if (!toTravel?.tileType) continue;

        if (isFull(toTravel)) {
            const jumpMove = fromSeaFull(grid, targetX, toTravel, energy);
            if (jumpMove) validMoves.push(jumpMove);
            continue;
        }

        const normalMove = fromSeaNormal(targetX, toTravel, energy);
        if (normalMove) validMoves.push(normalMove);
    }

    return validMoves;
};

const fromSeaFull = (
    grid: GridCell[],
    targetX: number,
    toTravel: Tile,
    energy: number
): ValidMove | null => {
    if (energy < 3) return null;

    const landCell = grid[coordToIndex(targetX, 1)];
    if (!landCell?.tile || isFull(landCell.tile)) return null;

    const salmonLoss = calculateJumpSalmonLoss(null, toTravel, landCell.tile);

    return { x: targetX, y: 1, energyUsed: 3, salmonLoss, isJump: true, jumpedCoords: { x: targetX, y: 0 } };
};

const fromSeaNormal = (
    targetX: number,
    toTravel: Tile,
    energy: number
): ValidMove | null => {
    const movementLoss = calculateMoveLoss(toTravel, null, Direction.ABOVE);
    const energyUsed = movementLoss.energyLoss;
    const salmonLoss = movementLoss.salmonLoss + Number(toTravel.tileType === TileType.EAGLE);

    if (energyUsed > energy) return null;
    return { x: targetX, y: 0, energyUsed, salmonLoss, isJump: false };
};

function fromGridFull(
    grid: GridCell[],
    targetCoords: { targetX: number, targetY: number, dx: number },
    myTile: Tile, toTravel: Tile,
    energy: number
): ValidMove | null {
    const { targetX, targetY, dx } = targetCoords;
    if (energy < 3) return null;

    const landX = targetX + dx;
    const landY = targetY + 1;
    if (landY >= GRID_HEIGHT || landX < 0 || landX >= GRID_WIDTH) return null;

    const landCell = grid[coordToIndex(landX, landY)];
    if (!landCell?.tile || isFull(landCell.tile)) return null;

    const salmonLoss = calculateJumpSalmonLoss(myTile, toTravel, landCell.tile);

    return { x: landX, y: landY, energyUsed: 3, salmonLoss, isJump: true, jumpedCoords: { x: targetX, y: targetY } };
};

function fromGrid(
    direction: Direction,
    targetCoords: { targetX: number, targetY: number },
    myTile: Tile, toTravel: Tile,
    energy: number
): ValidMove | null {
    const { targetX, targetY } = targetCoords;
    const movementLoss = calculateMoveLoss(toTravel, myTile, direction);
    const energyUsed = movementLoss.energyLoss;
    const salmonLoss = movementLoss.salmonLoss + Number(toTravel.tileType === TileType.EAGLE);

    if (energyUsed > energy) return null;
    return { x: targetX, y: targetY, energyUsed, salmonLoss, isJump: false };
};

export const calculateValidMoves = (
    salmon: Salmon,
    grid: GridCell[],
    energy: number,
    _playersNumber: number
): ValidMove[] => {
    if (salmon.coordinate?.y == null) {
        return fromSea(grid, energy);
    }

    const { x: myX, y: myY } = salmon.coordinate;
    const myCell = grid[coordToIndex(myX, myY)];
    const myTile = myCell?.tile;
    if (!myTile?.tileType) return [];

    const validMoves: ValidMove[] = [];
    const directions: { dx: number, dy: number, type: Direction }[] = [
        { dx: 0, dy: 1, type: Direction.ABOVE },
        { dx: -1, dy: 1, type: Direction.LEFT }, { dx: -1, dy: 0, type: Direction.LEFT },
        { dx: 1, dy: 1, type: Direction.RIGHT }, { dx: 1, dy: 0, type: Direction.RIGHT }
    ];

    directions.forEach(({ dx, dy, type }) => {
        const targetX = myX + dx;
        const targetY = myY + dy;

        if (targetY < 0 || targetY >= GRID_HEIGHT || targetX < 0 || targetX >= GRID_WIDTH) return;
        if (targetY === myY && myX === 1) return;
        if ([0, 2].includes(myX) && Math.abs(dx) === 1 && Math.abs(dy) === 1) return;

        const targetCell = grid[coordToIndex(targetX, targetY)];
        const toTravel = targetCell?.tile;
        if (!toTravel?.tileType) return;

        let move: ValidMove | null;
        if (isFull(toTravel)) {
            move = fromGridFull(grid, { targetX, targetY, dx }, myTile, toTravel, energy);
        } else {
            move = fromGrid(type, { targetX, targetY }, myTile, toTravel, energy);
        }

        if (move) validMoves.push(move);
    });

    return validMoves;
};