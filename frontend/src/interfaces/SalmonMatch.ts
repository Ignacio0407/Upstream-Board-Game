import Coordinate from './Coordinate.ts';

export default interface SalmonMatch {
  id: number;
  playerId: number;
  /** * @min 0 * @max 2 */
  salmonsNumber: number;
  /** * @min 0 * @max 5 */
  spawningNumber: number;
  coordinate: Coordinate;
  salmonColor: string;
  matchId: number;
}

export const getSalmonImage = (color: string, salmonsNumber: number) => {
    const colorName = color.charAt(0).toUpperCase() + color.slice(1).toLowerCase();
    return `/images/salmons/${colorName}_${salmonsNumber === 1 ? 1 : 2}.webp`;
};

export const replaceSalmon = (salmons: SalmonMatch[], updatedSalmon: SalmonMatch) => salmons.map(s => s.id === updatedSalmon.id ? updatedSalmon : s).filter(s => s.salmonsNumber > 0);

export const getExitCoord = (salmon: SalmonMatch): Coordinate => salmon.coordinate ? { x: Number(salmon.coordinate.x), y: Number(salmon.coordinate.y) } : { x: 0, y: 0 };