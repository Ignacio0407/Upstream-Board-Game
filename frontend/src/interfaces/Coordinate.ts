export default interface Coordinate {
    x: number,
    y: number;
}

export const isSameCell = (coordinate: Coordinate, cellX: number | null, cellY: number | null) => cellX !== null && cellY !== null && Number(coordinate.x) === cellX && Number(coordinate.y) === cellY;

export const isPlayableCoordinate = (coordinate: Coordinate | null) => !coordinate || (coordinate.y < 20 && !(coordinate.x === 1 && coordinate.y === 5));

export const toNumberOr = (value: any, fallback: number) => value ? Number(value) : Number(fallback);