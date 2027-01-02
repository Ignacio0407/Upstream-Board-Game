import Coordinate from "./Coordinate.ts";
import { TileType } from './TileType.ts';

export default interface Tile {
  id: number;
  /** * @min 0 * @max 5 */
  capacity: number;
  /** * @min 0 */ 
  orientation: number;
  /** * @min 0 * @max 5 */
  salmonsNumber: number;
  coordinate: Coordinate;
  tileType: TileType;
  matchId: number;
}

export enum Direction {
    ABOVE = "ABOVE",
    LEFT = "LEFT",
    RIGHT = "RIGHT"
}

interface DirectionOrientations {
    mineBear: ReadonlySet<number>;
    mineJump: ReadonlySet<number>;
    toTravelBear: ReadonlySet<number>;
    toTravelJump: ReadonlySet<number>;
}

const directionOrientations: Record<Direction, DirectionOrientations> = {
    [Direction.ABOVE]: {
        mineBear: new Set([3, 4]),
        mineJump: new Set([2, 3, 4]),
        toTravelBear: new Set([0, 1]),
        toTravelJump: new Set([0, 1, 5]),
    },
    [Direction.LEFT]: {
        mineBear: new Set([2, 3]),
        mineJump: new Set([1, 2, 3]),
        toTravelBear: new Set([0, 5]),
        toTravelJump: new Set([0, 4, 5]),
    },
    [Direction.RIGHT]: {
        mineBear: new Set([4, 5]),
        mineJump: new Set([3, 4, 5]),
        toTravelBear: new Set([1, 2]),
        toTravelJump: new Set([0, 1, 2]),
    },
};

export class EnergyAndSalmonLoss {
    static readonly NORMAL = new EnergyAndSalmonLoss(1, 0);
    static readonly JUMP_ONLY = new EnergyAndSalmonLoss(2, 0);
    static readonly BEAR_WITH_JUMP = new EnergyAndSalmonLoss(2, 1);

    constructor(readonly energyLoss: number, readonly salmonLoss: number) {}

    combine(other: EnergyAndSalmonLoss): EnergyAndSalmonLoss {
        return new EnergyAndSalmonLoss(
            Math.max(this.energyLoss, other.energyLoss),
            this.salmonLoss + other.salmonLoss
        );
    }
}

export const emptyTile: Tile = { id: 0, capacity: 0, orientation: 0, salmonsNumber: 0, coordinate: { x: 0, y: 0 }, tileType: TileType.EMPTY, matchId: 0 };

export const killEagle = (tile: Tile) => {
    if (tile.tileType === TileType.EAGLE) tile.tileType = TileType.WATER;
};

export function isFull (tile: Tile) {
    if (tile.capacity === 0) return false;
    return tile.salmonsNumber >= tile.capacity;
}

export function exitLoss(tile: Tile, direction: Direction): EnergyAndSalmonLoss {
    if (tile.orientation == null) return EnergyAndSalmonLoss.NORMAL;
    const orientations = directionOrientations[direction];
    if (tile.tileType === TileType.BEAR && orientations.mineBear.has(tile.orientation)) {
        return EnergyAndSalmonLoss.BEAR_WITH_JUMP;
    }
    if (tile.tileType === TileType.JUMP && orientations.mineJump.has(tile.orientation)) {
        return EnergyAndSalmonLoss.JUMP_ONLY;
    }
    return EnergyAndSalmonLoss.NORMAL;
}

export function enterLoss(tile: Tile, direction: Direction): EnergyAndSalmonLoss {
    if (tile.orientation == null) return EnergyAndSalmonLoss.NORMAL;
    const orientations = directionOrientations[direction];
    if (tile.tileType === TileType.BEAR && orientations.toTravelBear.has(tile.orientation)) {
        return EnergyAndSalmonLoss.BEAR_WITH_JUMP;
    }
    if (tile.tileType === TileType.JUMP && orientations.toTravelJump.has(tile.orientation)) {
        return EnergyAndSalmonLoss.JUMP_ONLY;
    }
    return EnergyAndSalmonLoss.NORMAL;
}

export function calculateMoveLoss(
    toTravel: Tile | null,
    myTile: Tile | null,
    direction: Direction
): EnergyAndSalmonLoss {
    const exit = myTile ? exitLoss(myTile, direction) : EnergyAndSalmonLoss.NORMAL;
    const enter = toTravel ? enterLoss(toTravel, direction) : EnergyAndSalmonLoss.NORMAL;
    const energyLoss = Math.max(exit.energyLoss, enter.energyLoss);
    const isJump = energyLoss > EnergyAndSalmonLoss.NORMAL.energyLoss;
    const salmonLoss = isJump
        ? Number(myTile?.tileType === TileType.BEAR) + Number(toTravel?.tileType === TileType.BEAR)
        : 0;
    return new EnergyAndSalmonLoss(energyLoss, salmonLoss);
}

export function calculateJumpSalmonLoss(
    myTile: Tile | null,
    toTravel: Tile,
    landingTile: Tile
): number {
    return Number(myTile?.tileType === TileType.BEAR)
        + Number(toTravel.tileType === TileType.BEAR)
        + Number(landingTile.tileType === TileType.BEAR)
        + Number(landingTile.tileType === TileType.EAGLE);
}
