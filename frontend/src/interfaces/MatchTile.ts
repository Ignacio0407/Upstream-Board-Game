import Coordinate from "./Coordinate.ts";
import Tile, { TileType } from './Tile.ts';

export default interface MatchTile {
  id: number;
  /** * @min 0 * @max 5 */
  capacity: number;
  /** * @min 0 */ 
  orientation: number;
  /** * @min 0 * @max 5 */
  salmonsNumber: number;
  coordinate: Coordinate;
  tile: Tile;
  matchId: number;
}

export const emptyTile: MatchTile = { id: 0, capacity: 0, orientation: 0, salmonsNumber: 0, coordinate: { x: 0, y: 0 }, tile: { id: 0, image:'', type: TileType.WATER }, matchId: 0 };

export const killEagle = (tile: MatchTile) => {
    if (tile.tile?.type !== 'EAGLE') return;
    tile.tile = { ...tile.tile, type: 'WATER' as any };
    if (tile.tile.image) tile.tile.image = tile.tile.image.replace('eagle', 'water');
};

export function isFull (tile: MatchTile) {
    if (tile.capacity === 0) return false;
    return tile.salmonsNumber >= tile.capacity;
}