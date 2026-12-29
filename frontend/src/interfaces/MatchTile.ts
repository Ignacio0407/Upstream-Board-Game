import Coordinate from "./Coordinate.ts";
import { TileType } from './TileType.ts';

export default interface MatchTile {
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

export const emptyTile: MatchTile = { id: 0, capacity: 0, orientation: 0, salmonsNumber: 0, coordinate: { x: 0, y: 0 }, tileType: TileType.EMPTY, matchId: 0 };

export const killEagle = (tile: MatchTile) => {
    if (tile.tileType === TileType.EAGLE) tile.tileType = TileType.WATER;
};

export function isFull (tile: MatchTile) {
    if (tile.capacity === 0) return false;
    return tile.salmonsNumber >= tile.capacity;
}