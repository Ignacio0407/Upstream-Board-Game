import Salmon from './Salmon.ts';
import Coordinate from './Coordinate.ts';

export default interface SalmonMatch {
  id: number;
  playerId: number;
  /** * @min 0 * @max 2 */
  salmonsNumber: number;
  /** * @min 0 * @max 5 */
  spawningNumber: number;
  coordinate: Coordinate;
  salmon: Salmon;
  matchId: number;
}

export const getSalmonImage = (image: string, salmonsNumber: number) => salmonsNumber === 1 && image.includes('2') ? image.replace('2', '1') : image;

export const replaceSalmon = (salmons: SalmonMatch[], updatedSalmon: SalmonMatch) => salmons.map(s => s.id === updatedSalmon.id ? updatedSalmon : s).filter(s => s.salmonsNumber > 0);

export const getExitCoord = (salmon: SalmonMatch): Coordinate => salmon.coordinate ? { x: Number(salmon.coordinate.x), y: Number(salmon.coordinate.y) } : { x: 0, y: 0 };